package com.example.player

import com.example.config.AppConstants
import com.example.model.ActiveRecordingState
import com.example.model.Channel
import com.example.model.RecordingItem
import com.example.util.AppLogger
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlin.math.abs

class HlsDvrRecorder(
  private val httpClient: OkHttpClient,
) {
  data class HlsVariant(
    val url: String,
    val height: Int,
    val bitrate: Int,
  )

  private val _activeRecording = MutableStateFlow<ActiveRecordingState?>(null)
  val activeRecording: StateFlow<ActiveRecordingState?> = _activeRecording.asStateFlow()

  private var recordingJob: Job? = null
  private val stopRequested = AtomicBoolean(false)

  fun isRecording(): Boolean = _activeRecording.value != null

  fun startRecording(
    scope: CoroutineScope,
    channel: Channel,
    streamUrl: String,
    programTitle: String,
    channelDisplayName: String,
    targetFile: File,
    preferredHeight: Int,
    preferredBitrate: Int,
    preferredQualityLabel: String,
    targetEndMillis: Long? = null,
    isAutoDaily: Boolean = false,
    onCompleted: (Result<RecordingItem>) -> Unit,
  ) {
    if (recordingJob?.isActive == true) {
      onCompleted(Result.failure(IllegalStateException("Recording already in progress")))
      return
    }
    val cleanStreamUrl = streamUrl.trim()
    if (cleanStreamUrl.isEmpty()) {
      onCompleted(Result.failure(IllegalArgumentException("No active stream URL to record")))
      return
    }

    stopRequested.set(false)
    val startMillis = System.currentTimeMillis()
    val initialQualityLabel =
      preferredQualityLabel.ifBlank {
        if (preferredHeight > 0) "${preferredHeight}p" else "Auto"
      }

    _activeRecording.value =
      ActiveRecordingState(
        channelId = channel.id,
        channelName = channelDisplayName,
        programTitle = programTitle,
        qualityLabel = initialQualityLabel,
        startedAtMillis = startMillis,
        elapsedSeconds = 0L,
        bytesWritten = 0L,
        targetEndMillis = targetEndMillis,
      )

    recordingJob =
      scope.launch(Dispatchers.IO) {
        var bytesWritten = 0L
        var actualQualityLabel = initialQualityLabel
        var output: BufferedOutputStream? = null

        try {
          targetFile.parentFile?.mkdirs()
          val (mediaPlaylistUrl, chosenVariant) =
            resolveMediaPlaylistUrl(
              masterOrMediaUrl = cleanStreamUrl,
              preferredHeight = preferredHeight,
              preferredBitrate = preferredBitrate,
            )
          if (chosenVariant != null && chosenVariant.height > 0 && preferredHeight <= 0) {
            actualQualityLabel = "${chosenVariant.height}p"
            _activeRecording.value = _activeRecording.value?.copy(qualityLabel = actualQualityLabel)
          }

          AppLogger.log("DVR recording started -> ${targetFile.name} ($actualQualityLabel) from $mediaPlaylistUrl")
          output = BufferedOutputStream(FileOutputStream(targetFile, false), 64 * 1024)

          val seenSegments = ArrayDeque<String>()
          val seenSet = HashSet<String>()
          var initSegmentWritten = false

          while (isActive && !stopRequested.get()) {
            val now = System.currentTimeMillis()
            if (targetEndMillis != null && now >= targetEndMillis) {
              AppLogger.log("DVR scheduled end time reached for $programTitle")
              break
            }

            val playlistText = fetchText(mediaPlaylistUrl)
            if (playlistText != null) {
              var mapUrl: String? = null
              var targetDurationSec = 4L
              val segmentUrls = mutableListOf<String>()
              var hasEndList = false

              playlistText.lineSequence().forEach { rawLine ->
                val line = rawLine.trim()
                when {
                  line.isEmpty() -> Unit
                  line.startsWith("#EXT-X-TARGETDURATION:", ignoreCase = true) -> {
                    targetDurationSec =
                      line.substringAfter(':').trim().toDoubleOrNull()?.toLong()?.coerceIn(2L, 10L) ?: 4L
                  }
                  line.startsWith("#EXT-X-MAP:", ignoreCase = true) -> {
                    val uri = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.getOrNull(1)
                    if (!uri.isNullOrBlank()) {
                      mapUrl = resolveRelativeUrl(mediaPlaylistUrl, uri)
                    }
                  }
                  line.startsWith("#EXT-X-ENDLIST", ignoreCase = true) -> {
                    hasEndList = true
                  }
                  line.startsWith("#") -> Unit
                  else -> {
                    segmentUrls.add(resolveRelativeUrl(mediaPlaylistUrl, line))
                  }
                }
              }

              if (!initSegmentWritten && !mapUrl.isNullOrBlank()) {
                val initBytes = fetchBytes(mapUrl!!)
                if (initBytes != null && initBytes.isNotEmpty()) {
                  output.write(initBytes)
                  bytesWritten += initBytes.size
                  initSegmentWritten = true
                }
              }

              for (segUrl in segmentUrls) {
                if (!isActive || stopRequested.get()) break
                if (targetEndMillis != null && System.currentTimeMillis() >= targetEndMillis) break
                if (segUrl in seenSet) continue

                val segBytes = fetchBytes(segUrl)
                if (segBytes != null && segBytes.isNotEmpty()) {
                  output.write(segBytes)
                  bytesWritten += segBytes.size
                  seenSet.add(segUrl)
                  seenSegments.addLast(segUrl)
                  while (seenSegments.size > 400) {
                    seenSet.remove(seenSegments.removeFirst())
                  }
                }
                _activeRecording.value =
                  _activeRecording.value?.copy(
                    elapsedSeconds = ((System.currentTimeMillis() - startMillis) / 1000L).coerceAtLeast(0L),
                    bytesWritten = bytesWritten,
                  )
              }

              output.flush()
              if (hasEndList) break

              val sleepMs = ((targetDurationSec * 1000L) / 2L).coerceIn(1500L, 4000L)
              var slept = 0L
              while (slept < sleepMs && isActive && !stopRequested.get()) {
                val step = minOf(300L, sleepMs - slept)
                delay(step)
                slept += step
                _activeRecording.value =
                  _activeRecording.value?.copy(
                    elapsedSeconds = ((System.currentTimeMillis() - startMillis) / 1000L).coerceAtLeast(0L),
                    bytesWritten = bytesWritten,
                  )
              }
            } else {
              delay(1500L)
              _activeRecording.value =
                _activeRecording.value?.copy(
                  elapsedSeconds = ((System.currentTimeMillis() - startMillis) / 1000L).coerceAtLeast(0L),
                  bytesWritten = bytesWritten,
                )
            }
          }

          output.flush()
          output.close()
          output = null

          val endMillis = System.currentTimeMillis()
          val finalSize = if (targetFile.exists()) targetFile.length() else 0L
          if (finalSize > 0L) {
            val item =
              RecordingItem(
                id = "rec_${UUID.randomUUID().toString().take(8)}",
                channelId = channel.id,
                channelNameAr = channel.nameAr,
                channelNameEn = channel.nameEn,
                programTitle = programTitle,
                filePath = targetFile.absolutePath,
                startMillis = startMillis,
                endMillis = endMillis,
                durationMillis = (endMillis - startMillis).coerceAtLeast(1000L),
                fileSizeBytes = finalSize,
                qualityLabel = actualQualityLabel,
                isAutoDaily = isAutoDaily,
              )
            AppLogger.log("DVR recording saved: ${targetFile.name} (${finalSize / 1024} KB)")
            onCompleted(Result.success(item))
          } else {
            runCatching { targetFile.delete() }
            onCompleted(Result.failure(IllegalStateException("No video segments captured")))
          }
        } catch (t: Throwable) {
          AppLogger.logError("HlsDvrRecorder", t)
          runCatching { output?.flush(); output?.close() }
          val partialSize = if (targetFile.exists()) targetFile.length() else 0L
          if (partialSize > 32_768L) {
            val endMillis = System.currentTimeMillis()
            val item =
              RecordingItem(
                id = "rec_${UUID.randomUUID().toString().take(8)}",
                channelId = channel.id,
                channelNameAr = channel.nameAr,
                channelNameEn = channel.nameEn,
                programTitle = programTitle,
                filePath = targetFile.absolutePath,
                startMillis = startMillis,
                endMillis = endMillis,
                durationMillis = (endMillis - startMillis).coerceAtLeast(1000L),
                fileSizeBytes = partialSize,
                qualityLabel = actualQualityLabel,
                isAutoDaily = isAutoDaily,
              )
            onCompleted(Result.success(item))
          } else {
            runCatching { targetFile.delete() }
            onCompleted(Result.failure(t))
          }
        } finally {
          runCatching { output?.close() }
          _activeRecording.value = null
        }
      }
  }

  fun stopRecording() {
    stopRequested.set(true)
  }

  private fun resolveMediaPlaylistUrl(
    masterOrMediaUrl: String,
    preferredHeight: Int,
    preferredBitrate: Int,
  ): Pair<String, HlsVariant?> {
    val body = fetchText(masterOrMediaUrl) ?: return masterOrMediaUrl to null
    val variants = parseMasterVariants(body, masterOrMediaUrl)
    if (variants.isEmpty()) return masterOrMediaUrl to null
    val selected = selectVariant(variants, preferredHeight, preferredBitrate)
    return (selected?.url ?: masterOrMediaUrl) to selected
  }

  private fun fetchText(url: String): String? =
    runCatching {
      val req =
        Request.Builder()
          .url(url)
          .header("User-Agent", AppConstants.STREAM_USER_AGENT)
          .build()
      httpClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return@runCatching null
        resp.body?.string()
      }
    }.getOrNull()

  private fun fetchBytes(url: String): ByteArray? =
    runCatching {
      val req =
        Request.Builder()
          .url(url)
          .header("User-Agent", AppConstants.STREAM_USER_AGENT)
          .build()
      httpClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return@runCatching null
        resp.body?.bytes()
      }
    }.getOrNull()

  companion object {
    internal fun parseMasterVariants(
      playlistText: String,
      baseUrl: String,
    ): List<HlsVariant> {
      if (!playlistText.contains("#EXT-X-STREAM-INF", ignoreCase = true)) return emptyList()
      val variants = mutableListOf<HlsVariant>()
      val lines = playlistText.lines()
      var pendingHeight = 0
      var pendingBitrate = 0
      var expectingUri = false

      for (rawLine in lines) {
        val line = rawLine.trim()
        if (line.isEmpty()) continue
        if (line.startsWith("#EXT-X-STREAM-INF:", ignoreCase = true)) {
          pendingBitrate =
            Regex("""BANDWIDTH=(\d+)""", RegexOption.IGNORE_CASE)
              .find(line)
              ?.groupValues
              ?.getOrNull(1)
              ?.toIntOrNull() ?: 0
          pendingHeight =
            Regex("""RESOLUTION=\d+x(\d+)""", RegexOption.IGNORE_CASE)
              .find(line)
              ?.groupValues
              ?.getOrNull(1)
              ?.toIntOrNull() ?: 0
          expectingUri = true
        } else if (expectingUri && !line.startsWith("#")) {
          variants.add(
            HlsVariant(
              url = resolveRelativeUrl(baseUrl, line),
              height = pendingHeight,
              bitrate = pendingBitrate,
            )
          )
          expectingUri = false
        } else if (line.startsWith("#")) {
          // ignore other tags
        }
      }
      return variants
    }

    internal fun selectVariant(
      variants: List<HlsVariant>,
      preferredHeight: Int,
      preferredBitrate: Int,
    ): HlsVariant? {
      if (variants.isEmpty()) return null
      if (preferredHeight <= 0) {
        return variants.maxWithOrNull(compareBy<HlsVariant> { it.height }.thenBy { it.bitrate })
      }
      val exactHeightMatches = variants.filter { it.height == preferredHeight }
      if (exactHeightMatches.isNotEmpty()) {
        return if (preferredBitrate > 0) {
          exactHeightMatches.minByOrNull { abs(it.bitrate - preferredBitrate) }
        } else {
          exactHeightMatches.maxByOrNull { it.bitrate }
        }
      }
      return variants.minWithOrNull(
        compareBy<HlsVariant> {
          if (it.height > 0) abs(it.height - preferredHeight) else Int.MAX_VALUE / 2
        }.thenBy {
          if (preferredBitrate > 0) abs(it.bitrate - preferredBitrate) else -it.bitrate
        }
      )
    }

    internal fun resolveRelativeUrl(baseUrl: String, ref: String): String {
      val cleanRef = ref.trim()
      if (cleanRef.startsWith("http://", ignoreCase = true) ||
        cleanRef.startsWith("https://", ignoreCase = true)
      ) {
        return cleanRef
      }
      return runCatching {
        URI(baseUrl).resolve(cleanRef).toString()
      }.getOrDefault(cleanRef)
    }
  }
}
