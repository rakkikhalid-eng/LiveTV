package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalAppStrings
import com.example.model.CatchupSortOrder
import com.example.model.Channel
import com.example.model.DpadUpDownAction
import com.example.model.EpgTimeZoneMode
import com.example.model.OkButtonAction
import com.example.model.RecordingRetentionPolicy
import com.example.network.ChannelSourceOverride
import com.example.network.DohProvider
import com.example.network.FranceTntSourcePriority
import com.example.network.NetworkProxyMode
import com.example.network.NetworkRuntimeConfig
import com.example.ui.CategoryKeys
import com.example.ui.MubasherUiState
import com.example.util.AppUpdateInfo
import com.example.ui.theme.BroadcastAmber
import com.example.ui.theme.BroadcastBackground
import com.example.ui.theme.BroadcastBorder
import com.example.ui.theme.BroadcastCardFocused
import com.example.ui.theme.BroadcastCrimson
import com.example.ui.theme.BroadcastEmerald
import com.example.ui.theme.BroadcastOrange
import com.example.ui.theme.BroadcastSurface
import com.example.ui.theme.BroadcastSurfaceElevated
import com.example.ui.theme.BroadcastSurfaceGlass
import com.example.ui.theme.BroadcastTextPrimary
import com.example.ui.theme.BroadcastTextSecondary
import kotlinx.coroutines.delay

enum class SettingsTab {
  LANGUAGE,
  CHANNELS,
  CATCHUP,
  PLAYLISTS,
  NETWORK,
  REMOTE,
  PLAYER,
  DIAGNOSTICS,
}

