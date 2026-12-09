package com.example.data

import android.content.Context
import com.example.BuildConfig
import com.example.config.AppConstants
import com.example.model.Channel
import com.example.util.AppLogger
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class LogoCacheStatus(
  val enabled: Boolean = false,
  val cachedCount: Int = 0,
  val totalChannels: Int = 0,
  val totalBytes: Long = 0L,
  val isDownloading: Boolean = false,
)

object LogoCacheManager {
  private const val LOGOS_DIR_NAME = "channel_logos"
  private const val MIN_VALID_IMAGE_BYTES = 64
  private const val MAX_VALID_IMAGE_BYTES = 8 * 1024 * 1024

  private val cachedFilesByUrl = ConcurrentHashMap<String, File>()
  private val syncMutex = Mutex()

  private val _enabledFlow = MutableStateFlow(false)
  val enabledFlow: StateFlow<Boolean> = _enabledFlow.asStateFlow()

  private val _cacheRevision = MutableStateFlow(0)
  val cacheRevision: StateFlow<Int> = _cacheRevision.asStateFlow()

  private val _statusFlow = MutableStateFlow(LogoCacheStatus())
  val statusFlow: StateFlow<LogoCacheStatus> = _statusFlow.asStateFlow()

  fun initialize(context: Context) {
    val prefs = context.getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)
    val enabled = prefs.getBoolean(AppConstants.KEY_SAVE_LOGOS_LOCALLY, false)
    _enabledFlow.value = enabled
    _statusFlow.update { it.copy(enabled = enabled) }
  }

  fun setEnabled(
    context: Context,
    enabled: Boolean,
  ) {
    context.getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putBoolean(AppConstants.KEY_SAVE_LOGOS_LOCALLY, enabled)
      .apply()
    _enabledFlow.value = enabled
    _statusFlow.update { it.copy(enabled = enabled) }
    _cacheRevision.update { it + 1 }
  }

  fun resolveModel(
    context: Context,
    logoUrl: String,
  ): Any {
    val cleanUrl = logoUrl.trim()
    if (cleanUrl.isEmpty() || !_enabledFlow.value) return cleanUrl
    val existing = cachedFilesByUrl[cleanUrl]
    if (existing != null && existing.exists() && existing.length() >= MIN_VALID_IMAGE_BYTES) {
      return existing
    }
    val candidate = localFileForUrl(context.filesDir, cleanUrl)
    return if (candidate.exists() && candidate.length() >= MIN_VALID_IMAGE_BYTES) {
      cachedFilesByUrl[cleanUrl] = candidate
      candidate
    } else {
      cleanUrl
    }
  }

  suspend fun refreshStats(
    context: Context,
    channels: List<Channel>,
  ) = withContext(Dispatchers.IO) {
    val logosDir = File(context.filesDir, LOGOS_DIR_NAME)
    val distinctUrls =
      channels
        .map { it.logoUrl.trim() }
        .filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
        .distinct()

    var count = 0
    var bytes = 0L
    if (distinctUrls.isNotEmpty()) {
      distinctUrls.forEach { url ->
        val f = localFileForUrl(context.filesDir, url)
        if (f.exists() && f.length() >= MIN_VALID_IMAGE_BYTES) {
          cachedFilesByUrl[url] = f
          count += 1
          bytes += f.length()
        }
      }
    } else if (logosDir.exists()) {
      logosDir.listFiles()?.forEach { f ->
        if (f.isFile && !f.name.endsWith(".part") && f.length() >= MIN_VALID_IMAGE_BYTES) {
          count += 1
          bytes += f.length()
        }
      }
    }

    _statusFlow.update {
      it.copy(
        enabled = _enabledFlow.value,
        cachedCount = count,
        totalChannels = distinctUrls.size,
        totalBytes = bytes,
      )
    }
  }

  suspend fun syncChannelLogos(
    context: Context,
    channels: List<Channel>,
    httpClient: OkHttpClient,
    forceRedownload: Boolean = false,
  ): Int =
    withContext(Dispatchers.IO) {
      syncMutex.withLock {
        val logosDir = File(context.filesDir, LOGOS_DIR_NAME).apply { mkdirs() }
        val distinctUrls =
          channels
            .map { it.logoUrl.trim() }
            .filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
            .distinct()

        if (distinctUrls.isEmpty()) {
          _statusFlow.update {
            it.copy(
              enabled = _enabledFlow.value,
              cachedCount = 0,
              totalChannels = 0,
              totalBytes = 0L,
              isDownloading = false,
            )
          }
          return@withLock 0
        }

        _statusFlow.update {
          it.copy(
            enabled = _enabledFlow.value,
            totalChannels = distinctUrls.size,
            isDownloading = true,
          )
        }

        val logoClient =
          httpClient.newBuilder()
            .proxy(java.net.Proxy.NO_PROXY)
            .proxySelector(java.net.ProxySelector.getDefault())
            .build()

        var newlyDownloaded = 0
        try {
          val pendingUrls =
            distinctUrls.filter { url ->
              val target = localFileForUrl(context.filesDir, url)
              forceRedownload || !target.exists() || target.length() < MIN_VALID_IMAGE_BYTES
            }

          pendingUrls.chunked(4).forEach { batch ->
            val batchResults =
              coroutineScope {
                batch.map { url ->
                  async {
                    downloadSingleLogo(logosDir, url, logoClient)
                  }
                }.awaitAll()
              }
            newlyDownloaded += batchResults.count { it }
            updateStatsSnapshot(context, distinctUrls, isDownloading = true)
          }
        } catch (t: Throwable) {
          AppLogger.logError("LogoCacheManager.syncChannelLogos", t)
        } finally {
          updateStatsSnapshot(context, distinctUrls, isDownloading = false)
          _cacheRevision.update { it + 1 }
        }
        newlyDownloaded
      }
    }

  suspend fun clearLocalLogos(
    context: Context,
    channels: List<Channel>,
  ): Unit =
    withContext(Dispatchers.IO) {
      syncMutex.withLock {
        val logosDir = File(context.filesDir, LOGOS_DIR_NAME)
        if (logosDir.exists()) {
          logosDir.listFiles()?.forEach { f ->
            runCatching { f.delete() }
          }
        }
        cachedFilesByUrl.clear()
        val totalDistinct =
          channels
            .map { it.logoUrl.trim() }
            .filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
            .distinct()
            .size
        _statusFlow.update {
          it.copy(
            enabled = _enabledFlow.value,
            cachedCount = 0,
            totalChannels = totalDistinct,
            totalBytes = 0L,
            isDownloading = false,
          )
        }
        _cacheRevision.update { it + 1 }
      }
    }

  private fun updateStatsSnapshot(
    context: Context,
    distinctUrls: List<String>,
    isDownloading: Boolean,
  ) {
    var cached = 0
    var totalBytes = 0L
    distinctUrls.forEach { url ->
      val f = localFileForUrl(context.filesDir, url)
      if (f.exists() && f.length() >= MIN_VALID_IMAGE_BYTES) {
        cachedFilesByUrl[url] = f
        cached += 1
        totalBytes += f.length()
      }
    }
    _statusFlow.update {
      it.copy(
        enabled = _enabledFlow.value,
        cachedCount = cached,
        totalChannels = distinctUrls.size,
        totalBytes = totalBytes,
        isDownloading = isDownloading,
      )
    }
  }

  private fun downloadSingleLogo(
    logosDir: File,
    logoUrl: String,
    httpClient: OkHttpClient,
  ): Boolean =
    runCatching {
      val host = runCatching { java.net.URI(logoUrl).host.orEmpty().lowercase(Locale.US) }.getOrDefault("")
      val ua =
        if (host.endsWith("wikimedia.org") || host.endsWith("wikipedia.org")) {
          "LiveTV/${BuildConfig.VERSION_NAME} (https://github.com/rakkikhalid-eng/LiveTV)"
        } else {
          AppConstants.STREAM_USER_AGENT
        }
      val request =
        Request.Builder()
          .url(logoUrl)
          .header("User-Agent", ua)
          .header("Accept", "image/png,image/webp,image/jpeg,image/*;q=0.8")
          .build()

      httpClient.newCall(request).execute().use { resp ->
        if (!resp.isSuccessful) return@runCatching false
        val contentType = resp.header("Content-Type").orEmpty()
        val bytes = resp.body?.bytes() ?: return@runCatching false
        if (!isValidRasterImageBytes(bytes, contentType)) return@runCatching false

        val targetFile = File(logosDir, localFileNameForUrl(logoUrl))
        val partFile = File(logosDir, "${targetFile.name}.part")
        partFile.writeBytes(bytes)
        if (targetFile.exists()) {
          targetFile.delete()
        }
        if (!partFile.renameTo(targetFile)) {
          partFile.copyTo(targetFile, overwrite = true)
          partFile.delete()
        }
        cachedFilesByUrl[logoUrl] = targetFile
        true
      }
    }.getOrDefault(false)

  internal fun localFileNameForUrl(logoUrl: String): String {
    val clean = logoUrl.trim()
    val digest = MessageDigest.getInstance("SHA-256").digest(clean.toByteArray(Charsets.UTF_8))
    val hash = digest.joinToString("") { "%02x".format(it) }.take(24)
    val lower = clean.lowercase(Locale.US)
    val ext =
      when {
        lower.contains(".webp") -> ".webp"
        lower.contains(".jpg") || lower.contains(".jpeg") -> ".jpg"
        else -> ".png"
      }
    return "logo_$hash$ext"
  }

  internal fun localFileForUrl(
    filesDir: File,
    logoUrl: String,
  ): File = File(File(filesDir, LOGOS_DIR_NAME), localFileNameForUrl(logoUrl))

  internal fun isValidRasterImageBytes(
    bytes: ByteArray,
    contentType: String = "",
  ): Boolean {
    if (bytes.size < MIN_VALID_IMAGE_BYTES || bytes.size > MAX_VALID_IMAGE_BYTES) return false
    val ct = contentType.lowercase(Locale.US)
    if (ct.startsWith("text/") || ct.contains("html") || ct.contains("svg") || ct.contains("xml")) {
      return false
    }

    // PNG: 89 50 4E 47
    val isPng =
      bytes[0] == 0x89.toByte() &&
        bytes[1] == 0x50.toByte() &&
        bytes[2] == 0x4E.toByte() &&
        bytes[3] == 0x47.toByte()
    if (isPng) return true

    // JPEG: FF D8 FF
    val isJpeg =
      bytes[0] == 0xFF.toByte() &&
        bytes[1] == 0xD8.toByte() &&
        bytes[2] == 0xFF.toByte()
    if (isJpeg) return true

    // WebP: RIFF....WEBP
    val isWebp =
      bytes.size >= 12 &&
        bytes[0] == 'R'.code.toByte() &&
        bytes[1] == 'I'.code.toByte() &&
        bytes[2] == 'F'.code.toByte() &&
        bytes[3] == 'F'.code.toByte() &&
        bytes[8] == 'W'.code.toByte() &&
        bytes[9] == 'E'.code.toByte() &&
        bytes[10] == 'B'.code.toByte() &&
        bytes[11] == 'P'.code.toByte()
    if (isWebp) return true

    // GIF: GIF8
    val isGif =
      bytes[0] == 'G'.code.toByte() &&
        bytes[1] == 'I'.code.toByte() &&
        bytes[2] == 'F'.code.toByte() &&
        bytes[3] == '8'.code.toByte()
    if (isGif) return true

    // BMP / ICO
    val isBmp = bytes[0] == 'B'.code.toByte() && bytes[1] == 'M'.code.toByte()
    val isIco = bytes[0] == 0.toByte() && bytes[1] == 0.toByte() && bytes[2] == 1.toByte() && bytes[3] == 0.toByte()
    if (isBmp || isIco) return true

    // Reject HTML / SVG / XML markup
    val prefix = String(bytes, 0, minOf(bytes.size, 64), Charsets.UTF_8).trimStart().lowercase(Locale.US)
    if (prefix.startsWith("<")) return false

    return ct.startsWith("image/")
  }

  fun formatStorageSize(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    if (kb < 1024.0) {
      return String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    }
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
  }
}
