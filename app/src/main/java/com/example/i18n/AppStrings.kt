package com.example.i18n

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.LayoutDirection

enum class AppLanguage(
  val code: String,
  val nativeLabel: String,
  val layoutDirection: LayoutDirection,
) {
  ENGLISH("en", "English", LayoutDirection.Ltr),
  ARABIC("ar", "العربية", LayoutDirection.Rtl),
  FRENCH("fr", "Français", LayoutDirection.Ltr);

  companion object {
    fun fromCode(code: String?): AppLanguage =
      entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: ENGLISH
  }
}

interface AppStrings {
  val appName: String
  val liveBadge: String
  val nowLabel: String
  val nextLabel: String
  val defaultCurrentProgram: String
  val defaultCurrentDesc: String
  val defaultNextProgram: String
  val defaultNextDesc: String
  val defaultUpcomingProgram: String
  val bufferingText: String
  val reconnectingText: (Int, Int) -> String
  val errorTitle: String
  val errorSubtitle: String
  val geoBlockedErrorTitle: String
  val geoBlockedErrorSubtitle: String
  val actionRetry: String
  val actionNextChannel: String
  val actionChannels: String
  val actionOpenSettings: String
  val actionPlay: String
  val actionPause: String
  val actionQuality: String
  val actionAudio: String
  val actionSubtitles: String
  val actionInfo: String
  val actionFavorite: String
  val actionEpg: String
  val actionSettings: String
  val actionClose: String
  val actionSave: String
  val actionCancel: String
  val actionDelete: String
  val actionEdit: String
  val actionAdd: String
  val playlistsTitle: String
  val defaultPlaylistName: String
  val customPlaylistsHeader: String
  val categoriesHeader: String
  val allChannelsCategory: String
  val favoritesCategory: String
  val newsCategory: String
  val snrtMarocCategory: String
  val franceTntCategory: String
  val drawerHint: String
  val epgTitle: String
  val epgSubtitle: String
  val epgTuneButton: String
  val epgScheduleHeader: String
  val epgNoSchedule: String
  val settingsTitle: String
  val settingsSubtitle: String
  val settingsTabLanguage: String
  val settingsTabChannels: String
  val settingsTabPlaylists: String
  val settingsTabNetwork: String
  val settingsTabRemote: String
  val settingsTabCatchup: String
  val settingsTabDiagnostics: String
  val networkSectionTitle: String
  val networkSectionDesc: String
  val networkDohTitle: String
  val networkDohDesc: String
  val dohSystemLabel: String
  val dohDnsSbLabel: String
  val dohCloudflareLabel: String
  val dohGoogleLabel: String
  val dohQuad9Label: String
  val networkLocalProxyTitle: String
  val networkLocalProxyDesc: String
  val proxyModeOff: String
  val proxyModeHttp: String
  val proxyModeSocks: String
  val networkLocalProxyHostLabel: String
  val networkLocalProxyHostHint: String
  val networkLocalProxyPortLabel: String
  val networkHlsProxyTitle: String
  val networkHlsProxyDesc: String
  val networkHlsProxyHint: String
  val networkProxyFranceOnlyLabel: String
  val networkProxyFranceOnlyDesc: String
  val franceSourceTitle: String
  val franceSourceDesc: String
  val franceSourceAutoTitle: String
  val franceSourceAutoDesc: String
  val franceSourceParaTvTitle: String
  val franceSourceParaTvDesc: String
  val franceSourceOfficialTitle: String
  val franceSourceOfficialDesc: String
  val franceSourceOtherTitle: String
  val franceSourceOtherDesc: String
  val rememberFranceLinksTitle: String
  val rememberFranceLinksDesc: String
  val clearRememberedFranceLinksButton: String
  val toastRememberedLinksCleared: String
  val actionClearProxy: String
  val toastNetworkSaved: String
  val toastProxyCleared: String
  val toastInvalidProxy: String
  val channelOrderTitle: String
  val channelOrderDesc: String
  val moveUpContentDesc: String
  val moveDownContentDesc: String
  val resetOrderButton: String
  val toastChannelOrderReset: String
  val languageSectionTitle: String
  val languageSectionDesc: String
  val activePlaylistUrlLabel: String
  val activePlaylistUrlHint: String
  val updateUrlButton: String
  val addPlaylistTitle: String
  val playlistNameHint: String
  val playlistUrlHint: String
  val addPlaylistButton: String
  val resetToDefaultButton: String
  val resetToDefaultDesc: String
  val editChannelsTitle: String
  val editChannelUrlDialogTitle: String
  val streamUrlHint: String
  val remoteUpDownLabel: String
  val remoteUpDownPrevNext: String
  val remoteUpDownNextPrev: String
  val remoteUpDownChannelList: String
  val remoteOkLabel: String
  val remoteOkInfoBar: String
  val remoteOkChannelList: String
  val remoteTimeoutLabel: String
  val secondsUnit: String
  val diagnosticsTitle: String
  val diagnosticsDesc: String
  val openDebugConsoleButton: String
  val refreshNowButton: String
  val versionLabel: (String) -> String
  val updateSectionTitle: String
  val updateCheckButton: String
  val updateChecking: String
  val updateUpToDate: (String) -> String
  val updateAvailable: (String) -> String
  val updateDownloadButton: String
  val updateCheckFailed: String
  val dialogQualityTitle: String
  val dialogAudioTitle: String
  val dialogSubtitlesTitle: String
  val dialogStreamInfoTitle: String
  val dialogNoQualities: String
  val qualityAutoOption: String
  val dialogNoAudio: String
  val dialogNoSubtitles: String
  val subtitleOffOption: String
  val exitDialogTitle: String
  val exitDialogMessage: String
  val exitConfirmButton: String
  val exitCancelButton: String
  val epgHourlyTitles: List<String>
  val toastPlaylistUpdated: String
  val toastPlaylistAdded: String
  val toastResetDefault: String
  val toastChannelUrlSaved: String
  val toastInvalidUrl: String
  val toastAddedFavorite: (String) -> String
  val toastRemovedFavorite: (String) -> String
  val toastFallbackLoaded: String
  val infoChannel: String
  val infoCurrentProg: String
  val infoNextProg: String
  val infoResolution: String
  val infoCodecs: String
  val infoBitrate: String
  val infoFramerate: String
  val infoBuffer: String
  val infoSource: String
  val recordingsCategory: String
  val noRecordingsMessage: String
  val recordingQualityLabel: String
  val actionRecord: String
  val actionStopRecord: String
  val recordingStartedToast: (String) -> String
  val recordingSavedToast: (String) -> String
  val recordingFailedToast: String
  val playingRecordingBadge: String
  val epgTimeZoneLabel: String
  val epgTimeZoneMorocco: String
  val epgTimeZoneGmt: String
  val epgDetailsTitle: String
  val epgScheduleRecordButton: String
  val epgCancelScheduleButton: String
  val epgDailyRecordButton: String
  val epgRemoveDailyButton: String
  val epgScheduledBadge: String
  val epgRecordedBadge: String
  val epgDailyBadge: String
  val epgPreRollHint: String
  val epgEpisodeLabel: String
  val epgCategoryLabel: String
  val updateDownloadApkButton: String
  val updateDownloadingProgress: (Int, Float, Float) -> String
  val updateInstallNowButton: String
  val updateAllowUnknownSourcesButton: String
  val updateNoApkAsset: String
  val updateInstallFailedHint: String
  val franceSourceRedgeTitle: String
  val franceSourceRedgeDesc: String
  val franceSourceVavooTitle: String
  val franceSourceVavooDesc: String
  val franceChannelOverrideTitle: String
  val franceChannelOverrideDesc: String
  val channelSourceOff: String
  val channelSourceAuto: String
  val channelSourceParaTv: String
  val channelSourceRedge: String
  val channelSourceOfficial: String
  val channelSourceVavoo: String
  val tf1GroupLabel: String
  val m6GroupLabel: String
  val franceTvGroupLabel: String
  val canalPlusGroupLabel: String
  val franceNewsGroupLabel: String
  val franceCultureSportsGroupLabel: String
  val franceSourceUncheckedHint: String
  val dvrSettingsTitle: String
  val dvrDailyRulesTitle: String
  val dvrNoDailyRules: String
  val dvrRetentionTitle: String
  val dvrRetentionOff: String
  val dvrRetention24h: String
  val dvrRetention3d: String
  val dvrRetention7d: String
  val dvrRetention14d: String
  val dvrRetention30d: String
  val dvrFolderHint: String
  val remoteFocusSoundTitle: String
  val remoteFocusSoundDesc: String
  val recPlayerBackToList: String
  val recPlayerShowControls: String
  val recPlayerRewind15s: String
  val recPlayerForward15s: String
  val recPlayerDeleteConfirm: String
  val timeshiftRewind30s: String
  val timeshiftForward30s: String
  val timeshiftGoLive: String
  val timeshiftDvrBadge: String
  val dvrServiceChannelName: String
  val dvrServiceWaitingNetwork: String
  val dvrServiceRecordingNow: (String) -> String
  val dvrServiceCompleted: (String) -> String
  val updateSignatureMismatchHint: String
  val updateUninstallOldButton: String
  val updateInstallingStatus: String
  val settingsTabPlayer: String
  val playerSettingsTitle: String
  val playerSettingsDesc: String
  val playerDurationAlways: String
  val playerTopIconsTitle: String
  val playerTopIconsDesc: String
  val timeshiftDynamicBadge: (String) -> String
  val epgWatchTimeshiftButton: String
  val epgTimeshiftBadge: String
  val updateNoReleasesPublished: String
  val settingsLogoCacheTitle: String
  val settingsLogoCacheDesc: String
  val settingsLogoCacheToggleTitle: String
  val settingsLogoCacheToggleDesc: String
  val settingsLogoCacheDownloadNow: String
  val settingsLogoCacheDownloading: String
  val settingsLogoCacheClear: String
  val settingsLogoCacheStatus: (Int, Int, String) -> String
  val toastLogosCached: (Int) -> String
  val toastLogosCleared: String
  val sidebarTimeshiftProgramsTitle: String
  val sidebarTimeshiftEmpty: String
  val sidebarTimeshiftOpenDesc: (String) -> String
  val startupUpdateTitle: String
  val startupUpdateVersionBadge: (String, String) -> String
  val startupUpdateFeaturesLabel: String
  val startupUpdateFallbackFeatures: String
  val startupUpdateAlwaysInSettingsHint: String
  val startupUpdateNowButton: String
  val startupUpdateIgnoreButton: String
  val sportsCategory: String
  val drawerCategoriesToggle: String
  val catchupMenuLabel: String
  val catchupTitle: String
  val catchupSubtitle: String
  val catchupChannelsTitle: String
  val catchupShowsTitle: String
  val catchupEpisodesTitle: String
  val catchupLoadingShows: String
  val catchupLoadingEpisodes: String
  val catchupResolvingVideo: String
  val catchupNoEpisodes: String
  val catchupPlayEpisodeButton: String
  val catchupBackToEpisodes: String
  val catchupRefreshButton: String
  val catchupEpisodeResolveFailed: String
  val catchupAuthRequiredHint: String
  val catchupAccountSettingsTooltip: (String) -> String
  val aj360AccountDialogTitle: String
  val aj360AccountDialogSubtitle: String
  val aj360AccountEmailLabel: String
  val aj360AccountPasswordLabel: String
  val aj360AccountManualSessionLabel: String
  val aj360AccountSignInButton: String
  val aj360AccountSigningIn: String
  val aj360AccountSignOutButton: String
  val aj360AccountConnectedStatus: (String) -> String
  val aj360AccountSignedOutStatus: String
  val aj360AccountInvalidInput: String
  val aj360AccountSignInSuccess: String
  val aj360AccountSignInFailed: String
  val catchupSettingsTitle: String
  val catchupSettingsDesc: String
  val aj360WebViewSignInButton: String
  val aj360WebViewDialogTitle: String
  val aj360WebViewDialogHint: String
  val aj360WebViewNotSignedIn: String
  val aj360CookiesGuideTitle: String
  val aj360CookiesGuideBody: String
  val catchupSortOrderTitle: String
  val catchupSortNewestFirst: String
  val catchupSortOldestFirst: String
  val catchupClearCacheButton: String
  val toastCatchupCacheCleared: String
  val catchupOpenSettingsButton: String
}