@Composable
fun SettingsScreenOverlay(
  visible: Boolean,
  state: MubasherUiState,
  onSelectLanguage: (AppLanguage) -> Unit,
  onMoveChannelInCategory: (String, String, Int) -> Unit,
  onResetCategoryOrder: (String) -> Unit,
  onUpdateActivePlaylistUrl: (String) -> Boolean,
  onAddCustomPlaylist: (String, String) -> Boolean,
  onSwitchPlaylist: (String) -> Unit,
  onDeletePlaylist: (String) -> Unit,
  onStartEditChannel: (Channel) -> Unit,
  onDismissEditChannel: () -> Unit,
  onUpdateChannelUrl: (String, String) -> Boolean,
  onResetToDefault: () -> Unit,
  onUpdateNetworkPreferences: (DohProvider, String, Boolean, NetworkProxyMode, String, Int) -> Boolean,
  onUpdateFranceSourcePreferences: (FranceTntSourcePriority, Boolean) -> Unit,
  onSetChannelSourceOverride: (String, ChannelSourceOverride) -> Unit,
  onClearRememberedFranceLinks: () -> Unit,
  onClearHlsProxy: () -> Unit,
  onUpdateEpgTimeZoneMode: (EpgTimeZoneMode) -> Unit,
  onSetRetentionPolicy: (RecordingRetentionPolicy) -> Unit,
  onToggleDailyRule: (String) -> Unit,
  onDeleteDailyRule: (String) -> Unit,
  onUpdateUpDownAction: (DpadUpDownAction) -> Unit,
  onUpdateOkAction: (OkButtonAction) -> Unit,
  onUpdateOsdTimeout: (Int) -> Unit,
  onUpdateShowPlayerTopIcons: (Boolean) -> Unit = {},
  onUpdateUiFocusSound: (Boolean) -> Unit = {},
  onToggleSaveLogosLocally: (Boolean) -> Unit = {},
  onCacheLogosNow: () -> Unit = {},
  onClearCachedLogos: () -> Unit = {},
  onRefreshPlaylist: () -> Unit,
  onOpenDebugLog: () -> Unit,
  onCheckForUpdates: () -> Unit,
  onDownloadAndInstallUpdate: (AppUpdateInfo) -> Unit,
  onRetryInstallPendingApk: () -> Unit,
  onUninstallCurrentApp: () -> Unit = {},
  onOpenUpdateUrl: (String) -> Unit,
  onOpenAlJazeeraWebViewLogin: () -> Unit = {},
  onSignInAlJazeera360: (email: String, password: String, manualToken: String) -> Unit = { _, _, _ -> },
  onSignOutAlJazeera360: () -> Unit = {},
  onSetCatchupSortOrder: (CatchupSortOrder) -> Unit = {},
  onClearCatchupCache: () -> Unit = {},
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!visible) return

  val strings = LocalAppStrings.current
  var activeTab by remember(visible, state.settingsInitialTab) {
    mutableStateOf(state.settingsInitialTab)
  }
  val firstTabFocusRequester = remember { FocusRequester() }
  val catchupTabFocusRequester = remember { FocusRequester() }
  val networkTabFocusRequester = remember { FocusRequester() }
  val diagnosticsTabFocusRequester = remember { FocusRequester() }

  LaunchedEffect(visible, state.settingsInitialTab) {
    delay(16L)
    val targetRequester =
      when (state.settingsInitialTab) {
        SettingsTab.NETWORK -> networkTabFocusRequester
        SettingsTab.CATCHUP -> catchupTabFocusRequester
        else -> firstTabFocusRequester
      }
    runCatching { targetRequester.requestFocus() }
  }

  BoxWithConstraints(
      modifier =
        Modifier
          .fillMaxSize()
          .background(BroadcastBackground.copy(alpha = 0.95f))
          .windowInsetsPadding(WindowInsets.safeDrawing)
          .imePadding()
          .testTag("settings_screen"),
    ) {
      val isCompact = maxWidth < 700.dp

      Column(
        modifier = Modifier.fillMaxSize().padding(if (isCompact) 10.dp else 18.dp),
        verticalArrangement = Arrangement.spacedBy(if (isCompact) 10.dp else 14.dp),
      ) {
        // Header
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(18.dp))
              .background(BroadcastSurfaceGlass)
              .border(1.dp, BroadcastBorder, RoundedCornerShape(18.dp))
              .padding(horizontal = 18.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f),
          ) {
            Box(
              modifier =
                Modifier
                  .size(40.dp)
                  .clip(RoundedCornerShape(12.dp))
                  .background(BroadcastSurfaceElevated)
                  .border(1.dp, BroadcastBorder, RoundedCornerShape(12.dp)),
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.Rounded.Settings, contentDescription = null, tint = BroadcastTextPrimary, modifier = Modifier.size(22.dp))
            }
            Column {
              Text(
                text = strings.settingsTitle,
                style = MaterialTheme.typography.titleLarge,
                color = BroadcastTextPrimary,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = strings.settingsSubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = BroadcastTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = BroadcastSurfaceElevated,
              border = BorderStroke(1.dp, BroadcastBorder),
              modifier = Modifier.testTag("settings_version_badge"),
            ) {
              Text(
                text = "v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelMedium,
                color = BroadcastOrange,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              )
            }

            var closeFocused by remember { mutableStateOf(false) }
            Surface(
              onClick = onClose,
              shape = RoundedCornerShape(12.dp),
              color = if (closeFocused) BroadcastCardFocused else BroadcastSurfaceElevated,
              border = BorderStroke(1.5.dp, if (closeFocused) BroadcastOrange else BroadcastBorder),
              modifier =
                Modifier
                  .minimumInteractiveComponentSize()
                  .onFocusChanged { closeFocused = it.isFocused }
                  .testTag("settings_close_button"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Icon(Icons.Rounded.Close, contentDescription = strings.actionClose, tint = BroadcastTextPrimary, modifier = Modifier.size(18.dp))
                Text(text = strings.actionClose, style = MaterialTheme.typography.labelMedium, color = BroadcastTextPrimary)
              }
            }
          }
        }

        // Body: Tab Rail + Content Panel
        if (isCompact) {
          Column(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            @OptIn(ExperimentalFoundationApi::class)
            CompositionLocalProvider(LocalBringIntoViewSpec provides EdgeOnlyBringIntoViewSpec) {
              Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
              SettingsTabChip(
                label = strings.settingsTabLanguage,
                iconPainter = painterResource(R.drawable.ic_language),
                selected = activeTab == SettingsTab.LANGUAGE,
                focusRequester = firstTabFocusRequester,
                onClick = { activeTab = SettingsTab.LANGUAGE },
                modifier = Modifier.widthIn(min = 76.dp).testTag("settings_tab_language"),
              )
              SettingsTabChip(
                label = strings.settingsTabChannels,
                iconPainter = painterResource(R.drawable.ic_reorder),
                selected = activeTab == SettingsTab.CHANNELS,
                onClick = { activeTab = SettingsTab.CHANNELS },
                modifier = Modifier.widthIn(min = 76.dp).testTag("settings_tab_channels"),
              )
              SettingsTabChip(
                label = strings.settingsTabCatchup,
                iconPainter = painterResource(R.drawable.ic_schedule),
                selected = activeTab == SettingsTab.CATCHUP,
                focusRequester = catchupTabFocusRequester,
                onClick = { activeTab = SettingsTab.CATCHUP },
                modifier = Modifier.widthIn(min = 76.dp).testTag("settings_tab_catchup"),
              )
              SettingsTabChip(
                label = strings.settingsTabPlaylists,
                iconPainter = painterResource(R.drawable.ic_playlist_play),
                selected = activeTab == SettingsTab.PLAYLISTS,
                onClick = { activeTab = SettingsTab.PLAYLISTS },
                modifier = Modifier.widthIn(min = 76.dp).testTag("settings_tab_playlists"),
              )
              SettingsTabChip(
                label = strings.settingsTabNetwork,
                iconPainter = painterResource(R.drawable.ic_dns_network),
                selected = activeTab == SettingsTab.NETWORK,
                focusRequester = networkTabFocusRequester,
                onClick = { activeTab = SettingsTab.NETWORK },
                modifier = Modifier.widthIn(min = 76.dp).testTag("settings_tab_network"),
              )
              SettingsTabChip(
                label = strings.settingsTabRemote,
                iconPainter = painterResource(R.drawable.ic_remote),
                selected = activeTab == SettingsTab.REMOTE,
                onClick = { activeTab = SettingsTab.REMOTE },
                modifier = Modifier.widthIn(min = 76.dp).testTag("settings_tab_remote"),
              )
              SettingsTabChip(
                label = strings.settingsTabPlayer,
                iconPainter = rememberVectorPainter(Icons.Rounded.PlayArrow),
                selected = activeTab == SettingsTab.PLAYER,
                onClick = { activeTab = SettingsTab.PLAYER },
                modifier = Modifier.widthIn(min = 76.dp).testTag("settings_tab_player"),
              )
              SettingsTabChip(
                label = strings.settingsTabDiagnostics,
                iconPainter = painterResource(R.drawable.ic_bug_report),
                selected = activeTab == SettingsTab.DIAGNOSTICS,
                onClick = { activeTab = SettingsTab.DIAGNOSTICS },
                modifier = Modifier.widthIn(min = 76.dp).testTag("settings_tab_diagnostics"),
              )
              }
            }

            SettingsContentContainer(
              activeTab = activeTab,
              state = state,
              onSelectLanguage = onSelectLanguage,
              onMoveChannelInCategory = onMoveChannelInCategory,
              onResetCategoryOrder = onResetCategoryOrder,
              onUpdateActivePlaylistUrl = onUpdateActivePlaylistUrl,
              onAddCustomPlaylist = onAddCustomPlaylist,
              onSwitchPlaylist = onSwitchPlaylist,
              onDeletePlaylist = onDeletePlaylist,
              onEditChannel = onStartEditChannel,
              onResetToDefault = onResetToDefault,
              onUpdateNetworkPreferences = onUpdateNetworkPreferences,
              onUpdateFranceSourcePreferences = onUpdateFranceSourcePreferences,
              onSetChannelSourceOverride = onSetChannelSourceOverride,
              onClearRememberedFranceLinks = onClearRememberedFranceLinks,
              onClearHlsProxy = onClearHlsProxy,
              onUpdateEpgTimeZoneMode = onUpdateEpgTimeZoneMode,
              onSetRetentionPolicy = onSetRetentionPolicy,
              onToggleDailyRule = onToggleDailyRule,
              onDeleteDailyRule = onDeleteDailyRule,
              onUpdateUpDownAction = onUpdateUpDownAction,
              onUpdateOkAction = onUpdateOkAction,
              onUpdateOsdTimeout = onUpdateOsdTimeout,
              onUpdateShowPlayerTopIcons = onUpdateShowPlayerTopIcons,
              onUpdateUiFocusSound = onUpdateUiFocusSound,
              onToggleSaveLogosLocally = onToggleSaveLogosLocally,
              onCacheLogosNow = onCacheLogosNow,
              onClearCachedLogos = onClearCachedLogos,
              onRefreshPlaylist = onRefreshPlaylist,
              onOpenDebugLog = onOpenDebugLog,
              onCheckForUpdates = onCheckForUpdates,
              onDownloadAndInstallUpdate = onDownloadAndInstallUpdate,
              onRetryInstallPendingApk = onRetryInstallPendingApk,
              onUninstallCurrentApp = onUninstallCurrentApp,
              onOpenUpdateUrl = onOpenUpdateUrl,
              onOpenAlJazeeraWebViewLogin = onOpenAlJazeeraWebViewLogin,
              onSignInAlJazeera360 = onSignInAlJazeera360,
              onSignOutAlJazeera360 = onSignOutAlJazeera360,
              onSetCatchupSortOrder = onSetCatchupSortOrder,
              onClearCatchupCache = onClearCatchupCache,
              modifier = Modifier.weight(1f).fillMaxWidth(),
            )
          }
        } else {
          Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            @OptIn(ExperimentalFoundationApi::class)
            CompositionLocalProvider(LocalBringIntoViewSpec provides EdgeOnlyBringIntoViewSpec) {
              Column(
                modifier =
                  Modifier
                    .weight(0.28f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(20.dp))
                    .background(BroadcastSurfaceGlass)
                    .border(1.dp, BroadcastBorder, RoundedCornerShape(20.dp))
                    .padding(12.dp)
                    .verticalScroll(rememberScrollState())
                    .focusGroup(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
              SettingsSidebarItem(
                label = strings.settingsTabLanguage,
                iconPainter = painterResource(R.drawable.ic_language),
                selected = activeTab == SettingsTab.LANGUAGE,
                focusRequester = firstTabFocusRequester,
                onClick = { activeTab = SettingsTab.LANGUAGE },
                testTag = "settings_tab_language",
              )
              SettingsSidebarItem(
                label = strings.settingsTabChannels,
                iconPainter = painterResource(R.drawable.ic_reorder),
                selected = activeTab == SettingsTab.CHANNELS,
                onClick = { activeTab = SettingsTab.CHANNELS },
                testTag = "settings_tab_channels",
              )
              SettingsSidebarItem(
                label = strings.settingsTabCatchup,
                iconPainter = painterResource(R.drawable.ic_schedule),
                selected = activeTab == SettingsTab.CATCHUP,
                focusRequester = catchupTabFocusRequester,
                onClick = { activeTab = SettingsTab.CATCHUP },
                testTag = "settings_tab_catchup",
              )
              SettingsSidebarItem(
                label = strings.settingsTabPlaylists,
                iconPainter = painterResource(R.drawable.ic_playlist_play),
                selected = activeTab == SettingsTab.PLAYLISTS,
                onClick = { activeTab = SettingsTab.PLAYLISTS },
                testTag = "settings_tab_playlists",
              )
              SettingsSidebarItem(
                label = strings.settingsTabNetwork,
                iconPainter = painterResource(R.drawable.ic_dns_network),
                selected = activeTab == SettingsTab.NETWORK,
                focusRequester = networkTabFocusRequester,
                onClick = { activeTab = SettingsTab.NETWORK },
                testTag = "settings_tab_network",
              )
              SettingsSidebarItem(
                label = strings.settingsTabRemote,
                iconPainter = painterResource(R.drawable.ic_remote),
                selected = activeTab == SettingsTab.REMOTE,
                onClick = { activeTab = SettingsTab.REMOTE },
                testTag = "settings_tab_remote",
              )
              SettingsSidebarItem(
                label = strings.settingsTabPlayer,
                iconPainter = rememberVectorPainter(Icons.Rounded.PlayArrow),
                selected = activeTab == SettingsTab.PLAYER,
                onClick = { activeTab = SettingsTab.PLAYER },
                testTag = "settings_tab_player",
              )
              SettingsSidebarItem(
                label = strings.settingsTabDiagnostics,
                iconPainter = painterResource(R.drawable.ic_bug_report),
                selected = activeTab == SettingsTab.DIAGNOSTICS,
                focusRequester = diagnosticsTabFocusRequester,
                onClick = { activeTab = SettingsTab.DIAGNOSTICS },
                testTag = "settings_tab_diagnostics",
              )
              }
            }

            SettingsContentContainer(
              activeTab = activeTab,
              state = state,
              onSelectLanguage = onSelectLanguage,
              onMoveChannelInCategory = onMoveChannelInCategory,
              onResetCategoryOrder = onResetCategoryOrder,
              onUpdateActivePlaylistUrl = onUpdateActivePlaylistUrl,
              onAddCustomPlaylist = onAddCustomPlaylist,
              onSwitchPlaylist = onSwitchPlaylist,
              onDeletePlaylist = onDeletePlaylist,
              onEditChannel = onStartEditChannel,
              onResetToDefault = onResetToDefault,
              onUpdateNetworkPreferences = onUpdateNetworkPreferences,
              onUpdateFranceSourcePreferences = onUpdateFranceSourcePreferences,
              onSetChannelSourceOverride = onSetChannelSourceOverride,
              onClearRememberedFranceLinks = onClearRememberedFranceLinks,
              onClearHlsProxy = onClearHlsProxy,
              onUpdateEpgTimeZoneMode = onUpdateEpgTimeZoneMode,
              onSetRetentionPolicy = onSetRetentionPolicy,
              onToggleDailyRule = onToggleDailyRule,
              onDeleteDailyRule = onDeleteDailyRule,
              onUpdateUpDownAction = onUpdateUpDownAction,
              onUpdateOkAction = onUpdateOkAction,
              onUpdateOsdTimeout = onUpdateOsdTimeout,
              onUpdateShowPlayerTopIcons = onUpdateShowPlayerTopIcons,
              onUpdateUiFocusSound = onUpdateUiFocusSound,
              onToggleSaveLogosLocally = onToggleSaveLogosLocally,
              onCacheLogosNow = onCacheLogosNow,
              onClearCachedLogos = onClearCachedLogos,
              onRefreshPlaylist = onRefreshPlaylist,
              onOpenDebugLog = onOpenDebugLog,
              onCheckForUpdates = onCheckForUpdates,
              onDownloadAndInstallUpdate = onDownloadAndInstallUpdate,
              onRetryInstallPendingApk = onRetryInstallPendingApk,
              onUninstallCurrentApp = onUninstallCurrentApp,
              onOpenUpdateUrl = onOpenUpdateUrl,
              onOpenAlJazeeraWebViewLogin = onOpenAlJazeeraWebViewLogin,
              onSignInAlJazeera360 = onSignInAlJazeera360,
              onSignOutAlJazeera360 = onSignOutAlJazeera360,
              onSetCatchupSortOrder = onSetCatchupSortOrder,
              onClearCatchupCache = onClearCatchupCache,
              onNavigateDiagnosticsSidebar = { runCatching { diagnosticsTabFocusRequester.requestFocus() } },
              modifier = Modifier.weight(0.72f).fillMaxHeight(),
            )
          }
        }
      }

      // Individual Channel URL Edit Modal
      val targetChannel = state.editingSettingsChannel
      if (targetChannel != null) {
        EditChannelLinkDialog(
          channel = targetChannel,
          onSave = { newUrl ->
            if (onUpdateChannelUrl(targetChannel.id, newUrl)) {
              onDismissEditChannel()
            }
          },
          onDismiss = onDismissEditChannel,
        )
      }
  }
}

