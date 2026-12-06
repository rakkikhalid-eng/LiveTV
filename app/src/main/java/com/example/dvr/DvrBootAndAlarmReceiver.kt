package com.example.dvr

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.example.data.PlaylistRepository
import com.example.data.RecordingRepository
import com.example.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DvrBootAndAlarmReceiver : BroadcastReceiver() {

  override fun onReceive(context: Context, intent: Intent?) {
    val action = intent?.action ?: return
    val isHandledAction =
      action == Intent.ACTION_BOOT_COMPLETED ||
        action == ACTION_QUICKBOOT_POWERON ||
        action == ACTION_HTC_QUICKBOOT_POWERON ||
        action == Intent.ACTION_MY_PACKAGE_REPLACED ||
        action == Intent.ACTION_TIME_CHANGED ||
        action == Intent.ACTION_TIMEZONE_CHANGED ||
        action == DvrAlarmScheduler.ACTION_RUN_DVR_ALARM
    if (!isHandledAction) return

    val pendingResult = goAsync()
    val appCtx = context.applicationContext
    val wakeLock =
      runCatching {
        val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MubasherTV::DvrBootReceiverLock")?.apply {
          setReferenceCounted(false)
          acquire(60_000L)
        }
      }.getOrNull()

    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
      try {
        val now = System.currentTimeMillis()
        val recRepo = RecordingRepository(appCtx)
        recRepo.purgeExpiredRecordings(now)

        val scheduled = recRepo.getScheduledRecordings().filter { it.programEndMillis > now + 5_000L }
        val dailyRules = recRepo.getDailyRules()
        val tzMode = PlaylistRepository(appCtx).getEpgTimeZoneMode()
        val triggeredKeys = DvrAlarmScheduler.getTriggeredDailyKeys(appCtx)
        val next =
          DvrAlarmScheduler.computeNextTrigger(
            scheduled = scheduled,
            dailyRules = dailyRules,
            timeZoneMode = tzMode,
            nowMillis = now,
            triggeredDailyKeys = triggeredKeys,
          )

        val isDueSoon = next != null && next.triggerAtMillis <= now + 120_000L
        if (isDueSoon) {
          AppLogger.log("DvrBootAndAlarmReceiver due soon ($action): starting/arming DVR service")
          if (action == DvrAlarmScheduler.ACTION_RUN_DVR_ALARM) {
            runCatching {
              ContextCompat.startForegroundService(appCtx, Intent(appCtx, DvrRecordingService::class.java))
            }.onFailure { err ->
              AppLogger.logError("DvrBootAndAlarmReceiver.startFgs", err)
              DvrAlarmScheduler.syncAlarms(appCtx, immediateDelayMs = 5_000L)
            }
          } else {
            // On Android 14+/15+ BOOT_COMPLETED FGS launch may be restricted; arm a 2s AlarmClock
            // (which grants FGS exemption) and also attempt direct start on older API levels.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
              runCatching {
                ContextCompat.startForegroundService(appCtx, Intent(appCtx, DvrRecordingService::class.java))
              }
            }
            DvrAlarmScheduler.syncAlarms(appCtx, immediateDelayMs = 2_000L)
          }
        } else {
          DvrAlarmScheduler.syncAlarms(appCtx)
        }
      } catch (t: Throwable) {
        AppLogger.logError("DvrBootAndAlarmReceiver.onReceive", t)
      } finally {
        runCatching {
          if (wakeLock?.isHeld == true) wakeLock.release()
        }
        runCatching { pendingResult.finish() }
      }
    }
  }

  companion object {
    private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
    private const val ACTION_HTC_QUICKBOOT_POWERON = "com.htc.intent.action.QUICKBOOT_POWERON"
  }
}
