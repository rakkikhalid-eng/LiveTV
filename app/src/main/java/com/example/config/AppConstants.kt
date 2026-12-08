package com.example.config

object AppConstants {
  /**
   * Built-in default M3U playlist URL for LiveTV.
   */
  const val DEFAULT_PLAYLIST_URL =
    "https://gist.githubusercontent.com/rakki29/48dc78847aac15c0d07a38749b38c259/raw/newslive.m3u"

  const val DEFAULT_PLAYLIST_ID = "default_builtin_playlist"

  /**
   * Optional XMLTV EPG feed URL for live Current & Next programme metadata.
   */
  const val OPTIONAL_XMLTV_EPG_URL = ""
  const val DEFAULT_FRENCH_XMLTV_EPG_URL = "https://xmltvfr.fr/xmltv/xmltv_tnt.xml.gz"

  const val PREFS_NAME = "livetv_prefs"
  const val KEY_APP_LANGUAGE = "app_language"
  const val KEY_ACTIVE_PLAYLIST_ID = "active_playlist_id"
  const val KEY_DEFAULT_PLAYLIST_URL_OVERRIDE = "default_playlist_url_override"
  const val KEY_CUSTOM_PLAYLISTS_JSON = "custom_playlists_json"
  const val KEY_CHANNEL_OVERRIDES_JSON = "channel_overrides_json"
  const val KEY_CATEGORY_CHANNEL_ORDER_JSON = "category_channel_order_json"
  const val KEY_SNRT_DISCOVERED_URLS_JSON = "snrt_discovered_urls_json"
  const val KEY_SNRT_LAST_SYNC_MS = "snrt_last_sync_ms"
  const val KEY_CACHED_PLAYLIST_RAW = "cached_playlist_raw_"
  const val KEY_CACHED_EPG_XML = "cached_epg_xml"
  const val KEY_FAVORITE_CHANNEL_IDS = "favorite_channel_ids"
  const val KEY_LAST_CHANNEL_ID = "last_channel_id"
  const val KEY_DPAD_UPDOWN_MODE = "dpad_updown_mode"
  const val KEY_OK_BUTTON_ACTION = "ok_button_action"
  const val KEY_OSD_TIMEOUT_SECONDS = "osd_timeout_seconds"
  const val KEY_DOH_PROVIDER = "network_doh_provider"
  const val KEY_HLS_PROXY_URL = "network_hls_proxy_url"
  const val KEY_PROXY_FRANCE_ONLY = "network_proxy_france_only"
  const val KEY_NETWORK_PROXY_MODE = "network_proxy_mode"
  const val KEY_NETWORK_PROXY_HOST = "network_proxy_host"
  const val KEY_NETWORK_PROXY_PORT = "network_proxy_port"
  const val KEY_SELECTED_CATEGORY = "selected_category"
  const val KEY_LAST_APP_VERSION_CODE = "last_app_version_code"
  const val KEY_FRANCE_TNT_SOURCE_PRIORITY = "france_tnt_source_priority"
  const val KEY_REMEMBER_FRANCE_WORKING_URLS = "remember_france_working_urls"
  const val KEY_REMEMBERED_FRANCE_URLS_JSON = "remembered_france_urls_json"
  const val KEY_FRANCE_CHANNEL_SOURCE_OVERRIDES_JSON = "france_channel_source_overrides_json"
  const val KEY_EPG_TIMEZONE_MODE = "epg_timezone_mode"
  const val KEY_DVR_RECORDINGS_JSON = "dvr_recordings_json"
  const val KEY_DVR_SCHEDULED_JSON = "dvr_scheduled_json"
  const val KEY_DVR_DAILY_RULES_JSON = "dvr_daily_rules_json"
  const val KEY_DVR_RETENTION_POLICY = "dvr_retention_policy"
  const val KEY_UI_FOCUS_SOUND_ENABLED = "ui_focus_sound_enabled"
  const val KEY_SHOW_PLAYER_TOP_ICONS = "show_player_top_icons"
  const val KEY_SAVE_LOGOS_LOCALLY = "save_logos_locally"
  const val KEY_ALJAZEERA360_EMAIL = "aljazeera360_email"
  const val KEY_ALJAZEERA360_DISPLAY_NAME = "aljazeera360_display_name"
  const val KEY_ALJAZEERA360_TOKEN = "aljazeera360_token"
  const val KEY_ALJAZEERA360_COOKIES = "aljazeera360_cookies"
  const val KEY_CATCHUP_SORT_ORDER = "catchup_sort_order"

  const val STREAM_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

  const val DEFAULT_OSD_TIMEOUT_SECONDS = 7
  const val SIDEBAR_AUTO_HIDE_MS = 14000L
  const val MIN_TIMESHIFT_WINDOW_MS = 180_000L
  const val RECONNECT_MAX_ATTEMPTS = 4
  const val RECONNECT_BASE_DELAY_MS = 2000L
}