@Composable
private fun SettingsContentContainer(
  activeTab: SettingsTab,
  state: MubasherUiState,
  onSelectLanguage: (AppLanguage) -> Unit,
  onMoveChannelInCategory: (String, String, Int) -> Unit,
  onResetCategoryOrder: (String) -> Unit,
  onUpdateActivePlaylistUrl: (String) -> Boolean,
  onAddCustomPlaylist: (String, String) -> Boolean,
  onSwitchPlaylist: (String) -> Unit,
  onDeletePlaylist: (String) -> Unit,
  onEditChannel: (Channel) -> Unit,
  onResetToDefault: () -> Unit,
  onUpdateNetworkPreferences: (DohProvider, String, Boolean, NetworkProxyMode, String, Int) -> Boolean,
  onUpdateFranceSourcePreferences: (FranceTntSourcePriority, Boolean) -> Unit,
  onSetChannelSourceOverride: (String, ChannelSourceOverride) -> Unit,
  onClearRememberedFranceLinks: () -> Unit,
  onClearHlsProxy: () -> Unit,
  onUpdateEpgTimeZoneMode: (EpgTimeZoneMode) -> Unit,
  onSetRetentionPolicy: (RecordingRetentionPolicy) -> Unit,
  onToggleDailyRule: (String) -> Unit,
  onDeleteDailyRule: (String) -> Unit,
  onUpdateUpDownAction: (DpadUpDownAction) -> Unit,
  onUpdateOkAction: (OkButtonAction) -> Unit,
  onUpdateOsdTimeout: (Int) -> Unit,
  onUpdateShowPlayerTopIcons: (Boolean) -> Unit,
  onUpdateUiFocusSound: (Boolean) -> Unit,
  onToggleSaveLogosLocally: (Boolean) -> Unit,
  onCacheLogosNow: () -> Unit,
  onClearCachedLogos: () -> Unit,
  onRefreshPlaylist: () -> Unit,
  onOpenDebugLog: () -> Unit,
  onCheckForUpdates: () -> Unit,
  onDownloadAndInstallUpdate: (AppUpdateInfo) -> Unit,
  onRetryInstallPendingApk: () -> Unit,
  onUninstallCurrentApp: () -> Unit,
  onOpenUpdateUrl: (String) -> Unit,
  onOpenAlJazeeraWebViewLogin: () -> Unit,
  onSignInAlJazeera360: (email: String, password: String, manualToken: String) -> Unit,
  onSignOutAlJazeera360: () -> Unit,
  onSetCatchupSortOrder: (CatchupSortOrder) -> Unit,
  onClearCatchupCache: () -> Unit,
  onNavigateDiagnosticsSidebar: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  @OptIn(ExperimentalFoundationApi::class)
  CompositionLocalProvider(LocalBringIntoViewSpec provides EdgeOnlyBringIntoViewSpec) {
    Column(
      modifier =
        modifier
          .clip(RoundedCornerShape(20.dp))
          .background(BroadcastSurfaceGlass)
          .border(1.dp, BroadcastBorder, RoundedCornerShape(20.dp))
          .padding(18.dp)
          .verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      when (activeTab) {
        SettingsTab.LANGUAGE -> {
          LanguageSettingsSection(
            selectedLanguage = state.language,
            onSelectLanguage = onSelectLanguage,
          )
        }

        SettingsTab.CHANNELS -> {
          ChannelOrderSettingsSection(
            state = state,
            onMoveChannelInCategory = onMoveChannelInCategory,
            onResetCategoryOrder = onResetCategoryOrder,
            onUpdateFranceSourcePreferences = onUpdateFranceSourcePreferences,
            onSetChannelSourceOverride = onSetChannelSourceOverride,
            onClearRememberedFranceLinks = onClearRememberedFranceLinks,
            onUpdateEpgTimeZoneMode = onUpdateEpgTimeZoneMode,
            onSetRetentionPolicy = onSetRetentionPolicy,
            onToggleDailyRule = onToggleDailyRule,
            onDeleteDailyRule = onDeleteDailyRule,
            onToggleSaveLogosLocally = onToggleSaveLogosLocally,
            onCacheLogosNow = onCacheLogosNow,
            onClearCachedLogos = onClearCachedLogos,
          )
        }

        SettingsTab.CATCHUP -> {
          CatchupSettingsSection(
            state = state,
            onOpenAlJazeeraWebViewLogin = onOpenAlJazeeraWebViewLogin,
            onSignInAlJazeera360 = onSignInAlJazeera360,
            onSignOutAlJazeera360 = onSignOutAlJazeera360,
            onSetCatchupSortOrder = onSetCatchupSortOrder,
            onClearCatchupCache = onClearCatchupCache,
          )
        }

        SettingsTab.PLAYLISTS -> {
          PlaylistsSettingsSection(
            state = state,
            onUpdateActivePlaylistUrl = onUpdateActivePlaylistUrl,
            onAddCustomPlaylist = onAddCustomPlaylist,
            onSwitchPlaylist = onSwitchPlaylist,
            onDeletePlaylist = onDeletePlaylist,
            onEditChannel = onEditChannel,
            onResetToDefault = onResetToDefault,
          )
        }

        SettingsTab.NETWORK -> {
          NetworkSettingsSection(
            state = state,
            onUpdateNetworkPreferences = onUpdateNetworkPreferences,
            onUpdateFranceSourcePreferences = onUpdateFranceSourcePreferences,
            onSetChannelSourceOverride = onSetChannelSourceOverride,
            onClearRememberedFranceLinks = onClearRememberedFranceLinks,
            onClearHlsProxy = onClearHlsProxy,
          )
        }

        SettingsTab.REMOTE -> {
          RemoteSettingsSection(
            state = state,
            onUpdateUpDownAction = onUpdateUpDownAction,
            onUpdateOkAction = onUpdateOkAction,
            onUpdateUiFocusSound = onUpdateUiFocusSound,
          )
        }

        SettingsTab.PLAYER -> {
          PlayerSettingsSection(
            state = state,
            onUpdateOsdTimeout = onUpdateOsdTimeout,
            onUpdateShowPlayerTopIcons = onUpdateShowPlayerTopIcons,
          )
        }

        SettingsTab.DIAGNOSTICS -> {
          DiagnosticsSettingsSection(
            state = state,
            onRefreshPlaylist = onRefreshPlaylist,
            onOpenDebugLog = onOpenDebugLog,
            onCheckForUpdates = onCheckForUpdates,
            onDownloadAndInstallUpdate = onDownloadAndInstallUpdate,
            onRetryInstallPendingApk = onRetryInstallPendingApk,
            onUninstallCurrentApp = onUninstallCurrentApp,
            onOpenUpdateUrl = onOpenUpdateUrl,
            onNavigateToSidebar = onNavigateDiagnosticsSidebar,
          )
        }
      }
    }
  }
}

