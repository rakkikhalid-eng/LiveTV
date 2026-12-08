package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalAppStrings
import com.example.model.AlJazeera360AccountState
import com.example.model.CatchupChannelSource
import com.example.model.CatchupEpisode
import com.example.model.CatchupShow
import com.example.player.PlaybackProgressState
import com.example.ui.theme.BroadcastAmber
import com.example.ui.theme.BroadcastBackground
import com.example.ui.theme.BroadcastBorder
import com.example.ui.theme.BroadcastCardFocused
import com.example.ui.theme.BroadcastCrimson
import com.example.ui.theme.BroadcastEmerald
import com.example.ui.theme.BroadcastSurface
import com.example.ui.theme.BroadcastSurfaceElevated
import com.example.ui.theme.BroadcastSurfaceGlass
import com.example.ui.theme.BroadcastTextPrimary
import com.example.ui.theme.BroadcastTextSecondary
import com.example.util.UiSoundEffects
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun CatchupScreenOverlay(
  visible: Boolean,
  channels: List<CatchupChannelSource>,
  selectedChannelId: String,
  shows: List<CatchupShow>,
  selectedShowId: String,
  episodes: List<CatchupEpisode>,
  isLoadingShows: Boolean,
  isLoadingEpisodes: Boolean,
  isResolvingEpisode: Boolean,
  resolvingEpisodeId: String?,
  errorHint: String?,
  accountState: AlJazeera360AccountState,
  isAccountDialogVisible: Boolean,
  isSigningInAccount: Boolean,
  accountErrorMessage: String?,
  onSelectChannel: (String) -> Unit,
  onSelectShow: (CatchupShow) -> Unit,
  onPlayEpisode: (CatchupEpisode) -> Unit,
  onRefreshCurrent: () -> Unit,
  onOpenAccountDialog: () -> Unit,
  onDismissAccountDialog: () -> Unit,
  onSignInAlJazeera360: (email: String, password: String, manualToken: String) -> Unit,
  onSignOutAlJazeera360: () -> Unit,
  onOpenCatchupSettings: () -> Unit = {},
  onOpenWebViewLogin: () -> Unit = {},
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!visible) return

  val strings = LocalAppStrings.current
  val language = LocalAppLanguage.current
  val firstChannelFocusRequester = remember { FocusRequester() }

  BackHandler(enabled = visible) {
    if (isAccountDialogVisible) {
      onDismissAccountDialog()
    } else {
      onClose()
    }
  }

  LaunchedEffect(visible) {
    if (visible && !isAccountDialogVisible) {
      delay(40L)
      runCatching { firstChannelFocusRequester.requestFocus() }
    }
  }

  BoxWithConstraints(
    modifier =
      modifier
        .fillMaxSize()
        .background(BroadcastBackground.copy(alpha = 0.97f))
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(horizontal = 16.dp, vertical = 14.dp)
        .testTag("catchup_screen_overlay"),
  ) {
    val isCompact = maxWidth < 720.dp

    Column(
      modifier = Modifier.fillMaxSize(),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Top Header Bar
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        CatchupActionPill(
          label = strings.actionClose,
          iconVector = Icons.AutoMirrored.Rounded.ArrowBack,
          onClick = onClose,
          testTag = "catchup_close_button",
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = strings.catchupTitle,
            style = MaterialTheme.typography.titleLarge,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = strings.catchupSubtitle,
            style = MaterialTheme.typography.bodySmall,
            color = BroadcastTextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        CatchupActionPill(
          label = strings.catchupOpenSettingsButton,
          iconVector = Icons.Rounded.Settings,
          onClick = onOpenCatchupSettings,
          testTag = "catchup_open_settings_button",
        )
        CatchupActionPill(
          label = strings.catchupRefreshButton,
          iconVector = Icons.Rounded.Refresh,
          onClick = onRefreshCurrent,
          testTag = "catchup_refresh_button",
        )
      }

      // Channels Rail + Optional Small Account Settings Gear Icon Next to Protected Sources (Al Jazeera 360)
      LazyRow(
        modifier = Modifier.fillMaxWidth().focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(vertical = 2.dp),
      ) {
        items(channels, key = { it.id }) { source ->
          val isSelected = source.id == selectedChannelId
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            CatchupChannelChip(
              source = source,
              isSelected = isSelected,
              accountSignedIn = source.requiresAccountSettings && accountState.isSignedIn,
              focusRequester = if (source == channels.firstOrNull()) firstChannelFocusRequester else null,
              onClick = { onSelectChannel(source.id) },
            )
            if (source.requiresAccountSettings) {
              SmallAccountSettingsGearButton(
                isConnected = accountState.isSignedIn,
                contentDesc = strings.catchupAccountSettingsTooltip(source.displayName(language)),
                onClick = onOpenAccountDialog,
                testTag = "catchup_account_settings_${source.id}",
              )
            }
          }
        }
      }

      if (!errorHint.isNullOrBlank()) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = BroadcastCrimson.copy(alpha = 0.20f),
          border = BorderStroke(1.dp, BroadcastCrimson.copy(alpha = 0.55f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Lock,
              contentDescription = null,
              tint = BroadcastAmber,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = errorHint,
              style = MaterialTheme.typography.bodySmall,
              color = Color.White,
              modifier = Modifier.weight(1f),
            )
            if (selectedChannelId == com.example.data.CatchupRepository.CHANNEL_ALJAZEERA) {
              Surface(
                onClick = onOpenAccountDialog,
                shape = RoundedCornerShape(8.dp),
                color = BroadcastAmber,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("catchup_error_signin_btn"),
              ) {
                Text(
                  text = strings.aj360AccountSignInButton,
                  style = MaterialTheme.typography.labelSmall,
                  color = Color.Black,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                )
              }
            }
          }
        }
      }

      // Shows & Episodes Panes
      if (isCompact) {
        Column(
          modifier = Modifier.fillMaxWidth().weight(1f),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text(
            text = strings.catchupShowsTitle,
            style = MaterialTheme.typography.labelLarge,
            color = BroadcastTextSecondary,
            fontWeight = FontWeight.Bold,
          )
          LazyRow(
            modifier = Modifier.fillMaxWidth().focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(shows, key = { it.id }) { show ->
              CatchupShowCompactChip(
                title = show.displayTitle(language),
                isSelected = show.id == selectedShowId,
                onClick = { onSelectShow(show) },
                testTag = "catchup_show_${show.id}",
              )
            }
          }
          CatchupEpisodesPane(
            episodes = episodes,
            isLoading = isLoadingEpisodes || isLoadingShows,
            isResolvingEpisode = isResolvingEpisode,
            resolvingEpisodeId = resolvingEpisodeId,
            onPlayEpisode = onPlayEpisode,
            modifier = Modifier.fillMaxWidth().weight(1f),
          )
        }
      } else {
        Row(
          modifier = Modifier.fillMaxWidth().weight(1f),
          horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          // Left Pane: Programs List
          Column(
            modifier =
              Modifier
                .widthIn(min = 240.dp, max = 320.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(16.dp))
                .background(BroadcastSurfaceGlass)
                .border(1.dp, BroadcastBorder, RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = strings.catchupShowsTitle,
              style = MaterialTheme.typography.titleMedium,
              color = Color.White,
              fontWeight = FontWeight.Bold,
            )
            if (isLoadingShows && shows.isEmpty()) {
              Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(28.dp))
              }
            } else {
              @OptIn(ExperimentalFoundationApi::class)
              CompositionLocalProvider(LocalBringIntoViewSpec provides EdgeOnlyBringIntoViewSpec) {
                LazyColumn(
                  modifier = Modifier.fillMaxSize().focusGroup(),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  items(shows, key = { it.id }) { show ->
                    CatchupShowRow(
                      title = show.displayTitle(language),
                      description = show.displayDescription(language),
                      isSelected = show.id == selectedShowId,
                      onClick = { onSelectShow(show) },
                      testTag = "catchup_show_${show.id}",
                    )
                  }
                }
              }
            }
          }

          // Right Pane: Episodes List
          CatchupEpisodesPane(
            episodes = episodes,
            isLoading = isLoadingEpisodes,
            isResolvingEpisode = isResolvingEpisode,
            resolvingEpisodeId = resolvingEpisodeId,
            onPlayEpisode = onPlayEpisode,
            modifier = Modifier.weight(1f).fillMaxHeight(),
          )
        }
      }
    }

    // Al Jazeera 360 Account Settings Dialog
    if (isAccountDialogVisible) {
      AlJazeera360AccountDialog(
        accountState = accountState,
        isSigningIn = isSigningInAccount,
        errorMessage = accountErrorMessage,
        onSignIn = onSignInAlJazeera360,
        onSignOut = onSignOutAlJazeera360,
        onOpenWebViewLogin = onOpenWebViewLogin,
        onDismiss = onDismissAccountDialog,
      )
    }
  }
}

