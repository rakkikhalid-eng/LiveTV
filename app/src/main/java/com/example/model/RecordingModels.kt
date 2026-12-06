package com.example.model

enum class RecordingRetentionPolicy(
  val key: String,
  val maxAgeMillis: Long?,
) {
  OFF("off", null),
  HOURS_24("24h", 24L * 60L * 60L * 1000L),
  DAYS_3("3d", 3L * 24L * 60L * 60L * 1000L),
  DAYS_7("7d", 7L * 24L * 60L * 60L * 1000L),
  DAYS_14("14d", 14L * 24L * 60L * 60L * 1000L),
  DAYS_30("30d", 30L * 24L * 60L * 60L * 1000L);

  companion object {
    fun fromKey(raw: String?): RecordingRetentionPolicy =
      entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: OFF
  }
}

data class RecordingItem(
  val id: String,
  val channelId: String,
  val channelNameAr: String,
  val channelNameEn: String,
  val programTitle: String,
  val filePath: String,
  val startMillis: Long,
  val endMillis: Long,
  val durationMillis: Long,
  val fileSizeBytes: Long,
  val qualityLabel: String = "",
  val isAutoDaily: Boolean = false,
)

data class ScheduledRecording(
  val id: String,
  val channelId: String,
  val channelNameAr: String,
  val channelNameEn: String,
  val programTitle: String,
  val programStartMillis: Long,
  val programEndMillis: Long,
  val triggerStartMillis: Long = (programStartMillis - PRE_ROLL_MILLIS).coerceAtLeast(0L),
  val preferredQualityHeight: Int = 0,
  val preferredQualityBitrate: Int = 0,
  val preferredQualityLabel: String = "",
) {
  companion object {
    const val PRE_ROLL_MILLIS: Long = 15_000L
  }
}

data class DailyRecordingRule(
  val id: String,
  val channelId: String,
  val channelNameAr: String,
  val channelNameEn: String,
  val programTitleQuery: String,
  val startTimeHhMm: String,
  val durationMinutes: Int,
  val enabled: Boolean = true,
)

data class ActiveRecordingState(
  val channelId: String,
  val channelName: String,
  val programTitle: String,
  val qualityLabel: String,
  val startedAtMillis: Long,
  val elapsedSeconds: Long = 0L,
  val bytesWritten: Long = 0L,
  val targetEndMillis: Long? = null,
)
