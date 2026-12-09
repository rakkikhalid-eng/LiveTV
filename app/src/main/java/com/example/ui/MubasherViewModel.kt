package com.example.ui

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.App
import com.example.BuildConfig
import com.example.config.AppConstants
import com.example.data.CatchupRepository
import com.example.data.LogoCacheManager
import com.example.data.PlaylistRepository
import com.example.data.RecordingRepository
import com.example.dvr.DvrAlarmScheduler
import com.example.dvr.DvrRuntimeCoordinator
import com.example.i18n.AppLanguage
import com.example.i18n.AppStringsProvider
import com.example.model.ActiveRecordingState
import com.example.model.AlJazeera360AccountState
import com.example.model.CatchupChannelSource
import com.example.model.CatchupEpisode
import com.example.model.CatchupShow
import com.example.model.CatchupSortOrder
import com.example.model.Channel
import com.example.model.ChannelEpg
import com.example.model.DailyRecordingRule
import com.example.model.DpadUpDownAction
import com.example.model.EpgProgram
import com.example.model.EpgTimeFormatter
import com.example.model.EpgTimeZoneMode
import com.example.model.MediaTrackOption
import com.example.model.OkButtonAction
import com.example.model.PlaylistSource
import com.example.model.RecordingItem
import com.example.model.RecordingRetentionPolicy
import com.example.model.RemotePreferences
import com.example.model.ScheduledRecording
import com.example.model.StreamTelemetry
import com.example.model.VideoQualityOption
import com.example.network.ChannelSourceOverride
import com.example.network.DohProvider
import com.example.network.DynamicDohDns
import com.example.network.FranceTntSourcePriority
import com.example.network.NetworkPreferences
import com.example.network.NetworkProxyMode
import com.example.network.NetworkRuntimeConfig
import com.example.player.FranceTntStreamResolver
import com.example.player.HlsDvrRecorder
import com.example.player.MoroccanPartnerResolver
import com.example.player.MubasherPlayerManager
import com.example.player.NewsStreamResolver
import com.example.player.PlaybackProgressState
import com.example.player.PlaybackStatus
import com.example.player.SnrtStreamResolver
import com.example.ui.components.SettingsTab
import com.example.util.AppLogger
import com.example.util.AppUpdateChecker
import com.example.util.AppUpdateInfo
import com.example.util.AppUpdateState
import com.example.util.InstallOutcome
import com.example.util.UiSoundEffects
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

enum class OsdDialog {
  NONE,
  QUALITY,
  AUDIO,
  SUBTITLES,
  STREAM_INFO,
}

enum class OsdFocusTarget {
  NONE,
  SIDEBAR_ACTIVE_CHANNEL,
  PLAYLIST_DRAWER_ACTIVE,
  BOTTOM_BAR_PLAY_PAUSE,
  EPG_SCREEN,
  SETTINGS_SCREEN,
  RECORDING_PLAYER_CONTROLS,
  CATCHUP_SCREEN,
  CATCHUP_PLAYER_CONTROLS,
}

object CategoryKeys {
  const val ALL = "__ALL__"
  const val FAVORITES = "__FAV__"
  const val RECORDINGS = "__REC__"
  const val SPORTS = PlaylistRepository.CATEGORY_SPORTS
  const val NEWS = PlaylistRepository.CATEGORY_NEWS
  const val SNRT_MAROC = PlaylistRepository.CATEGORY_SNRT_MAROC
  const val FRANCE_TNT = PlaylistRepository.CATEGORY_FRANCE_TNT

  fun normalize(raw: String): String = PlaylistRepository.normalizeCategoryKey(raw)
}

data class MubasherUiState(
  val language: AppLanguage = AppLanguage.ENGLISH,
  val remotePreferences: RemotePreferences = RemotePreferences(),
  val networkPreferences: NetworkPreferences = NetworkPreferences(),
  val epgTimeZoneMode: EpgTimeZoneMode = EpgTimeZoneMode.MOROCCO,
  val playlistSources: List<PlaylistSource> = emptyList(),
  val activePlaylistId: String = AppConstants.DEFAULT_PLAYLIST_ID,
  val activePlaylistUrl: String = AppConstants.DEFAULT_PLAYLIST_URL,
  val selectedCategory: String = CategoryKeys.ALL,
  val channels: List<Channel> = PlaylistRepository.INSTANT_FALLBACK_CHANNELS,
  val currentIndex: Int = 0,
  val favoriteIds: Set<String> = emptySet(),
  val epgMap: Map<String, ChannelEpg> = emptyMap(),
  val currentChannelEpg: ChannelEpg? = null,
  val selectedEpgProgram: Pair<Channel, EpgProgram>? = null,
  val channelTimeshiftWindowsMs: Map<String, Long> = emptyMap(),
  val recordings: List<RecordingItem> = emptyList(),
  val scheduledRecordings: List<ScheduledRecording> = emptyList(),
  val dailyRules: List<DailyRecordingRule> = emptyList(),
  val retentionPolicy: RecordingRetentionPolicy = RecordingRetentionPolicy.OFF,
  val activeRecording: ActiveRecordingState? = null,
  val playingRecording: RecordingItem? = null,
  val isRecordingControlsVisible: Boolean = true,
  val playbackProgress: PlaybackProgressState = PlaybackProgressState(),
  val playbackStatus: PlaybackStatus = PlaybackStatus.Buffering,
  val isPlaying: Boolean = false,
  val playerReadyTick: Int = 0,
  val videoQualities: List<VideoQualityOption> = emptyList(),
  val audioTracks: List<MediaTrackOption> = emptyList(),
  val subtitleTracks: List<MediaTrackOption> = emptyList(),
  val telemetry: StreamTelemetry = StreamTelemetry(),
  val isSidebarVisible: Boolean = false,
  val isPlaylistDrawerVisible: Boolean = false,
  val isBottomBarVisible: Boolean = true,
  val isEpgScreenVisible: Boolean = false,
  val isSettingsVisible: Boolean = false,
  val settingsInitialTab: SettingsTab = SettingsTab.LANGUAGE,
  val editingSettingsChannel: Channel? = null,
  val activeDialog: OsdDialog = OsdDialog.NONE,
  val isExitConfirmVisible: Boolean = false,
  val isDebugLogVisible: Boolean = false,
  val isRefreshingPlaylist: Boolean = false,
  val isZoomFill: Boolean = false,
  val saveLogosLocally: Boolean = false,
  val logoCacheCount: Int = 0,
  val logoCacheTotalChannels: Int = 0,
  val logoCacheSizeBytes: Long = 0L,
  val isCachingLogos: Boolean = false,
  val appUpdateState: AppUpdateState = AppUpdateState.Idle,
  val isStartupUpdateDialogVisible: Boolean = false,
  val isCatchupScreenVisible: Boolean = false,
  val catchupChannels: List<CatchupChannelSource> = CatchupRepository.BUILT_IN_CATCHUP_CHANNELS,
  val selectedCatchupChannelId: String = CatchupRepository.CHANNEL_ALJAZEERA,
  val catchupShows: List<CatchupShow> = emptyList(),
  val selectedCatchupShowId: String = "",
  val catchupEpisodes: List<CatchupEpisode> = emptyList(),
  val isLoadingCatchupShows: Boolean = false,
  val isLoadingCatchupEpisodes: Boolean = false,
  val isResolvingCatchupEpisode: Boolean = false,
  val resolvingCatchupEpisodeId: String? = null,
  val catchupErrorHint: String? = null,
  val catchupSortOrder: CatchupSortOrder = CatchupSortOrder.NEWEST_FIRST,
  val playingCatchupEpisode: CatchupEpisode? = null,
  val isCatchupControlsVisible: Boolean = true,
  val alJazeera360AccountState: AlJazeera360AccountState = AlJazeera360AccountState(),
  val isAlJazeeraAccountDialogVisible: Boolean = false,
  val isAlJazeeraWebViewVisible: Boolean = false,
  val isSigningInAlJazeera: Boolean = false,
  val alJazeeraAccountError: String? = null,
  val focusRequestTarget: OsdFocusTarget = OsdFocusTarget.NONE,
  val focusRequestId: Int = 0,
) {
  val currentChannel: Channel?
    get() = channels.getOrNull(currentIndex)

  val isCurrentFavorite: Boolean
    get() = currentChannel?.id in favoriteIds

  val availableCategories: List<String>
    get() {
      val groups =
        channels
          .map { CategoryKeys.normalize(it.category) }
          .filter { it.isNotEmpty() }
          .distinctBy { it.lowercase() }
      val hasSportsChannels =
        channels.any {
          CategoryKeys.normalize(it.category).equals(CategoryKeys.SPORTS, ignoreCase = true) ||
            it.id in PlaylistRepository.SPORTS_CHANNEL_IDS
        }
      val orderedGroups = buildList {
        if (hasSportsChannels || groups.any { it.equals(CategoryKeys.SPORTS, ignoreCase = true) }) {
          add(CategoryKeys.SPORTS)
        }
        groups.forEach { cat ->
          if (!cat.equals(CategoryKeys.SPORTS, ignoreCase = true)) {
            add(cat)
          }
        }
      }
      return listOf(CategoryKeys.ALL, CategoryKeys.FAVORITES, CategoryKeys.RECORDINGS) + orderedGroups
    }

  val sidebarChannels: List<Channel>
    get() =
      when {
        selectedCategory == CategoryKeys.ALL -> channels
        selectedCategory == CategoryKeys.FAVORITES -> channels.filter { it.id in favoriteIds }
        selectedCategory == CategoryKeys.RECORDINGS -> emptyList()
        selectedCategory.equals(CategoryKeys.SPORTS, ignoreCase = true) -> {
          val sportsOrder = PlaylistRepository.SPORTS_CHANNEL_IDS
          channels
            .filter { ch ->
              CategoryKeys.normalize(ch.category).equals(CategoryKeys.SPORTS, ignoreCase = true) ||
                ch.id in sportsOrder
            }
            .sortedBy { ch ->
              val idx = sportsOrder.indexOf(ch.id)
              if (idx >= 0) idx else Int.MAX_VALUE
            }
        }
        else ->
          channels.filter {
            CategoryKeys.normalize(it.category).equals(selectedCategory, ignoreCase = true)
          }
      }
}

class MubasherViewModel(application: Application) : AndroidViewModel(application) {

  private val appContext = application.applicationContext
  private val repository = PlaylistRepository(appContext)
  private val recordingRepository = RecordingRepository(appContext)
  private val catchupRepository by lazy { CatchupRepository(appContext, App.sharedClient(appContext)) }
  private val dvrRecorder = HlsDvrRecorder(App.sharedClient(appContext))
  private val generatedEpgCache = mutableMapOf<String, ChannelEpg>()
  private val triggeredDailyKeys = mutableSetOf<String>()
  private var pendingApkFilePath: String? = null
  private var startupUpdateDismissedThisSession: Boolean = false

  val playerManager =
    MubasherPlayerManager(
      context = appContext,
      scope = viewModelScope,
      onPlaybackErrorToast = { message -> showSafeToast(message) },
      onSnrtSourceDiscovered = { channelId, discoveredBaseUrl ->
        handleDiscoveredSnrtSource(channelId, discoveredBaseUrl)
      },
    )

  private val _uiState = MutableStateFlow(MubasherUiState())
  val uiState: StateFlow<MubasherUiState> = _uiState.asStateFlow()

  private var bottomBarHideJob: Job? = null
  private var sidebarHideJob: Job? = null
  private var recordingControlsHideJob: Job? = null
  private var catchupControlsHideJob: Job? = null
  private var catchupShowsJob: Job? = null
  private var catchupEpisodesJob: Job? = null
  private var catchupResolveJob: Job? = null
  private var isRecordingDeleteModalOpen: Boolean = false
  @Volatile private var stoppedInBackground: Boolean = false
  private var dvrSchedulerJob: Job? = null
  private var epgTickerJob: Job? = null
  private var updateDownloadJob: Job? = null
  private var dvrReceiverRegistered = false