@Composable
private fun CatchupSettingsSection(
  state: MubasherUiState,
  onOpenAlJazeeraWebViewLogin: () -> Unit,
  onSignInAlJazeera360: (email: String, password: String, manualToken: String) -> Unit,
  onSignOutAlJazeera360: () -> Unit,
  onSetCatchupSortOrder: (CatchupSortOrder) -> Unit,
  onClearCatchupCache: () -> Unit,
) {
  val strings = LocalAppStrings.current
  val account = state.alJazeera360AccountState
  var email by remember(account.email) { mutableStateOf(account.email) }
  var password by remember { mutableStateOf("") }
  var manualToken by remember { mutableStateOf("") }

  Text(
    text = strings.catchupSettingsTitle,
    style = MaterialTheme.typography.titleLarge,
    color = BroadcastTextPrimary,
    fontWeight = FontWeight.Bold,
  )
  Text(
    text = strings.catchupSettingsDesc,
    style = MaterialTheme.typography.bodyMedium,
    color = BroadcastTextSecondary,
  )

  HorizontalDivider(color = BroadcastBorder)

  // 1. Al Jazeera 360 Account & WebView / Cookies Login
  Text(
    text = strings.aj360AccountDialogTitle,
    style = MaterialTheme.typography.titleMedium,
    color = BroadcastTextPrimary,
    fontWeight = FontWeight.Bold,
  )

  Surface(
    shape = RoundedCornerShape(12.dp),
    color = if (account.isSignedIn) BroadcastEmerald.copy(alpha = 0.14f) else BroadcastSurfaceElevated,
    border = BorderStroke(1.dp, if (account.isSignedIn) BroadcastEmerald else BroadcastBorder),
    modifier = Modifier.fillMaxWidth().testTag("settings_aj360_status_badge"),
  ) {
    Text(
      text =
        if (account.isSignedIn) strings.aj360AccountConnectedStatus(account.displayName)
        else strings.aj360AccountSignedOutStatus,
      style = MaterialTheme.typography.labelMedium,
      color = if (account.isSignedIn) BroadcastEmerald else BroadcastTextSecondary,
      fontWeight = FontWeight.SemiBold,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
    )
  }

  OutlinedTextField(
    value = email,
    onValueChange = { email = it },
    label = { Text(strings.aj360AccountEmailLabel) },
    singleLine = true,
    keyboardOptions =
      KeyboardOptions(
        keyboardType = KeyboardType.Email,
        imeAction = ImeAction.Next,
      ),
    colors = textFieldColors(),
    modifier = Modifier.fillMaxWidth().testTag("settings_aj360_email_input"),
  )

  OutlinedTextField(
    value = password,
    onValueChange = { password = it },
    label = { Text(strings.aj360AccountPasswordLabel) },
    singleLine = true,
    visualTransformation = PasswordVisualTransformation(),
    keyboardOptions =
      KeyboardOptions(
        keyboardType = KeyboardType.Password,
        imeAction = ImeAction.Next,
      ),
    colors = textFieldColors(),
    modifier = Modifier.fillMaxWidth().testTag("settings_aj360_password_input"),
  )

  OutlinedTextField(
    value = manualToken,
    onValueChange = { manualToken = it },
    label = { Text(strings.aj360AccountManualSessionLabel) },
    singleLine = true,
    colors = textFieldColors(),
    modifier = Modifier.fillMaxWidth().testTag("settings_aj360_cookies_input"),
  )

  if (!state.alJazeeraAccountError.isNullOrBlank()) {
    Text(
      text = state.alJazeeraAccountError,
      style = MaterialTheme.typography.labelMedium,
      color = BroadcastAmber,
      modifier = Modifier.testTag("settings_aj360_error_text"),
    )
  }

  Row(
    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).focusGroup(),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    SettingsTvActionButton(
      label =
        if (state.isSigningInAlJazeera) strings.aj360AccountSigningIn
        else strings.aj360AccountSignInButton,
      onClick = {
        if (!state.isSigningInAlJazeera) {
          onSignInAlJazeera360(email, password, manualToken)
        }
      },
      iconVector = Icons.Rounded.CheckCircle,
      tone = SettingsButtonTone.PRIMARY,
      enabled = !state.isSigningInAlJazeera,
      modifier = Modifier.testTag("settings_aj360_signin_button"),
    )

    SettingsTvActionButton(
      label = strings.aj360WebViewSignInButton,
      onClick = onOpenAlJazeeraWebViewLogin,
      iconVector = Icons.Rounded.Lock,
      tone = SettingsButtonTone.SECONDARY,
      modifier = Modifier.testTag("settings_aj360_webview_button"),
    )

    if (account.isSignedIn) {
      SettingsTvActionButton(
        label = strings.aj360AccountSignOutButton,
        onClick = onSignOutAlJazeera360,
        iconVector = Icons.Rounded.Delete,
        tone = SettingsButtonTone.DANGER,
        modifier = Modifier.testTag("settings_aj360_signout_button"),
      )
    }
  }

  // Cookies Explanation Card
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = BroadcastSurfaceElevated.copy(alpha = 0.85f),
    border = BorderStroke(1.dp, BroadcastAmber.copy(alpha = 0.45f)),
    modifier = Modifier.fillMaxWidth().testTag("settings_aj360_cookies_guide"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = strings.aj360CookiesGuideTitle,
        style = MaterialTheme.typography.labelLarge,
        color = BroadcastAmber,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text = strings.aj360CookiesGuideBody,
        style = MaterialTheme.typography.bodySmall,
        color = BroadcastTextSecondary,
      )
    }
  }

  HorizontalDivider(color = BroadcastBorder)

  // 2. Episode Date Ordering & Cache Reset (2M & Al Jazeera)
  Text(
    text = strings.catchupSortOrderTitle,
    style = MaterialTheme.typography.titleMedium,
    color = BroadcastTextPrimary,
    fontWeight = FontWeight.Bold,
  )

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SelectableOptionRow(
      title = strings.catchupSortNewestFirst,
      selected = state.catchupSortOrder == CatchupSortOrder.NEWEST_FIRST,
      onClick = { onSetCatchupSortOrder(CatchupSortOrder.NEWEST_FIRST) },
      testTag = "catchup_sort_newest_first",
    )
    SelectableOptionRow(
      title = strings.catchupSortOldestFirst,
      selected = state.catchupSortOrder == CatchupSortOrder.OLDEST_FIRST,
      onClick = { onSetCatchupSortOrder(CatchupSortOrder.OLDEST_FIRST) },
      testTag = "catchup_sort_oldest_first",
    )
  }

  SettingsTvActionButton(
    label = strings.catchupClearCacheButton,
    onClick = onClearCatchupCache,
    iconVector = Icons.Rounded.Refresh,
    tone = SettingsButtonTone.SECONDARY,
    modifier = Modifier.testTag("settings_catchup_clear_cache_button"),
  )
}

@Composable
private fun LogoCacheSettingsBlock(
  state: MubasherUiState,
  onToggleSaveLogosLocally: (Boolean) -> Unit,
  onCacheLogosNow: () -> Unit,
  onClearCachedLogos: () -> Unit,
) {
  val strings = LocalAppStrings.current
  val formattedSize = com.example.data.LogoCacheManager.formatStorageSize(state.logoCacheSizeBytes)

  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(
      text = strings.settingsLogoCacheTitle,
      style = MaterialTheme.typography.titleMedium,
      color = BroadcastTextPrimary,
      fontWeight = FontWeight.Bold,
    )
    Text(
      text = strings.settingsLogoCacheDesc,
      style = MaterialTheme.typography.labelSmall,
      color = BroadcastTextSecondary,
    )

    SelectableOptionRow(
      title = strings.settingsLogoCacheToggleTitle,
      subtitle = strings.settingsLogoCacheToggleDesc,
      selected = state.saveLogosLocally,
      onClick = { onToggleSaveLogosLocally(!state.saveLogosLocally) },
      testTag = "save_logos_locally_toggle",
    )

    Text(
      text =
        strings.settingsLogoCacheStatus(
          state.logoCacheCount,
          state.logoCacheTotalChannels.coerceAtLeast(state.logoCacheCount),
          formattedSize,
        ),
      style = MaterialTheme.typography.labelMedium,
      color = if (state.logoCacheCount > 0) BroadcastEmerald else BroadcastTextSecondary,
      modifier = Modifier.testTag("logo_cache_status_text"),
    )

    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).focusGroup(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      SettingsTvActionButton(
        label =
          if (state.isCachingLogos) strings.settingsLogoCacheDownloading
          else strings.settingsLogoCacheDownloadNow,
        onClick = onCacheLogosNow,
        iconVector = Icons.Rounded.Refresh,
        tone = SettingsButtonTone.PRIMARY,
        enabled = !state.isCachingLogos,
        modifier = Modifier.testTag("download_logos_now_button"),
      )

      if (state.logoCacheCount > 0) {
        SettingsTvActionButton(
          label = strings.settingsLogoCacheClear,
          onClick = onClearCachedLogos,
          iconVector = Icons.Rounded.Delete,
          tone = SettingsButtonTone.DANGER,
          enabled = !state.isCachingLogos,
          modifier = Modifier.testTag("clear_local_logos_button"),
        )
      }
    }
  }
}

