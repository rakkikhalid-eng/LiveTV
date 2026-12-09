package com.example.model

import com.example.i18n.AppLanguage

data class Channel(
  val number: Int,
  val id: String,
  val nameAr: String,
  val nameEn: String,
  val logoUrl: String,
  val streamUrl: String,
  val backupStreamUrl: String = "",
  val programTitle: String = "",
  val epgId: String,
  val category: String = "News",
  val country: String = "",
  val status: String = "online",
) {
  val hasPlayableStream: Boolean
    get() = streamUrl.isNotBlank() || backupStreamUrl.isNotBlank()

  fun displayName(language: AppLanguage): String =
    when (language) {
      AppLanguage.ARABIC -> nameAr.ifBlank { nameEn }
      AppLanguage.ENGLISH,
      AppLanguage.FRENCH -> nameEn.ifBlank { nameAr }
    }
}

data class PlaylistSource(
  val id: String,
  val name: String,
  val url: String,
  val isDefault: Boolean = false,
)

data class PlaylistData(
  val updatedAt: String,
  val epgUrl: String,
  val channels: List<Channel>,
)

data class MediaTrackOption(
  val id: String,
  val label: String,
  val language: String,
  val isSelected: Boolean,
  val groupIndex: Int,
  val trackIndex: Int,
  val isDisabledOption: Boolean = false,
)

data class VideoQualityOption(
  val id: String,
  val label: String,
  val height: Int,
  val bitrate: Int,
  val isSelected: Boolean,
  val groupIndex: Int,
  val trackIndex: Int,
  val isAutoOption: Boolean = false,
)

data class StreamTelemetry(
  val streamUrl: String = "",
  val resolutionLabel: String = "Adaptive HLS",
  val videoCodec: String = "H.264 / AVC",
  val audioCodec: String = "AAC",
  val bitrateLabel: String = "Auto",
  val frameRateLabel: String = "--",
  val bufferStateLabel: String = "Ready",
)

enum class DpadUpDownAction(val key: String) {
  PREV_NEXT("prev_next"),
  NEXT_PREV("next_prev"),
  OPEN_CHANNEL_LIST("open_channel_list");

  companion object {
    fun fromKey(raw: String?): DpadUpDownAction =
      entries.firstOrNull { it.key == raw } ?: PREV_NEXT
  }
}

enum class OkButtonAction(val key: String) {
  SHOW_INFO_BAR("show_info_bar"),
  OPEN_CHANNEL_LIST("open_channel_list");

  companion object {
    fun fromKey(raw: String?): OkButtonAction =
      entries.firstOrNull { it.key == raw } ?: SHOW_INFO_BAR
  }
}

data class RemotePreferences(
  val upDownAction: DpadUpDownAction = DpadUpDownAction.PREV_NEXT,
  val okAction: OkButtonAction = OkButtonAction.SHOW_INFO_BAR,
  val osdTimeoutSeconds: Int = 7,
  val uiFocusSoundEnabled: Boolean = true,
  val showPlayerTopIcons: Boolean = true,
)

enum class AppThemeMode(val key: String) {
  DEFAULT("default"),
  RECEIVER("receiver");

  companion object {
    fun fromKey(raw: String?): AppThemeMode =
      entries.firstOrNull { it.key == raw } ?: DEFAULT
  }
}