object AppStringsProvider {
  fun forLanguage(language: AppLanguage): AppStrings =
    when (language) {
      AppLanguage.ENGLISH -> EnglishStrings
      AppLanguage.ARABIC -> ArabicStrings
      AppLanguage.FRENCH -> FrenchStrings
    }
}

val LocalAppStrings = staticCompositionLocalOf<AppStrings> { EnglishStrings }
val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.ENGLISH }

private object EnglishStrings : AppStrings {
  override val appName = "LiveTV"
  override val liveBadge = "LIVE"
  override val nowLabel = "NOW"
  override val nextLabel = "NEXT"
  override val defaultCurrentProgram = "24/7 Live News Coverage"
  override val defaultCurrentDesc = "Breaking news bulletins, live field reports, and political & economic analysis."
  override val defaultNextProgram = "Top Headlines & Analysis"
  override val defaultNextDesc = "In-depth coverage of regional and international developments."
  override val defaultUpcomingProgram = "World News Desk"
  override val bufferingText = "Loading live stream…"
  override val reconnectingText: (Int, Int) -> String = { attempt, max -> "Stream interrupted, reconnecting ($attempt/$max)…" }
  override val errorTitle = "Unable to play channel"
  override val errorSubtitle = "The stream may be temporarily unavailable. Retry or switch to another channel."
  override val geoBlockedErrorTitle = "Channel geo-restricted (HTTP 403)"
  override val geoBlockedErrorSubtitle = "This French TNT stream requires a French/EU IP. Connect Every Proxy (Settings → Network) or a French VPN."
  override val actionRetry = "Retry"
  override val actionNextChannel = "Next Channel"
  override val actionChannels = "Channels"
  override val actionOpenSettings = "Network Settings"
  override val actionPlay = "Play"
  override val actionPause = "Pause"
  override val actionQuality = "Quality"
  override val actionAudio = "Audio"
  override val actionSubtitles = "Subtitles"
  override val actionInfo = "Info"
  override val actionFavorite = "Favorite"
  override val actionEpg = "EPG"
  override val actionSettings = "Settings"
  override val actionClose = "Close"
  override val actionSave = "Save"
  override val actionCancel = "Cancel"
  override val actionDelete = "Delete"
  override val actionEdit = "Edit"
  override val actionAdd = "Add"
  override val playlistsTitle = "Playlists"
  override val defaultPlaylistName = "Default NewsLive (Built-in)"
  override val customPlaylistsHeader = "Saved Playlists"
  override val categoriesHeader = "Categories"
  override val allChannelsCategory = "All Channels"
  override val favoritesCategory = "Favorites"
  override val newsCategory = "News"
  override val snrtMarocCategory = "Moroccan TV"
  override val franceTntCategory = "France TNT"
  override val drawerHint = "Press ▶ to return to channels"
  override val epgTitle = "TV Guide (EPG)"
  override val epgSubtitle = "Live schedule & upcoming news programs"
  override val epgTuneButton = "Watch Live"
  override val epgScheduleHeader = "Program Schedule"
  override val epgNoSchedule = "Continuous live news broadcast."
  override val settingsTitle = "Settings"
  override val settingsSubtitle = "Language, M3U playlists, network & remote preferences"
  override val settingsTabLanguage = "Language"
  override val settingsTabChannels = "Channels"
  override val settingsTabPlaylists = "Playlists"
  override val settingsTabNetwork = "Network"
  override val settingsTabRemote = "Remote"
  override val settingsTabCatchup = "Catchup"
  override val settingsTabDiagnostics = "Diagnostics"
  override val networkSectionTitle = "Connection, Encrypted DNS & HLS Proxy"
  override val networkSectionDesc = "Use DNS-over-HTTPS (DoH) to avoid ISP DNS filtering or route geo-restricted HLS streams through a Cloudflare Worker proxy."
  override val networkDohTitle = "Encrypted DNS (DoH)"
  override val networkDohDesc = "Encrypts DNS resolution inside LiveTV without affecting other apps."
  override val dohSystemLabel = "System DNS (Default)"
  override val dohDnsSbLabel = "DNS.SB — Unfiltered DoH (Recommended)"
  override val dohCloudflareLabel = "Cloudflare (1.1.1.1 DoH)"
  override val dohGoogleLabel = "Google Public DNS (8.8.8.8 DoH)"
  override val dohQuad9Label = "Quad9 Security (9.9.9.9 DoH)"
  override val networkLocalProxyTitle = "Local Proxy Service (Every Proxy)"
  override val networkLocalProxyDesc = "Share your phone VPN over Wi-Fi via Every Proxy without installing VPN on your TV Box. Enter the phone IP & port shown in Every Proxy."
  override val proxyModeOff = "Off"
  override val proxyModeHttp = "HTTP (8080)"
  override val proxyModeSocks = "SOCKS5 (1080)"
  override val networkLocalProxyHostLabel = "Proxy IP / Host"
  override val networkLocalProxyHostHint = "192.168.1.50"
  override val networkLocalProxyPortLabel = "Port"
  override val networkHlsProxyTitle = "HLS Proxy URL (Cloudflare Worker)"
  override val networkHlsProxyDesc = "Optional HTTPS relay URL (e.g. https://your-worker.workers.dev/?url=)."
  override val networkHlsProxyHint = "https://your-worker.workers.dev/?url="
  override val networkProxyFranceOnlyLabel = "Apply proxy to France TNT only"
  override val networkProxyFranceOnlyDesc = "Routes only French TNT through the proxy; keeps Moroccan & News channels direct."
  override val franceSourceTitle = "French TNT Stream Source Priority"
  override val franceSourceDesc = "Choose which source is tried first when playing French TNT channels (ParaTV GitHub, official broadcasters, or community playlists)."
  override val franceSourceAutoTitle = "Auto (Fast Race & Smart Switch — Recommended)"
  override val franceSourceAutoDesc = "Races ParaTV, official feeds, and community sources in parallel to lock onto the fastest working stream."
  override val franceSourceParaTvTitle = "ParaTV (GitHub) First → Official → Others"
  override val franceSourceParaTvDesc = "Prioritizes Paradise-91/ParaTV mirrors (ideal with Every Proxy), falling back to official & other feeds."
  override val franceSourceOfficialTitle = "Official Broadcasters First → ParaTV → Others"
  override val franceSourceOfficialDesc = "Tries official TF1/France TV/M6/ARTE feeds first (best with full VPN on device)."
  override val franceSourceOtherTitle = "Other Community Sources First → ParaTV → Official"
  override val franceSourceOtherDesc = "Prioritizes Free-TV / Schumijo / iptv-org playlists before ParaTV & official streams."
  override val rememberFranceLinksTitle = "Remember working French TNT stream links"
  override val rememberFranceLinksDesc = "Saves the fastest working stream URL per channel (separately for Proxy and Direct mode) for instant zapping."
  override val clearRememberedFranceLinksButton = "Clear Remembered Links"
  override val toastRememberedLinksCleared = "Remembered French TNT links cleared"
  override val actionClearProxy = "Clear Proxy"
  override val toastNetworkSaved = "Network settings saved"
  override val toastProxyCleared = "Proxy settings cleared"
  override val toastInvalidProxy = "Enter a valid proxy IP and port (1–65535)"
  override val channelOrderTitle = "Reorder Channels by Category"
  override val channelOrderDesc = "Select a category and move channels up or down to customize their order."
  override val moveUpContentDesc = "Move Up"
  override val moveDownContentDesc = "Move Down"
  override val resetOrderButton = "Reset Order"
  override val toastChannelOrderReset = "Category channel order restored"
  override val languageSectionTitle = "App Language"
  override val languageSectionDesc = "Switch interface language and layout direction immediately."
  override val activePlaylistUrlLabel = "Active M3U Playlist URL"
  override val activePlaylistUrlHint = "https://.../playlist.m3u"
  override val updateUrlButton = "Load URL"
  override val addPlaylistTitle = "Add Custom M3U Playlist"
  override val playlistNameHint = "Playlist name (e.g. Arabic News)"
  override val playlistUrlHint = "https://example.com/channels.m3u"
  override val addPlaylistButton = "Add Playlist"
  override val resetToDefaultButton = "Reset to Default"
  override val resetToDefaultDesc = "Restore built-in NewsLive Gist playlist and clear manual link edits."
  override val editChannelsTitle = "Edit Individual Channel Links"
  override val editChannelUrlDialogTitle = "Edit Stream URL"
  override val streamUrlHint = "https://.../stream.m3u8"
  override val remoteUpDownLabel = "Up / Down D-Pad Action (Fullscreen)"
  override val remoteUpDownPrevNext = "Standard (Up = Prev, Down = Next)"
  override val remoteUpDownNextPrev = "Inverted (Up = Next, Down = Prev)"
  override val remoteUpDownChannelList = "Open Channel List"
  override val remoteOkLabel = "OK / Center Button Action (Fullscreen)"
  override val remoteOkInfoBar = "Show Bottom InfoBar (Default)"
  override val remoteOkChannelList = "Open Channel List"
  override val remoteTimeoutLabel = "InfoBar Auto-Hide Timeout"
  override val secondsUnit = "sec"
  override val diagnosticsTitle = "Diagnostics & Playlist Sync"
  override val diagnosticsDesc = "Inspect live player logs or force reload the active playlist."
  override val openDebugConsoleButton = "Open Debug Console"
  override val refreshNowButton = "Reload Active Playlist"
  override val versionLabel: (String) -> String = { v -> "Version v$v" }
  override val updateSectionTitle = "App Updates"
  override val updateCheckButton = "Check for Updates"
  override val updateChecking = "Checking GitHub Releases…"
  override val updateUpToDate: (String) -> String = { v -> "You are on the latest version (v$v)." }
  override val updateAvailable: (String) -> String = { v -> "New version v$v is available!" }
  override val updateDownloadButton = "Open Update Page"
  override val updateCheckFailed = "Unable to check for updates right now."
  override val dialogQualityTitle = "Video Quality"
  override val dialogAudioTitle = "Audio Track"
  override val dialogSubtitlesTitle = "Subtitles / CC"
  override val dialogStreamInfoTitle = "Stream & Program Info"
  override val dialogNoQualities = "Only a single stream quality is available for this channel."
  override val qualityAutoOption = "Auto (Adaptive)"
  override val dialogNoAudio = "Default stream audio track active."
  override val dialogNoSubtitles = "No embedded subtitle tracks in this stream."
  override val subtitleOffOption = "Off"
  override val exitDialogTitle = "Exit LiveTV?"
  override val exitDialogMessage = "Are you sure you want to close the application?"
  override val exitConfirmButton = "Exit App"
  override val exitCancelButton = "Stay"
  override val epgHourlyTitles =
    listOf(
      "Midnight World Bulletin",
      "Global Markets & Energy",
      "Breaking News Night Desk",
      "Regional Affairs Report",
      "Dawn Headlines",
      "Morning Briefing",
      "Business & Finance Today",
      "Morning Panorama",
      "Mid-Morning Live Desk",
      "Press Review",
      "Middle East Focus",
      "Noon News Bulletin",
      "Economic Forum",
      "World News Hour",
      "Diplomatic Files",
      "Afternoon Headlines",
      "Live Field Reports",
      "Evening News Desk",
      "Top Headlines & Analysis",
      "Prime Time Debate",
      "International Perspectives",
      "Nightly News Harvest",
      "Late Edition Analysis",
      "24/7 Live News Coverage",
    )
  override val toastPlaylistUpdated = "Playlist updated"
  override val toastPlaylistAdded = "Custom playlist added"
  override val toastResetDefault = "Restored built-in default playlist"
  override val toastChannelUrlSaved = "Channel stream URL updated"
  override val toastInvalidUrl = "Please enter a valid http/https URL"
  override val toastAddedFavorite: (String) -> String = { name -> "Added $name to Favorites" }
  override val toastRemovedFavorite: (String) -> String = { name -> "Removed $name from Favorites" }
  override val toastFallbackLoaded = "Using built-in offline channel backup"
  override val infoChannel = "Channel"
  override val infoCurrentProg = "Current Program"
  override val infoNextProg = "Next Program"
  override val infoResolution = "Resolution"
  override val infoCodecs = "Codecs (Video / Audio)"
  override val infoBitrate = "Bitrate"
  override val infoFramerate = "Frame Rate"
  override val infoBuffer = "Buffer State"
  override val infoSource = "Stream URL"
  override val recordingsCategory = "Recordings"
  override val noRecordingsMessage = "No recordings yet. Press Record in the InfoBar or schedule programs from the TV Guide."
  override val recordingQualityLabel = "Quality"
  override val actionRecord = "Record"
  override val actionStopRecord = "Stop Rec"
  override val recordingStartedToast: (String) -> String = { name -> "Recording started: $name" }
  override val recordingSavedToast: (String) -> String = { name -> "Recording saved: $name" }
  override val recordingFailedToast = "Recording stopped — no segments captured"
  override val playingRecordingBadge = "REC"
  override val epgTimeZoneLabel = "EPG Time"
  override val epgTimeZoneMorocco = "Morocco"
  override val epgTimeZoneGmt = "GMT"
  override val epgDetailsTitle = "Program Details"
  override val epgScheduleRecordButton = "Schedule Record (-15s)"
  override val epgCancelScheduleButton = "Cancel Schedule"
  override val epgDailyRecordButton = "Auto-Record Daily"
  override val epgRemoveDailyButton = "Remove Daily Auto-Record"
  override val epgScheduledBadge = "SCHEDULED"
  override val epgRecordedBadge = "RECORDED"
  override val epgDailyBadge = "DAILY"
  override val epgPreRollHint = "Auto-recording starts 15s before broadcast using your active quality."
  override val epgEpisodeLabel = "Episode"
  override val epgCategoryLabel = "Category"
  override val updateDownloadApkButton = "Download & Install Update"
  override val updateDownloadingProgress: (Int, Float, Float) -> String = { pct, dl, tot ->
    if (tot > 0f) String.format(java.util.Locale.US, "Downloading update… %d%% (%.1f / %.1f MB)", pct, dl, tot)
    else String.format(java.util.Locale.US, "Downloading update… %.1f MB", dl)
  }
  override val updateInstallNowButton = "Install Update Now"
  override val updateAllowUnknownSourcesButton = "Allow App Installs & Retry"
  override val updateNoApkAsset = "No direct APK attached to this release yet"
  override val updateInstallFailedHint = "If Android blocks updating over an older signature, uninstall the previous build once and install v1.2+."
  override val franceSourceRedgeTitle = "Redge CDN First → ParaTV → Official"
  override val franceSourceRedgeDesc = "Prioritizes fast Redge CDN feeds (M6, W9, 6ter, ARTE) directly without needing proxy."
  override val franceSourceVavooTitle = "Vavoo First → Primary Links (Direct)"
  override val franceSourceVavooDesc = "Tries direct Vavoo French streams first (without VPN/proxy), falling back to ParaTV/Redge/Official."
  override val franceChannelOverrideTitle = "Per-Channel Stream Source (All French TNT & Canal+)"
  override val franceChannelOverrideDesc = "Pick Off (default/global), Auto, ParaTV, Redge, Official, or Vavoo per channel. Explicit sources never fall back to conflicting tiers."
  override val channelSourceOff = "Off"
  override val channelSourceAuto = "Auto"
  override val channelSourceParaTv = "ParaTV"
  override val channelSourceRedge = "Redge"
  override val channelSourceOfficial = "Official"
  override val channelSourceVavoo = "Vavoo"
  override val tf1GroupLabel = "TF1 Group"
  override val m6GroupLabel = "M6 Group"
  override val franceTvGroupLabel = "France Télévisions"
  override val canalPlusGroupLabel = "Canal+ & Cinéma"
  override val franceNewsGroupLabel = "News & Info"
  override val franceCultureSportsGroupLabel = "Culture, Sport & General"
  override val franceSourceUncheckedHint = "Unchecked: global override disabled — uses each channel's own setting or balanced default links. Tap again to uncheck any selected row."
  override val dvrSettingsTitle = "DVR Recordings & EPG Guide"
  override val dvrDailyRulesTitle = "Daily Auto-Record Rules"
  override val dvrNoDailyRules = "No daily rules yet. Open the TV Guide and select any program to enable daily auto-record."
  override val dvrRetentionTitle = "Auto-Delete Old Recordings"
  override val dvrRetentionOff = "Keep Forever"
  override val dvrRetention24h = "24 Hours"
  override val dvrRetention3d = "3 Days"
  override val dvrRetention7d = "7 Days"
  override val dvrRetention14d = "14 Days"
  override val dvrRetention30d = "30 Days"
  override val dvrFolderHint = "Saved in: Movies/LiveTV/Recordings/<ChannelName>"
  override val remoteFocusSoundTitle = "Soft Channel Navigation Tick"
  override val remoteFocusSoundDesc = "Plays a gentle acoustic click when moving between channels and menus."
  override val recPlayerBackToList = "Back to Recordings"
  override val recPlayerShowControls = "Press OK for Controls"
  override val recPlayerRewind15s = "-15s"
  override val recPlayerForward15s = "+15s"
  override val recPlayerDeleteConfirm = "Delete this recording permanently?"
  override val timeshiftRewind30s = "-30s"
  override val timeshiftForward30s = "+30s"
  override val timeshiftGoLive = "Go Live"
  override val timeshiftDvrBadge = "6h Timeshift"
  override val dvrServiceChannelName = "Scheduled DVR Recordings"
  override val dvrServiceWaitingNetwork = "Waiting for internet connection to record…"
  override val dvrServiceRecordingNow: (String) -> String = { name -> "Background Recording: $name" }
  override val dvrServiceCompleted: (String) -> String = { name -> "Scheduled recording saved: $name" }
  override val updateSignatureMismatchHint = "The installed app was signed with a different certificate (legacy build). Uninstall it once below, then install the new APK cleanly."
  override val updateUninstallOldButton = "Uninstall Old App"
  override val updateInstallingStatus = "Installing update via Android PackageInstaller…"
  override val settingsTabPlayer = "Player"
  override val playerSettingsTitle = "Player & InfoBar"
  override val playerSettingsDesc = "Configure InfoBar display duration and visibility of top corner player icons."
  override val playerDurationAlways = "Always Visible"
  override val playerTopIconsTitle = "Show Top Screen Icons & Badges"
  override val playerTopIconsDesc = "Show or hide top-corner Live/REC badges, corner hotspot, and recording player header bar."
  override val timeshiftDynamicBadge: (String) -> String = { dur -> "$dur Timeshift" }
  override val epgWatchTimeshiftButton = "Play from Timeshift"
  override val epgTimeshiftBadge = "TIMESHIFT"
  override val updateNoReleasesPublished = "No APK release published on GitHub yet. Publish a release in rakki.khalid/LiveTV."
  override val settingsLogoCacheTitle = "Local Channel Logos Cache"
  override val settingsLogoCacheDesc = "Save channel logos permanently inside device storage so channel lists open faster and work offline."
  override val settingsLogoCacheToggleTitle = "Keep channel logos on device"
  override val settingsLogoCacheToggleDesc = "Automatically saves and loads channel logos from internal device storage."
  override val settingsLogoCacheDownloadNow = "Download All Logos Now"
  override val settingsLogoCacheDownloading = "Downloading logos…"
  override val settingsLogoCacheClear = "Clear Saved Logos"
  override val settingsLogoCacheStatus: (Int, Int, String) -> String = { cached, total, size ->
    "$cached / $total logos saved on device ($size)"
  }
  override val toastLogosCached: (Int) -> String = { count -> "Saved $count channel logos on device" }
  override val toastLogosCleared = "Saved channel logos cleared"
  override val sidebarTimeshiftProgramsTitle = "Timeshift Programs"
  override val sidebarTimeshiftEmpty = "No programs in the timeshift buffer yet."
  override val sidebarTimeshiftOpenDesc: (String) -> String = { name -> "Timeshift programs for $name" }
  override val startupUpdateTitle = "New App Update Available"
  override val startupUpdateVersionBadge: (String, String) -> String = { cur, latest -> "v$cur → v$latest" }
  override val startupUpdateFeaturesLabel = "What's new in this update:"
  override val startupUpdateFallbackFeatures =
    "Performance improvements, EPG enhancements, bug fixes, and smoother TV remote navigation."
  override val startupUpdateAlwaysInSettingsHint =
    "Note: If you ignore this now, the update always remains available inside the app via Settings → Diagnostics."
  override val startupUpdateNowButton = "Update App"
  override val startupUpdateIgnoreButton = "Ignore"
  override val sportsCategory = "Sports"
  override val drawerCategoriesToggle = "Categories"
  override val catchupMenuLabel = "Catchup"
  override val catchupTitle = "Catchup & Replay"
  override val catchupSubtitle = "Famous programs & news bulletins directly in-app"
  override val catchupChannelsTitle = "Channels"
  override val catchupShowsTitle = "Programs"
  override val catchupEpisodesTitle = "Episodes & Broadcasts"
  override val catchupLoadingShows = "Loading programs…"
  override val catchupLoadingEpisodes = "Loading latest episodes…"
  override val catchupResolvingVideo = "Resolving playable video stream…"
  override val catchupNoEpisodes = "No episodes available right now. Tap Refresh to try again."
  override val catchupPlayEpisodeButton = "Play"
  override val catchupBackToEpisodes = "Back to Catchup"
  override val catchupRefreshButton = "Refresh"
  override val catchupEpisodeResolveFailed = "Could not extract a direct video stream for this episode."
  override val catchupAuthRequiredHint = "This Al Jazeera 360 video requires signing in via the small settings icon next to Al Jazeera."
  override val catchupAccountSettingsTooltip: (String) -> String = { name -> "$name account settings" }
  override val aj360AccountDialogTitle = "Al Jazeera 360 Account"
  override val aj360AccountDialogSubtitle = "Sign in to access full Al Jazeera 360 replay programs inside the app."
  override val aj360AccountEmailLabel = "Email or Username"
  override val aj360AccountPasswordLabel = "Password"
  override val aj360AccountManualSessionLabel = "Optional Session Cookie / Bearer Token"
  override val aj360AccountSignInButton = "Sign In & Save"
  override val aj360AccountSigningIn = "Signing in…"
  override val aj360AccountSignOutButton = "Sign Out"
  override val aj360AccountConnectedStatus: (String) -> String = { email -> "Connected as $email" }
  override val aj360AccountSignedOutStatus = "Not signed in (using public streams)"
  override val aj360AccountInvalidInput = "Enter your email and password (or paste a session token)."
  override val aj360AccountSignInSuccess = "Signed in to Al Jazeera 360"
  override val aj360AccountSignInFailed = "Could not sign in automatically. Try 'Sign In via Browser (WebView)' below or paste your Cookies / Token."
  override val catchupSettingsTitle = "Catchup & Channel Accounts"
  override val catchupSettingsDesc = "Manage Al Jazeera 360 login, session cookies/token, episode date sorting, and 2M / Al Jazeera replay cache."
  override val aj360WebViewSignInButton = "Sign In via Browser (WebView)"
  override val aj360WebViewDialogTitle = "Al Jazeera 360 Browser Sign-In"
  override val aj360WebViewDialogHint = "Sign in on the official page below. LiveTV automatically captures your session cookies and token once signed in."
  override val aj360WebViewNotSignedIn = "You are not signed in yet. Complete login on the page first before saving."
  override val aj360CookiesGuideTitle = "What are Cookies / Session Token & how do they work?"
  override val aj360CookiesGuideBody = "Cookies & Token act as your digital session key after signing in on aljazeera360.com. You don't need to extract them manually: tap 'Sign In via Browser (WebView)' and log in normally, or paste an 'Authorization: Bearer ...' / Cookie header from browser DevTools to keep your session unlocked inside LiveTV."
  override val catchupSortOrderTitle = "Catchup Episode Order"
  override val catchupSortNewestFirst = "Newest Episodes First (Latest Date on Page 1)"
  override val catchupSortOldestFirst = "Oldest Episodes First"
  override val catchupClearCacheButton = "Clear Catchup Cache & Refresh"
  override val toastCatchupCacheCleared = "Catchup cache cleared"
  override val catchupOpenSettingsButton = "Catchup Settings"
}

