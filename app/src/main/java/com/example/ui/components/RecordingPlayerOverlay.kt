package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalAppStrings
import com.example.model.Channel
import com.example.model.EpgTimeFormatter
import com.example.model.EpgTimeZoneMode
import com.example.model.RecordingItem
import com.example.player.PlaybackProgressState
import com.example.ui.theme.BroadcastAmber
import com.example.ui.theme.BroadcastBorder
import com.example.ui.theme.BroadcastCardFocused
import com.example.ui.theme.BroadcastCrimson
import com.example.ui.theme.BroadcastSurface
import com.example.ui.theme.BroadcastSurfaceElevated
import com.example.ui.theme.BroadcastSurfaceGlass
import com.example.ui.theme.BroadcastTextPrimary
import com.example.ui.theme.BroadcastTextSecondary
import com.example.util.RecordingThumbnailExtractor
import com.example.util.UiSoundEffects
import java.io.File
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun RecordingPlayerOverlay(
  recording: RecordingItem?,
  channels: List<Channel>,
  isPlaying: Boolean,
  controlsVisible: Boolean,
  playbackProgress: PlaybackProgressState,
  epgTimeZoneMode: EpgTimeZoneMode,
  showTopIcons: Boolean = true,
  primaryFocusRequester: FocusRequester,
  onToggleControls: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onSeekBy: (Long) -> Unit,
  onSeekTo: (Long) -> Unit,
  onDeleteRecording: (String) -> Unit,
  onBackToRecordings: () -> Unit,
  onUserInteraction: () -> Unit = {},
  onDeleteModalVisibilityChanged: (Boolean) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  if (recording == null) return

  val context = LocalContext.current
  val strings = LocalAppStrings.current
  val language = LocalAppLanguage.current
  var thumbnailPath by remember(recording.id) { mutableStateOf<String?>(null) }
  var showDeleteConfirm by remember(recording.id) { mutableStateOf(false) }
  val seekBarFocusRequester = remember { FocusRequester() }

  LaunchedEffect(showDeleteConfirm) {
    onDeleteModalVisibilityChanged(showDeleteConfirm)
  }

  LaunchedEffect(recording.id, recording.filePath) {
    thumbnailPath =
      RecordingThumbnailExtractor.getOrExtractThumbnailPath(
        context = context,
        recording = recording,
      )
  }

  LaunchedEffect(controlsVisible, showDeleteConfirm) {
    if (controlsVisible && !showDeleteConfirm) {
      delay(24L)
      runCatching { primaryFocusRequester.requestFocus() }
    }
  }

  val matchedChannel =
    remember(recording.channelId, channels) {
      channels.firstOrNull { it.id == recording.channelId }
    }
  val channelName =
    if (language == AppLanguage.ARABIC) {
      recording.channelNameAr.ifBlank { recording.channelNameEn }
    } else {
      recording.channelNameEn.ifBlank { recording.channelNameAr }
    }
  val programTitle = recording.programTitle.ifBlank { channelName }
  val totalMs = playbackProgress.durationMs.takeIf { it > 0L } ?: recording.durationMillis.coerceAtLeast(1_000L)
  val positionMs = playbackProgress.positionMs.coerceIn(0L, totalMs)
  val sliderFraction = (positionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          onClick = onToggleControls,
        )
        .testTag("recording_player_overlay"),
  ) {
    // Subtle extracted video frame backdrop when paused so user gets a rich preview card even between frames
    if (!isPlaying && !thumbnailPath.isNullOrBlank()) {
      AsyncImage(
        model =
          ImageRequest.Builder(context)
            .data(File(thumbnailPath!!))
            .crossfade(false)
            .build(),
        contentDescription = programTitle,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize().alpha(0.32f),
      )
    }

    AnimatedVisibility(
      visible = controlsVisible,
      enter = fadeIn(tween(120)),
      exit = fadeOut(tween(120)),
      modifier = Modifier.fillMaxSize(),
    ) {
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .background(
              Brush.verticalGradient(
                colors =
                  listOf(
                    Color.Black.copy(alpha = 0.65f),
                    Color.Transparent,
                    Color.Black.copy(alpha = 0.88f),
                  ),
              )
            ),
      ) {
        // Top Header Bar: Recording Badge + Channel Logo + Back Button (gated by Player Top Icons setting)
        if (showTopIcons) {
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              modifier =
                Modifier
                  .clip(RoundedCornerShape(14.dp))
                  .background(BroadcastSurfaceGlass)
                  .border(1.dp, BroadcastBorder, RoundedCornerShape(14.dp))
                  .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
              Box(
                modifier =
                  Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(BroadcastAmber)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
              ) {
                Text(
                  text = strings.playingRecordingBadge,
                  style = MaterialTheme.typography.labelSmall,
                  color = Color(0xFF090A0D),
                  fontWeight = FontWeight.ExtraBold,
                )
              }
              Text(
                text = channelName,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = EpgTimeFormatter.formatDateTime(recording.startMillis, epgTimeZoneMode),
                style = MaterialTheme.typography.labelMedium,
                color = BroadcastTextSecondary,
              )
            }

            RecordingControlPill(
              testTag = "recording_top_back_button",
              iconPainter = rememberVectorPainter(Icons.Rounded.Close),
              label = strings.recPlayerBackToList,
              focusRequester = null,
              onFocused = onUserInteraction,
              onClick = {
                onUserInteraction()
                onBackToRecordings()
              },
            )
          }
        }

        // Bottom Standalone Recording Player Controls Card
        BoxWithConstraints(
          modifier =
            Modifier
              .fillMaxWidth()
              .align(Alignment.BottomCenter)
              .windowInsetsPadding(WindowInsets.navigationBars)
              .padding(horizontal = 16.dp, vertical = 14.dp),
          contentAlignment = Alignment.BottomCenter,
        ) {
          val isCompact = maxWidth < 600.dp
          Column(
            modifier =
              Modifier
                .fillMaxWidth(if (isCompact) 0.98f else 0.78f)
                .widthIn(min = 300.dp, max = 720.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(BroadcastSurfaceGlass)
                .border(1.dp, BroadcastBorder, RoundedCornerShape(20.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              // Thumbnail preview + Channel logo badge overlay
              Box(modifier = Modifier.size(width = if (isCompact) 76.dp else 96.dp, height = if (isCompact) 52.dp else 64.dp)) {
                Box(
                  modifier =
                    Modifier
                      .fillMaxSize()
                      .clip(RoundedCornerShape(10.dp))
                      .background(BroadcastSurfaceElevated)
                      .border(1.dp, BroadcastBorder, RoundedCornerShape(10.dp)),
                  contentAlignment = Alignment.Center,
                ) {
                  if (!thumbnailPath.isNullOrBlank()) {
                    AsyncImage(
                      model = ImageRequest.Builder(context).data(File(thumbnailPath!!)).build(),
                      contentDescription = programTitle,
                      contentScale = ContentScale.Crop,
                      modifier = Modifier.fillMaxSize(),
                    )
                  } else {
                    ChannelLogoBadge(
                      logoUrl = matchedChannel?.logoUrl.orEmpty(),
                      channelName = channelName,
                      size = if (isCompact) 44.dp else 52.dp,
                      isCircular = false,
                      isHighlighted = true,
                    )
                  }
                }
                if (!thumbnailPath.isNullOrBlank()) {
                  ChannelLogoBadge(
                    logoUrl = matchedChannel?.logoUrl.orEmpty(),
                    channelName = channelName,
                    size = 24.dp,
                    isCircular = true,
                    isHighlighted = true,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp),
                  )
                }
              }

              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                Text(
                  text = programTitle,
                  style = if (isCompact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                  color = BroadcastTextPrimary,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Text(
                    text = channelName,
                    style = MaterialTheme.typography.labelMedium,
                    color = BroadcastAmber,
                    fontWeight = FontWeight.SemiBold,
                  )
                  Text(
                    text = "• ${formatRecordingDuration(totalMs)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = BroadcastTextSecondary,
                  )
                  if (recording.qualityLabel.isNotBlank()) {
                    Box(
                      modifier =
                        Modifier
                          .clip(RoundedCornerShape(6.dp))
                          .background(BroadcastSurfaceElevated)
                          .border(1.dp, BroadcastBorder, RoundedCornerShape(6.dp))
                          .padding(horizontal = 6.dp, vertical = 1.dp),
                    ) {
                      Text(
                        text = recording.qualityLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                      )
                    }
                  }
                }
              }
            }

            // Remote-Focusable Seekbar + Elapsed / Total Time
            var isSeekFocused by remember { mutableStateOf(false) }
            Column(
              verticalArrangement = Arrangement.spacedBy(4.dp),
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(12.dp))
                  .background(
                    if (isSeekFocused) Color.White.copy(alpha = 0.14f) else Color.Transparent
                  )
                  .border(
                    width = if (isSeekFocused) 1.5.dp else 0.dp,
                    color = if (isSeekFocused) BroadcastAmber else Color.Transparent,
                    shape = RoundedCornerShape(12.dp),
                  )
                  .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
              Slider(
                value = sliderFraction,
                onValueChange = { fraction ->
                  onUserInteraction()
                  onSeekTo((fraction * totalMs).toLong().coerceIn(0L, totalMs))
                },
                colors =
                  SliderDefaults.colors(
                    thumbColor = if (isSeekFocused) BroadcastAmber else Color.White,
                    activeTrackColor = BroadcastAmber,
                    inactiveTrackColor = BroadcastBorder,
                  ),
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .focusRequester(seekBarFocusRequester)
                    .focusProperties { down = primaryFocusRequester }
                    .onFocusChanged {
                      if (it.isFocused && !isSeekFocused) {
                        UiSoundEffects.playFocusTick()
                      }
                      isSeekFocused = it.isFocused
                      if (it.isFocused) onUserInteraction()
                    }
                    .onPreviewKeyEvent { event ->
                      if (event.type == KeyEventType.KeyDown) {
                        when (event.key) {
                          Key.DirectionLeft -> {
                            onUserInteraction()
                            onSeekBy(-15_000L)
                            true
                          }
                          Key.DirectionRight -> {
                            onUserInteraction()
                            onSeekBy(15_000L)
                            true
                          }
                          Key.DirectionDown -> {
                            runCatching { primaryFocusRequester.requestFocus() }
                            true
                          }
                          else -> false
                        }
                      } else {
                        false
                      }
                    }
                    .focusable()
                    .testTag("recording_seek_slider"),
              )
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = formatRecordingDuration(positionMs),
                  style = MaterialTheme.typography.labelSmall,
                  color = if (isSeekFocused) BroadcastAmber else BroadcastTextPrimary,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = formatRecordingDuration(totalMs),
                  style = MaterialTheme.typography.labelSmall,
                  color = BroadcastTextSecondary,
                )
              }
            }

            // Action Buttons: -15s, Play/Pause, +15s, Delete, Back to Recordings
            Row(
              modifier = Modifier.fillMaxWidth().focusGroup(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              RecordingControlPill(
                testTag = "recording_rewind_button",
                iconPainter = painterResource(R.drawable.ic_fast_rewind),
                label = strings.recPlayerRewind15s,
                focusRequester = null,
                upFocusRequester = seekBarFocusRequester,
                onFocused = onUserInteraction,
                onClick = {
                  onUserInteraction()
                  onSeekBy(-15_000L)
                },
              )
              RecordingControlPill(
                testTag = "recording_play_pause_button",
                iconPainter =
                  if (isPlaying) painterResource(R.drawable.ic_pause)
                  else rememberVectorPainter(Icons.Rounded.PlayArrow),
                label = if (isPlaying) strings.actionPause else strings.actionPlay,
                isHighlighted = true,
                focusRequester = primaryFocusRequester,
                upFocusRequester = seekBarFocusRequester,
                onFocused = onUserInteraction,
                onClick = {
                  onUserInteraction()
                  onTogglePlayPause()
                },
              )
              RecordingControlPill(
                testTag = "recording_forward_button",
                iconPainter = painterResource(R.drawable.ic_fast_forward),
                label = strings.recPlayerForward15s,
                focusRequester = null,
                upFocusRequester = seekBarFocusRequester,
                onFocused = onUserInteraction,
                onClick = {
                  onUserInteraction()
                  onSeekBy(15_000L)
                },
              )
              Spacer(modifier = Modifier.weight(1f))
              RecordingControlPill(
                testTag = "recording_delete_button",
                iconPainter = rememberVectorPainter(Icons.Rounded.Delete),
                label = strings.actionDelete,
                highlightTint = BroadcastCrimson,
                focusRequester = null,
                upFocusRequester = seekBarFocusRequester,
                onFocused = onUserInteraction,
                onClick = {
                  onUserInteraction()
                  showDeleteConfirm = true
                },
              )
              RecordingControlPill(
                testTag = "recording_back_to_list_button",
                iconPainter = painterResource(R.drawable.ic_playlist_play),
                label = strings.recPlayerBackToList,
                focusRequester = null,
                upFocusRequester = seekBarFocusRequester,
                onFocused = onUserInteraction,
                onClick = {
                  onUserInteraction()
                  onBackToRecordings()
                },
              )
            }
          }
        }
      }
    }

    if (showTopIcons && !controlsVisible && !showDeleteConfirm) {
      Box(
        modifier =
          Modifier
            .align(Alignment.TopEnd)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp)
            .clip(RoundedCornerShape(50))
            .background(BroadcastSurfaceGlass)
            .border(1.dp, BroadcastBorder, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp),
      ) {
        Text(
          text = "${strings.playingRecordingBadge} • ${strings.recPlayerShowControls}",
          style = MaterialTheme.typography.labelSmall,
          color = Color.White,
        )
      }
    }

    if (showDeleteConfirm) {
      val confirmFocus = remember { FocusRequester() }
      LaunchedEffect(Unit) {
        delay(20L)
        runCatching { confirmFocus.requestFocus() }
      }
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
              onClick = { showDeleteConfirm = false },
            )
            .padding(20.dp),
        contentAlignment = Alignment.Center,
      ) {
        Column(
          modifier =
            Modifier
              .fillMaxWidth()
              .widthIn(max = 420.dp)
              .clip(RoundedCornerShape(18.dp))
              .background(BroadcastSurface)
              .border(1.5.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
              .padding(20.dp)
              .testTag("recording_delete_confirm_dialog"),
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Text(
            text = strings.recPlayerDeleteConfirm,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = programTitle,
            style = MaterialTheme.typography.bodyMedium,
            color = BroadcastTextSecondary,
          )
          Row(
            modifier = Modifier.fillMaxWidth().focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            OutlinedButton(
              onClick = { showDeleteConfirm = false },
              border = BorderStroke(1.5.dp, BroadcastBorder),
              modifier = Modifier.weight(1f).minimumInteractiveComponentSize().focusRequester(confirmFocus),
            ) {
              Text(strings.actionCancel, color = Color.White)
            }
            Button(
              onClick = {
                showDeleteConfirm = false
                onDeleteRecording(recording.id)
              },
              colors = ButtonDefaults.buttonColors(containerColor = BroadcastCrimson, contentColor = Color.White),
              modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("recording_confirm_delete_btn"),
            ) {
              Text(strings.actionDelete, color = Color.White, fontWeight = FontWeight.Bold)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun RecordingControlPill(
  testTag: String,
  iconPainter: Painter,
  label: String,
  isHighlighted: Boolean = false,
  highlightTint: Color = Color.White,
  focusRequester: FocusRequester?,
  upFocusRequester: FocusRequester? = null,
  onFocused: () -> Unit = {},
  onClick: () -> Unit,
) {
  var isFocused by remember { mutableStateOf(false) }

  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color =
      when {
        isFocused -> Color.White
        isHighlighted -> BroadcastCardFocused
        else -> BroadcastSurfaceElevated
      },
    border =
      BorderStroke(
        width = if (isFocused) 2.dp else 1.dp,
        color =
          when {
            isFocused -> Color.White
            highlightTint != Color.White -> highlightTint.copy(alpha = 0.7f)
            else -> BroadcastBorder
          },
      ),
    modifier =
      Modifier
        .minimumInteractiveComponentSize()
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .then(if (upFocusRequester != null) Modifier.focusProperties { up = upFocusRequester } else Modifier)
        .onFocusChanged {
          if (it.isFocused && !isFocused) {
            UiSoundEffects.playFocusTick()
          }
          isFocused = it.isFocused
          if (it.isFocused) onFocused()
        }
        .testTag(testTag),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Icon(
        painter = iconPainter,
        contentDescription = label,
        tint =
          when {
            isFocused -> Color(0xFF090A0D)
            highlightTint != Color.White -> highlightTint
            else -> Color.White
          },
        modifier = Modifier.size(17.dp),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = if (isFocused) Color(0xFF090A0D) else Color.White,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
      )
    }
  }
}

internal fun formatRecordingDuration(durationMs: Long): String {
  val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
  val hours = totalSec / 3600L
  val minutes = (totalSec % 3600L) / 60L
  val secs = totalSec % 60L
  return if (hours > 0L) {
    String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
  } else {
    String.format(Locale.US, "%02d:%02d", minutes, secs)
  }
}
