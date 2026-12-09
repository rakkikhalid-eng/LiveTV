package com.example.dvr

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.App
import com.example.MainActivity
import com.example.R
import com.example.data.PlaylistRepository
import com.example.data.RecordingRepository
import com.example.i18n.AppStrings
import com.example.i18n.AppStringsProvider
import com.example.model.Channel
import com.example.model.ChannelEpg
import com.example.model.EpgTimeZoneMode
import com.example.model.RecordingItem
import com.example.model.ScheduledRecording
import com.example.network.NetworkRuntimeConfig
import com.example.player.FranceTntStreamResolver
import com.example.player.HlsDvrRecorder
import com.example.player.MoroccanPartnerResolver
import com.example.player.NewsStreamResolver
import com.example.player.SnrtStreamResolver
import com.example.util.AppLogger
import java.util.Calendar
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class DvrRecordingService : Service() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var executionJob: Job? = null
  private var activeRecorder: HlsDvrRecorder? = null
  private var wakeLock: PowerManager.WakeLock? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val playlistRepo = PlaylistRepository(applicationContext)
    val lang = playlistRepo.getLanguage()
    val strings = AppStringsProvider.forLanguage(lang)
    ensureNotificationChannel(strings)

    val initialNotification =
      buildNotification(
        channelName = strings.dvrServiceChannelName,
        contentText = strings.dvrServiceWaitingNetwork,
      )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(
        NOTIFICATION_ID,
        initialNotification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
      )
    } else {
      startForeground(NOTIFICATION_ID, initialNotification)
    }

    if (executionJob?.isActive != true) {
      executionJob = serviceScope.launch { runDueRecordings(strings) }
    }
    return START_NOT_STICKY
  }

  private suspend fun runDueRecordings(strings: AppStrings) {
    val appCtx = applicationContext
    var needsRetryAlarm = false
    acquireWakeLock()
    try {
      val playlistRepo = PlaylistRepository(appCtx)
      val recRepo = RecordingRepository(appCtx)
      val lang = playlistRepo.getLanguage()
      val netPrefs = playlistRepo.getNetworkPreferences()
      NetworkRuntimeConfig.update(netPrefs)
      FranceTntStreamResolver.onRememberedUrlsChanged = { updatedMap ->
        playlistRepo.saveRememberedFranceUrls(updatedMap)
      }
      FranceTntStreamResolver.syncRememberedUrlsFromStore(playlistRepo.getRememberedFranceUrls())

      if (!waitForInternetConnectivity(timeoutMillis = 120_000L)) {
        AppLogger.log("DvrRecordingService timed out waiting for internet connectivity; scheduling retry")
        needsRetryAlarm = true
        return
      }

      val client = App.sharedClient(appCtx)
      val channels = playlistRepo.loadCachedOrBundledPlaylist().channels
      val epgMap = playlistRepo.loadCachedEpg(lang)

      while (true) {
        val now = System.currentTimeMillis()
        recRepo.purgeExpiredRecordings(now)
        val tzMode = playlistRepo.getEpgTimeZoneMode()
        val triggeredKeys = DvrAlarmScheduler.getTriggeredDailyKeys(appCtx)
        val scheduled = recRepo.getScheduledRecordings()
        val dailyRules = recRepo.getDailyRules()

        val task =
          findNextDueTask(
            scheduled = scheduled,
            dailyRules = dailyRules,
            channels = channels,
            epgMap = epgMap,
            timeZoneMode = tzMode,
            nowMillis = now,
            triggeredKeys = triggeredKeys,
          ) ?: break

        if (DvrRuntimeCoordinator.activeRecordingId != null) {
          AppLogger.log("DvrRecordingService skipped ${task.programTitle}; another DVR job is active")
          break
        }

        DvrRuntimeCoordinator.activeRecordingId = task.id
        var shouldBreakLoop = false
        try {
          var lastResult: Result<RecordingItem>? = null
          for (attempt in 1..3) {
            if (System.currentTimeMillis() >= task.endMillis - 15_000L) break

            val forceRefresh = attempt > 1
            val (resolvedUrl, resolvedHeaders) =
              when {
                FranceTntStreamResolver.needsDynamicResolution(task.channel) -> {
                  val res = FranceTntStreamResolver.resolveStream(task.channel, client, forceRefresh = forceRefresh)
                  res.primaryUrl to res.customHeaders
                }
                MoroccanPartnerResolver.needsDynamicResolution(task.channel) ->
                  MoroccanPartnerResolver.resolveStream(task.channel, client, forceRefresh = forceRefresh).primaryUrl to emptyMap()
                SnrtStreamResolver.isSnrtOrEasyBroadcast(task.channel) ->
                  SnrtStreamResolver.resolveStream(task.channel, client, forceRefresh = forceRefresh).primaryUrl to emptyMap()
                NewsStreamResolver.needsDynamicResolution(task.channel) -> {
                  val res = NewsStreamResolver.resolveStream(task.channel, client)
                  res.primaryUrl to res.customHeaders
                }
                else -> task.channel.streamUrl to emptyMap()
              }
            val streamUrl = resolvedUrl.ifBlank { task.channel.streamUrl }

            updateNotification(
              buildNotification(
                channelName = task.channel.displayName(lang),
                contentText = strings.dvrServiceRecordingNow(task.programTitle),
              )
            )

            val targetFile = recRepo.createTargetFile(task.channel, task.programTitle, System.currentTimeMillis())
            val recorder = HlsDvrRecorder(client)
            activeRecorder = recorder
            val completed = CompletableDeferred<Result<RecordingItem>>()
            recorder.startRecording(
              scope = serviceScope,
              channel = task.channel,
              streamUrl = streamUrl,
              programTitle = task.programTitle,
              channelDisplayName = task.channel.displayName(lang),
              targetFile = targetFile,
              preferredHeight = task.preferredHeight,
              preferredBitrate = task.preferredBitrate,
              preferredQualityLabel = task.preferredLabel,
              targetEndMillis = task.endMillis,
              isAutoDaily = task.isDaily,
              customHeaders = resolvedHeaders,
              onCompleted = { res -> completed.complete(res) },
            )
            val result = completed.await()
            activeRecorder = null
            lastResult = result
            if (result.isSuccess) break
            AppLogger.log("DvrRecordingService attempt #$attempt failed for ${task.programTitle}")
            if (attempt < 3 && System.currentTimeMillis() < task.endMillis - 20_000L) {
              delay(10_000L)
            }
          }

          val finishedNow = System.currentTimeMillis()
          val succeeded = lastResult?.isSuccess == true
          if (succeeded) {
            if (task.scheduleId != null) {
              recRepo.removeScheduledRecording(task.scheduleId)
            }
            if (task.dailyRuleId != null && task.dayStamp != null) {
              DvrAlarmScheduler.markDailyRuleTriggeredToday(appCtx, task.dailyRuleId, task.dayStamp)
            }
            lastResult?.onSuccess { saved ->
              recRepo.addRecording(saved)
              postCompletionNotification(strings.dvrServiceCompleted(saved.programTitle))
              sendBroadcast(
                Intent(DvrAlarmScheduler.ACTION_DVR_STATE_CHANGED).apply {
                  setPackage(packageName)
                }
              )
            }
          } else {
            lastResult?.onFailure { err ->
              AppLogger.logError("DvrRecordingService.recording", err)
            }
            if (finishedNow >= task.endMillis - 15_000L) {
              if (task.scheduleId != null) {
                recRepo.removeScheduledRecording(task.scheduleId)
              }
              if (task.dailyRuleId != null && task.dayStamp != null) {
                DvrAlarmScheduler.markDailyRuleTriggeredToday(appCtx, task.dailyRuleId, task.dayStamp)
              }
            } else {
              needsRetryAlarm = true
              shouldBreakLoop = true
            }
          }
        } finally {
          DvrRuntimeCoordinator.activeRecordingId = null
          activeRecorder = null
        }
        if (shouldBreakLoop) break
      }
    } catch (t: Throwable) {
      AppLogger.logError("DvrRecordingService.runDueRecordings", t)
    } finally {
      if (needsRetryAlarm) {
        DvrAlarmScheduler.scheduleRetryIn(appCtx, 30_000L)
      } else {
        DvrAlarmScheduler.syncAlarms(appCtx)
      }
      releaseWakeLock()
      ServiceCompat.stopForeground(this@DvrRecordingService, ServiceCompat.STOP_FOREGROUND_REMOVE)
      stopSelf()
    }
  }

  private suspend fun waitForInternetConnectivity(timeoutMillis: Long): Boolean {
    val startMs = System.currentTimeMillis()
    val deadline = startMs + timeoutMillis
    val validatedPhaseDeadline = startMs + 35_000L
    while (System.currentTimeMillis() < deadline) {
      val now = System.currentTimeMillis()
      val ready =
        if (now < validatedPhaseDeadline) {
          isInternetConnected(requireValidated = true)
        } else {
          isInternetConnected(requireValidated = false)
        }
      if (ready) return true
      delay(2_000L)
    }
    return isInternetConnected(requireValidated = false)
  }

  private fun isInternetConnected(requireValidated: Boolean = false): Boolean {
    val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    if (!hasInternet) return false
    if (requireValidated && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
    return true
  }

  private data class DueDvrTask(
    val id: String,
    val channel: Channel,
    val programTitle: String,
    val endMillis: Long,
    val scheduleId: String? = null,
    val dailyRuleId: String? = null,
    val dayStamp: String? = null,
    val isDaily: Boolean = false,
    val preferredHeight: Int = 0,
    val preferredBitrate: Int = 0,
    val preferredLabel: String = "",
  )

  private fun findNextDueTask(
    scheduled: List<ScheduledRecording>,
    dailyRules: List<com.example.model.DailyRecordingRule>,
    channels: List<Channel>,
    epgMap: Map<String, ChannelEpg>,
    timeZoneMode: EpgTimeZoneMode,
    nowMillis: Long,
    triggeredKeys: Set<String>,
  ): DueDvrTask? {
    val dueSchedule =
      scheduled.firstOrNull { sched ->
        nowMillis >= sched.triggerStartMillis && nowMillis < sched.programEndMillis - 5_000L
      }
    if (dueSchedule != null) {
      val ch = channels.firstOrNull { it.id == dueSchedule.channelId }
      if (ch != null) {
        return DueDvrTask(
          id = dueSchedule.id,
          channel = ch,
          programTitle = dueSchedule.programTitle,
          endMillis = dueSchedule.programEndMillis,
          scheduleId = dueSchedule.id,
          isDaily = false,
          preferredHeight = dueSchedule.preferredQualityHeight,
          preferredBitrate = dueSchedule.preferredQualityBitrate,
          preferredLabel = dueSchedule.preferredQualityLabel,
        )
      }
    }

    val dayStamp = DvrAlarmScheduler.dayStampFor(nowMillis, timeZoneMode)
    for (rule in dailyRules.filter { it.enabled }) {
      if ("${rule.id}:$dayStamp" in triggeredKeys) continue
      val ch = channels.firstOrNull { it.id == rule.channelId } ?: continue

      val chEpg = PlaylistRepository.findEpgForChannel(ch, epgMap)
      val matchedProgram =
        if (rule.programTitleQuery.isNotBlank() && chEpg != null) {
          chEpg.upcoming.firstOrNull { prog ->
            prog.title.contains(rule.programTitleQuery, ignoreCase = true) &&
              nowMillis >= (prog.startMillis - ScheduledRecording.PRE_ROLL_MILLIS) &&
              nowMillis < prog.endMillis - 5_000L
          }
        } else {
          null
        }
      if (matchedProgram != null) {
        return DueDvrTask(
          id = rule.id,
          channel = ch,
          programTitle = matchedProgram.title,
          endMillis = matchedProgram.endMillis,
          dailyRuleId = rule.id,
          dayStamp = dayStamp,
          isDaily = true,
        )
      }

      val parts = rule.startTimeHhMm.split(":")
      val hh = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: continue
      val mm = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: continue
      val cal =
        Calendar.getInstance(timeZoneMode.toTimeZone()).apply {
          timeInMillis = nowMillis
          set(Calendar.HOUR_OF_DAY, hh.coerceIn(0, 23))
          set(Calendar.MINUTE, mm.coerceIn(0, 59))
          set(Calendar.SECOND, 0)
          set(Calendar.MILLISECOND, 0)
        }
      val start = cal.timeInMillis
      val end = start + rule.durationMinutes.coerceIn(5, 360) * 60_000L
      val triggerAt = start - ScheduledRecording.PRE_ROLL_MILLIS
      if (nowMillis >= triggerAt && nowMillis < end - 5_000L) {
        return DueDvrTask(
          id = rule.id,
          channel = ch,
          programTitle = rule.programTitleQuery.ifBlank { ch.nameEn.ifBlank { ch.nameAr } },
          endMillis = end,
          dailyRuleId = rule.id,
          dayStamp = dayStamp,
          isDaily = true,
        )
      }
    }
    return null
  }

  private fun ensureNotificationChannel(strings: AppStrings) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    if (nm.getNotificationChannel(CHANNEL_ID) != null) return
    val channel =
      NotificationChannel(
        CHANNEL_ID,
        strings.dvrServiceChannelName,
        NotificationManager.IMPORTANCE_LOW,
      )
    nm.createNotificationChannel(channel)
  }

  private fun buildNotification(
    channelName: String,
    contentText: String,
  ): Notification {
    val openIntent =
      PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_schedule)
      .setContentTitle(channelName)
      .setContentText(contentText)
      .setContentIntent(openIntent)
      .setOngoing(true)
      .setSilent(true)
      .build()
  }

  private fun updateNotification(notification: Notification) {
    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    nm.notify(NOTIFICATION_ID, notification)
  }

  private fun postCompletionNotification(text: String) {
    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    val openIntent =
      PendingIntent.getActivity(
        this,
        1,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    val notif =
      NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_schedule)
        .setContentTitle(getString(R.string.app_name))
        .setContentText(text)
        .setContentIntent(openIntent)
        .setAutoCancel(true)
        .build()
    nm.notify(COMPLETED_NOTIFICATION_ID, notif)
  }

  private fun acquireWakeLock() {
    runCatching {
      val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
      val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LiveTV::DvrServiceWakeLock")
      wl.setReferenceCounted(false)
      wl.acquire(4L * 60L * 60L * 1000L)
      wakeLock = wl
    }
  }

  private fun releaseWakeLock() {
    runCatching {
      wakeLock?.let { if (it.isHeld) it.release() }
      wakeLock = null
    }
  }

  override fun onDestroy() {
    activeRecorder?.stopRecording()
    releaseWakeLock()
    serviceScope.cancel()
    super.onDestroy()
  }

  companion object {
    private const val CHANNEL_ID = "dvr_recordings"
    private const val NOTIFICATION_ID = 7410
    private const val COMPLETED_NOTIFICATION_ID = 7411
  }
}
