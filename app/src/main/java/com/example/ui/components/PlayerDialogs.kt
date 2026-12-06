package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalAppStrings
import com.example.model.Channel
import com.example.model.ChannelEpg
import com.example.model.MediaTrackOption
import com.example.model.StreamTelemetry
import com.example.model.VideoQualityOption
import com.example.ui.OsdDialog
import com.example.ui.theme.BroadcastAmber
import com.example.ui.theme.BroadcastBorder
import com.example.ui.theme.BroadcastCardFocused
import com.example.ui.theme.BroadcastCrimson
import com.example.ui.theme.BroadcastEmerald
import com.example.ui.theme.BroadcastLiveDot
import com.example.ui.theme.BroadcastOrange
import com.example.ui.theme.BroadcastSurface
import com.example.ui.theme.BroadcastSurfaceElevated
import com.example.ui.theme.BroadcastTextPrimary
import com.example.ui.theme.BroadcastTextSecondary
import com.example.util.AppUpdateChecker
import com.example.util.AppUpdateInfo
import com.example.util.AppUpdateState
import kotlinx.coroutines.delay

@Composable
fun PlayerDialogsOverlay(
  activeDialog: OsdDialog,
  channel: Channel?,
  epg: ChannelEpg?,
  telemetry: StreamTelemetry,
  videoQualities: List<VideoQualityOption>,
  audioTracks: List<MediaTrackOption>,
  subtitleTracks: List<MediaTrackOption>,
  onSelectQuality: (VideoQualityOption) -> Unit,
  onSelectAudio: (MediaTrackOption) -> Unit,
  onSelectSubtitle: (MediaTrackOption) -> Unit,
  onDismiss: () -> Unit,
) {
  if (activeDialog == OsdDialog.NONE) return

  val strings = LocalAppStrings.current
  val language = LocalAppLanguage.current
  val primaryFocusRequester = remember { FocusRequester() }

  LaunchedEffect(activeDialog) {
    delay(16L)
    runCatching { primaryFocusRequester.requestFocus() }
  }

  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .background(Color.Black.copy(alpha = 0.68f))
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
          .widthIn(max = 500.dp)
          .clip(RoundedCornerShape(18.dp))
          .background(Color(0xF50E1014))
          .border(1.5.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = {},
          )
          .padding(18.dp)
          .testTag("player_osd_dialog"),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      val (titleText, iconPainter) =
        when (activeDialog) {
          OsdDialog.QUALITY -> strings.dialogQualityTitle to painterResource(R.drawable.ic_high_quality)
          OsdDialog.AUDIO -> strings.dialogAudioTitle to painterResource(R.drawable.ic_audiotrack)
          OsdDialog.SUBTITLES -> strings.dialogSubtitlesTitle to painterResource(R.drawable.ic_subtitles)
          OsdDialog.STREAM_INFO -> strings.dialogStreamInfoTitle to rememberVectorPainter(Icons.Rounded.Info)
          OsdDialog.NONE -> strings.dialogStreamInfoTitle to rememberVectorPainter(Icons.Rounded.Info)
        }

      DialogHeader(
        title = titleText,
        iconPainter = iconPainter,
        closeFocusRequester =
          if (activeDialog == OsdDialog.STREAM_INFO) primaryFocusRequester else null,
        onClose = onDismiss,
      )

      HorizontalDivider(color = BroadcastBorder)

      when (activeDialog) {
        OsdDialog.QUALITY -> {
          if (videoQualities.size <= 1) {
            if (videoQualities.size == 1) {
              OptionRow(
                label = videoQualities.first().label,
                isSelected = true,
                focusRequester = primaryFocusRequester,
                onClick = onDismiss,
              )
            }
            Text(
              text = strings.dialogNoQualities,
              style = MaterialTheme.typography.bodyMedium,
              color = BroadcastTextSecondary,
              modifier = Modifier.padding(vertical = 8.dp),
            )
            if (videoQualities.isEmpty()) {
              DialogActionCloseButton(
                focusRequester = primaryFocusRequester,
                onClick = onDismiss,
              )
            }
          } else {
            Column(
              verticalArrangement = Arrangement.spacedBy(8.dp),
              modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
              videoQualities.forEachIndexed { idx, quality ->
                val displayLabel =
                  if (quality.isAutoOption) strings.qualityAutoOption else quality.label
                OptionRow(
                  label = displayLabel,
                  isSelected = quality.isSelected,
                  focusRequester = if (idx == 0) primaryFocusRequester else null,
                  onClick = { onSelectQuality(quality) },
                )
              }
            }
          }
        }

        OsdDialog.AUDIO -> {
          if (audioTracks.isEmpty()) {
            Text(
              text = strings.dialogNoAudio,
              style = MaterialTheme.typography.bodyMedium,
              color = BroadcastTextSecondary,
              modifier = Modifier.padding(vertical = 12.dp),
            )
            DialogActionCloseButton(
              focusRequester = primaryFocusRequester,
              onClick = onDismiss,
            )
          } else {
            Column(
              verticalArrangement = Arrangement.spacedBy(8.dp),
              modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
              audioTracks.forEachIndexed { idx, track ->
                OptionRow(
                  label = track.label,
                  isSelected = track.isSelected,
                  focusRequester = if (idx == 0) primaryFocusRequester else null,
                  onClick = { onSelectAudio(track) },
                )
              }
            }
          }
        }

        OsdDialog.SUBTITLES -> {
          if (subtitleTracks.size <= 1) {
            Text(
              text = strings.dialogNoSubtitles,
              style = MaterialTheme.typography.bodyMedium,
              color = BroadcastTextSecondary,
              modifier = Modifier.padding(vertical = 8.dp),
            )
          }
          Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.verticalScroll(rememberScrollState()),
          ) {
            subtitleTracks.forEachIndexed { idx, track ->
              val label =
                if (track.isDisabledOption) strings.subtitleOffOption else track.label
              OptionRow(
                label = label,
                isSelected = track.isSelected,
                focusRequester = if (idx == 0) primaryFocusRequester else null,
                onClick = { onSelectSubtitle(track) },
              )
            }
          }
        }

        OsdDialog.STREAM_INFO -> {
          Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.verticalScroll(rememberScrollState()),
          ) {
            if (channel != null) {
              InfoKeyValue(strings.infoChannel, channel.displayName(language))
            }
            epg?.current?.let { cur ->
              InfoKeyValue(strings.infoCurrentProg, cur.title)
              if (cur.description.isNotBlank()) {
                Text(
                  text = cur.description,
                  style = MaterialTheme.typography.bodyMedium,
                  color = BroadcastTextSecondary,
                )
              }
            }
            epg?.next?.let { nxt ->
              InfoKeyValue(strings.infoNextProg, nxt.title)
            }
            HorizontalDivider(color = BroadcastBorder)
            InfoKeyValue(strings.infoResolution, telemetry.resolutionLabel, valueColor = Color.White)
            InfoKeyValue(strings.infoCodecs, "${telemetry.videoCodec} • ${telemetry.audioCodec}")
            InfoKeyValue(strings.infoBitrate, telemetry.bitrateLabel)
            InfoKeyValue(strings.infoFramerate, telemetry.frameRateLabel)
            InfoKeyValue(strings.infoBuffer, telemetry.bufferStateLabel)
            if (telemetry.streamUrl.isNotBlank()) {
              InfoKeyValue(strings.infoSource, telemetry.streamUrl)
            }
          }
        }

        OsdDialog.NONE -> Unit
      }
    }
  }
}