@Composable
private fun ChannelOrderSettingsSection(
  state: MubasherUiState,
  onMoveChannelInCategory: (String, String, Int) -> Unit,
  onResetCategoryOrder: (String) -> Unit,
  onUpdateFranceSourcePreferences: (FranceTntSourcePriority, Boolean) -> Unit,
  onSetChannelSourceOverride: (String, ChannelSourceOverride) -> Unit,
  onClearRememberedFranceLinks: () -> Unit,
  onUpdateEpgTimeZoneMode: (EpgTimeZoneMode) -> Unit,
  onSetRetentionPolicy: (RecordingRetentionPolicy) -> Unit,
  onToggleDailyRule: (String) -> Unit,
  onDeleteDailyRule: (String) -> Unit,
  onToggleSaveLogosLocally: (Boolean) -> Unit,
  onCacheLogosNow: () -> Unit,
  onClearCachedLogos: () -> Unit,
) {
  val strings = LocalAppStrings.current
  val language = LocalAppLanguage.current

  val categories =
    remember(state.channels) {
      state.channels
        .map { CategoryKeys.normalize(it.category) }
        .filter { it.isNotEmpty() }
        .distinctBy { it.lowercase() }
    }

  var selectedCategory by
    remember(categories) {
      val currentCat = CategoryKeys.normalize(state.selectedCategory)
      val initial =
        categories.firstOrNull { it.equals(currentCat, ignoreCase = true) }
          ?: categories.firstOrNull().orEmpty()
      mutableStateOf(initial)
    }

  val activeCategory =
    categories.firstOrNull { it.equals(selectedCategory, ignoreCase = true) }
      ?: categories.firstOrNull().orEmpty()

  Text(
    text = strings.channelOrderTitle,
    style = MaterialTheme.typography.titleLarge,
    color = BroadcastTextPrimary,
    fontWeight = FontWeight.Bold,
  )
  Text(
    text = strings.channelOrderDesc,
    style = MaterialTheme.typography.bodyMedium,
    color = BroadcastTextSecondary,
  )

  if (categories.isNotEmpty()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()).focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        categories.forEach { categoryKey ->
          val isSelected = categoryKey.equals(activeCategory, ignoreCase = true)
          var chipFocused by remember { mutableStateOf(false) }
          val label =
            when {
              categoryKey.equals(CategoryKeys.NEWS, ignoreCase = true) -> strings.newsCategory
              categoryKey.equals(CategoryKeys.SNRT_MAROC, ignoreCase = true) ->
                strings.snrtMarocCategory
              categoryKey.equals(CategoryKeys.FRANCE_TNT, ignoreCase = true) ->
                strings.franceTntCategory
              categoryKey.equals(CategoryKeys.SPORTS, ignoreCase = true) ->
                strings.sportsCategory
              else -> categoryKey
            }
          Surface(
            onClick = { selectedCategory = categoryKey },
            shape = RoundedCornerShape(12.dp),
            color =
              when {
                chipFocused -> Color(0xFF283246)
                isSelected -> Color(0xFF1D2636)
                else -> BroadcastSurfaceElevated
              },
            border =
              BorderStroke(
                width = if (chipFocused || isSelected) 1.5.dp else 1.dp,
                color =
                  if (chipFocused) Color.White
                  else if (isSelected) Color(0xFFD1D5DB)
                  else BroadcastBorder,
              ),
            modifier =
              Modifier
                .minimumInteractiveComponentSize()
                .onFocusChanged { chipFocused = it.isFocused }
                .testTag("order_category_${categoryKey.lowercase().replace(' ', '_')}"),
          ) {
            Text(
              text = label,
              style = MaterialTheme.typography.labelMedium,
              color = if (chipFocused || isSelected) Color.White else BroadcastTextPrimary,
              fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
          }
        }
      }

      SettingsTvActionButton(
        label = strings.resetOrderButton,
        onClick = { onResetCategoryOrder(activeCategory) },
        iconPainter = painterResource(R.drawable.ic_restart_alt),
        tone = SettingsButtonTone.SECONDARY,
        modifier = Modifier.testTag("reset_category_order_button"),
      )
    }

    HorizontalDivider(color = BroadcastBorder)

    if (activeCategory.equals(CategoryKeys.FRANCE_TNT, ignoreCase = true)) {
      FranceTntSourceSettingsBlock(
        selectedPriority = state.networkPreferences.franceTntSourcePriority,
        rememberWorkingLinks = state.networkPreferences.rememberWorkingFranceStreams,
        channelOverrides = state.networkPreferences.franceChannelSourceOverrides,
        onUpdateFranceSourcePreferences = onUpdateFranceSourcePreferences,
        onSetChannelSourceOverride = onSetChannelSourceOverride,
        onClearRememberedFranceLinks = onClearRememberedFranceLinks,
        tagPrefix = "channels_tab_",
      )
      HorizontalDivider(color = BroadcastBorder)
    }

    DvrAndEpgSettingsBlock(
      epgTimeZoneMode = state.epgTimeZoneMode,
      retentionPolicy = state.retentionPolicy,
      dailyRules = state.dailyRules,
      onUpdateEpgTimeZoneMode = onUpdateEpgTimeZoneMode,
      onSetRetentionPolicy = onSetRetentionPolicy,
      onToggleDailyRule = onToggleDailyRule,
      onDeleteDailyRule = onDeleteDailyRule,
    )
    HorizontalDivider(color = BroadcastBorder)

    LogoCacheSettingsBlock(
      state = state,
      onToggleSaveLogosLocally = onToggleSaveLogosLocally,
      onCacheLogosNow = onCacheLogosNow,
      onClearCachedLogos = onClearCachedLogos,
    )
    HorizontalDivider(color = BroadcastBorder)

    val categoryChannels =
      remember(state.channels, activeCategory) {
        state.channels.filter {
          CategoryKeys.normalize(it.category).equals(activeCategory, ignoreCase = true)
        }
      }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      categoryChannels.forEachIndexed { idx, ch ->
        key(ch.id) {
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(BroadcastSurfaceElevated.copy(alpha = 0.78f))
                .border(1.dp, BroadcastBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("order_channel_row_${ch.id}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Box(
              modifier =
                Modifier
                  .size(30.dp)
                  .clip(RoundedCornerShape(8.dp))
                  .background(BroadcastSurface),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = "${idx + 1}",
                style = MaterialTheme.typography.labelMedium,
                color = BroadcastOrange,
                fontWeight = FontWeight.Bold,
              )
            }

            ChannelLogoBadge(
              logoUrl = ch.logoUrl,
              channelName = ch.displayName(language),
              size = 34.dp,
              isCircular = true,
            )

            Text(
              text = ch.displayName(language),
              style = MaterialTheme.typography.bodyLarge,
              color = BroadcastTextPrimary,
              fontWeight = FontWeight.Medium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )

            val canMoveUp = idx > 0
            var upFocused by remember { mutableStateOf(false) }
            Surface(
              onClick = { onMoveChannelInCategory(activeCategory, ch.id, -1) },
              enabled = canMoveUp,
              shape = RoundedCornerShape(10.dp),
              color =
                when {
                  upFocused -> BroadcastCardFocused
                  canMoveUp -> BroadcastSurface
                  else -> BroadcastSurface.copy(alpha = 0.35f)
                },
              border =
                BorderStroke(
                  width = if (upFocused) 1.5.dp else 1.dp,
                  color =
                    if (upFocused) BroadcastOrange
                    else if (canMoveUp) BroadcastBorder
                    else BroadcastBorder.copy(alpha = 0.35f),
                ),
              modifier =
                Modifier
                  .minimumInteractiveComponentSize()
                  .size(48.dp)
                  .onFocusChanged { upFocused = it.isFocused }
                  .testTag("move_up_${ch.id}"),
            ) {
              Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                  painter = painterResource(R.drawable.ic_arrow_up),
                  contentDescription = strings.moveUpContentDesc,
                  tint = if (canMoveUp) Color.White else BroadcastTextSecondary.copy(alpha = 0.35f),
                  modifier = Modifier.size(22.dp),
                )
              }
            }

            val canMoveDown = idx < categoryChannels.lastIndex
            var downFocused by remember { mutableStateOf(false) }
            Surface(
              onClick = { onMoveChannelInCategory(activeCategory, ch.id, +1) },
              enabled = canMoveDown,
              shape = RoundedCornerShape(10.dp),
              color =
                when {
                  downFocused -> BroadcastCardFocused
                  canMoveDown -> BroadcastSurface
                  else -> BroadcastSurface.copy(alpha = 0.35f)
                },
              border =
                BorderStroke(
                  width = if (downFocused) 1.5.dp else 1.dp,
                  color =
                    if (downFocused) BroadcastOrange
                    else if (canMoveDown) BroadcastBorder
                    else BroadcastBorder.copy(alpha = 0.35f),
                ),
              modifier =
                Modifier
                  .minimumInteractiveComponentSize()
                  .size(48.dp)
                  .onFocusChanged { downFocused = it.isFocused }
                  .testTag("move_down_${ch.id}"),
            ) {
              Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                  painter = painterResource(R.drawable.ic_arrow_down),
                  contentDescription = strings.moveDownContentDesc,
                  tint = if (canMoveDown) Color.White else BroadcastTextSecondary.copy(alpha = 0.35f),
                  modifier = Modifier.size(22.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun LanguageSettingsSection(
  selectedLanguage: AppLanguage,
  onSelectLanguage: (AppLanguage) -> Unit,
) {
  val strings = LocalAppStrings.current
  Text(
    text = strings.languageSectionTitle,
    style = MaterialTheme.typography.titleLarge,
    color = BroadcastTextPrimary,
    fontWeight = FontWeight.Bold,
  )
  Text(
    text = strings.languageSectionDesc,
    style = MaterialTheme.typography.bodyMedium,
    color = BroadcastTextSecondary,
  )

  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    AppLanguage.entries.forEach { lang ->
      SelectableOptionRow(
        title = lang.nativeLabel,
        subtitle =
          when (lang) {
            AppLanguage.ENGLISH -> "LTR • Default"
            AppLanguage.ARABIC -> "RTL • واجهة عربية"
            AppLanguage.FRENCH -> "LTR • Interface française"
          },
        selected = lang == selectedLanguage,
        onClick = { onSelectLanguage(lang) },
        testTag = "lang_option_${lang.code}",
      )
    }
  }
}

@Composable
private fun PlaylistsSettingsSection(
  state: MubasherUiState,
  onUpdateActivePlaylistUrl: (String) -> Boolean,
  onAddCustomPlaylist: (String, String) -> Boolean,
  onSwitchPlaylist: (String) -> Unit,
  onDeletePlaylist: (String) -> Unit,
  onEditChannel: (Channel) -> Unit,
  onResetToDefault: () -> Unit,
) {
  val strings = LocalAppStrings.current
  val language = LocalAppLanguage.current
  var activeUrlText by remember(state.activePlaylistUrl) {
    mutableStateOf(state.activePlaylistUrl)
  }
  var customNameText by remember { mutableStateOf("") }
  var customUrlText by remember { mutableStateOf("") }

  // 1. Active Playlist URL Editor
  Text(
    text = strings.activePlaylistUrlLabel,
    style = MaterialTheme.typography.titleMedium,
    color = BroadcastTextPrimary,
    fontWeight = FontWeight.Bold,
  )
  OutlinedTextField(
    value = activeUrlText,
    onValueChange = { activeUrlText = it },
    placeholder = { Text(strings.activePlaylistUrlHint) },
    singleLine = true,
    colors = textFieldColors(),
    modifier = Modifier.fillMaxWidth().testTag("active_playlist_url_input"),
  )
  Row(
    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).focusGroup(),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    SettingsTvActionButton(
      label = strings.updateUrlButton,
      onClick = { onUpdateActivePlaylistUrl(activeUrlText) },
      tone = SettingsButtonTone.PRIMARY,
      modifier = Modifier.testTag("save_active_url_button"),
    )

    SettingsTvActionButton(
      label = strings.resetToDefaultButton,
      onClick = onResetToDefault,
      iconPainter = painterResource(R.drawable.ic_restart_alt),
      tone = SettingsButtonTone.SECONDARY,
      modifier = Modifier.testTag("reset_default_playlist_button"),
    )
  }
  Text(
    text = strings.resetToDefaultDesc,
    style = MaterialTheme.typography.labelSmall,
    color = BroadcastTextSecondary,
  )

  HorizontalDivider(color = BroadcastBorder)

  // 2. Saved Playlists List
  Text(
    text = strings.customPlaylistsHeader,
    style = MaterialTheme.typography.titleMedium,
    color = BroadcastTextPrimary,
    fontWeight = FontWeight.Bold,
  )
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    state.playlistSources.forEach { source ->
      val isActive = source.id == state.activePlaylistId
      var itemFocused by remember { mutableStateOf(false) }
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Surface(
          onClick = { onSwitchPlaylist(source.id) },
          shape = RoundedCornerShape(12.dp),
          color =
            when {
              itemFocused -> Color(0xFF283246)
              isActive -> Color(0xFF1D2636)
              else -> BroadcastSurfaceElevated
            },
          border =
            BorderStroke(
              width = if (itemFocused || isActive) 1.5.dp else 1.dp,
              color = if (itemFocused) Color.White else if (isActive) BroadcastEmerald else BroadcastBorder,
            ),
          modifier =
            Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .onFocusChanged { itemFocused = it.isFocused }
              .testTag("settings_playlist_${source.id}"),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = source.name,
                style = MaterialTheme.typography.titleMedium,
                color = BroadcastTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = source.url,
                style = MaterialTheme.typography.labelSmall,
                color = BroadcastTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if (isActive) {
              Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = BroadcastEmerald, modifier = Modifier.size(20.dp))
            }
          }
        }
        if (!source.isDefault) {
          var deleteFocused by remember { mutableStateOf(false) }
          Surface(
            onClick = { onDeletePlaylist(source.id) },
            shape = RoundedCornerShape(10.dp),
            color = if (deleteFocused) BroadcastCardFocused else BroadcastSurface,
            border = BorderStroke(1.dp, if (deleteFocused) BroadcastOrange else BroadcastBorder),
            modifier =
              Modifier
                .minimumInteractiveComponentSize()
                .size(48.dp)
                .onFocusChanged { deleteFocused = it.isFocused }
                .testTag("delete_playlist_${source.id}"),
          ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
              Icon(Icons.Rounded.Delete, contentDescription = strings.actionDelete, tint = BroadcastCrimson, modifier = Modifier.size(18.dp))
            }
          }
        }
      }
    }
  }

  HorizontalDivider(color = BroadcastBorder)

  // 3. Add Custom M3U Playlist
  Text(
    text = strings.addPlaylistTitle,
    style = MaterialTheme.typography.titleMedium,
    color = BroadcastTextPrimary,
    fontWeight = FontWeight.Bold,
  )
  OutlinedTextField(
    value = customNameText,
    onValueChange = { customNameText = it },
    placeholder = { Text(strings.playlistNameHint) },
    singleLine = true,
    colors = textFieldColors(),
    modifier = Modifier.fillMaxWidth().testTag("custom_playlist_name_input"),
  )
  OutlinedTextField(
    value = customUrlText,
    onValueChange = { customUrlText = it },
    placeholder = { Text(strings.playlistUrlHint) },
    singleLine = true,
    colors = textFieldColors(),
    modifier = Modifier.fillMaxWidth().testTag("custom_playlist_url_input"),
  )
  SettingsTvActionButton(
    label = strings.addPlaylistButton,
    onClick = {
      if (onAddCustomPlaylist(customNameText, customUrlText)) {
        customNameText = ""
        customUrlText = ""
      }
    },
    iconVector = Icons.Rounded.Add,
    tone = SettingsButtonTone.PRIMARY,
    modifier = Modifier.testTag("add_custom_playlist_button"),
  )

  HorizontalDivider(color = BroadcastBorder)

  // 4. Edit Individual Channel Links
  Text(
    text = strings.editChannelsTitle,
    style = MaterialTheme.typography.titleMedium,
    color = BroadcastTextPrimary,
    fontWeight = FontWeight.Bold,
  )
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    state.channels.forEach { ch ->
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BroadcastSurfaceElevated.copy(alpha = 0.7f))
            .border(1.dp, BroadcastBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        ChannelLogoBadge(
          logoUrl = ch.logoUrl,
          channelName = ch.displayName(language),
          size = 34.dp,
          isCircular = true,
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = ch.displayName(language),
            style = MaterialTheme.typography.bodyLarge,
            color = BroadcastTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = ch.streamUrl,
            style = MaterialTheme.typography.labelSmall,
            color = BroadcastTextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Surface(
          onClick = { onEditChannel(ch) },
          shape = RoundedCornerShape(10.dp),
          color = BroadcastSurface,
          border = BorderStroke(1.dp, BroadcastBorder),
          modifier = Modifier.minimumInteractiveComponentSize().testTag("edit_channel_${ch.id}"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(Icons.Rounded.Edit, contentDescription = strings.actionEdit, tint = BroadcastOrange, modifier = Modifier.size(16.dp))
            Text(strings.actionEdit, style = MaterialTheme.typography.labelSmall, color = BroadcastTextPrimary)
          }
        }
      }
    }
  }
}

