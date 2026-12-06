package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.config.AppConstants
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalAppStrings
import com.example.model.Channel
import com.example.model.ChannelEpg
import com.example.model.DailyRecordingRule
import com.example.model.EpgProgram
import com.example.model.EpgTimeFormatter
import com.example.model.EpgTimeZoneMode
import com.example.model.RecordingItem
import com.example.model.ScheduledRecording
import com.example.player.MubasherPlayerManager
import com.example.player.PlaybackProgressState
import com.example.ui.theme.BroadcastAmber
import com.example.ui.theme.BroadcastBackground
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
import com.example.util.UiSoundEffects
import kotlinx.coroutines.delay

@Composable
fun EpgScreenOverlay(
  visible: Boolean,
  channels: List<Channel>,
  activeChannelIndex: Int,
  epgProvider: (Channel) -> ChannelEpg,
  epgTimeZoneMode: EpgTimeZoneMode = EpgTimeZoneMode.MOROCCO,
  selectedProgram: Pair<Channel, EpgProgram>? = null,
  activeChannelId: String? = null,
  activePlaybackProgress: PlaybackProgressState = PlaybackProgressState(),
  channelTimeshiftWindowsMs: Map<String, Long> = emptyMap(),
  recordings: List<RecordingItem> = emptyList(),
  scheduledRecordings: List<ScheduledRecording> = emptyList(),
  dailyRules: List<DailyRecordingRule> = emptyList(),
  onToggleTimeZone: (EpgTimeZoneMode) -> Unit = {},
  onSelectProgramDetails: (Channel, EpgProgram) -> Unit = { _, _ -> },
  onCloseProgramDetails: () -> Unit = {},
  onPlayTimeshiftProgram: (Channel, EpgProgram) -> Unit = { _, _ -> },
  onScheduleRecord: (Channel, EpgProgram) -> Unit = { _, _ -> },
  onCancelSchedule: (String) -> Unit = {},
  onToggleDailyRule: (Channel, EpgProgram) -> Unit = { _, _ -> },
  onDeleteRecording: (String) -> Unit = {},
  onWatchChannel: (Int) -> Unit,
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!visible) return

  val strings = LocalAppStrings.current
  val language = LocalAppLanguage.current
  var inspectedIndex by remember(activeChannelIndex) {
    mutableIntStateOf(activeChannelIndex.coerceIn(0, (channels.size - 1).coerceAtLeast(0)))
  }

  val channelListState = rememberLazyListState()
  val activeChannelFocusRequester = remember { FocusRequester() }
  val watchButtonFocusRequester = remember { FocusRequester() }
  var wasDetailsOpen by remember { mutableStateOf(false) }

  LaunchedEffect(channels.size) {
    if (channels.isNotEmpty()) {
      val safeIdx = activeChannelIndex.coerceIn(0, channels.lastIndex)
      inspectedIndex = safeIdx
      channelListState.scrollToItem(safeIdx)
      delay(16L)
      runCatching { activeChannelFocusRequester.requestFocus() }
    }
  }

  LaunchedEffect(selectedProgram) {
    if (selectedProgram != null) {
      wasDetailsOpen = true
    } else if (wasDetailsOpen) {
      wasDetailsOpen = false
      delay(24L)
      runCatching { watchButtonFocusRequester.requestFocus() }
    }
  }

  val inspectedChannel = channels.getOrNull(inspectedIndex)
  val inspectedEpg = inspectedChannel?.let(epgProvider)
  val inspectedWindowMs =
    inspectedChannel?.let { ch ->
      if (ch.id == activeChannelId && activePlaybackProgress.dvrWindowMs >= AppConstants.MIN_TIMESHIFT_WINDOW_MS) {
        activePlaybackProgress.dvrWindowMs
      } else {
        channelTimeshiftWindowsMs[ch.id] ?: 0L
      }
    } ?: 0L

  BoxWithConstraints(
    modifier =
      modifier
        .fillMaxSize()
        .background(BroadcastBackground.copy(alpha = 0.96f))
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(16.dp)
        .testTag("epg_screen"),
  ) {
    val isCompact = maxWidth < 700.dp

    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .focusProperties { canFocus = selectedProgram == null },
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Top EPG Header: Selected Channel + Timezone Toggle (Morocco / GMT) + Close
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(BroadcastSurfaceGlass)
            .border(1.dp, BroadcastBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          modifier = Modifier.weight(1f),
        ) {
          if (inspectedChannel != null) {
            ChannelLogoBadge(
              logoUrl = inspectedChannel.logoUrl,
              channelName = inspectedChannel.displayName(language),
              size = 48.dp,
              isCircular = false,
              isHighlighted = true,
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "${inspectedChannel.number.toString().padStart(2, '0')} • ${inspectedChannel.displayName(language)}",
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              val tsSuffix =
                if (inspectedWindowMs >= AppConstants.MIN_TIMESHIFT_WINDOW_MS) {
                  " • ${strings.timeshiftDynamicBadge(MubasherPlayerManager.formatTimeshiftDurationLabel(inspectedWindowMs, language))}"
                } else {
                  ""
                }
              Text(
                text = "${strings.epgTitle} • 24h$tsSuffix",
                style = MaterialTheme.typography.labelMedium,
                color = BroadcastTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          } else {
            Text(
              text = strings.epgTitle,
              style = MaterialTheme.typography.titleLarge,
              color = Color.White,
              fontWeight = FontWeight.Bold,
            )
          }
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          val nextMode =
            if (epgTimeZoneMode == EpgTimeZoneMode.MOROCCO) EpgTimeZoneMode.GMT
            else EpgTimeZoneMode.MOROCCO
          val tzLabel =
            if (epgTimeZoneMode == EpgTimeZoneMode.MOROCCO) strings.epgTimeZoneMorocco
            else strings.epgTimeZoneGmt
          var tzFocused by remember { mutableStateOf(false) }
          Surface(
            onClick = { onToggleTimeZone(nextMode) },
            shape = RoundedCornerShape(10.dp),
            color = if (tzFocused) Color.White else BroadcastSurfaceElevated,
            border = BorderStroke(1.5.dp, if (tzFocused) Color.White else BroadcastBorder),
            modifier =
              Modifier
                .minimumInteractiveComponentSize()
                .onFocusChanged { tzFocused = it.isFocused }
                .testTag("epg_timezone_toggle"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              Icon(
                painter = painterResource(R.drawable.ic_schedule),
                contentDescription = strings.epgTimeZoneLabel,
                tint = if (tzFocused) Color(0xFF090A0D) else BroadcastOrange,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = tzLabel,
                style = MaterialTheme.typography.labelMedium,
                color = if (tzFocused) Color(0xFF090A0D) else Color.White,
                fontWeight = FontWeight.Bold,
              )
            }
          }

          var closeFocused by remember { mutableStateOf(false) }
          Surface(
            onClick = onClose,
            shape = RoundedCornerShape(10.dp),
            color = if (closeFocused) Color.White else BroadcastSurfaceElevated,
            border = BorderStroke(1.5.dp, if (closeFocused) Color.White else BroadcastBorder),
            modifier =
              Modifier
                .minimumInteractiveComponentSize()
                .onFocusChanged { closeFocused = it.isFocused }
                .testTag("epg_close_button"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                Icons.Rounded.Close,
                contentDescription = strings.actionClose,
                tint = if (closeFocused) Color(0xFF090A0D) else Color.White,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = strings.actionClose,
                style = MaterialTheme.typography.labelMedium,
                color = if (closeFocused) Color(0xFF090A0D) else Color.White,
              )
            }
          }
        }
      }

      // Main Split EPG Layout
      if (isCompact) {
        Column(
          modifier = Modifier.weight(1f).fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          EpgChannelColumn(
            channels = channels,
            inspectedIndex = inspectedIndex,
            listState = channelListState,
            anchorFocusRequester = activeChannelFocusRequester,
            watchButtonFocusRequester = watchButtonFocusRequester,
            onInspect = { inspectedIndex = it },
            onSelectWatch = { onWatchChannel(it) },
            modifier = Modifier.weight(0.40f).fillMaxWidth(),
          )
          EpgSchedulePane(
            channel = inspectedChannel,
            epg = inspectedEpg,
            epgTimeZoneMode = epgTimeZoneMode,
            activeChannelId = activeChannelId,
            activePlaybackProgress = activePlaybackProgress,
            channelTimeshiftWindowsMs = channelTimeshiftWindowsMs,
            timeshiftWindowMs = inspectedWindowMs,
            recordings = recordings,
            scheduledRecordings = scheduledRecordings,
            dailyRules = dailyRules,
            watchButtonFocusRequester = watchButtonFocusRequester,
            channelFocusRequester = activeChannelFocusRequester,
            onWatch = { onWatchChannel(inspectedIndex) },
            onSelectProgramDetails = { ch, prog -> onSelectProgramDetails(ch, prog) },
            modifier = Modifier.weight(0.60f).fillMaxWidth(),
          )
        }
      } else {
        Row(
          modifier = Modifier.weight(1f).fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          EpgChannelColumn(
            channels = channels,
            inspectedIndex = inspectedIndex,
            listState = channelListState,
            anchorFocusRequester = activeChannelFocusRequester,
            watchButtonFocusRequester = watchButtonFocusRequester,
            onInspect = { inspectedIndex = it },
            onSelectWatch = { onWatchChannel(it) },
            modifier = Modifier.weight(0.34f).fillMaxHeight(),
          )
          EpgSchedulePane(
            channel = inspectedChannel,
            epg = inspectedEpg,
            epgTimeZoneMode = epgTimeZoneMode,
            activeChannelId = activeChannelId,
            activePlaybackProgress = activePlaybackProgress,
            channelTimeshiftWindowsMs = channelTimeshiftWindowsMs,
            timeshiftWindowMs = inspectedWindowMs,
            recordings = recordings,
            scheduledRecordings = scheduledRecordings,
            dailyRules = dailyRules,
            watchButtonFocusRequester = watchButtonFocusRequester,
            channelFocusRequester = activeChannelFocusRequester,
            onWatch = { onWatchChannel(inspectedIndex) },
            onSelectProgramDetails = { ch, prog -> onSelectProgramDetails(ch, prog) },
            modifier = Modifier.weight(0.66f).fillMaxHeight(),
          )
        }
      }
    }

    // Centered EPG Program Details & DVR Scheduling Dialog
    if (selectedProgram != null) {
      val (detailChannel, detailProgram) = selectedProgram
      val matchedRecording =
        recordings.firstOrNull { rec ->
          rec.channelId == detailChannel.id &&
            rec.programTitle.equals(detailProgram.title, ignoreCase = true)
        }
      val matchedSchedule =
        scheduledRecordings.firstOrNull { sched ->
          sched.channelId == detailChannel.id &&
            sched.programStartMillis == detailProgram.startMillis
        }
      val hasDailyRule =
        dailyRules.any { rule ->
          rule.channelId == detailChannel.id &&
            rule.programTitleQuery.equals(detailProgram.title, ignoreCase = true)
        }
      val channelIdx = channels.indexOfFirst { it.id == detailChannel.id }.takeIf { it >= 0 } ?: inspectedIndex
      val canPlayTimeshift =
        isProgramWithinTimeshift(
          channel = detailChannel,
          program = detailProgram,
          nowMillis = System.currentTimeMillis(),
          activeChannelId = activeChannelId,
          activePlaybackProgress = activePlaybackProgress,
          channelTimeshiftWindowsMs = channelTimeshiftWindowsMs,
        )

      EpgProgramDetailsDialog(
        channel = detailChannel,
        program = detailProgram,
        epgTimeZoneMode = epgTimeZoneMode,
        canPlayTimeshift = canPlayTimeshift,
        matchedRecording = matchedRecording,
        matchedSchedule = matchedSchedule,
        hasDailyRule = hasDailyRule,
        onWatchLive = {
          onCloseProgramDetails()
          onWatchChannel(channelIdx)
        },
        onPlayTimeshift = {
          onPlayTimeshiftProgram(detailChannel, detailProgram)
        },
        onToggleSchedule = {
          if (matchedSchedule != null) onCancelSchedule(matchedSchedule.id)
          else onScheduleRecord(detailChannel, detailProgram)
        },
        onToggleDaily = { onToggleDailyRule(detailChannel, detailProgram) },
        onDeleteRecording = { recId ->
          onDeleteRecording(recId)
          onCloseProgramDetails()
        },
        onDismiss = onCloseProgramDetails,
      )
    }
  }
}