@Composable
fun ExitConfirmDialog(
  visible: Boolean,
  onConfirmExit: () -> Unit,
  onDismiss: () -> Unit,
) {
  if (!visible) return

  val strings = LocalAppStrings.current
  val stayFocusRequester = remember { FocusRequester() }

  LaunchedEffect(visible) {
    delay(16L)
    runCatching { stayFocusRequester.requestFocus() }
  }

  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .background(Color.Black.copy(alpha = 0.72f))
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
          .widthIn(max = 420.dp)
          .clip(RoundedCornerShape(18.dp))
          .background(Color(0xF70E1014))
          .border(1.5.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = {},
          )
          .padding(20.dp)
          .testTag("exit_confirm_dialog"),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ExitToApp,
          contentDescription = null,
          tint = Color.White,
          modifier = Modifier.size(24.dp),
        )
        Text(
          text = strings.exitDialogTitle,
          style = MaterialTheme.typography.titleLarge,
          color = Color.White,
          fontWeight = FontWeight.Bold,
        )
      }

      Text(
        text = strings.exitDialogMessage,
        style = MaterialTheme.typography.bodyMedium,
        color = BroadcastTextSecondary,
      )

      Spacer(modifier = Modifier.height(4.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        var stayFocused by remember { mutableStateOf(false) }
        Surface(
          onClick = onDismiss,
          shape = RoundedCornerShape(12.dp),
          color = if (stayFocused) Color.White else BroadcastSurfaceElevated,
          border = BorderStroke(if (stayFocused) 2.dp else 1.dp, if (stayFocused) Color.White else BroadcastBorder),
          modifier =
            Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .height(46.dp)
              .focusRequester(stayFocusRequester)
              .onFocusChanged { stayFocused = it.isFocused }
              .testTag("exit_dialog_stay_button"),
        ) {
          Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Text(
              text = strings.exitCancelButton,
              style = MaterialTheme.typography.labelMedium,
              color = if (stayFocused) Color(0xFF090A0D) else Color.White,
              fontWeight = FontWeight.Bold,
            )
          }
        }

        var exitFocused by remember { mutableStateOf(false) }
        Surface(
          onClick = onConfirmExit,
          shape = RoundedCornerShape(12.dp),
          color = if (exitFocused) BroadcastLiveDot else BroadcastSurfaceElevated,
          border = BorderStroke(if (exitFocused) 2.dp else 1.dp, if (exitFocused) Color.White else BroadcastLiveDot.copy(alpha = 0.6f)),
          modifier =
            Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .height(46.dp)
              .onFocusChanged { exitFocused = it.isFocused }
              .testTag("exit_dialog_confirm_button"),
        ) {
          Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Text(
              text = strings.exitConfirmButton,
              style = MaterialTheme.typography.labelMedium,
              color = Color.White,
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }
    }
  }
}