private object ArabicStrings : AppStrings {
  override val appName = "LiveTV"
  override val liveBadge = "مباشر"
  override val nowLabel = "الآن"
  override val nextLabel = "التالي"
  override val defaultCurrentProgram = "التغطية الإخبارية المباشرة"
  override val defaultCurrentDesc = "نشرات إخبارية عاجلة، تقارير ميدانية مباشرة، وتحليلات سياسية واقتصادية."
  override val defaultNextProgram = "حصاد الأخبار والتحليلات"
  override val defaultNextDesc = "متابعة شاملة لأبرز التطورات الإقليمية والدولية."
  override val defaultUpcomingProgram = "غرفة الأخبار العالمية"
  override val bufferingText = "جاري تحميل البث المباشر…"
  override val reconnectingText: (Int, Int) -> String = { attempt, max -> "انقطع البث، جاري إعادة الاتصال ($attempt/$max)…" }
  override val errorTitle = "تعذر تشغيل القناة"
  override val errorSubtitle = "قد يكون البث متوقفاً مؤقتاً. أعد المحاولة أو انتقل لقناة أخرى."
  override val geoBlockedErrorTitle = "القناة محجوبة جغرافياً (HTTP 403)"
  override val geoBlockedErrorSubtitle = "هذا البث الفرنسي متاح داخل فرنسا/أوروبا فقط. شغّل Every Proxy من الإعدادات ← الشبكة أو VPN فرنسي."
  override val actionRetry = "إعادة المحاولة"
  override val actionNextChannel = "القناة التالية"
  override val actionChannels = "القنوات"
  override val actionOpenSettings = "إعدادات الشبكة"
  override val actionPlay = "تشغيل"
  override val actionPause = "إيقاف"
  override val actionQuality = "الجودة"
  override val actionAudio = "الصوت"
  override val actionSubtitles = "الترجمة"
  override val actionInfo = "معلومات"
  override val actionFavorite = "المفضلة"
  override val actionEpg = "الدليل"
  override val actionSettings = "الإعدادات"
  override val actionClose = "إغلاق"
  override val actionSave = "حفظ"
  override val actionCancel = "إلغاء"
  override val actionDelete = "حذف"
  override val actionEdit = "تعديل"
  override val actionAdd = "إضافة"
  override val playlistsTitle = "قوائم التشغيل"
  override val defaultPlaylistName = "قائمة الأخبار الافتراضية"
  override val customPlaylistsHeader = "القوائم المحفوظة"
  override val categoriesHeader = "التصنيفات"
  override val allChannelsCategory = "جميع القنوات"
  override val favoritesCategory = "المفضلة"
  override val newsCategory = "الأخبار"
  override val snrtMarocCategory = "القنوات المغربية"
  override val franceTntCategory = "TNT الفرنسية"
  override val drawerHint = "اضغط ▶ للعودة إلى القنوات"
  override val epgTitle = "دليل البرامج (EPG)"
  override val epgSubtitle = "جدول البث المباشر والبرامج القادمة"
  override val epgTuneButton = "مشاهدة مباشرة"
  override val epgScheduleHeader = "جدول البرامج"
  override val epgNoSchedule = "بث إخباري متواصل على مدار الساعة."
  override val settingsTitle = "الإعدادات"
  override val settingsSubtitle = "اللغة، قوائم M3U، الشبكة وجهاز التحكم"
  override val settingsTabLanguage = "اللغة"
  override val settingsTabChannels = "ترتيب القنوات"
  override val settingsTabPlaylists = "القوائم"
  override val settingsTabNetwork = "الشبكة"
  override val settingsTabRemote = "الريموت"
  override val settingsTabCatchup = "كاتش أب"
  override val settingsTabDiagnostics = "التشخيص"
  override val networkSectionTitle = "الاتصال و DNS المشفر و HLS Proxy"
  override val networkSectionDesc = "استعمل DNS-over-HTTPS لتجاوز حجب المزود أو وجّه القنوات المحجوبة جغرافياً عبر رابط Cloudflare Worker."
  override val networkDohTitle = "DNS المشفّر (DoH)"
  override val networkDohDesc = "يشفّر استعلامات النطاقات داخل التطبيق دون التأثير على باقي الهاتف."
  override val dohSystemLabel = "DNS النظام (افتراضي)"
  override val dohDnsSbLabel = "DNS.SB — بدون تصفية (موصى به)"
  override val dohCloudflareLabel = "Cloudflare (1.1.1.1 DoH)"
  override val dohGoogleLabel = "Google Public DNS (8.8.8.8 DoH)"
  override val dohQuad9Label = "Quad9 Security (9.9.9.9 DoH)"
  override val networkLocalProxyTitle = "خدمة البروكسي المحلي (Every Proxy)"
  override val networkLocalProxyDesc = "شارك VPN من هاتفك عبر Every Proxy على نفس شبكة الواي فاي دون الحاجة لتطبيق VPN على البوكس. أدخل IP والمنفذ الظاهر في الهاتف."
  override val proxyModeOff = "إيقاف"
  override val proxyModeHttp = "HTTP (8080)"
  override val proxyModeSocks = "SOCKS5 (1080)"
  override val networkLocalProxyHostLabel = "عنوان IP للبروكسي"
  override val networkLocalProxyHostHint = "192.168.1.50"
  override val networkLocalProxyPortLabel = "المنفذ"
  override val networkHlsProxyTitle = "رابط HLS Proxy (Cloudflare Worker)"
  override val networkHlsProxyDesc = "رابط وساطة اختياري (مثل: https://your-worker.workers.dev/?url=)."
  override val networkHlsProxyHint = "https://your-worker.workers.dev/?url="
  override val networkProxyFranceOnlyLabel = "تطبيق البروكسي على قنوات TNT الفرنسية فقط"
  override val networkProxyFranceOnlyDesc = "يمرر القنوات الفرنسية فقط عبر البروكسي ويبقي المغربية والأخبار بالاتصال المباشر."
  override val franceSourceTitle = "أولوية مصادر البث لقنوات TNT الفرنسية"
  override val franceSourceDesc = "اختر المصدر الأول للبحث عند تشغيل القنوات الفرنسية (مطور ParaTV على GitHub، المواقع الرسمية، أو مصادر أخرى)."
  override val franceSourceAutoTitle = "تلقائي Auto (سباق سريع وتبديل ذكي — موصى به)"
  override val franceSourceAutoDesc = "يجرّب ParaTV والمصدر الرسمي والمصادر الأخرى بالتوازي ويختار أسرع رابط شغال تلقائياً."
  override val franceSourceParaTvTitle = "مطور ParaTV (GitHub) أولاً ← الرسمي ← أخرى"
  override val franceSourceParaTvDesc = "يعطي الأولوية لسيرفرات Paradise-91/ParaTV (ممتاز مع Every Proxy) ثم ينتقل للرسمي والبقية."
  override val franceSourceOfficialTitle = "المصدر الرسمي أولاً ← ParaTV ← أخرى"
  override val franceSourceOfficialDesc = "يبحث في روابط المواقع الرسمية أولاً (مناسب عند تشغيل VPN كامل على الجهاز)."
  override val franceSourceOtherTitle = "مواقع وقوائم أخرى أولاً ← ParaTV ← الرسمي"
  override val franceSourceOtherDesc = "يعطي الأولوية لقوائم Free-TV و Schumijo و iptv-org قبل ParaTV والمصدر الرسمي."
  override val rememberFranceLinksTitle = "تذكّر الروابط الشغالة للقنوات الفرنسية"
  override val rememberFranceLinksDesc = "يحفظ أسرع رابط اشتغل لكل قناة (بشكل منفصل لوضع البروكسي والوضع المباشر) لتسريع الفتح لاحقاً."
  override val clearRememberedFranceLinksButton = "مسح الروابط المحفوظة"
  override val toastRememberedLinksCleared = "تم مسح روابط القنوات الفرنسية المحفوظة"
  override val actionClearProxy = "مسح البروكسي"
  override val toastNetworkSaved = "تم حفظ إعدادات الشبكة"
  override val toastProxyCleared = "تم مسح إعدادات البروكسي"
  override val toastInvalidProxy = "يرجى إدخال عنوان IP ومنفذ صحيحين (1–65535)"
  override val channelOrderTitle = "إعادة ترتيب القنوات حسب التصنيف"
  override val channelOrderDesc = "اختر تصنيفاً ثم حرّك القنوات للأعلى أو للأسفل لترتيبها حسب رغبتك."
  override val moveUpContentDesc = "تحريك للأعلى"
  override val moveDownContentDesc = "تحريك للأسفل"
  override val resetOrderButton = "إعادة الترتيب"
  override val toastChannelOrderReset = "تمت استعادة الترتيب الافتراضي للتصنيف"
  override val languageSectionTitle = "لغة التطبيق"
  override val languageSectionDesc = "تبديل لغة الواجهة واتجاه العرض فوراً."
  override val activePlaylistUrlLabel = "رابط قائمة M3U النشطة"
  override val activePlaylistUrlHint = "https://.../playlist.m3u"
  override val updateUrlButton = "تحميل الرابط"
  override val addPlaylistTitle = "إضافة قائمة M3U مخصصة"
  override val playlistNameHint = "اسم القائمة (مثلاً: أخبار عربية)"
  override val playlistUrlHint = "https://example.com/channels.m3u"
  override val addPlaylistButton = "إضافة القائمة"
  override val resetToDefaultButton = "استعادة الافتراضي"
  override val resetToDefaultDesc = "استعادة قائمة الأخبار الافتراضية ومسح التعديلات اليدوية."
  override val editChannelsTitle = "تعديل روابط القنوات الفردية"
  override val editChannelUrlDialogTitle = "تعديل رابط البث"
  override val streamUrlHint = "https://.../stream.m3u8"
  override val remoteUpDownLabel = "وظيفة أزرار أعلى / أسفل (ملء الشاشة)"
  override val remoteUpDownPrevNext = "قياسي (أعلى = السابقة، أسفل = التالية)"
  override val remoteUpDownNextPrev = "معكوس (أعلى = التالية، أسفل = السابقة)"
  override val remoteUpDownChannelList = "فتح قائمة القنوات"
  override val remoteOkLabel = "وظيفة زر OK / المنتصف (ملء الشاشة)"
  override val remoteOkInfoBar = "إظهار شريط المعلومات السفلي (افتراضي)"
  override val remoteOkChannelList = "فتح قائمة القنوات"
  override val remoteTimeoutLabel = "مدة إخفاء شريط المعلومات تلقائياً"
  override val secondsUnit = "ثانية"
  override val diagnosticsTitle = "التشخيص ومزامنة القوائم"
  override val diagnosticsDesc = "عرض سجل الأخطاء المباشر أو إعادة تحميل القائمة النشطة."
  override val openDebugConsoleButton = "فتح سجل التشخيص"
  override val refreshNowButton = "تحديث القائمة النشطة"
  override val versionLabel: (String) -> String = { v -> "الإصدار v$v" }
  override val updateSectionTitle = "تحديث التطبيق"
  override val updateCheckButton = "التحقق من التحديثات"
  override val updateChecking = "جاري التحقق من التحديثات…"
  override val updateUpToDate: (String) -> String = { v -> "لديك أحدث إصدار (v$v)." }
  override val updateAvailable: (String) -> String = { v -> "يتوفر تحديث جديد (v$v)!" }
  override val updateDownloadButton = "فتح صفحة التحديث"
  override val updateCheckFailed = "تعذر التحقق من التحديثات حالياً."
  override val dialogQualityTitle = "جودة البث"
  override val dialogAudioTitle = "مسار الصوت"
  override val dialogSubtitlesTitle = "الترجمة (CC)"
  override val dialogStreamInfoTitle = "معلومات البث والبرنامج"
  override val dialogNoQualities = "تتوفر جودة بث واحدة فقط لهذه القناة حالياً."
  override val qualityAutoOption = "تلقائي (متكيف)"
  override val dialogNoAudio = "المسار الصوتي الافتراضي قيد التشغيل."
  override val dialogNoSubtitles = "لا تتوفر مسارات ترجمة في هذا البث."
  override val subtitleOffOption = "إيقاف"
  override val exitDialogTitle = "الخروج من LiveTV؟"
  override val exitDialogMessage = "هل تريد بالتأكيد إغلاق التطبيق والخروج؟"
  override val exitConfirmButton = "خروج"
  override val exitCancelButton = "البقاء"
  override val epgHourlyTitles =
    listOf(
      "نشرة منتصف الليل العالمية",
      "أسواق المال والطاقة",
      "غرفة الأخبار الليلية",
      "تقرير الشؤون الإقليمية",
      "عناوين الفجر الإخبارية",
      "موجز الصباح المباشر",
      "الاقتصاد والأعمال اليوم",
      "بانوراما الصباح",
      "تغطية منتصف النهار",
      "جولة الصحافة الدولية",
      "ملفات الشرق الأوسط",
      "نشرة الظهيرة الرئيسية",
      "المنتدى الاقتصادي",
      "ساعة الأخبار العالمية",
      "كواليس الدبلوماسية",
      "نشرة العصر الإخبارية",
      "تقارير المراسلين الميدانية",
      "النشرة المسائية المباشرة",
      "أبرز العناوين والتحليلات",
      "المناظرة الرئيسية",
      "رؤى دولية",
      "حصاد الأخبار اليومي",
      "قراءة في أحداث اليوم",
      "التغطية الإخبارية المباشرة",
    )
  override val toastPlaylistUpdated = "تم تحديث القائمة"
  override val toastPlaylistAdded = "تمت إضافة القائمة المخصصة"
  override val toastResetDefault = "تمت استعادة القائمة الافتراضية"
  override val toastChannelUrlSaved = "تم حفظ رابط القناة"
  override val toastInvalidUrl = "يرجى إدخال رابط http/https صحيح"
  override val toastAddedFavorite: (String) -> String = { name -> "تمت إضافة $name إلى المفضلة" }
  override val toastRemovedFavorite: (String) -> String = { name -> "تمت إزالة $name من المفضلة" }
  override val toastFallbackLoaded = "تم تحميل القائمة الاحتياطية المدمجة"
  override val infoChannel = "القناة"
  override val infoCurrentProg = "البرنامج الحالي"
  override val infoNextProg = "البرنامج التالي"
  override val infoResolution = "الدقة"
  override val infoCodecs = "الترميز"
  override val infoBitrate = "معدل البت"
  override val infoFramerate = "الإطارات"
  override val infoBuffer = "التخزين المؤقت"
  override val infoSource = "مصدر البث"
  override val recordingsCategory = "التسجيلات"
  override val noRecordingsMessage = "لا توجد تسجيلات بعد. اضغط تسجيل من شريط المعلومات أو جدول من دليل البرامج."
  override val recordingQualityLabel = "الجودة"
  override val actionRecord = "تسجيل"
  override val actionStopRecord = "إيقاف التسجيل"
  override val recordingStartedToast: (String) -> String = { name -> "بدأ التسجيل: $name" }
  override val recordingSavedToast: (String) -> String = { name -> "تم حفظ التسجيل: $name" }
  override val recordingFailedToast = "توقف التسجيل — تعذر التقاط مقاطع البث"
  override val playingRecordingBadge = "مسجّل"
  override val epgTimeZoneLabel = "توقيت الدليل"
  override val epgTimeZoneMorocco = "المغرب"
  override val epgTimeZoneGmt = "غرينتش GMT"
  override val epgDetailsTitle = "تفاصيل البرنامج"
  override val epgScheduleRecordButton = "جدولة التسجيل (قبل 15ث)"
  override val epgCancelScheduleButton = "إلغاء الجدولة"
  override val epgDailyRecordButton = "تسجيل يومي تلقائي"
  override val epgRemoveDailyButton = "إزالة التسجيل اليومي"
  override val epgScheduledBadge = "مجدول"
  override val epgRecordedBadge = "مسجل"
  override val epgDailyBadge = "يومي"
  override val epgPreRollHint = "يبدأ التسجيل تلقائياً قبل البث بـ 15 ثانية بالجودة المختارة."
  override val epgEpisodeLabel = "الحلقة"
  override val epgCategoryLabel = "الفئة"
  override val updateDownloadApkButton = "تحميل وتثبيت التحديث"
  override val updateDownloadingProgress: (Int, Float, Float) -> String = { pct, dl, tot ->
    if (tot > 0f) String.format(java.util.Locale.US, "جاري تحميل التحديث… %d%% (%.1f / %.1f MB)", pct, dl, tot)
    else String.format(java.util.Locale.US, "جاري تحميل التحديث… %.1f MB", dl)
  }
  override val updateInstallNowButton = "تثبيت التحديث الآن"
  override val updateAllowUnknownSourcesButton = "السماح بالتثبيت وإعادة المحاولة"
  override val updateNoApkAsset = "ملف APK غير مرفق بعد في هذا الإصدار"
  override val updateInstallFailedHint = "ملاحظة: إذا رفض النظام التثبيت فوق نسخة أقدم بتوقيع مختلف، احذف النسخة القديمة مرة واحدة ثم ثبّت التحديث الجديد لتعمل التحديثات الداخلية بسلاسة."
  override val franceSourceRedgeTitle = "سيرفر Redge أولاً ← ParaTV ← الرسمي"
  override val franceSourceRedgeDesc = "يعطي الأولوية لروابط Redge السريعة (M6 و W9 و 6ter و ARTE) مباشرة بدون الحاجة لبروكسي."
  override val franceSourceVavooTitle = "Vavoo أولاً ← الروابط الأساسية (مباشر)"
  override val franceSourceVavooDesc = "يجرّب بث Vavoo المباشر للقنوات الفرنسية أولاً بدون VPN أو بروكسي، مع الرجوع للروابط الأساسية عند الحاجة."
  override val franceChannelOverrideTitle = "تخصيص مصدر البث لكل قناة فرنسية"
  override val franceChannelOverrideDesc = "اختر Off (الافتراضي المتوازن)، أو Auto، أو ParaTV، أو Redge، أو رسمي، أو Vavoo لكل قناة. عند تحديد مصدر معين لن تتداخل القناة مع مصدر آخر."
  override val channelSourceOff = "Off"
  override val channelSourceAuto = "Auto"
  override val channelSourceParaTv = "ParaTV"
  override val channelSourceRedge = "Redge"
  override val channelSourceOfficial = "رسمي"
  override val channelSourceVavoo = "Vavoo"
  override val tf1GroupLabel = "مجموعة TF1"
  override val m6GroupLabel = "مجموعة M6"
  override val franceTvGroupLabel = "مجموعة France Télévisions"
  override val canalPlusGroupLabel = "باقة Canal+ والسينما"
  override val franceNewsGroupLabel = "قنوات الأخبار الفرنسية"
  override val franceCultureSportsGroupLabel = "ثقافة ورياضة ومنوعات"
  override val franceSourceUncheckedHint = "غير محدد: تم تعطيل التفضيل العام — تعمل كل قناة حسب اختيارها أو بالروابط المتوازنة. اضغط على الخيار المحدد لإلغاء تحديده."
  override val dvrSettingsTitle = "التسجيلات ودليل البرامج (DVR)"
  override val dvrDailyRulesTitle = "قواعد التسجيل اليومي التلقائي"
  override val dvrNoDailyRules = "لا توجد قواعد تسجيل يومي بعد. افتح الدليل واضغط على أي برنامج لتفعيل التسجيل اليومي."
  override val dvrRetentionTitle = "حذف التسجيلات القديمة تلقائياً"
  override val dvrRetentionOff = "بدون حذف تلقائي"
  override val dvrRetention24h = "24 ساعة"
  override val dvrRetention3d = "3 أيام"
  override val dvrRetention7d = "7 أيام"
  override val dvrRetention14d = "14 يوماً"
  override val dvrRetention30d = "30 يوماً"
  override val dvrFolderHint = "مجلد الحفظ: Movies/LiveTV/Recordings/<اسم القناة>"
  override val remoteFocusSoundTitle = "رنة خفيفة عند التنقل بين القنوات"
  override val remoteFocusSoundDesc = "تُصدر نقرة صوتية ناعمة وهادئة أثناء التحرك داخل لائحة القنوات والقوائم."
  override val recPlayerBackToList = "العودة للتسجيلات"
  override val recPlayerShowControls = "اضغط OK لإظهار التحكم"
  override val recPlayerRewind15s = "-15ث"
  override val recPlayerForward15s = "+15ث"
  override val recPlayerDeleteConfirm = "هل تريد حذف هذا التسجيل نهائياً؟"
  override val timeshiftRewind30s = "-30ث"
  override val timeshiftForward30s = "+30ث"
  override val timeshiftGoLive = "العودة للمباشر"
  override val timeshiftDvrBadge = "تايم شيفت 6س"
  override val dvrServiceChannelName = "التسجيلات المبرمجة"
  override val dvrServiceWaitingNetwork = "في انتظار اتصال الإنترنت لبدء التسجيل…"
  override val dvrServiceRecordingNow: (String) -> String = { name -> "جاري التسجيل في الخلفية: $name" }
  override val dvrServiceCompleted: (String) -> String = { name -> "تم حفظ التسجيل المبرمج: $name" }
  override val updateSignatureMismatchHint = "التطبيق المثبت حالياً يحمل توقيعاً قديماً مختلفاً عن التحديث الجديد. احذف النسخة القديمة بالزر أسفله مرة واحدة ثم أعد التثبيت لتشتغل التحديثات الداخلية تلقائياً."
  override val updateUninstallOldButton = "حذف النسخة القديمة"
  override val updateInstallingStatus = "جاري تثبيت التحديث عبر مثبت النظام…"
  override val settingsTabPlayer = "المشغل"
  override val playerSettingsTitle = "إعدادات المشغل وشريط المعلومات"
  override val playerSettingsDesc = "تحكم في مدة ظهور شريط المعلومات وإظهار أو إخفاء الأيقونات أعلى الشاشة."
  override val playerDurationAlways = "ظاهر دائماً"
  override val playerTopIconsTitle = "إظهار الأيقونات والشارات أعلى الشاشة"
  override val playerTopIconsDesc = "إظهار أو إخفاء شارة المباشر/التسجيل في الزاوية والشريط العلوي أثناء المشاهدة."
  override val timeshiftDynamicBadge: (String) -> String = { dur -> "تايم شيفت $dur" }
  override val epgWatchTimeshiftButton = "تشغيل من التايم شيفت"
  override val epgTimeshiftBadge = "تايم شيفت"
  override val updateNoReleasesPublished = "لا يوجد إصدار APK منشور على مستودع GitHub بعد. قم ببناء ونشر إصدار في المستودع أولاً."
  override val settingsLogoCacheTitle = "حفظ لوغوهات القنوات على الجهاز"
  override val settingsLogoCacheDesc = "الاحتفاظ بشعارات القنوات داخل ذاكرة الجهاز لتسريع فتح اللائحة وتخفيف التطبيق دون إعادة تحميلها في كل مرة."
  override val settingsLogoCacheToggleTitle = "الاحتفاظ باللوغوهات داخل الجهاز"
  override val settingsLogoCacheToggleDesc = "يحمّل الشعارات ويقرأها مباشرة من ذاكرة الجهاز بشكل دائم."
  override val settingsLogoCacheDownloadNow = "تحميل جميع اللوغوهات الآن"
  override val settingsLogoCacheDownloading = "جاري حفظ اللوغوهات…"
  override val settingsLogoCacheClear = "مسح اللوغوهات المحفوظة"
  override val settingsLogoCacheStatus: (Int, Int, String) -> String = { cached, total, size ->
    "المحفوظ: $cached من أصل $total لوغو ($size)"
  }
  override val toastLogosCached: (Int) -> String = { count -> "تم حفظ $count لوغو داخل الجهاز" }
  override val toastLogosCleared = "تم مسح اللوغوهات المحفوظة"
  override val sidebarTimeshiftProgramsTitle = "برامج التايم شيفت المتاحة"
  override val sidebarTimeshiftEmpty = "لا توجد برامج سابقة ضمن مدة التايم شيفت حالياً."
  override val sidebarTimeshiftOpenDesc: (String) -> String = { name -> "برامج التايم شيفت لقناة $name" }
  override val startupUpdateTitle = "تحديث جديد متاح لتطبيق LiveTV"
  override val startupUpdateVersionBadge: (String, String) -> String = { cur, latest -> "v$cur ← v$latest" }
  override val startupUpdateFeaturesLabel = "ميزات التحديث الجديد:"
  override val startupUpdateFallbackFeatures =
    "تحسينات في الأداء ودليل البرامج وإصلاحات للأخطاء مع تحكم أفضل بأزرار الريموت."
  override val startupUpdateAlwaysInSettingsHint =
    "ملاحظة: إذا اخترت التجاهل الآن، سيبقى التحديث متاحاً دائماً داخل التطبيق عبر الإعدادات ← التشخيص."
  override val startupUpdateNowButton = "تحديث التطبيق"
  override val startupUpdateIgnoreButton = "تجاهل"
  override val sportsCategory = "الرياضية"
  override val drawerCategoriesToggle = "كاتغوري"
  override val catchupMenuLabel = "كاتش أب"
  override val catchupTitle = "كاتش أب (برامج وإعادات)"
  override val catchupSubtitle = "أشهر برامج القنوات ونشرات الأخبار بالتشغيل المباشر داخل التطبيق"
  override val catchupChannelsTitle = "القنوات"
  override val catchupShowsTitle = "البرامج"
  override val catchupEpisodesTitle = "الحلقات والنشرات"
  override val catchupLoadingShows = "جاري جلب البرامج…"
  override val catchupLoadingEpisodes = "جاري جلب أحدث الحلقات من الموقع الرسمي…"
  override val catchupResolvingVideo = "جاري تجهيز رابط الفيديو للتشغيل…"
  override val catchupNoEpisodes = "لا توجد حلقات متاحة حالياً. اضغط على تحديث للمحاولة مجدداً."
  override val catchupPlayEpisodeButton = "تشغيل"
  override val catchupBackToEpisodes = "العودة إلى كاتش أب"
  override val catchupRefreshButton = "تحديث"
  override val catchupEpisodeResolveFailed = "تعذر استخراج رابط الفيديو المباشر لهذه الحلقة."
  override val catchupAuthRequiredHint = "هذا الفيديو على الجزيرة 360 يتطلب تسجيل الدخول عبر أيقونة الإعدادات الصغيرة بجانب قناة الجزيرة."
  override val catchupAccountSettingsTooltip: (String) -> String = { name -> "إعدادات حساب $name" }
  override val aj360AccountDialogTitle = "حساب الجزيرة 360 (Al Jazeera 360)"
  override val aj360AccountDialogSubtitle = "سجّل الدخول بحسابك لفتح برامج وحلقات الجزيرة 360 داخل التطبيق."
  override val aj360AccountEmailLabel = "البريد الإلكتروني أو اسم المستخدم"
  override val aj360AccountPasswordLabel = "كلمة المرور"
  override val aj360AccountManualSessionLabel = "أو ألصق Session Cookie / Bearer Token (اختياري)"
  override val aj360AccountSignInButton = "تسجيل الدخول وحفظ الجلسة"
  override val aj360AccountSigningIn = "جاري تسجيل الدخول…"
  override val aj360AccountSignOutButton = "تسجيل الخروج"
  override val aj360AccountConnectedStatus: (String) -> String = { email -> "متصل بالحساب: $email" }
  override val aj360AccountSignedOutStatus = "غير مسجل الدخول (يعمل بالبث العام المتاح)"
  override val aj360AccountInvalidInput = "يرجى إدخال البريد الإلكتروني وكلمة المرور أو لصق رمز الجلسة."
  override val aj360AccountSignInSuccess = "تم تسجيل الدخول في الجزيرة 360 بنجاح"
  override val aj360AccountSignInFailed = "تعذر تسجيل الدخول المباشر. جرّب زر 'الدخول عبر المتصفح (WebView)' أدناه أو ألصق الكوكيز/التوكن."
  override val catchupSettingsTitle = "إعدادات كاتش أب وحسابات القنوات"
  override val catchupSettingsDesc = "إدارة حساب الجزيرة 360، الكوكيز وجلسة الدخول، وترتيب حلقات دوزيم والجزيرة حسب أحدث تاريخ."
  override val aj360WebViewSignInButton = "الدخول عبر المتصفح (WebView)"
  override val aj360WebViewDialogTitle = "تسجيل الدخول في الجزيرة 360"
  override val aj360WebViewDialogHint = "سجّل الدخول بحسابك في الصفحة الرسمية أسفله، وسيقوم التطبيق تلقائياً بالتقاط الكوكيز والتوكن فور إتمام الدخول."
  override val aj360WebViewNotSignedIn = "لم يتم إتمام تسجيل الدخول بعد! أكمل إدخال بريدك وكلمة السر في الصفحة أولاً قبل الحفظ."
  override val aj360CookiesGuideTitle = "ما دور خانة الكوكيز (Cookies / Token) وكيف تستغلها؟"
  override val aj360CookiesGuideBody = "الكوكيز (Cookies) أو رمز الجلسة (Bearer Token) هما بطاقة الدخول المؤقتة التي يثبت بها الموقع أنك مسجّل بحسابك دون الحاجة لإعادة إدخال كلمة المرور. أسهل طريقة: اضغط زر 'الدخول عبر المتصفح (WebView)' وسجّل دخولك مرة واحدة ليلتقطها التطبيق تلقائياً، أو انسخ Cookie / Token من متصفح الحاسوب (F12 → Network/Storage) وألصقه هنا لفتح جميع حلقات وبرامج الجزيرة 360."
  override val catchupSortOrderTitle = "ترتيب حلقات كاتش أب (2M والجزيرة)"
  override val catchupSortNewestFirst = "الأحدث أولاً (آخر الحلقات في الصفحة الأولى)"
  override val catchupSortOldestFirst = "الأقدم أولاً"
  override val catchupClearCacheButton = "مسح ذاكرة كاتش أب وتحديث الحلقات"
  override val toastCatchupCacheCleared = "تم مسح ذاكرة كاتش أب وإعادة الجلب"
  override val catchupOpenSettingsButton = "فتح إعدادات كاتش أب"
}

