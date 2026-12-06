package com.example.player

import com.example.config.AppConstants
import com.example.model.Channel
import com.example.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Base64
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class ResolvedSnrtStream(
  val primaryUrl: String,
  val fallbackUrl: String,
  val discoveredBaseUrl: String = "",
)

/**
 * Per-channel EasyBroadcast token store.
 * Strictly scopes tokens by actual EasyBroadcast channel ID (e.g. "73_arryadia_k2tgcj0",
 * "73_aloula_w1dqfwm") and never leaks one channel's token onto another channel or generic path
 * segments like "abr_corp" / "ts_corp".
 */
object SnrtTokenStore {
  private data class TokenEntry(
    val queryString: String,
    val createdAtMs: Long,
  )

  private const val TOKEN_TTL_MS = 15L * 60L * 1000L // 15 minutes
  private val tokensByStreamKey = ConcurrentHashMap<String, TokenEntry>()

  // Matches e.g. "73_arryadia_k2tgcj0", "83_medi1tv-arabic_g90v4ec", or child variant "73_aloula_w1dqfwm_720p"
  private val EASYBROADCAST_ID_SEGMENT_REGEX =
    Regex("""^(\d+_[a-z0-9-]+_[a-z0-9-]+?)(?:_(?:\d+[pk]?|hd|sd|uhd|abr|audio.*))?$""", RegexOption.IGNORE_CASE)

  fun extractStreamKey(url: String): String {
    val clean = url.substringBefore("?")
    val withoutScheme = clean.substringAfter("://", clean)
    val host = withoutScheme.substringBefore("/").lowercase(Locale.US)
    val pathSegments =
      withoutScheme
        .substringAfter("/", "")
        .split("/")
        .filter { it.isNotBlank() }

    for (segment in pathSegments) {
      if (segment.equals("abr_corp", ignoreCase = true) ||
        segment.equals("ts_corp", ignoreCase = true) ||
        segment.equals("corp", ignoreCase = true)
      ) {
        continue
      }
      val match = EASYBROADCAST_ID_SEGMENT_REGEX.matchEntire(segment)
      if (match != null) {
        return match.groupValues[1].lowercase(Locale.US)
      }
    }

    val dirParts = pathSegments.dropLast(1)
    return if (dirParts.isNotEmpty()) {
      "$host/${dirParts.joinToString("/")}".lowercase(Locale.US)
    } else {
      host
    }
  }

  private fun hasAuthParameter(queryString: String): Boolean {
    val lower = queryString.lowercase(Locale.US)
    return lower.contains("token=") ||
      lower.contains("expires=") ||
      lower.contains("hdnts=") ||
      lower.contains("sig=") ||
      lower.contains("auth=")
  }

  fun putTokenQuery(streamUrl: String, queryString: String) {
    val clean = queryString.trim().removePrefix("?")
    if (clean.isEmpty() || !hasAuthParameter(clean)) return
    val key = extractStreamKey(streamUrl)
    if (key.isEmpty()) return
    tokensByStreamKey[key] = TokenEntry(queryString = clean, createdAtMs = System.currentTimeMillis())
  }

  fun getTokenQueryFor(url: String): String? {
    val key = extractStreamKey(url)
    if (key.isEmpty()) return null
    val entry = tokensByStreamKey[key] ?: return null
    val now = System.currentTimeMillis()
    return if (now - entry.createdAtMs <= TOKEN_TTL_MS) {
      entry.queryString
    } else {
      tokensByStreamKey.remove(key, entry)
      null
    }
  }

  fun clearFor(url: String) {
    val key = extractStreamKey(url)
    if (key.isNotEmpty()) {
      tokensByStreamKey.remove(key)
    }
  }

  fun clearAll() {
    tokensByStreamKey.clear()
  }
}

object SnrtStreamResolver {
  const val SNRT_ORIGIN = "https://snrtlive.ma"
  const val SNRT_REFERER = "https://snrtlive.ma/"
  const val IPTV_ORG_MA_M3U_URL = "https://iptv-org.github.io/iptv/countries/ma.m3u"
  private const val EASYBROADCAST_TOKEN_ENDPOINT = "https://token.easybroadcast.io/all?url="
  private const val M3U_CACHE_TTL_MS = 10L * 60L * 1000L
  private const val RESOLVED_CACHE_TTL_MS = 10L * 60L * 1000L

  private data class CachedSnrtResolution(
    val stream: ResolvedSnrtStream,
    val timestampMs: Long,
  )

  private val resolvedCache = ConcurrentHashMap<String, CachedSnrtResolution>()

  fun clearCacheFor(channel: Channel) {
    resolvedCache.remove(channel.id)
    SnrtTokenStore.clearFor(channel.streamUrl)
    specFor(channel)?.knownStreamId?.let { id ->
      SnrtTokenStore.clearFor("https://cdn.live.easybroadcast.io/abr_corp/$id/playlist_dvr.m3u8")
    }
  }

  fun isRealTimeshiftWindow(windowMs: Long): Boolean =
    windowMs >= AppConstants.MIN_TIMESHIFT_WINDOW_MS

  data class SnrtSourceSpec(
    val channelId: String,
    val pageUrls: List<String>,
    val knownStreamId: String,
    val epgIds: Set<String>,
    val nameAliases: Set<String>,
  )