@Composable
fun StartupUpdateDialog(
  visible: Boolean,
  updateState: AppUpdateState,
  onStartUpdate: (AppUpdateInfo) -> Unit,
  onRetryInstallPendingApk: () -> Unit,
  onUninstallCurrentApp: () -> Unit,
  onOpenUpdateUrl: (String) -> Unit,
  onIgnore: () -> Unit,
) {
  if (!visible) return

  val updateInfo: AppUpdateInfo? =
    when (updateState) {
      is AppUpdateState.Available -> updateState.info
      is AppUpdateState.Downloading -> updateState.info
      is AppUpdateState.ReadyToInstall -> updateState.info
      else -> null
    }
  if (updateInfo == null && updateState !is AppUpdateState.Error) return

  val strings = LocalAppStrings.current
  val primaryRequester = remember { FocusRequester() }
  val secondaryRequester = remember { FocusRequester() }
  val ignoreRequester = remember { FocusRequester() }
  val closeRequester = remember { FocusRequester() }

  val hasPrimaryAction =
    updateState is AppUpdateState.Available ||
      updateState is AppUpdateState.ReadyToInstall ||
      (updateState is AppUpdateState.Error && updateState.isSignatureMismatch)
  val hasSecondaryAction = updateState is AppUpdateState.Error

  LaunchedEffect(visible, updateState::class) {
    delay(24L)
    runCatching {
      when {
        hasPrimaryAction -> primaryRequester.requestFocus()
        hasSecondaryAction -> secondaryRequester.requestFocus()
        else -> ignoreRequester.requestFocus()
      }
    }
  }

  val actionRowRequesters =
    buildList {
      if (hasPrimaryAction) add(primaryRequester)
      if (hasSecondaryAction) add(secondaryRequester)
      add(ignoreRequester)
    }

  fun moveInActionRow(current: FocusRequester, step: Int) {
    val idx = actionRowRequesters.indexOf(current)
    if (idx < 0 || actionRowRequesters.size <= 1) return
    val nextIdx = (idx + step + actionRowRequesters.size) % actionRowRequesters.size
    runCatching { actionRowRequesters[nextIdx].requestFocus() }
  }

  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .background(Color.Black.copy(alpha = 0.72f))
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          onClick = onIgnore,
        )
        .padding(20.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .widthIn(max = 490.dp)
          .heightIn(max = 520.dp)
          .clip(RoundedCornerShape(18.dp))
          .background(Color(0xF70E1014))
          .border(1.5.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = {},
          )
          .padding(18.dp)
          .testTag("startup_update_dialog"),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      // Header row with title, version badge, and close button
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
          Box(
            modifier =
              Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(BroadcastEmerald.copy(alpha = 0.16f))
                .border(1.dp, BroadcastEmerald.copy(alpha = 0.65f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.Refresh,
              contentDescription = null,
              tint = BroadcastEmerald,
              modifier = Modifier.size(20.dp),
            )
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = strings.startupUpdateTitle,
              style = MaterialTheme.typography.titleMedium,
              color = Color.White,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (updateInfo != null) {
              Text(
                text = strings.startupUpdateVersionBadge(BuildConfig.VERSION_NAME, updateInfo.latestVersion),
                style = MaterialTheme.typography.labelMedium,
                color = BroadcastOrange,
                fontWeight = FontWeight.SemiBold,
              )
            }
          }
        }

        var closeFocused by remember { mutableStateOf(false) }
        Surface(
          onClick = onIgnore,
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
                    Key.DirectionDown,
                    Key.DirectionLeft,
                    Key.DirectionRight -> {
                      runCatching {
                        (actionRowRequesters.firstOrNull() ?: ignoreRequester).requestFocus()
                      }
                      true
                    }
                    else -> false
                  }
                } else {
                  false
                }
              }
              .testTag("startup_update_close_button"),
        ) {
          Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = strings.actionClose,
              tint = if (closeFocused) Color(0xFF090A0D) else BroadcastTextPrimary,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }

      HorizontalDivider(color = BroadcastBorder)

      // Release features summary
      if (updateInfo != null) {
        Text(
          text = strings.startupUpdateFeaturesLabel,
          style = MaterialTheme.typography.labelLarge,
          color = BroadcastTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Box(
          modifier =
            Modifier
              .fillMaxWidth()
              .heightIn(min = 68.dp, max = 148.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(BroadcastSurface)
              .border(1.dp, BroadcastBorder, RoundedCornerShape(12.dp))
              .padding(12.dp)
              .verticalScroll(rememberScrollState()),
        ) {
          Text(
            text = updateInfo.releaseNotes.trim().ifBlank { strings.startupUpdateFallbackFeatures },
            style = MaterialTheme.typography.bodySmall,
            color = BroadcastTextPrimary,
            modifier = Modifier.testTag("startup_update_release_notes"),
          )
        }
      }

      // Download progress / ReadyToInstall / Error status
      when (updateState) {
        is AppUpdateState.Downloading -> {
          Text(
            text =
              strings.updateDownloadingProgress(
                updateState.progressPercent,
                updateState.downloadedMb,
                updateState.totalMb,
              ),
            style = MaterialTheme.typography.bodySmall,
            color = BroadcastEmerald,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.testTag("startup_update_downloading_text"),
          )
          if (updateState.progressPercent > 0) {
            LinearProgressIndicator(
              progress = { (updateState.progressPercent / 100f).coerceIn(0f, 1f) },
              modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
              color = BroadcastEmerald,
              trackColor = BroadcastBorder,
            )
          } else {
            LinearProgressIndicator(
              modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
              color = BroadcastEmerald,
              trackColor = BroadcastBorder,
            )
          }
        }
        is AppUpdateState.ReadyToInstall -> {
          Text(
            text =
              if (updateState.needsInstallPermission) strings.updateAllowUnknownSourcesButton
              else strings.updateInstallFailedHint,
            style = MaterialTheme.typography.labelMedium,
            color = BroadcastAmber,
          )
        }
        is AppUpdateState.Error -> {
          Text(
            text =
              if (updateState.isSignatureMismatch) strings.updateSignatureMismatchHint
              else updateState.message.ifBlank { strings.updateCheckFailed },
            style = MaterialTheme.typography.bodySmall,
            color = if (updateState.isSignatureMismatch) BroadcastAmber else BroadcastCrimson,
          )
        }
        else -> Unit
      }

      // Persistent availability note when user ignores
      Text(
        text = strings.startupUpdateAlwaysInSettingsHint,
        style = MaterialTheme.typography.labelSmall,
        color = BroadcastTextSecondary,
        modifier = Modifier.testTag("startup_update_ignore_hint"),
      )

      Spacer(modifier = Modifier.height(2.dp))

      // Action buttons row (Update App / Install / Uninstall + Ignore)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        when (updateState) {
          is AppUpdateState.Available -> {
            StartupUpdateDialogButton(
              label = strings.startupUpdateNowButton,
              onClick = {
                if (updateState.info.isDirectApk) {
                  onStartUpdate(updateState.info)
                } else {
                  onOpenUpdateUrl(updateState.info.downloadUrl)
                }
              },
              isPrimary = true,
              focusRequester = primaryRequester,
              onMoveLeft = { moveInActionRow(primaryRequester, -1) },
              onMoveRight = { moveInActionRow(primaryRequester, +1) },
              onMoveUp = { runCatching { closeRequester.requestFocus() } },
              modifier = Modifier.weight(1.25f).testTag("startup_update_now_button"),
            )
          }
          is AppUpdateState.ReadyToInstall -> {
            StartupUpdateDialogButton(
              label =
                if (updateState.needsInstallPermission) strings.updateAllowUnknownSourcesButton
                else strings.updateInstallNowButton,
              onClick = onRetryInstallPendingApk,
              isPrimary = true,
              focusRequester = primaryRequester,
              onMoveLeft = { moveInActionRow(primaryRequester, -1) },
              onMoveRight = { moveInActionRow(primaryRequester, +1) },
              onMoveUp = { runCatching { closeRequester.requestFocus() } },
              modifier = Modifier.weight(1.25f).testTag("startup_update_install_button"),
            )
          }
          is AppUpdateState.Error -> {
            if (updateState.isSignatureMismatch) {
              StartupUpdateDialogButton(
                label = strings.updateUninstallOldButton,
                onClick = onUninstallCurrentApp,
                isPrimary = false,
                iconVector = Icons.Rounded.Delete,
                isAmber = true,
                focusRequester = primaryRequester,
                onMoveLeft = { moveInActionRow(primaryRequester, -1) },
                onMoveRight = { moveInActionRow(primaryRequester, +1) },
                onMoveUp = { runCatching { closeRequester.requestFocus() } },
                modifier = Modifier.weight(1.2f).testTag("startup_update_uninstall_button"),
              )
            }
            StartupUpdateDialogButton(
              label = strings.updateDownloadButton,
              onClick = { onOpenUpdateUrl(AppUpdateChecker.GITHUB_RELEASES_PAGE_URL) },
              isPrimary = !updateState.isSignatureMismatch,
              focusRequester = secondaryRequester,
              onMoveLeft = { moveInActionRow(secondaryRequester, -1) },
              onMoveRight = { moveInActionRow(secondaryRequester, +1) },
              onMoveUp = { runCatching { closeRequester.requestFocus() } },
              modifier = Modifier.weight(1f).testTag("startup_update_releases_button"),
            )
          }
          is AppUpdateState.Downloading -> Unit
          else -> Unit
        }

        StartupUpdateDialogButton(
          label = strings.startupUpdateIgnoreButton,
          onClick = onIgnore,
          isPrimary = false,
          focusRequester = ignoreRequester,
          onMoveLeft = { moveInActionRow(ignoreRequester, -1) },
          onMoveRight = { moveInActionRow(ignoreRequester, +1) },
          onMoveUp = { runCatching { closeRequester.requestFocus() } },
          modifier = Modifier.weight(1f).testTag("startup_update_ignore_button"),
        )
      }
    }
  }
}

