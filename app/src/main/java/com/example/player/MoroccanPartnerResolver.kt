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
import java.net.URI
import java.util.Base64
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class ResolvedMoroccanPartnerStream(
  val primaryUrl: String,
  val fallbackUrl: String,
  val discoveredBaseUrl: String = "",
)

/**
 * Dynamic HLS stream resolver & official-source auto-updater for free Moroccan national channels
 * outside SNRT:
 * - 2M Maroc (`r.eu.cdn-redge.media` HD, `cdn-globecast.akamaized.net` with `radio2m.ma` referer, CloudFront 1080p, `2m.ma`)
 * - Medi1 TV (`83_medi1tv-arabic_g90v4ec/playlist.m3u8` fast live-edge EasyBroadcast token signing & `medi1tv.com`)
 */
object MoroccanPartnerResolver {
  const val KEY_2M = "ma_2m"
  const val KEY_MEDI1TV = "ma_medi1tv"

  const val REFERER_2M = "https://www.2m.ma/"
  const val ORIGIN_2M = "https://www.2m.ma"
  const val REFERER_RADIO2M = "http://www.radio2m.ma/"
  const val ORIGIN_RADIO2M = "http://www.radio2m.ma"
  const val REFERER_MEDI1TV = "https://www.medi1tv.com/"
  const val ORIGIN_MEDI1TV = "https://www.medi1tv.com"

  const val CANONICAL_2M_GLOBECAST_EDS =
    "https://cdn-globecast.akamaized.net/live/eds/2m_monde/hls_video_ts_tuhawxpiemz257adfc/2m_monde.m3u8"
  const val CANONICAL_2M_CLOUDFRONT =
    "https://d2qh3gh0k5vp3v.cloudfront.net/v1/master/3722c60a815c199d9c0ef36c5b73da68a62b09d1/cc-n6pess5lwbghr/2M_ES.m3u8"
  const val CANONICAL_2M_PRIMARY = CANONICAL_2M_GLOBECAST_EDS
  const val CANONICAL_2M_BACKUP = CANONICAL_2M_CLOUDFRONT

  // Live-edge `playlist.m3u8` avoids downloading a huge multi-hour DVR index so Medi1 TV opens in <1.5s
  const val CANONICAL_MEDI1TV_PRIMARY =
    "https://cdn.live.easybroadcast.io/abr_corp/83_medi1tv-arabic_g90v4ec/playlist.m3u8"
  const val CANONICAL_MEDI1TV_BACKUP =
    "https://cdn.live.easybroadcast.io/abr_corp/83_medi1tv-arabic_g90v4ec/playlist_dvr.m3u8"

  private val TWO_M_PAGE_URLS =
    listOf(
      "https://www.2m.ma/fr/live",
      "https://www.2m.ma/ar/live",
      "https://www.2m.ma/",
      "https://my2m.ma/",
    )

  private val MEDI1_PAGE_URLS =
    listOf(
      "https://www.medi1tv.com/ar/live",
      "https://www.medi1tv.com/fr/live",
      "https://www.medi1tv.com/ar/%D8%A7%D9%84%D8%A8%D8%AB-%D8%A7%D9%84%D9%85%D8%A8%D8%A7%D8%B4%D8%B1",
      "https://www.medi1tv.com/",
    )

  private val TWO_M_FALLBACK_CANDIDATES =
    listOf(
      CANONICAL_2M_GLOBECAST_EDS,
      CANONICAL_2M_CLOUDFRONT,
      "https://cdnamd-hls-globecast.akamaized.net/live/ramdisk/2m_monde/hls_video_ts/2m_monde.m3u8",
      "https://cdnamd-hls-globecast.akamaized.net/live/ramdisk/2m_monde/hls_video_ts/index.m3u8",
    )

  private val MEDI1_FALLBACK_CANDIDATES =
    listOf(
      CANONICAL_MEDI1TV_PRIMARY,
      CANONICAL_MEDI1TV_BACKUP,
      "https://cdn.live.easybroadcast.io/ts_corp/83_medi1tv-arabic_g90v4ec/playlist.m3u8",
      "https://streaming1.medi1tv.com/live/smil:medi1ar.smil/playlist.m3u8",
      "https://streaming.medi1tv.com/live/Medi1tvArabia.sdp/playlist.m3u8",
      "https://cdn.live.easybroadcast.io/abr_corp/83_medi1tv-maghreb_jnbspmg/playlist.m3u8",
      "https://cdn.live.easybroadcast.io/abr_corp/83_medi1tv-afrique_tm7tu45/playlist.m3u8",
    )