  val SNRT_SOURCE_SPECS: List<SnrtSourceSpec> =
    listOf(
      SnrtSourceSpec(
        channelId = "snrt_al_aoula",
        pageUrls = listOf("https://snrtlive.ma/fr/al-aoula", "https://snrtlive.ma/ar/al-aoula"),
        knownStreamId = "73_aloula_w1dqfwm",
        epgIds = setOf("alaoula.ma", "alaoulahd.ma", "alaoulainter.ma", "alaoulaeurope.ma"),
        nameAliases = setOf("al aoula", "alaoula", "الأولى"),
      ),
      SnrtSourceSpec(
        channelId = "snrt_laayoune",
        pageUrls = listOf("https://snrtlive.ma/fr/laayoune", "https://snrtlive.ma/ar/laayoune"),
        knownStreamId = "73_laayoune_pgagr52",
        epgIds = setOf("alaoulalaayoune.ma", "laayounetv.ma", "laayoune.ma"),
        nameAliases = setOf("laayoune", "laayoune tv", "al aoula laayoune", "العيون"),
      ),
      SnrtSourceSpec(
        channelId = "snrt_al_maghribia",
        pageUrls = listOf("https://snrtlive.ma/fr/al-maghribia", "https://snrtlive.ma/ar/al-maghribia"),
        knownStreamId = "73_almaghribia_83tz85q",
        epgIds = setOf("almaghribia.ma", "almaghribiya.ma"),
        nameAliases = setOf("al maghribia", "almaghribia", "المغربية"),
      ),
      SnrtSourceSpec(
        channelId = "snrt_arryadia",
        pageUrls = listOf("https://snrtlive.ma/fr/arryadia", "https://snrtlive.ma/ar/arryadia"),
        knownStreamId = "73_arryadia_k2tgcj0",
        epgIds = setOf("arryadia.ma", "arriyadia.ma", "arryadialive.ma", "arryadiahd.ma"),
        nameAliases = setOf("arryadia", "arriyadia", "الرياضية"),
      ),
      SnrtSourceSpec(
        channelId = "snrt_tamazight",
        pageUrls = listOf("https://snrtlive.ma/fr/tamazight", "https://snrtlive.ma/ar/tamazight"),
        knownStreamId = "73_tamazight_tccybxt",
        epgIds = setOf("tamazighttv.ma", "tamazight.ma"),
        nameAliases = setOf("tamazight", "tamazight tv", "تمازيغت"),
      ),
      SnrtSourceSpec(
        channelId = "snrt_athaqafia",
        pageUrls =
          listOf(
            "https://snrtlive.ma/fr/athaqafia",
            "https://snrtlive.ma/fr/arrabia",
            "https://snrtlive.ma/ar/athaqafia",
          ),
        knownStreamId = "73_arrabia_hthcj4p",
        epgIds = setOf("athaqafia.ma", "arrabiaa.ma", "althaqafia.ma"),
        nameAliases = setOf("athaqafia", "arrabia", "arrabiaa", "الثقافية"),
      ),
      SnrtSourceSpec(
        channelId = "snrt_assadissa",
        pageUrls = listOf("https://snrtlive.ma/fr/assadissa", "https://snrtlive.ma/ar/assadissa"),
        knownStreamId = "73_assadissa_7b7u5n1",
        epgIds = setOf("assadissa.ma", "alsadissa.ma"),
        nameAliases = setOf("assadissa", "alsadissa", "السادسة"),
      ),
    )

  private val SPECS_BY_CHANNEL_ID = SNRT_SOURCE_SPECS.associateBy { it.channelId }