@Composable
private fun StartupUpdateDialogButton(
  label: String,
  onClick: () -> Unit,
  isPrimary: Boolean,
  focusRequester: FocusRequester,
  onMoveLeft: () -> Unit,
  onMoveRight: () -> Unit,
  onMoveUp: () -> Unit,
  modifier: Modifier = Modifier,
  isAmber: Boolean = false,
  iconVector: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
  var isFocused by remember { mutableStateOf(false) }
  val containerColor =
    when {
      isFocused && isPrimary -> BroadcastEmerald
      isFocused && isAmber -> BroadcastAmber
      isFocused -> Color.White
      isPrimary -> Color(0xFF102A22)
      isAmber -> Color(0xFF2A1F0D)
      else -> BroadcastSurfaceElevated
    }
  val borderColor =
    when {
      isFocused -> Color.White
      isPrimary -> BroadcastEmerald
      isAmber -> BroadcastAmber
      else -> BroadcastBorder
    }
  val contentColor =
    when {
      isFocused && !isPrimary && !isAmber -> Color(0xFF090A0D)
      isFocused && (isPrimary || isAmber) -> Color(0xFF090A0D)
      else -> Color.White
    }

  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(12.dp),
    color = containerColor,
    border = BorderStroke(if (isFocused) 2.dp else 1.5.dp, borderColor),
    modifier =
      modifier
        .minimumInteractiveComponentSize()
        .height(48.dp)
        .focusRequester(focusRequester)
        .onFocusChanged { isFocused = it.isFocused }
        .onPreviewKeyEvent { event ->
          if (event.type == KeyEventType.KeyDown) {
            when (event.key) {
              Key.DirectionLeft -> {
                onMoveLeft()
                true
              }
              Key.DirectionRight -> {
                onMoveRight()
                true
              }
              Key.DirectionUp -> {
                onMoveUp()
                true
              }
              Key.DirectionDown -> true
              else -> false
            }
          } else {
            false
          }
        },
  ) {
    Row(
      modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
    ) {
      if (iconVector != null) {
        Icon(
          imageVector = iconVector,
          contentDescription = null,
          tint = contentColor,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.size(6.dp))
      }
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = contentColor,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun DialogHeader(
  title: String,
  iconPainter: Painter,
  closeFocusRequester: FocusRequester?,
  onClose: () -> Unit,
) {
  val strings = LocalAppStrings.current
  var closeFocused by remember { mutableStateOf(false) }

  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        painter = iconPainter,
        contentDescription = null,
        tint = Color.White,
        modifier = Modifier.size(22.dp),
      )
      Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        color = BroadcastTextPrimary,
        fontWeight = FontWeight.Bold,
      )
    }

    Surface(
      onClick = onClose,
      shape = RoundedCornerShape(10.dp),
      color = if (closeFocused) Color.White else BroadcastSurfaceElevated,
      border = BorderStroke(1.5.dp, if (closeFocused) Color.White else BroadcastBorder),
      modifier =
        Modifier
          .minimumInteractiveComponentSize()
          .size(44.dp)
          .then(if (closeFocusRequester != null) Modifier.focusRequester(closeFocusRequester) else Modifier)
          .onFocusChanged { closeFocused = it.isFocused }
          .testTag("dialog_close_button"),
    ) {
      Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
        Icon(
          imageVector = Icons.Rounded.Close,
          contentDescription = strings.actionClose,
          tint = if (closeFocused) Color(0xFF090A0D) else BroadcastTextPrimary,
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}

@Composable
private fun OptionRow(
  label: String,
  isSelected: Boolean,
  focusRequester: FocusRequester?,
  onClick: () -> Unit,
) {
  var isFocused by remember { mutableStateOf(false) }

  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(12.dp),
    color =
      when {
        isFocused -> Color.White
        isSelected -> BroadcastCardFocused
        else -> BroadcastSurfaceElevated
      },
    border =
      BorderStroke(
        width = if (isFocused || isSelected) 1.5.dp else 1.dp,
        color = if (isFocused) Color.White else if (isSelected) Color.White.copy(alpha = 0.65f) else BroadcastBorder,
      ),
    modifier =
      Modifier
        .fillMaxWidth()
        .minimumInteractiveComponentSize()
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .onFocusChanged { isFocused = it.isFocused },
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.bodyLarge,
        color = if (isFocused) Color(0xFF090A0D) else BroadcastTextPrimary,
        fontWeight = if (isFocused || isSelected) FontWeight.Bold else FontWeight.Normal,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      if (isSelected) {
        Icon(
          imageVector = Icons.Rounded.CheckCircle,
          contentDescription = null,
          tint = if (isFocused) Color(0xFF090A0D) else BroadcastEmerald,
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}

@Composable
private fun DialogActionCloseButton(
  focusRequester: FocusRequester,
  onClick: () -> Unit,
) {
  val strings = LocalAppStrings.current
  var isFocused by remember { mutableStateOf(false) }
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(12.dp),
    color = if (isFocused) Color.White else BroadcastSurfaceElevated,
    border = BorderStroke(1.5.dp, if (isFocused) Color.White else BroadcastBorder),
    modifier =
      Modifier
        .fillMaxWidth()
        .minimumInteractiveComponentSize()
        .height(48.dp)
        .focusRequester(focusRequester)
        .onFocusChanged { isFocused = it.isFocused },
  ) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
      Text(
        text = strings.actionClose,
        style = MaterialTheme.typography.labelMedium,
        color = if (isFocused) Color(0xFF090A0D) else Color.White,
        fontWeight = FontWeight.Bold,
      )
    }
  }
}

@Composable
private fun InfoKeyValue(
  label: String,
  value: String,
  valueColor: Color = BroadcastTextPrimary,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.Top,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = BroadcastTextSecondary,
      modifier = Modifier.padding(end = 12.dp),
    )
    Text(
      text = value,
      style = MaterialTheme.typography.bodyMedium,
      color = valueColor,
      fontWeight = FontWeight.SemiBold,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
