package com.example.dvr

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.MainActivity
import com.example.config.AppConstants
import com.example.data.PlaylistRepository
import com.example.data.RecordingRepository
import com.example.model.DailyRecordingRule
import com.example.model.EpgTimeZoneMode
import com.example.model.ScheduledRecording
import com.example.util.AppLogger
import java.util.Calendar
import org.json.JSONArray

object DvrRuntimeCoordinator {
  @Volatile
  var activeRecordingId: String? = null
}

data class NextDvrTrigger(
  val triggerAtMillis: Long,
  val endAtMillis: Long,
  val channelId: String,
  val programTitle: String,
  val scheduleId: String? = null,
  val dailyRuleId: String? = null,
  val isDaily: Boolean = false,
)

object DvrAlarmScheduler {
  const val ACTION_RUN_DVR_ALARM = "com.example.action.RUN_DVR_ALARM"
  const val ACTION_DVR_STATE_CHANGED = "com.example.action.DVR_STATE_CHANGED"
  const val KEY_TRIGGERED_DAILY_JSON = "dvr_triggered_daily_keys"
  private const val ALARM_REQUEST_CODE = 7401
  private const val ALARM_SHOW_REQUEST_CODE = 7402
  private const val MAX_STORED_DAILY_KEYS = 40

  fun computeAlarmTriggerTimeMs(
    scheduledTriggerMs: Long,
    nowMs: Long = System.currentTimeMillis(),
  ): Long = maxOf(scheduledTriggerMs, nowMs + 1_500L)

  fun dayStampFor(nowMillis: Long, timeZoneMode: EpgTimeZoneMode): String {
    val cal =
      Calendar.getInstance(timeZoneMode.toTimeZone()).apply {
        timeInMillis = nowMillis
      }
    return "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}"
  }

