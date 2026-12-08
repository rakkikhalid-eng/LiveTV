package com.example.ui

import android.content.Intent
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.i18n.AppStringsProvider
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalAppStrings
import com.example.player.PlaybackStatus
import com.example.ui.components.AlJazeera360WebViewDialog
import com.example.ui.components.BottomInfoBar
import com.example.ui.components.CatchupPlayerOverlay
import com.example.ui.components.CatchupScreenOverlay
import com.example.ui.components.ChannelLogoBadge
import com.example.ui.components.ChannelSidebarPanel
import com.example.ui.components.DebugLogOverlay
import com.example.ui.components.EpgScreenOverlay
import com.example.ui.components.ExitConfirmDialog
import com.example.ui.components.PlayerDialogsOverlay
import com.example.ui.components.RecordingPlayerOverlay
import com.example.ui.components.SettingsScreenOverlay
import com.example.ui.components.SettingsTab
import com.example.ui.components.StartupUpdateDialog
import com.example.ui.theme.BroadcastAmber
import com.example.ui.theme.BroadcastBackground
import com.example.ui.theme.BroadcastBorder
import com.example.ui.theme.BroadcastCardFocused
import com.example.ui.theme.BroadcastLiveDot
import com.example.ui.theme.BroadcastSurfaceGlass
import com.example.ui.theme.BroadcastTextPrimary
import com.example.ui.theme.BroadcastTextSecondary
import com.example.util.AppLogger
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun MubasherPlayerScreen(
  viewModel: MubasherViewModel,
  onExitApp: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val strings = AppStringsProvider.forLanguage(state.language)
  val context = LocalContext.current

  val sidebarListState = rememberLazyListState()
  val sidebarActiveFocusRequester = remember { FocusRequester() }
  val drawerFocusRequester = remember { FocusRequester() }
  val bottomActionFocusRequesters = remember { List(10) { FocusRequester() } }
  val recordingControlFocusRequester = remember { FocusRequester() }
  val catchupControlFocusRequester = remember { FocusRequester() }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner, viewModel) {
    val observer =
      LifecycleEventObserver { _, event ->
        when (event) {
          Lifecycle.Event.ON_STOP -> viewModel.onAppBackgrounded()
          Lifecycle.Event.ON_START -> viewModel.onAppForegrounded()
          else -> Unit
        }
      }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      viewModel.onAppBackgrounded()
    }
  }

  LaunchedEffect(state.focusRequestId) {
    try {
      when (state.focusRequestTarget) {
        OsdFocusTarget.SIDEBAR_ACTIVE_CHANNEL -> {
          if (state.isSidebarVisible) {
            if (state.sidebarChannels.isNotEmpty()) {
              val activeId = state.currentChannel?.id
              val idx =
                state.sidebarChannels.indexOfFirst { it.id == activeId }.takeIf { it >= 0 } ?: 0
              val isAlreadyVisible =
                sidebarListState.layoutInfo.visibleItemsInfo.any { it.index == idx }
              if (idx == 0 || !isAlreadyVisible) {
                sidebarListState.scrollToItem((idx - 1).coerceAtLeast(0))
              }
            }
            withFrameNanos { }
            delay(24L)
            sidebarActiveFocusRequester.requestFocus()
          }
        }
        OsdFocusTarget.PLAYLIST_DRAWER_ACTIVE -> {
          if (state.isSidebarVisible && state.isPlaylistDrawerVisible) {
            delay(16L)
            drawerFocusRequester.requestFocus()
          }
        }
        OsdFocusTarget.BOTTOM_BAR_PLAY_PAUSE -> {
          if (state.isBottomBarVisible) {
            delay(16L)
            bottomActionFocusRequesters[0].requestFocus()
          }
        }
        OsdFocusTarget.RECORDING_PLAYER_CONTROLS -> {
          if (state.playingRecording != null && state.isRecordingControlsVisible) {
            delay(16L)
            recordingControlFocusRequester.requestFocus()
          }
        }
        OsdFocusTarget.CATCHUP_PLAYER_CONTROLS -> {
          if (state.playingCatchupEpisode != null && state.isCatchupControlsVisible) {
            delay(16L)
            catchupControlFocusRequester.requestFocus()
          }
        }
        else -> Unit
      }
    } catch (t: Throwable) {
      AppLogger.logError("MubasherPlayerScreen focus request", t)
    }
  }

  CompositionLocalProvider(
    LocalAppLanguage provides state.language,
    LocalAppStrings provides strings,
    LocalLayoutDirection provides state.language.layoutDirection,
  ) {
    BoxWithConstraints(
      modifier =
        modifier
          .fillMaxSize()
          .background(BroadcastBackground)
          .focusable(
              !state.isBottomBarVisible &&
              !state.isSidebarVisible &&
              !state.isEpgScreenVisible &&
              !state.isCatchupScreenVisible &&
              !state.isAlJazeeraAccountDialogVisible &&
              !state.isAlJazeeraWebViewVisible &&
              !state.isSettingsVisible &&
              !state.isDebugLogVisible &&
              !state.isExitConfirmVisible &&
              !state.isStartupUpdateDialogVisible &&
              state.activeDialog == OsdDialog.NONE &&
              state.playbackStatus !is PlaybackStatus.Error
          )
          .pointerInput(
            state.isSidebarVisible,
            state.isEpgScreenVisible,
            state.isCatchupScreenVisible,
            state.isAlJazeeraAccountDialogVisible,
            state.isAlJazeeraWebViewVisible,
            state.isSettingsVisible,
            state.isDebugLogVisible,
            state.activeDialog,
          ) {
            var accumulatedDragX = 0f
            detectHorizontalDragGestures(
              onDragStart = { accumulatedDragX = 0f },
              onHorizontalDrag = { _, dragAmount -> accumulatedDragX += dragAmount },
              onDragEnd = {
                if (!state.isSettingsVisible &&
                  !state.isEpgScreenVisible &&
                  !state.isCatchupScreenVisible &&
                  !state.isAlJazeeraAccountDialogVisible &&
                  !state.isAlJazeeraWebViewVisible &&
                  !state.isDebugLogVisible &&
                  state.activeDialog == OsdDialog.NONE
                ) {
                  if (accumulatedDragX > 70f && !state.isSidebarVisible) {
                    viewModel.openChannelSidebar()
                  } else if (accumulatedDragX < -70f && state.isSidebarVisible) {
                    viewModel.hideSidebarAndDrawer()
                  }
                }
              },
            )
          }
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = { viewModel.toggleScreenOsdOnTap() },
          )
          .testTag("player_root_container"),
    ) {
      val isCompactWidth = maxWidth < 680.dp
      val readyTick = state.playerReadyTick

      // 1. Native Media3 HLS Video Surface (lightweight view creation so Frame 0/1 never stalls)
      AndroidView(
        factory = { context ->
          try {
            PlayerView(context).apply {
              useController = false
              keepScreenOn = true
              isFocusable = false
              isFocusableInTouchMode = false
              setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
              layoutParams =
                ViewGroup.LayoutParams(
                  ViewGroup.LayoutParams.MATCH_PARENT,
                  ViewGroup.LayoutParams.MATCH_PARENT,
                )
              viewModel.playerManager.existingPlayerOrNull()?.let { player = it }
            }
          } catch (t: Throwable) {
            AppLogger.logError("PlayerView creation", t)
            View(context)
          }
        },
        update = { view ->
          try {
            if (view is PlayerView) {
              @Suppress("UNUSED_EXPRESSION")
              readyTick
              val activePlayer = viewModel.playerManager.existingPlayerOrNull()
              if (activePlayer != null && view.player !== activePlayer) {
                view.player = activePlayer
              }
              view.resizeMode =
                if (state.isZoomFill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                else AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
          } catch (t: Throwable) {
            AppLogger.logError("PlayerView update", t)
          }
        },
        modifier = Modifier.fillMaxSize().testTag("media3_player_view"),
      )

      // 2. Buffering / Reconnecting / Error Center Status
      PlaybackStatusLayer(
        state = state,
        onRetry = { viewModel.retryCurrentChannel() },
        onNextChannel = { viewModel.nextChannel() },
        onOpenChannels = { viewModel.openChannelSidebar() },
        onOpenNetworkSettings = { viewModel.openSettingsScreen(SettingsTab.NETWORK) },
        modifier = Modifier.align(Alignment.Center),
      )

      // 3. Subtle Live / REC Corner Badge when OSDs are hidden (gated by Player Top Icons setting)
      if (state.remotePreferences.showPlayerTopIcons &&
        !state.isSidebarVisible &&
        !state.isBottomBarVisible &&
        !state.isEpgScreenVisible &&
        !state.isCatchupScreenVisible &&
        !state.isSettingsVisible &&
        !state.isDebugLogVisible &&
        state.playingRecording == null &&
        state.playingCatchupEpisode == null &&
        state.activeDialog == OsdDialog.NONE &&
        (state.playbackStatus is PlaybackStatus.Playing || state.activeRecording != null)
      ) {
        val activeChannel = state.currentChannel
        val activeRec = state.activeRecording
        if (activeChannel != null || activeRec != null) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier =
              Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(16.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.Black.copy(alpha = 0.55f))
                .border(1.dp, BroadcastBorder.copy(alpha = 0.6f), RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 6.dp),
          ) {
            if (activeRec != null) {
              val recSec = activeRec.elapsedSeconds.coerceAtLeast(0L)
              val recTimer =
                String.format(java.util.Locale.US, "%02d:%02d", recSec / 60L, recSec % 60L)
              Box(
                modifier =
                  Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(BroadcastLiveDot),
              )
              Text(
                text = "REC $recTimer",
                style = MaterialTheme.typography.labelMedium,
                color = BroadcastLiveDot,
              )
            }
            if (activeChannel != null) {
              Text(
                text = activeChannel.displayName(state.language),
                style = MaterialTheme.typography.labelMedium,
                color = BroadcastTextPrimary,
              )
            }
          }
        }
      }

      // 4. Bottom InfoBar (appears on OK / channel switch, auto-hides after configured timeout)
      val currentEpg = state.currentChannelEpg
      val bottomBarVisible =
        state.isBottomBarVisible &&
          state.playingRecording == null &&
          state.playingCatchupEpisode == null &&
          !state.isEpgScreenVisible &&
          !state.isCatchupScreenVisible &&
          !state.isSettingsVisible &&
          !state.isExitConfirmVisible &&
          !(isCompactWidth && state.isSidebarVisible)

      BottomInfoBar(
        visible = bottomBarVisible,
        channel = state.currentChannel,
        epg = currentEpg,
        telemetry = state.telemetry,
        isPlaying = state.isPlaying,
        isFavorite = state.isCurrentFavorite,
        hasMultipleQualities = state.videoQualities.size > 1,
        epgTimeZoneMode = state.epgTimeZoneMode,
        activeRecording = state.activeRecording,
        playingRecording = state.playingRecording,
        playbackProgress = state.playbackProgress,
        actionFocusRequesters = bottomActionFocusRequesters,
        onTogglePlayPause = { viewModel.togglePlayPause() },
        onSeekBy = { deltaMs -> viewModel.seekPlaybackBy(deltaMs) },
        onJumpToLive = { viewModel.jumpToLiveEdge() },
        onOpenChannels = { viewModel.openChannelSidebar() },
        onOpenQuality = { viewModel.openDialog(OsdDialog.QUALITY) },
        onOpenAudio = { viewModel.openDialog(OsdDialog.AUDIO) },
        onOpenSubtitles = { viewModel.openDialog(OsdDialog.SUBTITLES) },
        onOpenStreamInfo = { viewModel.openDialog(OsdDialog.STREAM_INFO) },
        onToggleFavorite = { viewModel.toggleFavoriteCurrent() },
        onOpenEpg = { viewModel.openEpgScreen() },
        onToggleRecord = { viewModel.toggleLiveRecording() },
        onOpenSettings = { viewModel.openSettingsScreen() },
        onHideBottomBar = { viewModel.hideBottomBar() },
        onUserInteraction = { viewModel.resetOsdTimers() },
        modifier = Modifier.align(Alignment.BottomCenter),
      )

      // 4b. Dedicated Local DVR Recording Player Overlay
      if (state.playingRecording != null &&
        state.playingCatchupEpisode == null &&
        !state.isSidebarVisible &&
        !state.isEpgScreenVisible &&
        !state.isCatchupScreenVisible &&
        !state.isSettingsVisible
      ) {
        RecordingPlayerOverlay(
          recording = state.playingRecording,
          channels = state.channels,
          isPlaying = state.isPlaying,
          controlsVisible = state.isRecordingControlsVisible,
          playbackProgress = state.playbackProgress,
          epgTimeZoneMode = state.epgTimeZoneMode,
          showTopIcons = state.remotePreferences.showPlayerTopIcons,
          primaryFocusRequester = recordingControlFocusRequester,
          onToggleControls = { viewModel.toggleRecordingControls() },
          onTogglePlayPause = { viewModel.togglePlayPause() },
          onSeekBy = { deltaMs -> viewModel.seekPlaybackBy(deltaMs) },
          onSeekTo = { posMs -> viewModel.seekPlaybackTo(posMs) },
          onDeleteRecording = { recId -> viewModel.deleteRecording(recId) },
          onBackToRecordings = { viewModel.closeRecordingPlayer(reopenRecordingsSidebar = true) },
          onUserInteraction = { viewModel.resetOsdTimers() },
          onDeleteModalVisibilityChanged = { isOpen -> viewModel.setRecordingDeleteModalOpen(isOpen) },
          modifier = Modifier.fillMaxSize(),
        )
      }

      // 4c. Dedicated In-App Catchup VOD Player Overlay
      if (state.playingCatchupEpisode != null &&
        !state.isSidebarVisible &&
        !state.isEpgScreenVisible &&
        !state.isCatchupScreenVisible &&
        !state.isSettingsVisible
      ) {
        CatchupPlayerOverlay(
          episode = state.playingCatchupEpisode,
          isPlaying = state.isPlaying,
          controlsVisible = state.isCatchupControlsVisible,
          playbackProgress = state.playbackProgress,
          primaryFocusRequester = catchupControlFocusRequester,
          onToggleControls = { viewModel.toggleCatchupControls() },
          onTogglePlayPause = { viewModel.togglePlayPause() },
          onSeekBy = { deltaMs -> viewModel.seekPlaybackBy(deltaMs) },
          onSeekTo = { posMs -> viewModel.seekPlaybackTo(posMs) },
          onBackToCatchup = { viewModel.closeCatchupPlayer(reopenCatchup = true) },
          onUserInteraction = { viewModel.resetOsdTimers() },
          modifier = Modifier.fillMaxSize(),
        )
      }

      // 5. Left Sidebar Channel List (1st DPAD_LEFT) + Secondary Playlist/Category Drawer (2nd DPAD_LEFT)
      ChannelSidebarPanel(
        visible =
          state.isSidebarVisible &&
            !state.isEpgScreenVisible &&
            !state.isCatchupScreenVisible &&
            !state.isSettingsVisible,
        drawerVisible = state.isPlaylistDrawerVisible,
        state = state,
        listState = sidebarListState,
        activeChannelFocusRequester = sidebarActiveFocusRequester,
        drawerFocusRequester = drawerFocusRequester,
        programTitleProvider = { ch ->
          viewModel.fastProgramTitle(ch, strings.defaultCurrentProgram)
        },
        timeshiftProgramsProvider = { ch ->
          viewModel.getTimeshiftProgramsForChannel(ch)
        },
        onSelectChannelId = { chId -> viewModel.selectChannelById(chId, closeMenus = true) },
        onPlayTimeshiftProgram = { ch, prog -> viewModel.playEpgProgramFromTimeshift(ch, prog) },
        onPlayRecording = { rec -> viewModel.playRecording(rec) },
        onDeleteRecording = { recId -> viewModel.deleteRecording(recId) },
        onSecondDpadLeft = { viewModel.openPlaylistDrawer() },
        onStepBackToChannels = { viewModel.focusChannelSidebarFromDrawer() },
        onCloseSidebar = { viewModel.hideSidebarAndDrawer() },
        onSelectPlaylist = { playlistId -> viewModel.switchPlaylist(playlistId) },
        onSelectCategory = { cat -> viewModel.selectCategory(cat) },
        onOpenCatchup = { viewModel.openCatchupScreen() },
        onOpenSettings = { viewModel.openSettingsScreen() },
        onUserInteraction = { viewModel.resetOsdTimers() },
        modifier = Modifier.align(Alignment.CenterStart),
      )

      // 6. Dedicated 24h EPG Screen (DPAD_RIGHT during completely empty fullscreen playback)
      EpgScreenOverlay(
        visible = state.isEpgScreenVisible,
        channels = state.channels,
        activeChannelIndex = state.currentIndex,
        epgProvider = { ch -> viewModel.resolvedEpg(ch) },
        epgTimeZoneMode = state.epgTimeZoneMode,
        selectedProgram = state.selectedEpgProgram,
        activeChannelId = state.currentChannel?.id,
        activePlaybackProgress = state.playbackProgress,
        channelTimeshiftWindowsMs = state.channelTimeshiftWindowsMs,
        recordings = state.recordings,
        scheduledRecordings = state.scheduledRecordings,
        dailyRules = state.dailyRules,
        onToggleTimeZone = { mode -> viewModel.setEpgTimeZoneMode(mode) },
        onSelectProgramDetails = { ch, prog -> viewModel.openEpgProgramDetails(ch, prog) },
        onCloseProgramDetails = { viewModel.closeEpgProgramDetails() },
        onPlayTimeshiftProgram = { ch, prog -> viewModel.playEpgProgramFromTimeshift(ch, prog) },
        onScheduleRecord = { ch, prog -> viewModel.scheduleEpgRecording(ch, prog) },
        onCancelSchedule = { schedId -> viewModel.cancelScheduledRecording(schedId) },
        onToggleDailyRule = { ch, prog -> viewModel.toggleDailyRecordingRule(ch, prog) },
        onDeleteRecording = { recId -> viewModel.deleteRecording(recId) },
        onWatchChannel = { idx -> viewModel.selectChannel(idx, closeMenus = true) },
        onClose = { viewModel.closeEpgScreen() },
      )

      // 7. Comprehensive Settings Menu (Accessed via InfoBar / Category Drawer / Error Card)
      SettingsScreenOverlay(
        visible = state.isSettingsVisible,
        state = state,
        onSelectLanguage = { lang -> viewModel.setLanguage(lang) },
        onMoveChannelInCategory = { categoryKey, channelId, delta ->
          viewModel.moveChannelInCategory(categoryKey, channelId, delta)
        },
        onResetCategoryOrder = { categoryKey ->
          viewModel.resetCategoryChannelOrder(categoryKey)
        },
        onUpdateActivePlaylistUrl = { url -> viewModel.updateActivePlaylistUrl(url) },
        onAddCustomPlaylist = { name, url -> viewModel.addCustomPlaylist(name, url) },
        onSwitchPlaylist = { id -> viewModel.switchPlaylist(id) },
        onDeletePlaylist = { id -> viewModel.removeCustomPlaylist(id) },
        onStartEditChannel = { ch -> viewModel.startEditingSettingsChannel(ch) },
        onDismissEditChannel = { viewModel.dismissEditingSettingsChannel() },
        onUpdateChannelUrl = { chId, url -> viewModel.updateChannelStreamUrl(chId, url) },
        onResetToDefault = { viewModel.resetToDefaultPlaylist() },
        onUpdateNetworkPreferences = { doh, hlsProxy, frOnly, proxyMode, proxyHost, proxyPort ->
          viewModel.updateNetworkPreferences(doh, hlsProxy, frOnly, proxyMode, proxyHost, proxyPort)
        },
        onUpdateFranceSourcePreferences = { priority, rememberWorking ->
          viewModel.updateFranceSourcePreferences(priority, rememberWorking)
        },
        onSetChannelSourceOverride = { key, mode ->
          viewModel.setFranceChannelSourceOverride(key, mode)
        },
        onClearRememberedFranceLinks = { viewModel.clearRememberedFranceLinks() },
        onClearHlsProxy = { viewModel.clearHlsProxy() },
        onUpdateEpgTimeZoneMode = { mode -> viewModel.setEpgTimeZoneMode(mode) },
        onSetRetentionPolicy = { policy -> viewModel.setRetentionPolicy(policy) },
        onToggleDailyRule = { ruleId -> viewModel.toggleDailyRuleEnabled(ruleId) },
        onDeleteDailyRule = { ruleId -> viewModel.deleteDailyRule(ruleId) },
        onUpdateUpDownAction = { action -> viewModel.updateUpDownAction(action) },
        onUpdateOkAction = { action -> viewModel.updateOkAction(action) },
        onUpdateOsdTimeout = { sec -> viewModel.updateOsdTimeout(sec) },
        onUpdateShowPlayerTopIcons = { show -> viewModel.updateShowPlayerTopIcons(show) },
        onUpdateUiFocusSound = { enabled -> viewModel.updateUiFocusSound(enabled) },
        onToggleSaveLogosLocally = { enabled -> viewModel.setSaveLogosLocally(enabled) },
        onCacheLogosNow = { viewModel.cacheAllChannelLogosNow() },
        onClearCachedLogos = { viewModel.clearCachedChannelLogos() },
        onRefreshPlaylist = { viewModel.refreshPlaylist(silent = false) },
        onOpenDebugLog = { viewModel.toggleDebugLog() },
        onCheckForUpdates = { viewModel.checkForUpdates(silent = false) },
        onDownloadAndInstallUpdate = { info -> viewModel.downloadAndInstallUpdate(info) },
        onRetryInstallPendingApk = { viewModel.retryInstallPendingApk() },
        onUninstallCurrentApp = { viewModel.uninstallCurrentAppForUpdate() },
        onOpenUpdateUrl = { url ->
          runCatching {
            val intent =
              Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
              }
            context.startActivity(intent)
          }.onFailure { err ->
            AppLogger.logError("openUpdateUrl", err)
          }
        },
        onOpenAlJazeeraWebViewLogin = { viewModel.openAlJazeeraWebViewLogin() },
        onSignInAlJazeera360 = { email, password, manual ->
          viewModel.signInAlJazeera360(email, password, manual)
        },
        onSignOutAlJazeera360 = { viewModel.signOutAlJazeera360() },
        onSetCatchupSortOrder = { order -> viewModel.setCatchupSortOrder(order) },
        onClearCatchupCache = { viewModel.clearCatchupCache() },
        onClose = { viewModel.closeSettingsScreen() },
      )

      // 7b. Dedicated Catchup VOD Browser (Al Jazeera 360 / aljazeera.net & 2M.ma)
      CatchupScreenOverlay(
        visible = state.isCatchupScreenVisible,
        channels = state.catchupChannels,
        selectedChannelId = state.selectedCatchupChannelId,
        shows = state.catchupShows,
        selectedShowId = state.selectedCatchupShowId,
        episodes = state.catchupEpisodes,
        isLoadingShows = state.isLoadingCatchupShows,
        isLoadingEpisodes = state.isLoadingCatchupEpisodes,
        isResolvingEpisode = state.isResolvingCatchupEpisode,
        resolvingEpisodeId = state.resolvingCatchupEpisodeId,
        errorHint = state.catchupErrorHint,
        accountState = state.alJazeera360AccountState,
        isAccountDialogVisible = state.isAlJazeeraAccountDialogVisible,
        isSigningInAccount = state.isSigningInAlJazeera,
        accountErrorMessage = state.alJazeeraAccountError,
        onSelectChannel = { id -> viewModel.selectCatchupChannel(id) },
        onSelectShow = { show -> viewModel.selectCatchupShow(show) },
        onPlayEpisode = { ep -> viewModel.playCatchupEpisode(ep) },
        onRefreshCurrent = { viewModel.refreshCatchupCurrent() },
        onOpenAccountDialog = { viewModel.openAlJazeeraAccountDialog() },
        onDismissAccountDialog = { viewModel.dismissAlJazeeraAccountDialog() },
        onSignInAlJazeera360 = { email, password, manual ->
          viewModel.signInAlJazeera360(email, password, manual)
        },
        onSignOutAlJazeera360 = { viewModel.signOutAlJazeera360() },
        onOpenCatchupSettings = { viewModel.openCatchupSettings() },
        onOpenWebViewLogin = { viewModel.openAlJazeeraWebViewLogin() },
        onClose = { viewModel.closeCatchupScreen() },
      )

      // 7c. In-App Al Jazeera 360 Browser Sign-In Dialog (accessible from Settings or Catchup)
      AlJazeera360WebViewDialog(
        visible = state.isAlJazeeraWebViewVisible,
        onSessionCaptured = { email, token, cookies ->
          viewModel.saveAlJazeera360WebViewSession(email, token, cookies)
        },
        onDismiss = { viewModel.dismissAlJazeeraWebViewLogin() },
      )

      // 8. Quality / Audio / Subtitles / Stream Info Modal Dialogs
      PlayerDialogsOverlay(
        activeDialog = state.activeDialog,
        channel = state.currentChannel,
        epg = currentEpg,
        telemetry = state.telemetry,
        videoQualities = state.videoQualities,
        audioTracks = state.audioTracks,
        subtitleTracks = state.subtitleTracks,
        onSelectQuality = { viewModel.selectVideoQuality(it) },
        onSelectAudio = { viewModel.selectAudioTrack(it) },
        onSelectSubtitle = { viewModel.selectSubtitleTrack(it) },
        onDismiss = { viewModel.closeDialog() },
      )

      // 9. Exit App Confirmation Dialog
      ExitConfirmDialog(
        visible = state.isExitConfirmVisible,
        onConfirmExit = onExitApp,
        onDismiss = { viewModel.dismissExitConfirmation() },
      )

      // 9b. Startup New Update Available Dialog
      StartupUpdateDialog(
        visible =
          state.isStartupUpdateDialogVisible &&
            !state.isSettingsVisible &&
            !state.isEpgScreenVisible &&
            !state.isCatchupScreenVisible &&
            !state.isExitConfirmVisible,
        updateState = state.appUpdateState,
        onStartUpdate = { info -> viewModel.downloadAndInstallUpdate(info) },
        onRetryInstallPendingApk = { viewModel.retryInstallPendingApk() },
        onUninstallCurrentApp = { viewModel.uninstallCurrentAppForUpdate() },
        onOpenUpdateUrl = { url ->
          runCatching {
            val intent =
              Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
              }
            context.startActivity(intent)
          }.onFailure { err ->
            AppLogger.logError("openUpdateUrl", err)
          }
        },
        onIgnore = { viewModel.dismissStartupUpdateDialog() },
      )

      // 10. Toggleable Debug Log Console
      DebugLogOverlay(
        visible = state.isDebugLogVisible,
        onClose = { viewModel.hideDebugLog() },
      )

      // Hidden top-left corner hotspot on mobile to toggle Debug Log Console
      Box(
        modifier =
          Modifier
            .align(Alignment.TopStart)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(8.dp)
            .size(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
              onClick = { viewModel.toggleDebugLog() },
            )
            .testTag("debug_log_corner_toggle"),
        contentAlignment = Alignment.Center,
      ) {
        if (state.isDebugLogVisible) {
          Icon(
            painter = painterResource(R.drawable.ic_bug_report),
            contentDescription = "Toggle Debug Log",
            tint = Color.White,
            modifier = Modifier.size(20.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun PlaybackStatusLayer(
  state: MubasherUiState,
  onRetry: () -> Unit,
  onNextChannel: () -> Unit,
  onOpenChannels: () -> Unit,
  onOpenNetworkSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAppStrings.current
  val channel = state.currentChannel

  when (val status = state.playbackStatus) {
    is PlaybackStatus.Buffering -> {
      StatusPill(
        text = strings.bufferingText,
        testTag = "buffering_indicator",
        modifier = modifier,
      )
    }

    is PlaybackStatus.Reconnecting -> {
      StatusPill(
        text = strings.reconnectingText(status.attempt, status.maxAttempts),
        testTag = "reconnecting_indicator",
        accentColor = Color.White,
        modifier = modifier,
      )
    }

    is PlaybackStatus.Error -> {
      val showErrorCard =
        !state.isSidebarVisible &&
          !state.isEpgScreenVisible &&
          !state.isCatchupScreenVisible &&
          !state.isAlJazeeraAccountDialogVisible &&
          !state.isAlJazeeraWebViewVisible &&
          !state.isSettingsVisible &&
          !state.isDebugLogVisible &&
          !state.isExitConfirmVisible &&
          !state.isStartupUpdateDialogVisible &&
          state.activeDialog == OsdDialog.NONE

      if (showErrorCard) {
        val retryFocusRequester = remember { FocusRequester() }

        LaunchedEffect(
          status,
          channel?.id,
          state.isSidebarVisible,
          state.isEpgScreenVisible,
          state.isCatchupScreenVisible,
          state.isAlJazeeraAccountDialogVisible,
          state.isAlJazeeraWebViewVisible,
          state.isSettingsVisible,
          state.isDebugLogVisible,
          state.isExitConfirmVisible,
          state.isStartupUpdateDialogVisible,
          state.activeDialog,
        ) {
          delay(24L)
          runCatching { retryFocusRequester.requestFocus() }
        }

        Column(
          modifier =
            modifier
              .padding(20.dp)
              .fillMaxWidth()
              .widthIn(max = 460.dp)
              .clip(RoundedCornerShape(18.dp))
              .background(BroadcastSurfaceGlass)
              .border(1.dp, BroadcastBorder, RoundedCornerShape(18.dp))
              .padding(20.dp)
              .focusGroup()
              .testTag("error_status_card"),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          if (channel != null) {
            ChannelLogoBadge(
              logoUrl = channel.logoUrl,
              channelName = channel.displayName(state.language),
              size = 64.dp,
              isCircular = true,
              isHighlighted = true,
            )
            Text(
              text = channel.displayName(state.language),
              style = MaterialTheme.typography.titleLarge,
              color = BroadcastTextPrimary,
              textAlign = TextAlign.Center,
            )
          } else {
            Icon(
              painter = painterResource(R.drawable.ic_wifi_off),
              contentDescription = null,
              tint = BroadcastLiveDot,
              modifier = Modifier.size(40.dp),
            )
          }

          Text(
            text = if (status.isGeoBlocked) strings.geoBlockedErrorTitle else strings.errorTitle,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            textAlign = TextAlign.Center,
          )
          Text(
            text =
              if (status.isGeoBlocked) strings.geoBlockedErrorSubtitle
              else status.message.ifBlank { strings.errorSubtitle },
            style = MaterialTheme.typography.bodyMedium,
            color = BroadcastTextSecondary,
            textAlign = TextAlign.Center,
          )

          Spacer(modifier = Modifier.height(4.dp))

          Column(
            modifier = Modifier.fillMaxWidth().focusGroup(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              ErrorActionButton(
                label = strings.actionRetry,
                iconPainter = rememberVectorPainter(Icons.Rounded.Refresh),
                isPrimary = true,
                focusRequester = retryFocusRequester,
                onClick = onRetry,
                testTag = "retry_stream_button",
                modifier = Modifier.weight(1f),
              )

              ErrorActionButton(
                label = strings.actionNextChannel,
                iconPainter = painterResource(R.drawable.ic_skip_next),
                onClick = onNextChannel,
                testTag = "next_from_error_button",
                modifier = Modifier.weight(1f),
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              ErrorActionButton(
                label = strings.actionChannels,
                iconPainter = painterResource(R.drawable.ic_playlist_play),
                onClick = onOpenChannels,
                testTag = "channels_from_error_button",
                modifier = Modifier.weight(1f),
              )

              if (status.isGeoBlocked) {
                ErrorActionButton(
                  label = strings.actionOpenSettings,
                  iconPainter = painterResource(R.drawable.ic_dns_network),
                  onClick = onOpenNetworkSettings,
                  testTag = "error_network_settings_button",
                  modifier = Modifier.weight(1f),
                )
              }
            }
          }
        }
      }
    }

    is PlaybackStatus.Idle,
    is PlaybackStatus.Playing -> Unit
  }
}

@Composable
private fun ErrorActionButton(
  label: String,
  iconPainter: Painter,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
  isPrimary: Boolean = false,
  focusRequester: FocusRequester? = null,
) {
  var isFocused by remember { mutableStateOf(false) }

  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(12.dp),
    color =
      when {
        isFocused -> Color(0xFF283246)
        isPrimary -> Color(0xFF1F2737)
        else -> com.example.ui.theme.BroadcastSurfaceElevated
      },
    border =
      BorderStroke(
        width = if (isFocused) 2.dp else if (isPrimary) 1.5.dp else 1.dp,
        color = if (isFocused) Color.White else if (isPrimary) Color(0xFFD1D5DB) else BroadcastBorder,
      ),
    modifier =
      modifier
        .minimumInteractiveComponentSize()
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .onFocusChanged { isFocused = it.isFocused }
        .testTag(testTag),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
    ) {
      val contentTint = Color.White
      Icon(
        painter = iconPainter,
        contentDescription = null,
        tint = contentTint,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = contentTint,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        modifier = Modifier.padding(start = 6.dp),
      )
    }
  }
}

@Composable
private fun StatusPill(
  text: String,
  testTag: String,
  accentColor: Color = Color.White,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier =
      modifier
        .clip(RoundedCornerShape(14.dp))
        .background(BroadcastSurfaceGlass)
        .border(1.dp, BroadcastBorder, RoundedCornerShape(14.dp))
        .padding(horizontal = 18.dp, vertical = 12.dp)
        .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    CircularProgressIndicator(
      modifier = Modifier.size(22.dp),
      strokeWidth = 2.5.dp,
      color = accentColor,
    )
    Text(
      text = text,
      style = MaterialTheme.typography.bodyLarge,
      color = BroadcastTextPrimary,
    )
  }
}
