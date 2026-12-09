package com.example.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import com.example.App
import com.example.config.AppConstants
import com.example.i18n.AppLanguage
import com.example.model.Channel
import com.example.model.MediaTrackOption
import com.example.model.RecordingItem
import com.example.model.StreamTelemetry
import com.example.model.VideoQualityOption
import com.example.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.util.Locale

sealed interface PlaybackStatus {
  data object Idle : PlaybackStatus
  data object Buffering : PlaybackStatus
  data object Playing : PlaybackStatus
  data class Reconnecting(val attempt: Int, val maxAttempts: Int) : PlaybackStatus
  data class Error(
    val message: String,
    val isGeoBlocked: Boolean = false,
  ) : PlaybackStatus
}

data class PlaybackProgressState(
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val isSeekable: Boolean = false,
  val liveOffsetMs: Long = 0L,
  val isTimeshifted: Boolean = false,
  val isLocalRecording: Boolean = false,
  val windowStartEpochMs: Long = 0L,
  val dvrWindowMs: Long = 0L,
)

@OptIn(UnstableApi::class)
class MubasherPlayerManager(
  context: Context,
  private val scope: CoroutineScope,
  private val onPlaybackErrorToast: (String) -> Unit,
  private val onSnrtSourceDiscovered: ((channelId: String, discoveredBaseUrl: String) -> Unit)? = null,
) {
  private val appContext = context.applicationContext

  private val okHttpClient: OkHttpClient by lazy {
    App.sharedClient(appContext)
  }

  @Volatile private var activeCatchupHeaders: Map<String, String> = emptyMap()

  private val vodHttpClient: OkHttpClient by lazy {
    okHttpClient.newBuilder()
      .addInterceptor { chain ->
        val headers = activeCatchupHeaders
        if (headers.isEmpty()) {
          chain.proceed(chain.request())
        } else {
          val builder = chain.request().newBuilder()
          headers.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) {
              builder.header(k, v)
            }
          }
          chain.proceed(builder.build())
        }
      }
      .build()
  }

  private val dataSourceFactory by lazy {
    OkHttpDataSource.Factory(vodHttpClient)
      .setUserAgent(AppConstants.STREAM_USER_AGENT)
      .setDefaultRequestProperties(
        mapOf(
          "Accept" to "application/vnd.apple.mpegurl, application/x-mpegurl, */*",
          "Accept-Language" to "ar,en-US;q=0.9,en;q=0.8",
        )
      )
  }

  private val hlsMediaSourceFactory by lazy {
    HlsMediaSource.Factory(dataSourceFactory)
      .setAllowChunklessPreparation(true)
  }

  private var exoPlayerInstance: ExoPlayer? = null

  private val _status = MutableStateFlow<PlaybackStatus>(PlaybackStatus.Idle)
  val status: StateFlow<PlaybackStatus> = _status.asStateFlow()

  private val _isPlaying = MutableStateFlow(false)
  val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

  private val _videoQualities = MutableStateFlow<List<VideoQualityOption>>(emptyList())
  val videoQualities: StateFlow<List<VideoQualityOption>> = _videoQualities.asStateFlow()

  private val _audioTracks = MutableStateFlow<List<MediaTrackOption>>(emptyList())
  val audioTracks: StateFlow<List<MediaTrackOption>> = _audioTracks.asStateFlow()

  private val _subtitleTracks = MutableStateFlow<List<MediaTrackOption>>(emptyList())
  val subtitleTracks: StateFlow<List<MediaTrackOption>> = _subtitleTracks.asStateFlow()

  private val _telemetry = MutableStateFlow(StreamTelemetry())
  val telemetry: StateFlow<StreamTelemetry> = _telemetry.asStateFlow()

  private val _playerReadyTick = MutableStateFlow(0)
  val playerReadyTick: StateFlow<Int> = _playerReadyTick.asStateFlow()

  private val _playbackProgress = MutableStateFlow(PlaybackProgressState())
  val playbackProgress: StateFlow<PlaybackProgressState> = _playbackProgress.asStateFlow()

  private var currentChannel: Channel? = null
  private var isPlayingLocalRecording: Boolean = false
  private var isPlayingCatchupMedia: Boolean = false
  private var resolvedPrimaryUrl: String = ""
  private var resolvedBackupUrl: String = ""
  private var resolvedPrimaryHeaders: Map<String, String> = emptyMap()
  @Volatile private var currentResolvedFromVavoo: Boolean = false
  private var currentAttemptedUrl: String = ""
  private var activeUrlIndex = 0
  private var tuneGeneration = 0L
  private var resolveJob: Job? = null
  private var reconnectJob: Job? = null
  private var progressJob: Job? = null
  private var reconnectAttempt = 0
  private val timelineWindow = Timeline.Window()
  private var pendingTimeshiftEpochMs: Long? = null
  private var pendingTimeshiftDeadlineMs: Long = 0L
  private var activeTimeshiftTargetEpochMs: Long? = null
  private var activeTimeshiftSeekSystemMs: Long = 0L

  fun currentResolvedStreamUrl(): String = currentAttemptedUrl.ifBlank { resolvedPrimaryUrl }

  fun currentResolvedCustomHeaders(): Map<String, String> = activeCatchupHeaders.toMap()

  fun currentRecordingQualityTarget(): Triple<Int, Int, String> {
    val selected = _videoQualities.value.firstOrNull { it.isSelected && !it.isAutoOption }
    if (selected != null) {
      return Triple(selected.height, selected.bitrate, selected.label)
    }
    val fmt = exoPlayerInstance?.videoFormat
    val height = fmt?.height?.coerceAtLeast(0) ?: 0
    val bitrate = fmt?.bitrate?.coerceAtLeast(0) ?: 0
    val label =
      if (height > 0) "${height}p (Auto)"
      else _telemetry.value.resolutionLabel.ifBlank { "Auto" }
    return Triple(height, bitrate, label)
  }

  fun existingPlayerOrNull(): ExoPlayer? = exoPlayerInstance

  fun getOrCreatePlayer(): ExoPlayer? {
    exoPlayerInstance?.let { return it }
    return try {
      AppLogger.log("Initializing Media3 ExoPlayer for direct HLS...")
      val loadControl =
        DefaultLoadControl.Builder()
          .setBufferDurationsMs(
            /* minBufferMs = */ 6_000,
            /* maxBufferMs = */ 24_000,
            /* bufferForPlaybackMs = */ 700,
            /* bufferForPlaybackAfterRebufferMs = */ 1_500,
          )
          .build()

      val trackSelector =
        DefaultTrackSelector(appContext).apply {
          parameters =
            buildUponParameters()
              .setAllowAudioMixedMimeTypeAdaptiveness(true)
              .setAllowAudioMixedSampleRateAdaptiveness(true)
              .setAllowAudioMixedChannelCountAdaptiveness(true)
              .build()
        }

      val audioAttributes =
        AudioAttributes.Builder()
          .setUsage(C.USAGE_MEDIA)
          .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
          .build()

      val renderersFactory =
        object : DefaultRenderersFactory(appContext) {
          override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean,
          ): AudioSink {
            val delegate =
              super.buildAudioSink(
                context,
                enableFloatOutput,
                enableAudioTrackPlaybackParams,
              )
                ?: DefaultAudioSink.Builder(context)
                  .setEnableFloatOutput(enableFloatOutput)
                  .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                  .build()
            return DiscontinuityTolerantAudioSink(delegate)
          }
        }.setEnableDecoderFallback(true)

      val defaultMediaDataSourceFactory = DefaultDataSource.Factory(appContext, dataSourceFactory)

      ExoPlayer.Builder(appContext, renderersFactory)
        .setTrackSelector(trackSelector)
        .setMediaSourceFactory(DefaultMediaSourceFactory(defaultMediaDataSourceFactory))
        .setLoadControl(loadControl)
        .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build()
        .apply {
          playWhenReady = true
          addListener(playerListener)
          exoPlayerInstance = this
          _playerReadyTick.value += 1
          startProgressPolling()
          AppLogger.log("ExoPlayer ready.")
        }
    } catch (t: Throwable) {
      AppLogger.logError("ExoPlayer initialization", t)
      _status.value = PlaybackStatus.Error(t.message ?: "ExoPlayer init failed")
      null
    }
  }

  private val playerListener =
    object : Player.Listener {
      override fun onPlaybackStateChanged(playbackState: Int) {
        try {
          when (playbackState) {
            Player.STATE_BUFFERING -> {
              if (_status.value !is PlaybackStatus.Reconnecting) {
                _status.value = PlaybackStatus.Buffering
              }
              updateTelemetryBuffer("Buffering")
            }
            Player.STATE_READY -> {
              reconnectAttempt = 0
              tryConsumePendingTimeshift()
              if (exoPlayerInstance?.playWhenReady == true) {
                _status.value = PlaybackStatus.Playing
                _isPlaying.value = true
              } else {
                _isPlaying.value = false
              }
              refreshTrackAndTelemetryInfo()
              updateProgressSnapshot()
            }
            Player.STATE_ENDED -> {
              if (isPlayingLocalRecording || isPlayingCatchupMedia) {
                _isPlaying.value = false
                updateTelemetryBuffer("Playback finished")
              } else {
                AppLogger.log("Live stream ended unexpectedly -> rotating/reconnecting")
                _isPlaying.value = false
                val ch = currentChannel
                val backup = resolvedBackupUrl.ifBlank { ch?.backupStreamUrl.orEmpty() }.trim()
                  .takeIf { FranceTntStreamResolver.isPlayableStreamUrl(it) }
                  .orEmpty()
                if (ch != null && activeUrlIndex == 0 && backup.isNotEmpty() && !backup.equals(currentAttemptedUrl, ignoreCase = true)) {
                  activeUrlIndex = 1
                  playTargetOrResolveVavoo(backup, isBackupSwitch = true)
                } else {
                  scheduleReconnect("Stream ended")
                }
              }
            }
            Player.STATE_IDLE -> {
              _isPlaying.value = false
            }
          }
        } catch (t: Throwable) {
          AppLogger.logError("onPlaybackStateChanged", t)
        }
      }

      override fun onIsPlayingChanged(isPlaying: Boolean) {
        try {
          _isPlaying.value = isPlaying
          if (isPlaying) {
            reconnectAttempt = 0
            _status.value = PlaybackStatus.Playing
            updateTelemetryBuffer("Playing (Live)")
          } else if (_status.value is PlaybackStatus.Playing) {
            updateTelemetryBuffer(if (isPlayingLocalRecording || isPlayingCatchupMedia) "Paused" else "Paused (Timeshift)")
          }
          updateProgressSnapshot()
        } catch (t: Throwable) {
          AppLogger.logError("onIsPlayingChanged", t)
        }
      }

      override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        try {
          if (!isPlayingLocalRecording && !isPlayingCatchupMedia && pendingTimeshiftEpochMs != null) {
            tryConsumePendingTimeshift()
          }
          updateProgressSnapshot()
        } catch (t: Throwable) {
          AppLogger.logError("onTimelineChanged", t)
        }
      }

      override fun onTracksChanged(tracks: Tracks) {
        try {
          parseTracks(tracks)
          refreshTrackAndTelemetryInfo()
        } catch (t: Throwable) {
          AppLogger.logError("onTracksChanged", t)
        }
      }

      override fun onPlayerError(error: PlaybackException) {
        try {
          AppLogger.logError("ExoPlayer Error (${error.errorCodeName})", error)
          _isPlaying.value = false

          if (isPlayingLocalRecording || isPlayingCatchupMedia) {
            if (isPlayingCatchupMedia &&
              activeUrlIndex == 0 &&
              resolvedBackupUrl.isNotBlank() &&
              !resolvedBackupUrl.equals(currentAttemptedUrl, ignoreCase = true)
            ) {
              activeUrlIndex = 1
              startStreamInternal(resolvedBackupUrl)
              return
            }
            reconnectJob?.cancel()
            _status.value = PlaybackStatus.Error(error.localizedMessage ?: "Playback error")
            updateTelemetryBuffer("Playback error")
            updateProgressSnapshot()
            return
          }

          if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            val player = exoPlayerInstance
            if (player != null) {
              val tsEpoch = currentPlaybackEpochOrTarget()
              if (tsEpoch != null) {
                val (wStart, _) = computeTimelineWindowSnapshot(player)
                val safeTarget = maxOf(tsEpoch + 30_000L, if (wStart > 0L) wStart + 35_000L else tsEpoch + 30_000L)
                pendingTimeshiftEpochMs = safeTarget
                pendingTimeshiftDeadlineMs = System.currentTimeMillis() + 20_000L
                activeTimeshiftTargetEpochMs = safeTarget
                activeTimeshiftSeekSystemMs = System.currentTimeMillis()
                AppLogger.log("Recovering timeshift after BEHIND_LIVE_WINDOW -> epoch=$safeTarget")
              } else {
                AppLogger.log("Recovering live HLS edge after BEHIND_LIVE_WINDOW")
              }
              player.seekToDefaultPosition()
              player.prepare()
              player.playWhenReady = true
              return
            }
          }

          if (isDiscontinuityFailure(error)) {
            val player = exoPlayerInstance
            if (player != null) {
              val tsEpoch = currentPlaybackEpochOrTarget()
              if (tsEpoch != null) {
                val safeTarget = tsEpoch + 15_000L
                pendingTimeshiftEpochMs = safeTarget
                pendingTimeshiftDeadlineMs = System.currentTimeMillis() + 20_000L
                activeTimeshiftTargetEpochMs = safeTarget
                activeTimeshiftSeekSystemMs = System.currentTimeMillis()
                AppLogger.log("Recovering timeshift after audio discontinuity -> epoch=$safeTarget")
              } else {
                AppLogger.log("Recovering live HLS edge after timestamp discontinuity")
              }
              player.seekToDefaultPosition()
              player.prepare()
              player.playWhenReady = true
              return
            }
          }

          val httpCode = findHttpStatusCode(error)
          if ((httpCode == 404 || httpCode == 410) && currentPlaybackEpochOrTarget() != null) {
            val tsEpoch = currentPlaybackEpochOrTarget()!! + 30_000L
            pendingTimeshiftEpochMs = tsEpoch
            pendingTimeshiftDeadlineMs = System.currentTimeMillis() + 20_000L
            activeTimeshiftTargetEpochMs = tsEpoch
            activeTimeshiftSeekSystemMs = System.currentTimeMillis()
          }
          val ch = currentChannel
          if (ch != null && FranceTntStreamResolver.needsDynamicResolution(ch)) {
            FranceTntStreamResolver.invalidateRememberedUrl(ch, currentAttemptedUrl)
            if (currentResolvedFromVavoo) {
              VavooStreamResolver.invalidateResolvedCache(ch.id)
            }
          }
          val rawBackup =
            resolvedBackupUrl.ifBlank {
              if (ch != null && FranceTntStreamResolver.isExplicitSingleSourceOverride(ch)) {
                ""
              } else {
                ch?.backupStreamUrl.orEmpty()
              }
            }.trim()
          val backup =
            rawBackup
              .takeIf {
                FranceTntStreamResolver.isPlayableStreamUrl(it) &&
                  (ch == null || FranceTntStreamResolver.isUrlAllowedByChannelOverride(ch, it))
              }
              .orEmpty()

          // Try playable backup URL immediately if available and not yet tried
          if (
            ch != null &&
              activeUrlIndex == 0 &&
              backup.isNotEmpty() &&
              !backup.equals(currentAttemptedUrl, ignoreCase = true) &&
              !backup.equals(resolvedPrimaryUrl, ignoreCase = true)
          ) {
            activeUrlIndex = 1
            AppLogger.log("Switching to backup stream for ${ch.nameEn}")
            playTargetOrResolveVavoo(backup, isBackupSwitch = true)
            return
          }

          if (httpCode == 451 || (httpCode == 403 && !currentResolvedFromVavoo)) {
            AppLogger.log("Geo-restriction / HTTP $httpCode detected for ${ch?.nameEn}; stopping retries")
            reconnectJob?.cancel()
            _status.value =
              PlaybackStatus.Error(
                message = "HTTP $httpCode",
                isGeoBlocked = true,
              )
            return
          }

          activeUrlIndex = 0
          scheduleReconnect(error.localizedMessage ?: "Stream connection error")
        } catch (t: Throwable) {
          AppLogger.logError("onPlayerError handler", t)
        }
      }
    }

  private fun stopPlaybackForSwitch() {
    try {
      exoPlayerInstance?.apply {
        playWhenReady = false
        stop()
        clearMediaItems()
      }
    } catch (t: Throwable) {
      AppLogger.logError("stopPlaybackForSwitch", t)
    }
    _isPlaying.value = false
    _videoQualities.value = emptyList()
    _audioTracks.value = emptyList()
    _subtitleTracks.value = emptyList()
  }

  fun stopForBackground() {
    try {
      resolveJob?.cancel()
      reconnectJob?.cancel()
      tuneGeneration += 1L
      activeCatchupHeaders = emptyMap()
      resolvedPrimaryHeaders = emptyMap()
      currentResolvedFromVavoo = false
      com.example.network.NetworkRuntimeConfig.setActivePlaybackVavoo(false)
      pendingTimeshiftEpochMs = null
      pendingTimeshiftDeadlineMs = 0L
      activeTimeshiftTargetEpochMs = null
      activeTimeshiftSeekSystemMs = 0L
      stopPlaybackForSwitch()
      _status.value = PlaybackStatus.Idle
      _playbackProgress.value = PlaybackProgressState(isLocalRecording = isPlayingLocalRecording)
      AppLogger.log("Playback stopped immediately for background/Home")
    } catch (t: Throwable) {
      AppLogger.logError("stopForBackground", t)
    }
  }

  fun playChannelAtEpoch(channel: Channel, epochMs: Long) {
    playChannel(channel, initialTimeshiftEpochMs = epochMs)
  }

  fun playChannel(channel: Channel, initialTimeshiftEpochMs: Long? = null) {
    try {
      resolveJob?.cancel()
      reconnectJob?.cancel()
      stopPlaybackForSwitch()
      reconnectAttempt = 0
      activeUrlIndex = 0
      isPlayingLocalRecording = false
      isPlayingCatchupMedia = false
      activeCatchupHeaders = emptyMap()
      resolvedPrimaryHeaders = emptyMap()
      currentResolvedFromVavoo = false
      com.example.network.NetworkRuntimeConfig.setActivePlaybackVavoo(false)
      pendingTimeshiftEpochMs = initialTimeshiftEpochMs
      if (initialTimeshiftEpochMs != null) {
        val nowMs = System.currentTimeMillis()
        pendingTimeshiftDeadlineMs = nowMs + 20_000L
        activeTimeshiftTargetEpochMs = initialTimeshiftEpochMs
        activeTimeshiftSeekSystemMs = nowMs
      } else {
        pendingTimeshiftDeadlineMs = 0L
        activeTimeshiftTargetEpochMs = null
        activeTimeshiftSeekSystemMs = 0L
      }
      _playbackProgress.value = PlaybackProgressState(isLocalRecording = false)
      tuneGeneration += 1L
      val expectedGen = tuneGeneration
      currentChannel = channel
      com.example.network.NetworkRuntimeConfig.setActivePlaybackChannel(channel)
      val safeInitialBackup =
        channel.backupStreamUrl.trim().takeIf { FranceTntStreamResolver.isPlayableStreamUrl(it) }.orEmpty()
      resolvedPrimaryUrl = channel.streamUrl.ifBlank { safeInitialBackup }.trim()
      resolvedBackupUrl = safeInitialBackup

      val targetUrl = resolvedPrimaryUrl
      if (targetUrl.isEmpty()) {
        val msg = "لا يوجد رابط بث مباشر متاح لهذه القناة"
        _status.value = PlaybackStatus.Error(msg)
        onPlaybackErrorToast(msg)
        return
      }

      if (MoroccanPartnerResolver.needsDynamicResolution(channel)) {
        _status.value = PlaybackStatus.Buffering
        _telemetry.value =
          StreamTelemetry(streamUrl = targetUrl, bufferStateLabel = "Resolving Moroccan official stream...")
        AppLogger.log("Resolving official stream for #${channel.number} ${channel.nameEn}...")
        resolveJob =
          scope.launch {
            try {
              val resolved =
                withTimeoutOrNull(9_000L) {
                  MoroccanPartnerResolver.resolveStream(channel, okHttpClient, forceRefresh = false)
                }
              if (tuneGeneration != expectedGen || currentChannel?.id != channel.id) {
                return@launch
              }
              if (resolved != null) {
                resolvedPrimaryUrl = resolved.primaryUrl.ifBlank { targetUrl }
                resolvedBackupUrl =
                  resolved.fallbackUrl.trim().takeIf { FranceTntStreamResolver.isPlayableStreamUrl(it) }.orEmpty()
                if (resolved.discoveredBaseUrl.isNotBlank() &&
                  resolved.discoveredBaseUrl != channel.streamUrl
                ) {
                  onSnrtSourceDiscovered?.invoke(channel.id, resolved.discoveredBaseUrl)
                }
              }
              AppLogger.log("Tuning to #${channel.number} ${channel.nameEn} -> $resolvedPrimaryUrl")
              startStreamInternal(resolvedPrimaryUrl)
            } catch (t: Throwable) {
              if (tuneGeneration == expectedGen && currentChannel?.id == channel.id) {
                AppLogger.logError("resolvePartnerStream(${channel.nameEn})", t)
                startStreamInternal(targetUrl)
              }
            }
          }
      } else if (SnrtStreamResolver.isSnrtOrEasyBroadcast(channel)) {
        _status.value = PlaybackStatus.Buffering
        _telemetry.value =
          StreamTelemetry(streamUrl = targetUrl, bufferStateLabel = "Acquiring SNRT stream token...")
        AppLogger.log("Resolving SNRT stream for #${channel.number} ${channel.nameEn}...")
        resolveJob =
          scope.launch {
            try {
              val resolved =
                withTimeoutOrNull(9_000L) {
                  SnrtStreamResolver.resolveStream(channel, okHttpClient, forceRefresh = false)
                }
              if (tuneGeneration != expectedGen || currentChannel?.id != channel.id) {
                return@launch
              }
              if (resolved != null) {
                resolvedPrimaryUrl = resolved.primaryUrl.ifBlank { targetUrl }
                resolvedBackupUrl =
                  resolved.fallbackUrl.trim().takeIf { FranceTntStreamResolver.isPlayableStreamUrl(it) }.orEmpty()
                if (resolved.discoveredBaseUrl.isNotBlank() &&
                  resolved.discoveredBaseUrl != channel.streamUrl
                ) {
                  onSnrtSourceDiscovered?.invoke(channel.id, resolved.discoveredBaseUrl)
                }
              }
              AppLogger.log("Tuning to #${channel.number} ${channel.nameEn} -> $resolvedPrimaryUrl")
              startStreamInternal(resolvedPrimaryUrl)
            } catch (t: Throwable) {
              if (tuneGeneration == expectedGen && currentChannel?.id == channel.id) {
                AppLogger.logError("resolveStream(${channel.nameEn})", t)
                startStreamInternal(targetUrl)
              }
            }
          }
      } else if (FranceTntStreamResolver.needsDynamicResolution(channel)) {
        _status.value = PlaybackStatus.Buffering
        _telemetry.value =
          StreamTelemetry(streamUrl = targetUrl, bufferStateLabel = "Resolving France TNT stream...")
        AppLogger.log("Resolving France TNT stream for #${channel.number} ${channel.nameEn}...")
        val resolveTimeoutMs =
          if (VavooStreamResolver.isVavooUri(targetUrl) ||
            VavooStreamResolver.isVavooUri(channel.backupStreamUrl)
          ) {
            15_000L
          } else {
            10_000L
          }
        resolveJob =
          scope.launch {
            try {
              val resolved =
                withTimeoutOrNull(resolveTimeoutMs) {
                  FranceTntStreamResolver.resolveStream(channel, okHttpClient, forceRefresh = false)
                }
              if (tuneGeneration != expectedGen || currentChannel?.id != channel.id) {
                return@launch
              }
              if (resolved != null) {
                resolvedPrimaryHeaders = resolved.customHeaders
                activeCatchupHeaders = resolved.customHeaders
                val fromVavoo =
                  VavooStreamResolver.isVavooHttpStreamUrl(resolved.primaryUrl) ||
                    resolved.customHeaders.containsKey("mediahubmx-signature")
                resolvedPrimaryUrl = resolved.primaryUrl.ifBlank { targetUrl }
                resolvedBackupUrl =
                  resolved.fallbackUrl
                    .trim()
                    .takeIf {
                      FranceTntStreamResolver.isPlayableStreamUrl(it) &&
                        FranceTntStreamResolver.isUrlAllowedByChannelOverride(channel, it)
                    }
                    .orEmpty()
                if (resolved.discoveredBaseUrl.isNotBlank() &&
                  resolved.discoveredBaseUrl != channel.streamUrl
                ) {
                  onSnrtSourceDiscovered?.invoke(channel.id, resolved.discoveredBaseUrl)
                }
                if (VavooStreamResolver.isVavooUri(resolvedPrimaryUrl)) {
                  playTargetOrResolveVavoo(resolvedPrimaryUrl, isBackupSwitch = false)
                } else {
                  AppLogger.log("Tuning to #${channel.number} ${channel.nameEn} -> $resolvedPrimaryUrl")
                  startStreamInternal(resolvedPrimaryUrl, isVavooStream = fromVavoo)
                }
              } else if (VavooStreamResolver.isVavooUri(targetUrl)) {
                playTargetOrResolveVavoo(targetUrl, isBackupSwitch = false)
              } else {
                AppLogger.log("Tuning to #${channel.number} ${channel.nameEn} -> $targetUrl")
                startStreamInternal(targetUrl)
              }
            } catch (t: Throwable) {
              if (tuneGeneration == expectedGen && currentChannel?.id == channel.id) {
                AppLogger.logError("resolveFranceTntStream(${channel.nameEn})", t)
                if (VavooStreamResolver.isVavooUri(targetUrl)) {
                  scheduleReconnect(t.message ?: "Vavoo stream resolution failed")
                } else {
                  startStreamInternal(targetUrl)
                }
              }
            }
          }
      } else if (NewsStreamResolver.needsDynamicResolution(channel)) {
        _status.value = PlaybackStatus.Buffering
        _telemetry.value =
          StreamTelemetry(streamUrl = targetUrl, bufferStateLabel = "Resolving live stream...")
        AppLogger.log("Resolving live News stream for #${channel.number} ${channel.nameEn}...")
        resolveJob =
          scope.launch {
            try {
              val resolved =
                withTimeoutOrNull(9_000L) {
                  NewsStreamResolver.resolveStream(channel, okHttpClient)
                }
              if (tuneGeneration != expectedGen || currentChannel?.id != channel.id) {
                return@launch
              }
              if (resolved != null) {
                activeCatchupHeaders = resolved.customHeaders
                resolvedPrimaryUrl = resolved.primaryUrl.ifBlank { targetUrl }
                resolvedBackupUrl =
                  resolved.fallbackUrl
                    .takeIf { FranceTntStreamResolver.isPlayableStreamUrl(it) }
                    .orEmpty()
                if (resolved.discoveredBaseUrl.isNotBlank() &&
                  resolved.discoveredBaseUrl != channel.streamUrl
                ) {
                  onSnrtSourceDiscovered?.invoke(channel.id, resolved.discoveredBaseUrl)
                }
              }
              AppLogger.log("Tuning to #${channel.number} ${channel.nameEn} -> $resolvedPrimaryUrl")
              startStreamInternal(resolvedPrimaryUrl)
            } catch (t: Throwable) {
              if (tuneGeneration == expectedGen && currentChannel?.id == channel.id) {
                AppLogger.logError("resolveNewsStream(${channel.nameEn})", t)
                startStreamInternal(targetUrl)
              }
            }
          }
      } else {
        AppLogger.log("Tuning to #${channel.number} ${channel.nameEn} -> $targetUrl")
        startStreamInternal(targetUrl)
      }
    } catch (t: Throwable) {
      AppLogger.logError("playChannel(${channel.nameEn})", t)
      _status.value = PlaybackStatus.Error(t.message ?: "Playback error")
    }
  }

  fun retryCurrent() {
    if (isPlayingLocalRecording) return
    if (isPlayingCatchupMedia) {
      if (resolvedPrimaryUrl.isNotBlank()) {
        reconnectAttempt = 0
        activeUrlIndex = 0
        startStreamInternal(resolvedPrimaryUrl)
      }
      return
    }
    val channel = currentChannel ?: return
    if (SnrtStreamResolver.isSnrtOrEasyBroadcast(channel) ||
      channel.streamUrl.contains("easybroadcast.io", ignoreCase = true)
    ) {
      SnrtTokenStore.clearFor(channel.streamUrl)
    }
    MoroccanPartnerResolver.clearCacheFor(channel)
    FranceTntStreamResolver.clearCacheFor(channel)
    playChannel(channel)
  }

  fun playRecordedFile(recording: RecordingItem) {
    try {
      val file = File(recording.filePath)
      if (!file.exists() || file.length() <= 0L) {
        onPlaybackErrorToast("Recording file missing")
        return
      }
      resolveJob?.cancel()
      reconnectJob?.cancel()
      stopPlaybackForSwitch()
      reconnectAttempt = 0
      activeUrlIndex = 0
      isPlayingLocalRecording = true
      isPlayingCatchupMedia = false
      activeCatchupHeaders = emptyMap()
      resolvedPrimaryHeaders = emptyMap()
      currentResolvedFromVavoo = false
      pendingTimeshiftEpochMs = null
      pendingTimeshiftDeadlineMs = 0L
      activeTimeshiftTargetEpochMs = null
      activeTimeshiftSeekSystemMs = 0L
      currentChannel = null
      tuneGeneration += 1L
      com.example.network.NetworkRuntimeConfig.setActivePlaybackFranceTnt(false)
      com.example.network.NetworkRuntimeConfig.setActivePlaybackVavoo(false)

      val player = getOrCreatePlayer()
      if (player == null) {
        _status.value = PlaybackStatus.Error("ExoPlayer unavailable")
        return
      }
      currentAttemptedUrl = recording.filePath
      resolvedPrimaryUrl = recording.filePath
      resolvedBackupUrl = ""
      _status.value = PlaybackStatus.Buffering
      _telemetry.value =
        StreamTelemetry(
          streamUrl = recording.filePath,
          resolutionLabel = recording.qualityLabel.ifBlank { "Recorded TS" },
          bufferStateLabel = "Local Recording",
        )
      player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
      player.prepare()
      player.playWhenReady = true
      player.play()
      updateProgressSnapshot()
    } catch (t: Throwable) {
      AppLogger.logError("playRecordedFile", t)
      _status.value = PlaybackStatus.Error(t.message ?: "Playback error")
    }
  }

  fun playCatchupMedia(
    title: String,
    streamUrl: String,
    backupUrl: String = "",
    customHeaders: Map<String, String> = emptyMap(),
  ) {
    try {
      if (streamUrl.isBlank()) {
        onPlaybackErrorToast("Catchup stream unavailable")
        return
      }
      resolveJob?.cancel()
      reconnectJob?.cancel()
      stopPlaybackForSwitch()
      reconnectAttempt = 0
      activeUrlIndex = 0
      isPlayingLocalRecording = false
      isPlayingCatchupMedia = true
      activeCatchupHeaders = customHeaders
      resolvedPrimaryHeaders = customHeaders
      currentResolvedFromVavoo = false
      pendingTimeshiftEpochMs = null
      pendingTimeshiftDeadlineMs = 0L
      activeTimeshiftTargetEpochMs = null
      activeTimeshiftSeekSystemMs = 0L
      currentChannel = null
      tuneGeneration += 1L
      com.example.network.NetworkRuntimeConfig.setActivePlaybackFranceTnt(false)
      com.example.network.NetworkRuntimeConfig.setActivePlaybackVavoo(false)

      resolvedPrimaryUrl = streamUrl.trim()
      resolvedBackupUrl = backupUrl.trim()
      _playbackProgress.value = PlaybackProgressState(isLocalRecording = true)
      startStreamInternal(resolvedPrimaryUrl)
      _telemetry.value =
        StreamTelemetry(
          streamUrl = resolvedPrimaryUrl,
          resolutionLabel = title.take(36),
          bufferStateLabel = "Catchup VOD",
        )
      updateProgressSnapshot()
    } catch (t: Throwable) {
      AppLogger.logError("playCatchupMedia", t)
      _status.value = PlaybackStatus.Error(t.message ?: "Catchup playback error")
    }
  }

  fun togglePlayPause() {
    try {
      val activePlayer = exoPlayerInstance
      if (activePlayer == null) {
        if (!isPlayingLocalRecording && !isPlayingCatchupMedia) retryCurrent()
        return
      }
      if (activePlayer.isPlaying || activePlayer.playWhenReady) {
        activePlayer.pause()
        activePlayer.playWhenReady = false
        _isPlaying.value = false
        updateProgressSnapshot()
        AppLogger.log("Playback paused")
      } else {
        if (activePlayer.playbackState == Player.STATE_IDLE ||
          activePlayer.playbackState == Player.STATE_ENDED
        ) {
          if (isPlayingLocalRecording || isPlayingCatchupMedia) {
            activePlayer.seekTo(0L)
            activePlayer.prepare()
            activePlayer.playWhenReady = true
            activePlayer.play()
            _isPlaying.value = true
            updateProgressSnapshot()
            AppLogger.log("VOD replayed from start")
          } else {
            retryCurrent()
          }
        } else {
          activePlayer.playWhenReady = true
          activePlayer.play()
          _isPlaying.value = true
          updateProgressSnapshot()
          AppLogger.log("Playback resumed")
        }
      }
    } catch (t: Throwable) {
      AppLogger.logError("togglePlayPause", t)
    }
  }

  fun seekByMillis(deltaMs: Long) {
    val player = exoPlayerInstance ?: return
    try {
      val finiteVod = isPlayingLocalRecording || isPlayingCatchupMedia
      if (!player.isCurrentMediaItemSeekable && !finiteVod) return
      val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: Long.MAX_VALUE
      val target = (player.currentPosition + deltaMs).coerceIn(0L, duration)
      player.seekTo(target)
      updateProgressSnapshot()
    } catch (t: Throwable) {
      AppLogger.logError("seekByMillis", t)
    }
  }

  fun seekToPositionMillis(positionMs: Long) {
    val player = exoPlayerInstance ?: return
    try {
      val finiteVod = isPlayingLocalRecording || isPlayingCatchupMedia
      if (!player.isCurrentMediaItemSeekable && !finiteVod) return
      val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: Long.MAX_VALUE
      player.seekTo(positionMs.coerceIn(0L, duration))
      updateProgressSnapshot()
    } catch (t: Throwable) {
      AppLogger.logError("seekToPositionMillis", t)
    }
  }

  private fun currentPlaybackEpochOrTarget(): Long? {
    pendingTimeshiftEpochMs?.let { return it }
    val activeEpoch = activeTimeshiftTargetEpochMs ?: return null
    val elapsed = (System.currentTimeMillis() - activeTimeshiftSeekSystemMs).coerceAtLeast(0L)
    return activeEpoch + elapsed
  }

  private fun tryConsumePendingTimeshift() {
    val targetEpoch = pendingTimeshiftEpochMs ?: return
    if (isPlayingLocalRecording) {
      pendingTimeshiftEpochMs = null
      pendingTimeshiftDeadlineMs = 0L
      return
    }
    if (pendingTimeshiftDeadlineMs > 0L && System.currentTimeMillis() > pendingTimeshiftDeadlineMs) {
      AppLogger.log("Pending timeshift seek expired for epoch=$targetEpoch")
      pendingTimeshiftEpochMs = null
      pendingTimeshiftDeadlineMs = 0L
      return
    }
    if (seekToEpochMillis(targetEpoch)) {
      pendingTimeshiftEpochMs = null
      pendingTimeshiftDeadlineMs = 0L
    }
  }

  fun seekToEpochMillis(epochMs: Long): Boolean {
    if (isPlayingLocalRecording) return false
    val player = exoPlayerInstance ?: return false
    return try {
      val (windowStartEpoch, windowDuration) = computeTimelineWindowSnapshot(player)
      if (!player.isCurrentMediaItemSeekable ||
        windowDuration < AppConstants.MIN_TIMESHIFT_WINDOW_MS ||
        windowStartEpoch <= 0L
      ) {
        return false
      }
      val targetPos =
        calculateSafeLiveTimeshiftSeekPositionMs(
          windowStartEpochMs = windowStartEpoch,
          durationMs = windowDuration,
          targetEpochMs = epochMs,
        ) ?: return false
      player.seekTo(targetPos)
      if (!player.isPlaying) {
        player.playWhenReady = true
        player.play()
      }
      activeTimeshiftTargetEpochMs = epochMs
      activeTimeshiftSeekSystemMs = System.currentTimeMillis()
      updateProgressSnapshot()
      AppLogger.log("Timeshift seek to epoch=$epochMs -> pos=${targetPos}ms (window=${windowDuration}ms)")
      true
    } catch (t: Throwable) {
      AppLogger.logError("seekToEpochMillis", t)
      false
    }
  }

  fun jumpToLive() {
    if (isPlayingLocalRecording) return
    val player = exoPlayerInstance ?: return
    try {
      pendingTimeshiftEpochMs = null
      pendingTimeshiftDeadlineMs = 0L
      activeTimeshiftTargetEpochMs = null
      activeTimeshiftSeekSystemMs = 0L
      player.seekToDefaultPosition()
      if (!player.isPlaying) {
        player.playWhenReady = true
        player.play()
      }
      updateProgressSnapshot()
      AppLogger.log("Jumped back to live edge")
    } catch (t: Throwable) {
      AppLogger.logError("jumpToLive", t)
    }
  }

  fun pausePlayer() {
    try {
      exoPlayerInstance?.pause()
      _isPlaying.value = false
      updateProgressSnapshot()
    } catch (t: Throwable) {
      AppLogger.logError("pausePlayer", t)
    }
  }

  fun selectVideoQuality(option: VideoQualityOption) {
    val player = exoPlayerInstance ?: return
    try {
      val builder = player.trackSelectionParameters.buildUpon()
      if (option.isAutoOption) {
        builder.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        AppLogger.log("Video quality set to Auto (Adaptive)")
      } else {
        val group = player.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        builder.setOverrideForType(
          TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex))
        )
        AppLogger.log("Video quality set to: ${option.label}")
      }
      player.trackSelectionParameters = builder.build()
      parseTracks(player.currentTracks)
      refreshTrackAndTelemetryInfo()
    } catch (t: Throwable) {
      AppLogger.logError("selectVideoQuality", t)
    }
  }

  fun selectAudioTrack(option: MediaTrackOption) {
    val player = exoPlayerInstance ?: return
    try {
      val tracks = player.currentTracks
      val group = tracks.groups.getOrNull(option.groupIndex) ?: return
      player.trackSelectionParameters =
        player.trackSelectionParameters
          .buildUpon()
          .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
          .setOverrideForType(
            TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex))
          )
          .build()
      AppLogger.log("Selected audio track: ${option.label}")
      parseTracks(player.currentTracks)
    } catch (t: Throwable) {
      AppLogger.logError("selectAudioTrack", t)
    }
  }

  fun selectSubtitleTrack(option: MediaTrackOption) {
    val player = exoPlayerInstance ?: return
    try {
      val builder = player.trackSelectionParameters.buildUpon()
      if (option.isDisabledOption) {
        builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        AppLogger.log("Subtitles disabled")
      } else {
        val group = player.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        builder
          .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
          .setOverrideForType(
            TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex))
          )
        AppLogger.log("Selected subtitle track: ${option.label}")
      }
      player.trackSelectionParameters = builder.build()
      parseTracks(player.currentTracks)
    } catch (t: Throwable) {
      AppLogger.logError("selectSubtitleTrack", t)
    }
  }

  private fun playTargetOrResolveVavoo(
    targetUrl: String,
    isBackupSwitch: Boolean,
  ) {
    val cleanTarget = targetUrl.trim()
    if (!VavooStreamResolver.isVavooUri(cleanTarget)) {
      val isVavooHttp = VavooStreamResolver.isVavooHttpStreamUrl(cleanTarget)
      activeCatchupHeaders =
        when {
          !isBackupSwitch -> resolvedPrimaryHeaders
          isVavooHttp -> VavooStreamResolver.defaultStreamHeaders(cleanTarget)
          else -> NewsStreamResolver.customHeadersForResolvedUrl(cleanTarget)
        }
      startStreamInternal(cleanTarget, isVavooStream = isVavooHttp || activeCatchupHeaders.containsKey("mediahubmx-signature"))
      return
    }

    val expectedGen = tuneGeneration
    val ch = currentChannel
    val expectedChannelId = ch?.id
    resolveJob?.cancel()
    _status.value = PlaybackStatus.Buffering
    _telemetry.value =
      StreamTelemetry(streamUrl = cleanTarget, bufferStateLabel = "Resolving Vavoo stream...")
    resolveJob =
      scope.launch {
        try {
          val resolved =
            withTimeoutOrNull(14_000L) {
              VavooStreamResolver.resolveByUriOrChannel(
                uriOrKey = cleanTarget,
                client = okHttpClient,
                forceRefresh = isBackupSwitch,
              )
            }
          if (tuneGeneration != expectedGen || currentChannel?.id != expectedChannelId) {
            return@launch
          }
          if (resolved != null && resolved.primaryUrl.isNotBlank()) {
            activeCatchupHeaders = resolved.customHeaders
            if (!isBackupSwitch) {
              resolvedPrimaryHeaders = resolved.customHeaders
              resolvedPrimaryUrl = resolved.primaryUrl
            }
            AppLogger.log("Resolved Vavoo stream for ${ch?.nameEn ?: cleanTarget} -> ${resolved.primaryUrl}")
            startStreamInternal(resolved.primaryUrl, isVavooStream = true)
          } else {
            AppLogger.log("Vavoo resolution returned empty for ${ch?.nameEn ?: cleanTarget}")
            scheduleReconnect("Vavoo stream unavailable")
          }
        } catch (t: Throwable) {
          if (tuneGeneration == expectedGen && currentChannel?.id == expectedChannelId) {
            AppLogger.logError("playTargetOrResolveVavoo", t)
            scheduleReconnect(t.message ?: "Vavoo resolution failed")
          }
        }
      }
  }

  private fun startStreamInternal(
    streamUrl: String,
    isVavooStream: Boolean = VavooStreamResolver.isVavooHttpStreamUrl(streamUrl),
  ) {
    val activePlayer = getOrCreatePlayer()
    if (activePlayer == null) {
      _status.value = PlaybackStatus.Error("ExoPlayer unavailable")
      return
    }
    try {
      currentResolvedFromVavoo = isVavooStream || VavooStreamResolver.isVavooHttpStreamUrl(streamUrl)
      com.example.network.NetworkRuntimeConfig.setActivePlaybackVavoo(currentResolvedFromVavoo)
      currentAttemptedUrl = streamUrl
      _status.value = PlaybackStatus.Buffering
      _telemetry.value = StreamTelemetry(streamUrl = streamUrl, bufferStateLabel = "Connecting...")

      val isExplicitHls =
        streamUrl.contains(".m3u8", ignoreCase = true) ||
          streamUrl.contains("m3u8", ignoreCase = true)

      val mediaItemBuilder =
        MediaItem.Builder()
          .setUri(streamUrl)

      if (isExplicitHls) {
        mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        val source = hlsMediaSourceFactory.createMediaSource(mediaItemBuilder.build())
        activePlayer.setMediaSource(source)
      } else {
        activePlayer.setMediaItem(mediaItemBuilder.build())
      }

      activePlayer.prepare()
      activePlayer.playWhenReady = true
      activePlayer.play()
    } catch (t: Throwable) {
      AppLogger.logError("startStreamInternal", t)
      scheduleReconnect(t.message ?: "Failed to prepare stream")
    }
  }

  private fun parseTracks(tracks: Tracks) {
    val videoList = mutableListOf<VideoQualityOption>()
    val audioList = mutableListOf<MediaTrackOption>()
    val textList = mutableListOf<MediaTrackOption>()
    var anyTextSelected = false

    val hasVideoOverride =
      exoPlayerInstance?.trackSelectionParameters?.overrides?.values?.any {
        it.type == C.TRACK_TYPE_VIDEO
      } == true

    tracks.groups.forEachIndexed { groupIdx, group ->
      when (group.type) {
        C.TRACK_TYPE_VIDEO -> {
          for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val format = group.getTrackFormat(i)
            val height = format.height.coerceAtLeast(0)
            val bitrate = format.bitrate.coerceAtLeast(0)
            val resPart = if (height > 0) "${height}p" else if (format.width > 0) "${format.width}w" else "Stream #${videoList.size + 1}"
            val ratePart =
              when {
                bitrate >= 1_000_000 -> String.format(Locale.US, "%.1f Mbps", bitrate / 1_000_000f)
                bitrate > 0 -> "${bitrate / 1000} kbps"
                else -> ""
              }
            val fpsPart = if (format.frameRate >= 45f) "${format.frameRate.toInt()}fps" else ""
            val label = listOf(resPart, ratePart, fpsPart).filter { it.isNotBlank() }.joinToString(" • ")

            videoList.add(
              VideoQualityOption(
                id = "video_${groupIdx}_$i",
                label = label,
                height = height,
                bitrate = bitrate,
                isSelected = hasVideoOverride && group.isTrackSelected(i),
                groupIndex = groupIdx,
                trackIndex = i,
                isAutoOption = false,
              )
            )
          }
        }

        C.TRACK_TYPE_AUDIO -> {
          for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val format = group.getTrackFormat(i)
            val lang = format.language?.let { Locale.forLanguageTag(it).displayLanguage }
              ?.takeIf { it.isNotBlank() } ?: "Default Audio"
            val chCount = if (format.channelCount > 0) "${format.channelCount}ch" else ""
            val kbps = if (format.bitrate > 0) "${format.bitrate / 1000} kbps" else ""
            val details = listOfNotNull(
              format.label?.takeIf { it.isNotBlank() },
              lang,
              chCount.takeIf { it.isNotBlank() },
              kbps.takeIf { it.isNotBlank() },
            ).distinct().joinToString(" • ")

            audioList.add(
              MediaTrackOption(
                id = "audio_${groupIdx}_$i",
                label = details.ifBlank { "Audio #${audioList.size + 1}" },
                language = format.language ?: "ar",
                isSelected = group.isTrackSelected(i),
                groupIndex = groupIdx,
                trackIndex = i,
              )
            )
          }
        }

        C.TRACK_TYPE_TEXT -> {
          for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val format = group.getTrackFormat(i)
            val selected = group.isTrackSelected(i)
            if (selected) anyTextSelected = true
            val lang = format.language?.let { Locale.forLanguageTag(it).displayLanguage }
              ?.takeIf { it.isNotBlank() } ?: "CC"
            val label = listOfNotNull(
              format.label?.takeIf { it.isNotBlank() },
              lang,
            ).distinct().joinToString(" • ")

            textList.add(
              MediaTrackOption(
                id = "text_${groupIdx}_$i",
                label = label.ifBlank { "Subtitle #${textList.size + 1}" },
                language = format.language ?: "und",
                isSelected = selected,
                groupIndex = groupIdx,
                trackIndex = i,
              )
            )
          }
        }
      }
    }

    val sortedQualities =
      videoList.sortedWith(compareByDescending<VideoQualityOption> { it.height }.thenByDescending { it.bitrate })

    _videoQualities.value =
      if (sortedQualities.size > 1) {
        val autoOption =
          VideoQualityOption(
            id = "video_auto",
            label = "Auto (Adaptive)",
            height = Int.MAX_VALUE,
            bitrate = Int.MAX_VALUE,
            isSelected = !hasVideoOverride,
            groupIndex = -1,
            trackIndex = -1,
            isAutoOption = true,
          )
        listOf(autoOption) + sortedQualities
      } else {
        sortedQualities
      }

    val offOption =
      MediaTrackOption(
        id = "text_off",
        label = "Off",
        language = "off",
        isSelected = !anyTextSelected,
        groupIndex = -1,
        trackIndex = -1,
        isDisabledOption = true,
      )

    _audioTracks.value = audioList
    _subtitleTracks.value = listOf(offOption) + textList
  }

  private fun refreshTrackAndTelemetryInfo() {
    val player = exoPlayerInstance ?: return
    val videoFormat = player.videoFormat
    val audioFormat = player.audioFormat

    val res =
      if (videoFormat != null && videoFormat.width > 0 && videoFormat.height > 0) {
        "${videoFormat.width} × ${videoFormat.height}"
      } else {
        "Adaptive HLS"
      }

    val fps =
      if (videoFormat != null && videoFormat.frameRate > 0f) {
        "${videoFormat.frameRate.toInt()} fps"
      } else {
        "50/60 fps"
      }

    val totalBitrate =
      ((videoFormat?.bitrate ?: 0).coerceAtLeast(0) + (audioFormat?.bitrate ?: 0).coerceAtLeast(0))
    val bitrateLabel =
      if (totalBitrate > 0) "${totalBitrate / 1000} kbps" else "Adaptive ABR"

    val vCodec = videoFormat?.sampleMimeType?.substringAfter("/")?.uppercase(Locale.US) ?: "H.264"
    val aCodec = audioFormat?.sampleMimeType?.substringAfter("/")?.uppercase(Locale.US) ?: "AAC"

    _telemetry.value =
      _telemetry.value.copy(
        resolutionLabel = res,
        videoCodec = vCodec,
        audioCodec = aCodec,
        bitrateLabel = bitrateLabel,
        frameRateLabel = fps,
        bufferStateLabel = if (player.isPlaying) "Live • ${player.totalBufferedDuration}ms" else "Buffered",
      )
  }

  private fun updateTelemetryBuffer(label: String) {
    _telemetry.value = _telemetry.value.copy(bufferStateLabel = label)
  }

  private fun scheduleReconnect(reason: String) {
    val channel = currentChannel ?: return

    if (reconnectAttempt >= AppConstants.RECONNECT_MAX_ATTEMPTS) {
      AppLogger.log("Max reconnect attempts reached for ${channel.nameEn}: $reason")
      _status.value = PlaybackStatus.Error(reason)
      onPlaybackErrorToast("تعذر تشغيل ${channel.nameAr}: $reason")
      return
    }

    reconnectAttempt += 1
    val attempt = reconnectAttempt
    _status.value = PlaybackStatus.Reconnecting(attempt, AppConstants.RECONNECT_MAX_ATTEMPTS)

    reconnectJob?.cancel()
    val expectedGen = tuneGeneration
    reconnectJob =
      scope.launch {
        try {
          val backoffMs = AppConstants.RECONNECT_BASE_DELAY_MS * (1L shl (attempt - 1).coerceAtMost(3))
          AppLogger.log("Reconnecting #$attempt/${AppConstants.RECONNECT_MAX_ATTEMPTS} in ${backoffMs}ms")
          delay(backoffMs)
          if (tuneGeneration == expectedGen && currentChannel?.id == channel.id) {
            val rawBackup = resolvedBackupUrl.ifBlank { channel.backupStreamUrl }.trim()
            val backup =
              rawBackup.takeIf { FranceTntStreamResolver.isPlayableStreamUrl(it) }.orEmpty()
            val url =
              if (MoroccanPartnerResolver.needsDynamicResolution(channel)) {
                val refreshed =
                  withTimeoutOrNull(9_000L) {
                    MoroccanPartnerResolver.resolveStream(channel, okHttpClient, forceRefresh = true)
                  }
                if (refreshed != null) {
                  resolvedPrimaryUrl = refreshed.primaryUrl
                  resolvedBackupUrl =
                    refreshed.fallbackUrl
                      .takeIf { FranceTntStreamResolver.isPlayableStreamUrl(it) }
                      .orEmpty()
                  if (refreshed.discoveredBaseUrl.isNotBlank() &&
                    refreshed.discoveredBaseUrl != channel.streamUrl
                  ) {
                    onSnrtSourceDiscovered?.invoke(channel.id, refreshed.discoveredBaseUrl)
                  }
                  refreshed.primaryUrl.ifBlank { backup }
                } else {
                  backup.ifBlank { channel.streamUrl }
                }
              } else if (SnrtStreamResolver.isSnrtOrEasyBroadcast(channel)) {
                val refreshed =
                  withTimeoutOrNull(9_000L) {
                    SnrtStreamResolver.resolveStream(channel, okHttpClient, forceRefresh = true)
                  }
                if (refreshed != null) {
                  resolvedPrimaryUrl = refreshed.primaryUrl
                  resolvedBackupUrl =
                    refreshed.fallbackUrl
                      .takeIf { FranceTntStreamResolver.isPlayableStreamUrl(it) }
                      .orEmpty()
                  if (refreshed.discoveredBaseUrl.isNotBlank() &&
                    refreshed.discoveredBaseUrl != channel.streamUrl
                  ) {
                    onSnrtSourceDiscovered?.invoke(channel.id, refreshed.discoveredBaseUrl)
                  }
                  refreshed.primaryUrl.ifBlank { backup }
                } else {
                  backup.ifBlank { channel.streamUrl }
                }
              } else if (NewsStreamResolver.needsDynamicResolution(channel)) {
                val refreshed =
                  withTimeoutOrNull(9_000L) {
                    NewsStreamResolver.resolveStream(channel, okHttpClient)
                  }
                if (refreshed != null) {
                  resolvedPrimaryUrl = refreshed.primaryUrl
                  resolvedBackupUrl =
                    refreshed.fallbackUrl
                      .takeIf { FranceTntStreamResolver.isPlayableStreamUrl(it) }
                      .orEmpty()
                  if (refreshed.discoveredBaseUrl.isNotBlank() &&
                    refreshed.discoveredBaseUrl != channel.streamUrl
                  ) {
                    onSnrtSourceDiscovered?.invoke(channel.id, refreshed.discoveredBaseUrl)
                  }
                  refreshed.primaryUrl.ifBlank { backup }
                } else {
                  backup.ifBlank { channel.streamUrl }
                }
              } else if (FranceTntStreamResolver.needsDynamicResolution(channel)) {
                FranceTntStreamResolver.invalidateRememberedUrl(channel, currentAttemptedUrl)
                VavooStreamResolver.invalidateResolvedCache(channel.id)
                val refreshed =
                  withTimeoutOrNull(14_000L) {
                    FranceTntStreamResolver.resolveStream(channel, okHttpClient, forceRefresh = true)
                  }
                if (refreshed != null) {
                  resolvedPrimaryHeaders = refreshed.customHeaders
                  activeCatchupHeaders = refreshed.customHeaders
                  resolvedPrimaryUrl = refreshed.primaryUrl
                  resolvedBackupUrl =
                    refreshed.fallbackUrl
                      .takeIf {
                        FranceTntStreamResolver.isPlayableStreamUrl(it) &&
                          FranceTntStreamResolver.isUrlAllowedByChannelOverride(channel, it)
                      }
                      .orEmpty()
                  if (refreshed.discoveredBaseUrl.isNotBlank() &&
                    refreshed.discoveredBaseUrl != channel.streamUrl
                  ) {
                    onSnrtSourceDiscovered?.invoke(channel.id, refreshed.discoveredBaseUrl)
                  }
                  when {
                    refreshed.primaryUrl.isNotBlank() &&
                      !refreshed.primaryUrl.equals(currentAttemptedUrl, ignoreCase = true) ->
                      refreshed.primaryUrl
                    resolvedBackupUrl.isNotBlank() &&
                      !resolvedBackupUrl.equals(currentAttemptedUrl, ignoreCase = true) ->
                      resolvedBackupUrl
                    else ->
                      backup.ifBlank { refreshed.primaryUrl }
                  }
                } else {
                  backup.ifBlank { channel.streamUrl }
                }
              } else if (activeUrlIndex == 1 && backup.isNotEmpty()) {
                backup
              } else {
                channel.streamUrl.ifBlank { backup }
              }
            if (url.isNotBlank()) {
              playTargetOrResolveVavoo(
                targetUrl = url,
                isBackupSwitch = url != resolvedPrimaryUrl && url == backup && backup.isNotBlank(),
              )
            }
          }
        } catch (t: Throwable) {
          AppLogger.logError("scheduleReconnect coroutine", t)
        }
      }
  }

  private fun startProgressPolling() {
    progressJob?.cancel()
    progressJob =
      scope.launch {
        while (true) {
          updateProgressSnapshot()
          delay(500L)
        }
      }
  }

  private fun computeTimelineWindowSnapshot(player: ExoPlayer): Pair<Long, Long> {
    val timeline = player.currentTimeline
    val hasWindow = !timeline.isEmpty && timeline.windowCount > 0
    var timelineDuration = 0L
    var timelineStartEpoch = 0L
    if (hasWindow) {
      timeline.getWindow(0, timelineWindow)
      if (timelineWindow.durationMs != C.TIME_UNSET && timelineWindow.durationMs > 0L) {
        timelineDuration = timelineWindow.durationMs
      }
      if (timelineWindow.windowStartTimeMs != C.TIME_UNSET && timelineWindow.windowStartTimeMs > 0L) {
        timelineStartEpoch = timelineWindow.windowStartTimeMs
      }
    }
    val rawDuration = player.duration
    val playerDuration = if (rawDuration != C.TIME_UNSET && rawDuration > 0L) rawDuration else 0L
    val effectiveDuration = maxOf(timelineDuration, playerDuration)
    val nowMillis = System.currentTimeMillis()
    val timelineEndDeltaMs =
      if (timelineStartEpoch > 0L && effectiveDuration > 0L) {
        kotlin.math.abs((timelineStartEpoch + effectiveDuration) - nowMillis)
      } else {
        Long.MAX_VALUE
      }
    val hasPlausibleTimelineEpoch = timelineStartEpoch > 0L && timelineEndDeltaMs <= 5L * 60_000L
    val effectiveStart =
      when {
        hasPlausibleTimelineEpoch -> timelineStartEpoch
        !(isPlayingLocalRecording || isPlayingCatchupMedia) &&
          player.isCurrentMediaItemDynamic &&
          effectiveDuration >= AppConstants.MIN_TIMESHIFT_WINDOW_MS ->
          (nowMillis - effectiveDuration).coerceAtLeast(1L)
        timelineStartEpoch > 0L -> timelineStartEpoch
        else -> 0L
      }
    return effectiveStart to effectiveDuration
  }

  private fun updateProgressSnapshot() {
    val player = exoPlayerInstance
    if (player == null) {
      _playbackProgress.value = PlaybackProgressState()
      return
    }
    val local = isPlayingLocalRecording || isPlayingCatchupMedia
    val (windowStartEpoch, duration) = computeTimelineWindowSnapshot(player)
    val pos =
      player.currentPosition
        .coerceAtLeast(0L)
        .let { if (duration > 0L) it.coerceAtMost(duration) else it }
    val seekable =
      player.isCurrentMediaItemSeekable &&
        (local || (player.isCurrentMediaItemDynamic && duration >= AppConstants.MIN_TIMESHIFT_WINDOW_MS))
    val liveOffset =
      if (!local && player.isCurrentMediaItemDynamic && duration > 0L) {
        (duration - pos).coerceAtLeast(0L)
      } else {
        0L
      }
    val isTimeshifted =
      !local && seekable && duration >= AppConstants.MIN_TIMESHIFT_WINDOW_MS && liveOffset > 25_000L
    val dvrWindow =
      if (!local && seekable && duration >= AppConstants.MIN_TIMESHIFT_WINDOW_MS) duration else 0L
    _playbackProgress.value =
      PlaybackProgressState(
        positionMs = pos,
        durationMs = duration,
        isSeekable = seekable,
        liveOffsetMs = liveOffset,
        isTimeshifted = isTimeshifted,
        isLocalRecording = local,
        windowStartEpochMs = if (dvrWindow > 0L) windowStartEpoch else 0L,
        dvrWindowMs = dvrWindow,
      )
  }

  fun release() {
    try {
      progressJob?.cancel()
      resolveJob?.cancel()
      reconnectJob?.cancel()
      exoPlayerInstance?.removeListener(playerListener)
      exoPlayerInstance?.release()
      exoPlayerInstance = null
      AppLogger.log("ExoPlayer released.")
    } catch (t: Throwable) {
      AppLogger.logError("MubasherPlayerManager.release", t)
    }
  }

  private fun isDiscontinuityFailure(error: Throwable?): Boolean {
    var cursor = error
    while (cursor != null) {
      if (cursor is AudioSink.UnexpectedDiscontinuityException) return true
      cursor = cursor.cause
    }
    return false
  }

  private fun findHttpStatusCode(error: Throwable?): Int? {
    var cursor = error
    while (cursor != null) {
      if (cursor is HttpDataSource.InvalidResponseCodeException) {
        return cursor.responseCode
      }
      cursor = cursor.cause
    }
    return null
  }

  companion object {
    fun calculateTimeshiftSeekPositionMs(
      windowStartEpochMs: Long,
      durationMs: Long,
      targetEpochMs: Long,
    ): Long? {
      if (durationMs < AppConstants.MIN_TIMESHIFT_WINDOW_MS || windowStartEpochMs <= 0L) return null
      val windowEndEpochMs = windowStartEpochMs + durationMs
      if (targetEpochMs > windowEndEpochMs) return null
      val maxSeekablePos = (durationMs - 15_000L).coerceAtLeast(0L)
      return (targetEpochMs - windowStartEpochMs).coerceIn(0L, maxSeekablePos)
    }

    fun calculateSafeLiveTimeshiftSeekPositionMs(
      windowStartEpochMs: Long,
      durationMs: Long,
      targetEpochMs: Long,
    ): Long? {
      if (durationMs < AppConstants.MIN_TIMESHIFT_WINDOW_MS || windowStartEpochMs <= 0L) return null
      val windowEndEpochMs = windowStartEpochMs + durationMs
      if (targetEpochMs > windowEndEpochMs + 90_000L) return null
      val maxSeekablePos = (durationMs - 15_000L).coerceAtLeast(0L)
      val minSafePos = minOf(25_000L, maxSeekablePos)
      return (targetEpochMs - windowStartEpochMs).coerceIn(minSafePos, maxSeekablePos)
    }

    fun formatTimeshiftDurationLabel(windowMs: Long, language: AppLanguage): String {
      val totalMinutes = (windowMs / 60_000L).coerceAtLeast(1L)
      val hours = totalMinutes / 60L
      val mins = totalMinutes % 60L
      return when (language) {
        AppLanguage.ARABIC ->
          when {
            hours > 0L && mins > 0L -> "${hours}س ${mins}د"
            hours > 0L -> "${hours}س"
            else -> "${mins}د"
          }
        else ->
          when {
            hours > 0L && mins > 0L -> "${hours}h ${mins}m"
            hours > 0L -> "${hours}h"
            else -> "${mins}m"
          }
      }
    }
  }
}