  fun getTriggeredDailyKeys(context: Context): Set<String> =
    try {
      val prefs = context.getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)
      val raw = prefs.getString(KEY_TRIGGERED_DAILY_JSON, null)
      if (raw.isNullOrBlank()) {
        emptySet()
      } else {
        val arr = JSONArray(raw)
        buildSet {
          for (i in 0 until arr.length()) {
            val value = arr.optString(i, "").trim()
            if (value.isNotEmpty()) add(value)
          }
        }
      }
    } catch (t: Throwable) {
      AppLogger.logError("DvrAlarmScheduler.getTriggeredDailyKeys", t)
      emptySet()
    }

  fun wasDailyRuleTriggeredToday(
    context: Context,
    ruleId: String,
    dayStamp: String,
  ): Boolean = "$ruleId:$dayStamp" in getTriggeredDailyKeys(context)

  fun markDailyRuleTriggeredToday(
    context: Context,
    ruleId: String,
    dayStamp: String,
  ) {
    try {
      val prefs = context.getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)
      val key = "$ruleId:$dayStamp"
      val existing = getTriggeredDailyKeys(context).toMutableList()
      if (key !in existing) {
        existing.add(key)
      }
      val trimmed = existing.takeLast(MAX_STORED_DAILY_KEYS)
      val arr = JSONArray()
      trimmed.forEach { arr.put(it) }
      prefs.edit().putString(KEY_TRIGGERED_DAILY_JSON, arr.toString()).apply()
    } catch (t: Throwable) {
      AppLogger.logError("DvrAlarmScheduler.markDailyRuleTriggeredToday", t)
    }
  }

  fun computeNextTrigger(
    scheduled: List<ScheduledRecording>,
    dailyRules: List<DailyRecordingRule>,
    timeZoneMode: EpgTimeZoneMode,
    nowMillis: Long,
    triggeredDailyKeys: Set<String> = emptySet(),
  ): NextDvrTrigger? {
    val candidates = mutableListOf<NextDvrTrigger>()

    scheduled.forEach { sched ->
      if (sched.programEndMillis > nowMillis + 5_000L) {
        candidates.add(
          NextDvrTrigger(
            triggerAtMillis = sched.triggerStartMillis,
            endAtMillis = sched.programEndMillis,
            channelId = sched.channelId,
            programTitle = sched.programTitle,
            scheduleId = sched.id,
            isDaily = false,
          )
        )
      }
    }

    val tz = timeZoneMode.toTimeZone()
    dailyRules
      .filter { it.enabled }
      .forEach { rule ->
        val parts = rule.startTimeHhMm.split(":")
        val hh = parts.getOrNull(0)?.trim()?.toIntOrNull()
        val mm = parts.getOrNull(1)?.trim()?.toIntOrNull()
        if (hh != null && mm != null) {
          for (dayOffset in 0..1) {
            val cal =
              Calendar.getInstance(tz).apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, dayOffset)
                set(Calendar.HOUR_OF_DAY, hh.coerceIn(0, 23))
                set(Calendar.MINUTE, mm.coerceIn(0, 59))
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
              }
            val dayStamp = "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}"
            if ("${rule.id}:$dayStamp" in triggeredDailyKeys) continue

            val startMillis = cal.timeInMillis
            val endMillis = startMillis + rule.durationMinutes.coerceIn(5, 360) * 60_000L
            val triggerAt = (startMillis - ScheduledRecording.PRE_ROLL_MILLIS).coerceAtLeast(0L)
            if (endMillis > nowMillis + 5_000L) {
              candidates.add(
                NextDvrTrigger(
                  triggerAtMillis = triggerAt,
                  endAtMillis = endMillis,
                  channelId = rule.channelId,
                  programTitle = rule.programTitleQuery,
                  dailyRuleId = rule.id,
                  isDaily = true,
                )
              )
            }
          }
        }
      }

    return candidates.minByOrNull { it.triggerAtMillis }
  }

  fun syncAlarms(
    context: Context,
    immediateDelayMs: Long? = null,
  ) {
    try {
      val appCtx = context.applicationContext
      val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
      val pendingIntent = buildAlarmPendingIntent(appCtx)

      val now = System.currentTimeMillis()
      val wakeAt =
        if (immediateDelayMs != null) {
          now + immediateDelayMs.coerceAtLeast(1_000L)
        } else {
          val recRepo = RecordingRepository(appCtx)
          val tzMode = PlaylistRepository(appCtx).getEpgTimeZoneMode()
          val scheduled = recRepo.getScheduledRecordings()
          val dailyRules = recRepo.getDailyRules()
          val triggeredKeys = getTriggeredDailyKeys(appCtx)

          val next = computeNextTrigger(scheduled, dailyRules, tzMode, now, triggeredKeys)
          if (next == null) {
            alarmManager.cancel(pendingIntent)
            return
          }

          val hasEnabledDaily = dailyRules.any { it.enabled }
          val maxWakeInterval = now + 30L * 60L * 1000L
          val rawTriggerAt = computeAlarmTriggerTimeMs(next.triggerAtMillis, now)
          if (hasEnabledDaily) minOf(rawTriggerAt, maxWakeInterval) else rawTriggerAt
        }

      scheduleWakeAlarm(appCtx, alarmManager, wakeAt, pendingIntent)
      AppLogger.log("DvrAlarmScheduler armed AlarmClock wakeup in ${(wakeAt - now) / 1000L}s")
    } catch (t: Throwable) {
      AppLogger.logError("DvrAlarmScheduler.syncAlarms", t)
    }
  }

  fun scheduleRetryIn(
    context: Context,
    delayMs: Long = 30_000L,
  ) {
    syncAlarms(context, immediateDelayMs = delayMs)
  }

  private fun scheduleWakeAlarm(
    context: Context,
    alarmManager: AlarmManager,
    wakeAtMillis: Long,
    pendingIntent: PendingIntent,
  ) {
    val showIntent =
      PendingIntent.getActivity(
        context,
        ALARM_SHOW_REQUEST_CODE,
        Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    try {
      alarmManager.setAlarmClock(
        AlarmManager.AlarmClockInfo(wakeAtMillis, showIntent),
        pendingIntent,
      )
    } catch (_: SecurityException) {
      try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
          alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, wakeAtMillis, pendingIntent)
        } else {
          alarmManager.setExact(AlarmManager.RTC_WAKEUP, wakeAtMillis, pendingIntent)
        }
      } catch (_: Throwable) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
          alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, wakeAtMillis, pendingIntent)
        } else {
          alarmManager.set(AlarmManager.RTC_WAKEUP, wakeAtMillis, pendingIntent)
        }
      }
    }
  }

  private fun buildAlarmPendingIntent(context: Context): PendingIntent {
    val intent =
      Intent(context, DvrBootAndAlarmReceiver::class.java).apply {
        action = ACTION_RUN_DVR_ALARM
      }
    return PendingIntent.getBroadcast(
      context,
      ALARM_REQUEST_CODE,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }
}