@Composable
private fun NetworkSettingsSection(
  state: MubasherUiState,
  onUpdateNetworkPreferences: (DohProvider, String, Boolean, NetworkProxyMode, String, Int) -> Boolean,
  onUpdateFranceSourcePreferences: (FranceTntSourcePriority, Boolean) -> Unit,
  onSetChannelSourceOverride: (String, ChannelSourceOverride) -> Unit,
  onClearRememberedFranceLinks: () -> Unit,
  onClearHlsProxy: () -> Unit,
) {
  val strings = LocalAppStrings.current
  val prefs = state.networkPreferences
  var localProxyMode by remember(prefs.networkProxyMode) { mutableStateOf(prefs.networkProxyMode) }
  var localProxyHost by remember(prefs.networkProxyHost) { mutableStateOf(prefs.networkProxyHost) }
  var localProxyPort by remember(prefs.networkProxyPort, prefs.networkProxyMode) {
    mutableStateOf(
      if (prefs.networkProxyPort in 1..65535) prefs.networkProxyPort.toString()
      else prefs.networkProxyMode.defaultPort.toString()
    )
  }
  var proxyUrlText by remember(prefs.hlsProxyUrl) { mutableStateOf(prefs.hlsProxyUrl) }
  var proxyFranceOnly by remember(prefs.proxyFranceTntOnly) {
    mutableStateOf(prefs.proxyFranceTntOnly)
  }

  fun commitNetworkSettings(
    dohProvider: DohProvider = prefs.dohProvider,
    mode: NetworkProxyMode = localProxyMode,
    hostRaw: String = localProxyHost,
    portRaw: String = localProxyPort,
    hlsProxyRaw: String = proxyUrlText,
    frOnly: Boolean = proxyFranceOnly,
  ): Boolean {
    val (parsedHost, parsedPort) =
      NetworkRuntimeConfig.parseHostAndPort(hostRaw, portRaw, mode)
    localProxyHost = parsedHost
    localProxyPort = parsedPort.toString()
    return onUpdateNetworkPreferences(
      dohProvider,
      hlsProxyRaw,
      frOnly,
      mode,
      parsedHost,
      parsedPort,
    )
  }

  Text(
    text = strings.networkSectionTitle,
    style = MaterialTheme.typography.titleLarge,
    color = BroadcastTextPrimary,
    fontWeight = FontWeight.Bold,
  )
  Text(
    text = strings.networkSectionDesc,
    style = MaterialTheme.typography.bodyMedium,
    color = BroadcastTextSecondary,
  )

  HorizontalDivider(color = BroadcastBorder)

  // 1. Local Network Proxy Service (Every Proxy HTTP / SOCKS5)
  Text(
    text = strings.networkLocalProxyTitle,
    style = MaterialTheme.typography.titleMedium,
    color = BroadcastTextPrimary,
    fontWeight = FontWeight.Bold,
  )
  Text(
    text = strings.networkLocalProxyDesc,
    style = MaterialTheme.typography.labelSmall,
    color = BroadcastTextSecondary,
  )

  Row(
    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).focusGroup(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    listOf(
      NetworkProxyMode.NONE to strings.proxyModeOff,
      NetworkProxyMode.HTTP to strings.proxyModeHttp,
      NetworkProxyMode.SOCKS to strings.proxyModeSocks,
    ).forEach { (mode, label) ->
      val selected = localProxyMode == mode
      var chipFocused by remember { mutableStateOf(false) }
      Surface(
        onClick = {
          localProxyMode = mode
          if (mode != NetworkProxyMode.NONE &&
            (localProxyPort.isBlank() || localProxyPort == "8080" || localProxyPort == "1080")
          ) {
            localProxyPort = mode.defaultPort.toString()
          }
          if (mode == NetworkProxyMode.NONE) {
            commitNetworkSettings(mode = NetworkProxyMode.NONE)
          }
        },
        shape = RoundedCornerShape(12.dp),
        color =
          when {
            chipFocused -> Color(0xFF283246)
            selected -> Color(0xFF1D2636)
            else -> BroadcastSurfaceElevated
          },
        border =
          BorderStroke(
            width = if (chipFocused || selected) 1.5.dp else 1.dp,
            color =
              if (chipFocused) Color.White
              else if (selected) Color(0xFFD1D5DB)
              else BroadcastBorder,
          ),
        modifier =
          Modifier
            .minimumInteractiveComponentSize()
            .onFocusChanged { chipFocused = it.isFocused }
            .testTag("proxy_mode_${mode.key}"),
      ) {
        Text(
          text = label,
          style = MaterialTheme.typography.labelMedium,
          color = if (chipFocused || selected) Color.White else BroadcastTextPrimary,
          fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        )
      }
    }
  }

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalAlignment = Alignment.Top,
  ) {
    OutlinedTextField(
      value = localProxyHost,
      onValueChange = { localProxyHost = it },
      label = { Text(strings.networkLocalProxyHostLabel) },
      placeholder = { Text(strings.networkLocalProxyHostHint) },
      singleLine = true,
      keyboardOptions =
        KeyboardOptions(
          keyboardType = KeyboardType.Uri,
          imeAction = ImeAction.Next,
        ),
      colors = textFieldColors(),
      modifier = Modifier.weight(0.66f).testTag("local_proxy_host_input"),
    )

    OutlinedTextField(
      value = localProxyPort,
      onValueChange = { input ->
        localProxyPort = input.filter { it.isDigit() }.take(5)
      },
      label = { Text(strings.networkLocalProxyPortLabel) },
      placeholder = { Text(localProxyMode.defaultPort.toString()) },
      singleLine = true,
      keyboardOptions =
        KeyboardOptions(
          keyboardType = KeyboardType.Number,
          imeAction = ImeAction.Done,
        ),
      colors = textFieldColors(),
      modifier = Modifier.weight(0.34f).testTag("local_proxy_port_input"),
    )
  }

  SelectableOptionRow(
    title = strings.networkProxyFranceOnlyLabel,
    subtitle = strings.networkProxyFranceOnlyDesc,
    selected = proxyFranceOnly,
    onClick = {
      val nextValue = !proxyFranceOnly
      proxyFranceOnly = nextValue
      commitNetworkSettings(frOnly = nextValue)
    },
    testTag = "proxy_france_only_toggle",
  )

  Row(
    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).focusGroup(),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    SettingsTvActionButton(
      label = strings.actionSave,
      onClick = { commitNetworkSettings() },
      tone = SettingsButtonTone.PRIMARY,
      modifier = Modifier.testTag("save_network_settings_button"),
    )

    SettingsTvActionButton(
      label = strings.actionClearProxy,
      onClick = {
        localProxyMode = NetworkProxyMode.NONE
        localProxyHost = ""
        localProxyPort = NetworkProxyMode.NONE.defaultPort.toString()
        proxyUrlText = ""
        onClearHlsProxy()
      },
      tone = SettingsButtonTone.SECONDARY,
      modifier = Modifier.testTag("clear_hls_proxy_button"),
    )
  }

  HorizontalDivider(color = BroadcastBorder)

  FranceTntSourceSettingsBlock(
    selectedPriority = prefs.franceTntSourcePriority,
    rememberWorkingLinks = prefs.rememberWorkingFranceStreams,
    channelOverrides = prefs.franceChannelSourceOverrides,
    onUpdateFranceSourcePreferences = onUpdateFranceSourcePreferences,
    onSetChannelSourceOverride = onSetChannelSourceOverride,
    onClearRememberedFranceLinks = onClearRememberedFranceLinks,
    tagPrefix = "",
  )

  HorizontalDivider(color = BroadcastBorder)

  // 2. Encrypted DNS (DoH)
  Text(
    text = strings.networkDohTitle,
    style = MaterialTheme.typography.titleMedium,
    color = BroadcastTextPrimary,
    fontWeight = FontWeight.Bold,
  )
  Text(
    text = strings.networkDohDesc,
    style = MaterialTheme.typography.labelSmall,
    color = BroadcastTextSecondary,
  )

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    DohProvider.entries.forEach { provider ->
      val label =
        when (provider) {
          DohProvider.SYSTEM -> strings.dohSystemLabel
          DohProvider.DNS_SB -> strings.dohDnsSbLabel
          DohProvider.CLOUDFLARE -> strings.dohCloudflareLabel
          DohProvider.GOOGLE -> strings.dohGoogleLabel
          DohProvider.QUAD9 -> strings.dohQuad9Label
        }
      val endpointSub =
        if (provider.dohEndpointUrl.isNotBlank()) provider.dohEndpointUrl else null
      SelectableOptionRow(
        title = label,
        subtitle = endpointSub,
        selected = prefs.dohProvider == provider,
        onClick = { commitNetworkSettings(dohProvider = provider) },
        testTag = "doh_option_${provider.key}",
      )
    }
  }

  HorizontalDivider(color = BroadcastBorder)

  // 3. Optional Cloudflare Worker HLS Proxy URL
  Text(
    text = strings.networkHlsProxyTitle,
    style = MaterialTheme.typography.titleMedium,
    color = BroadcastTextPrimary,
    fontWeight = FontWeight.Bold,
  )
  Text(
    text = strings.networkHlsProxyDesc,
    style = MaterialTheme.typography.labelSmall,
    color = BroadcastTextSecondary,
  )

  OutlinedTextField(
    value = proxyUrlText,
    onValueChange = { proxyUrlText = it },
    placeholder = { Text(strings.networkHlsProxyHint) },
    singleLine = true,
    keyboardOptions =
      KeyboardOptions(
        keyboardType = KeyboardType.Uri,
        imeAction = ImeAction.Done,
      ),
    colors = textFieldColors(),
    modifier = Modifier.fillMaxWidth().testTag("hls_proxy_url_input"),
  )

  SettingsTvActionButton(
    label = strings.actionSave,
    onClick = { commitNetworkSettings() },
    tone = SettingsButtonTone.PRIMARY,
    modifier = Modifier.testTag("save_hls_proxy_button"),
  )
}

