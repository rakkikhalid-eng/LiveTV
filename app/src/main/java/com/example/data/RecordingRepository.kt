package com.example.data

import android.content.Context
import android.os.Environment
import com.example.config.AppConstants
import com.example.model.Channel
import com.example.model.DailyRecordingRule
import com.example.model.RecordingItem
import com.example.model.RecordingRetentionPolicy
import com.example.model.ScheduledRecording
import com.example.util.AppLogger
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

class RecordingRepository(private val context: Context) {

  private val prefs by lazy {
    context.getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)
  }

  fun recordingsRootDir(): File {
    val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
    return File(baseDir, "MubasherTV/Recordings").apply { mkdirs() }
  }

  fun createTargetFile(
    channel: Channel,
    programTitle: String,
    startMillis: Long,
  ): File {
    val rawChannelFolder = channel.nameEn.ifBlank { channel.nameAr }.ifBlank { channel.id }
    val safeChannelFolder = sanitizeSegment(rawChannelFolder).ifBlank { "Channel" }
    val channelDir = File(recordingsRootDir(), safeChannelFolder).apply { mkdirs() }

    val datePrefix = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date(startMillis))
    val safeProgram = sanitizeSegment(programTitle).ifBlank { "Live" }.take(48)
    return File(channelDir, "${datePrefix}_${safeProgram}.ts")
  }

  fun getRecordings(): List<RecordingItem> =
    try {
      val raw = prefs.getString(AppConstants.KEY_DVR_RECORDINGS_JSON, null)
      if (raw.isNullOrBlank()) {
        emptyList()
      } else {
        val arr = JSONArray(raw)
        val list = mutableListOf<RecordingItem>()
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          val id = obj.optString("id", "").trim()
          val filePath = obj.optString("filePath", "").trim()
          if (id.isEmpty() || filePath.isEmpty()) continue
          val file = File(filePath)
          if (!file.exists() || file.length() <= 0L) continue
          list.add(
            RecordingItem(
              id = id,
              channelId = obj.optString("channelId", ""),
              channelNameAr = obj.optString("channelNameAr", ""),
              channelNameEn = obj.optString("channelNameEn", ""),
              programTitle = obj.optString("programTitle", ""),
              filePath = filePath,
              startMillis = obj.optLong("startMillis", 0L),
              endMillis = obj.optLong("endMillis", 0L),
              durationMillis = obj.optLong("durationMillis", 0L),
              fileSizeBytes = file.length(),
              qualityLabel = obj.optString("qualityLabel", ""),
              isAutoDaily = obj.optBoolean("isAutoDaily", false),
            )
          )
        }
        list.sortedByDescending { it.startMillis }
      }
    } catch (t: Throwable) {
      AppLogger.logError("getRecordings", t)
      emptyList()
    }

  private fun saveRecordings(items: List<RecordingItem>) {
    try {
      val arr = JSONArray()
      items.forEach { item ->
        arr.put(
          JSONObject().apply {
            put("id", item.id)
            put("channelId", item.channelId)
            put("channelNameAr", item.channelNameAr)
            put("channelNameEn", item.channelNameEn)
            put("programTitle", item.programTitle)
            put("filePath", item.filePath)
            put("startMillis", item.startMillis)
            put("endMillis", item.endMillis)
            put("durationMillis", item.durationMillis)
            put("fileSizeBytes", item.fileSizeBytes)
            put("qualityLabel", item.qualityLabel)
            put("isAutoDaily", item.isAutoDaily)
          }
        )
      }
      prefs.edit().putString(AppConstants.KEY_DVR_RECORDINGS_JSON, arr.toString()).apply()
    } catch (t: Throwable) {
      AppLogger.logError("saveRecordings", t)
    }
  }

  fun addRecording(item: RecordingItem): List<RecordingItem> {
    val updated = (listOf(item) + getRecordings().filterNot { it.id == item.id })
      .sortedByDescending { it.startMillis }
    saveRecordings(updated)
    return updated
  }

  fun deleteRecording(recordingId: String): List<RecordingItem> {
    val current = getRecordings()
    val target = current.firstOrNull { it.id == recordingId }
    if (target != null) {
      runCatching {
        val file = File(target.filePath)
        if (file.exists()) file.delete()
      }
    }
    val remaining = current.filterNot { it.id == recordingId }
    saveRecordings(remaining)
    return remaining
  }

  fun purgeExpiredRecordings(nowMillis: Long = System.currentTimeMillis()): List<RecordingItem> {
    val policy = getRetentionPolicy()
    val maxAge = policy.maxAgeMillis ?: return getRecordings()
    val current = getRecordings()
    val (keep, expired) = filterExpiredRecordings(current, maxAge, nowMillis)
    if (expired.isEmpty()) return current
    expired.forEach { item ->
      runCatching {
        val file = File(item.filePath)
        if (file.exists()) file.delete()
      }
    }
    saveRecordings(keep)
    AppLogger.log("Auto-deleted ${expired.size} expired recording(s) per policy ${policy.key}")
    return keep
  }

  fun getRetentionPolicy(): RecordingRetentionPolicy =
    try {
      RecordingRetentionPolicy.fromKey(
        prefs.getString(AppConstants.KEY_DVR_RETENTION_POLICY, RecordingRetentionPolicy.OFF.key)
      )
    } catch (t: Throwable) {
      AppLogger.logError("getRetentionPolicy", t)
      RecordingRetentionPolicy.OFF
    }

  fun saveRetentionPolicy(policy: RecordingRetentionPolicy) {
    try {
      prefs.edit().putString(AppConstants.KEY_DVR_RETENTION_POLICY, policy.key).apply()
    } catch (t: Throwable) {
      AppLogger.logError("saveRetentionPolicy", t)
    }
  }

  fun getScheduledRecordings(): List<ScheduledRecording> =
    try {
      val raw = prefs.getString(AppConstants.KEY_DVR_SCHEDULED_JSON, null)
      if (raw.isNullOrBlank()) {
        emptyList()
      } else {
        val arr = JSONArray(raw)
        val list = mutableListOf<ScheduledRecording>()
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          val id = obj.optString("id", "").trim()
          val channelId = obj.optString("channelId", "").trim()
          if (id.isEmpty() || channelId.isEmpty()) continue
          list.add(
            ScheduledRecording(
              id = id,
              channelId = channelId,
              channelNameAr = obj.optString("channelNameAr", ""),
              channelNameEn = obj.optString("channelNameEn", ""),
              programTitle = obj.optString("programTitle", ""),
              programStartMillis = obj.optLong("programStartMillis", 0L),
              programEndMillis = obj.optLong("programEndMillis", 0L),
              triggerStartMillis = obj.optLong("triggerStartMillis", 0L),
              preferredQualityHeight = obj.optInt("preferredQualityHeight", 0),
              preferredQualityBitrate = obj.optInt("preferredQualityBitrate", 0),
              preferredQualityLabel = obj.optString("preferredQualityLabel", ""),
            )
          )
        }
        list.sortedBy { it.triggerStartMillis }
      }
    } catch (t: Throwable) {
      AppLogger.logError("getScheduledRecordings", t)
      emptyList()
    }

  fun saveScheduledRecordings(items: List<ScheduledRecording>) {
    try {
      val arr = JSONArray()
      items.forEach { item ->
        arr.put(
          JSONObject().apply {
            put("id", item.id)
            put("channelId", item.channelId)
            put("channelNameAr", item.channelNameAr)
            put("channelNameEn", item.channelNameEn)
            put("programTitle", item.programTitle)
            put("programStartMillis", item.programStartMillis)
            put("programEndMillis", item.programEndMillis)
            put("triggerStartMillis", item.triggerStartMillis)
            put("preferredQualityHeight", item.preferredQualityHeight)
            put("preferredQualityBitrate", item.preferredQualityBitrate)
            put("preferredQualityLabel", item.preferredQualityLabel)
          }
        )
      }
      prefs.edit().putString(AppConstants.KEY_DVR_SCHEDULED_JSON, arr.toString()).apply()
    } catch (t: Throwable) {
      AppLogger.logError("saveScheduledRecordings", t)
    }
  }

  fun addScheduledRecording(item: ScheduledRecording): List<ScheduledRecording> {
    val updated =
      (getScheduledRecordings().filterNot {
        it.id == item.id ||
          (it.channelId == item.channelId && it.programStartMillis == item.programStartMillis)
      } + item).sortedBy { it.triggerStartMillis }
    saveScheduledRecordings(updated)
    return updated
  }

  fun removeScheduledRecording(id: String): List<ScheduledRecording> {
    val updated = getScheduledRecordings().filterNot { it.id == id }
    saveScheduledRecordings(updated)
    return updated
  }

  fun getDailyRules(): List<DailyRecordingRule> =
    try {
      val raw = prefs.getString(AppConstants.KEY_DVR_DAILY_RULES_JSON, null)
      if (raw.isNullOrBlank()) {
        emptyList()
      } else {
        val arr = JSONArray(raw)
        val list = mutableListOf<DailyRecordingRule>()
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          val id = obj.optString("id", "").trim()
          val channelId = obj.optString("channelId", "").trim()
          if (id.isEmpty() || channelId.isEmpty()) continue
          list.add(
            DailyRecordingRule(
              id = id,
              channelId = channelId,
              channelNameAr = obj.optString("channelNameAr", ""),
              channelNameEn = obj.optString("channelNameEn", ""),
              programTitleQuery = obj.optString("programTitleQuery", ""),
              startTimeHhMm = obj.optString("startTimeHhMm", "20:00"),
              durationMinutes = obj.optInt("durationMinutes", 60).coerceIn(5, 360),
              enabled = obj.optBoolean("enabled", true),
            )
          )
        }
        list
      }
    } catch (t: Throwable) {
      AppLogger.logError("getDailyRules", t)
      emptyList()
    }

  fun saveDailyRules(rules: List<DailyRecordingRule>) {
    try {
      val arr = JSONArray()
      rules.forEach { rule ->
        arr.put(
          JSONObject().apply {
            put("id", rule.id)
            put("channelId", rule.channelId)
            put("channelNameAr", rule.channelNameAr)
            put("channelNameEn", rule.channelNameEn)
            put("programTitleQuery", rule.programTitleQuery)
            put("startTimeHhMm", rule.startTimeHhMm)
            put("durationMinutes", rule.durationMinutes)
            put("enabled", rule.enabled)
          }
        )
      }
      prefs.edit().putString(AppConstants.KEY_DVR_DAILY_RULES_JSON, arr.toString()).apply()
    } catch (t: Throwable) {
      AppLogger.logError("saveDailyRules", t)
    }
  }

  fun upsertDailyRule(rule: DailyRecordingRule): List<DailyRecordingRule> {
    val existing =
      getDailyRules().filterNot {
        it.id == rule.id ||
          (it.channelId == rule.channelId &&
            it.programTitleQuery.equals(rule.programTitleQuery, ignoreCase = true) &&
            it.startTimeHhMm == rule.startTimeHhMm)
      }
    val updated = existing + rule
    saveDailyRules(updated)
    return updated
  }

  fun toggleDailyRule(ruleId: String): List<DailyRecordingRule> {
    val updated = getDailyRules().map { if (it.id == ruleId) it.copy(enabled = !it.enabled) else it }
    saveDailyRules(updated)
    return updated
  }

  fun removeDailyRule(ruleId: String): List<DailyRecordingRule> {
    val updated = getDailyRules().filterNot { it.id == ruleId }
    saveDailyRules(updated)
    return updated
  }

  companion object {
    fun sanitizeSegment(raw: String): String =
      raw.trim()
        .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
        .trim('_')

    fun filterExpiredRecordings(
      recordings: List<RecordingItem>,
      maxAgeMillis: Long,
      nowMillis: Long,
    ): Pair<List<RecordingItem>, List<RecordingItem>> {
      val keep = mutableListOf<RecordingItem>()
      val expired = mutableListOf<RecordingItem>()
      recordings.forEach { item ->
        val refTime = if (item.endMillis > 0L) item.endMillis else item.startMillis
        if (refTime > 0L && nowMillis - refTime > maxAgeMillis) {
          expired.add(item)
        } else {
          keep.add(item)
        }
      }
      return keep to expired
    }
  }
}