@Composable
private fun EpgChannelColumn(
  channels: List<Channel>,
  inspectedIndex: Int,
  listState: androidx.compose.foundation.lazy.LazyListState,
  anchorFocusRequester: FocusRequester,
  watchButtonFocusRequester: FocusRequester,
  onInspect: (Int) -> Unit,
  onSelectWatch: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val language = LocalAppLanguage.current
  val isRtl = language.layoutDirection == LayoutDirection.Rtl

  Column(
    modifier =
      modifier
        .clip(RoundedCornerShape(16.dp))
        .background(BroadcastSurfaceGlass)
        .border(1.dp, BroadcastBorder, RoundedCornerShape(16.dp))
        .padding(10.dp)
        .focusGroup(),
  ) {
    @OptIn(ExperimentalFoundationApi::class)
    CompositionLocalProvider(LocalBringIntoViewSpec provides EdgeOnlyBringIntoViewSpec) {
      LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxSize(),
      ) {
        itemsIndexed(channels, key = { _, ch -> ch.id }) { idx, channel ->
          val isInspected = idx == inspectedIndex
          var isFocused by remember { mutableStateOf(false) }

          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .then(if (isInspected) Modifier.focusRequester(anchorFocusRequester) else Modifier)
                .focusProperties {
                  if (isRtl) left = watchButtonFocusRequester else right = watchButtonFocusRequester
                }
                .onFocusChanged {
                  if (it.isFocused && !isFocused) {
                    UiSoundEffects.playFocusTick()
                  }
                  isFocused = it.isFocused
                  if (it.isFocused) onInspect(idx)
                }
                .onKeyEvent { event ->
                  if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                  ) {
                    onSelectWatch(idx)
                    true
                  } else {
                    false
                  }
                }
                .focusable()
                .clip(RoundedCornerShape(12.dp))
                .background(
                  when {
                    isFocused -> BroadcastCardFocused
                    isInspected -> Color.White.copy(alpha = 0.12f)
                    else -> BroadcastSurfaceElevated
                  }
                )
                .border(
                  width = if (isFocused) 2.dp else 1.dp,
                  color = if (isFocused) Color.White else if (isInspected) Color.White.copy(alpha = 0.65f) else BroadcastBorder,
                  shape = RoundedCornerShape(12.dp),
                )
                .clickable {
                  if (isInspected) onSelectWatch(idx) else onInspect(idx)
                }
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .testTag("epg_channel_${channel.id}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            ChannelLogoBadge(
              logoUrl = channel.logoUrl,
              channelName = channel.displayName(language),
              size = 38.dp,
              isCircular = true,
              isHighlighted = isFocused || isInspected,
            )
            Text(
              text = "${channel.number.toString().padStart(2, '0')}  ${channel.displayName(language)}",
              style = MaterialTheme.typography.titleMedium,
              color = Color.White,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun EpgSchedulePane(
  channel: Channel?,
  epg: ChannelEpg?,
  epgTimeZoneMode: EpgTimeZoneMode,
  activeChannelId: String?,
  activePlaybackProgress: PlaybackProgressState,
  channelTimeshiftWindowsMs: Map<String, Long>,
  timeshiftWindowMs: Long,
  recordings: List<RecordingItem>,
  scheduledRecordings: List<ScheduledRecording>,
  dailyRules: List<DailyRecordingRule>,
  watchButtonFocusRequester: FocusRequester,
  channelFocusRequester: FocusRequester,
  onWatch: () -> Unit,
  onSelectProgramDetails: (Channel, EpgProgram) -> Unit,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAppStrings.current
  val language = LocalAppLanguage.current
  val isRtl = language.layoutDirection == LayoutDirection.Rtl
  val nowMillis = System.currentTimeMillis()
  val scheduleListState = rememberLazyListState()
  val scheduleAnchorFocusRequester = remember { FocusRequester() }

  val programs =
    remember(channel?.id, epg) {
      val list = epg?.upcoming.orEmpty()
      if (list.isNotEmpty()) list else listOfNotNull(epg?.current, epg?.next)
    }

  val liveSlotIndex =
    remember(programs, nowMillis) {
      val idx = programs.indexOfFirst { nowMillis in it.startMillis..it.endMillis }
      if (idx >= 0) idx else 0
    }

  LaunchedEffect(channel?.id, programs.size) {
    if (programs.isNotEmpty()) {
      scheduleListState.scrollToItem((liveSlotIndex - 1).coerceAtLeast(0))
    }
  }

  Column(
    modifier =
      modifier
        .clip(RoundedCornerShape(16.dp))
        .background(BroadcastSurfaceGlass)
        .border(1.dp, BroadcastBorder, RoundedCornerShape(16.dp))
        .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    if (channel != null) {
      // Channel banner right above the 24-hour schedule list
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = channel.displayName(language),
            style = MaterialTheme.typography.headlineMedium,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          val paneSub =
            if (timeshiftWindowMs >= AppConstants.MIN_TIMESHIFT_WINDOW_MS) {
              val durLabel = MubasherPlayerManager.formatTimeshiftDurationLabel(timeshiftWindowMs, language)
              "${strings.epgScheduleHeader} • 24h • ${strings.timeshiftDynamicBadge(durLabel)}"
            } else {
              "${strings.epgScheduleHeader} • 24h"
            }
          Text(
            text = paneSub,
            style = MaterialTheme.typography.labelMedium,
            color = BroadcastTextSecondary,
          )
        }

        var watchFocused by remember { mutableStateOf(false) }
        Surface(
          onClick = onWatch,
          shape = RoundedCornerShape(12.dp),
          color = if (watchFocused) Color.White else BroadcastCardFocused,
          border = BorderStroke(if (watchFocused) 2.dp else 1.dp, Color.White),
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .focusRequester(watchButtonFocusRequester)
              .focusProperties {
                if (isRtl) right = channelFocusRequester else left = channelFocusRequester
                if (programs.isNotEmpty()) down = scheduleAnchorFocusRequester
              }
              .onFocusChanged { watchFocused = it.isFocused }
              .testTag("epg_watch_button"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              Icons.Rounded.PlayArrow,
              contentDescription = null,
              tint = if (watchFocused) Color(0xFF090A0D) else Color.White,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = strings.epgTuneButton,
              style = MaterialTheme.typography.labelMedium,
              color = if (watchFocused) Color(0xFF090A0D) else Color.White,
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }

      if (programs.isEmpty()) {
        Text(
          text = strings.epgNoSchedule,
          style = MaterialTheme.typography.bodyLarge,
          color = BroadcastTextSecondary,
        )
      } else {
        @OptIn(ExperimentalFoundationApi::class)
        CompositionLocalProvider(LocalBringIntoViewSpec provides EdgeOnlyBringIntoViewSpec) {
          LazyColumn(
            state = scheduleListState,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f).fillMaxWidth().focusGroup(),
          ) {
            itemsIndexed(
              items = programs,
              key = { idx, p -> "${channel.id}_${p.startMillis}_$idx" },
            ) { idx, program ->
              val isNow = nowMillis in program.startMillis..program.endMillis
              val isNext = !isNow && idx == liveSlotIndex + 1
              val isRecorded =
                recordings.any { rec ->
                  rec.channelId == channel.id && rec.programTitle.equals(program.title, ignoreCase = true)
                }
              val isScheduled =
                scheduledRecordings.any { sched ->
                  sched.channelId == channel.id && sched.programStartMillis == program.startMillis
                }
              val isDaily =
                dailyRules.any { rule ->
                  rule.enabled &&
                    rule.channelId == channel.id &&
                    rule.programTitleQuery.equals(program.title, ignoreCase = true)
                }

              val inTimeshiftWindow =
                isProgramWithinTimeshift(
                  channel = channel,
                  program = program,
                  nowMillis = nowMillis,
                  activeChannelId = activeChannelId,
                  activePlaybackProgress = activePlaybackProgress,
                  channelTimeshiftWindowsMs = channelTimeshiftWindowsMs,
                )

              EpgTimelineCard(
                program = program,
                isNow = isNow,
                isNext = isNext,
                isTimeshiftAvailable = inTimeshiftWindow && program.endMillis <= nowMillis,
                isRecorded = isRecorded,
                isScheduled = isScheduled,
                isDaily = isDaily,
                epgTimeZoneMode = epgTimeZoneMode,
                nowMillis = nowMillis,
                focusRequester = if (idx == liveSlotIndex) scheduleAnchorFocusRequester else null,
                channelFocusRequester = channelFocusRequester,
                isRtl = isRtl,
                onSelect = { onSelectProgramDetails(channel, program) },
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun EpgTimelineCard(
  program: EpgProgram,
  isNow: Boolean,
  isNext: Boolean,
  isTimeshiftAvailable: Boolean,
  isRecorded: Boolean,
  isScheduled: Boolean,
  isDaily: Boolean,
  epgTimeZoneMode: EpgTimeZoneMode,
  nowMillis: Long,
  focusRequester: FocusRequester?,
  channelFocusRequester: FocusRequester,
  isRtl: Boolean,
  onSelect: () -> Unit,
) {
  val strings = LocalAppStrings.current
  var isFocused by remember { mutableStateOf(false) }
  val timeRange = EpgTimeFormatter.formatTimeRange(program.startMillis, program.endMillis, epgTimeZoneMode)

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .focusProperties {
          if (isRtl) right = channelFocusRequester else left = channelFocusRequester
        }
        .onFocusChanged {
          if (it.isFocused && !isFocused) {
            UiSoundEffects.playFocusTick()
          }
          isFocused = it.isFocused
        }
        .onKeyEvent { event ->
          if (event.type == KeyEventType.KeyUp &&
            (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
          ) {
            onSelect()
            true
          } else {
            false
          }
        }
        .focusable()
        .clip(RoundedCornerShape(12.dp))
        .background(
          when {
            isFocused -> BroadcastCardFocused
            isNow -> Color.White.copy(alpha = 0.12f)
            else -> BroadcastSurface
          }
        )
        .border(
          width = if (isFocused) 2.dp else if (isNow || isRecorded || isScheduled) 1.5.dp else 1.dp,
          color =
            when {
              isFocused -> Color.White
              isRecorded -> BroadcastEmerald.copy(alpha = 0.8f)
              isScheduled || isDaily -> BroadcastAmber.copy(alpha = 0.8f)
              isNow -> Color.White.copy(alpha = 0.7f)
              else -> BroadcastBorder
            },
          shape = RoundedCornerShape(12.dp),
        )
        .clickable(onClick = onSelect)
        .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (isNow || isNext) {
        EpgBadgePill(
          text = if (isNow) strings.nowLabel else strings.nextLabel,
          bgColor = if (isNow) BroadcastLiveDot else BroadcastSurfaceElevated,
          textColor = Color.White,
        )
      }
      if (isTimeshiftAvailable) {
        EpgBadgePill(
          text = strings.epgTimeshiftBadge,
          bgColor = BroadcastAmber.copy(alpha = 0.22f),
          textColor = BroadcastAmber,
        )
      }
      if (isRecorded) {
        EpgBadgePill(
          text = strings.epgRecordedBadge,
          bgColor = BroadcastEmerald.copy(alpha = 0.22f),
          textColor = BroadcastEmerald,
        )
      }
      if (isScheduled) {
        EpgBadgePill(
          text = strings.epgScheduledBadge,
          bgColor = BroadcastAmber.copy(alpha = 0.22f),
          textColor = BroadcastAmber,
        )
      }
      if (isDaily) {
        EpgBadgePill(
          text = strings.epgDailyBadge,
          bgColor = BroadcastOrange.copy(alpha = 0.18f),
          textColor = BroadcastOrange,
        )
      }
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          painter = painterResource(R.drawable.ic_schedule),
          contentDescription = null,
          tint = if (isFocused) Color.White else BroadcastTextSecondary,
          modifier = Modifier.size(14.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
          text = timeRange,
          style = MaterialTheme.typography.labelSmall,
          color = if (isFocused || isNow) Color.White else BroadcastTextSecondary,
        )
      }
    }

    Text(
      text = program.title,
      style = MaterialTheme.typography.titleMedium,
      color = BroadcastTextPrimary,
      fontWeight = if (isFocused || isNow) FontWeight.Bold else FontWeight.SemiBold,
    )

    if (program.subtitle.isNotBlank() || program.category.isNotBlank()) {
      val subLine =
        listOf(program.category, program.subtitle)
          .filter { it.isNotBlank() }
          .joinToString(" • ")
      Text(
        text = subLine,
        style = MaterialTheme.typography.labelSmall,
        color = BroadcastOrange,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    if (program.description.isNotBlank()) {
      Text(
        text = program.description,
        style = MaterialTheme.typography.bodySmall,
        color = if (isFocused) Color.White.copy(alpha = 0.85f) else BroadcastTextSecondary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }

    if (isNow) {
      LinearProgressIndicator(
        progress = { program.progressFraction(nowMillis).coerceIn(0.04f, 1f) },
        modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)),
        color = Color.White,
        trackColor = BroadcastBorder,
      )
    }
  }
}

@Composable
private fun EpgBadgePill(
  text: String,
  bgColor: Color,
  textColor: Color,
) {
  Box(
    modifier =
      Modifier
        .clip(RoundedCornerShape(50))
        .background(bgColor)
        .padding(horizontal = 8.dp, vertical = 2.dp),
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color = textColor,
      fontWeight = FontWeight.Bold,
    )
  }
}

@Composable
private fun EpgProgramDetailsDialog(
  channel: Channel,
  program: EpgProgram,
  epgTimeZoneMode: EpgTimeZoneMode,
  canPlayTimeshift: Boolean,
  matchedRecording: RecordingItem?,
  matchedSchedule: ScheduledRecording?,
  hasDailyRule: Boolean,
  onWatchLive: () -> Unit,
  onPlayTimeshift: () -> Unit,
  onToggleSchedule: () -> Unit,
  onToggleDaily: () -> Unit,
  onDeleteRecording: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val strings = LocalAppStrings.current
  val language = LocalAppLanguage.current
  val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val closeRequester = remember { FocusRequester() }
  val timeshiftRequester = remember { FocusRequester() }
  val watchRequester = remember { FocusRequester() }
  val recordRequester = remember { FocusRequester() }
  val dailyRequester = remember { FocusRequester() }
  val deleteRequester = remember { FocusRequester() }

  LaunchedEffect(program.startMillis, program.title, canPlayTimeshift) {
    delay(24L)
    runCatching {
      if (canPlayTimeshift) timeshiftRequester.requestFocus()
      else watchRequester.requestFocus()
    }
  }

  val allDialogRequesters =
    buildList {
      add(closeRequester)
      if (canPlayTimeshift) add(timeshiftRequester)
      add(watchRequester)
      add(recordRequester)
      add(dailyRequester)
      if (matchedRecording != null) add(deleteRequester)
    }

  fun requestDialogFocus(target: FocusRequester) {
    runCatching { target.requestFocus() }
  }

  fun stepDialogCycle(current: FocusRequester, forward: Boolean) {
    val idx = allDialogRequesters.indexOf(current)
    if (idx < 0 || allDialogRequesters.isEmpty()) return
    val step = if (forward) 1 else -1
    val nextIdx = (idx + step + allDialogRequesters.size) % allDialogRequesters.size
    requestDialogFocus(allDialogRequesters[nextIdx])
  }

  val tzLabel =
    if (epgTimeZoneMode == EpgTimeZoneMode.MOROCCO) strings.epgTimeZoneMorocco
    else strings.epgTimeZoneGmt
  val formattedTime =
    "${EpgTimeFormatter.formatDateTime(program.startMillis, epgTimeZoneMode)} – ${EpgTimeFormatter.formatTime(program.endMillis, epgTimeZoneMode)} ($tzLabel)"

  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .background(Color.Black.copy(alpha = 0.74f))
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          onClick = onDismiss,
        )
        .padding(20.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .widthIn(max = 560.dp)
          .clip(RoundedCornerShape(20.dp))
          .background(BroadcastSurface)
          .border(1.5.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = {},
          )
          .padding(20.dp)
          .verticalScroll(rememberScrollState())
          .testTag("epg_program_details_dialog"),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.weight(1f),
        ) {
          ChannelLogoBadge(
            logoUrl = channel.logoUrl,
            channelName = channel.displayName(language),
            size = 44.dp,
            isCircular = true,
            isHighlighted = true,
          )
          Column {
            Text(
              text = channel.displayName(language),
              style = MaterialTheme.typography.titleMedium,
              color = BroadcastTextPrimary,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = strings.epgDetailsTitle,
              style = MaterialTheme.typography.labelSmall,
              color = BroadcastTextSecondary,
            )
          }
        }
        var closeFocused by remember { mutableStateOf(false) }
        Surface(
          onClick = onDismiss,
          shape = RoundedCornerShape(10.dp),
          color = if (closeFocused) Color.White else BroadcastSurfaceElevated,
          border = BorderStroke(1.5.dp, if (closeFocused) Color.White else BroadcastBorder),
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .size(44.dp)
              .focusRequester(closeRequester)
              .onFocusChanged { closeFocused = it.isFocused }
              .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                  when (event.key) {
                    Key.DirectionDown -> {
                      requestDialogFocus(if (canPlayTimeshift) timeshiftRequester else watchRequester)
                      true
                    }
                    Key.DirectionLeft -> {
                      stepDialogCycle(closeRequester, forward = !isRtl)
                      true
                    }
                    Key.DirectionRight -> {
                      stepDialogCycle(closeRequester, forward = isRtl)
                      true
                    }
                    Key.DirectionUp -> true
                    else -> false
                  }
                } else {
                  false
                }
              }
              .testTag("epg_details_close_button"),
        ) {
          Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
              Icons.Rounded.Close,
              contentDescription = strings.actionClose,
              tint = if (closeFocused) Color(0xFF090A0D) else Color.White,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }

      HorizontalDivider(color = BroadcastBorder)

      Text(
        text = program.title,
        style = MaterialTheme.typography.headlineSmall,
        color = Color.White,
        fontWeight = FontWeight.Bold,
      )

      if (program.subtitle.isNotBlank()) {
        Text(
          text = program.subtitle,
          style = MaterialTheme.typography.titleSmall,
          color = BroadcastOrange,
          fontWeight = FontWeight.SemiBold,
        )
      }

      Text(
        text = formattedTime,
        style = MaterialTheme.typography.labelLarge,
        color = BroadcastEmerald,
      )

      if (program.category.isNotBlank() || program.episodeNum.isNotBlank()) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          if (program.category.isNotBlank()) {
            Text(
              text = "${strings.epgCategoryLabel}: ${program.category}",
              style = MaterialTheme.typography.labelMedium,
              color = BroadcastTextSecondary,
            )
          }
          if (program.episodeNum.isNotBlank()) {
            Text(
              text = "${strings.epgEpisodeLabel}: ${program.episodeNum}",
              style = MaterialTheme.typography.labelMedium,
              color = BroadcastTextSecondary,
            )
          }
        }
      }

      if (program.description.isNotBlank()) {
        Text(
          text = program.description,
          style = MaterialTheme.typography.bodyMedium,
          color = BroadcastTextPrimary,
        )
      }

      Text(
        text = strings.epgPreRollHint,
        style = MaterialTheme.typography.labelSmall,
        color = BroadcastTextSecondary,
      )

      HorizontalDivider(color = BroadcastBorder)

      if (canPlayTimeshift) {
        SettingsTvActionButton(
          label = strings.epgWatchTimeshiftButton,
          onClick = onPlayTimeshift,
          iconVector = Icons.Rounded.PlayArrow,
          tone = SettingsButtonTone.AMBER,
          focusRequester = timeshiftRequester,
          modifier =
            Modifier
              .fillMaxWidth()
              .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                  when (event.key) {
                    Key.DirectionUp -> {
                      requestDialogFocus(closeRequester)
                      true
                    }
                    Key.DirectionDown -> {
                      requestDialogFocus(watchRequester)
                      true
                    }
                    Key.DirectionLeft -> {
                      requestDialogFocus(if (isRtl) recordRequester else watchRequester)
                      true
                    }
                    Key.DirectionRight -> {
                      requestDialogFocus(if (isRtl) watchRequester else recordRequester)
                      true
                    }
                    else -> false
                  }
                } else {
                  false
                }
              }
              .testTag("epg_details_timeshift_button"),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        SettingsTvActionButton(
          label = strings.epgTuneButton,
          onClick = onWatchLive,
          iconVector = Icons.Rounded.PlayArrow,
          tone = SettingsButtonTone.PRIMARY,
          focusRequester = watchRequester,
          modifier =
            Modifier
              .weight(1f)
              .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                  when (event.key) {
                    Key.DirectionLeft,
                    Key.DirectionRight -> {
                      requestDialogFocus(recordRequester)
                      true
                    }
                    Key.DirectionUp -> {
                      requestDialogFocus(if (canPlayTimeshift) timeshiftRequester else closeRequester)
                      true
                    }
                    Key.DirectionDown -> {
                      requestDialogFocus(dailyRequester)
                      true
                    }
                    else -> false
                  }
                } else {
                  false
                }
              }
              .testTag("epg_details_watch_button"),
        )

        SettingsTvActionButton(
          label = if (matchedSchedule != null) strings.epgCancelScheduleButton else strings.epgScheduleRecordButton,
          onClick = onToggleSchedule,
          tone = if (matchedSchedule != null) SettingsButtonTone.SECONDARY else SettingsButtonTone.DANGER,
          focusRequester = recordRequester,
          modifier =
            Modifier
              .weight(1f)
              .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                  when (event.key) {
                    Key.DirectionLeft,
                    Key.DirectionRight -> {
                      requestDialogFocus(watchRequester)
                      true
                    }
                    Key.DirectionUp -> {
                      requestDialogFocus(if (canPlayTimeshift) timeshiftRequester else closeRequester)
                      true
                    }
                    Key.DirectionDown -> {
                      requestDialogFocus(if (matchedRecording != null) deleteRequester else dailyRequester)
                      true
                    }
                    else -> false
                  }
                } else {
                  false
                }
              }
              .testTag("epg_details_record_button"),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        SettingsTvActionButton(
          label = if (hasDailyRule) strings.epgRemoveDailyButton else strings.epgDailyRecordButton,
          onClick = onToggleDaily,
          tone = if (hasDailyRule) SettingsButtonTone.EMERALD else SettingsButtonTone.SECONDARY,
          focusRequester = dailyRequester,
          modifier =
            Modifier
              .weight(1f)
              .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                  when (event.key) {
                    Key.DirectionLeft -> {
                      if (matchedRecording != null) {
                        requestDialogFocus(deleteRequester)
                      } else {
                        requestDialogFocus(if (isRtl) recordRequester else watchRequester)
                      }
                      true
                    }
                    Key.DirectionRight -> {
                      if (matchedRecording != null) {
                        requestDialogFocus(deleteRequester)
                      } else {
                        requestDialogFocus(if (isRtl) watchRequester else recordRequester)
                      }
                      true
                    }
                    Key.DirectionUp -> {
                      requestDialogFocus(watchRequester)
                      true
                    }
                    Key.DirectionDown -> true
                    else -> false
                  }
                } else {
                  false
                }
              }
              .testTag("epg_details_daily_button"),
        )

        if (matchedRecording != null) {
          SettingsTvActionButton(
            label = strings.actionDelete,
            onClick = { onDeleteRecording(matchedRecording.id) },
            iconVector = Icons.Rounded.Delete,
            tone = SettingsButtonTone.DANGER,
            focusRequester = deleteRequester,
            modifier =
              Modifier
                .onPreviewKeyEvent { event ->
                  if (event.type == KeyEventType.KeyDown) {
                    when (event.key) {
                      Key.DirectionLeft,
                      Key.DirectionRight -> {
                        requestDialogFocus(dailyRequester)
                        true
                      }
                      Key.DirectionUp -> {
                        requestDialogFocus(recordRequester)
                        true
                      }
                      Key.DirectionDown -> true
                      else -> false
                    }
                  } else {
                    false
                  }
                }
                .testTag("epg_details_delete_button"),
          )
        }
      }
    }
  }
}

internal fun isProgramWithinTimeshift(
  channel: Channel,
  program: EpgProgram,
  nowMillis: Long,
  activeChannelId: String?,
  activePlaybackProgress: PlaybackProgressState,
  channelTimeshiftWindowsMs: Map<String, Long>,
): Boolean {
  val windowMs =
    if (channel.id == activeChannelId && activePlaybackProgress.dvrWindowMs >= AppConstants.MIN_TIMESHIFT_WINDOW_MS) {
      activePlaybackProgress.dvrWindowMs
    } else {
      channelTimeshiftWindowsMs[channel.id] ?: 0L
    }
  if (windowMs < AppConstants.MIN_TIMESHIFT_WINDOW_MS) return false
  val windowStart =
    if (channel.id == activeChannelId && activePlaybackProgress.windowStartEpochMs > 0L) {
      activePlaybackProgress.windowStartEpochMs
    } else {
      nowMillis - windowMs
    }
  return program.startMillis < nowMillis && program.endMillis > windowStart
}