@Composable
private fun CatchupEpisodesPane(
  episodes: List<CatchupEpisode>,
  isLoading: Boolean,
  isResolvingEpisode: Boolean,
  resolvingEpisodeId: String?,
  onPlayEpisode: (CatchupEpisode) -> Unit,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAppStrings.current

  Column(
    modifier =
      modifier
        .clip(RoundedCornerShape(16.dp))
        .background(BroadcastSurfaceGlass)
        .border(1.dp, BroadcastBorder, RoundedCornerShape(16.dp))
        .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = strings.catchupEpisodesTitle,
        style = MaterialTheme.typography.titleMedium,
        color = Color.White,
        fontWeight = FontWeight.Bold,
      )
      if (isResolvingEpisode) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          CircularProgressIndicator(color = BroadcastAmber, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
          Text(
            text = strings.catchupResolvingVideo,
            style = MaterialTheme.typography.labelSmall,
            color = BroadcastAmber,
          )
        }
      }
    }

    when {
      isLoading && episodes.isEmpty() -> {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(32.dp))
            Text(
              text = strings.catchupLoadingEpisodes,
              style = MaterialTheme.typography.bodyMedium,
              color = BroadcastTextSecondary,
            )
          }
        }
      }

      episodes.isEmpty() -> {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Text(
            text = strings.catchupNoEpisodes,
            style = MaterialTheme.typography.bodyMedium,
            color = BroadcastTextSecondary,
          )
        }
      }

      else -> {
        @OptIn(ExperimentalFoundationApi::class)
        CompositionLocalProvider(LocalBringIntoViewSpec provides EdgeOnlyBringIntoViewSpec) {
          LazyColumn(
            modifier = Modifier.fillMaxSize().focusGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(episodes, key = { it.id }) { ep ->
              CatchupEpisodeRow(
                episode = ep,
                isResolving = isResolvingEpisode && resolvingEpisodeId == ep.id,
                onClick = { onPlayEpisode(ep) },
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CatchupChannelChip(
  source: CatchupChannelSource,
  isSelected: Boolean,
  accountSignedIn: Boolean,
  focusRequester: FocusRequester?,
  onClick: () -> Unit,
) {
  val context = LocalContext.current
  val language = LocalAppLanguage.current
  var isFocused by remember { mutableStateOf(false) }

  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(12.dp),
    color =
      when {
        isFocused -> BroadcastCardFocused
        isSelected -> Color(0xFF1F2B3D)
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
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .onFocusChanged {
          isFocused = it.isFocused
          if (it.isFocused) UiSoundEffects.playFocusTick(context)
        }
        .testTag("catchup_channel_${source.id}"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      ChannelLogoBadge(
        logoUrl = source.logoUrl,
        channelName = source.displayName(language),
        size = 34.dp,
        isCircular = true,
        isHighlighted = isSelected || isFocused,
      )
      Column {
        Text(
          text = source.displayName(language),
          style = MaterialTheme.typography.titleSmall,
          color = Color.White,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
        )
        Text(
          text = source.displaySubtitle(language),
          style = MaterialTheme.typography.labelSmall,
          color = if (accountSignedIn) BroadcastEmerald else BroadcastTextSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun SmallAccountSettingsGearButton(
  isConnected: Boolean,
  contentDesc: String,
  onClick: () -> Unit,
  testTag: String,
) {
  val context = LocalContext.current
  var isFocused by remember { mutableStateOf(false) }

  Surface(
    onClick = onClick,
    shape = CircleShape,
    color =
      when {
        isFocused -> BroadcastCardFocused
        isConnected -> BroadcastEmerald.copy(alpha = 0.22f)
        else -> BroadcastSurfaceElevated
      },
    border =
      BorderStroke(
        width = if (isFocused) 2.dp else 1.dp,
        color = if (isFocused) Color.White else if (isConnected) BroadcastEmerald else BroadcastAmber.copy(alpha = 0.7f),
      ),
    modifier =
      Modifier
        .size(48.dp)
        .onFocusChanged {
          isFocused = it.isFocused
          if (it.isFocused) UiSoundEffects.playFocusTick(context)
        }
        .testTag(testTag),
  ) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
      Icon(
        imageVector = Icons.Rounded.Settings,
        contentDescription = contentDesc,
        tint = if (isConnected) BroadcastEmerald else BroadcastAmber,
        modifier = Modifier.size(19.dp),
      )
    }
  }
}

@Composable
private fun CatchupShowRow(
  title: String,
  description: String,
  isSelected: Boolean,
  onClick: () -> Unit,
  testTag: String,
) {
  val context = LocalContext.current
  var isFocused by remember { mutableStateOf(false) }

  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(12.dp),
    color =
      when {
        isFocused -> BroadcastCardFocused
        isSelected -> Color.White.copy(alpha = 0.12f)
        else -> BroadcastSurfaceElevated.copy(alpha = 0.70f)
      },
    border =
      BorderStroke(
        width = if (isFocused || isSelected) 1.5.dp else 1.dp,
        color = if (isFocused) Color.White else if (isSelected) BroadcastEmerald else BroadcastBorder.copy(alpha = 0.6f),
      ),
    modifier =
      Modifier
        .fillMaxWidth()
        .minimumInteractiveComponentSize()
        .onFocusChanged {
          isFocused = it.isFocused
          if (it.isFocused) UiSoundEffects.playFocusTick(context)
        }
        .testTag(testTag),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = Color.White,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (description.isNotBlank()) {
        Text(
          text = description,
          style = MaterialTheme.typography.labelSmall,
          color = BroadcastTextSecondary,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun CatchupShowCompactChip(
  title: String,
  isSelected: Boolean,
  onClick: () -> Unit,
  testTag: String,
) {
  var isFocused by remember { mutableStateOf(false) }
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = if (isFocused) BroadcastCardFocused else if (isSelected) Color(0xFF1F2B3D) else BroadcastSurfaceElevated,
    border = BorderStroke(1.dp, if (isFocused) Color.White else if (isSelected) BroadcastEmerald else BroadcastBorder),
    modifier =
      Modifier
        .minimumInteractiveComponentSize()
        .onFocusChanged { isFocused = it.isFocused }
        .testTag(testTag),
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.labelMedium,
      color = Color.White,
      fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
    )
  }
}

@Composable
private fun CatchupEpisodeRow(
  episode: CatchupEpisode,
  isResolving: Boolean,
  onClick: () -> Unit,
) {
  val context = LocalContext.current
  val strings = LocalAppStrings.current
  var isFocused by remember { mutableStateOf(false) }

  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(12.dp),
    color = if (isFocused) BroadcastCardFocused else BroadcastSurfaceElevated.copy(alpha = 0.78f),
    border =
      BorderStroke(
        width = if (isFocused) 1.8.dp else 1.dp,
        color = if (isFocused) Color.White else BroadcastBorder.copy(alpha = 0.65f),
      ),
    modifier =
      Modifier
        .fillMaxWidth()
        .minimumInteractiveComponentSize()
        .onFocusChanged {
          isFocused = it.isFocused
          if (it.isFocused) UiSoundEffects.playFocusTick(context)
        }
        .testTag("catchup_episode_${episode.id}"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (episode.thumbnailUrl.isNotBlank()) {
        AsyncImage(
          model = episode.thumbnailUrl,
          contentDescription = episode.title,
          contentScale = ContentScale.Crop,
          modifier =
            Modifier
              .size(width = 104.dp, height = 62.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(BroadcastSurface),
        )
      } else {
        Box(
          modifier =
            Modifier
              .size(width = 104.dp, height = 62.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(BroadcastSurface),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = null,
            tint = BroadcastAmber,
            modifier = Modifier.size(28.dp),
          )
        }
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(
          text = episode.title,
          style = MaterialTheme.typography.titleSmall,
          color = Color.White,
          fontWeight = FontWeight.Bold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        if (episode.publishedDate.isNotBlank() || episode.showTitle.isNotBlank() || episode.durationText.isNotBlank()) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            if (episode.publishedDate.isNotBlank()) {
              Surface(
                shape = RoundedCornerShape(6.dp),
                color = BroadcastAmber.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, BroadcastAmber.copy(alpha = 0.45f)),
              ) {
                Text(
                  text = episode.publishedDate,
                  style = MaterialTheme.typography.labelSmall,
                  color = BroadcastAmber,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
            val secondaryMeta =
              listOfNotNull(
                episode.showTitle.takeIf { it.isNotBlank() },
                episode.durationText.takeIf { it.isNotBlank() },
              ).joinToString(" • ")
            if (secondaryMeta.isNotBlank()) {
              Text(
                text = secondaryMeta,
                style = MaterialTheme.typography.labelSmall,
                color = BroadcastTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
        if (episode.description.isNotBlank()) {
          Text(
            text = episode.description,
            style = MaterialTheme.typography.bodySmall,
            color = BroadcastTextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Box(
        modifier =
          Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(if (isFocused) BroadcastEmerald else Color.White.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
      ) {
        if (isResolving) {
          CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
          Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = strings.catchupPlayEpisodeButton,
            tint = Color.White,
            modifier = Modifier.size(22.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun CatchupActionPill(
  label: String,
  iconVector: androidx.compose.ui.graphics.vector.ImageVector,
  onClick: () -> Unit,
  testTag: String,
) {
  var isFocused by remember { mutableStateOf(false) }
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = if (isFocused) BroadcastCardFocused else BroadcastSurfaceElevated,
    border = BorderStroke(if (isFocused) 1.5.dp else 1.dp, if (isFocused) Color.White else BroadcastBorder),
    modifier =
      Modifier
        .minimumInteractiveComponentSize()
        .onFocusChanged { isFocused = it.isFocused }
        .testTag(testTag),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(
        imageVector = iconVector,
        contentDescription = null,
        tint = Color.White,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = Color.White,
        fontWeight = FontWeight.Bold,
      )
    }
  }
}

@Composable
private fun AlJazeera360AccountDialog(
  accountState: AlJazeera360AccountState,
  isSigningIn: Boolean,
  errorMessage: String?,
  onSignIn: (email: String, password: String, manualToken: String) -> Unit,
  onSignOut: () -> Unit,
  onOpenWebViewLogin: () -> Unit,
  onDismiss: () -> Unit,
) {
  val strings = LocalAppStrings.current
  var email by remember(accountState.email) { mutableStateOf(accountState.email) }
  var password by remember { mutableStateOf("") }
  var manualToken by remember { mutableStateOf("") }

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
        .padding(20.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier =
        Modifier
          .widthIn(min = 300.dp, max = 480.dp)
          .clip(RoundedCornerShape(18.dp))
          .background(BroadcastSurface)
          .border(1.5.dp, BroadcastBorder, RoundedCornerShape(18.dp))
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = {},
          )
          .verticalScroll(rememberScrollState())
          .padding(18.dp)
          .focusGroup()
          .testTag("aljazeera360_account_dialog"),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = strings.aj360AccountDialogTitle,
          style = MaterialTheme.typography.titleLarge,
          color = Color.White,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.weight(1f),
        )
        Surface(
          onClick = onDismiss,
          shape = CircleShape,
          color = BroadcastSurfaceElevated,
          modifier = Modifier.size(48.dp).testTag("aj360_dialog_close"),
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

      Text(
        text = strings.aj360AccountDialogSubtitle,
        style = MaterialTheme.typography.bodySmall,
        color = BroadcastTextSecondary,
      )

      Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (accountState.isSignedIn) BroadcastEmerald.copy(alpha = 0.16f) else BroadcastSurfaceElevated,
        border = BorderStroke(1.dp, if (accountState.isSignedIn) BroadcastEmerald else BroadcastBorder),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text =
            if (accountState.isSignedIn) strings.aj360AccountConnectedStatus(accountState.displayName)
            else strings.aj360AccountSignedOutStatus,
          style = MaterialTheme.typography.labelMedium,
          color = if (accountState.isSignedIn) BroadcastEmerald else BroadcastTextSecondary,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
      }

      val fieldColors =
        OutlinedTextFieldDefaults.colors(
          focusedTextColor = Color.White,
          unfocusedTextColor = Color.White,
          focusedBorderColor = Color.White,
          unfocusedBorderColor = BroadcastBorder,
          focusedLabelColor = Color.White,
          unfocusedLabelColor = BroadcastTextSecondary,
        )

      OutlinedTextField(
        value = email,
        onValueChange = { email = it },
        label = { Text(strings.aj360AccountEmailLabel) },
        singleLine = true,
        colors = fieldColors,
        modifier = Modifier.fillMaxWidth().testTag("aj360_email_input"),
      )

      OutlinedTextField(
        value = password,
        onValueChange = { password = it },
        label = { Text(strings.aj360AccountPasswordLabel) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        colors = fieldColors,
        modifier = Modifier.fillMaxWidth().testTag("aj360_password_input"),
      )

      OutlinedTextField(
        value = manualToken,
        onValueChange = { manualToken = it },
        label = { Text(strings.aj360AccountManualSessionLabel) },
        singleLine = true,
        colors = fieldColors,
        modifier = Modifier.fillMaxWidth().testTag("aj360_token_input"),
      )

      Surface(
        shape = RoundedCornerShape(10.dp),
        color = BroadcastSurfaceElevated,
        border = BorderStroke(1.dp, BroadcastBorder),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(10.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = strings.aj360CookiesGuideTitle,
            style = MaterialTheme.typography.labelMedium,
            color = BroadcastAmber,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = strings.aj360CookiesGuideBody,
            style = MaterialTheme.typography.labelSmall,
            color = BroadcastTextSecondary,
          )
        }
      }

      if (!errorMessage.isNullOrBlank()) {
        Text(
          text = errorMessage,
          style = MaterialTheme.typography.labelMedium,
          color = BroadcastAmber,
        )
      }

      HorizontalDivider(color = BroadcastBorder)

      Surface(
        onClick = onOpenWebViewLogin,
        shape = RoundedCornerShape(10.dp),
        color = BroadcastAmber,
        modifier =
          Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("aj360_dialog_webview_button"),
      ) {
        Box(
          modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = strings.aj360WebViewSignInButton,
            style = MaterialTheme.typography.labelLarge,
            color = Color.Black,
            fontWeight = FontWeight.Bold,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          onClick = { if (!isSigningIn) onSignIn(email, password, manualToken) },
          shape = RoundedCornerShape(10.dp),
          color = BroadcastEmerald,
          modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("aj360_signin_button"),
        ) {
          Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = if (isSigningIn) strings.aj360AccountSigningIn else strings.aj360AccountSignInButton,
              style = MaterialTheme.typography.labelLarge,
              color = Color.Black,
              fontWeight = FontWeight.Bold,
            )
          }
        }

        if (accountState.isSignedIn) {
          Surface(
            onClick = onSignOut,
            shape = RoundedCornerShape(10.dp),
            color = BroadcastCrimson,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("aj360_signout_button"),
          ) {
            Box(
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = strings.aj360AccountSignOutButton,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                fontWeight = FontWeight.Bold,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
fun CatchupPlayerOverlay(
  episode: CatchupEpisode?,
  isPlaying: Boolean,
  controlsVisible: Boolean,
  playbackProgress: PlaybackProgressState,
  primaryFocusRequester: FocusRequester,
  onToggleControls: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onSeekBy: (Long) -> Unit,
  onSeekTo: (Long) -> Unit,
  onBackToCatchup: () -> Unit,
  onUserInteraction: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (episode == null) return

  val strings = LocalAppStrings.current
  val safeDuration = playbackProgress.durationMs.coerceAtLeast(1L)
  val safePos = playbackProgress.positionMs.coerceIn(0L, safeDuration)
  var isDragging by remember { mutableStateOf(false) }
  var sliderPos by remember(safePos) { mutableFloatStateOf(safePos.toFloat()) }
  val displayedPos = if (isDragging) sliderPos.toLong() else safePos

  BackHandler(enabled = true) {
    if (controlsVisible) {
      onToggleControls()
    } else {
      onBackToCatchup()
    }
  }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .focusable(!controlsVisible)
        .onKeyEvent { event ->
          if (controlsVisible || event.type != KeyEventType.KeyUp) return@onKeyEvent false
          when (event.key) {
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.DirectionDown, Key.DirectionUp -> {
              onToggleControls()
              true
            }
            Key.DirectionLeft -> {
              onSeekBy(-15_000L)
              true
            }
            Key.DirectionRight -> {
              onSeekBy(15_000L)
              true
            }
            else -> false
          }
        }
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          onClick = onToggleControls,
        )
        .testTag("catchup_player_overlay"),
  ) {
    AnimatedVisibility(
      visible = controlsVisible,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.align(Alignment.BottomCenter),
    ) {
      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(BroadcastSurfaceGlass)
            .border(1.dp, BroadcastBorder, RoundedCornerShape(18.dp))
            .padding(16.dp)
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = episode.title,
              style = MaterialTheme.typography.titleMedium,
              color = Color.White,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = listOfNotNull(episode.showTitle.takeIf { it.isNotBlank() }, episode.publishedDate.takeIf { it.isNotBlank() }).joinToString(" • "),
              style = MaterialTheme.typography.labelSmall,
              color = BroadcastAmber,
              maxLines = 1,
            )
          }
          Spacer(modifier = Modifier.width(12.dp))
          CatchupActionPill(
            label = strings.catchupBackToEpisodes,
            iconVector = Icons.AutoMirrored.Rounded.ArrowBack,
            onClick = onBackToCatchup,
            testTag = "catchup_player_back_btn",
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text(
            text = formatVodMillis(displayedPos),
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
          )
          Slider(
            value = displayedPos.toFloat().coerceIn(0f, safeDuration.toFloat()),
            onValueChange = {
              isDragging = true
              sliderPos = it
              onUserInteraction()
            },
            onValueChangeFinished = {
              isDragging = false
              onSeekTo(sliderPos.toLong())
            },
            valueRange = 0f..safeDuration.toFloat(),
            colors =
              SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = BroadcastAmber,
                inactiveTrackColor = Color.White.copy(alpha = 0.25f),
              ),
            modifier = Modifier.weight(1f).testTag("catchup_seekbar"),
          )
          Text(
            text = formatVodMillis(playbackProgress.durationMs),
            style = MaterialTheme.typography.labelMedium,
            color = BroadcastTextSecondary,
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth().focusGroup(),
          horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          CatchupControlChip(
            label = strings.recPlayerRewind15s,
            onClick = {
              onUserInteraction()
              onSeekBy(-15_000L)
            },
            testTag = "catchup_rewind_btn",
          )
          CatchupControlChip(
            label = if (isPlaying) strings.actionPause else strings.actionPlay,
            focusRequester = primaryFocusRequester,
            onClick = {
              onUserInteraction()
              onTogglePlayPause()
            },
            testTag = "catchup_play_pause_btn",
          )
          CatchupControlChip(
            label = strings.recPlayerForward15s,
            onClick = {
              onUserInteraction()
              onSeekBy(15_000L)
            },
            testTag = "catchup_forward_btn",
          )
        }
      }
    }
  }
}

@Composable
private fun CatchupControlChip(
  label: String,
  onClick: () -> Unit,
  testTag: String,
  focusRequester: FocusRequester? = null,
) {
  var isFocused by remember { mutableStateOf(false) }
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = if (isFocused) BroadcastCardFocused else BroadcastSurfaceElevated,
    border = BorderStroke(if (isFocused) 2.dp else 1.dp, if (isFocused) Color.White else BroadcastBorder),
    modifier =
      Modifier
        .minimumInteractiveComponentSize()
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .onFocusChanged { isFocused = it.isFocused }
        .testTag(testTag),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelLarge,
      color = Color.White,
      fontWeight = FontWeight.Bold,
      modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
    )
  }
}

private fun formatVodMillis(ms: Long): String {
  if (ms <= 0L) return "00:00"
  val totalSec = ms / 1000L
  val h = totalSec / 3600L
  val m = (totalSec % 3600L) / 60L
  val s = totalSec % 60L
  return if (h > 0L) {
    String.format(Locale.US, "%d:%02d:%02d", h, m, s)
  } else {
    String.format(Locale.US, "%02d:%02d", m, s)
  }
}