@Composable
private fun RemoteSettingsSection(
  state: MubasherUiState,
  onUpdateUpDownAction: (DpadUpDownAction) -> Unit,
  onUpdateOkAction: (OkButtonAction) -> Unit,
  onUpdateUiFocusSound: (Boolean) -> Unit,
) {
  val strings = LocalAppStrings.current
  val prefs = state.remotePreferences

  Text(
    text = strings.remoteUpDownLabel,
    style = MaterialTheme.typography.titleMedium,
    color = BroadcastTextPrimary,
    fontWeight = FontWeight.Bold,
  )
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SelectableOptionRow(
      title = strings.remoteUpDownPrevNext,
      selected = prefs.upDownAction == DpadUpDownAction.PREV_NEXT,
      onClick = { onUpdateUpDownAction(DpadUpDownAction.PREV_NEXT) },
      testTag = "remote_updown_prev_next",
    )
    SelectableOptionRow(
      title = strings.remoteUpDownNextPrev,
      selected = prefs.upDownAction == DpadUpDownAction.NEXT_PREV,
      onClick = { onUpdateUpDownAction(DpadUpDownAction.NEXT_PREV) },
      testTag = "remote_updown_next_prev",
    )
    SelectableOptionRow(
      title = strings.remoteUpDownChannelList,
      selected = prefs.upDownAction == DpadUpDownAction.OPEN_CHANNEL_LIST,
      onClick = { onUpdateUpDownAction(DpadUpDownAction.OPEN_CHANNEL_LIST) },
      testTag = "remote_updown_channel_list",
    )
  }

  HorizontalDivider(color = BroadcastBorder)

  Text(
    text = strings.remoteOkLabel,
    style = MaterialTheme.typography.titleMedium,
    color = BroadcastTextPrimary,
    fontWeight = FontWeight.Bold,
  )
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SelectableOptionRow(
      title = strings.remoteOkInfoBar,
      selected = prefs.okAction == OkButtonAction.SHOW_INFO_BAR,
      onClick = { onUpdateOkAction(OkButtonAction.SHOW_INFO_BAR) },
      testTag = "remote_ok_infobar",
    )
    SelectableOptionRow(
      title = strings.remoteOkChannelList,
      selected = prefs.okAction == OkButtonAction.OPEN_CHANNEL_LIST,
      onClick = { onUpdateOkAction(OkButtonAction.OPEN_CHANNEL_LIST) },
      testTag = "remote_ok_channel_list",
    )
  }

  HorizontalDivider(color = BroadcastBorder)

  SelectableOptionRow(
    title = strings.remoteFocusSoundTitle,
    subtitle = strings.remoteFocusSoundDesc,
    selected = prefs.uiFocusSoundEnabled,
    onClick = { onUpdateUiFocusSound(!prefs.uiFocusSoundEnabled) },
    testTag = "remote_focus_sound_toggle",
  )
}

