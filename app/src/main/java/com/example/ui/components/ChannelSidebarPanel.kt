package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.config.AppConstants
import com.example.data.PlaylistRepository
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalAppStrings
import com.example.model.AppThemeMode
import com.example.model.Channel
import com.example.model.EpgProgram
import com.example.model.EpgTimeFormatter
import com.example.model.PlaylistSource
import com.example.model.RecordingItem
import com.example.ui.CategoryKeys
import com.example.ui.MubasherUiState
import com.example.ui.theme.BroadcastAmber
import com.example.ui.theme.BroadcastBorder
import com.example.ui.theme.BroadcastCardFocused
import com.example.ui.theme.BroadcastCrimson
import com.example.ui.theme.BroadcastEmerald
import com.example.ui.theme.BroadcastLiveDot
import com.example.ui.theme.BroadcastOrange
import com.example.ui.theme.BroadcastSurface
import com.example.ui.theme.BroadcastSurfaceElevated
import com.example.ui.theme.BroadcastSurfaceGlass
import com.example.ui.theme.BroadcastTextPrimary
import com.example.ui.theme.BroadcastTextSecondary
import com.example.ui.theme.LocalAppThemeMode
import com.example.ui.theme.ReceiverBadgeBg
import com.example.ui.theme.ReceiverBadgeBorder
import com.example.ui.theme.ReceiverBorderBlue
import com.example.ui.theme.ReceiverHeaderEnd
import com.example.ui.theme.ReceiverHeaderStart
import com.example.ui.theme.ReceiverPanelBottom
import com.example.ui.theme.ReceiverPanelTop
import com.example.ui.theme.ReceiverRowBg
import com.example.ui.theme.ReceiverRowFocusBorder
import com.example.ui.theme.ReceiverRowFocusEnd
import com.example.ui.theme.ReceiverRowFocusStart
import com.example.ui.theme.ReceiverTextSecondary
import com.example.util.UiSoundEffects
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ChannelSidebarPanel(
  visible: Boolean,
  drawerVisible: Boolean,
  state: MubasherUiState,
  listState: LazyListState,
  activeChannelFocusRequester: FocusRequester,
  drawerFocusRequester: FocusRequester,
  programTitleProvider: (Channel) -> String,
  timeshiftProgramsProvider: (Channel) -> List<EpgProgram> = { emptyList() },
  onSelectChannelId: (String) -> Unit,
  onPlayTimeshiftProgram: (Channel, EpgProgram) -> Unit = { _, _ -> },
  onPlayRecording: (RecordingItem) -> Unit = {},
  onDeleteRecording: (String) -> Unit = {},
  onSecondDpadLeft: () -> Unit,
  onStepBackToChannels: () -> Unit,
  onCloseSidebar: () -> Unit,
  onSelectPlaylist: (String) -> Unit,
  onSelectCategory: (String) -> Unit,
  onOpenSettings: () -> Unit,
  onUserInteraction: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!visible) return

  val strings = LocalAppStrings.current
  val language = LocalAppLanguage.current
  val displayedChannels = state.sidebarChannels

  BoxWithConstraints(modifier = modifier.fillMaxHeight()) {
    val isCompactPhone = maxWidth < 600.dp

    // Anchor physically on the LEFT side of the screen regardless of RTL/LTR locale,
    // while preserving the user's selected language LayoutDirection inside rows/cards.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
      if (isCompactPhone) {
        // On compact phones, toggle cleanly between Drawer and Channel List instead of overflowing side-by-side
        val compactPanelWidth = (maxWidth * 0.86f).coerceIn(260.dp, 360.dp)
        CompositionLocalProvider(LocalLayoutDirection provides language.layoutDirection) {
          if (drawerVisible) {
            PlaylistCategoryDrawer(
              playlists = state.playlistSources,
              activePlaylistId = state.activePlaylistId,
              categories = state.availableCategories,
              selectedCategory = state.selectedCategory,
              drawerFocusRequester = drawerFocusRequester,
              channelListFocusRequester = activeChannelFocusRequester,
              showCompactBackButton = true,
              onSelectPlaylist = onSelectPlaylist,
              onSelectCategory = onSelectCategory,
              onStepBackToChannels = onStepBackToChannels,
              onOpenSettings = onOpenSettings,
              onUserInteraction = onUserInteraction,
              modifier = Modifier.widthIn(min = compactPanelWidth, max = compactPanelWidth),
            )
          } else {
            ChannelListColumn(
              displayedChannels = displayedChannels,
              state = state,
              listState = listState,
              activeChannelFocusRequester = activeChannelFocusRequester,
              programTitleProvider = programTitleProvider,
              timeshiftProgramsProvider = timeshiftProgramsProvider,
              showCompactHeader = true,
              onSelectChannelId = onSelectChannelId,
              onPlayTimeshiftProgram = onPlayTimeshiftProgram,
              onPlayRecording = onPlayRecording,
              onDeleteRecording = onDeleteRecording,
              onSecondDpadLeft = onSecondDpadLeft,
              onCloseSidebar = onCloseSidebar,
              onSelectCategory = onSelectCategory,
              onOpenSettings = onOpenSettings,
              onUserInteraction = onUserInteraction,
              modifier = Modifier.widthIn(min = compactPanelWidth, max = compactPanelWidth),
            )
          }
        }
      } else {
        Row(
          modifier = Modifier.fillMaxHeight(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          // Secondary Playlist & Category Drawer (slides in behind/beside channel list on 2nd DPAD_LEFT)
          AnimatedVisibility(
            visible = drawerVisible,
            enter = slideInHorizontally(tween(110), initialOffsetX = { -it }) + fadeIn(tween(110)),
            exit = slideOutHorizontally(tween(90), targetOffsetX = { -it }) + fadeOut(tween(90)),
            modifier = Modifier.fillMaxHeight(),
          ) {
            CompositionLocalProvider(LocalLayoutDirection provides language.layoutDirection) {
              PlaylistCategoryDrawer(
                playlists = state.playlistSources,
                activePlaylistId = state.activePlaylistId,
                categories = state.availableCategories,
                selectedCategory = state.selectedCategory,
                drawerFocusRequester = drawerFocusRequester,
                channelListFocusRequester = activeChannelFocusRequester,
                showCompactBackButton = false,
                onSelectPlaylist = onSelectPlaylist,
                onSelectCategory = onSelectCategory,
                onStepBackToChannels = onStepBackToChannels,
                onOpenSettings = onOpenSettings,
                onUserInteraction = onUserInteraction,
              )
            }
          }

          // Clean Primary Vertical Channel List (1st DPAD_LEFT)
          CompositionLocalProvider(LocalLayoutDirection provides language.layoutDirection) {
            ChannelListColumn(
              displayedChannels = displayedChannels,
              state = state,
              listState = listState,
              activeChannelFocusRequester = activeChannelFocusRequester,
              programTitleProvider = programTitleProvider,
              timeshiftProgramsProvider = timeshiftProgramsProvider,
              showCompactHeader = false,
              onSelectChannelId = onSelectChannelId,
              onPlayTimeshiftProgram = onPlayTimeshiftProgram,
              onPlayRecording = onPlayRecording,
              onDeleteRecording = onDeleteRecording,
              onSecondDpadLeft = onSecondDpadLeft,
              onCloseSidebar = onCloseSidebar,
              onSelectCategory = onSelectCategory,
              onOpenSettings = onOpenSettings,
              onUserInteraction = onUserInteraction,
              modifier = Modifier.widthIn(min = 280.dp, max = 340.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ChannelListColumn(
  displayedChannels: List<Channel>,
  state: MubasherUiState,
  listState: LazyListState,
  activeChannelFocusRequester: FocusRequester,
  programTitleProvider: (Channel) -> String,
  timeshiftProgramsProvider: (Channel) -> List<EpgProgram>,
  showCompactHeader: Boolean,
  onSelectChannelId: (String) -> Unit,
  onPlayTimeshiftProgram: (Channel, EpgProgram) -> Unit,
  onPlayRecording: (RecordingItem) -> Unit,
  onDeleteRecording: (String) -> Unit,
  onSecondDpadLeft: () -> Unit,
  onCloseSidebar: () -> Unit,
  onSelectCategory: (String) -> Unit,
  onOpenSettings: () -> Unit,
  onUserInteraction: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAppStrings.current
  val language = LocalAppLanguage.current
  val isReceiverTheme = LocalAppThemeMode.current == AppThemeMode.RECEIVER
  var timeshiftPickerChannel by remember { mutableStateOf<Channel?>(null) }
  var timeshiftReturnChannelId by remember { mutableStateOf<String?>(null) }
  var prevTimeshiftPickerChannel by remember { mutableStateOf<Channel?>(null) }
  val channelRowFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }

  LaunchedEffect(state.selectedCategory, state.isPlaylistDrawerVisible) {
    timeshiftPickerChannel = null
  }

  LaunchedEffect(timeshiftPickerChannel, state.isSidebarVisible, state.isPlaylistDrawerVisible) {
    val wasOpen = prevTimeshiftPickerChannel != null
    prevTimeshiftPickerChannel = timeshiftPickerChannel
    if (wasOpen &&
      timeshiftPickerChannel == null &&
      state.isSidebarVisible &&
      !state.isPlaylistDrawerVisible
    ) {
      withFrameNanos { }
      delay(16L)
      val target =
        timeshiftReturnChannelId?.let { channelRowFocusRequesters[it] } ?: activeChannelFocusRequester
      runCatching { target.requestFocus() }
    }
  }

  BackHandler(enabled = timeshiftPickerChannel != null) {
    onUserInteraction()
    timeshiftPickerChannel = null
  }

  val panelBackgroundModifier =
    if (isReceiverTheme) {
      Modifier
        .background(Brush.verticalGradient(listOf(ReceiverPanelTop, ReceiverPanelBottom)))
        .border(1.5.dp, ReceiverBorderBlue)
    } else {
      Modifier
        .background(BroadcastSurfaceGlass)
        .border(1.dp, BroadcastBorder)
    }

  Column(
    modifier =
      modifier
        .fillMaxHeight()
        .then(panelBackgroundModifier)
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(horizontal = 10.dp, vertical = 12.dp)
        .focusGroup()
        .testTag("channel_sidebar_panel"),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    if (isReceiverTheme && !showCompactHeader) {
      val headerTitle = categoryLabel(state.selectedCategory, strings)
      Box(
        modifier =
          Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Brush.horizontalGradient(listOf(ReceiverHeaderStart, ReceiverHeaderEnd)))
            .border(1.dp, ReceiverRowFocusBorder.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
            .clickable {
              onUserInteraction()
              onSecondDpadLeft()
            }
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("receiver_category_header_banner"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Icon(
            imageVector = Icons.Rounded.KeyboardArrowLeft,
            contentDescription = strings.categoriesHeader,
            tint = Color.White,
            modifier = Modifier.size(20.dp),
          )
          Text(
            text = headerTitle,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
          )
          Icon(
            imageVector = Icons.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(20.dp),
          )
        }
      }
    }

    if (showCompactHeader) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Surface(
          onClick = {
            onUserInteraction()
            onSecondDpadLeft()
          },
          shape = RoundedCornerShape(10.dp),
          color = if (isReceiverTheme) ReceiverHeaderStart else BroadcastSurfaceElevated,
          border = BorderStroke(1.dp, if (isReceiverTheme) ReceiverRowFocusBorder else BroadcastBorder),
          modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("mobile_open_drawer_button"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Menu,
              contentDescription = strings.categoriesHeader,
              tint = Color.White,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = categoryLabel(state.selectedCategory, strings),
              style = MaterialTheme.typography.labelMedium,
              color = Color.White,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        Surface(
          onClick = {
            onUserInteraction()
            onOpenSettings()
          },
          shape = RoundedCornerShape(10.dp),
          color = if (isReceiverTheme) ReceiverBadgeBg else BroadcastSurfaceElevated,
          border = BorderStroke(1.dp, if (isReceiverTheme) ReceiverBorderBlue else BroadcastBorder),
          modifier = Modifier.minimumInteractiveComponentSize().size(44.dp).testTag("sidebar_settings_button"),
        ) {
          Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
              imageVector = Icons.Rounded.Settings,
              contentDescription = strings.actionSettings,
              tint = Color.White,
              modifier = Modifier.size(19.dp),
            )
          }
        }

        Surface(
          onClick = onCloseSidebar,
          shape = RoundedCornerShape(10.dp),
          color = if (isReceiverTheme) ReceiverBadgeBg else BroadcastSurfaceElevated,
          border = BorderStroke(1.dp, if (isReceiverTheme) ReceiverBorderBlue else BroadcastBorder),
          modifier = Modifier.minimumInteractiveComponentSize().size(44.dp).testTag("sidebar_close_button"),
        ) {
          Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = strings.actionClose,
              tint = Color.White,
              modifier = Modifier.size(19.dp),
            )
          }
        }
      }

      // Quick one-tap category chips on mobile touch screens
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        state.availableCategories.forEach { category ->
          val isVavooGroup =
            category == CategoryKeys.VAVOO &&
              (state.selectedCategory == CategoryKeys.VAVOO ||
                PlaylistRepository.VavooSubCategory.fromKey(state.selectedCategory) != null)
          val isSelected = category == state.selectedCategory || isVavooGroup
          Surface(
            onClick = {
              onUserInteraction()
              onSelectCategory(category)
            },
            shape = RoundedCornerShape(50),
            color =
              when {
                isReceiverTheme && isSelected -> ReceiverRowFocusStart
                isReceiverTheme -> ReceiverBadgeBg
                isSelected -> Color.White
                else -> BroadcastSurfaceElevated
              },
            border =
              BorderStroke(
                1.dp,
                when {
                  isReceiverTheme && isSelected -> ReceiverRowFocusBorder
                  isReceiverTheme -> ReceiverBorderBlue
                  isSelected -> Color.White
                  else -> BroadcastBorder
                },
              ),
            modifier = Modifier.minimumInteractiveComponentSize().testTag("mobile_chip_$category"),
          ) {
            Text(
              text = categoryLabel(category, strings),
              style = MaterialTheme.typography.labelSmall,
              color = if (isSelected && !isReceiverTheme) Color(0xFF090A0D) else Color.White,
              fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
              maxLines = 1,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
          }
        }
      }

      val isVavooActive =
        state.selectedCategory == CategoryKeys.VAVOO ||
          PlaylistRepository.VavooSubCategory.fromKey(state.selectedCategory) != null
      if (isVavooActive) {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          PlaylistRepository.VavooSubCategory.entries.forEach { sub ->
            val subSelected = state.selectedCategory == sub.categoryKey
            Surface(
              onClick = {
                onUserInteraction()
                onSelectCategory(sub.categoryKey)
              },
              shape = RoundedCornerShape(50),
              color =
                when {
                  isReceiverTheme && subSelected -> ReceiverRowFocusStart
                  isReceiverTheme -> ReceiverBadgeBg.copy(alpha = 0.85f)
                  subSelected -> Color.White
                  else -> BroadcastSurfaceElevated
                },
              border =
                BorderStroke(
                  1.dp,
                  if (subSelected) Color.White else if (isReceiverTheme) ReceiverBorderBlue else BroadcastBorder,
                ),
              modifier = Modifier.minimumInteractiveComponentSize().testTag("mobile_chip_${sub.categoryKey}"),
            ) {
              Text(
                text = categoryLabel(sub.categoryKey, strings),
                style = MaterialTheme.typography.labelSmall,
                color = if (subSelected && !isReceiverTheme) Color(0xFF090A0D) else Color.White,
                fontWeight = if (subSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              )
            }
          }
        }
      }
    }

    if (state.selectedCategory == CategoryKeys.RECORDINGS) {
      RecordingsSidebarContent(
        state = state,
        activeChannelFocusRequester = activeChannelFocusRequester,
        onPlayRecording = onPlayRecording,
        onDeleteRecording = onDeleteRecording,
        onSelectCategory = onSelectCategory,
        onSecondDpadLeft = onSecondDpadLeft,
        onCloseSidebar = onCloseSidebar,
        onUserInteraction = onUserInteraction,
        modifier = Modifier.fillMaxWidth().weight(1f),
      )
      return@Column
    }

    val pickerChannel = timeshiftPickerChannel
    if (pickerChannel != null) {
      TimeshiftProgramsPickerContent(
        channel = pickerChannel,
        programs = timeshiftProgramsProvider(pickerChannel),
        state = state,
        onBack = {
          onUserInteraction()
          timeshiftPickerChannel = null
        },
        onPlayProgram = { prog ->
          onUserInteraction()
          timeshiftPickerChannel = null
          onPlayTimeshiftProgram(pickerChannel, prog)
        },
        onUserInteraction = onUserInteraction,
        modifier = Modifier.fillMaxWidth().weight(1f),
      )
      return@Column
    }

    val activeId = state.currentChannel?.id
    val hasActiveInList =
      remember(displayedChannels, activeId) {
        activeId != null && displayedChannels.any { it.id == activeId }
      }
    val firstChannelFocusRequester = remember { FocusRequester() }
    val lastChannelFocusRequester = remember { FocusRequester() }
    val wrapScope = rememberCoroutineScope()

    if (displayedChannels.isEmpty()) {
      Column(
        modifier = Modifier.fillMaxWidth().weight(1f).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
      ) {
        Text(
          text = categoryLabel(state.selectedCategory, strings),
          style = MaterialTheme.typography.titleMedium,
          color = BroadcastTextPrimary,
          fontWeight = FontWeight.Bold,
        )
        SidebarActionChipButton(
          label = strings.allChannelsCategory,
          focusRequester = activeChannelFocusRequester,
          onClick = {
            onUserInteraction()
            onSelectCategory(CategoryKeys.ALL)
          },
          onLeft = {
            onUserInteraction()
            onSecondDpadLeft()
          },
          onRight = onCloseSidebar,
          testTag = "empty_category_all_channels_button",
        )
        SidebarActionChipButton(
          label = strings.categoriesHeader,
          focusRequester = null,
          onClick = {
            onUserInteraction()
            onSecondDpadLeft()
          },
          onLeft = {
            onUserInteraction()
            onSecondDpadLeft()
          },
          onRight = onCloseSidebar,
          testTag = "empty_category_drawer_button",
        )
      }
    } else {
      val channelContext = LocalContext.current
      val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
      @OptIn(ExperimentalFoundationApi::class)
      CompositionLocalProvider(LocalBringIntoViewSpec provides EdgeOnlyBringIntoViewSpec) {
        LazyColumn(
          state = listState,
          contentPadding = PaddingValues(vertical = 4.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
          itemsIndexed(
            items = displayedChannels,
            key = { _, ch -> ch.id },
            contentType = { _, _ -> "channel_row" },
          ) { index, channel ->
            val isSelected = channel.id == activeId
            val isAnchor = if (hasActiveInList) isSelected else index == 0
            val isFirst = index == 0
            val isLast = index == displayedChannels.lastIndex
            val effectiveTimeshiftMs =
              if (isSelected &&
                state.playbackProgress.dvrWindowMs >= AppConstants.MIN_TIMESHIFT_WINDOW_MS
              ) {
                state.playbackProgress.dvrWindowMs
              } else {
                state.channelTimeshiftWindowsMs[channel.id] ?: 0L
              }
            val hasTimeshift = effectiveTimeshiftMs >= AppConstants.MIN_TIMESHIFT_WINDOW_MS
            val rowFocusRequester = remember(channel.id) {
              channelRowFocusRequesters.getOrPut(channel.id) { FocusRequester() }
            }

            val wrapUpAction: (() -> Unit)? =
              if (isFirst && displayedChannels.size > 1) {
                {
                  wrapScope.launch {
                    listState.scrollToItem(displayedChannels.lastIndex)
                    withFrameNanos { }
                    runCatching { lastChannelFocusRequester.requestFocus() }
                  }
                }
              } else {
                null
              }
            val wrapDownAction: (() -> Unit)? =
              if (isLast && displayedChannels.size > 1) {
                {
                  wrapScope.launch {
                    listState.scrollToItem(0)
                    withFrameNanos { }
                    runCatching { firstChannelFocusRequester.requestFocus() }
                  }
                }
              } else {
                null
              }
            val ensureVisibleAction: (() -> Unit)? =
              if (!isFirst) {
                {
                  wrapScope.launch {
                    val prevIdx = (index - 1).coerceAtLeast(0)
                    val layout = listState.layoutInfo
                    val prevVisible = layout.visibleItemsInfo.firstOrNull { it.index == prevIdx }
                    if (prevVisible == null || prevVisible.offset < 0) {
                      listState.scrollToItem(prevIdx)
                    }
                  }
                }
              } else {
                null
              }

            val timeshiftDesc =
              if (hasTimeshift) strings.sidebarTimeshiftOpenDesc(channel.displayName(language)) else null
            val openTimeshiftAction: (() -> Unit)? =
              if (hasTimeshift) {
                {
                  onUserInteraction()
                  timeshiftReturnChannelId = channel.id
                  timeshiftPickerChannel = channel
                }
              } else {
                null
              }

            CleanNexTvChannelRow(
              channelId = channel.id,
              channelNumber = channel.number,
              channelName = channel.displayName(language),
              logoUrl = channel.logoUrl,
              programTitle = programTitleProvider(channel),
              isSelected = isSelected,
              hasTimeshift = hasTimeshift,
              timeshiftIconDesc = timeshiftDesc,
              focusRequester = if (isAnchor) activeChannelFocusRequester else null,
              firstFocusRequester = if (isFirst) firstChannelFocusRequester else null,
              lastFocusRequester = if (isLast) lastChannelFocusRequester else null,
              extraFocusRequester = rowFocusRequester,
              onWrapUpToLast = wrapUpAction,
              onWrapDownToFirst = wrapDownAction,
              onEnsureVisibleOnUp = ensureVisibleAction,
              onClick = {
                onUserInteraction()
                onSelectChannelId(channel.id)
              },
              onOpenTimeshift = openTimeshiftAction,
              onSecondLeft = {
                onUserInteraction()
                onSecondDpadLeft()
              },
              onCloseRight =
                if (openTimeshiftAction != null) {
                  openTimeshiftAction
                } else {
                  onCloseSidebar
                },
              onFocused = {
                UiSoundEffects.playFocusTick(channelContext)
                onUserInteraction()
              },
              testTag = "sidebar_channel_${channel.id}",
            )
          }
        }
      }
    }
  }
}

@Composable
private fun TimeshiftProgramsPickerContent(
  channel: Channel,
  programs: List<EpgProgram>,
  state: MubasherUiState,
  onBack: () -> Unit,
  onPlayProgram: (EpgProgram) -> Unit,
  onUserInteraction: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAppStrings.current
  val language = LocalAppLanguage.current
  val context = LocalContext.current
  val backFocusRequester = remember { FocusRequester() }
  val firstProgramFocusRequester = remember { FocusRequester() }

  LaunchedEffect(channel.id, programs.size) {
    delay(24L)
    if (programs.isNotEmpty()) {
      runCatching { firstProgramFocusRequester.requestFocus() }
    } else {
      runCatching { backFocusRequester.requestFocus() }
    }
  }

  Column(
    modifier = modifier.testTag("sidebar_timeshift_picker_${channel.id}"),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    var backFocused by remember { mutableStateOf(false) }
    Surface(
      onClick = onBack,
      shape = RoundedCornerShape(10.dp),
      color = if (backFocused) BroadcastCardFocused else BroadcastSurfaceElevated,
      border = BorderStroke(if (backFocused) 2.dp else 1.dp, if (backFocused) Color.White else BroadcastAmber.copy(alpha = 0.65f)),
      modifier =
        Modifier
          .fillMaxWidth()
          .minimumInteractiveComponentSize()
          .focusRequester(backFocusRequester)
          .onFocusChanged {
            backFocused = it.isFocused
            if (it.isFocused) {
              UiSoundEffects.playFocusTick(context)
              onUserInteraction()
            }
          }
          .onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown &&
              (event.key == Key.Back || event.key == Key.Escape || event.key == Key.DirectionLeft)
            ) {
              onBack()
              true
            } else {
              false
            }
          }
          .testTag("timeshift_picker_back_button"),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          painter = painterResource(R.drawable.ic_schedule),
          contentDescription = null,
          tint = BroadcastAmber,
          modifier = Modifier.size(18.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = channel.displayName(language),
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = strings.sidebarTimeshiftProgramsTitle,
            style = MaterialTheme.typography.labelSmall,
            color = BroadcastAmber,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Icon(
          imageVector = Icons.Rounded.Close,
          contentDescription = strings.actionClose,
          tint = Color.White,
          modifier = Modifier.size(18.dp),
        )
      }
    }

    if (programs.isEmpty()) {
      Box(
        modifier = Modifier.fillMaxWidth().weight(1f).padding(16.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = strings.sidebarTimeshiftEmpty,
          style = MaterialTheme.typography.bodyMedium,
          color = BroadcastTextSecondary,
          modifier = Modifier.testTag("timeshift_picker_empty_text"),
        )
      }
      return
    }

    @OptIn(ExperimentalFoundationApi::class)
    CompositionLocalProvider(LocalBringIntoViewSpec provides EdgeOnlyBringIntoViewSpec) {
      LazyColumn(
        contentPadding = PaddingValues(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth().weight(1f),
      ) {
        itemsIndexed(
          items = programs,
          key = { _, prog -> "${prog.startMillis}_${prog.title}" },
        ) { idx, prog ->
          var itemFocused by remember { mutableStateOf(false) }
          val timeRange =
            EpgTimeFormatter.formatTimeRange(prog.startMillis, prog.endMillis, state.epgTimeZoneMode)
          Surface(
            onClick = { onPlayProgram(prog) },
            shape = RoundedCornerShape(10.dp),
            color =
              if (itemFocused) BroadcastCardFocused
              else BroadcastSurfaceElevated.copy(alpha = 0.72f),
            border =
              BorderStroke(
                width = if (itemFocused) 2.dp else 1.dp,
                color = if (itemFocused) Color.White else BroadcastBorder,
              ),
            modifier =
              Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .then(if (idx == 0) Modifier.focusRequester(firstProgramFocusRequester) else Modifier)
                .onFocusChanged {
                  itemFocused = it.isFocused
                  if (it.isFocused) {
                    UiSoundEffects.playFocusTick(context)
                    onUserInteraction()
                  }
                }
                .onPreviewKeyEvent { event ->
                  if (event.type == KeyEventType.KeyDown &&
                    (event.key == Key.Back || event.key == Key.Escape || event.key == Key.DirectionLeft)
                  ) {
                    onBack()
                    true
                  } else {
                    false
                  }
                }
                .testTag("timeshift_program_item_${prog.startMillis}"),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = if (itemFocused) Color.White else BroadcastAmber,
                modifier = Modifier.size(18.dp),
              )
              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                Text(
                  text = timeRange,
                  style = MaterialTheme.typography.labelSmall,
                  color = BroadcastAmber,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                )
                Text(
                  text = prog.title,
                  style = MaterialTheme.typography.bodyMedium,
                  color = Color.White,
                  fontWeight = FontWeight.SemiBold,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                if (prog.description.isNotBlank()) {
                  Text(
                    text = prog.description,
                    style = MaterialTheme.typography.labelSmall,
                    color = BroadcastTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SidebarActionChipButton(
  label: String,
  focusRequester: FocusRequester?,
  onClick: () -> Unit,
  onLeft: () -> Unit,
  onRight: () -> Unit,
  testTag: String,
  highlighted: Boolean = false,
) {
  var isFocused by remember { mutableStateOf(false) }
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color =
      when {
        isFocused -> BroadcastCardFocused
        highlighted -> BroadcastCrimson.copy(alpha = 0.24f)
        else -> BroadcastSurfaceElevated
      },
    border =
      BorderStroke(
        width = if (isFocused) 2.dp else 1.dp,
        color = if (isFocused) Color.White else if (highlighted) BroadcastCrimson else BroadcastBorder,
      ),
    modifier =
      Modifier
        .fillMaxWidth()
        .minimumInteractiveComponentSize()
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .onFocusChanged { isFocused = it.isFocused }
        .onPreviewKeyEvent { event ->
          if (event.type == KeyEventType.KeyDown) {
            when (event.key) {
              Key.DirectionLeft -> {
                onLeft()
                true
              }
              Key.DirectionRight -> {
                onRight()
                true
              }
              else -> false
            }
          } else {
            false
          }
        }
        .testTag(testTag),
  ) {
    Box(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = Color.White,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun RecordingsSidebarContent(
  state: MubasherUiState,
  activeChannelFocusRequester: FocusRequester,
  onPlayRecording: (RecordingItem) -> Unit,
  onDeleteRecording: (String) -> Unit,
  onSelectCategory: (String) -> Unit,
  onSecondDpadLeft: () -> Unit,
  onCloseSidebar: () -> Unit,
  onUserInteraction: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAppStrings.current
  val language = LocalAppLanguage.current
  val groupedRecordings =
    remember(state.recordings, language) {
      state.recordings.groupBy { rec ->
        if (language == AppLanguage.ARABIC) {
          rec.channelNameAr.ifBlank { rec.channelNameEn }
        } else {
          rec.channelNameEn.ifBlank { rec.channelNameAr }
        }
      }
    }

  LaunchedEffect(state.recordings.size, state.isSidebarVisible, state.isPlaylistDrawerVisible) {
    if (state.isSidebarVisible && !state.isPlaylistDrawerVisible) {
      delay(24L)
      runCatching { activeChannelFocusRequester.requestFocus() }
    }
  }

  Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    // Always expose quick exit/switch controls on both TV & phone so Recordings never traps navigation
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      var backFocused by remember { mutableStateOf(false) }
      Surface(
        onClick = {
          onUserInteraction()
          onSelectCategory(CategoryKeys.ALL)
        },
        shape = RoundedCornerShape(10.dp),
        color = if (backFocused) BroadcastCardFocused else BroadcastSurfaceElevated,
        border = BorderStroke(if (backFocused) 2.dp else 1.dp, if (backFocused) Color.White else BroadcastBorder),
        modifier =
          Modifier
            .weight(1f)
            .minimumInteractiveComponentSize()
            .onFocusChanged { backFocused = it.isFocused }
            .onPreviewKeyEvent { event ->
              if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                onSecondDpadLeft()
                true
              } else {
                false
              }
            }
            .testTag("recordings_back_to_all_button"),
      ) {
        Text(
          text = strings.allChannelsCategory,
          style = MaterialTheme.typography.labelMedium,
          color = Color.White,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
        )
      }

      var catFocused by remember { mutableStateOf(false) }
      Surface(
        onClick = {
          onUserInteraction()
          onSecondDpadLeft()
        },
        shape = RoundedCornerShape(10.dp),
        color = if (catFocused) BroadcastCardFocused else BroadcastSurfaceElevated,
        border = BorderStroke(if (catFocused) 2.dp else 1.dp, if (catFocused) Color.White else BroadcastBorder),
        modifier =
          Modifier
            .minimumInteractiveComponentSize()
            .onFocusChanged { catFocused = it.isFocused }
            .testTag("recordings_categories_button"),
      ) {
        Text(
          text = strings.categoriesHeader,
          style = MaterialTheme.typography.labelMedium,
          color = BroadcastOrange,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
        )
      }

      var closeFocused by remember { mutableStateOf(false) }
      Surface(
        onClick = onCloseSidebar,
        shape = RoundedCornerShape(10.dp),
        color = if (closeFocused) BroadcastCardFocused else BroadcastSurfaceElevated,
        border = BorderStroke(if (closeFocused) 2.dp else 1.dp, if (closeFocused) Color.White else BroadcastBorder),
        modifier =
          Modifier
            .minimumInteractiveComponentSize()
            .size(44.dp)
            .onFocusChanged { closeFocused = it.isFocused }
            .testTag("recordings_close_button"),
      ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = strings.actionClose,
            tint = Color.White,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }

    if (state.recordings.isEmpty()) {
      Column(
        modifier = Modifier.fillMaxWidth().weight(1f).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
      ) {
        Text(
          text = strings.noRecordingsMessage,
          style = MaterialTheme.typography.bodyMedium,
          color = BroadcastTextSecondary,
        )
        SidebarActionChipButton(
          label = strings.allChannelsCategory,
          focusRequester = activeChannelFocusRequester,
          highlighted = true,
          onClick = {
            onUserInteraction()
            onSelectCategory(CategoryKeys.ALL)
          },
          onLeft = {
            onUserInteraction()
            onSecondDpadLeft()
          },
          onRight = onCloseSidebar,
          testTag = "recordings_empty_all_channels_button",
        )
        SidebarActionChipButton(
          label = strings.categoriesHeader,
          focusRequester = null,
          onClick = {
            onUserInteraction()
            onSecondDpadLeft()
          },
          onLeft = {
            onUserInteraction()
            onSecondDpadLeft()
          },
          onRight = onCloseSidebar,
          testTag = "recordings_empty_categories_button",
        )
      }
      return
    }

  val recContext = LocalContext.current
  val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  @OptIn(ExperimentalFoundationApi::class)
  CompositionLocalProvider(LocalBringIntoViewSpec provides EdgeOnlyBringIntoViewSpec) {
    LazyColumn(
      contentPadding = PaddingValues(vertical = 4.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.fillMaxWidth().weight(1f),
    ) {
      var globalIndex = 0
      groupedRecordings.forEach { (channelHeader, items) ->
        item(key = "rec_header_$channelHeader", contentType = "rec_header") {
          Text(
            text = "$channelHeader (${items.size})",
            style = MaterialTheme.typography.labelMedium,
            color = BroadcastOrange,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
          )
        }
        itemsIndexed(
          items = items,
          key = { _, rec -> rec.id },
          contentType = { _, _ -> "rec_row" },
        ) { _, rec ->
          val isAnchor = globalIndex == 0
          globalIndex++
          val isPlayingThis = state.playingRecording?.id == rec.id
          var isCardFocused by remember { mutableStateOf(false) }
          var isDeleteFocused by remember { mutableStateOf(false) }
          val cardFocusRequester = remember(rec.id) { FocusRequester() }
          val deleteFocusRequester = remember(rec.id) { FocusRequester() }
          val durSec = (rec.durationMillis / 1000L).coerceAtLeast(1L)
          val durStr = String.format(Locale.US, "%02d:%02d", durSec / 60L, durSec % 60L)
          val sizeMb = String.format(Locale.US, "%.1f MB", rec.fileSizeBytes / (1024f * 1024f))
          val dateStr = EpgTimeFormatter.formatDateTime(rec.startMillis, state.epgTimeZoneMode)

          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(
                  when {
                    isCardFocused -> BroadcastCardFocused
                    isPlayingThis -> Color.White.copy(alpha = 0.12f)
                    else -> BroadcastSurfaceElevated.copy(alpha = 0.65f)
                  }
                )
                .border(
                  width = if (isCardFocused) 2.dp else if (isDeleteFocused) 1.5.dp else 1.dp,
                  color =
                    when {
                      isCardFocused -> Color.White
                      isDeleteFocused -> BroadcastCrimson
                      isPlayingThis -> BroadcastEmerald
                      else -> BroadcastBorder
                    },
                  shape = RoundedCornerShape(12.dp),
                )
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Row(
              modifier =
                Modifier
                  .weight(1f)
                  .minimumInteractiveComponentSize()
                  .focusRequester(cardFocusRequester)
                  .then(if (isAnchor) Modifier.focusRequester(activeChannelFocusRequester) else Modifier)
                  .focusProperties {
                    if (isRtl) left = deleteFocusRequester else right = deleteFocusRequester
                  }
                  .onFocusChanged {
                    isCardFocused = it.isFocused
                    if (it.isFocused) {
                      UiSoundEffects.playFocusTick(recContext)
                      onUserInteraction()
                    }
                  }
                  .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) {
                      when (event.key) {
                        Key.DirectionLeft -> {
                          if (isRtl) {
                            runCatching { deleteFocusRequester.requestFocus() }
                          } else {
                            onSecondDpadLeft()
                          }
                          true
                        }
                        Key.DirectionRight -> {
                          if (isRtl) {
                            onCloseSidebar()
                          } else {
                            runCatching { deleteFocusRequester.requestFocus() }
                          }
                          true
                        }
                        else -> false
                      }
                    } else {
                      false
                    }
                  }
                  .onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyUp &&
                      (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                    ) {
                      onUserInteraction()
                      onPlayRecording(rec)
                      true
                    } else {
                      false
                    }
                  }
                  .focusable()
                  .clickable {
                    onUserInteraction()
                    onPlayRecording(rec)
                  }
                  .padding(horizontal = 4.dp, vertical = 4.dp)
                  .testTag("recording_item_${rec.id}"),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Box(
                modifier =
                  Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isPlayingThis) BroadcastEmerald.copy(alpha = 0.24f) else BroadcastSurface),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Rounded.PlayArrow,
                  contentDescription = null,
                  tint = if (isPlayingThis) BroadcastEmerald else Color.White,
                  modifier = Modifier.size(18.dp),
                )
              }
              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                Text(
                  text = rec.programTitle.ifBlank { channelHeader },
                  style = MaterialTheme.typography.bodyMedium,
                  color = Color.White,
                  fontWeight = FontWeight.SemiBold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = "$dateStr • $durStr • ${rec.qualityLabel.ifBlank { "TS" }} • $sizeMb",
                  style = MaterialTheme.typography.labelSmall,
                  color = BroadcastTextSecondary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }

            Surface(
              onClick = {
                onUserInteraction()
                onDeleteRecording(rec.id)
              },
              shape = RoundedCornerShape(10.dp),
              color = if (isDeleteFocused) BroadcastCrimson.copy(alpha = 0.30f) else BroadcastSurface,
              border =
                BorderStroke(
                  width = if (isDeleteFocused) 2.dp else 1.dp,
                  color = if (isDeleteFocused) Color.White else BroadcastBorder,
                ),
              modifier =
                Modifier
                  .minimumInteractiveComponentSize()
                  .size(48.dp)
                  .focusRequester(deleteFocusRequester)
                  .focusProperties {
                    if (isRtl) right = cardFocusRequester else left = cardFocusRequester
                  }
                  .onFocusChanged {
                    isDeleteFocused = it.isFocused
                    if (it.isFocused) {
                      UiSoundEffects.playFocusTick(recContext)
                      onUserInteraction()
                    }
                  }
                  .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) {
                      when (event.key) {
                        Key.DirectionLeft -> {
                          if (isRtl) {
                            onSecondDpadLeft()
                            true
                          } else {
                            runCatching { cardFocusRequester.requestFocus() }
                            true
                          }
                        }
                        Key.DirectionRight -> {
                          if (isRtl) {
                            runCatching { cardFocusRequester.requestFocus() }
                            true
                          } else {
                            onCloseSidebar()
                            true
                          }
                        }
                        else -> false
                      }
                    } else {
                      false
                    }
                  }
                  .testTag("delete_recording_${rec.id}"),
            ) {
              Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                  imageVector = Icons.Rounded.Delete,
                  contentDescription = strings.actionDelete,
                  tint = if (isDeleteFocused) Color.White else BroadcastCrimson,
                  modifier = Modifier.size(20.dp),
                )
              }
            }
          }
        }
      }
    }
  }
  }
}

private fun categoryLabel(category: String, strings: com.example.i18n.AppStrings): String =
  when (category) {
    CategoryKeys.ALL -> strings.allChannelsCategory
    CategoryKeys.FAVORITES -> strings.favoritesCategory
    CategoryKeys.RECORDINGS -> strings.recordingsCategory
    CategoryKeys.NEWS -> strings.newsCategory
    CategoryKeys.SNRT_MAROC -> strings.snrtMarocCategory
    CategoryKeys.FRANCE_TNT -> strings.franceTntCategory
    CategoryKeys.VAVOO -> strings.vavooCategory
    CategoryKeys.VAVOO_GENERAL -> strings.vavooSubGeneral
    CategoryKeys.VAVOO_CANAL_PLUS -> strings.vavooSubCanalPlus
    CategoryKeys.VAVOO_CANAL_LIVE -> strings.vavooSubCanalLive
    CategoryKeys.VAVOO_SPORTS -> strings.vavooSubSports
    CategoryKeys.VAVOO_ENFANTS -> strings.vavooSubEnfants
    CategoryKeys.VAVOO_MUSIQUE -> strings.vavooSubMusique
    CategoryKeys.VAVOO_DOCUMENTAIRES -> strings.vavooSubDocumentaires
    else -> category
  }

@Composable
private fun CleanNexTvChannelRow(
  channelId: String,
  channelNumber: Int,
  channelName: String,
  logoUrl: String,
  programTitle: String,
  isSelected: Boolean,
  hasTimeshift: Boolean,
  timeshiftIconDesc: String?,
  focusRequester: FocusRequester?,
  firstFocusRequester: FocusRequester?,
  lastFocusRequester: FocusRequester?,
  extraFocusRequester: FocusRequester? = null,
  onWrapUpToLast: (() -> Unit)?,
  onWrapDownToFirst: (() -> Unit)?,
  onEnsureVisibleOnUp: (() -> Unit)?,
  onClick: () -> Unit,
  onOpenTimeshift: (() -> Unit)?,
  onSecondLeft: () -> Unit,
  onCloseRight: () -> Unit,
  onFocused: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  val isReceiverTheme = LocalAppThemeMode.current == AppThemeMode.RECEIVER
  var isFocused by remember { mutableStateOf(false) }

  val scale by animateFloatAsState(
    targetValue = if (isReceiverTheme && isFocused) 1.032f else 1f,
    animationSpec = tween(durationMillis = 120),
    label = "channel_row_scale",
  )

  val borderColor =
    if (isReceiverTheme) {
      when {
        isFocused -> ReceiverRowFocusBorder
        isSelected -> ReceiverBorderBlue
        else -> ReceiverBorderBlue.copy(alpha = 0.28f)
      }
    } else {
      when {
        isFocused -> Color.White
        isSelected -> Color.White.copy(alpha = 0.65f)
        else -> BroadcastBorder.copy(alpha = 0.45f)
      }
    }

  val rowBgModifier =
    if (isReceiverTheme) {
      val brush =
        when {
          isFocused -> Brush.horizontalGradient(listOf(ReceiverRowFocusStart, ReceiverRowFocusEnd))
          isSelected ->
            Brush.horizontalGradient(
              listOf(ReceiverHeaderStart.copy(alpha = 0.55f), ReceiverHeaderEnd.copy(alpha = 0.35f))
            )
          else -> Brush.horizontalGradient(listOf(ReceiverRowBg, ReceiverRowBg.copy(alpha = 0.25f)))
        }
      Modifier.background(brush)
    } else {
      val containerColor =
        when {
          isFocused -> BroadcastCardFocused
          isSelected -> Color.White.copy(alpha = 0.10f)
          else -> BroadcastSurfaceElevated.copy(alpha = 0.60f)
        }
      Modifier.background(containerColor)
    }

  val cornerShape = RoundedCornerShape(if (isReceiverTheme) 9.dp else 12.dp)

  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .padding(horizontal = if (isReceiverTheme) 3.dp else 0.dp)
        .graphicsLayer {
          scaleX = scale
          scaleY = scale
        }
        .heightIn(min = if (isReceiverTheme) 56.dp else 66.dp)
        .minimumInteractiveComponentSize()
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .then(if (firstFocusRequester != null) Modifier.focusRequester(firstFocusRequester) else Modifier)
        .then(if (lastFocusRequester != null) Modifier.focusRequester(lastFocusRequester) else Modifier)
        .then(if (extraFocusRequester != null) Modifier.focusRequester(extraFocusRequester) else Modifier)
        .onFocusChanged {
          isFocused = it.isFocused
          if (it.isFocused) onFocused()
        }
        .onPreviewKeyEvent { event ->
          if (event.type == KeyEventType.KeyDown) {
            when (event.key) {
              Key.DirectionUp -> {
                if (onWrapUpToLast != null) {
                  onWrapUpToLast()
                  true
                } else {
                  onEnsureVisibleOnUp?.invoke()
                  false
                }
              }
              Key.DirectionDown -> {
                if (onWrapDownToFirst != null) {
                  onWrapDownToFirst()
                  true
                } else {
                  false
                }
              }
              Key.DirectionLeft -> {
                onSecondLeft()
                true
              }
              Key.DirectionRight -> {
                onCloseRight()
                true
              }
              else -> false
            }
          } else {
            false
          }
        }
        .onKeyEvent { event ->
          if (
            event.type == KeyEventType.KeyUp &&
              (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
          ) {
            onClick()
            true
          } else {
            false
          }
        }
        .focusable()
        .clip(cornerShape)
        .then(rowBgModifier)
        .border(if (isFocused) 2.dp else 1.dp, borderColor, cornerShape)
        .clickable(onClick = onClick)
        .padding(
          horizontal = if (isReceiverTheme) 8.dp else 10.dp,
          vertical = if (isReceiverTheme) 7.dp else 9.dp,
        )
        .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(if (isReceiverTheme) 8.dp else 10.dp),
  ) {
    if (isReceiverTheme) {
      Text(
        text = channelNumber.coerceAtLeast(1).toString().padStart(4, '0'),
        style = MaterialTheme.typography.labelLarge,
        color = Color.White,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
      )
    }

    ChannelLogoBadge(
      logoUrl = logoUrl,
      channelName = channelName,
      size = if (isReceiverTheme) 36.dp else 44.dp,
      isCircular = !isReceiverTheme,
      isHighlighted = isFocused || isSelected,
    )

    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = channelName,
        style = MaterialTheme.typography.titleMedium,
        color = Color.White,
        fontWeight = FontWeight.Bold,
        fontSize = if (isReceiverTheme && isFocused) 16.sp else 15.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = programTitle,
        style = MaterialTheme.typography.bodySmall,
        color =
          when {
            isFocused -> Color.White.copy(alpha = 0.94f)
            isReceiverTheme -> ReceiverTextSecondary
            else -> BroadcastTextSecondary
          },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    if (isReceiverTheme) {
      Box(
        modifier =
          Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(ReceiverBadgeBg.copy(alpha = 0.9f))
            .border(1.dp, ReceiverBadgeBorder, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp),
      ) {
        Text(
          text = "HD",
          style = MaterialTheme.typography.labelSmall,
          color = Color.White,
          fontWeight = FontWeight.ExtraBold,
          fontSize = 10.sp,
        )
      }
    }

    if (hasTimeshift && onOpenTimeshift != null) {
      CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(8.dp))
              .clickable(onClick = onOpenTimeshift)
              .padding(horizontal = 4.dp, vertical = 6.dp)
              .testTag("sidebar_timeshift_btn_${channelId}"),
          contentAlignment = Alignment.Center,
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(1.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              painter = painterResource(R.drawable.ic_schedule),
              contentDescription = timeshiftIconDesc,
              tint = if (isFocused) Color.White else BroadcastAmber,
              modifier = Modifier.size(15.dp),
            )
            Icon(
              painter = painterResource(R.drawable.ic_chevron_right),
              contentDescription = null,
              tint = if (isFocused) Color.White else BroadcastAmber,
              modifier = Modifier.size(15.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun PlaylistCategoryDrawer(
  playlists: List<PlaylistSource>,
  activePlaylistId: String,
  categories: List<String>,
  selectedCategory: String,
  drawerFocusRequester: FocusRequester,
  channelListFocusRequester: FocusRequester,
  showCompactBackButton: Boolean,
  onSelectPlaylist: (String) -> Unit,
  onSelectCategory: (String) -> Unit,
  onStepBackToChannels: () -> Unit,
  onOpenSettings: () -> Unit,
  onUserInteraction: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAppStrings.current
  val isReceiverTheme = LocalAppThemeMode.current == AppThemeMode.RECEIVER
  val isVavooSelected =
    selectedCategory == CategoryKeys.VAVOO ||
      PlaylistRepository.VavooSubCategory.fromKey(selectedCategory) != null
  var isVavooExpanded by remember { mutableStateOf(isVavooSelected) }
  val topCategories =
    remember(categories) {
      categories.filterNot {
        it == CategoryKeys.ALL || it == CategoryKeys.VAVOO
      }
    }

  val drawerBgModifier =
    if (isReceiverTheme) {
      Modifier
        .background(Brush.verticalGradient(listOf(ReceiverPanelTop, ReceiverPanelBottom)))
        .border(1.5.dp, ReceiverBorderBlue)
    } else {
      Modifier
        .background(Color(0xF5090A0D))
        .border(1.dp, BroadcastBorder)
    }

  @OptIn(ExperimentalFoundationApi::class)
  CompositionLocalProvider(LocalBringIntoViewSpec provides EdgeOnlyBringIntoViewSpec) {
    Column(
      modifier =
        modifier
          .widthIn(min = 230.dp, max = 278.dp)
          .fillMaxHeight()
          .then(drawerBgModifier)
          .windowInsetsPadding(WindowInsets.safeDrawing)
          .padding(horizontal = 12.dp, vertical = 14.dp)
          .verticalScroll(rememberScrollState())
          .focusGroup()
          .testTag("playlist_category_drawer"),
      verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
    if (showCompactBackButton) {
      Surface(
        onClick = {
          isVavooExpanded = false
          onUserInteraction()
          onStepBackToChannels()
        },
        shape = RoundedCornerShape(10.dp),
        color = if (isReceiverTheme) ReceiverHeaderStart else BroadcastSurfaceElevated,
        border = BorderStroke(1.dp, if (isReceiverTheme) ReceiverRowFocusBorder else BroadcastBorder),
        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("drawer_back_to_channels_button"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = strings.actionChannels,
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
            fontWeight = FontWeight.Bold,
          )
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = strings.actionClose,
            tint = Color.White,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }

    if (isReceiverTheme) {
      Box(
        modifier =
          Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.horizontalGradient(listOf(ReceiverHeaderStart, ReceiverHeaderEnd)))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = strings.categoriesHeader,
          style = MaterialTheme.typography.labelLarge,
          color = Color.White,
          fontWeight = FontWeight.ExtraBold,
        )
      }
    }

    Text(
      text = strings.customPlaylistsHeader,
      style = MaterialTheme.typography.labelMedium,
      color = Color.White,
      fontWeight = FontWeight.Bold,
      modifier = Modifier.padding(horizontal = 6.dp),
    )

    playlists.forEach { source ->
      val isActive = source.id == activePlaylistId
      DrawerItemRow(
        label = source.name,
        isSelected = isActive,
        iconPainter = painterResource(R.drawable.ic_playlist_play),
        focusRequester = if (isActive) drawerFocusRequester else null,
        channelListFocusRequester = channelListFocusRequester,
        onStepRight = {
          onStepBackToChannels()
        },
        onClick = {
          isVavooExpanded = false
          onUserInteraction()
          onSelectPlaylist(source.id)
        },
        onFocused = {
          isVavooExpanded = false
          onUserInteraction()
        },
        testTag = "drawer_playlist_${source.id}",
      )
    }

    HorizontalDivider(
      color = if (isReceiverTheme) ReceiverBorderBlue.copy(alpha = 0.55f) else BroadcastBorder,
      modifier = Modifier.padding(vertical = 6.dp),
    )

    // 1. All Channels
    DrawerItemRow(
      label = strings.allChannelsCategory,
      isSelected = selectedCategory == CategoryKeys.ALL,
      iconPainter = painterResource(R.drawable.ic_playlist_play),
      focusRequester = null,
      channelListFocusRequester = channelListFocusRequester,
      onStepRight = {
        onStepBackToChannels()
      },
      onClick = {
        isVavooExpanded = false
        onUserInteraction()
        onSelectCategory(CategoryKeys.ALL)
      },
      onFocused = {
        isVavooExpanded = false
        onUserInteraction()
      },
      testTag = "drawer_category_${CategoryKeys.ALL}",
    )

    // 2. Top-level categories: Favorites, Recordings, News, Moroccan TV, France TNT (+ any custom groups)
    topCategories.forEach { category ->
      val isSelected = category == selectedCategory
      val label = categoryLabel(category, strings)
      DrawerItemRow(
        label = label,
        isSelected = isSelected,
        iconPainter =
          when (category) {
            CategoryKeys.FAVORITES -> rememberVectorPainter(Icons.Rounded.Star)
            CategoryKeys.RECORDINGS -> painterResource(R.drawable.ic_schedule)
            else -> null
          },
        iconTint =
          when (category) {
            CategoryKeys.FAVORITES -> BroadcastAmber
            CategoryKeys.RECORDINGS -> BroadcastLiveDot
            else -> Color.White
          },
        focusRequester = null,
        channelListFocusRequester = channelListFocusRequester,
        onStepRight = {
          onStepBackToChannels()
        },
        onClick = {
          isVavooExpanded = false
          onUserInteraction()
          onSelectCategory(category)
        },
        onFocused = {
          isVavooExpanded = false
          onUserInteraction()
        },
        testTag = "drawer_category_$category",
      )
    }

    // 3. Expandable Vavoo category with 7 structured sub-categories
    DrawerItemRow(
      label = strings.vavooCategory,
      isSelected = isVavooSelected && !isVavooExpanded,
      iconPainter = rememberVectorPainter(Icons.Rounded.Menu),
      trailingIconPainter =
        rememberVectorPainter(
          if (isVavooExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown
        ),
      focusRequester = null,
      channelListFocusRequester = channelListFocusRequester,
      onStepRight = {
        onStepBackToChannels()
      },
      onClick = {
        isVavooExpanded = !isVavooExpanded
        onUserInteraction()
        if (isVavooExpanded) {
          onSelectCategory(CategoryKeys.VAVOO)
        }
      },
      onFocused = onUserInteraction,
      testTag = "drawer_category_${CategoryKeys.VAVOO}",
    )

    AnimatedVisibility(visible = isVavooExpanded) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(start = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        PlaylistRepository.VavooSubCategory.entries.forEach { sub ->
          val subSelected = selectedCategory == sub.categoryKey
          DrawerItemRow(
            label = categoryLabel(sub.categoryKey, strings),
            isSelected = subSelected,
            iconPainter = rememberVectorPainter(Icons.Rounded.PlayArrow),
            iconTint = if (isReceiverTheme) ReceiverRowFocusBorder else BroadcastEmerald,
            focusRequester = null,
            channelListFocusRequester = channelListFocusRequester,
            onStepRight = {
              onStepBackToChannels()
            },
            onClick = {
              onUserInteraction()
              onSelectCategory(sub.categoryKey)
            },
            onFocused = onUserInteraction,
            testTag = "drawer_category_${sub.categoryKey}",
          )
        }
      }
    }

    HorizontalDivider(
      color = if (isReceiverTheme) ReceiverBorderBlue.copy(alpha = 0.55f) else BroadcastBorder,
      modifier = Modifier.padding(vertical = 6.dp),
    )

    // 4. Settings item (auto-collapses Vavoo sub-categories)
    DrawerItemRow(
      label = strings.actionSettings,
      isSelected = false,
      iconPainter = rememberVectorPainter(Icons.Rounded.Settings),
      iconTint = Color.White,
      focusRequester = null,
      channelListFocusRequester = channelListFocusRequester,
      onStepRight = {
        onStepBackToChannels()
      },
      onClick = {
        isVavooExpanded = false
        onUserInteraction()
        onOpenSettings()
      },
      onFocused = {
        isVavooExpanded = false
        onUserInteraction()
      },
      testTag = "drawer_settings_button",
    )

    if (!showCompactBackButton) {
      Text(
        text = strings.drawerHint,
        style = MaterialTheme.typography.labelSmall,
        color = if (isReceiverTheme) ReceiverTextSecondary else BroadcastTextSecondary,
        modifier = Modifier.padding(top = 6.dp, start = 6.dp, end = 6.dp),
      )
    }
    }
  }
}

@Composable
private fun DrawerItemRow(
  label: String,
  isSelected: Boolean,
  iconPainter: Painter?,
  iconTint: Color = Color.White,
  trailingIconPainter: Painter? = null,
  focusRequester: FocusRequester?,
  channelListFocusRequester: FocusRequester,
  onStepRight: () -> Unit,
  onClick: () -> Unit,
  onFocused: () -> Unit,
  testTag: String,
) {
  val itemContext = LocalContext.current
  val isReceiverTheme = LocalAppThemeMode.current == AppThemeMode.RECEIVER
  var isFocused by remember { mutableStateOf(false) }

  val scale by animateFloatAsState(
    targetValue = if (isReceiverTheme && isFocused) 1.03f else 1f,
    animationSpec = tween(durationMillis = 120),
    label = "drawer_item_scale",
  )

  val surfaceColor =
    if (isReceiverTheme) {
      when {
        isFocused -> ReceiverRowFocusStart
        isSelected -> ReceiverHeaderStart.copy(alpha = 0.55f)
        else -> ReceiverRowBg
      }
    } else {
      when {
        isFocused -> BroadcastCardFocused
        isSelected -> Color.White.copy(alpha = 0.14f)
        else -> BroadcastSurfaceElevated
      }
    }

  val borderColor =
    if (isReceiverTheme) {
      when {
        isFocused -> ReceiverRowFocusBorder
        isSelected -> ReceiverRowFocusBorder.copy(alpha = 0.7f)
        else -> ReceiverBorderBlue.copy(alpha = 0.45f)
      }
    } else {
      if (isFocused) Color.White else if (isSelected) Color.White.copy(alpha = 0.65f) else BroadcastBorder
    }

  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = surfaceColor,
    border =
      BorderStroke(
        width = if (isFocused || isSelected) 1.5.dp else 1.dp,
        color = borderColor,
      ),
    modifier =
      Modifier
        .fillMaxWidth()
        .graphicsLayer {
          scaleX = scale
          scaleY = scale
        }
        .minimumInteractiveComponentSize()
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .focusProperties { right = channelListFocusRequester }
        .onPreviewKeyEvent { event ->
          if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight) {
            onStepRight()
            true
          } else {
            false
          }
        }
        .onFocusChanged {
          isFocused = it.isFocused
          if (it.isFocused) {
            UiSoundEffects.playFocusTick(itemContext)
            onFocused()
          }
        }
        .testTag(testTag),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (iconPainter != null) {
        Icon(
          painter = iconPainter,
          contentDescription = null,
          tint =
            if (isSelected || isFocused || isReceiverTheme) iconTint
            else BroadcastTextSecondary,
          modifier = Modifier.size(18.dp),
        )
      }
      Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = if (isFocused || isSelected || isReceiverTheme) Color.White else BroadcastTextPrimary,
        fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Normal,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      if (trailingIconPainter != null) {
        Icon(
          painter = trailingIconPainter,
          contentDescription = null,
          tint = if (isFocused || isReceiverTheme) Color.White else BroadcastTextSecondary,
          modifier = Modifier.size(18.dp),
        )
      } else if (isSelected) {
        Icon(
          imageVector = Icons.Rounded.Check,
          contentDescription = null,
          tint = if (isReceiverTheme) Color.White else BroadcastEmerald,
          modifier = Modifier.size(16.dp),
        )
      }
    }
  }
}