@OptIn(UnstableApi::class)
private class DiscontinuityTolerantAudioSink(
  delegate: AudioSink,
) : ForwardingAudioSink(delegate) {

  private var lastAudioPtsUs: Long = C.TIME_UNSET

  override fun setListener(listener: AudioSink.Listener) {
    val safeListener =
      Proxy.newProxyInstance(
        AudioSink.Listener::class.java.classLoader,
        arrayOf(AudioSink.Listener::class.java),
      ) { _, method, args ->
        if (method.name == "onAudioSinkError") {
          val err = args?.firstOrNull() as? Throwable
          if (err is AudioSink.UnexpectedDiscontinuityException) {
            AppLogger.log(
              "Audio PTS discontinuity handled smoothly (expected=${err.expectedPresentationTimeUs}, got=${err.actualPresentationTimeUs})"
            )
            return@newProxyInstance null
          }
        }
        try {
          method.invoke(listener, *(args ?: emptyArray()))
        } catch (ite: InvocationTargetException) {
          throw ite.targetException
        }
      } as AudioSink.Listener
    super.setListener(safeListener)
  }

  override fun handleDiscontinuity() {
    lastAudioPtsUs = C.TIME_UNSET
    super.handleDiscontinuity()
  }

  override fun flush() {
    lastAudioPtsUs = C.TIME_UNSET
    super.flush()
  }

  override fun reset() {
    lastAudioPtsUs = C.TIME_UNSET
    super.reset()
  }

  override fun handleBuffer(
    buffer: ByteBuffer,
    presentationTimeUs: Long,
    encodedAccessUnitCount: Int,
  ): Boolean {
    val prevPts = lastAudioPtsUs
    if (prevPts != C.TIME_UNSET && presentationTimeUs != C.TIME_UNSET) {
      if (presentationTimeUs < prevPts - 50_000L || presentationTimeUs - prevPts > 150_000L) {
        AppLogger.log(
          "Proactive audio PTS resync before jump (prev=$prevPts, next=$presentationTimeUs)"
        )
        super.handleDiscontinuity()
      }
    }
    val handled = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    if (handled && presentationTimeUs != C.TIME_UNSET) {
      lastAudioPtsUs = presentationTimeUs
    }
    return handled
  }
}