@Composable
private fun PlayerSettingsSection(
  state: MubasherUiState,
  onUpdateOsdTimeout: (Int) -> Unit,
  onUpdateShowPlayerTopIcons: (Boolean) -> Unit,
) {
  val strings = LocalAppStrings.current
  val prefs = state.remotePreferences

  Text(
    text = strings.playerSettingsTitle,
    style = MaterialTheme.typography.titleLarge,
    color = BroadcastTextPrimary,
    fontWeight = FontWeight.Bold,
  )
  Text(
    text = strings.playerSettingsDesc,
    style = MaterialTheme.typography.bodyMedium,
    color = BroadcastTextSecondary,
  )

  HorizontalDivider(color = BroadcastBorder)

  Text(
    text = strings.remoteTimeoutLabel,
    style = MaterialTheme.typography.titleMedium,
    color = BroadcastTextPrimary,
    fontWeight = FontWeight.Bold,
  )
  Row(
    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    listOf(4, 7, 10, 15, 0).forEach { seconds ->
      val isSelected = prefs.osdTimeoutSeconds == seconds
      var isFocused by remember { mutableStateOf(false) }
      val label =
        if (seconds <= 0) strings.playerDurationAlways
        else "$seconds ${strings.secondsUnit}"
      Surface(
        onClick = { onUpdateOsdTimeout(seconds) },
        shape = RoundedCornerShape(12.dp),
        color =
          when {
            isFocused -> Color(0xFF283246)
            isSelected -> Color(0xFF1D2636)
            else -> BroadcastSurfaceElevated
          },
        border =
          BorderStroke(
            width = if (isFocused || isSelected) 1.5.dp else 1.dp,
            color = if (isFocused) Color.White else if (isSelected) BroadcastEmerald else BroadcastBorder,
          ),
        modifier =
          Modifier
            .minimumInteractiveComponentSize()
            .onFocusChanged { isFocused = it.isFocused }
            .testTag("timeout_${seconds}s"),
      ) {
        Text(
          text = label,
          style = MaterialTheme.typography.labelMedium,
          color = Color.White,
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
      }
    }
  }

  HorizontalDivider(color = BroadcastBorder)

  SelectableOptionRow(
    title = strings.playerTopIconsTitle,
    subtitle = strings.playerTopIconsDesc,
    selected = prefs.showPlayerTopIcons,
    onClick = { onUpdateShowPlayerTopIcons(!prefs.showPlayerTopIcons) },
    testTag = "player_top_icons_toggle",
  )
}

@Composable
private fun DiagnosticsSettingsSection(
  state: MubasherUiState,
  onRefreshPlaylist: () -> Unit,
  onOpenDebugLog: () -> Unit,
  onCheckForUpdates: () -> Unit,
  onDownloadAndInstallUpdate: (AppUpdateInfo) -> Unit,
  onRetryInstallPendingApk: () -> Unit,
  onUninstallCurrentApp: () -> Unit,
  onOpenUpdateUrl: (String) -> Unit,
  onNavigateToSidebar: (() -> Unit)? = null,
) {
  val strings = LocalAppStrings.current

  Text(
    text = strings.diagnosticsTitle,
    style = MaterialTheme.typography.titleLarge,
    color = BroadcastTextPrimary,
    fontWeight = FontWeight.Bold,
  )
  Text(
    text = strings.diagnosticsDesc,
    style = MaterialTheme.typography.bodyMedium,
    color = BroadcastTextSecondary,
  )

  Row(
    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    SettingsTvActionButton(
      label = strings.refreshNowButton,
      onClick = onRefreshPlaylist,
      iconVector = Icons.Rounded.Refresh,
      tone = SettingsButtonTone.PRIMARY,
      modifier = Modifier.testTag("diagnostics_refresh_button"),
    )

    SettingsTvActionButton(
      label = strings.openDebugConsoleButton,
      onClick = onOpenDebugLog,
      iconPainter = painterResource(R.drawable.ic_bug_report),
      tone = SettingsButtonTone.SECONDARY,
      modifier = Modifier.testTag("diagnostics_console_button"),
    )
  }

  HorizontalDivider(color = BroadcastBorder)

  InAppUpdateCard(
    updateState = state.appUpdateState,
    onCheckForUpdates = onCheckForUpdates,
    onDownloadAndInstall = onDownloadAndInstallUpdate,
    onRetryInstallPendingApk = onRetryInstallPendingApk,
    onUninstallCurrentApp = onUninstallCurrentApp,
    onOpenUpdateUrl = onOpenUpdateUrl,
    onNavigateToSidebar = onNavigateToSidebar,
  )
}

@Composable
private fun EditChannelLinkDialog(
  channel: Channel,
  onSave: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val strings = LocalAppStrings.current
  val language = LocalAppLanguage.current
  var urlText by remember(channel.id) { mutableStateOf(channel.streamUrl) }

  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .background(Color.Black.copy(alpha = 0.7f))
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          onClick = onDismiss,
        )
        .padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .widthIn(max = 520.dp)
          .clip(RoundedCornerShape(20.dp))
          .background(Color(0xF70B101C))
          .border(1.5.dp, Brush.linearGradient(listOf(BroadcastCrimson, BroadcastOrange)), RoundedCornerShape(20.dp))
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = {},
          )
          .padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = "${strings.editChannelUrlDialogTitle}: ${channel.displayName(language)}",
        style = MaterialTheme.typography.titleMedium,
        color = BroadcastTextPrimary,
        fontWeight = FontWeight.Bold,
      )
      OutlinedTextField(
        value = urlText,
        onValueChange = { urlText = it },
        placeholder = { Text(strings.streamUrlHint) },
        singleLine = true,
        colors = textFieldColors(),
        modifier = Modifier.fillMaxWidth().testTag("edit_channel_url_input"),
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
      ) {
        SettingsTvActionButton(
          label = strings.actionCancel,
          onClick = onDismiss,
          tone = SettingsButtonTone.SECONDARY,
        )
        SettingsTvActionButton(
          label = strings.actionSave,
          onClick = { onSave(urlText) },
          tone = SettingsButtonTone.PRIMARY,
          modifier = Modifier.testTag("save_channel_url_button"),
        )
      }
    }
  }
}

@Composable
private fun SettingsSidebarItem(
  label: String,
  iconPainter: Painter,
  selected: Boolean,
  focusRequester: FocusRequester? = null,
  onClick: () -> Unit,
  testTag: String,
) {
  var isFocused by remember { mutableStateOf(false) }

  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(14.dp),
    color =
      when {
        isFocused -> Color(0xFF283246)
        selected -> Color(0xFF1D2636)
        else -> BroadcastSurfaceElevated.copy(alpha = 0.72f)
      },
    border =
      BorderStroke(
        width = if (isFocused) 2.dp else if (selected) 1.5.dp else 1.dp,
        color = if (isFocused) Color.White else if (selected) Color(0xFFD1D5DB) else BroadcastBorder,
      ),
    modifier =
      Modifier
        .fillMaxWidth()
        .minimumInteractiveComponentSize()
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .onFocusChanged { isFocused = it.isFocused }
        .testTag(testTag),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        painter = iconPainter,
        contentDescription = null,
        tint = if (isFocused || selected) Color.White else BroadcastTextSecondary,
        modifier = Modifier.size(20.dp),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.titleMedium,
        color = Color.White,
        fontWeight = if (selected || isFocused) FontWeight.Bold else FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun SettingsTabChip(
  label: String,
  iconPainter: Painter,
  selected: Boolean,
  focusRequester: FocusRequester? = null,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var isFocused by remember { mutableStateOf(false) }
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(12.dp),
    color =
      when {
        isFocused -> Color(0xFF283246)
        selected -> Color(0xFF1D2636)
        else -> BroadcastSurfaceElevated
      },
    border =
      BorderStroke(
        width = if (isFocused) 2.dp else if (selected) 1.5.dp else 1.dp,
        color = if (isFocused) Color.White else if (selected) Color(0xFFD1D5DB) else BroadcastBorder,
      ),
    modifier =
      modifier
        .minimumInteractiveComponentSize()
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .onFocusChanged { isFocused = it.isFocused },
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(painter = iconPainter, contentDescription = null, tint = if (selected || isFocused) Color.White else BroadcastTextSecondary, modifier = Modifier.size(18.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = Color.White,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun SelectableOptionRow(
  title: String,
  subtitle: String? = null,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String,
) {
  var isFocused by remember { mutableStateOf(false) }

  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(14.dp),
    color =
      when {
        isFocused -> Color(0xFF283246)
        selected -> Color(0xFF1D2636)
        else -> BroadcastSurfaceElevated.copy(alpha = 0.72f)
      },
    border =
      BorderStroke(
        width = if (isFocused) 2.dp else if (selected) 1.5.dp else 1.dp,
        color = if (isFocused) Color.White else if (selected) Color(0xFFD1D5DB) else BroadcastBorder,
      ),
    modifier =
      Modifier
        .fillMaxWidth()
        .minimumInteractiveComponentSize()
        .onFocusChanged { isFocused = it.isFocused }
        .testTag(testTag),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.bodyLarge,
          color = Color.White,
          fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
        if (!subtitle.isNullOrBlank()) {
          Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = BroadcastTextSecondary,
          )
        }
      }
      if (selected) {
        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = BroadcastEmerald, modifier = Modifier.size(20.dp))
      }
    }
  }
}



@Composable
private fun textFieldColors() =
  OutlinedTextFieldDefaults.colors(
    focusedTextColor = BroadcastTextPrimary,
    unfocusedTextColor = BroadcastTextPrimary,
    focusedBorderColor = BroadcastOrange,
    unfocusedBorderColor = BroadcastBorder,
    focusedContainerColor = BroadcastSurface,
    unfocusedContainerColor = BroadcastSurface,
    cursorColor = BroadcastOrange,
  )