private object FrenchStrings : AppStrings {
  override val appName = "LiveTV"
  override val liveBadge = "DIRECT"
  override val nowLabel = "EN COURS"
  override val nextLabel = "SUIVANT"
  override val defaultCurrentProgram = "Information en direct 24/7"
  override val defaultCurrentDesc = "Flashs d'information, reportages sur le terrain et analyses politiques et économiques."
  override val defaultNextProgram = "Titres et analyses"
  override val defaultNextDesc = "Couverture approfondie de l'actualité régionale et internationale."
  override val defaultUpcomingProgram = "Journal du monde"
  override val bufferingText = "Chargement du flux en direct…"
  override val reconnectingText: (Int, Int) -> String = { attempt, max -> "Flux interrompu, reconnexion ($attempt/$max)…" }
  override val errorTitle = "Lecture impossible"
  override val errorSubtitle = "Le flux est peut-être indisponible. Réessayez ou changez de chaîne."
  override val geoBlockedErrorTitle = "Chaîne géo-restreinte (HTTP 403)"
  override val geoBlockedErrorSubtitle = "Ce flux TNT exige une IP France/UE. Configurez Every Proxy dans Paramètres → Réseau ou un VPN français."
  override val actionRetry = "Réessayer"
  override val actionNextChannel = "Chaîne suivante"
  override val actionChannels = "Chaînes"
  override val actionOpenSettings = "Paramètres réseau"
  override val actionPlay = "Lire"
  override val actionPause = "Pause"
  override val actionQuality = "Qualité"
  override val actionAudio = "Audio"
  override val actionSubtitles = "Sous-titres"
  override val actionInfo = "Infos"
  override val actionFavorite = "Favori"
  override val actionEpg = "Guide TV"
  override val actionSettings = "Paramètres"
  override val actionClose = "Fermer"
  override val actionSave = "Enregistrer"
  override val actionCancel = "Annuler"
  override val actionDelete = "Supprimer"
  override val actionEdit = "Modifier"
  override val actionAdd = "Ajouter"
  override val playlistsTitle = "Listes M3U"
  override val defaultPlaylistName = "NewsLive par défaut"
  override val customPlaylistsHeader = "Listes enregistrées"
  override val categoriesHeader = "Catégories"
  override val allChannelsCategory = "Toutes les chaînes"
  override val favoritesCategory = "Favoris"
  override val newsCategory = "Actualités"
  override val snrtMarocCategory = "Chaînes Maroc"
  override val franceTntCategory = "TNT France"
  override val drawerHint = "Appuyez sur ▶ pour revenir aux chaînes"
  override val epgTitle = "Guide TV (EPG)"
  override val epgSubtitle = "Programmes en cours et à venir"
  override val epgTuneButton = "Regarder"
  override val epgScheduleHeader = "Grille des programmes"
  override val epgNoSchedule = "Diffusion d'actualités en continu."
  override val settingsTitle = "Paramètres"
  override val settingsSubtitle = "Langue, listes M3U, réseau et télécommande"
  override val settingsTabLanguage = "Langue"
  override val settingsTabChannels = "Chaînes"
  override val settingsTabPlaylists = "Listes"
  override val settingsTabNetwork = "Réseau"
  override val settingsTabRemote = "Télécommande"
  override val settingsTabCatchup = "Replay"
  override val settingsTabDiagnostics = "Diagnostic"
  override val networkSectionTitle = "Connexion, DNS chiffré (DoH) & Proxy HLS"
  override val networkSectionDesc = "Utilisez DNS-over-HTTPS pour éviter le filtrage FAI ou passez par un Cloudflare Worker pour les flux géo-bloqués."
  override val networkDohTitle = "DNS chiffré (DoH)"
  override val networkDohDesc = "Chiffre la résolution DNS dans l'application avec repli automatique."
  override val dohSystemLabel = "DNS du système (Par défaut)"
  override val dohDnsSbLabel = "DNS.SB — sans filtrage (Recommandé)"
  override val dohCloudflareLabel = "Cloudflare (1.1.1.1 DoH)"
  override val dohGoogleLabel = "Google Public DNS (8.8.8.8 DoH)"
  override val dohQuad9Label = "Quad9 Security (9.9.9.9 DoH)"
  override val networkLocalProxyTitle = "Service Proxy local (Every Proxy)"
  override val networkLocalProxyDesc = "Partagez le VPN du téléphone en Wi-Fi via Every Proxy sans VPN sur la box TV. Saisissez l'IP et le port affichés sur le téléphone."
  override val proxyModeOff = "Désactivé"
  override val proxyModeHttp = "HTTP (8080)"
  override val proxyModeSocks = "SOCKS5 (1080)"
  override val networkLocalProxyHostLabel = "IP / Hôte du proxy"
  override val networkLocalProxyHostHint = "192.168.1.50"
  override val networkLocalProxyPortLabel = "Port"
  override val networkHlsProxyTitle = "HLS Proxy URL (Cloudflare Worker)"
  override val networkHlsProxyDesc = "Relais HTTPS optionnel (ex. https://your-worker.workers.dev/?url=)."
  override val networkHlsProxyHint = "https://your-worker.workers.dev/?url="
  override val networkProxyFranceOnlyLabel = "Appliquer uniquement à TNT France"
  override val networkProxyFranceOnlyDesc = "Passe uniquement la TNT France par le proxy ; garde Maroc & News en direct."
  override val franceSourceTitle = "Priorité des sources TNT France"
  override val franceSourceDesc = "Choisissez la source testée en premier pour les chaînes TNT françaises (ParaTV GitHub, diffuseurs officiels ou listes tierces)."
  override val franceSourceAutoTitle = "Auto (Test rapide & bascule intelligente — Recommandé)"
  override val franceSourceAutoDesc = "Teste ParaTV, les flux officiels et les autres sources en parallèle pour retenir le plus rapide."
  override val franceSourceParaTvTitle = "ParaTV (GitHub) en premier → Officiel → Autres"
  override val franceSourceParaTvDesc = "Priorise les flux Paradise-91/ParaTV (idéal avec Every Proxy), puis bascule sur l'officiel et autres."
  override val franceSourceOfficialTitle = "Officiel en premier → ParaTV → Autres"
  override val franceSourceOfficialDesc = "Privilégie les flux officiels (TF1/France TV/M6/ARTE), idéal avec un VPN direct sur l'appareil."
  override val franceSourceOtherTitle = "Autres sources en premier → ParaTV → Officiel"
  override val franceSourceOtherDesc = "Priorise les listes Free-TV / Schumijo / iptv-org avant ParaTV et les flux officiels."
  override val rememberFranceLinksTitle = "Mémoriser les liens TNT fonctionnels"
  override val rememberFranceLinksDesc = "Sauvegarde le dernier flux fonctionnel par chaîne (séparément pour Proxy et Direct) pour un zapping instantané."
  override val clearRememberedFranceLinksButton = "Effacer les liens mémorisés"
  override val toastRememberedLinksCleared = "Liens TNT mémorisés effacés"
  override val actionClearProxy = "Effacer le proxy"
  override val toastNetworkSaved = "Paramètres réseau enregistrés"
  override val toastProxyCleared = "Paramètres proxy effacés"
  override val toastInvalidProxy = "Veuillez saisir une IP et un port valides (1–65535)"
  override val channelOrderTitle = "Réorganiser les chaînes par catégorie"
  override val channelOrderDesc = "Choisissez une catégorie puis déplacez les chaînes vers le haut ou le bas."
  override val moveUpContentDesc = "Monter"
  override val moveDownContentDesc = "Descendre"
  override val resetOrderButton = "Réinitialiser"
  override val toastChannelOrderReset = "Ordre de la catégorie réinitialisé"
  override val languageSectionTitle = "Langue de l'application"
  override val languageSectionDesc = "Changer la langue et la direction de l'interface instantanément."
  override val activePlaylistUrlLabel = "URL de la liste M3U active"
  override val activePlaylistUrlHint = "https://.../playlist.m3u"
  override val updateUrlButton = "Charger"
  override val addPlaylistTitle = "Ajouter une liste M3U"
  override val playlistNameHint = "Nom de la liste (ex. Actu Arabe)"
  override val playlistUrlHint = "https://example.com/channels.m3u"
  override val addPlaylistButton = "Ajouter"
  override val resetToDefaultButton = "Réinitialiser par défaut"
  override val resetToDefaultDesc = "Restaurer la liste Gist NewsLive et effacer les liens modifiés."
  override val editChannelsTitle = "Modifier les liens des chaînes"
  override val editChannelUrlDialogTitle = "Modifier l'URL du flux"
  override val streamUrlHint = "https://.../stream.m3u8"
  override val remoteUpDownLabel = "Touche Haut / Bas (Plein écran)"
  override val remoteUpDownPrevNext = "Standard (Haut = Préc., Bas = Suiv.)"
  override val remoteUpDownNextPrev = "Inversé (Haut = Suiv., Bas = Préc.)"
  override val remoteUpDownChannelList = "Ouvrir la liste des chaînes"
  override val remoteOkLabel = "Bouton OK / Centre (Plein écran)"
  override val remoteOkInfoBar = "Afficher la barre d'infos (Par défaut)"
  override val remoteOkChannelList = "Ouvrir la liste des chaînes"
  override val remoteTimeoutLabel = "Délai de masquage de la barre d'infos"
  override val secondsUnit = "sec"
  override val diagnosticsTitle = "Diagnostic et synchronisation"
  override val diagnosticsDesc = "Consulter les journaux en direct ou recharger la liste active."
  override val openDebugConsoleButton = "Console de débogage"
  override val refreshNowButton = "Recharger la liste active"
  override val versionLabel: (String) -> String = { v -> "Version v$v" }
  override val updateSectionTitle = "Mises à jour"
  override val updateCheckButton = "Vérifier les mises à jour"
  override val updateChecking = "Vérification en cours…"
  override val updateUpToDate: (String) -> String = { v -> "Vous utilisez déjà la dernière version (v$v)." }
  override val updateAvailable: (String) -> String = { v -> "Nouvelle version v$v disponible !" }
  override val updateDownloadButton = "Ouvrir le téléchargement"
  override val updateCheckFailed = "Impossible de vérifier les mises à jour."
  override val dialogQualityTitle = "Qualité vidéo"
  override val dialogAudioTitle = "Piste audio"
  override val dialogSubtitlesTitle = "Sous-titres (CC)"
  override val dialogStreamInfoTitle = "Infos flux et programme"
  override val dialogNoQualities = "Une seule qualité de flux est disponible pour cette chaîne."
  override val qualityAutoOption = "Auto (Adaptatif)"
  override val dialogNoAudio = "Piste audio par défaut active."
  override val dialogNoSubtitles = "Aucun sous-titre disponible dans ce flux."
  override val subtitleOffOption = "Désactivés"
  override val exitDialogTitle = "Quitter LiveTV ?"
  override val exitDialogMessage = "Voulez-vous vraiment fermer l'application ?"
  override val exitConfirmButton = "Quitter"
  override val exitCancelButton = "Rester"
  override val epgHourlyTitles =
    listOf(
      "Journal de minuit",
      "Marchés et énergie",
      "Édition de la nuit",
      "Focus régional",
      "Titres de l'aube",
      "Matinale en direct",
      "Économie et finance",
      "Panorama du matin",
      "Direct de la mi-journée",
      "Revue de presse",
      "Moyen-Orient en direct",
      "Journal de midi",
      "Forum économique",
      "Heure d'info mondiale",
      "Dossiers diplomatiques",
      "Flash de l'après-midi",
      "Reportages sur le terrain",
      "Journal du soir",
      "Titres et analyses",
      "Grand débat du soir",
      "Regards internationaux",
      "Le grand journal",
      "Édition tardive",
      "Information en direct 24/7",
    )
  override val toastPlaylistUpdated = "Liste mise à jour"
  override val toastPlaylistAdded = "Liste personnalisée ajoutée"
  override val toastResetDefault = "Liste par défaut restaurée"
  override val toastChannelUrlSaved = "Lien de la chaîne enregistré"
  override val toastInvalidUrl = "Veuillez saisir une URL http/https valide"
  override val toastAddedFavorite: (String) -> String = { name -> "$name ajoutée aux favoris" }
  override val toastRemovedFavorite: (String) -> String = { name -> "$name retirée des favoris" }
  override val toastFallbackLoaded = "Liste de secours locale chargée"
  override val infoChannel = "Chaîne"
  override val infoCurrentProg = "Programme en cours"
  override val infoNextProg = "Programme suivant"
  override val infoResolution = "Résolution"
  override val infoCodecs = "Codecs"
  override val infoBitrate = "Débit"
  override val infoFramerate = "Images/sec"
  override val infoBuffer = "Mémoire tampon"
  override val infoSource = "Source"
  override val recordingsCategory = "Enregistrements"
  override val noRecordingsMessage = "Aucun enregistrement. Appuyez sur Enregistrer ou programmez depuis le Guide TV."
  override val recordingQualityLabel = "Qualité"
  override val actionRecord = "Enregistrer"
  override val actionStopRecord = "Arrêter"
  override val recordingStartedToast: (String) -> String = { name -> "Enregistrement démarré : $name" }
  override val recordingSavedToast: (String) -> String = { name -> "Enregistrement sauvegardé : $name" }
  override val recordingFailedToast = "Enregistrement arrêté — aucun segment capturé"
  override val playingRecordingBadge = "ENR"
  override val epgTimeZoneLabel = "Fuseau EPG"
  override val epgTimeZoneMorocco = "Maroc"
  override val epgTimeZoneGmt = "GMT"
  override val epgDetailsTitle = "Détails du programme"
  override val epgScheduleRecordButton = "Programmer (-15s)"
  override val epgCancelScheduleButton = "Annuler la programmation"
  override val epgDailyRecordButton = "Enreg. quotidien auto"
  override val epgRemoveDailyButton = "Supprimer enreg. quotidien"
  override val epgScheduledBadge = "PROGRAMMÉ"
  override val epgRecordedBadge = "ENREGISTRÉ"
  override val epgDailyBadge = "QUOTIDIEN"
  override val epgPreRollHint = "L'enregistrement démarre 15 s avant la diffusion avec la qualité active."
  override val epgEpisodeLabel = "Épisode"
  override val epgCategoryLabel = "Catégorie"
  override val updateDownloadApkButton = "Télécharger et installer"
  override val updateDownloadingProgress: (Int, Float, Float) -> String = { pct, dl, tot ->
    if (tot > 0f) String.format(java.util.Locale.US, "Téléchargement… %d%% (%.1f / %.1f Mo)", pct, dl, tot)
    else String.format(java.util.Locale.US, "Téléchargement… %.1f Mo", dl)
  }
  override val updateInstallNowButton = "Installer maintenant"
  override val updateAllowUnknownSourcesButton = "Autoriser l'installation"
  override val updateNoApkAsset = "Aucun fichier APK direct dans cette version"
  override val updateInstallFailedHint = "Si Android refuse la mise à jour sur une ancienne signature, désinstallez l'ancienne version une fois avant d'installer la v1.2+."
  override val franceSourceRedgeTitle = "CDN Redge d'abord → ParaTV → Officiel"
  override val franceSourceRedgeDesc = "Priorise les flux Redge (M6, W9, 6ter, ARTE) en direct sans proxy."
  override val franceSourceVavooTitle = "Vavoo d'abord → Sources principales (Direct)"
  override val franceSourceVavooDesc = "Privilégie les flux directs Vavoo sans VPN ni proxy, avec bascule sur ParaTV/Redge/Officiel."
  override val franceChannelOverrideTitle = "Source par chaîne (TNT & Canal+)"
  override val franceChannelOverrideDesc = "Choisissez Off (équilibré), Auto, ParaTV, Redge, Officiel ou Vavoo par chaîne sans conflit avec d'autres sources."
  override val channelSourceOff = "Off"
  override val channelSourceAuto = "Auto"
  override val channelSourceParaTv = "ParaTV"
  override val channelSourceRedge = "Redge"
  override val channelSourceOfficial = "Officiel"
  override val channelSourceVavoo = "Vavoo"
  override val tf1GroupLabel = "Groupe TF1"
  override val m6GroupLabel = "Groupe M6"
  override val franceTvGroupLabel = "France Télévisions"
  override val canalPlusGroupLabel = "Canal+ & Cinéma"
  override val franceNewsGroupLabel = "Chaînes d'information"
  override val franceCultureSportsGroupLabel = "Culture, Sport & Général"
  override val franceSourceUncheckedHint = "Décoché : aucune priorité globale forcée — utilise le choix par chaîne ou les liens équilibrés. Appuyez à nouveau pour décocher."
  override val dvrSettingsTitle = "Enregistrements DVR & Guide TV"
  override val dvrDailyRulesTitle = "Règles d'enregistrement quotidien"
  override val dvrNoDailyRules = "Aucune règle quotidienne. Ouvrez le Guide TV et sélectionnez un programme."
  override val dvrRetentionTitle = "Suppression auto des enregistrements"
  override val dvrRetentionOff = "Conserver toujours"
  override val dvrRetention24h = "24 heures"
  override val dvrRetention3d = "3 jours"
  override val dvrRetention7d = "7 jours"
  override val dvrRetention14d = "14 jours"
  override val dvrRetention30d = "30 jours"
  override val dvrFolderHint = "Dossier : Movies/LiveTV/Recordings/<Chaîne>"
  override val remoteFocusSoundTitle = "Son doux de navigation"
  override val remoteFocusSoundDesc = "Émet un léger clic discret lors du déplacement dans la liste des chaînes."
  override val recPlayerBackToList = "Retour aux enregistrements"
  override val recPlayerShowControls = "Appuyez sur OK pour les contrôles"
  override val recPlayerRewind15s = "-15s"
  override val recPlayerForward15s = "+15s"
  override val recPlayerDeleteConfirm = "Supprimer définitivement cet enregistrement ?"
  override val timeshiftRewind30s = "-30s"
  override val timeshiftForward30s = "+30s"
  override val timeshiftGoLive = "Direct"
  override val timeshiftDvrBadge = "Timeshift 6h"
  override val dvrServiceChannelName = "Enregistrements programmés"
  override val dvrServiceWaitingNetwork = "En attente d'Internet pour enregistrer…"
  override val dvrServiceRecordingNow: (String) -> String = { name -> "Enregistrement en arrière-plan : $name" }
  override val dvrServiceCompleted: (String) -> String = { name -> "Enregistrement programmé sauvegardé : $name" }
  override val updateSignatureMismatchHint = "L'application installée possède une ancienne signature différente. Désinstallez-la une fois ci-dessous avant d'installer la nouvelle version."
  override val updateUninstallOldButton = "Désinstaller l'ancienne version"
  override val updateInstallingStatus = "Installation de la mise à jour en cours…"
  override val settingsTabPlayer = "Lecteur"
  override val playerSettingsTitle = "Lecteur & Barre d'infos"
  override val playerSettingsDesc = "Réglez la durée d'affichage de la barre d'infos et les icônes supérieures."
  override val playerDurationAlways = "Toujours visible"
  override val playerTopIconsTitle = "Afficher les icônes en haut de l'écran"
  override val playerTopIconsDesc = "Afficher ou masquer les badges Direct/ENR et la barre supérieure du lecteur."
  override val timeshiftDynamicBadge: (String) -> String = { dur -> "Timeshift $dur" }
  override val epgWatchTimeshiftButton = "Lire en Timeshift"
  override val epgTimeshiftBadge = "TIMESHIFT"
  override val updateNoReleasesPublished = "Aucune version APK publiée sur GitHub pour le moment."
  override val settingsLogoCacheTitle = "Logos des chaînes hors ligne"
  override val settingsLogoCacheDesc = "Enregistre les logos sur l'appareil pour accélérer l'interface et éviter de les recharger à chaque ouverture."
  override val settingsLogoCacheToggleTitle = "Conserver les logos sur l'appareil"
  override val settingsLogoCacheToggleDesc = "Sauvegarde et charge automatiquement les logos depuis le stockage interne."
  override val settingsLogoCacheDownloadNow = "Télécharger tous les logos"
  override val settingsLogoCacheDownloading = "Téléchargement des logos…"
  override val settingsLogoCacheClear = "Effacer les logos"
  override val settingsLogoCacheStatus: (Int, Int, String) -> String = { cached, total, size ->
    "$cached / $total logos enregistrés ($size)"
  }
  override val toastLogosCached: (Int) -> String = { count -> "$count logos enregistrés sur l'appareil" }
  override val toastLogosCleared = "Logos enregistrés effacés"
  override val sidebarTimeshiftProgramsTitle = "Programmes en Timeshift"
  override val sidebarTimeshiftEmpty = "Aucun programme dans le buffer Timeshift pour le moment."
  override val sidebarTimeshiftOpenDesc: (String) -> String = { name -> "Programmes Timeshift de $name" }
  override val startupUpdateTitle = "Nouvelle mise à jour disponible"
  override val startupUpdateVersionBadge: (String, String) -> String = { cur, latest -> "v$cur → v$latest" }
  override val startupUpdateFeaturesLabel = "Nouveautés de cette mise à jour :"
  override val startupUpdateFallbackFeatures =
    "Améliorations de performance, guide des programmes enrichi, correctifs et navigation télécommande optimisée."
  override val startupUpdateAlwaysInSettingsHint =
    "Remarque : si vous ignorez maintenant, la mise à jour reste toujours disponible dans Paramètres → Diagnostics."
  override val startupUpdateNowButton = "Mettre à jour"
  override val startupUpdateIgnoreButton = "Ignorer"
  override val sportsCategory = "Sport"
  override val drawerCategoriesToggle = "Catégories"
  override val catchupMenuLabel = "Replay"
  override val catchupTitle = "Replay & Émissions"
  override val catchupSubtitle = "Émissions populaires et journaux en lecture directe dans l'app"
  override val catchupChannelsTitle = "Chaînes"
  override val catchupShowsTitle = "Émissions"
  override val catchupEpisodesTitle = "Épisodes & Journaux"
  override val catchupLoadingShows = "Chargement des émissions…"
  override val catchupLoadingEpisodes = "Chargement des derniers épisodes…"
  override val catchupResolvingVideo = "Préparation du flux vidéo…"
  override val catchupNoEpisodes = "Aucun épisode disponible pour le moment. Appuyez sur Actualiser."
  override val catchupPlayEpisodeButton = "Lire"
  override val catchupBackToEpisodes = "Retour au Replay"
  override val catchupRefreshButton = "Actualiser"
  override val catchupEpisodeResolveFailed = "Impossible d'extraire un flux vidéo direct pour cet épisode."
  override val catchupAuthRequiredHint = "Cette vidéo Al Jazeera 360 nécessite une connexion via la petite icône paramètres à côté d'Al Jazeera."
  override val catchupAccountSettingsTooltip: (String) -> String = { name -> "Paramètres du compte $name" }
  override val aj360AccountDialogTitle = "Compte Al Jazeera 360"
  override val aj360AccountDialogSubtitle = "Connectez-vous pour lire les programmes Al Jazeera 360 directement dans l'application."
  override val aj360AccountEmailLabel = "E-mail ou identifiant"
  override val aj360AccountPasswordLabel = "Mot de passe"
  override val aj360AccountManualSessionLabel = "Cookie de session / Bearer Token (optionnel)"
  override val aj360AccountSignInButton = "Se connecter"
  override val aj360AccountSigningIn = "Connexion…"
  override val aj360AccountSignOutButton = "Se déconnecter"
  override val aj360AccountConnectedStatus: (String) -> String = { email -> "Connecté : $email" }
  override val aj360AccountSignedOutStatus = "Non connecté (flux publics)"
  override val aj360AccountInvalidInput = "Saisissez votre e-mail et mot de passe ou un jeton de session."
  override val aj360AccountSignInSuccess = "Connecté à Al Jazeera 360"
  override val aj360AccountSignInFailed = "Échec de connexion directe. Essayez « Connexion via navigateur (WebView) » ci-dessous ou collez votre Cookie / Token."
  override val catchupSettingsTitle = "Paramètres Replay & Comptes"
  override val catchupSettingsDesc = "Gérez le compte Al Jazeera 360, les cookies de session, le tri par date et le cache 2M / Al Jazeera."
  override val aj360WebViewSignInButton = "Connexion via navigateur (WebView)"
  override val aj360WebViewDialogTitle = "Connexion Al Jazeera 360"
  override val aj360WebViewDialogHint = "Connectez-vous sur la page officielle ci-dessous. LiveTV récupère automatiquement vos cookies et jeton."
  override val aj360WebViewNotSignedIn = "Vous n'êtes pas encore connecté. Terminez la connexion sur la page avant d'enregistrer."
  override val aj360CookiesGuideTitle = "À quoi servent les Cookies / Token et comment les utiliser ?"
  override val aj360CookiesGuideBody = "Les cookies et le jeton (Token) servent de clé de session confirmant votre connexion sur aljazeera360.com. Le plus simple est de cliquer sur « Connexion via navigateur (WebView) » pour que LiveTV les capture automatiquement, ou de coller un Cookie / Bearer Token depuis les outils développeur."
  override val catchupSortOrderTitle = "Tri des épisodes Replay"
  override val catchupSortNewestFirst = "Plus récents d'abord (Page 1 à jour)"
  override val catchupSortOldestFirst = "Plus anciens d'abord"
  override val catchupClearCacheButton = "Vider le cache Replay"
  override val toastCatchupCacheCleared = "Cache Replay effacé"
  override val catchupOpenSettingsButton = "Paramètres Replay"
}