  private val dvrStateReceiver =
    object : BroadcastReceiver() {
      override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != DvrAlarmScheduler.ACTION_DVR_STATE_CHANGED) return
        viewModelScope.launch(Dispatchers.IO) {
          val recs = recordingRepository.getRecordings()
          val scheds =
            recordingRepository.getScheduledRecordings()
              .filter { it.programEndMillis > System.currentTimeMillis() }
          _uiState.update { it.copy(recordings = recs, scheduledRecordings = scheds) }
        }
      }
    }

  init {
    try {
      runCatching {
        ContextCompat.registerReceiver(
          appContext,
          dvrStateReceiver,
          IntentFilter(DvrAlarmScheduler.ACTION_DVR_STATE_CHANGED),
          ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        dvrReceiverRegistered = true
      }
      observePlayerState()
      observeRecorderState()
      observeLogoCacheState()
      _uiState.update { it.copy(alJazeera360AccountState = catchupRepository.getAccountState()) }
      initializeOfflineFirstAndStart()
      startDvrScheduler()
      startEpgClockTicker()
    } catch (t: Throwable) {
      AppLogger.logError("MubasherViewModel.init", t)
    }
  }

  private fun observePlayerState() {
    viewModelScope.launch {
      try {
        playerManager.status.collect { status ->
          if (status is PlaybackStatus.Error) {
            bottomBarHideJob?.cancel()
          }
          _uiState.update { st ->
            val dismissBottomBar =
              status is PlaybackStatus.Error &&
                !st.isSettingsVisible &&
                !st.isEpgScreenVisible &&
                !st.isSidebarVisible &&
                st.activeDialog == OsdDialog.NONE
            st.copy(
              playbackStatus = status,
              isBottomBarVisible = if (dismissBottomBar) false else st.isBottomBarVisible,
              focusRequestTarget =
                if (dismissBottomBar && st.focusRequestTarget == OsdFocusTarget.BOTTOM_BAR_PLAY_PAUSE) {
                  OsdFocusTarget.NONE
                } else {
                  st.focusRequestTarget
                },
            )
          }
        }
      } catch (t: Throwable) {
        AppLogger.logError("observePlayerState.status", t)
      }
    }
    viewModelScope.launch {
      try {
        playerManager.isPlaying.collect { playing ->
          _uiState.update { it.copy(isPlaying = playing) }
        }
      } catch (t: Throwable) {
        AppLogger.logError("observePlayerState.isPlaying", t)
      }
    }
    viewModelScope.launch {
      try {
        playerManager.videoQualities.collect { qualities ->
          _uiState.update { it.copy(videoQualities = qualities) }
        }
      } catch (t: Throwable) {
        AppLogger.logError("observePlayerState.videoQualities", t)
      }
    }
    viewModelScope.launch {
      try {
        playerManager.audioTracks.collect { tracks ->
          _uiState.update { it.copy(audioTracks = tracks) }
        }
      } catch (t: Throwable) {
        AppLogger.logError("observePlayerState.audioTracks", t)
      }
    }
    viewModelScope.launch {
      try {
        playerManager.subtitleTracks.collect { tracks ->
          _uiState.update { it.copy(subtitleTracks = tracks) }
        }
      } catch (t: Throwable) {
        AppLogger.logError("observePlayerState.subtitleTracks", t)
      }
    }
    viewModelScope.launch {
      try {
        playerManager.telemetry.collect { telemetry ->
          _uiState.update { it.copy(telemetry = telemetry) }
        }
      } catch (t: Throwable) {
        AppLogger.logError("observePlayerState.telemetry", t)
      }
    }
    viewModelScope.launch {
      try {
        playerManager.playerReadyTick.collect { tick ->
          _uiState.update { it.copy(playerReadyTick = tick) }
        }
      } catch (t: Throwable) {
        AppLogger.logError("observePlayerState.playerReadyTick", t)
      }
    }
    viewModelScope.launch {
      try {
        playerManager.playbackProgress.collect { progress ->
          _uiState.update { st ->
            val currentChId = st.currentChannel?.id
            val updatedWindows =
              if (!progress.isLocalRecording &&
                st.playingCatchupEpisode == null &&
                progress.dvrWindowMs >= AppConstants.MIN_TIMESHIFT_WINDOW_MS &&
                currentChId != null
              ) {
                val existing = st.channelTimeshiftWindowsMs[currentChId]
                if (existing == null || kotlin.math.abs(existing - progress.dvrWindowMs) > 30_000L) {
                  st.channelTimeshiftWindowsMs + (currentChId to progress.dvrWindowMs)
                } else {
                  st.channelTimeshiftWindowsMs
                }
              } else {
                st.channelTimeshiftWindowsMs
              }
            st.copy(
              playbackProgress = progress,
              channelTimeshiftWindowsMs = updatedWindows,
            )
          }
        }
      } catch (t: Throwable) {
        AppLogger.logError("observePlayerState.playbackProgress", t)
      }
    }
    viewModelScope.launch {
      try {
        AppUpdateChecker.installOutcomes.collect { outcome ->
          when (outcome) {
            is InstallOutcome.Started -> {
              AppLogger.log("App update install reported success")
            }
            is InstallOutcome.Failure -> {
              _uiState.update {
                it.copy(
                  appUpdateState =
                    AppUpdateState.Error(
                      message = outcome.message,
                      isSignatureMismatch = outcome.isSignatureMismatch,
                    ),
                )
              }
            }
          }
        }
      } catch (t: Throwable) {
        AppLogger.logError("observePlayerState.installOutcomes", t)
      }
    }
  }

  private fun observeRecorderState() {
    viewModelScope.launch {
      try {
        dvrRecorder.activeRecording.collect { activeRec ->
          _uiState.update { it.copy(activeRecording = activeRec) }
        }
      } catch (t: Throwable) {
        AppLogger.logError("observeRecorderState", t)
      }
    }
  }

  private fun observeLogoCacheState() {
    viewModelScope.launch {
      try {
        LogoCacheManager.statusFlow.collect { logoStatus ->
          _uiState.update { st ->
            st.copy(
              saveLogosLocally = logoStatus.enabled,
              logoCacheCount = logoStatus.cachedCount,
              logoCacheTotalChannels = logoStatus.totalChannels,
              logoCacheSizeBytes = logoStatus.totalBytes,
              isCachingLogos = logoStatus.isDownloading,
            )
          }
        }
      } catch (t: Throwable) {
        AppLogger.logError("observeLogoCacheState", t)
      }
    }
  }

  private fun startDvrScheduler() {
    dvrSchedulerJob?.cancel()
    dvrSchedulerJob =
      viewModelScope.launch {
        var lastPurgeAt = 0L
        while (isActive) {
          try {
            val now = System.currentTimeMillis()
            if (now - lastPurgeAt >= 600_000L) {
              val remaining = withContext(Dispatchers.IO) { recordingRepository.purgeExpiredRecordings(now) }
              _uiState.update { it.copy(recordings = remaining) }
              lastPurgeAt = now
            }

            if (!dvrRecorder.isRecording() && DvrRuntimeCoordinator.activeRecordingId == null) {
              val state = _uiState.value
              // 1. Check one-shot scheduled EPG recordings (with 15s pre-roll)
              val dueSchedule =
                state.scheduledRecordings.firstOrNull { sched ->
                  now >= sched.triggerStartMillis && now < sched.programEndMillis - 2_000L
                }
              if (dueSchedule != null) {
                val targetCh = state.channels.firstOrNull { it.id == dueSchedule.channelId }
                if (targetCh != null) {
                  val updatedSchedules =
                    withContext(Dispatchers.IO) {
                      val remaining = recordingRepository.removeScheduledRecording(dueSchedule.id)
                      DvrAlarmScheduler.syncAlarms(appContext)
                      remaining
                    }
                  _uiState.update { it.copy(scheduledRecordings = updatedSchedules) }
                  val qOverride =
                    if (dueSchedule.preferredQualityHeight > 0 || dueSchedule.preferredQualityBitrate > 0) {
                      Triple(
                        dueSchedule.preferredQualityHeight,
                        dueSchedule.preferredQualityBitrate,
                        dueSchedule.preferredQualityLabel,
                      )
                    } else {
                      null
                    }
                  startRecordingInternal(
                    channel = targetCh,
                    programTitle = dueSchedule.programTitle,
                    targetEndMillis = dueSchedule.programEndMillis,
                    isAutoDaily = false,
                    qualityOverride = qOverride,
                  )
                }
              } else {
                // 2. Check daily recurring auto-record rules (15s pre-roll using active EPG timezone)
                val dayStamp = DvrAlarmScheduler.dayStampFor(now, state.epgTimeZoneMode)
                val dueRulePair = findDueDailyRule(state, now, dayStamp)
                if (dueRulePair != null) {
                  val (rule, targetChannel, windowEndMillis) = dueRulePair
                  triggeredDailyKeys.add("${rule.id}:$dayStamp")
                  DvrAlarmScheduler.markDailyRuleTriggeredToday(appContext, rule.id, dayStamp)
                  DvrAlarmScheduler.syncAlarms(appContext)
                  val programName =
                    rule.programTitleQuery.ifBlank { targetChannel.displayName(state.language) }
                  startRecordingInternal(
                    channel = targetChannel,
                    programTitle = programName,
                    targetEndMillis = windowEndMillis,
                    isAutoDaily = true,
                    qualityOverride = null,
                  )
                }
              }
            }
          } catch (t: Throwable) {
            AppLogger.logError("DvrScheduler", t)
          }
          delay(5_000L)
        }
      }
  }

  private fun startEpgClockTicker() {
    epgTickerJob?.cancel()
    epgTickerJob =
      viewModelScope.launch {
        while (isActive) {
          delay(30_000L)
          val now = System.currentTimeMillis()
          _uiState.update { st ->
            val currentCh = st.currentChannel ?: return@update st
            val freshEpg = computeChannelEpg(currentCh, st.epgMap, st.language, st.epgTimeZoneMode, now)
            if (freshEpg != st.currentChannelEpg) st.copy(currentChannelEpg = freshEpg) else st
          }
        }
      }
  }

  private fun findDueDailyRule(
    state: MubasherUiState,
    nowMillis: Long,
    dayStamp: String,
  ): Triple<DailyRecordingRule, Channel, Long>? {
    val enabledRules = state.dailyRules.filter { it.enabled }
    if (enabledRules.isEmpty()) return null
    for (rule in enabledRules) {
      if ("${rule.id}:$dayStamp" in triggeredDailyKeys ||
        DvrAlarmScheduler.wasDailyRuleTriggeredToday(appContext, rule.id, dayStamp)
      ) continue
      val channel = state.channels.firstOrNull { it.id == rule.channelId } ?: continue

      // Match by live/EPG schedule entry first if present
      val chEpg = PlaylistRepository.findEpgForChannel(channel, state.epgMap)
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
        return Triple(rule, channel, matchedProgram.endMillis)
      }

      // Fallback to rule daily HH:mm in active EPG timezone with 15s pre-roll
      val parts = rule.startTimeHhMm.split(":")
      val hh = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: continue
      val mm = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: continue
      val ruleCal =
        java.util.Calendar.getInstance(state.epgTimeZoneMode.toTimeZone()).apply {
          timeInMillis = nowMillis
          set(java.util.Calendar.HOUR_OF_DAY, hh.coerceIn(0, 23))
          set(java.util.Calendar.MINUTE, mm.coerceIn(0, 59))
          set(java.util.Calendar.SECOND, 0)
          set(java.util.Calendar.MILLISECOND, 0)
        }
      val scheduledStart = ruleCal.timeInMillis
      val scheduledEnd = scheduledStart + rule.durationMinutes.coerceIn(5, 360) * 60_000L
      val triggerAt = scheduledStart - ScheduledRecording.PRE_ROLL_MILLIS
      if (nowMillis >= triggerAt && nowMillis < scheduledEnd - 5_000L) {
        return Triple(rule, channel, scheduledEnd)
      }
    }
    return null
  }

  private fun initializeOfflineFirstAndStart() {
    viewModelScope.launch {
      try {
        // Run ALL SharedPreferences, bundled JSON parsing, and OkHttp client initialization off Main thread
        val initData =
          withContext(Dispatchers.IO) {
            App.sharedClient(appContext)
            val snap = repository.loadStartupSnapshot()
            UiSoundEffects.warmUp(appContext)
            UiSoundEffects.setEnabled(snap.remotePreferences.uiFocusSoundEnabled)
            val cachedEpg = repository.loadCachedEpg(snap.language)
            val groups =
              snap.playlistData.channels
                .map { CategoryKeys.normalize(it.category) }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
            val availableCats =
              listOf(CategoryKeys.ALL, CategoryKeys.FAVORITES, CategoryKeys.RECORDINGS) + groups
            val restoredCat = CategoryKeys.ALL
            val idx = resolveInitialStartupChannelIndex(snap.playlistData.channels)
            val ch = snap.playlistData.channels.getOrNull(idx)
            val epg =
              ch?.let { computeChannelEpg(it, cachedEpg, snap.language, snap.epgTimeZoneMode) }
            val recordings = recordingRepository.purgeExpiredRecordings()
            val scheduled =
              recordingRepository.getScheduledRecordings()
                .filter { it.programEndMillis > System.currentTimeMillis() }
            val daily = recordingRepository.getDailyRules()
            val retention = recordingRepository.getRetentionPolicy()
            val catchupSortOrder = repository.getCatchupSortOrder()
            DvrAlarmScheduler.syncAlarms(appContext)
            StartupInitData(
              snapshot = snap,
              restoredCategory = restoredCat,
              initialIndex = idx,
              initialEpgMap = cachedEpg,
              initialEpg = epg,
              recordings = recordings,
              scheduledRecordings = scheduled,
              dailyRules = daily,
              retentionPolicy = retention,
              catchupSortOrder = catchupSortOrder,
            )
          }

        val snapshot = initData.snapshot
        _uiState.update {
          it.copy(
            language = snapshot.language,
            remotePreferences = snapshot.remotePreferences,
            networkPreferences = snapshot.networkPreferences,
            epgTimeZoneMode = snapshot.epgTimeZoneMode,
            playlistSources = snapshot.playlistSources,
            activePlaylistId = snapshot.activeSource.id,
            activePlaylistUrl = snapshot.activeSource.url,
            selectedCategory = initData.restoredCategory,
            channels = snapshot.playlistData.channels,
            currentIndex = initData.initialIndex,
            epgMap = initData.initialEpgMap,
            currentChannelEpg = initData.initialEpg,
            favoriteIds = snapshot.favorites,
            recordings = initData.recordings,
            scheduledRecordings = initData.scheduledRecordings,
            dailyRules = initData.dailyRules,
            retentionPolicy = initData.retentionPolicy,
            catchupSortOrder = initData.catchupSortOrder,
            isBottomBarVisible = true,
            isSidebarVisible = false,
            isPlaylistDrawerVisible = false,
          )
        }

        // Yield one frame so Frame 0/1 paints cleanly before ExoPlayer allocates codecs
        yield()

        val startChannel = snapshot.playlistData.channels.getOrNull(initData.initialIndex)
        if (startChannel != null) {
          playerManager.playChannel(startChannel)
          scheduleBottomBarAutoHide()
        }

        // Let the player acquire buffer & first video frame before syncing remote Gist M3U
        delay(650L)
        refreshPlaylist(silent = true)

        viewModelScope.launch(Dispatchers.IO) {
          prewarmMoroccanAndQuickChannels()
        }

        viewModelScope.launch(Dispatchers.IO) {
          val channels = _uiState.value.channels
          LogoCacheManager.refreshStats(appContext, channels)
          if (LogoCacheManager.enabledFlow.value) {
            LogoCacheManager.syncChannelLogos(
              context = appContext,
              channels = channels,
              httpClient = App.sharedClient(appContext),
            )
          }
        }

        delay(3500L)
        checkForUpdates(silent = true)
      } catch (t: Throwable) {
        AppLogger.logError("initializeOfflineFirstAndStart", t)
      }
    }
  }

  private data class StartupInitData(
    val snapshot: PlaylistRepository.StartupSnapshot,
    val restoredCategory: String,
    val initialIndex: Int,
    val initialEpgMap: Map<String, ChannelEpg>,
    val initialEpg: ChannelEpg?,
    val recordings: List<RecordingItem>,
    val scheduledRecordings: List<ScheduledRecording>,
    val dailyRules: List<DailyRecordingRule>,
    val retentionPolicy: RecordingRetentionPolicy,
    val catchupSortOrder: CatchupSortOrder,
  )

  private fun computeChannelEpg(
    channel: Channel,
    epgMap: Map<String, ChannelEpg>,
    language: AppLanguage,
    timeZoneMode: EpgTimeZoneMode = _uiState.value.epgTimeZoneMode,
    nowMillis: Long = System.currentTimeMillis(),
  ): ChannelEpg {
    val xmlEpg = PlaylistRepository.findEpgForChannel(channel, epgMap)
    if (xmlEpg != null) return xmlEpg.atTime(nowMillis)
    val cacheKey = "${channel.id}:${channel.programTitle}:${language.code}:${timeZoneMode.key}"
    val cached = generatedEpgCache[cacheKey]
    val dayEnd = cached?.upcoming?.lastOrNull()?.endMillis ?: 0L
    val freshBase =
      if (cached != null && nowMillis < dayEnd) {
        cached
      } else {
        repository.buildHourlyScheduleEpg(
          channel = channel,
          language = language,
          nowMillis = nowMillis,
          timeZoneMode = timeZoneMode,
        ).also { generatedEpgCache[cacheKey] = it }
      }
    return freshBase.atTime(nowMillis)
  }

  fun fastProgramTitle(channel: Channel, fallback: String): String {
    val xmlEpg = PlaylistRepository.findEpgForChannel(channel, _uiState.value.epgMap)
    return xmlEpg?.atTime(System.currentTimeMillis())?.current?.title
      ?: channel.programTitle.ifBlank { fallback }
  }

  fun resolvedEpg(channel: Channel): ChannelEpg {
    val s = _uiState.value
    return computeChannelEpg(channel, s.epgMap, s.language, s.epgTimeZoneMode)
  }

  fun refreshPlaylist(silent: Boolean = false) {
    viewModelScope.launch {
      try {
        val lang = _uiState.value.language
        val strings = AppStringsProvider.forLanguage(lang)
        val activeSource = withContext(Dispatchers.IO) { repository.getActivePlaylistSource(lang) }

        if (!silent) {
          _uiState.update { it.copy(isRefreshingPlaylist = true) }
        }

        val result = repository.fetchPlaylist(activeSource)
        result
          .onSuccess { remote ->
            val currentId = _uiState.value.currentChannel?.id
            val newIndex =
              remote.channels.indexOfFirst { it.id == currentId }.takeIf { it >= 0 } ?: 0
            val previousUrl = _uiState.value.currentChannel?.streamUrl
            val newChannel = remote.channels.getOrNull(newIndex)
            val allSources = withContext(Dispatchers.IO) { repository.getAllPlaylistSources(lang) }
            val currentEpg = newChannel?.let { computeChannelEpg(it, _uiState.value.epgMap, lang) }

            _uiState.update {
              it.copy(
                playlistSources = allSources,
                activePlaylistId = activeSource.id,
                activePlaylistUrl = activeSource.url,
                channels = remote.channels,
                currentIndex = newIndex,
                currentChannelEpg = currentEpg,
                isRefreshingPlaylist = false,
              )
            }

            if (newChannel != null && (newChannel.streamUrl != previousUrl || !silent)) {
              playerManager.playChannel(newChannel)
            }
            if (!silent) showSafeToast(strings.toastPlaylistUpdated)

            viewModelScope.launch(Dispatchers.IO) {
              LogoCacheManager.refreshStats(appContext, remote.channels)
              if (LogoCacheManager.enabledFlow.value) {
                LogoCacheManager.syncChannelLogos(
                  context = appContext,
                  channels = remote.channels,
                  httpClient = App.sharedClient(appContext),
                )
              }
            }

            val epg = repository.fetchEpg(remote.epgUrl)
            if (epg.isNotEmpty()) {
              _uiState.update { st ->
                st.copy(
                  epgMap = epg,
                  currentChannelEpg = st.currentChannel?.let { computeChannelEpg(it, epg, st.language) },
                )
              }
            }
          }
          .onFailure {
            val epg = repository.fetchEpg("")
            _uiState.update { st ->
              val mergedEpg = if (epg.isNotEmpty()) epg else st.epgMap
              st.copy(
                isRefreshingPlaylist = false,
                epgMap = mergedEpg,
                currentChannelEpg = st.currentChannel?.let { computeChannelEpg(it, mergedEpg, st.language) },
              )
            }
            if (!silent) showSafeToast(strings.toastFallbackLoaded)
          }

        syncSnrtSourcesInBackground(force = !silent)
      } catch (t: Throwable) {
        AppLogger.logError("refreshPlaylist", t)
        _uiState.update { it.copy(isRefreshingPlaylist = false) }
      }
    }
  }

  private fun handleDiscoveredSnrtSource(channelId: String, discoveredBaseUrl: String) {
    val clean = discoveredBaseUrl.trim().substringBefore("?")
    if (
      clean.isEmpty() ||
        com.example.player.MoroccanPartnerResolver.isRawIpUrl(clean) ||
        !clean.contains(".m3u8", ignoreCase = true)
    ) {
      return
    }
    if (channelId.startsWith("fr_", ignoreCase = true)) {
      return
    }
    viewModelScope.launch(Dispatchers.IO) {
      val hasManualOverride = repository.getChannelOverrides().containsKey(channelId)
      if (hasManualOverride) return@launch
      val matchingChannel = _uiState.value.channels.firstOrNull { it.id == channelId }
      val canonicalPartnerKey = matchingChannel?.let { com.example.player.MoroccanPartnerResolver.canonicalKeyFor(it) }
      val canonicalNewsKey = matchingChannel?.let { com.example.player.NewsStreamResolver.canonicalKeyFor(it) }
      repository.saveDiscoveredSnrtUrl(channelId, clean)
      if (!canonicalPartnerKey.isNullOrBlank() && canonicalPartnerKey != channelId) {
        repository.saveDiscoveredSnrtUrl(canonicalPartnerKey, clean)
      }
      if (!canonicalNewsKey.isNullOrBlank() && canonicalNewsKey != channelId) {
        repository.saveDiscoveredSnrtUrl(canonicalNewsKey, clean)
      }
      _uiState.update { st ->
        val updated =
          st.channels.map { ch ->
            if (ch.id == channelId && ch.streamUrl != clean) ch.copy(streamUrl = clean) else ch
          }
        st.copy(channels = updated)
      }
    }
  }

  private fun syncSnrtSourcesInBackground(force: Boolean) {
    viewModelScope.launch {
      try {
        val current = _uiState.value.channels
        val refreshed = repository.refreshSnrtChannelsFromSource(current, force = force)
        if (refreshed != current) {
          _uiState.update { st ->
            val currentId = st.currentChannel?.id
            val newIdx = refreshed.indexOfFirst { it.id == currentId }.takeIf { it >= 0 } ?: st.currentIndex
            st.copy(
              channels = refreshed,
              currentIndex = newIdx,
            )
          }
          val active = _uiState.value.currentChannel
          if (active != null &&
            (
              com.example.player.MoroccanPartnerResolver.needsDynamicResolution(active) ||
                com.example.player.SnrtStreamResolver.isSnrtOrEasyBroadcast(active) ||
                com.example.player.NewsStreamResolver.needsDynamicResolution(active) ||
                com.example.player.FranceTntStreamResolver.needsDynamicResolution(active)
              ) &&
            _uiState.value.playbackStatus !is PlaybackStatus.Playing
          ) {
            playerManager.playChannel(active)
          }
        }

        // Pre-warm dynamic channels & DVR timeshift windows in background for instant zapping
        launch(Dispatchers.IO) {
          prewarmMoroccanAndQuickChannels()
        }
      } catch (t: Throwable) {
        AppLogger.logError("syncSnrtSourcesInBackground", t)
      }
    }
  }

  private suspend fun prewarmMoroccanAndQuickChannels() {
    val client = App.sharedClient(appContext)
    val moroccanAndQuickChannels =
      _uiState.value.channels.filter { ch ->
        SnrtStreamResolver.isSnrtOrEasyBroadcast(ch) ||
          MoroccanPartnerResolver.needsDynamicResolution(ch) ||
          ch.id == "fr_france24" ||
          ch.id == "fr_franceinfo" ||
          ch.id == "fr_bfmtv" ||
          ch.id == "fr_cnews"
      }
    coroutineScope {
      moroccanAndQuickChannels.map { ch ->
        async(Dispatchers.IO) {
          runCatching {
            when {
              SnrtStreamResolver.isSnrtOrEasyBroadcast(ch) -> {
                val resolved = SnrtStreamResolver.resolveStream(ch, client, forceRefresh = false)
                val targetUrl = resolved.primaryUrl.ifBlank { ch.streamUrl }
                if (targetUrl.contains("playlist_dvr", ignoreCase = true) ||
                  targetUrl.contains("easybroadcast.io", ignoreCase = true)
                ) {
                  val windowMs = SnrtStreamResolver.probeDvrWindowMs(targetUrl, client)
                  if (SnrtStreamResolver.isRealTimeshiftWindow(windowMs)) {
                    _uiState.update { st ->
                      st.copy(channelTimeshiftWindowsMs = st.channelTimeshiftWindowsMs + (ch.id to windowMs))
                    }
                  }
                }
              }
              MoroccanPartnerResolver.needsDynamicResolution(ch) -> {
                val resolved = MoroccanPartnerResolver.resolveStream(ch, client, forceRefresh = false)
                val targetUrl = resolved.primaryUrl.ifBlank { ch.streamUrl }
                val partnerKey = MoroccanPartnerResolver.canonicalKeyFor(ch).orEmpty()
                if (partnerKey == MoroccanPartnerResolver.KEY_2M ||
                  targetUrl.contains("playlist_dvr", ignoreCase = true)
                ) {
                  val (referer, origin) = MoroccanPartnerResolver.refererOriginForUrl(targetUrl, partnerKey)
                  val windowMs =
                    SnrtStreamResolver.probeDvrWindowMs(
                      streamUrl = targetUrl,
                      client = client,
                      referer = referer,
                      origin = origin,
                    )
                  if (SnrtStreamResolver.isRealTimeshiftWindow(windowMs)) {
                    _uiState.update { st ->
                      st.copy(channelTimeshiftWindowsMs = st.channelTimeshiftWindowsMs + (ch.id to windowMs))
                    }
                  }
                }
              }
              FranceTntStreamResolver.needsDynamicResolution(ch) -> {
                val resolved = FranceTntStreamResolver.resolveStream(ch, client, forceRefresh = false)
                val frKey = FranceTntStreamResolver.canonicalKeyFor(ch)
                if (frKey == FranceTntStreamResolver.KEY_FRANCE24_FR) {
                  val targetUrl = resolved.primaryUrl.ifBlank { ch.streamUrl }
                  val windowMs =
                    SnrtStreamResolver.probeDvrWindowMs(
                      streamUrl = targetUrl,
                      client = client,
                      referer = "https://www.france24.com/",
                      origin = "https://www.france24.com",
                    )
                  if (SnrtStreamResolver.isRealTimeshiftWindow(windowMs)) {
                    _uiState.update { st ->
                      st.copy(channelTimeshiftWindowsMs = st.channelTimeshiftWindowsMs + (ch.id to windowMs))
                    }
                  }
                }
              }
            }
          }
        }
      }.awaitAll()
    }
  }

  // --- Language & Remote Settings ---

  fun setLanguage(language: AppLanguage) {
    repository.saveLanguage(language)
    val sources = repository.getAllPlaylistSources(language)
    _uiState.update { st ->
      st.copy(
        language = language,
        playlistSources = sources,
        currentChannelEpg = st.currentChannel?.let { computeChannelEpg(it, st.epgMap, language) },
      )
    }
    AppLogger.log("Language switched to ${language.nativeLabel}")
  }

  fun updateUpDownAction(action: DpadUpDownAction) {
    val updated = _uiState.value.remotePreferences.copy(upDownAction = action)
    repository.saveRemotePreferences(updated)
    _uiState.update { it.copy(remotePreferences = updated) }
  }

  fun updateOkAction(action: OkButtonAction) {
    val updated = _uiState.value.remotePreferences.copy(okAction = action)
    repository.saveRemotePreferences(updated)
    _uiState.update { it.copy(remotePreferences = updated) }
  }

  fun updateOsdTimeout(seconds: Int) {
    val sanitized = if (seconds <= 0) 0 else seconds.coerceIn(3, 30)
    val updated = _uiState.value.remotePreferences.copy(osdTimeoutSeconds = sanitized)
    repository.saveRemotePreferences(updated)
    _uiState.update { it.copy(remotePreferences = updated) }
    resetOsdTimers()
  }

  fun updateShowPlayerTopIcons(show: Boolean) {
    val updated = _uiState.value.remotePreferences.copy(showPlayerTopIcons = show)
    repository.saveRemotePreferences(updated)
    _uiState.update { it.copy(remotePreferences = updated) }
  }

  fun updateUiFocusSound(enabled: Boolean) {
    val updated = _uiState.value.remotePreferences.copy(uiFocusSoundEnabled = enabled)
    repository.saveRemotePreferences(updated)
    UiSoundEffects.setEnabled(enabled)
    _uiState.update { it.copy(remotePreferences = updated) }
  }

  // --- On-device Channel Logos Storage ---

  fun setSaveLogosLocally(enabled: Boolean) {
    LogoCacheManager.setEnabled(appContext, enabled)
    viewModelScope.launch(Dispatchers.IO) {
      val channels = _uiState.value.channels
      if (enabled) {
        val newlySaved =
          LogoCacheManager.syncChannelLogos(
            context = appContext,
            channels = channels,
            httpClient = App.sharedClient(appContext),
          )
        val strings = AppStringsProvider.forLanguage(_uiState.value.language)
        val totalCached = LogoCacheManager.statusFlow.value.cachedCount
        if (newlySaved > 0 || totalCached > 0) {
          showSafeToast(strings.toastLogosCached(totalCached))
        }
      } else {
        LogoCacheManager.refreshStats(appContext, channels)
      }
    }
  }

  fun cacheAllChannelLogosNow() {
    if (_uiState.value.isCachingLogos) return
    if (!LogoCacheManager.enabledFlow.value) {
      LogoCacheManager.setEnabled(appContext, true)
    }
    viewModelScope.launch(Dispatchers.IO) {
      val channels = _uiState.value.channels
      LogoCacheManager.syncChannelLogos(
        context = appContext,
        channels = channels,
        httpClient = App.sharedClient(appContext),
        forceRedownload = true,
      )
      val strings = AppStringsProvider.forLanguage(_uiState.value.language)
      showSafeToast(strings.toastLogosCached(LogoCacheManager.statusFlow.value.cachedCount))
    }
  }

  fun clearCachedChannelLogos() {
    viewModelScope.launch(Dispatchers.IO) {
      LogoCacheManager.clearLocalLogos(appContext, _uiState.value.channels)
      val strings = AppStringsProvider.forLanguage(_uiState.value.language)
      showSafeToast(strings.toastLogosCleared)
    }
  }

  // --- Network Settings (DoH & Cloudflare HLS Proxy) ---

  fun updateNetworkPreferences(
    dohProvider: DohProvider,
    hlsProxyUrl: String,
    proxyFranceTntOnly: Boolean,
    networkProxyMode: NetworkProxyMode = _uiState.value.networkPreferences.networkProxyMode,
    networkProxyHost: String = _uiState.value.networkPreferences.networkProxyHost,
    networkProxyPort: Int = _uiState.value.networkPreferences.networkProxyPort,
  ): Boolean {
    val cleanHlsProxy = hlsProxyUrl.trim()
    val strings = AppStringsProvider.forLanguage(_uiState.value.language)
    if (!NetworkRuntimeConfig.isValidProxyTemplate(cleanHlsProxy)) {
      showSafeToast(strings.toastInvalidUrl)
      return false
    }
    val (parsedHost, parsedPort) =
      NetworkRuntimeConfig.parseHostAndPort(
        rawHost = networkProxyHost,
        rawPort = networkProxyPort.toString(),
        mode = networkProxyMode,
      )
    if (!NetworkRuntimeConfig.isValidNetworkProxy(networkProxyMode, parsedHost, parsedPort)) {
      showSafeToast(strings.toastInvalidProxy)
      return false
    }
    val prev = _uiState.value.networkPreferences
    val updated =
      prev.copy(
        dohProvider = dohProvider,
        hlsProxyUrl = cleanHlsProxy,
        proxyFranceTntOnly = proxyFranceTntOnly,
        networkProxyMode = networkProxyMode,
        networkProxyHost = parsedHost,
        networkProxyPort = parsedPort,
      )
    repository.saveNetworkPreferences(updated)
    DynamicDohDns.clearCache()
    (appContext as? App)?.sessionCookieJar?.clear()
    (appContext as? App)?.evictConnections()
    FranceTntStreamResolver.clearAllCache()
    _uiState.update { it.copy(networkPreferences = updated) }
    showSafeToast(strings.toastNetworkSaved)

    if (_uiState.value.playbackStatus is PlaybackStatus.Error) {
      playerManager.retryCurrent()
    }
    return true
  }

  fun updateFranceSourcePreferences(
    priority: FranceTntSourcePriority,
    rememberWorkingStreams: Boolean,
  ) {
    val prev = _uiState.value.networkPreferences
    val priorityChanged = prev.franceTntSourcePriority != priority
    val updated =
      prev.copy(
        franceTntSourcePriority = priority,
        rememberWorkingFranceStreams = rememberWorkingStreams,
      )
    repository.saveNetworkPreferences(updated)
    FranceTntStreamResolver.clearAllCache()
    if (priorityChanged) {
      repository.clearRememberedFranceUrls()
    }
    _uiState.update { it.copy(networkPreferences = updated) }
    val strings = AppStringsProvider.forLanguage(_uiState.value.language)
    showSafeToast(strings.toastNetworkSaved)

    val activeChannel = _uiState.value.currentChannel
    val isFrenchTnt =
      activeChannel != null && FranceTntStreamResolver.needsDynamicResolution(activeChannel)
    if (priorityChanged && (isFrenchTnt || _uiState.value.playbackStatus is PlaybackStatus.Error)) {
      playerManager.retryCurrent()
    }
  }

  fun setFranceChannelSourceOverride(channelKey: String, mode: ChannelSourceOverride) {
    val prev = _uiState.value.networkPreferences
    val updatedMap = prev.franceChannelSourceOverrides.toMutableMap()
    if (mode == ChannelSourceOverride.OFF) {
      updatedMap.remove(channelKey)
    } else {
      updatedMap[channelKey] = mode
    }
    val updated = prev.copy(franceChannelSourceOverrides = updatedMap)
    repository.saveNetworkPreferences(updated)
    FranceTntStreamResolver.clearAllCache()
    _uiState.update { it.copy(networkPreferences = updated) }
    val strings = AppStringsProvider.forLanguage(_uiState.value.language)
    showSafeToast(strings.toastNetworkSaved)

    val activeChannel = _uiState.value.currentChannel
    if (activeChannel != null && FranceTntStreamResolver.canonicalKeyFor(activeChannel) == channelKey) {
      FranceTntStreamResolver.invalidateRememberedUrl(activeChannel)
      playerManager.retryCurrent()
    }
  }

  fun clearRememberedFranceLinks() {
    repository.clearRememberedFranceUrls()
    FranceTntStreamResolver.clearAllCache()
    val strings = AppStringsProvider.forLanguage(_uiState.value.language)
    showSafeToast(strings.toastRememberedLinksCleared)
  }

  fun clearHlsProxy() {
    val strings = AppStringsProvider.forLanguage(_uiState.value.language)
    val updated =
      _uiState.value.networkPreferences.copy(
        hlsProxyUrl = "",
        networkProxyMode = NetworkProxyMode.NONE,
        networkProxyHost = "",
        networkProxyPort = NetworkProxyMode.NONE.defaultPort,
      )
    repository.saveNetworkPreferences(updated)
    DynamicDohDns.clearCache()
    (appContext as? App)?.sessionCookieJar?.clear()
    (appContext as? App)?.evictConnections()
    FranceTntStreamResolver.clearAllCache()
    _uiState.update { it.copy(networkPreferences = updated) }
    showSafeToast(strings.toastProxyCleared)
    if (_uiState.value.playbackStatus is PlaybackStatus.Error) {
      playerManager.retryCurrent()
    }
  }

  // --- Playlist Management ---

  fun switchPlaylist(playlistId: String) {
    viewModelScope.launch {
      try {
        repository.setActivePlaylistId(playlistId)
        val lang = _uiState.value.language
        val activeSource = repository.getActivePlaylistSource(lang)
        val cached = repository.loadCachedOrBundledPlaylist(activeSource.id)

        repository.saveSelectedCategory(CategoryKeys.ALL)
        val firstCh = cached.channels.firstOrNull()
        val firstEpg = firstCh?.let { computeChannelEpg(it, _uiState.value.epgMap, lang) }
        _uiState.update {
          it.copy(
            playlistSources = repository.getAllPlaylistSources(lang),
            activePlaylistId = activeSource.id,
            activePlaylistUrl = activeSource.url,
            selectedCategory = CategoryKeys.ALL,
            channels = cached.channels,
            currentIndex = 0,
            currentChannelEpg = firstEpg,
            isPlaylistDrawerVisible = false,
            isSidebarVisible = true,
            focusRequestTarget = OsdFocusTarget.SIDEBAR_ACTIVE_CHANNEL,
            focusRequestId = it.focusRequestId + 1,
          )
        }
        firstCh?.let { playerManager.playChannel(it) }
        refreshPlaylist(silent = false)
      } catch (t: Throwable) {
        AppLogger.logError("switchPlaylist($playlistId)", t)
      }
    }
  }

  fun addCustomPlaylist(name: String, url: String): Boolean {
    val cleanUrl = url.trim()
    val strings = AppStringsProvider.forLanguage(_uiState.value.language)
    if (!cleanUrl.startsWith("http://", ignoreCase = true) &&
      !cleanUrl.startsWith("https://", ignoreCase = true)
    ) {
      showSafeToast(strings.toastInvalidUrl)
      return false
    }
    val effectiveName = name.trim().ifBlank { "Custom M3U" }
    val source = repository.addCustomPlaylist(effectiveName, cleanUrl)
    repository.saveSelectedCategory(CategoryKeys.ALL)
    val sources = repository.getAllPlaylistSources(_uiState.value.language)
    _uiState.update {
      it.copy(
        playlistSources = sources,
        activePlaylistId = source.id,
        activePlaylistUrl = source.url,
        selectedCategory = CategoryKeys.ALL,
      )
    }
    showSafeToast(strings.toastPlaylistAdded)
    refreshPlaylist(silent = false)
    return true
  }

  fun removeCustomPlaylist(playlistId: String) {
    repository.removeCustomPlaylist(playlistId)
    val lang = _uiState.value.language
    val sources = repository.getAllPlaylistSources(lang)
    val active = repository.getActivePlaylistSource(lang)
    _uiState.update {
      it.copy(
        playlistSources = sources,
        activePlaylistId = active.id,
        activePlaylistUrl = active.url,
      )
    }
    refreshPlaylist(silent = true)
  }

  fun updateActivePlaylistUrl(url: String): Boolean {
    val cleanUrl = url.trim()
    val strings = AppStringsProvider.forLanguage(_uiState.value.language)
    if (!cleanUrl.startsWith("http://", ignoreCase = true) &&
      !cleanUrl.startsWith("https://", ignoreCase = true)
    ) {
      showSafeToast(strings.toastInvalidUrl)
      return false
    }
    repository.updateActivePlaylistUrl(cleanUrl)
    val sources = repository.getAllPlaylistSources(_uiState.value.language)
    _uiState.update {
      it.copy(
        playlistSources = sources,
        activePlaylistUrl = cleanUrl,
      )
    }
    refreshPlaylist(silent = false)
    return true
  }

  fun updateChannelStreamUrl(channelId: String, newUrl: String): Boolean {
    val cleanUrl = newUrl.trim()
    val strings = AppStringsProvider.forLanguage(_uiState.value.language)
    if (!cleanUrl.startsWith("http://", ignoreCase = true) &&
      !cleanUrl.startsWith("https://", ignoreCase = true)
    ) {
      showSafeToast(strings.toastInvalidUrl)
      return false
    }
    repository.saveChannelOverride(channelId, cleanUrl)
    val updatedChannels =
      _uiState.value.channels.map { ch ->
        if (ch.id == channelId) ch.copy(streamUrl = cleanUrl) else ch
      }
    _uiState.update { it.copy(channels = updatedChannels) }
    val current = _uiState.value.currentChannel
    if (current?.id == channelId) {
      playerManager.playChannel(current)
    }
    showSafeToast(strings.toastChannelUrlSaved)
    return true
  }

  fun moveChannelInCategory(categoryKey: String, channelId: String, delta: Int) {
    if (delta == 0) return
    val normCat = CategoryKeys.normalize(categoryKey)
    val state = _uiState.value
    val categoryChannels =
      state.channels
        .filter { CategoryKeys.normalize(it.category).equals(normCat, ignoreCase = true) }
        .toMutableList()
    val idx = categoryChannels.indexOfFirst { it.id == channelId }
    if (idx < 0) return
    val targetIdx = (idx + delta).coerceIn(0, categoryChannels.lastIndex)
    if (targetIdx == idx) return

    val moved = categoryChannels.removeAt(idx)
    categoryChannels.add(targetIdx, moved)

    repository.saveCategoryChannelOrder(normCat, categoryChannels)
    val customOrders = repository.getCategoryChannelOrders()
    val reorderedAll = PlaylistRepository.applyCategoryChannelOrders(state.channels, customOrders)

    _uiState.update { st ->
      val activeId = st.currentChannel?.id
      val newIdx = reorderedAll.indexOfFirst { it.id == activeId }.takeIf { it >= 0 } ?: st.currentIndex
      st.copy(channels = reorderedAll, currentIndex = newIdx)
    }
  }

  fun resetCategoryChannelOrder(categoryKey: String) {
    val normCat = CategoryKeys.normalize(categoryKey)
    val strings = AppStringsProvider.forLanguage(_uiState.value.language)
    repository.resetCategoryChannelOrder(normCat)
    viewModelScope.launch {
      val reloaded = repository.loadCachedOrBundledPlaylist(_uiState.value.activePlaylistId)
      _uiState.update { st ->
        val activeId = st.currentChannel?.id
        val newIdx = reloaded.channels.indexOfFirst { it.id == activeId }.takeIf { it >= 0 } ?: 0
        st.copy(channels = reloaded.channels, currentIndex = newIdx)
      }
      showSafeToast(strings.toastChannelOrderReset)
    }
  }

  fun resetToDefaultPlaylist() {
    val strings = AppStringsProvider.forLanguage(_uiState.value.language)
    repository.resetToDefaultPlaylist()
    repository.saveSelectedCategory(CategoryKeys.ALL)
    viewModelScope.launch {
      val lang = _uiState.value.language
      val sources = repository.getAllPlaylistSources(lang)
      val activeSource = repository.getActivePlaylistSource(lang)
      val bundled = repository.loadCachedOrBundledPlaylist(activeSource.id)
      _uiState.update {
        it.copy(
          playlistSources = sources,
          activePlaylistId = activeSource.id,
          activePlaylistUrl = activeSource.url,
          selectedCategory = CategoryKeys.ALL,
          channels = bundled.channels,
          currentIndex = 0,
        )
      }
      bundled.channels.firstOrNull()?.let { playerManager.playChannel(it) }
      showSafeToast(strings.toastResetDefault)
      refreshPlaylist(silent = true)
    }
  }

  fun selectCategory(category: String) {
    if (!category.equals(CategoryKeys.RECORDINGS, ignoreCase = true)) {
      repository.saveSelectedCategory(category)
    }
    _uiState.update {
      it.copy(
        selectedCategory = category,
        isSidebarVisible = true,
        isPlaylistDrawerVisible = false,
        focusRequestTarget = OsdFocusTarget.SIDEBAR_ACTIVE_CHANNEL,
        focusRequestId = it.focusRequestId + 1,
      )
    }
    scheduleSidebarAutoHide()
  }

  // --- Channel Selection & Zapping ---

  fun selectChannelById(channelId: String, closeMenus: Boolean = true) {
    val index = _uiState.value.channels.indexOfFirst { it.id == channelId }
    if (index >= 0) {
      selectChannel(index, closeMenus = closeMenus)
    }
  }

  fun selectChannel(index: Int, closeMenus: Boolean = true) {
    try {
      val st = _uiState.value
      val channels = st.channels
      if (index !in channels.indices) return
      val channel = channels[index]

      if (st.playingRecording == null &&
        st.playingCatchupEpisode == null &&
        shouldReuseActivePlayback(st.currentChannel?.id, channel.id, st.playbackStatus)
      ) {
        _uiState.update {
          it.copy(
            isSidebarVisible = if (closeMenus) false else it.isSidebarVisible,
            isPlaylistDrawerVisible = if (closeMenus) false else it.isPlaylistDrawerVisible,
            isEpgScreenVisible = if (closeMenus) false else it.isEpgScreenVisible,
            isCatchupScreenVisible = if (closeMenus) false else it.isCatchupScreenVisible,
            selectedEpgProgram = if (closeMenus) null else it.selectedEpgProgram,
            isBottomBarVisible = true,
            activeDialog = OsdDialog.NONE,
            focusRequestTarget =
              if (closeMenus) OsdFocusTarget.NONE else it.focusRequestTarget,
          )
        }
        scheduleBottomBarAutoHide()
        if (!closeMenus && _uiState.value.isSidebarVisible) {
          scheduleSidebarAutoHide()
        }
        return
      }

      catchupControlsHideJob?.cancel()
      val chEpg = computeChannelEpg(channel, st.epgMap, st.language)
      repository.saveLastChannelId(channel.id)
      _uiState.update {
        it.copy(
          currentIndex = index,
          currentChannelEpg = chEpg,
          playingRecording = null,
          playingCatchupEpisode = null,
          isSidebarVisible = if (closeMenus) false else it.isSidebarVisible,
          isPlaylistDrawerVisible = if (closeMenus) false else it.isPlaylistDrawerVisible,
          isEpgScreenVisible = if (closeMenus) false else it.isEpgScreenVisible,
          isCatchupScreenVisible = if (closeMenus) false else it.isCatchupScreenVisible,
          selectedEpgProgram = if (closeMenus) null else it.selectedEpgProgram,
          isBottomBarVisible = true,
          activeDialog = OsdDialog.NONE,
          focusRequestTarget =
            if (closeMenus) OsdFocusTarget.NONE else it.focusRequestTarget,
        )
      }
      playerManager.playChannel(channel)
      scheduleBottomBarAutoHide()
      if (!closeMenus && _uiState.value.isSidebarVisible) {
        scheduleSidebarAutoHide()
      }
    } catch (t: Throwable) {
      AppLogger.logError("selectChannel($index)", t)
    }
  }

  fun nextChannel() {
    val st = _uiState.value
    val next =
      resolveAdjacentChannelIndex(
        allChannels = st.channels,
        scopedChannels = st.sidebarChannels,
        currentIndex = st.currentIndex,
        step = +1,
      )
    if (next >= 0) {
      selectChannel(next, closeMenus = false)
    }
  }

  fun previousChannel() {
    val st = _uiState.value
    val prev =
      resolveAdjacentChannelIndex(
        allChannels = st.channels,
        scopedChannels = st.sidebarChannels,
        currentIndex = st.currentIndex,
        step = -1,
      )
    if (prev >= 0) {
      selectChannel(prev, closeMenus = false)
    }
  }

  // --- OSD Flow (Sidebar -> Playlist Drawer, Bottom InfoBar, EPG, Settings) ---

  fun openChannelSidebar() {
    _uiState.update {
      val safeCategory =
        if (it.selectedCategory == CategoryKeys.RECORDINGS && it.recordings.isEmpty()) {
          CategoryKeys.ALL
        } else {
          it.selectedCategory
        }
      it.copy(
        selectedCategory = safeCategory,
        isSidebarVisible = true,
        isPlaylistDrawerVisible = false,
        isEpgScreenVisible = false,
        isSettingsVisible = false,
        isCatchupScreenVisible = false,
        activeDialog = OsdDialog.NONE,
        focusRequestTarget = OsdFocusTarget.SIDEBAR_ACTIVE_CHANNEL,
        focusRequestId = it.focusRequestId + 1,
      )
    }
    scheduleSidebarAutoHide()
  }

  fun openPlaylistDrawer() {
    _uiState.update {
      it.copy(
        isSidebarVisible = true,
        isPlaylistDrawerVisible = true,
        focusRequestTarget = OsdFocusTarget.PLAYLIST_DRAWER_ACTIVE,
        focusRequestId = it.focusRequestId + 1,
      )
    }
    scheduleSidebarAutoHide()
  }

  fun focusChannelSidebarFromDrawer() {
    _uiState.update {
      it.copy(
        isSidebarVisible = true,
        isPlaylistDrawerVisible = false,
        focusRequestTarget = OsdFocusTarget.SIDEBAR_ACTIVE_CHANNEL,
        focusRequestId = it.focusRequestId + 1,
      )
    }
    scheduleSidebarAutoHide()
  }

  fun hideSidebarAndDrawer() {
    sidebarHideJob?.cancel()
    val state = _uiState.value
    val shouldResumeLive = state.playingRecording == null && state.playbackProgress.isLocalRecording
    _uiState.update {
      val safeCategory =
        if (it.selectedCategory == CategoryKeys.RECORDINGS && it.recordings.isEmpty()) {
          CategoryKeys.ALL
        } else {
          it.selectedCategory
        }
      it.copy(
        selectedCategory = safeCategory,
        isSidebarVisible = false,
        isPlaylistDrawerVisible = false,
        focusRequestTarget = OsdFocusTarget.NONE,
      )
    }
    if (shouldResumeLive) {
      state.currentChannel?.let { playerManager.playChannel(it) }
    }
  }

  fun openBottomBar(focusActions: Boolean = true) {
    _uiState.update {
      it.copy(
        isBottomBarVisible = true,
        isSidebarVisible = false,
        isPlaylistDrawerVisible = false,
        focusRequestTarget =
          if (focusActions) OsdFocusTarget.BOTTOM_BAR_PLAY_PAUSE else OsdFocusTarget.NONE,
        focusRequestId = if (focusActions) it.focusRequestId + 1 else it.focusRequestId,
      )
    }
    scheduleBottomBarAutoHide()
  }

  fun hideBottomBar() {
    bottomBarHideJob?.cancel()
    _uiState.update {
      it.copy(
        isBottomBarVisible = false,
        focusRequestTarget = OsdFocusTarget.NONE,
      )
    }
  }

  fun openEpgScreen() {
    sidebarHideJob?.cancel()
    bottomBarHideJob?.cancel()
    _uiState.update {
      it.copy(
        isEpgScreenVisible = true,
        isSidebarVisible = false,
        isPlaylistDrawerVisible = false,
        isBottomBarVisible = false,
        isSettingsVisible = false,
        isCatchupScreenVisible = false,
        activeDialog = OsdDialog.NONE,
        focusRequestTarget = OsdFocusTarget.EPG_SCREEN,
        focusRequestId = it.focusRequestId + 1,
      )
    }
  }

  fun closeEpgScreen() {
    _uiState.update {
      it.copy(
        isEpgScreenVisible = false,
        selectedEpgProgram = null,
        focusRequestTarget = OsdFocusTarget.NONE,
      )
    }
  }

  fun openEpgProgramDetails(channel: Channel, program: EpgProgram) {
    _uiState.update {
      it.copy(selectedEpgProgram = channel to program)
    }
  }

  fun closeEpgProgramDetails() {
    _uiState.update { it.copy(selectedEpgProgram = null) }
  }

  fun playEpgProgramFromTimeshift(channel: Channel, program: EpgProgram) {
    try {
      sidebarHideJob?.cancel()
      bottomBarHideJob?.cancel()
      recordingControlsHideJob?.cancel()
      val st = _uiState.value
      val idx = st.channels.indexOfFirst { it.id == channel.id }
      val targetIndex = if (idx >= 0) idx else st.currentIndex
      val alreadyLiveSameChannel =
        st.playingRecording == null &&
          st.currentChannel?.id == channel.id &&
          st.playbackStatus is PlaybackStatus.Playing &&
          st.playbackProgress.dvrWindowMs >= AppConstants.MIN_TIMESHIFT_WINDOW_MS
      if (alreadyLiveSameChannel && playerManager.seekToEpochMillis(program.startMillis)) {
        _uiState.update { cur ->
          cur.copy(
            isEpgScreenVisible = false,
            selectedEpgProgram = null,
            isSidebarVisible = false,
            isPlaylistDrawerVisible = false,
            activeDialog = OsdDialog.NONE,
            isBottomBarVisible = true,
            focusRequestTarget = OsdFocusTarget.NONE,
          )
        }
        scheduleBottomBarAutoHide()
        return
      }
      val chEpg = computeChannelEpg(channel, st.epgMap, st.language)
      repository.saveLastChannelId(channel.id)
      _uiState.update { cur ->
        cur.copy(
          currentIndex = targetIndex,
          currentChannelEpg = chEpg,
          playingRecording = null,
          isEpgScreenVisible = false,
          selectedEpgProgram = null,
          isSidebarVisible = false,
          isPlaylistDrawerVisible = false,
          activeDialog = OsdDialog.NONE,
          isBottomBarVisible = true,
          focusRequestTarget = OsdFocusTarget.NONE,
        )
      }
      playerManager.playChannelAtEpoch(channel, program.startMillis)
      scheduleBottomBarAutoHide()
    } catch (t: Throwable) {
      AppLogger.logError("playEpgProgramFromTimeshift", t)
    }
  }

  fun getTimeshiftProgramsForChannel(
    channel: Channel,
    nowMillis: Long = System.currentTimeMillis(),
  ): List<EpgProgram> {
    val st = _uiState.value
    val windowMs =
      if (channel.id == st.currentChannel?.id &&
        st.playbackProgress.dvrWindowMs >= AppConstants.MIN_TIMESHIFT_WINDOW_MS
      ) {
        st.playbackProgress.dvrWindowMs
      } else {
        st.channelTimeshiftWindowsMs[channel.id] ?: 0L
      }
    if (windowMs < AppConstants.MIN_TIMESHIFT_WINDOW_MS) return emptyList()
    val windowStart =
      if (channel.id == st.currentChannel?.id && st.playbackProgress.windowStartEpochMs > 0L) {
        st.playbackProgress.windowStartEpochMs
      } else {
        nowMillis - windowMs
      }
    val epg = computeChannelEpg(channel, st.epgMap, st.language, st.epgTimeZoneMode, nowMillis)
    return epg.upcoming
      .filter { prog -> prog.startMillis < nowMillis && prog.endMillis > windowStart }
      .distinctBy { "${it.startMillis}_${it.title}" }
      .sortedByDescending { it.startMillis }
  }

  fun onAppBackgrounded() {
    if (stoppedInBackground) return
    stoppedInBackground = true
    bottomBarHideJob?.cancel()
    sidebarHideJob?.cancel()
    recordingControlsHideJob?.cancel()
    catchupControlsHideJob?.cancel()
    playerManager.stopForBackground()
  }

  fun onAppForegrounded() {
    val state = _uiState.value
    val resumeChannel =
      shouldResumeOnForeground(
        wasStoppedInBackground = stoppedInBackground,
        isPlayingLocalRecording = state.playingRecording != null,
        currentChannel = state.currentChannel,
        isPlayingCatchup = state.playingCatchupEpisode != null,
      )
    stoppedInBackground = false
    if (resumeChannel != null) {
      playerManager.playChannel(resumeChannel)
      resetOsdTimers()
    }
  }

  fun setEpgTimeZoneMode(mode: EpgTimeZoneMode) {
    repository.saveEpgTimeZoneMode(mode)
    generatedEpgCache.clear()
    _uiState.update { st ->
      st.copy(
        epgTimeZoneMode = mode,
        currentChannelEpg =
          st.currentChannel?.let { computeChannelEpg(it, st.epgMap, st.language, mode) },
      )
    }
    DvrAlarmScheduler.syncAlarms(appContext)
  }

  // --- DVR Live Recording, Scheduled Recording, Daily Rules & Playback ---

  fun toggleLiveRecording() {
    val st = _uiState.value
    val strings = AppStringsProvider.forLanguage(st.language)
    if (dvrRecorder.isRecording()) {
      dvrRecorder.stopRecording()
      resetOsdTimers()
      return
    }
    val channel = st.currentChannel ?: return
    val currentTitle =
      st.currentChannelEpg?.current?.title
        ?: channel.programTitle.ifBlank { channel.displayName(st.language) }
    val streamUrl = playerManager.currentResolvedStreamUrl().ifBlank { channel.streamUrl }
    val customHeaders = playerManager.currentResolvedCustomHeaders()
    val quality = playerManager.currentRecordingQualityTarget()
    val targetFile = recordingRepository.createTargetFile(channel, currentTitle, System.currentTimeMillis())
    showSafeToast(strings.recordingStartedToast(currentTitle))
    DvrRuntimeCoordinator.activeRecordingId = "live_${channel.id}"
    dvrRecorder.startRecording(
      scope = viewModelScope,
      channel = channel,
      streamUrl = streamUrl,
      programTitle = currentTitle,
      channelDisplayName = channel.displayName(st.language),
      targetFile = targetFile,
      preferredHeight = quality.first,
      preferredBitrate = quality.second,
      preferredQualityLabel = quality.third,
      targetEndMillis = null,
      isAutoDaily = false,
      customHeaders = customHeaders,
      onCompleted = { result ->
        DvrRuntimeCoordinator.activeRecordingId = null
        result
          .onSuccess { item ->
            val updated = recordingRepository.addRecording(item)
            _uiState.update { cur -> cur.copy(recordings = updated) }
            showSafeToast(strings.recordingSavedToast(item.programTitle))
          }
          .onFailure {
            showSafeToast(strings.recordingFailedToast)
          }
      },
    )
    resetOsdTimers()
  }

  private fun startRecordingInternal(
    channel: Channel,
    programTitle: String,
    targetEndMillis: Long?,
    isAutoDaily: Boolean,
    qualityOverride: Triple<Int, Int, String>?,
  ) {
    val st = _uiState.value
    val strings = AppStringsProvider.forLanguage(st.language)
    DvrRuntimeCoordinator.activeRecordingId = "vm_${channel.id}_${System.currentTimeMillis()}"
    viewModelScope.launch(Dispatchers.IO) {
      val (resolvedRawUrl, resolvedHeaders) =
        when {
          st.currentChannel?.id == channel.id && playerManager.currentResolvedStreamUrl().isNotBlank() ->
            playerManager.currentResolvedStreamUrl() to playerManager.currentResolvedCustomHeaders()
          FranceTntStreamResolver.needsDynamicResolution(channel) -> {
            val res = FranceTntStreamResolver.resolveStream(channel, App.sharedClient(appContext))
            res.primaryUrl to res.customHeaders
          }
          MoroccanPartnerResolver.needsDynamicResolution(channel) ->
            MoroccanPartnerResolver.resolveStream(channel, App.sharedClient(appContext)).primaryUrl to emptyMap()
          SnrtStreamResolver.isSnrtOrEasyBroadcast(channel) ->
            SnrtStreamResolver.resolveStream(channel, App.sharedClient(appContext)).primaryUrl to emptyMap()
          NewsStreamResolver.needsDynamicResolution(channel) -> {
            val res = NewsStreamResolver.resolveStream(channel, App.sharedClient(appContext))
            res.primaryUrl to res.customHeaders
          }
          else -> channel.streamUrl to emptyMap()
        }
      val resolvedUrl = resolvedRawUrl.ifBlank { channel.streamUrl }

      val quality = qualityOverride ?: playerManager.currentRecordingQualityTarget()
      val targetFile =
        recordingRepository.createTargetFile(channel, programTitle, System.currentTimeMillis())
      showSafeToast(strings.recordingStartedToast(programTitle))
      dvrRecorder.startRecording(
        scope = viewModelScope,
        channel = channel,
        streamUrl = resolvedUrl,
        programTitle = programTitle,
        channelDisplayName = channel.displayName(st.language),
        targetFile = targetFile,
        preferredHeight = quality.first,
        preferredBitrate = quality.second,
        preferredQualityLabel = quality.third,
        targetEndMillis = targetEndMillis,
        isAutoDaily = isAutoDaily,
        customHeaders = resolvedHeaders,
        onCompleted = { result ->
          DvrRuntimeCoordinator.activeRecordingId = null
          result
            .onSuccess { item ->
              val updated = recordingRepository.addRecording(item)
              _uiState.update { cur -> cur.copy(recordings = updated) }
              showSafeToast(strings.recordingSavedToast(item.programTitle))
            }
            .onFailure {
              showSafeToast(strings.recordingFailedToast)
            }
        },
      )
    }
  }

  fun scheduleEpgRecording(channel: Channel, program: EpgProgram) {
    val now = System.currentTimeMillis()
    val quality = playerManager.currentRecordingQualityTarget()
    // If program is currently airing (or within the 15s pre-roll window), start recording immediately until endMillis
    val triggerAt = (program.startMillis - ScheduledRecording.PRE_ROLL_MILLIS).coerceAtLeast(0L)
    if (now >= triggerAt && now < program.endMillis - 2_000L) {
      if (!dvrRecorder.isRecording() && DvrRuntimeCoordinator.activeRecordingId == null) {
        startRecordingInternal(
          channel = channel,
          programTitle = program.title,
          targetEndMillis = program.endMillis,
          isAutoDaily = false,
          qualityOverride = quality,
        )
      }
      return
    }
    if (program.endMillis <= now) return
    val item =
      ScheduledRecording(
        id = "sched_${UUID.randomUUID().toString().take(8)}",
        channelId = channel.id,
        channelNameAr = channel.nameAr,
        channelNameEn = channel.nameEn,
        programTitle = program.title,
        programStartMillis = program.startMillis,
        programEndMillis = program.endMillis,
        triggerStartMillis = triggerAt,
        preferredQualityHeight = quality.first,
        preferredQualityBitrate = quality.second,
        preferredQualityLabel = quality.third,
      )
    val updated = recordingRepository.addScheduledRecording(item)
    _uiState.update { it.copy(scheduledRecordings = updated) }
    DvrAlarmScheduler.syncAlarms(appContext)
  }

  fun cancelScheduledRecording(scheduleId: String) {
    val updated = recordingRepository.removeScheduledRecording(scheduleId)
    _uiState.update { it.copy(scheduledRecordings = updated) }
    DvrAlarmScheduler.syncAlarms(appContext)
  }

  fun toggleDailyRecordingRule(channel: Channel, program: EpgProgram) {
    val existing =
      _uiState.value.dailyRules.firstOrNull {
        it.channelId == channel.id &&
          it.programTitleQuery.equals(program.title, ignoreCase = true)
      }
    if (existing != null) {
      val updated = recordingRepository.removeDailyRule(existing.id)
      _uiState.update { it.copy(dailyRules = updated) }
    } else {
      val hhMm = EpgTimeFormatter.formatTime(program.startMillis, _uiState.value.epgTimeZoneMode)
      val durMin = ((program.endMillis - program.startMillis) / 60_000L).toInt().coerceIn(5, 360)
      val rule =
        DailyRecordingRule(
          id = "daily_${UUID.randomUUID().toString().take(8)}",
          channelId = channel.id,
          channelNameAr = channel.nameAr,
          channelNameEn = channel.nameEn,
          programTitleQuery = program.title,
          startTimeHhMm = hhMm,
          durationMinutes = durMin,
          enabled = true,
        )
      val updated = recordingRepository.upsertDailyRule(rule)
      _uiState.update { it.copy(dailyRules = updated) }
    }
    DvrAlarmScheduler.syncAlarms(appContext)
  }

  fun toggleDailyRuleEnabled(ruleId: String) {
    val updated = recordingRepository.toggleDailyRule(ruleId)
    _uiState.update { it.copy(dailyRules = updated) }
    DvrAlarmScheduler.syncAlarms(appContext)
  }

  fun deleteDailyRule(ruleId: String) {
    val updated = recordingRepository.removeDailyRule(ruleId)
    _uiState.update { it.copy(dailyRules = updated) }
    DvrAlarmScheduler.syncAlarms(appContext)
  }

  fun setRetentionPolicy(policy: RecordingRetentionPolicy) {
    recordingRepository.saveRetentionPolicy(policy)
    val remaining = recordingRepository.purgeExpiredRecordings()
    _uiState.update { it.copy(retentionPolicy = policy, recordings = remaining) }
  }

  fun playRecording(item: RecordingItem) {
    bottomBarHideJob?.cancel()
    sidebarHideJob?.cancel()
    recordingControlsHideJob?.cancel()
    catchupControlsHideJob?.cancel()
    isRecordingDeleteModalOpen = false
    _uiState.update {
      it.copy(
        playingRecording = item,
        playingCatchupEpisode = null,
        isRecordingControlsVisible = true,
        isSidebarVisible = false,
        isPlaylistDrawerVisible = false,
        isEpgScreenVisible = false,
        isCatchupScreenVisible = false,
        selectedEpgProgram = null,
        isBottomBarVisible = false,
        focusRequestTarget = OsdFocusTarget.RECORDING_PLAYER_CONTROLS,
        focusRequestId = it.focusRequestId + 1,
      )
    }
    playerManager.playRecordedFile(item)
    scheduleRecordingControlsAutoHide()
  }

  fun closeRecordingPlayer(reopenRecordingsSidebar: Boolean = true) {
    recordingControlsHideJob?.cancel()
    isRecordingDeleteModalOpen = false
    val state = _uiState.value
    val canReopenRecordings = reopenRecordingsSidebar && state.recordings.isNotEmpty()
    // Detach ExoPlayer from the local recording file and resume the last active channel cleanly.
    state.currentChannel?.let { playerManager.playChannel(it) } ?: playerManager.pausePlayer()
    _uiState.update { st ->
      st.copy(
        playingRecording = null,
        isRecordingControlsVisible = true,
        selectedCategory =
          if (canReopenRecordings) CategoryKeys.RECORDINGS
          else if (st.selectedCategory == CategoryKeys.RECORDINGS) CategoryKeys.ALL
          else st.selectedCategory,
        isSidebarVisible = canReopenRecordings,
        isPlaylistDrawerVisible = false,
        isBottomBarVisible = !canReopenRecordings,
        focusRequestTarget =
          if (canReopenRecordings) OsdFocusTarget.SIDEBAR_ACTIVE_CHANNEL else OsdFocusTarget.NONE,
        focusRequestId = if (canReopenRecordings) st.focusRequestId + 1 else st.focusRequestId,
      )
    }
    if (canReopenRecordings) {
      scheduleSidebarAutoHide()
    } else {
      scheduleBottomBarAutoHide()
    }
  }

  fun toggleRecordingControls() {
    val nextVisible = !_uiState.value.isRecordingControlsVisible
    _uiState.update {
      it.copy(
        isRecordingControlsVisible = nextVisible,
        focusRequestTarget =
          if (nextVisible) OsdFocusTarget.RECORDING_PLAYER_CONTROLS else OsdFocusTarget.NONE,
        focusRequestId = if (nextVisible) it.focusRequestId + 1 else it.focusRequestId,
      )
    }
    if (nextVisible) {
      scheduleRecordingControlsAutoHide()
    } else {
      recordingControlsHideJob?.cancel()
    }
  }

  fun showRecordingControls() {
    _uiState.update {
      it.copy(
        isRecordingControlsVisible = true,
        focusRequestTarget = OsdFocusTarget.RECORDING_PLAYER_CONTROLS,
        focusRequestId = it.focusRequestId + 1,
      )
    }
    scheduleRecordingControlsAutoHide()
  }

  fun hideRecordingControls() {
    recordingControlsHideJob?.cancel()
    _uiState.update {
      it.copy(
        isRecordingControlsVisible = false,
        focusRequestTarget = OsdFocusTarget.NONE,
      )
    }
  }

  fun setRecordingDeleteModalOpen(open: Boolean) {
    isRecordingDeleteModalOpen = open
    if (open) {
      recordingControlsHideJob?.cancel()
    } else if (_uiState.value.playingRecording != null && _uiState.value.isRecordingControlsVisible) {
      scheduleRecordingControlsAutoHide()
    }
  }

  fun seekPlaybackBy(deltaMs: Long) {
    playerManager.seekByMillis(deltaMs)
    resetOsdTimers()
  }

  fun seekPlaybackTo(positionMs: Long) {
    playerManager.seekToPositionMillis(positionMs)
    resetOsdTimers()
  }

  fun jumpToLiveEdge() {
    playerManager.jumpToLive()
    resetOsdTimers()
  }

  fun deleteRecording(recordingId: String) {
    val snapshot = _uiState.value
    val wasPlayingDeleted = snapshot.playingRecording?.id == recordingId
    isRecordingDeleteModalOpen = false
    viewModelScope.launch {
      val updated = withContext(Dispatchers.IO) { recordingRepository.deleteRecording(recordingId) }
      _uiState.update { st ->
        val nextCategory =
          if (st.selectedCategory == CategoryKeys.RECORDINGS && updated.isEmpty()) CategoryKeys.ALL
          else st.selectedCategory
        st.copy(
          recordings = updated,
          selectedCategory = nextCategory,
        )
      }
      if (wasPlayingDeleted) {
        closeRecordingPlayer(reopenRecordingsSidebar = updated.isNotEmpty())
      }
    }
  }

  fun openSettingsScreen(initialTab: SettingsTab = SettingsTab.LANGUAGE) {
    sidebarHideJob?.cancel()
    bottomBarHideJob?.cancel()
    catchupControlsHideJob?.cancel()
    _uiState.update {
      it.copy(
        isSettingsVisible = true,
        settingsInitialTab = initialTab,
        editingSettingsChannel = null,
        isSidebarVisible = false,
        isPlaylistDrawerVisible = false,
        isBottomBarVisible = false,
        isEpgScreenVisible = false,
        isCatchupScreenVisible = false,
        isAlJazeeraAccountDialogVisible = false,
        selectedEpgProgram = null,
        isStartupUpdateDialogVisible = false,
        activeDialog = OsdDialog.NONE,
        focusRequestTarget = OsdFocusTarget.SETTINGS_SCREEN,
        focusRequestId = it.focusRequestId + 1,
      )
    }
  }

  fun startEditingSettingsChannel(channel: Channel) {
    _uiState.update { it.copy(editingSettingsChannel = channel) }
  }

  fun dismissEditingSettingsChannel() {
    _uiState.update { it.copy(editingSettingsChannel = null) }
  }

  fun closeSettingsScreen() {
    _uiState.update {
      it.copy(
        isSettingsVisible = false,
        editingSettingsChannel = null,
        isBottomBarVisible = it.playingCatchupEpisode == null && it.playingRecording == null,
        focusRequestTarget =
          if (it.playingCatchupEpisode != null) OsdFocusTarget.CATCHUP_PLAYER_CONTROLS
          else if (it.playingRecording != null) OsdFocusTarget.RECORDING_PLAYER_CONTROLS
          else OsdFocusTarget.BOTTOM_BAR_PLAY_PAUSE,
        focusRequestId = it.focusRequestId + 1,
      )
    }
    if (_uiState.value.isBottomBarVisible) {
      scheduleBottomBarAutoHide()
    }
  }

  // --- Catchup (Al Jazeera 360 / aljazeera.net & 2M.ma) ---

  fun openCatchupScreen() {
    sidebarHideJob?.cancel()
    bottomBarHideJob?.cancel()
    recordingControlsHideJob?.cancel()
    catchupControlsHideJob?.cancel()
    val st = _uiState.value
    val targetChannelId =
      st.selectedCatchupChannelId.ifBlank { CatchupRepository.CHANNEL_ALJAZEERA }
    _uiState.update {
      it.copy(
        isCatchupScreenVisible = true,
        isSidebarVisible = false,
        isPlaylistDrawerVisible = false,
        isBottomBarVisible = false,
        isEpgScreenVisible = false,
        isSettingsVisible = false,
        selectedEpgProgram = null,
        isStartupUpdateDialogVisible = false,
        activeDialog = OsdDialog.NONE,
        selectedCatchupChannelId = targetChannelId,
        catchupErrorHint = null,
        alJazeera360AccountState = catchupRepository.getAccountState(),
        focusRequestTarget = OsdFocusTarget.CATCHUP_SCREEN,
        focusRequestId = it.focusRequestId + 1,
      )
    }
    if (st.catchupShows.isEmpty() || st.catchupShows.firstOrNull()?.channelId != targetChannelId) {
      selectCatchupChannel(targetChannelId, forceRefresh = false)
    }
  }

  fun closeCatchupScreen() {
    catchupShowsJob?.cancel()
    catchupEpisodesJob?.cancel()
    catchupResolveJob?.cancel()
    val hadPlayingEpisode = _uiState.value.playingCatchupEpisode != null
    _uiState.update {
      it.copy(
        isCatchupScreenVisible = false,
        isAlJazeeraAccountDialogVisible = false,
        isResolvingCatchupEpisode = false,
        resolvingCatchupEpisodeId = null,
        catchupErrorHint = null,
        isCatchupControlsVisible = hadPlayingEpisode,
        isBottomBarVisible = !hadPlayingEpisode && it.playingRecording == null,
        focusRequestTarget =
          if (hadPlayingEpisode) OsdFocusTarget.CATCHUP_PLAYER_CONTROLS else OsdFocusTarget.NONE,
        focusRequestId = if (hadPlayingEpisode) it.focusRequestId + 1 else it.focusRequestId,
      )
    }
    if (hadPlayingEpisode) {
      scheduleCatchupControlsAutoHide()
    } else if (_uiState.value.isBottomBarVisible) {
      scheduleBottomBarAutoHide()
    }
  }

  fun selectCatchupChannel(channelId: String, forceRefresh: Boolean = false) {
    catchupShowsJob?.cancel()
    catchupEpisodesJob?.cancel()
    val lang = _uiState.value.language
    _uiState.update {
      it.copy(
        selectedCatchupChannelId = channelId,
        isLoadingCatchupShows = true,
        isLoadingCatchupEpisodes = false,
        catchupErrorHint = null,
      )
    }
    catchupShowsJob =
      viewModelScope.launch {
        val shows =
          runCatching {
            catchupRepository.fetchShows(
              channelId = channelId,
              language = lang,
              forceRefresh = forceRefresh,
            )
          }.getOrElse { err ->
            AppLogger.logError("selectCatchupChannel($channelId)", err)
            emptyList()
          }
        if (_uiState.value.selectedCatchupChannelId != channelId) return@launch
        val selectedShow =
          shows.firstOrNull { it.id == _uiState.value.selectedCatchupShowId } ?: shows.firstOrNull()
        _uiState.update {
          it.copy(
            catchupShows = shows,
            selectedCatchupShowId = selectedShow?.id.orEmpty(),
            catchupEpisodes = if (selectedShow == null) emptyList() else it.catchupEpisodes,
            isLoadingCatchupShows = false,
          )
        }
        if (selectedShow != null) {
          selectCatchupShow(selectedShow, forceRefresh = forceRefresh)
        }
      }
  }

  fun selectCatchupShow(show: CatchupShow, forceRefresh: Boolean = false) {
    catchupEpisodesJob?.cancel()
    val lang = _uiState.value.language
    val channelId = show.channelId
    _uiState.update {
      it.copy(
        selectedCatchupChannelId = channelId,
        selectedCatchupShowId = show.id,
        isLoadingCatchupEpisodes = true,
        catchupEpisodes = emptyList(),
        catchupErrorHint = null,
      )
    }
    catchupEpisodesJob =
      viewModelScope.launch {
        val episodes =
          runCatching {
            catchupRepository.fetchEpisodes(
              channelId = channelId,
              show = show,
              language = lang,
              sortOrder = _uiState.value.catchupSortOrder,
              forceRefresh = forceRefresh,
            )
          }.getOrElse { err ->
            AppLogger.logError("selectCatchupShow(${show.id})", err)
            emptyList()
          }
        if (_uiState.value.selectedCatchupShowId != show.id) return@launch
        val strings = AppStringsProvider.forLanguage(_uiState.value.language)
        _uiState.update {
          it.copy(
            catchupEpisodes = episodes,
            isLoadingCatchupEpisodes = false,
            catchupErrorHint = if (episodes.isEmpty()) strings.catchupNoEpisodes else null,
          )
        }
      }
  }

  fun refreshCatchupCurrent() {
    val st = _uiState.value
    val activeShow = st.catchupShows.firstOrNull { it.id == st.selectedCatchupShowId }
    if (activeShow != null) {
      selectCatchupShow(activeShow, forceRefresh = true)
    } else {
      selectCatchupChannel(st.selectedCatchupChannelId.ifBlank { CatchupRepository.CHANNEL_ALJAZEERA }, forceRefresh = true)
    }
  }

  fun playCatchupEpisode(episode: CatchupEpisode) {
    if (_uiState.value.isResolvingCatchupEpisode) return
    catchupResolveJob?.cancel()
    _uiState.update {
      it.copy(
        isResolvingCatchupEpisode = true,
        resolvingCatchupEpisodeId = episode.id,
        catchupErrorHint = null,
      )
    }
    catchupResolveJob =
      viewModelScope.launch {
        val resolved =
          runCatching { catchupRepository.resolvePlayableEpisodeStream(episode) }
            .onFailure { err -> AppLogger.logError("playCatchupEpisode(${episode.id})", err) }
            .getOrNull()

        val strings = AppStringsProvider.forLanguage(_uiState.value.language)
        if (resolved == null) {
          _uiState.update {
            it.copy(
              isResolvingCatchupEpisode = false,
              resolvingCatchupEpisodeId = null,
              catchupErrorHint = strings.catchupEpisodeResolveFailed,
            )
          }
          showSafeToast(strings.catchupEpisodeResolveFailed)
          return@launch
        }

        if (resolved.authRequired || resolved.streamUrl.isBlank()) {
          _uiState.update {
            it.copy(
              isResolvingCatchupEpisode = false,
              resolvingCatchupEpisodeId = null,
              catchupErrorHint = strings.catchupAuthRequiredHint,
              isAlJazeeraAccountDialogVisible =
                episode.channelId == CatchupRepository.CHANNEL_ALJAZEERA,
              alJazeeraAccountError = strings.catchupAuthRequiredHint,
            )
          }
          return@launch
        }

        bottomBarHideJob?.cancel()
        sidebarHideJob?.cancel()
        recordingControlsHideJob?.cancel()
        catchupControlsHideJob?.cancel()
        _uiState.update {
          it.copy(
            isResolvingCatchupEpisode = false,
            resolvingCatchupEpisodeId = null,
            catchupErrorHint = null,
            isCatchupScreenVisible = false,
            isAlJazeeraAccountDialogVisible = false,
            playingRecording = null,
            playingCatchupEpisode = resolved.episode,
            isCatchupControlsVisible = true,
            isBottomBarVisible = false,
            isSidebarVisible = false,
            isPlaylistDrawerVisible = false,
            focusRequestTarget = OsdFocusTarget.CATCHUP_PLAYER_CONTROLS,
            focusRequestId = it.focusRequestId + 1,
          )
        }
        playerManager.playCatchupMedia(
          title = resolved.episode.title,
          streamUrl = resolved.streamUrl,
          backupUrl = resolved.backupUrl,
          customHeaders = resolved.customHeaders,
        )
        scheduleCatchupControlsAutoHide()
      }
  }

  fun closeCatchupPlayer(reopenCatchup: Boolean = true) {
    catchupControlsHideJob?.cancel()
    val state = _uiState.value
    // Detach ExoPlayer from VOD and resume last live channel cleanly
    state.currentChannel?.let { playerManager.playChannel(it) } ?: playerManager.pausePlayer()
    _uiState.update { st ->
      st.copy(
        playingCatchupEpisode = null,
        isCatchupControlsVisible = true,
        isCatchupScreenVisible = reopenCatchup,
        isBottomBarVisible = !reopenCatchup,
        focusRequestTarget =
          if (reopenCatchup) OsdFocusTarget.CATCHUP_SCREEN else OsdFocusTarget.NONE,
        focusRequestId = if (reopenCatchup) st.focusRequestId + 1 else st.focusRequestId,
      )
    }
    if (!reopenCatchup) {
      scheduleBottomBarAutoHide()
    }
  }

  fun showCatchupControls() {
    if (_uiState.value.playingCatchupEpisode == null) return
    _uiState.update {
      it.copy(
        isCatchupControlsVisible = true,
        focusRequestTarget = OsdFocusTarget.CATCHUP_PLAYER_CONTROLS,
        focusRequestId = it.focusRequestId + 1,
      )
    }
    scheduleCatchupControlsAutoHide()
  }

  fun toggleCatchupControls() {
    val nextVisible = !_uiState.value.isCatchupControlsVisible
    _uiState.update {
      it.copy(
        isCatchupControlsVisible = nextVisible,
        focusRequestTarget =
          if (nextVisible) OsdFocusTarget.CATCHUP_PLAYER_CONTROLS else OsdFocusTarget.NONE,
        focusRequestId = if (nextVisible) it.focusRequestId + 1 else it.focusRequestId,
      )
    }
    if (nextVisible) {
      scheduleCatchupControlsAutoHide()
    } else {
      catchupControlsHideJob?.cancel()
    }
  }

  fun openAlJazeeraAccountDialog() {
    _uiState.update {
      it.copy(
        isAlJazeeraAccountDialogVisible = true,
        alJazeeraAccountError = null,
        alJazeera360AccountState = catchupRepository.getAccountState(),
      )
    }
  }

  fun dismissAlJazeeraAccountDialog() {
    _uiState.update {
      it.copy(
        isAlJazeeraAccountDialogVisible = false,
        isSigningInAlJazeera = false,
        alJazeeraAccountError = null,
      )
    }
  }

  fun signInAlJazeera360(
    email: String,
    password: String,
    manualTokenOrCookie: String,
  ) {
    if (_uiState.value.isSigningInAlJazeera) return
    _uiState.update {
      it.copy(isSigningInAlJazeera = true, alJazeeraAccountError = null)
    }
    viewModelScope.launch {
      val result =
        catchupRepository.signInAlJazeera360(
          email = email,
          password = password,
          manualCookieOrToken = manualTokenOrCookie,
        )
      val strings = AppStringsProvider.forLanguage(_uiState.value.language)
      result
        .onSuccess { accountState ->
          _uiState.update {
            it.copy(
              isSigningInAlJazeera = false,
              isAlJazeeraAccountDialogVisible = false,
              alJazeeraAccountError = null,
              alJazeera360AccountState = accountState,
              catchupErrorHint = null,
            )
          }
          showSafeToast(strings.aj360AccountSignInSuccess)
          if (_uiState.value.selectedCatchupChannelId == CatchupRepository.CHANNEL_ALJAZEERA) {
            refreshCatchupCurrent()
          }
        }
        .onFailure { err ->
          AppLogger.logError("signInAlJazeera360", err)
          val reason =
            err.message?.takeIf { it.contains("HTTP", ignoreCase = true) }?.let { " ($it)" }.orEmpty()
          _uiState.update {
            it.copy(
              isSigningInAlJazeera = false,
              alJazeeraAccountError = "${strings.aj360AccountSignInFailed}$reason",
            )
          }
        }
    }
  }

  fun openCatchupSettings() {
    openSettingsScreen(SettingsTab.CATCHUP)
  }

  fun openAlJazeeraWebViewLogin() {
    _uiState.update {
      it.copy(
        isAlJazeeraWebViewVisible = true,
        isAlJazeeraAccountDialogVisible = false,
        alJazeeraAccountError = null,
      )
    }
  }

  fun dismissAlJazeeraWebViewLogin() {
    _uiState.update {
      it.copy(isAlJazeeraWebViewVisible = false)
    }
  }

  fun saveAlJazeera360WebViewSession(
    email: String,
    accessToken: String,
    cookies: String,
  ) {
    val accountState =
      catchupRepository.saveWebViewSession(
        email = email,
        accessToken = accessToken,
        cookies = cookies,
      )
    val strings = AppStringsProvider.forLanguage(_uiState.value.language)
    if (!accountState.isSignedIn) {
      showSafeToast(strings.aj360WebViewNotSignedIn)
      _uiState.update { it.copy(alJazeera360AccountState = accountState) }
      return
    }
    _uiState.update {
      it.copy(
        alJazeera360AccountState = accountState,
        isAlJazeeraWebViewVisible = false,
        isAlJazeeraAccountDialogVisible = false,
        alJazeeraAccountError = null,
        catchupErrorHint = null,
      )
    }
    showSafeToast(strings.aj360AccountSignInSuccess)
    if (_uiState.value.isCatchupScreenVisible &&
      _uiState.value.selectedCatchupChannelId == CatchupRepository.CHANNEL_ALJAZEERA
    ) {
      refreshCatchupCurrent()
    }
  }

  fun setCatchupSortOrder(order: CatchupSortOrder) {
    repository.saveCatchupSortOrder(order)
    _uiState.update { st ->
      st.copy(
        catchupSortOrder = order,
        catchupEpisodes = CatchupRepository.sortEpisodes(st.catchupEpisodes, order),
      )
    }
    if (_uiState.value.isCatchupScreenVisible) {
      refreshCatchupCurrent()
    }
  }

  fun clearCatchupCache() {
    catchupRepository.clearCache()
    val strings = AppStringsProvider.forLanguage(_uiState.value.language)
    showSafeToast(strings.toastCatchupCacheCleared)
    if (_uiState.value.isCatchupScreenVisible) {
      refreshCatchupCurrent()
    }
  }

  fun signOutAlJazeera360() {
    val accountState = catchupRepository.signOutAlJazeera360()
    _uiState.update {
      it.copy(
        alJazeera360AccountState = accountState,
        alJazeeraAccountError = null,
        isAlJazeeraAccountDialogVisible = false,
      )
    }
  }

  fun handleBackPress() {
    val state = _uiState.value
    when {
      state.isExitConfirmVisible -> dismissExitConfirmation()
      state.isDebugLogVisible -> hideDebugLog()
      state.isStartupUpdateDialogVisible -> dismissStartupUpdateDialog()
      state.isAlJazeeraWebViewVisible -> dismissAlJazeeraWebViewLogin()
      state.activeDialog != OsdDialog.NONE -> closeDialog()
      state.editingSettingsChannel != null -> dismissEditingSettingsChannel()
      state.isSettingsVisible -> closeSettingsScreen()
      state.isAlJazeeraAccountDialogVisible -> dismissAlJazeeraAccountDialog()
      state.isCatchupScreenVisible -> closeCatchupScreen()
      state.selectedEpgProgram != null -> closeEpgProgramDetails()
      state.isEpgScreenVisible -> closeEpgScreen()
      state.isPlaylistDrawerVisible -> focusChannelSidebarFromDrawer()
      state.isSidebarVisible -> hideSidebarAndDrawer()
      state.playingCatchupEpisode != null -> {
        if (state.isCatchupControlsVisible) {
          _uiState.update {
            it.copy(isCatchupControlsVisible = false, focusRequestTarget = OsdFocusTarget.NONE)
          }
          catchupControlsHideJob?.cancel()
        } else {
          closeCatchupPlayer(reopenCatchup = true)
        }
      }
      state.playingRecording != null -> {
        if (state.isRecordingControlsVisible) {
          hideRecordingControls()
        } else {
          closeRecordingPlayer(reopenRecordingsSidebar = true)
        }
      }
      state.isBottomBarVisible -> hideBottomBar()
      else -> showExitConfirmation()
    }
  }

  fun toggleScreenOsdOnTap() {
    val state = _uiState.value
    if (state.isSettingsVisible ||
      state.isEpgScreenVisible ||
      state.isCatchupScreenVisible ||
      state.isAlJazeeraAccountDialogVisible ||
      state.activeDialog != OsdDialog.NONE
    ) {
      return
    }
    if (state.playingCatchupEpisode != null) {
      toggleCatchupControls()
      return
    }
    if (state.playingRecording != null) {
      toggleRecordingControls()
      return
    }
    if (state.isSidebarVisible || state.isBottomBarVisible) {
      hideAllOsds()
    } else {
      openBottomBar(focusActions = false)
    }
  }

  fun hideAllOsds() {
    sidebarHideJob?.cancel()
    bottomBarHideJob?.cancel()
    _uiState.update {
      val safeCategory =
        if (it.selectedCategory == CategoryKeys.RECORDINGS && it.recordings.isEmpty()) {
          CategoryKeys.ALL
        } else {
          it.selectedCategory
        }
      it.copy(
        selectedCategory = safeCategory,
        isSidebarVisible = false,
        isPlaylistDrawerVisible = false,
        isBottomBarVisible = false,
        activeDialog = OsdDialog.NONE,
        focusRequestTarget = OsdFocusTarget.NONE,
      )
    }
  }

  fun resetOsdTimers() {
    if (_uiState.value.isBottomBarVisible) scheduleBottomBarAutoHide()
    if (_uiState.value.isSidebarVisible) scheduleSidebarAutoHide()
    if (_uiState.value.playingRecording != null && _uiState.value.isRecordingControlsVisible) {
      scheduleRecordingControlsAutoHide()
    }
    if (_uiState.value.playingCatchupEpisode != null && _uiState.value.isCatchupControlsVisible) {
      scheduleCatchupControlsAutoHide()
    }
  }

  private fun scheduleCatchupControlsAutoHide() {
    catchupControlsHideJob?.cancel()
    val timeoutSec = _uiState.value.remotePreferences.osdTimeoutSeconds
    if (timeoutSec <= 0) return
    catchupControlsHideJob =
      viewModelScope.launch {
        delay(timeoutSec * 1000L)
        val s = _uiState.value
        if (s.playingCatchupEpisode != null &&
          s.isCatchupControlsVisible &&
          !s.isCatchupScreenVisible &&
          !s.isSettingsVisible &&
          !s.isEpgScreenVisible &&
          s.activeDialog == OsdDialog.NONE
        ) {
          _uiState.update {
            it.copy(
              isCatchupControlsVisible = false,
              focusRequestTarget = OsdFocusTarget.NONE,
            )
          }
        }
      }
  }

  private fun scheduleRecordingControlsAutoHide() {
    recordingControlsHideJob?.cancel()
    val timeoutSec = _uiState.value.remotePreferences.osdTimeoutSeconds
    if (timeoutSec <= 0) return
    recordingControlsHideJob =
      viewModelScope.launch {
        delay(timeoutSec * 1000L)
        val s = _uiState.value
        if (s.playingRecording != null &&
          s.isRecordingControlsVisible &&
          !isRecordingDeleteModalOpen &&
          !s.isSettingsVisible &&
          !s.isEpgScreenVisible &&
          s.activeDialog == OsdDialog.NONE
        ) {
          _uiState.update {
            it.copy(
              isRecordingControlsVisible = false,
              focusRequestTarget = OsdFocusTarget.NONE,
            )
          }
        }
      }
  }

  private fun scheduleBottomBarAutoHide() {
    bottomBarHideJob?.cancel()
    val timeoutSec = _uiState.value.remotePreferences.osdTimeoutSeconds
    if (timeoutSec <= 0) return
    bottomBarHideJob =
      viewModelScope.launch {
        val timeoutMs = timeoutSec * 1000L
        delay(timeoutMs)
        val s = _uiState.value
        if (s.activeDialog == OsdDialog.NONE &&
          !s.isSidebarVisible &&
          !s.isSettingsVisible &&
          !s.isEpgScreenVisible &&
          s.playbackStatus is PlaybackStatus.Playing
        ) {
          _uiState.update {
            it.copy(
              isBottomBarVisible = false,
              focusRequestTarget = OsdFocusTarget.NONE,
            )
          }
        }
      }
  }

  private fun scheduleSidebarAutoHide() {
    sidebarHideJob?.cancel()
    sidebarHideJob =
      viewModelScope.launch {
        delay(AppConstants.SIDEBAR_AUTO_HIDE_MS)
        val s = _uiState.value
        if (s.activeDialog == OsdDialog.NONE &&
          !s.isSettingsVisible &&
          !s.isEpgScreenVisible &&
          s.playbackStatus is PlaybackStatus.Playing
        ) {
          _uiState.update {
            it.copy(
              isSidebarVisible = false,
              isPlaylistDrawerVisible = false,
              focusRequestTarget = OsdFocusTarget.NONE,
            )
          }
        }
      }
  }

  // --- Player Controls & Dialogs ---

  fun togglePlayPause() {
    playerManager.togglePlayPause()
    resetOsdTimers()
  }

  fun toggleFavoriteCurrent() {
    val ch = _uiState.value.currentChannel ?: return
    val strings = AppStringsProvider.forLanguage(_uiState.value.language)
    val currentFavs = _uiState.value.favoriteIds
    val updated =
      if (ch.id in currentFavs) currentFavs - ch.id
      else currentFavs + ch.id
    repository.saveFavoriteChannelIds(updated)
    _uiState.update { it.copy(favoriteIds = updated) }
    val display = ch.displayName(_uiState.value.language)
    showSafeToast(
      if (ch.id in updated) strings.toastAddedFavorite(display)
      else strings.toastRemovedFavorite(display)
    )
    resetOsdTimers()
  }

  fun openDialog(dialog: OsdDialog) {
    sidebarHideJob?.cancel()
    bottomBarHideJob?.cancel()
    _uiState.update { it.copy(activeDialog = dialog) }
  }

  fun closeDialog() {
    _uiState.update {
      val restoreBottomFocus = it.isBottomBarVisible
      it.copy(
        activeDialog = OsdDialog.NONE,
        focusRequestTarget =
          if (restoreBottomFocus) OsdFocusTarget.BOTTOM_BAR_PLAY_PAUSE else it.focusRequestTarget,
        focusRequestId = if (restoreBottomFocus) it.focusRequestId + 1 else it.focusRequestId,
      )
    }
    resetOsdTimers()
  }

  fun selectVideoQuality(option: VideoQualityOption) {
    playerManager.selectVideoQuality(option)
    closeDialog()
  }

  fun selectAudioTrack(option: MediaTrackOption) {
    playerManager.selectAudioTrack(option)
    closeDialog()
  }

  fun selectSubtitleTrack(option: MediaTrackOption) {
    playerManager.selectSubtitleTrack(option)
    closeDialog()
  }

  fun showExitConfirmation() {
    sidebarHideJob?.cancel()
    bottomBarHideJob?.cancel()
    _uiState.update { it.copy(isExitConfirmVisible = true) }
  }

  fun dismissExitConfirmation() {
    _uiState.update { it.copy(isExitConfirmVisible = false) }
  }

  fun retryCurrentChannel() {
    playerManager.retryCurrent()
    if (_uiState.value.playingCatchupEpisode == null) {
      openBottomBar(focusActions = false)
    }
  }

  fun toggleAspectRatio() {
    _uiState.update { it.copy(isZoomFill = !it.isZoomFill) }
    resetOsdTimers()
  }

  fun toggleDebugLog() {
    _uiState.update { state ->
      val next = !state.isDebugLogVisible
      AppLogger.log(if (next) "Debug Log Console opened" else "Debug Log Console closed")
      state.copy(isDebugLogVisible = next)
    }
  }

  fun hideDebugLog() {
    _uiState.update { it.copy(isDebugLogVisible = false) }
  }

  fun dismissStartupUpdateDialog() {
    startupUpdateDismissedThisSession = true
    _uiState.update { it.copy(isStartupUpdateDialogVisible = false) }
  }

  fun checkForUpdates(silent: Boolean = false) {
    viewModelScope.launch {
      if (!silent) {
        _uiState.update { it.copy(appUpdateState = AppUpdateState.Checking) }
      }
      val result =
        AppUpdateChecker.fetchLatestRelease(
          currentVersion = BuildConfig.VERSION_NAME,
          httpClient = App.sharedClient(appContext),
        )
      result
        .onSuccess { info ->
          _uiState.update { st ->
            val shouldShowStartupDialog =
              info.hasUpdate &&
                silent &&
                !startupUpdateDismissedThisSession &&
                !st.isSettingsVisible &&
                !st.isEpgScreenVisible &&
                !st.isCatchupScreenVisible &&
                !st.isExitConfirmVisible
            st.copy(
              appUpdateState =
                if (info.hasUpdate) AppUpdateState.Available(info)
                else AppUpdateState.UpToDate(BuildConfig.VERSION_NAME, info.noReleasesPublished),
              isStartupUpdateDialogVisible =
                st.isStartupUpdateDialogVisible || shouldShowStartupDialog,
            )
          }
          if (info.hasUpdate) {
            AppLogger.log("App update available: v${info.latestVersion} (${info.downloadUrl})")
          }
        }
        .onFailure { err ->
          if (!silent) {
            _uiState.update {
              it.copy(appUpdateState = AppUpdateState.Error(err.message ?: "error"))
            }
          }
          AppLogger.log("Update check skipped/failed: ${err.message}")
        }
    }
  }

  fun downloadAndInstallUpdate(info: AppUpdateInfo) {
    if (updateDownloadJob?.isActive == true) return
    updateDownloadJob =
      viewModelScope.launch {
        _uiState.update {
          it.copy(appUpdateState = AppUpdateState.Downloading(info, 0, 0f, 0f))
        }
        val downloadRes =
          AppUpdateChecker.downloadApk(
            context = appContext,
            info = info,
            httpClient = App.sharedClient(appContext),
          ) { pct, dlMb, totalMb ->
            _uiState.update { cur ->
              if (cur.appUpdateState is AppUpdateState.Downloading) {
                cur.copy(appUpdateState = AppUpdateState.Downloading(info, pct, dlMb, totalMb))
              } else {
                cur
              }
            }
          }
        downloadRes
          .onSuccess { apkFile ->
            pendingApkFilePath = apkFile.absolutePath
            val canInstall = AppUpdateChecker.canRequestPackageInstalls(appContext)
            _uiState.update {
              it.copy(
                appUpdateState =
                  AppUpdateState.ReadyToInstall(
                    info = info,
                    apkPath = apkFile.absolutePath,
                    needsInstallPermission = !canInstall,
                  ),
              )
            }
            if (canInstall) {
              AppUpdateChecker.installApkViaPackageInstaller(appContext, apkFile).onFailure { err ->
                AppLogger.logError("installApkViaPackageInstaller", err)
                val mismatch =
                  err.message?.contains("certificate", ignoreCase = true) == true ||
                    err.message?.contains("signature", ignoreCase = true) == true
                if (mismatch) {
                  _uiState.update { cur ->
                    cur.copy(
                      appUpdateState =
                        AppUpdateState.Error(
                          message = err.message ?: "Signature conflict",
                          isSignatureMismatch = true,
                        ),
                    )
                  }
                } else {
                  showSafeToast(err.message ?: "Install failed")
                }
              }
            } else {
              AppUpdateChecker.openUnknownSourcesSettings(appContext)
            }
          }
          .onFailure { err ->
            AppLogger.logError("downloadAndInstallUpdate", err)
            _uiState.update {
              it.copy(appUpdateState = AppUpdateState.Error(err.message ?: "Download failed"))
            }
          }
      }
  }

  fun retryInstallPendingApk() {
    val ready = _uiState.value.appUpdateState as? AppUpdateState.ReadyToInstall
    val path = ready?.apkPath ?: pendingApkFilePath ?: return
    val apkFile = File(path)
    if (!apkFile.exists()) {
      ready?.let { downloadAndInstallUpdate(it.info) }
      return
    }
    val canInstall = AppUpdateChecker.canRequestPackageInstalls(appContext)
    if (!canInstall) {
      _uiState.update {
        val cur = it.appUpdateState as? AppUpdateState.ReadyToInstall
        if (cur != null) it.copy(appUpdateState = cur.copy(needsInstallPermission = true)) else it
      }
      AppUpdateChecker.openUnknownSourcesSettings(appContext)
      return
    }
    _uiState.update {
      val cur = it.appUpdateState as? AppUpdateState.ReadyToInstall
      if (cur != null) it.copy(appUpdateState = cur.copy(needsInstallPermission = false)) else it
    }
    AppUpdateChecker.installApkViaPackageInstaller(appContext, apkFile).onFailure { err ->
      AppLogger.logError("retryInstallPendingApk", err)
      val mismatch =
        err.message?.contains("certificate", ignoreCase = true) == true ||
          err.message?.contains("signature", ignoreCase = true) == true
      if (mismatch) {
        _uiState.update { cur ->
          cur.copy(
            appUpdateState =
              AppUpdateState.Error(
                message = err.message ?: "Signature conflict",
                isSignatureMismatch = true,
              ),
          )
        }
      } else {
        showSafeToast(err.message ?: "Install failed")
      }
    }
  }

  fun uninstallCurrentAppForUpdate() {
    AppUpdateChecker.openUninstallApp(appContext)
  }

  private fun showSafeToast(message: String) {
    viewModelScope.launch(Dispatchers.Main) {
      try {
        Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
      } catch (t: Throwable) {
        AppLogger.logError("showSafeToast", t)
      }
    }
  }

  override fun onCleared() {
    super.onCleared()
    if (dvrReceiverRegistered) {
      runCatching { appContext.unregisterReceiver(dvrStateReceiver) }
      dvrReceiverRegistered = false
    }
    dvrSchedulerJob?.cancel()
    epgTickerJob?.cancel()
    updateDownloadJob?.cancel()
    dvrRecorder.stopRecording()
    playerManager.release()
  }

  companion object {
    fun resolveRestoredCategory(
      savedCategory: String,
      availableCategories: List<String>,
    ): String {
      val clean = savedCategory.trim()
      if (clean.isEmpty() ||
        clean.equals(CategoryKeys.ALL, ignoreCase = true) ||
        clean.equals(CategoryKeys.RECORDINGS, ignoreCase = true)
      ) {
        return CategoryKeys.ALL
      }
      if (clean.equals(CategoryKeys.FAVORITES, ignoreCase = true)) {
        return CategoryKeys.FAVORITES
      }
      val normalized = CategoryKeys.normalize(clean)
      return availableCategories.firstOrNull {
        CategoryKeys.normalize(it).equals(normalized, ignoreCase = true)
      } ?: CategoryKeys.ALL
    }

    fun shouldReuseActivePlayback(
      currentChannelId: String?,
      targetChannelId: String,
      status: PlaybackStatus,
    ): Boolean {
      if (currentChannelId.isNullOrBlank() || currentChannelId != targetChannelId) {
        return false
      }
      return status is PlaybackStatus.Playing ||
        status is PlaybackStatus.Buffering ||
        status is PlaybackStatus.Reconnecting
    }

    fun resolveAdjacentChannelIndex(
      allChannels: List<Channel>,
      scopedChannels: List<Channel>,
      currentIndex: Int,
      step: Int,
    ): Int {
      if (allChannels.isEmpty()) return -1
      val pool = scopedChannels.ifEmpty { allChannels }
      val currentId = allChannels.getOrNull(currentIndex)?.id
      val scopedIndex = if (currentId != null) pool.indexOfFirst { it.id == currentId } else -1
      val nextScopedIndex =
        if (scopedIndex >= 0) {
          Math.floorMod(scopedIndex + step, pool.size)
        } else {
          if (step >= 0) 0 else pool.lastIndex
        }
      val targetId = pool[nextScopedIndex].id
      return allChannels.indexOfFirst { it.id == targetId }.takeIf { it >= 0 } ?: 0
    }

    fun resolveInitialStartupChannelIndex(channels: List<Channel>): Int =
      channels.indexOfFirst { it.id == "aljazeera_ar" }.takeIf { it >= 0 } ?: 0

    fun shouldResumeOnForeground(
      wasStoppedInBackground: Boolean,
      isPlayingLocalRecording: Boolean,
      currentChannel: Channel?,
      isPlayingCatchup: Boolean = false,
    ): Channel? =
      if (wasStoppedInBackground && !isPlayingLocalRecording && !isPlayingCatchup) currentChannel else null
  }
}