  private const val IPTV_ORG_MA_M3U_URL = SnrtStreamResolver.IPTV_ORG_MA_M3U_URL
  private const val M3U_CACHE_TTL_MS = 10L * 60L * 1000L
  private const val RESOLVED_CACHE_TTL_MS = 10L * 60L * 1000L

  private data class CachedResolution(
    val stream: ResolvedMoroccanPartnerStream,
    val timestampMs: Long,
  )

  private val resolvedCache = ConcurrentHashMap<String, CachedResolution>()

  private val RAW_IP_HOST_REGEX = Regex("""^\d{1,3}(?:\.\d{1,3}){3}$""")
  private val M3U8_REGEX =
    Regex("""https?://[^\s"'<>\\]+\.m3u8(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)
  private val PROTOCOL_REL_M3U8_REGEX =
    Regex("""//[^\s"'<>\\]+\.m3u8(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)
  private val BASE64_M3U8_TOKEN_REGEX =
    Regex("""\b(aHR0c[A-Za-z0-9+/=_-]{16,})\b""")
  private val EASYBROADCAST_ID_REGEX =
    Regex("""\b(\d+_[a-z0-9-]{3,}_[a-z0-9]{4,})\b""", RegexOption.IGNORE_CASE)
  private val PLAYER_IFRAME_REGEX =
    Regex(
      """(?:https?:)?//(?:[a-z0-9.-]*(?:easybroadcast\.io|dailymotion\.com|2m\.ma|my2m\.ma|soread\.ma|medi1tv\.com))[^\s"'<>\\]+""",
      RegexOption.IGNORE_CASE,
    )
  private val DAILYMOTION_ID_REGEX =
    Regex(
      """(?:dailymotion\.com/(?:embed/)?video/|dailymotion[_-]?id["'\s:=]+)([a-z0-9]{5,12})""",
      RegexOption.IGNORE_CASE,
    )
  private val TWO_M_API_REGEX =
    Regex(
      """https?://(?:[a-z0-9.-]*\.)?(?:2m\.ma|my2m\.ma|soread\.ma)/[^\s"'<>\\]*(?:live|stream|channel|tv|json)[^\s"'<>\\]*""",
      RegexOption.IGNORE_CASE,
    )
  private val ATTR_REGEX = Regex("""([\w-]+)="([^"]*)"""")

  @Volatile private var cachedMaM3u: Map<String, List<String>> = emptyMap()
  @Volatile private var cachedMaM3uAtMs: Long = 0L

  fun canonicalKeyFor(channel: Channel): String? {
    val id = channel.id.trim().lowercase(Locale.US)
    val epg = channel.epgId.trim().lowercase(Locale.US)
    val url = channel.streamUrl.trim().lowercase(Locale.US)
    val backup = channel.backupStreamUrl.trim().lowercase(Locale.US)
    val nameEn = channel.nameEn.trim().lowercase(Locale.US)
    val nameAr = channel.nameAr.trim()

    if (
      id == KEY_2M ||
      id.startsWith("2m") ||
      id.contains("_2m") ||
      epg.startsWith("2m.") ||
      epg.startsWith("2mmonde") ||
      epg.startsWith("2mmaroc") ||
      url.contains("2m_monde") ||
      url.contains("2m_maroc") ||
      url.contains("2m_es") ||
      url.contains("2m.ma") ||
      backup.contains("2m_monde") ||
      nameEn == "2m" ||
      nameEn.startsWith("2m ") ||
      nameAr.contains("دوزيم") ||
      nameAr.contains("2M")
    ) {
      return KEY_2M
    }

    if (
      id == KEY_MEDI1TV ||
      id.contains("medi1") ||
      epg.contains("medi1") ||
      url.contains("medi1tv") ||
      url.contains("83_medi1") ||
      backup.contains("medi1tv") ||
      nameEn.contains("medi1") ||
      nameEn.contains("medi 1") ||
      nameAr.contains("ميدي 1") ||
      nameAr.contains("ميدي1")
    ) {
      return KEY_MEDI1TV
    }

    return null
  }

  fun needsDynamicResolution(channel: Channel): Boolean = canonicalKeyFor(channel) != null

  fun isStalePartnerUrl(key: String, url: String): Boolean {
    val lower = url.trim().lowercase(Locale.US)
    if (lower.isBlank()) return true
    if (isRawIpUrl(lower)) return true
    return when (key) {
      KEY_2M ->
        lower.contains("cdn-redge.media") ||
          lower.contains("live.snrtlive.ma") ||
          lower.contains("tvanywhere.ae") ||
          lower.contains("185.9.2.18")
      KEY_MEDI1TV ->
        lower.contains("83_medi1tv-arabic_g90v4ec/playlist_dvr.m3u8")
      else -> false
    }
  }

  fun clearCacheFor(channel: Channel) {
    canonicalKeyFor(channel)?.let { resolvedCache.remove(it) }
  }

  internal fun isRawIpUrl(url: String): Boolean {
    val host =
      runCatching { URI(url).host.orEmpty() }
        .getOrDefault("")
        .ifBlank { url.substringAfter("://", "").substringBefore("/").substringBefore(":") }
    return RAW_IP_HOST_REGEX.matches(host)
  }

  private fun unescapeText(raw: String): String =
    raw
      .replace("\\/", "/")
      .replace("\\u002F", "/", ignoreCase = true)
      .replace("\\u0026", "&", ignoreCase = true)
      .replace("\\u003A", ":", ignoreCase = true)
      .replace("&amp;", "&", ignoreCase = true)

  private fun cleanUrl(raw: String): String = raw.trim().trimEnd(',', ';', '\'', '"', ')')

  private fun isPlayableVideoHls(url: String): Boolean {
    val lower = url.lowercase(Locale.US)
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
    if (isRawIpUrl(lower)) return false // Reject broken/silent raw-IP restreamers
    if (lower.contains("radio") && !lower.contains("radio2m")) return false
    if (lower.contains(".mp3") || lower.contains(".aac")) return false
    return lower.contains(".m3u8")
  }

  data class PageHints(
    val directM3u8s: List<String>,
    val iframeUrls: List<String>,
    val dailymotionIds: List<String>,
    val apiUrls: List<String> = emptyList(),
  )

  internal fun extract2mPageHints(html: String): PageHints {
    if (html.isBlank()) return PageHints(emptyList(), emptyList(), emptyList(), emptyList())
    val unescaped = unescapeText(html)
    val direct = LinkedHashSet<String>()

    M3U8_REGEX.findAll(unescaped).forEach { m ->
      val url = cleanUrl(m.value)
      if (isPlayableVideoHls(url)) direct.add(url)
    }
    PROTOCOL_REL_M3U8_REGEX.findAll(unescaped).forEach { m ->
      val url = cleanUrl("https:${m.value}")
      if (isPlayableVideoHls(url)) direct.add(url)
    }
    BASE64_M3U8_TOKEN_REGEX.findAll(unescaped).forEach { m ->
      runCatching {
        val decoded =
          String(
            Base64.getDecoder().decode(m.groupValues[1].replace('-', '+').replace('_', '/')),
            Charsets.UTF_8,
          )
        if (decoded.startsWith("http") && decoded.contains(".m3u8", ignoreCase = true)) {
          val url = cleanUrl(decoded)
          if (isPlayableVideoHls(url)) direct.add(url)
        }
      }
    }

    val sortedDirect =
      direct.sortedBy { url ->
        val l = url.lowercase(Locale.US)
        when {
          l.contains("cloudfront.net") -> 0
          l.contains("2m_monde") || l.contains("2m_maroc") -> 1
          l.contains("globecast") || l.contains("soread") || l.contains("2m") -> 2
          else -> 3
        }
      }

    val iframes =
      PLAYER_IFRAME_REGEX.findAll(unescaped)
        .map { cleanUrl(if (it.value.startsWith("//")) "https:${it.value}" else it.value) }
        .filter { u ->
          val l = u.lowercase(Locale.US)
          !l.endsWith(".m3u8") &&
            !l.endsWith(".js") &&
            !l.endsWith(".css") &&
            !l.endsWith(".png") &&
            !l.endsWith(".jpg") &&
            !l.endsWith(".svg") &&
            !l.contains("token.easybroadcast.io")
        }
        .distinct()
        .take(3)
        .toList()

    val dmIds =
      DAILYMOTION_ID_REGEX.findAll(unescaped)
        .map { it.groupValues[1].trim() }
        .filter { it.length >= 5 }
        .distinct()
        .take(3)
        .toList()

    val apis =
      TWO_M_API_REGEX.findAll(unescaped)
        .map { cleanUrl(it.value) }
        .filter { !it.endsWith(".m3u8", ignoreCase = true) && !it.endsWith(".png", ignoreCase = true) }
        .distinct()
        .take(3)
        .toList()

    return PageHints(
      directM3u8s = sortedDirect,
      iframeUrls = iframes,
      dailymotionIds = dmIds,
      apiUrls = apis,
    )
  }

  internal fun extractMedi1PageHints(html: String): PageHints {
    if (html.isBlank()) return PageHints(emptyList(), emptyList(), emptyList(), emptyList())
    val unescaped = unescapeText(html)
    val direct = LinkedHashSet<String>()

    M3U8_REGEX.findAll(unescaped).forEach { m ->
      val url = cleanUrl(m.value)
      if (isPlayableVideoHls(url)) direct.add(url)
    }
    PROTOCOL_REL_M3U8_REGEX.findAll(unescaped).forEach { m ->
      val url = cleanUrl("https:${m.value}")
      if (isPlayableVideoHls(url)) direct.add(url)
    }
    BASE64_M3U8_TOKEN_REGEX.findAll(unescaped).forEach { m ->
      runCatching {
        val decoded =
          String(
            Base64.getDecoder().decode(m.groupValues[1].replace('-', '+').replace('_', '/')),
            Charsets.UTF_8,
          )
        if (decoded.startsWith("http") && decoded.contains(".m3u8", ignoreCase = true)) {
          val url = cleanUrl(decoded)
          if (isPlayableVideoHls(url)) direct.add(url)
        }
      }
    }

    EASYBROADCAST_ID_REGEX.findAll(unescaped).forEach { m ->
      val streamId = m.groupValues[1].trim()
      if (streamId.contains("medi1", ignoreCase = true) && !streamId.contains("radio", ignoreCase = true)) {
        direct.add("https://cdn.live.easybroadcast.io/abr_corp/$streamId/playlist.m3u8")
        SnrtStreamResolver.buildArryadiaStyleUrls(streamId).forEach { direct.add(it) }
      }
    }

    val sortedDirect =
      direct.sortedBy { url ->
        val l = url.lowercase(Locale.US)
        when {
          l.contains("medi1tv-arabic") && l.endsWith("/playlist.m3u8") -> 0
          l.contains("medi1tv-arabic") || l.contains("medi1ar") || l.contains("arabia") -> 1
          l.contains("easybroadcast.io") -> 2
          l.contains("medi1tv") -> 3
          else -> 4
        }
      }

    val iframes =
      PLAYER_IFRAME_REGEX.findAll(unescaped)
        .map { cleanUrl(if (it.value.startsWith("//")) "https:${it.value}" else it.value) }
        .filter { u ->
          val l = u.lowercase(Locale.US)
          !l.endsWith(".m3u8") &&
            !l.endsWith(".js") &&
            !l.endsWith(".css") &&
            !l.endsWith(".png") &&
            !l.contains("token.easybroadcast.io")
        }
        .distinct()
        .take(3)
        .toList()

    val dmIds =
      DAILYMOTION_ID_REGEX.findAll(unescaped)
        .map { it.groupValues[1].trim() }
        .filter { it.length >= 5 }
        .distinct()
        .take(2)
        .toList()

    return PageHints(
      directM3u8s = sortedDirect,
      iframeUrls = iframes,
      dailymotionIds = dmIds,
    )
  }

  internal fun parsePartnerUpdatesFromM3u(m3uContent: String): Map<String, List<String>> {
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
          val streamUrl = line.substringBefore("|").trim()
          if (isPlayableVideoHls(streamUrl)) {
            val matchedKey = matchPartnerM3uKey(currentTvgId, currentName, streamUrl)
            if (matchedKey != null && !isStalePartnerUrl(matchedKey, streamUrl)) {
              val bucket = results.getOrPut(matchedKey) { LinkedHashSet() }
              bucket.add(streamUrl)
              if (matchedKey == KEY_MEDI1TV && streamUrl.contains("easybroadcast.io", ignoreCase = true)) {
                val streamId = SnrtTokenStore.extractStreamKey(streamUrl)
                if (streamId.matches(Regex("""^\d+_[a-z0-9-]+_[a-z0-9-]+$""", RegexOption.IGNORE_CASE))) {
                  bucket.add("https://cdn.live.easybroadcast.io/abr_corp/$streamId/playlist.m3u8")
                  bucket.addAll(SnrtStreamResolver.buildArryadiaStyleUrls(streamId))
                }
              }
            }
          }
          currentTvgId = ""
          currentName = ""
        }
      }
    }
    return results.mapValues { (_, set) -> set.toList() }
  }

  private fun matchPartnerM3uKey(tvgId: String, name: String, streamUrl: String): String? {
    val normId = tvgId.trim().lowercase(Locale.US)
    val normName =
      name.lowercase(Locale.US)
        .replace(Regex("""\([^)]*\)"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
    val normUrl = streamUrl.lowercase(Locale.US)

    if (
      normId.startsWith("2m.") ||
      normId.startsWith("2mmonde") ||
      normId.startsWith("2mmaroc") ||
      normUrl.contains("2m_monde") ||
      normUrl.contains("2m_maroc") ||
      normUrl.contains("2m_es") ||
      normName == "2m" ||
      normName.startsWith("2m ") ||
      normName.contains("دوزيم")
    ) {
      return KEY_2M
    }

    if (
      normId.contains("medi1") ||
      normUrl.contains("medi1tv") ||
      normUrl.contains("83_medi1") ||
      normName.contains("medi1") ||
      normName.contains("medi 1") ||
      normName.contains("ميدي 1")
    ) {
      return KEY_MEDI1TV
    }
    return null
  }

  suspend fun resolveStream(
    channel: Channel,
    client: OkHttpClient,
    forceRefresh: Boolean = false,
  ): ResolvedMoroccanPartnerStream =
    withContext(Dispatchers.IO) {
      val key = canonicalKeyFor(channel)
      val configuredPrimary = channel.streamUrl.ifBlank { channel.backupStreamUrl }.trim()
      val configuredBackup = channel.backupStreamUrl.trim()

      if (key == null) {
        return@withContext ResolvedMoroccanPartnerStream(
          primaryUrl = configuredPrimary,
          fallbackUrl = configuredBackup,
        )
      }

      if (!forceRefresh) {
        val cached = resolvedCache[key]
        if (cached != null && System.currentTimeMillis() - cached.timestampMs <= RESOLVED_CACHE_TTL_MS) {
          val stream = cached.stream
          // Check token isn't missing for EasyBroadcast
          if (key != KEY_MEDI1TV ||
            !stream.primaryUrl.contains("easybroadcast.io", ignoreCase = true) ||
            SnrtTokenStore.getTokenQueryFor(stream.primaryUrl) != null
          ) {
            return@withContext stream
          }
        }
      } else {
        resolvedCache.remove(key)
        if (key == KEY_MEDI1TV) {
          SnrtTokenStore.clearFor(configuredPrimary)
          SnrtTokenStore.clearFor(CANONICAL_MEDI1TV_PRIMARY)
        }
      }

      val probeClient =
        client.newBuilder()
          .connectTimeout(4, TimeUnit.SECONDS)
          .readTimeout(5, TimeUnit.SECONDS)
          .build()

      // FAST-PATH FOR MEDI1 TV (matches SNRT Arryadia ~0.5s instant open!):
      // Never block interactive channel zapping by scraping 4 webpages when EasyBroadcast ID is known.
      if (key == KEY_MEDI1TV && !forceRefresh) {
        val easyTarget =
          if (configuredPrimary.contains("easybroadcast.io", ignoreCase = true)) {
            if (configuredPrimary.endsWith("playlist_dvr.m3u8", ignoreCase = true)) {
              CANONICAL_MEDI1TV_PRIMARY
            } else {
              configuredPrimary
            }
          } else {
            CANONICAL_MEDI1TV_PRIMARY
          }
        val signedFast =
          SnrtStreamResolver.signEasyBroadcastUrl(
            streamUrl = easyTarget,
            client = probeClient,
            forceFreshToken = false,
            referer = REFERER_MEDI1TV,
            origin = ORIGIN_MEDI1TV,
          )
        if (signedFast.contains("token=", ignoreCase = true)) {
          val fastResult =
            ResolvedMoroccanPartnerStream(
              primaryUrl = signedFast,
              fallbackUrl = CANONICAL_MEDI1TV_BACKUP,
              discoveredBaseUrl = easyTarget,
            )
          resolvedCache[key] = CachedResolution(fastResult, System.currentTimeMillis())
          return@withContext fastResult
        }
      }

      // FAST-PATH FOR 2M (avoids blocking interactive channel switch on probe roundtrips):
      // Returns configured/canonical CDN immediately; PlayerManager handles automatic fallback if it errors.
      if (key == KEY_2M && !forceRefresh) {
        val fastPrimary =
          configuredPrimary
            .takeIf { it.isNotBlank() && isPlayableVideoHls(it) && !isStalePartnerUrl(KEY_2M, it) }
            ?: CANONICAL_2M_PRIMARY
        val fastBackup =
          configuredBackup
            .takeIf {
              it.isNotBlank() &&
                isPlayableVideoHls(it) &&
                !isStalePartnerUrl(KEY_2M, it) &&
                !it.equals(fastPrimary, ignoreCase = true)
            }
            ?: TWO_M_FALLBACK_CANDIDATES.firstOrNull { !it.equals(fastPrimary, ignoreCase = true) }
            ?: CANONICAL_2M_BACKUP
        val fast2m =
          ResolvedMoroccanPartnerStream(
            primaryUrl = fastPrimary,
            fallbackUrl = fastBackup,
            discoveredBaseUrl = fastPrimary.substringBefore("?"),
          )
        resolvedCache[key] = CachedResolution(fast2m, System.currentTimeMillis())
        return@withContext fast2m
      }

      val candidates = LinkedHashSet<String>()
      when (key) {
        KEY_2M -> {
          // 1. Prioritize direct fast official CDNs in parallel FIRST (avoid wasting 4.5s scraping 2m.ma SPA)
          TWO_M_FALLBACK_CANDIDATES.forEach { candidates.add(it) }
          if (configuredPrimary.isNotBlank() && isPlayableVideoHls(configuredPrimary) && !isStalePartnerUrl(key, configuredPrimary)) {
            candidates.add(configuredPrimary)
          }
          if (configuredBackup.isNotBlank() && isPlayableVideoHls(configuredBackup) && !isStalePartnerUrl(key, configuredBackup)) {
            candidates.add(configuredBackup)
          }
        }

        KEY_MEDI1TV -> {
          if (configuredPrimary.isNotBlank() && isPlayableVideoHls(configuredPrimary)) {
            candidates.add(configuredPrimary)
          }
          MEDI1_FALLBACK_CANDIDATES.forEach { candidates.add(it) }
          if (configuredBackup.isNotBlank() && isPlayableVideoHls(configuredBackup)) {
            candidates.add(configuredBackup)
          }
        }
      }

      // Parallel race of top direct official CDN candidates (< 1.8s total)
      val parallelWinner =
        probeCandidateListParallel(
          candidates = candidates.toList(),
          client = probeClient,
          key = key,
          forceRefresh = forceRefresh,
          timeoutMs = 1_800L,
        )
      if (parallelWinner != null) {
        val fallback =
          candidates.firstOrNull { !it.substringBefore("?").equals(parallelWinner.cleanBaseUrl, ignoreCase = true) }
            ?: configuredBackup
        val res =
          ResolvedMoroccanPartnerStream(
            primaryUrl = parallelWinner.signedUrl,
            fallbackUrl = fallback,
            discoveredBaseUrl = parallelWinner.cleanBaseUrl,
          )
        resolvedCache[key] = CachedResolution(res, System.currentTimeMillis())
        AppLogger.log("Resolved $key fast official CDN -> ${parallelWinner.cleanBaseUrl}")
        return@withContext res
      }

      // Secondary phase: official webpage scraping + iptv-org ma.m3u (filtering out raw-IP third-party streams)
      val scrapedAndM3u = LinkedHashSet<String>()
      coroutineScope {
        val pageJob = async {
          when (key) {
            KEY_2M -> gather2mCandidates(probeClient)
            else -> gatherMedi1Candidates(probeClient)
          }
        }
        val m3uJob = async {
          withTimeoutOrNull(3_500L) {
            fetchMaM3uUpdatesCached(probeClient)[key].orEmpty()
          }.orEmpty()
        }
        withTimeoutOrNull(4_200L) {
          pageJob.await().forEach { scrapedAndM3u.add(it) }
          m3uJob.await().forEach { scrapedAndM3u.add(it) }
        }
      }

      if (scrapedAndM3u.isNotEmpty()) {
        val verifiedSecondary =
          probeCandidateListParallel(
            candidates = scrapedAndM3u.toList(),
            client = probeClient,
            key = key,
            forceRefresh = true,
            timeoutMs = 2_800L,
          )
        if (verifiedSecondary != null) {
          val fallback =
            candidates.firstOrNull { !it.substringBefore("?").equals(verifiedSecondary.cleanBaseUrl, ignoreCase = true) }
              ?: configuredBackup
          val res =
            ResolvedMoroccanPartnerStream(
              primaryUrl = verifiedSecondary.signedUrl,
              fallbackUrl = fallback,
              discoveredBaseUrl = verifiedSecondary.cleanBaseUrl,
            )
          resolvedCache[key] = CachedResolution(res, System.currentTimeMillis())
          AppLogger.log("Resolved $key via official portal/M3U -> ${verifiedSecondary.cleanBaseUrl}")
          return@withContext res
        }
      }

      val bestDirect =
        candidates.firstOrNull { isPlayableVideoHls(it) }
          ?: if (key == KEY_2M) CANONICAL_2M_PRIMARY else CANONICAL_MEDI1TV_PRIMARY
      val (referer, origin) = refererOriginForUrl(bestDirect, key)
      val signedFallback =
        if (bestDirect.contains("easybroadcast.io", ignoreCase = true) && !bestDirect.contains("token=", ignoreCase = true)) {
          SnrtStreamResolver.signEasyBroadcastUrl(
            streamUrl = bestDirect,
            client = probeClient,
            forceFreshToken = forceRefresh,
            referer = referer,
            origin = origin,
          )
        } else {
          bestDirect
        }
      ResolvedMoroccanPartnerStream(
        primaryUrl = signedFallback,
        fallbackUrl = configuredBackup.takeIf { isPlayableVideoHls(it) }
          ?: if (key == KEY_2M) CANONICAL_2M_BACKUP else CANONICAL_MEDI1TV_BACKUP,
      )
    }

  suspend fun fetchLatestPartnerUpdatesFromSources(
    client: OkHttpClient,
    currentChannels: List<Channel>,
  ): Map<String, String> =
    withContext(Dispatchers.IO) {
      val probeClient =
        client.newBuilder()
          .connectTimeout(4, TimeUnit.SECONDS)
          .readTimeout(6, TimeUnit.SECONDS)
          .build()

      val targets = listOf(KEY_2M, KEY_MEDI1TV)
      val byKey =
        currentChannels
          .mapNotNull { ch -> canonicalKeyFor(ch)?.let { it to ch } }
          .toMap()

      val maM3uMap =
        withTimeoutOrNull(4_500L) {
          fetchMaM3uUpdatesCached(probeClient, forceRefresh = true)
        }.orEmpty()

      coroutineScope {
        targets.map { key ->
          async {
            try {
              val candidates = LinkedHashSet<String>()
              when (key) {
                KEY_2M -> {
                  TWO_M_FALLBACK_CANDIDATES.forEach { candidates.add(it) }
                  withTimeoutOrNull(3_000L) { gather2mCandidates(probeClient) }
                    ?.forEach { candidates.add(it) }
                }

                KEY_MEDI1TV -> {
                  MEDI1_FALLBACK_CANDIDATES.forEach { candidates.add(it) }
                  withTimeoutOrNull(3_000L) { gatherMedi1Candidates(probeClient) }
                    ?.forEach { candidates.add(it) }
                }
              }

              maM3uMap[key]?.forEach { candidates.add(it) }
              byKey[key]?.backupStreamUrl?.takeIf { isPlayableVideoHls(it) }?.let { candidates.add(it) }

              val verified =
                probeCandidateListParallel(
                  candidates = candidates.toList(),
                  client = probeClient,
                  key = key,
                  forceRefresh = false,
                  timeoutMs = 3_200L,
                )
              if (verified != null) {
                resolvedCache[key] =
                  CachedResolution(
                    ResolvedMoroccanPartnerStream(
                      primaryUrl = verified.signedUrl,
                      fallbackUrl = candidates.firstOrNull { it != verified.cleanBaseUrl }.orEmpty(),
                      discoveredBaseUrl = verified.cleanBaseUrl,
                    ),
                    System.currentTimeMillis(),
                  )
                AppLogger.log("Moroccan partner sync verified $key -> ${verified.cleanBaseUrl}")
                key to verified.cleanBaseUrl
              } else {
                null
              }
            } catch (t: Throwable) {
              AppLogger.log("Moroccan partner sync skipped $key: ${t.message}")
              null
            }
          }
        }.awaitAll().filterNotNull().toMap()
      }
    }

  internal fun refererOriginForUrl(url: String, key: String): Pair<String, String> {
    val lower = url.lowercase(Locale.US)
    return when {
      key == KEY_MEDI1TV || lower.contains("medi1") || lower.contains("83_medi1") ->
        REFERER_MEDI1TV to ORIGIN_MEDI1TV
      lower.contains("cdn-globecast.akamaized.net") ->
        REFERER_RADIO2M to ORIGIN_RADIO2M
      else -> REFERER_2M to ORIGIN_2M
    }
  }

  private fun gather2mCandidates(client: OkHttpClient): List<String> {
    val found = LinkedHashSet<String>()
    for (pageUrl in TWO_M_PAGE_URLS) {
      val html = fetchTextUrl(pageUrl, client, referer = REFERER_2M) ?: continue
      val hints = extract2mPageHints(html)
      found.addAll(hints.directM3u8s)

      for (iframeUrl in hints.iframeUrls) {
        val iframeHtml = fetchTextUrl(iframeUrl, client, referer = pageUrl) ?: continue
        val iframeHints = extract2mPageHints(iframeHtml)
        found.addAll(iframeHints.directM3u8s)
        iframeHints.dailymotionIds.forEach { dmId ->
          resolveDailymotionHls(dmId, client).forEach { found.add(it) }
        }
      }

      hints.dailymotionIds.forEach { dmId ->
        resolveDailymotionHls(dmId, client).forEach { found.add(it) }
      }

      if (found.isEmpty()) {
        for (apiUrl in hints.apiUrls) {
          val apiBody = fetchTextUrl(apiUrl, client, referer = pageUrl) ?: continue
          val apiHints = extract2mPageHints(apiBody)
          found.addAll(apiHints.directM3u8s)
        }
      }

      if (found.isNotEmpty()) break
    }
    return found.toList()
  }

  private fun gatherMedi1Candidates(client: OkHttpClient): List<String> {
    val found = LinkedHashSet<String>()
    for (pageUrl in MEDI1_PAGE_URLS) {
      val html = fetchTextUrl(pageUrl, client, referer = REFERER_MEDI1TV) ?: continue
      val hints = extractMedi1PageHints(html)
      found.addAll(hints.directM3u8s)

      for (iframeUrl in hints.iframeUrls) {
        val iframeHtml = fetchTextUrl(iframeUrl, client, referer = pageUrl) ?: continue
        val iframeHints = extractMedi1PageHints(iframeHtml)
        found.addAll(iframeHints.directM3u8s)
        iframeHints.dailymotionIds.forEach { dmId ->
          resolveDailymotionHls(dmId, client).forEach { found.add(it) }
        }
      }

      if (found.isNotEmpty()) break
    }
    return found.toList()
  }

  private fun resolveDailymotionHls(dmId: String, client: OkHttpClient): List<String> {
    val metaJson =
      fetchTextUrl(
        url = "https://www.dailymotion.com/player/metadata/video/$dmId",
        client = client,
        referer = "https://www.dailymotion.com/",
      ) ?: return emptyList()
    return NewsStreamResolver.extractDailymotionHlsFromMetadataJson(metaJson)
  }

  private fun fetchMaM3uUpdatesCached(
    client: OkHttpClient,
    forceRefresh: Boolean = false,
  ): Map<String, List<String>> {
    val now = System.currentTimeMillis()
    if (!forceRefresh && cachedMaM3u.isNotEmpty() && now - cachedMaM3uAtMs <= M3U_CACHE_TTL_MS) {
      return cachedMaM3u
    }
    val body = fetchTextUrl(IPTV_ORG_MA_M3U_URL, client, referer = "https://iptv-org.github.io/")
    if (body.isNullOrBlank()) return cachedMaM3u
    val parsed = parsePartnerUpdatesFromM3u(body)
    if (parsed.isNotEmpty()) {
      cachedMaM3u = parsed
      cachedMaM3uAtMs = now
      AppLogger.log("Moroccan partner ma.m3u synced keys=${parsed.keys}")
    }
    return cachedMaM3u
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

  private data class VerifiedPartnerCandidate(
    val signedUrl: String,
    val cleanBaseUrl: String,
  )

  private suspend fun probeCandidateListParallel(
    candidates: List<String>,
    client: OkHttpClient,
    key: String,
    forceRefresh: Boolean,
    timeoutMs: Long,
  ): VerifiedPartnerCandidate? {
    val deduped =
      candidates
        .map { it.trim() }
        .filter { isPlayableVideoHls(it) }
        .distinctBy { it.substringBefore("?").lowercase(Locale.US) }
    if (deduped.isEmpty()) return null

    return withTimeoutOrNull(timeoutMs) {
      coroutineScope {
        deduped.take(5).mapIndexed { index, candidate ->
          async {
            val cleanBase = candidate.substringBefore("?")
            val (referer, origin) = refererOriginForUrl(cleanBase, key)
            val isEasyBroadcast = candidate.contains("easybroadcast.io", ignoreCase = true)
            val signedUrl =
              if (isEasyBroadcast && !candidate.contains("token=", ignoreCase = true)) {
                SnrtStreamResolver.signEasyBroadcastUrl(
                  streamUrl = candidate,
                  client = client,
                  forceFreshToken = forceRefresh,
                  referer = referer,
                  origin = origin,
                )
              } else {
                candidate
              }
            if (probeHlsManifestQuick(signedUrl, client, referer, origin)) {
              index to VerifiedPartnerCandidate(signedUrl = signedUrl, cleanBaseUrl = cleanBase)
            } else {
              null
            }
          }
        }.awaitAll().filterNotNull().minByOrNull { it.first }?.second
      }
    }
  }

  private fun probeHlsManifestQuick(
    manifestUrl: String,
    client: OkHttpClient,
    referer: String,
    origin: String,
  ): Boolean {
    return try {
      val req =
        Request.Builder()
          .url(manifestUrl)
          .header("User-Agent", AppConstants.STREAM_USER_AGENT)
          .header("Referer", referer)
          .header("Origin", origin)
          .header("Range", "bytes=0-4095")
          .header("Accept", "application/vnd.apple.mpegurl, application/x-mpegurl, */*")
          .build()

      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) {
          AppLogger.log("Moroccan partner probe HTTP ${resp.code} -> ${manifestUrl.substringBefore("?")}")
          return false
        }
        val body = resp.body?.string().orEmpty()
        body.contains("#EXTM3U", ignoreCase = true)
      }
    } catch (_: Throwable) {
      false
    }
  }
}