  private val M3U8_REGEX =
    Regex("""https?://[^\s"'<>\\]+\.m3u8(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)

  private val PROTOCOL_RELATIVE_M3U8_REGEX =
    Regex("""//[^\s"'<>\\]+\.m3u8(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)

  private val EASYBROADCAST_PLAYER_URL_REGEX =
    Regex("""(?:https?:)?//[a-z0-9.-]*easybroadcast\.io[^\s"'<>\\]*""", RegexOption.IGNORE_CASE)

  private val EASYBROADCAST_STREAM_ID_REGEX =
    Regex("""\b(\d+_[a-z0-9-]{3,}_[a-z0-9]{4,})\b""", RegexOption.IGNORE_CASE)

  private val BASE64_M3U8_TOKEN_REGEX =
    Regex("""\b(aHR0c[A-Za-z0-9+/=_-]{16,})\b""")

  private val ATTR_REGEX = Regex("""([\w-]+)="([^"]*)"""")

  @Volatile private var cachedMaM3uUpdates: Map<String, List<String>> = emptyMap()
  @Volatile private var cachedMaM3uAtMs: Long = 0L

  fun isSnrtOrEasyBroadcast(channel: Channel): Boolean {
    if (MoroccanPartnerResolver.needsDynamicResolution(channel)) return false
    return channel.id.startsWith("snrt_") ||
      channel.streamUrl.contains("easybroadcast.io", ignoreCase = true) ||
      channel.streamUrl.contains("snrtlive.ma", ignoreCase = true) ||
      channel.backupStreamUrl.contains("easybroadcast.io", ignoreCase = true)
  }

  fun specFor(channel: Channel): SnrtSourceSpec? {
    SPECS_BY_CHANNEL_ID[channel.id]?.let { return it }
    val normEpg = channel.epgId.trim().lowercase(Locale.US)
    val normEn = channel.nameEn.trim().lowercase(Locale.US)
    val normAr = channel.nameAr.trim().lowercase(Locale.US)
    return SNRT_SOURCE_SPECS.firstOrNull { spec ->
      normEpg in spec.epgIds || normEn in spec.nameAliases || normAr in spec.nameAliases
    }
  }

  fun pageUrlFor(channel: Channel): String? = specFor(channel)?.pageUrls?.firstOrNull()

  /**
   * Builds canonical EasyBroadcast HLS variants modeled identically on the working Arryadia feed.
   */
  fun buildArryadiaStyleUrls(streamId: String): List<String> {
    val cleanId = streamId.trim()
    if (cleanId.isEmpty()) return emptyList()
    return listOf(
      "https://cdn.live.easybroadcast.io/abr_corp/$cleanId/playlist_dvr.m3u8",
      "https://cdn.live.easybroadcast.io/ts_corp/$cleanId/playlist_dvr.m3u8",
      "https://cdn.live.easybroadcast.io/abr_corp/$cleanId/playlist.m3u8",
    )
  }

  private fun unescapeHtmlAndJson(raw: String): String {
    return raw
      .replace("\\/", "/")
      .replace("\\u002F", "/", ignoreCase = true)
      .replace("\\u0026", "&", ignoreCase = true)
      .replace("\\u003A", ":", ignoreCase = true)
      .replace("&amp;", "&", ignoreCase = true)
  }

  internal fun extractM3u8FromHtml(html: String): String? =
    extractStreamCandidatesFromHtml(html).firstOrNull()

  internal fun extractStreamCandidatesFromHtml(html: String): List<String> {
    if (html.isBlank()) return emptyList()
    val unescaped = unescapeHtmlAndJson(html)
    val discovered = LinkedHashSet<String>()

    // 1. Direct HTTP/HTTPS .m3u8 URLs
    M3U8_REGEX.findAll(unescaped).forEach { match ->
      val url = cleanExtractedUrl(match.value)
      if (isPlayableVideoStreamUrl(url)) discovered.add(url)
    }

    // 2. Protocol-relative //cdn.live.easybroadcast.io/...m3u8
    PROTOCOL_RELATIVE_M3U8_REGEX.findAll(unescaped).forEach { match ->
      val url = cleanExtractedUrl("https:${match.value}")
      if (isPlayableVideoStreamUrl(url)) discovered.add(url)
    }

    // 3. Base64-encoded stream URLs inside JS configs
    BASE64_M3U8_TOKEN_REGEX.findAll(unescaped).forEach { match ->
      runCatching {
        val decoded =
          String(
            Base64.getDecoder().decode(match.groupValues[1].replace('-', '+').replace('_', '/')),
            Charsets.UTF_8,
          )
        if (decoded.contains(".m3u8", ignoreCase = true) && decoded.startsWith("http")) {
          val url = cleanExtractedUrl(decoded)
          if (isPlayableVideoStreamUrl(url)) discovered.add(url)
        }
      }
    }

    // 4. EasyBroadcast stream IDs (e.g. 73_aloula_w1dqfwm) -> expand via Arryadia model
    EASYBROADCAST_STREAM_ID_REGEX.findAll(unescaped).forEach { match ->
      val streamId = match.groupValues[1].trim()
      if (!streamId.equals("abr_corp", ignoreCase = true) &&
        !streamId.equals("ts_corp", ignoreCase = true) &&
        !streamId.contains("radio", ignoreCase = true)
      ) {
        discovered.addAll(buildArryadiaStyleUrls(streamId))
      }
    }

    return discovered.sortedBy { scoreCandidatePriority(it) }
  }

  internal fun extractPlayerIframeUrls(html: String): List<String> {
    if (html.isBlank()) return emptyList()
    val unescaped = unescapeHtmlAndJson(html)
    return EASYBROADCAST_PLAYER_URL_REGEX.findAll(unescaped)
      .map { match ->
        val raw = cleanExtractedUrl(match.value)
        if (raw.startsWith("//")) "https:$raw" else raw
      }
      .filter { url ->
        !url.endsWith(".m3u8", ignoreCase = true) &&
          !url.endsWith(".js", ignoreCase = true) &&
          !url.endsWith(".css", ignoreCase = true) &&
          !url.contains("token.easybroadcast.io", ignoreCase = true)
      }
      .distinct()
      .take(2)
      .toList()
  }

  internal fun parseSnrtUpdatesFromM3u(m3uContent: String): Map<String, List<String>> {
    if (m3uContent.isBlank()) return emptyMap()
    val results = mutableMapOf<String, LinkedHashSet<String>>()

    var currentTvgId = ""
    var currentName = ""

    m3uContent.lineSequence().forEach { rawLine ->
      val line = rawLine.trim()
      if (line.isEmpty()) return@forEach

      when {
        line.startsWith("#EXTINF", ignoreCase = true) -> {
          currentTvgId = ""
          var tvgName = ""
          val headerPart = line.substringBeforeLast(",", line)
          val commaPart = line.substringAfterLast(",", "").trim()
          ATTR_REGEX.findAll(headerPart).forEach { match ->
            val key = match.groupValues[1].lowercase(Locale.US)
            val value = match.groupValues[2].trim()
            when (key) {
              "tvg-id" -> currentTvgId = value
              "tvg-name" -> tvgName = value
            }
          }
          currentName = commaPart.ifBlank { tvgName }
        }

        line.startsWith("http://", ignoreCase = true) || line.startsWith("https://", ignoreCase = true) -> {
          val streamUrl = line.trim()
          if (isPlayableVideoStreamUrl(streamUrl)) {
            val matchedSpec = matchSnrtSpec(currentTvgId, currentName, streamUrl)
            if (matchedSpec != null) {
              val bucket = results.getOrPut(matchedSpec.channelId) { LinkedHashSet() }
              bucket.add(streamUrl.substringBefore("|"))
              val key = SnrtTokenStore.extractStreamKey(streamUrl)
              if (streamUrl.contains("easybroadcast.io", ignoreCase = true) &&
                key.matches(Regex("""^\d+_[a-z0-9]+_[a-z0-9]+$""", RegexOption.IGNORE_CASE))
              ) {
                bucket.addAll(buildArryadiaStyleUrls(key))
              }
            }
          }
          currentTvgId = ""
          currentName = ""
        }
      }
    }

    return results.mapValues { (_, urls) ->
      urls.sortedBy { scoreCandidatePriority(it) }
    }
  }

  private fun matchSnrtSpec(tvgId: String, name: String, streamUrl: String): SnrtSourceSpec? {
    val normId = tvgId.trim().lowercase(Locale.US)
    val normName =
      name
        .lowercase(Locale.US)
        .replace(Regex("""\([^)]*\)"""), " ")
        .replace(Regex("""\b(hd|sd|fhd|uhd|4k|1080p|720p|480p|geo-blocked|not 24/7)\b"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
    val normUrl = streamUrl.lowercase(Locale.US)

    // First match exact TVG-ID
    if (normId.isNotEmpty()) {
      SNRT_SOURCE_SPECS.firstOrNull { spec ->
        spec.epgIds.any { alias -> normId == alias || normId.startsWith(alias.substringBefore(".")) }
      }?.let { return it }
    }

    // Next match by channel display name when paired with known SNRT hosts or explicit Arabic name
    val isSnrtHost =
      normUrl.contains("easybroadcast.io") ||
        normUrl.contains("hls_snrt") ||
        normUrl.contains("snrt")
    return SNRT_SOURCE_SPECS.firstOrNull { spec ->
      spec.nameAliases.any { alias ->
        normName == alias ||
          (isSnrtHost && normName.contains(alias)) ||
          (alias.any { it in '\u0600'..'\u06FF' } && normName.contains(alias))
      }
    }
  }

  private fun cleanExtractedUrl(raw: String): String =
    raw.trim().trimEnd(',', ';', '\'', '"', ')')

  private fun isPlayableVideoStreamUrl(url: String): Boolean {
    val lower = url.lowercase(Locale.US)
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
    if (lower.contains("radio") || lower.contains(".mp3") || lower.contains(".aac")) return false
    return lower.contains(".m3u8")
  }

  private fun scoreCandidatePriority(url: String): Int {
    val lower = url.lowercase(Locale.US)
    return when {
      lower.contains("cdn.live.easybroadcast.io/abr_corp/") && lower.contains("playlist_dvr.m3u8") -> 0
      lower.contains("cdn.live.easybroadcast.io/ts_corp/") && lower.contains("playlist_dvr.m3u8") -> 1
      lower.contains("easybroadcast.io") -> 2
      lower.contains("akamaized.net") -> 3
      else -> 4
    }
  }

  internal fun applyTokenResponse(baseUrl: String, rawBody: String): String {
    val body = rawBody.trim()
    if (body.isEmpty()) return baseUrl

    if (body.startsWith("http://", ignoreCase = true) || body.startsWith("https://", ignoreCase = true)) {
      val qIdx = body.indexOf('?')
      if (qIdx >= 0 && qIdx + 1 < body.length) {
        SnrtTokenStore.putTokenQuery(baseUrl, body.substring(qIdx + 1))
      }
      return body
    }

    val queryString =
      if (body.startsWith("{")) {
        runCatching {
          val obj = JSONObject(body)
          val directUrl = obj.optString("url", "").trim()
          if (directUrl.startsWith("http://", ignoreCase = true) || directUrl.startsWith("https://", ignoreCase = true)) {
            val qIdx = directUrl.indexOf('?')
            if (qIdx >= 0 && qIdx + 1 < directUrl.length) {
              SnrtTokenStore.putTokenQuery(baseUrl, directUrl.substring(qIdx + 1))
            }
            return directUrl
          }
          val token = obj.optString("token", "").trim()
          val expires = obj.optString("expires", "").trim()
          buildList {
            if (token.isNotEmpty()) add("token=$token")
            if (expires.isNotEmpty()) add("expires=$expires")
          }.joinToString("&")
        }.getOrDefault("")
      } else {
        body.removePrefix("?").trim()
      }

    if (queryString.isBlank()) return baseUrl

    SnrtTokenStore.putTokenQuery(baseUrl, queryString)
    val cleanBase = baseUrl.substringBefore("?")
    return "$cleanBase?$queryString"
  }

  suspend fun resolveStream(
    channel: Channel,
    client: OkHttpClient,
    forceRefresh: Boolean = false,
  ): ResolvedSnrtStream =
    withContext(Dispatchers.IO) {
      val configuredPrimary = channel.streamUrl.ifBlank { channel.backupStreamUrl }.trim()
      val configuredBackup = channel.backupStreamUrl.trim()

      if (!isSnrtOrEasyBroadcast(channel) || configuredPrimary.isEmpty()) {
        return@withContext ResolvedSnrtStream(
          primaryUrl = configuredPrimary,
          fallbackUrl = configuredBackup,
        )
      }

      if (!forceRefresh) {
        val cached = resolvedCache[channel.id]
        if (cached != null && System.currentTimeMillis() - cached.timestampMs <= RESOLVED_CACHE_TTL_MS) {
          val stream = cached.stream
          if (!stream.primaryUrl.contains("easybroadcast.io", ignoreCase = true) ||
            SnrtTokenStore.getTokenQueryFor(stream.primaryUrl) != null
          ) {
            return@withContext stream
          }
        }
      } else {
        resolvedCache.remove(channel.id)
        SnrtTokenStore.clearFor(configuredPrimary)
        specFor(channel)?.knownStreamId?.let { id ->
          SnrtTokenStore.clearFor("https://cdn.live.easybroadcast.io/abr_corp/$id/playlist_dvr.m3u8")
        }
      }

      val spec = specFor(channel)
      val fastProbeClient =
        client.newBuilder()
          .connectTimeout(4, TimeUnit.SECONDS)
          .readTimeout(5, TimeUnit.SECONDS)
          .build()

      // Fast-path for interactive zapping: sign cached/known EasyBroadcast URL directly without scraping snrtlive.ma
      if (!forceRefresh) {
        val fastTarget =
          when {
            configuredPrimary.contains("easybroadcast.io", ignoreCase = true) ->
              configuredPrimary.substringBefore("?")
            spec != null ->
              "https://cdn.live.easybroadcast.io/abr_corp/${spec.knownStreamId}/playlist_dvr.m3u8"
            !configuredPrimary.contains("live.snrtlive.ma", ignoreCase = true) &&
              isPlayableVideoStreamUrl(configuredPrimary) -> configuredPrimary
            else -> ""
          }
        if (fastTarget.isNotEmpty()) {
          val isEasy = fastTarget.contains("easybroadcast.io", ignoreCase = true)
          val signedFast =
            if (isEasy) {
              signEasyBroadcastUrl(fastTarget, fastProbeClient, forceFreshToken = false)
            } else {
              fastTarget
            }
          if (!isEasy || signedFast.contains("token=", ignoreCase = true)) {
            val fastFallback =
              configuredBackup.takeIf {
                it.isNotBlank() && !it.substringBefore("?").equals(fastTarget, ignoreCase = true)
              } ?: spec?.let { "https://cdn.live.easybroadcast.io/ts_corp/${it.knownStreamId}/playlist_dvr.m3u8" }.orEmpty()
            val fastStream =
              ResolvedSnrtStream(
                primaryUrl = signedFast,
                fallbackUrl = fastFallback,
                discoveredBaseUrl = fastTarget,
              )
            resolvedCache[channel.id] = CachedSnrtResolution(fastStream, System.currentTimeMillis())
            return@withContext fastStream
          }
        }
      }

      val probeClient = fastProbeClient
      val candidates = LinkedHashSet<String>()

      // 1. Configured channel primary stream + its Arryadia-modeled siblings
      addUrlWithSiblings(candidates, configuredPrimary)

      // 2. Canonical Arryadia-modeled URLs for this SNRT channel
      if (spec != null) {
        buildArryadiaStyleUrls(spec.knownStreamId).forEach { candidates.add(it) }
      }

      // 3. Configured backup URL (Globecast / ts_corp)
      addUrlWithSiblings(candidates, configuredBackup)

      // 4. Scrape official snrtlive.ma page only during forceRefresh or if direct candidates fail
      if (forceRefresh && spec != null) {
        withTimeoutOrNull(3_000L) {
          scrapeSpecPageCandidates(spec, probeClient)
        }?.forEach { candidates.add(it) }
      }

      // Probe phase 1 (parallel race of top candidates with Range header)
      val verifiedFirstPass = probeCandidateList(candidates.toList(), probeClient, forceRefresh)
      if (verifiedFirstPass != null) {
        val fallback = pickFallbackUrl(candidates, verifiedFirstPass.cleanBaseUrl, configuredBackup)
        val res =
          ResolvedSnrtStream(
            primaryUrl = verifiedFirstPass.signedUrl,
            fallbackUrl = fallback,
            discoveredBaseUrl = verifiedFirstPass.cleanBaseUrl,
          )
        resolvedCache[channel.id] = CachedSnrtResolution(res, System.currentTimeMillis())
        return@withContext res
      }

      // 5. Fallback source sync: scrape snrtlive.ma & community iptv-org ma.m3u if direct candidates failed
      if (spec != null) {
        val extraCandidates = LinkedHashSet<String>()
        if (!forceRefresh) {
          withTimeoutOrNull(3_000L) {
            scrapeSpecPageCandidates(spec, probeClient)
          }?.forEach { extraCandidates.add(it) }
        }
        val maCandidates =
          withTimeoutOrNull(3_500L) {
            fetchMaM3uUpdatesCached(probeClient)[spec.channelId].orEmpty()
          }.orEmpty()
        extraCandidates.addAll(maCandidates)
        if (extraCandidates.isNotEmpty()) {
          val verifiedMa = probeCandidateList(extraCandidates.toList(), probeClient, forceRefresh = true)
          if (verifiedMa != null) {
            val fallback = pickFallbackUrl(candidates, verifiedMa.cleanBaseUrl, configuredBackup)
            val res =
              ResolvedSnrtStream(
                primaryUrl = verifiedMa.signedUrl,
                fallbackUrl = fallback,
                discoveredBaseUrl = verifiedMa.cleanBaseUrl,
              )
            resolvedCache[channel.id] = CachedSnrtResolution(res, System.currentTimeMillis())
            return@withContext res
          }
        }
      }

      // Ultimate non-verified signed fallback if offline or probes blocked
      val bestDirect =
        candidates.firstOrNull { !it.contains("live.snrtlive.ma", ignoreCase = true) }
          ?: configuredPrimary
      val signedFallback =
        if (bestDirect.contains("easybroadcast.io", ignoreCase = true) &&
          !bestDirect.contains("token=", ignoreCase = true)
        ) {
          signEasyBroadcastUrl(bestDirect, probeClient, forceFreshToken = forceRefresh)
        } else {
          bestDirect
        }

      ResolvedSnrtStream(
        primaryUrl = signedFallback,
        fallbackUrl = configuredBackup,
      )
    }

  /**
   * Background updater: fetches official snrtlive.ma pages & iptv-org ma.m3u, builds Arryadia-modeled
   * EasyBroadcast candidates for all 7 SNRT channels, verifies playability (#EXTM3U), and returns a
   * map of channelId -> clean working stream URL for channels that have live verified streams.
   */
  suspend fun fetchLatestSnrtUpdatesFromSources(
    client: OkHttpClient,
    currentChannels: List<Channel>,
  ): Map<String, String> =
    withContext(Dispatchers.IO) {
      val probeClient =
        client.newBuilder()
          .connectTimeout(5, TimeUnit.SECONDS)
          .readTimeout(7, TimeUnit.SECONDS)
          .build()

      val maM3uMap =
        withTimeoutOrNull(5_000L) {
          fetchMaM3uUpdatesCached(probeClient, forceRefresh = true)
        }.orEmpty()

      val channelsById = currentChannels.associateBy { it.id }

      coroutineScope {
        SNRT_SOURCE_SPECS.map { spec ->
          async {
            try {
              val candidates = LinkedHashSet<String>()
              withTimeoutOrNull(4_000L) {
                scrapeSpecPageCandidates(spec, probeClient)
              }?.forEach { candidates.add(it) }

              maM3uMap[spec.channelId]?.forEach { addUrlWithSiblings(candidates, it) }

              val existing = channelsById[spec.channelId]
              if (existing != null && !existing.streamUrl.contains("live.snrtlive.ma", ignoreCase = true)) {
                addUrlWithSiblings(candidates, existing.streamUrl)
              }

              buildArryadiaStyleUrls(spec.knownStreamId).forEach { candidates.add(it) }

              if (existing != null) {
                addUrlWithSiblings(candidates, existing.backupStreamUrl)
              }

              val verified = probeCandidateList(candidates.toList(), probeClient, forceRefresh = false)
              if (verified != null) {
                AppLogger.log("SNRT source sync verified ${spec.channelId} -> ${verified.cleanBaseUrl}")
                spec.channelId to verified.cleanBaseUrl
              } else {
                null
              }
            } catch (t: Throwable) {
              AppLogger.log("SNRT source sync skipped ${spec.channelId}: ${t.message}")
              null
            }
          }
        }.awaitAll().filterNotNull().toMap()
      }
    }

  private fun addUrlWithSiblings(bucket: LinkedHashSet<String>, rawUrl: String) {
    val clean = rawUrl.trim().substringBefore("?")
    if (clean.isEmpty()) return
    if (!clean.contains("live.snrtlive.ma", ignoreCase = true)) {
      bucket.add(clean)
    }
    if (clean.contains("easybroadcast.io", ignoreCase = true)) {
      val streamKey = SnrtTokenStore.extractStreamKey(clean)
      if (streamKey.matches(Regex("""^\d+_[a-z0-9]+_[a-z0-9]+$""", RegexOption.IGNORE_CASE))) {
        buildArryadiaStyleUrls(streamKey).forEach { bucket.add(it) }
      }
    }
  }

  private fun pickFallbackUrl(
    candidates: Iterable<String>,
    winningBaseUrl: String,
    configuredBackup: String,
  ): String {
    if (configuredBackup.isNotBlank() && !configuredBackup.equals(winningBaseUrl, ignoreCase = true)) {
      return configuredBackup
    }
    return candidates.firstOrNull { !it.equals(winningBaseUrl, ignoreCase = true) }.orEmpty()
  }

  private suspend fun scrapeSpecPageCandidates(
    spec: SnrtSourceSpec,
    client: OkHttpClient,
  ): List<String> {
    val found = LinkedHashSet<String>()
    for (pageUrl in spec.pageUrls) {
      val html = fetchTextUrl(pageUrl, client, referer = SNRT_REFERER)
      if (html.isNullOrBlank()) continue

      val direct = extractStreamCandidatesFromHtml(html)
      found.addAll(direct)

      if (direct.isEmpty()) {
        val iframes = extractPlayerIframeUrls(html)
        for (iframeUrl in iframes) {
          val iframeHtml = fetchTextUrl(iframeUrl, client, referer = pageUrl)
          if (!iframeHtml.isNullOrBlank()) {
            found.addAll(extractStreamCandidatesFromHtml(iframeHtml))
          }
        }
      }

      if (found.isNotEmpty()) break
    }
    return found.toList()
  }

  private fun fetchMaM3uUpdatesCached(
    client: OkHttpClient,
    forceRefresh: Boolean = false,
  ): Map<String, List<String>> {
    val now = System.currentTimeMillis()
    if (!forceRefresh && cachedMaM3uUpdates.isNotEmpty() && now - cachedMaM3uAtMs <= M3U_CACHE_TTL_MS) {
      return cachedMaM3uUpdates
    }
    val m3uBody = fetchTextUrl(IPTV_ORG_MA_M3U_URL, client, referer = SNRT_REFERER)
    if (m3uBody.isNullOrBlank()) return cachedMaM3uUpdates
    val parsed = parseSnrtUpdatesFromM3u(m3uBody)
    if (parsed.isNotEmpty()) {
      cachedMaM3uUpdates = parsed
      cachedMaM3uAtMs = now
      AppLogger.log("SNRT ma.m3u source synced ${parsed.size} channels")
    }
    return cachedMaM3uUpdates
  }

  private fun fetchTextUrl(url: String, client: OkHttpClient, referer: String): String? {
    return try {
      val req =
        Request.Builder()
          .url(url)
          .header("User-Agent", AppConstants.STREAM_USER_AGENT)
          .header("Referer", referer)
          .header("Accept", "text/html,application/xhtml+xml,application/json,*/*")
          .build()
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return null
        resp.body?.string()
      }
    } catch (_: Throwable) {
      null
    }
  }

  private data class VerifiedStreamCandidate(
    val signedUrl: String,
    val cleanBaseUrl: String,
  )

  private suspend fun probeCandidateList(
    candidates: List<String>,
    client: OkHttpClient,
    forceRefresh: Boolean,
  ): VerifiedStreamCandidate? {
    val deduped =
      candidates
        .map { it.trim() }
        .filter { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
        .distinctBy { it.substringBefore("?").lowercase(Locale.US) }
        .take(4)
    if (deduped.isEmpty()) return null

    return withTimeoutOrNull(3_200L) {
      coroutineScope {
        deduped.mapIndexed { idx, candidate ->
          async(Dispatchers.IO) {
            verifyPlayableCandidate(candidate, client, forceFreshToken = forceRefresh)?.let { idx to it }
          }
        }.awaitAll().filterNotNull().minByOrNull { it.first }?.second
      }
    }
  }

  private fun verifyPlayableCandidate(
    candidateUrl: String,
    client: OkHttpClient,
    forceFreshToken: Boolean,
  ): VerifiedStreamCandidate? {
    val cleanBase = candidateUrl.substringBefore("?")
    val isEasyBroadcast = candidateUrl.contains("easybroadcast.io", ignoreCase = true)
    val signedUrl =
      if (isEasyBroadcast && !candidateUrl.contains("token=", ignoreCase = true)) {
        signEasyBroadcastUrl(candidateUrl, client, forceFreshToken = forceFreshToken)
      } else {
        candidateUrl
      }

    if (probeHlsManifest(signedUrl, client)) {
      return VerifiedStreamCandidate(signedUrl = signedUrl, cleanBaseUrl = cleanBase)
    }

    // If cached token failed (403/stale), clear ONLY this channel's token and retry once with a fresh token
    if (isEasyBroadcast && !forceFreshToken) {
      SnrtTokenStore.clearFor(candidateUrl)
      val freshSigned = signEasyBroadcastUrl(cleanBase, client, forceFreshToken = true)
      if (freshSigned != signedUrl && probeHlsManifest(freshSigned, client)) {
        return VerifiedStreamCandidate(signedUrl = freshSigned, cleanBaseUrl = cleanBase)
      }
    }
    return null
  }

  private fun probeHlsManifest(manifestUrl: String, client: OkHttpClient): Boolean {
    return try {
      val req =
        Request.Builder()
          .url(manifestUrl)
          .header("User-Agent", AppConstants.STREAM_USER_AGENT)
          .header("Referer", SNRT_REFERER)
          .header("Origin", SNRT_ORIGIN)
          .header("Range", "bytes=0-4095")
          .header("Accept", "application/vnd.apple.mpegurl, application/x-mpegurl, */*")
          .build()

      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) {
          AppLogger.log("SNRT probe HTTP ${resp.code} -> ${manifestUrl.substringBefore("?")}")
          return false
        }
        val body = resp.body?.string().orEmpty()
        if (!body.contains("#EXTM3U", ignoreCase = true)) {
          return false
        }

        // If master playlist, verify only the first 4KB of the first child variant playlist (avoids downloading full DVR index)
        val firstVariantLine = extractFirstVariantUri(body)
        if (!firstVariantLine.isNullOrBlank()) {
          val baseHttpUrl = resp.request.url
          val resolvedChild = baseHttpUrl.resolve(firstVariantLine)?.toString()
          if (!resolvedChild.isNullOrBlank()) {
            val childReq =
              Request.Builder()
                .url(resolvedChild)
                .header("User-Agent", AppConstants.STREAM_USER_AGENT)
                .header("Referer", SNRT_REFERER)
                .header("Origin", SNRT_ORIGIN)
                .header("Range", "bytes=0-4095")
                .build()
            client.newCall(childReq).execute().use { childResp ->
              if (!childResp.isSuccessful) {
                AppLogger.log("SNRT child probe HTTP ${childResp.code} -> ${resolvedChild.substringBefore("?")}")
                return false
              }
              val childBody = childResp.body?.string().orEmpty()
              return childBody.contains("#EXTM3U", ignoreCase = true)
            }
          }
        }
        true
      }
    } catch (t: Throwable) {
      AppLogger.log("SNRT probe failed (${manifestUrl.substringBefore("?")}): ${t.message}")
      false
    }
  }

  internal fun parseHlsDvrWindowMs(playlistBody: String): Long {
    if (playlistBody.isBlank()) return 0L
    var totalSeconds = 0.0
    var segmentCount = 0
    var targetDurationSec = 0.0
    playlistBody.lineSequence().forEach { rawLine ->
      val line = rawLine.trim()
      when {
        line.startsWith("#EXTINF:", ignoreCase = true) -> {
          val sec = line.removePrefix("#EXTINF:").substringBefore(",").trim().toDoubleOrNull()
          if (sec != null && sec > 0.0) {
            totalSeconds += sec
            segmentCount += 1
          }
        }
        line.startsWith("#EXT-X-TARGETDURATION:", ignoreCase = true) -> {
          val sec = line.substringAfter(":").trim().toDoubleOrNull()
          if (sec != null && sec > 0.0) {
            targetDurationSec = sec
          }
        }
      }
    }
    if (totalSeconds > 0.0) {
      return (totalSeconds * 1000.0).toLong()
    }
    if (targetDurationSec > 0.0 && segmentCount > 0) {
      return (targetDurationSec * segmentCount * 1000.0).toLong()
    }
    return 0L
  }

  suspend fun probeDvrWindowMs(
    streamUrl: String,
    client: OkHttpClient,
    referer: String = SNRT_REFERER,
    origin: String = SNRT_ORIGIN,
  ): Long =
    withContext(Dispatchers.IO) {
      val cleanUrl = streamUrl.trim()
      if (!cleanUrl.startsWith("http://", ignoreCase = true) && !cleanUrl.startsWith("https://", ignoreCase = true)) {
        return@withContext 0L
      }
      val signedUrl =
        if (cleanUrl.contains("easybroadcast.io", ignoreCase = true) &&
          !cleanUrl.contains("token=", ignoreCase = true)
        ) {
          signEasyBroadcastUrl(cleanUrl, client, forceFreshToken = false, referer = referer, origin = origin)
        } else {
          cleanUrl
        }
      try {
        val dvrClient =
          client.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
        val req =
          Request.Builder()
            .url(signedUrl)
            .header("User-Agent", AppConstants.STREAM_USER_AGENT)
            .header("Referer", referer)
            .header("Origin", origin)
            .header("Accept", "application/vnd.apple.mpegurl, application/x-mpegurl, */*")
            .build()
        dvrClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) return@withContext 0L
          val body = resp.body?.string().orEmpty()
          if (!body.contains("#EXTM3U", ignoreCase = true)) return@withContext 0L
          val firstVariantLine = extractFirstVariantUri(body)
          if (!firstVariantLine.isNullOrBlank()) {
            val resolvedChild = resp.request.url.resolve(firstVariantLine)?.toString()
            if (!resolvedChild.isNullOrBlank()) {
              val childReq =
                Request.Builder()
                  .url(resolvedChild)
                  .header("User-Agent", AppConstants.STREAM_USER_AGENT)
                  .header("Referer", referer)
                  .header("Origin", origin)
                  .header("Accept", "application/vnd.apple.mpegurl, application/x-mpegurl, */*")
                  .build()
              dvrClient.newCall(childReq).execute().use { childResp ->
                if (!childResp.isSuccessful) return@withContext 0L
                val childBody = childResp.body?.string().orEmpty()
                return@withContext parseHlsDvrWindowMs(childBody)
              }
            }
          }
          parseHlsDvrWindowMs(body)
        }
      } catch (_: Throwable) {
        0L
      }
    }

  private fun extractFirstVariantUri(masterPlaylist: String): String? {
    val lines = masterPlaylist.lines()
    var expectUriNext = false
    for (raw in lines) {
      val line = raw.trim()
      if (line.isEmpty()) continue
      if (line.startsWith("#EXT-X-STREAM-INF", ignoreCase = true)) {
        expectUriNext = true
        continue
      }
      if (expectUriNext && !line.startsWith("#")) {
        return line
      }
    }
    return null
  }

  internal fun signEasyBroadcastUrl(
    streamUrl: String,
    client: OkHttpClient,
    forceFreshToken: Boolean = false,
    referer: String = SNRT_REFERER,
    origin: String = SNRT_ORIGIN,
  ): String {
    val cleanBase = streamUrl.substringBefore("?")
    if (!forceFreshToken) {
      val cachedToken = SnrtTokenStore.getTokenQueryFor(cleanBase)
      if (!cachedToken.isNullOrBlank()) {
        return "$cleanBase?$cachedToken"
      }
    }

    return try {
      val encoded = URLEncoder.encode(cleanBase, "UTF-8")
      val req =
        Request.Builder()
          .url("$EASYBROADCAST_TOKEN_ENDPOINT$encoded")
          .header("User-Agent", AppConstants.STREAM_USER_AGENT)
          .header("Referer", referer)
          .header("Origin", origin)
          .build()
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) {
          AppLogger.log("EasyBroadcast token HTTP ${resp.code} for $cleanBase")
          return streamUrl
        }
        val body = resp.body?.string().orEmpty()
        val signed = applyTokenResponse(cleanBase, body)
        if (signed != cleanBase) {
          AppLogger.log("Acquired EasyBroadcast token for ${SnrtTokenStore.extractStreamKey(cleanBase)}")
        }
        signed
      }
    } catch (t: Throwable) {
      AppLogger.log("EasyBroadcast token error: ${t.message}")
      streamUrl
    }
  }
}
