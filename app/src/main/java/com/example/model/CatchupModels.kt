package com.example.model

import com.example.i18n.AppLanguage

data class CatchupChannelSource(
  val id: String,
  val nameAr: String,
  val nameEn: String,
  val nameFr: String,
  val subtitleAr: String,
  val subtitleEn: String,
  val subtitleFr: String,
  val websiteDomain: String,
  val logoUrl: String,
  val requiresAccountSettings: Boolean = false,
) {
  fun displayName(language: AppLanguage): String =
    when (language) {
      AppLanguage.ARABIC -> nameAr.ifBlank { nameEn }
      AppLanguage.FRENCH -> nameFr.ifBlank { nameEn }
      AppLanguage.ENGLISH -> nameEn.ifBlank { nameAr }
    }

  fun displaySubtitle(language: AppLanguage): String =
    when (language) {
      AppLanguage.ARABIC -> subtitleAr.ifBlank { subtitleEn }
      AppLanguage.FRENCH -> subtitleFr.ifBlank { subtitleEn }
      AppLanguage.ENGLISH -> subtitleEn.ifBlank { subtitleAr }
    }
}

data class CatchupShow(
  val id: String,
  val channelId: String,
  val titleAr: String,
  val titleEn: String,
  val titleFr: String,
  val descriptionAr: String,
  val descriptionEn: String,
  val descriptionFr: String,
  val thumbnailUrl: String = "",
  val pageUrl: String = "",
  val queryHint: String = "",
  val youtubePlaylistId: String = "",
) {
  fun displayTitle(language: AppLanguage): String =
    when (language) {
      AppLanguage.ARABIC -> titleAr.ifBlank { titleEn.ifBlank { titleFr } }
      AppLanguage.FRENCH -> titleFr.ifBlank { titleEn.ifBlank { titleAr } }
      AppLanguage.ENGLISH -> titleEn.ifBlank { titleAr.ifBlank { titleFr } }
    }

  fun displayDescription(language: AppLanguage): String =
    when (language) {
      AppLanguage.ARABIC -> descriptionAr.ifBlank { descriptionEn.ifBlank { descriptionFr } }
      AppLanguage.FRENCH -> descriptionFr.ifBlank { descriptionEn.ifBlank { descriptionAr } }
      AppLanguage.ENGLISH -> descriptionEn.ifBlank { descriptionAr.ifBlank { descriptionFr } }
    }
}

enum class CatchupSortOrder(val key: String) {
  NEWEST_FIRST("newest_first"),
  OLDEST_FIRST("oldest_first");

  companion object {
    fun fromKey(raw: String?): CatchupSortOrder =
      entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: NEWEST_FIRST
  }
}

data class CatchupEpisode(
  val id: String,
  val channelId: String,
  val showId: String,
  val showTitle: String,
  val title: String,
  val publishedDate: String,
  val publishedTimestampMs: Long = 0L,
  val durationText: String = "",
  val description: String = "",
  val thumbnailUrl: String = "",
  val sourcePageUrl: String = "",
  val directStreamUrl: String = "",
  val youtubeVideoId: String = "",
  val dailymotionVideoId: String = "",
)

data class ResolvedCatchupMedia(
  val episode: CatchupEpisode,
  val streamUrl: String,
  val backupUrl: String = "",
  val customHeaders: Map<String, String> = emptyMap(),
  val authRequired: Boolean = false,
)

data class AlJazeera360AccountState(
  val isSignedIn: Boolean = false,
  val email: String = "",
  val displayName: String = "",
  val hasAccessToken: Boolean = false,
  val hasSessionCookies: Boolean = false,
  val statusMessage: String = "",
)
