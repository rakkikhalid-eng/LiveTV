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
import java.util.Locale
import java.util.concurrent.TimeUnit

data class ResolvedNewsStream(
  val primaryUrl: String,
  val fallbackUrl: String,
  val discoveredBaseUrl: String = "",
  val customHeaders: Map<String, String> = emptyMap(),
)

/**
 * Dynamic HLS stream resolver & source auto-updater for international News channels whose live
 * endpoints rotate or block legacy static URLs (currently BBC News Arabic and France 24 Arabic).
 */
object NewsStreamResolver {
  const val KEY_BBC_ARABIC = "bbc_arabic"
  const val KEY_FRANCE24_AR = "france24_ar"
  const val KEY_BEIN_SPORTS_NEWS = "sports_bein_news"

  const val BBC_ARABIC_LIVE_PAGE = "https://www.bbc.com/arabic/watch/bbc_arabic_tv/live"
  const val FRANCE24_AR_LIVE_PAGE =
    "https://www.france24.com/ar/%D8%A7%D9%84%D8%A8%D8%AB-%D8%A7%D9%84%D9%85%D8%A8%D8%A7%D8%B4%D8%B1"
  private const val FRANCE24_AR_LIVE_ALT = "https://www.france24.com/ar/live"
  const val BEIN_NEWS_LIVE_PAGE = "https://www.beinsports.com/ar-mena"
  private const val BEIN_NEWS_YOUTUBE_LIVE = "https://www.youtube.com/@beINSPORTS/live"
  private const val BEIN_NEWS_YOUTUBE_SEARCH =
    "https://www.youtube.com/results?search_query=beIN+SPORTS+%D8%A7%D9%84%D8%A5%D8%AE%D8%A8%D8%A7%D8%B1%D9%8A%D8%A9+%D8%A8%D8%AB+%D9%85%D8%A8%D8%A7%D8%B4%D8%B1&sp=EgJAAQ%253D%253D"

  const val BBC_CANONICAL_PRIMARY =
    "https://vs-hls-push-ww-live.akamaized.net/x=4/i=urn:bbc:pips:service:bbc_arabic_tv/pc_hd_abr_v2.m3u8"
  const val BBC_CANONICAL_BACKUP =
    "https://vs-hls-pushb-ww.live.cf.md.bbci.co.uk/x=4/i=urn:bbc:pips:service:bbc_arabic_tv/mobile_wifi_main_sd_abr_v2.m3u8"

  const val FRANCE24_CANONICAL_PRIMARY =
    "https://live.france24.com/hls/live/2037222/F24_AR_HI_HLS/master.m3u8"
  const val FRANCE24_CANONICAL_BACKUP =
    "https://cdn.france24.com/hls/live/2037222/F24_AR_HI_HLS/master.m3u8"

  const val BEIN_NEWS_CANONICAL_PRIMARY =
    "https://live.kwikmotion.com/beinsportsnewslive/beinsportsnews.smil/playlist.m3u8"
  const val BEIN_NEWS_CANONICAL_BACKUP =
    "https://live.kwikmotion.com/beinsportsnewslive/beinsportsnews.smil/chunklist.m3u8"

  private const val IPTV_ORG_ARA_M3U_URL = "https://iptv-org.github.io/iptv/languages/ara.m3u"
  private const val IPTV_ORG_NEWS_M3U_URL = "https://iptv-org.github.io/iptv/categories/news.m3u"
  private const val IPTV_ORG_QA_M3U_URL = "https://iptv-org.github.io/iptv/countries/qa.m3u"
  private const val IPTV_ORG_SPORTS_M3U_URL = "https://iptv-org.github.io/iptv/categories/sports.m3u"
  private const val M3U_CACHE_TTL_MS = 10L * 60L * 1000L

  private val BBC_MEDIASELECTOR_ENDPOINTS =
    listOf(
      "https://open.live.bbc.co.uk/mediaselector/6/select/version/2.0/mediaset/pc/vpid/bbc_arabic_tv/format/json",
      "https://open.live.bbc.co.uk/mediaselector/6/select/version/2.0/mediaset/apple-ipad-hls/vpid/bbc_arabic_tv/format/json",
      "https://open.live.bbc.co.uk/mediaselector/6/select/version/2.0/mediaset/iptv-all/vpid/bbc_arabic_tv/format/json",
      "https://open.live.bbc.co.uk/mediaselector/5/select/version/2.0/mediaset/iptv-all/vpid/bbc_arabic_tv/format/json",
    )

  private val BBC_FALLBACK_CANDIDATES =
    listOf(
      BBC_CANONICAL_PRIMARY,
      BBC_CANONICAL_BACKUP,
      "https://vs-hls-pushb-ww-live.akamaized.net/x=4/i=urn:bbc:pips:service:bbc_arabic_tv/pc_hd_abr_v2.m3u8",
      "https://vs-hls-push-ww-live.akamaized.net/x=4/i=urn:bbc:pips:service:bbc_arabic_tv/mobile_wifi_main_sd_abr_v2.m3u8",
      "https://vs-hls-pushb-ww.live.cf.md.bbci.co.uk/x=3/i=urn:bbc:pips:service:bbc_arabic_tv/t=3840/v=pv14/b=5070016/main.m3u8",
    )

  private val FRANCE24_FALLBACK_CANDIDATES =
    listOf(
      FRANCE24_CANONICAL_PRIMARY,
      FRANCE24_CANONICAL_BACKUP,
      "https://live.france24.com/hls/live/2037222/F24_AR_LO_HLS/master.m3u8",
      "https://cdn.france24.com/hls/live/2037222/F24_AR_LO_HLS/master.m3u8",
      "https://live.france24.com/hls/live/2037222/F24_AR_HI_HLS/master_5000.m3u8",
    )

  private val BEIN_NEWS_FALLBACK_CANDIDATES =
    listOf(
      BEIN_NEWS_CANONICAL_PRIMARY,
      BEIN_NEWS_CANONICAL_BACKUP,
      "https://live.kwikmotion.com/beinsportsnewslive/beinsportsnews.smil/index.m3u8",
      "https://live.kwikmotion.com/beinsportsnews/beinsportsnews.smil/playlist.m3u8",
    )

  private val M3U8_REGEX =
    Regex("""https?://[^\s"'<>\\]+\.m3u8(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)

  private val MEDIASELECTOR_REGEX =
    Regex(
      """https?://open\.live\.bbc\.co\.uk/mediaselector/[^\s"'<>\\]+""",
      RegexOption.IGNORE_CASE,
    )

  private val BBC_VPID_REGEX =
    Regex("""(?:vpid|serviceId|service_id)["'\s:=]+([a-z0-9_]+bbc_arabic[a-z0-9_]*|bbc_arabic_tv)""", RegexOption.IGNORE_CASE)

  private val DAILYMOTION_ID_REGEX =
    Regex(
      """(?:dailymotion\.com/(?:embed/)?video/|dailymotion[_-]?id["'\s:=]+)([a-z0-9]{5,12})""",
      RegexOption.IGNORE_CASE,
    )

  private val ATTR_REGEX = Regex("""([\w-]+)="([^"]*)"""")

  @Volatile private var cachedCommunityM3u: Map<String, List<String>> = emptyMap()
  @Volatile private var cachedCommunityM3uAtMs: Long = 0L
  private val urlSpecificUserAgent = java.util.concurrent.ConcurrentHashMap<String, String>()

  fun customHeadersForResolvedUrl(url: String): Map<String, String> {
    val ua = urlSpecificUserAgent[url.trim()] ?: return emptyMap()
    return mapOf(
      "User-Agent" to ua,
      "Origin" to "https://www.youtube.com",
      "Referer" to "https://www.youtube.com/",
    )
  }

  fun canonicalKeyFor(channel: Channel): String? {
    val id = channel.id.trim().lowercase(Locale.US)
    val epg = channel.epgId.trim().lowercase(Locale.US)
    val url = channel.streamUrl.trim().lowercase(Locale.US)
    val backup = channel.backupStreamUrl.trim().lowercase(Locale.US)
    val nameEn = channel.nameEn.trim().lowercase(Locale.US)
    val nameAr = channel.nameAr.trim()

    if (
      id == KEY_BBC_ARABIC ||
      id.contains("bbc") ||
      epg.contains("bbcnewsarabic") ||
      epg.contains("bbc_arabic") ||
      url.contains("bbc_arabic") ||
      url.contains("bbci.co.uk") ||
      backup.contains("bbc_arabic") ||
      nameEn.contains("bbc") ||
      nameAr.contains("بي بي سي")
    ) {
      return KEY_BBC_ARABIC
    }

    val isFrenchFeed =
      id.startsWith("fr_") ||
        epg.contains("french") ||
        url.contains("f24_fr") ||
        backup.contains("f24_fr") ||
        nameEn.contains("français") ||
        nameEn.contains("french") ||
        nameAr.contains("فرنسية")

    if (
      !isFrenchFeed && (
        id == KEY_FRANCE24_AR ||
          id.contains("france24") ||
          epg.contains("france24") ||
          url.contains("france24") ||
          url.contains("f24_ar") ||
          backup.contains("france24") ||
          nameEn.contains("france 24") ||
          nameAr.contains("فرانس 24") ||
          nameAr.contains("فرانس24")
        )
    ) {
      return KEY_FRANCE24_AR
    }

    if (
      id == KEY_BEIN_SPORTS_NEWS ||
      id.contains("bein") ||
      epg.contains("bein") ||
      url.contains("beinsportsnews") ||
      backup.contains("beinsportsnews") ||
      nameEn.contains("bein sports news") ||
      nameAr.contains("بين سبورت") ||
      nameAr.contains("بي إن سبورت")
    ) {
      return KEY_BEIN_SPORTS_NEWS
    }

    return null
  }

  fun needsDynamicResolution(channel: Channel): Boolean = canonicalKeyFor(channel) != null

  private fun unescapeHtmlAndJson(raw: String): String {
    return raw
      .replace("\\/", "/")
      .replace("\\u002F", "/", ignoreCase = true)
      .replace("\\u0026", "&", ignoreCase = true)
      .replace("\\u003A", ":", ignoreCase = true)
      .replace("&amp;", "&", ignoreCase = true)
  }

  private val JSON_LEAF_OBJECT_REGEX = Regex("""\{[^{}]*\}""")
  private val JSON_FIELD_HREF_REGEX = Regex(""""href"\s*:\s*"([^"]+)"""", RegexOption.IGNORE_CASE)
  private val JSON_FIELD_TRANSFER_REGEX = Regex(""""transferFormat"\s*:\s*"([^"]*)"""", RegexOption.IGNORE_CASE)
  private val JSON_FIELD_PROTOCOL_REGEX = Regex(""""protocol"\s*:\s*"([^"]*)"""", RegexOption.IGNORE_CASE)
  private val JSON_FIELD_URL_REGEX = Regex(""""url"\s*:\s*"([^"]+)"""", RegexOption.IGNORE_CASE)
  private val JSON_FIELD_TYPE_REGEX = Regex(""""type"\s*:\s*"([^"]*)"""", RegexOption.IGNORE_CASE)

  internal fun extractHlsFromBbcMediaSelectorJson(jsonString: String): List<String> {
    if (jsonString.isBlank()) return emptyList()
    val parsedViaOrgJson =
      runCatching {
        val root = JSONObject(jsonString)
        val mediaArray = root.optJSONArray("media") ?: return@runCatching emptyList()
        val httpsHls = LinkedHashSet<String>()
        val httpHls = LinkedHashSet<String>()

        for (i in 0 until mediaArray.length()) {
          val mediaObj = mediaArray.optJSONObject(i) ?: continue
          val kind = mediaObj.optString("kind", "").lowercase(Locale.US)
          if (kind.isNotEmpty() && kind != "video") continue
          val connections = mediaObj.optJSONArray("connection") ?: continue
          for (j in 0 until connections.length()) {
            val conn = connections.optJSONObject(j) ?: continue
            val transferFormat = conn.optString("transferFormat", "").lowercase(Locale.US)
            val protocol = conn.optString("protocol", "").lowercase(Locale.US)
            val href = unescapeHtmlAndJson(conn.optString("href", "")).trim()
            if (href.isEmpty()) continue
            val isHls =
              transferFormat == "hls" ||
                href.contains(".m3u8", ignoreCase = true) ||
                (transferFormat.isEmpty() && !href.contains(".mpd", ignoreCase = true))
            if (!isHls) continue

            if (protocol == "https" || href.startsWith("https://", ignoreCase = true)) {
              httpsHls.add(href)
            } else if (href.startsWith("http://", ignoreCase = true)) {
              httpHls.add("https://${href.removePrefix("http://")}")
              httpHls.add(href)
            }
          }
        }
        (httpsHls + httpHls).toList()
      }
    if (parsedViaOrgJson.isSuccess) {
      return parsedViaOrgJson.getOrDefault(emptyList())
    }

    // Fallback parser for JVM unit tests (where android.jar org.json is a stub) or partial JSON
    val httpsHls = LinkedHashSet<String>()
    val httpHls = LinkedHashSet<String>()
    JSON_LEAF_OBJECT_REGEX.findAll(jsonString).forEach { blockMatch ->
      val block = blockMatch.value
      val rawHref = JSON_FIELD_HREF_REGEX.find(block)?.groupValues?.get(1) ?: return@forEach
      val href = unescapeHtmlAndJson(rawHref).trim()
      if (href.isEmpty()) return@forEach
      val transferFormat =
        JSON_FIELD_TRANSFER_REGEX.find(block)?.groupValues?.get(1)?.lowercase(Locale.US).orEmpty()
      val protocol =
        JSON_FIELD_PROTOCOL_REGEX.find(block)?.groupValues?.get(1)?.lowercase(Locale.US).orEmpty()
      val isHls =
        transferFormat == "hls" ||
          href.contains(".m3u8", ignoreCase = true) ||
          (transferFormat.isEmpty() && !href.contains(".mpd", ignoreCase = true))
      if (!isHls) return@forEach
      if (protocol == "https" || href.startsWith("https://", ignoreCase = true)) {
        httpsHls.add(href)
      } else if (href.startsWith("http://", ignoreCase = true)) {
        httpHls.add("https://${href.removePrefix("http://")}")
        httpHls.add(href)
      }
    }
    return (httpsHls + httpHls).toList()
  }

  internal fun extractBbcPageHints(html: String): Pair<List<String>, List<String>> {
    if (html.isBlank()) return emptyList<String>() to emptyList()
    val unescaped = unescapeHtmlAndJson(html)
    val directUrls =
      M3U8_REGEX.findAll(unescaped)
        .map { cleanUrl(it.value) }
        .filter { !it.contains("radio", ignoreCase = true) }
        .distinct()
        .toList()

    val selectorUrls = LinkedHashSet<String>()
    MEDIASELECTOR_REGEX.findAll(unescaped).forEach { match ->
      val url = cleanUrl(match.value)
      if (url.contains("format/json", ignoreCase = true)) {
        selectorUrls.add(url)
      }
    }
    BBC_VPID_REGEX.findAll(unescaped).forEach { match ->
      val vpid = match.groupValues[1].trim()
      if (vpid.isNotEmpty()) {
        selectorUrls.add(
          "https://open.live.bbc.co.uk/mediaselector/6/select/version/2.0/mediaset/pc/vpid/$vpid/format/json"
        )
        selectorUrls.add(
          "https://open.live.bbc.co.uk/mediaselector/6/select/version/2.0/mediaset/apple-ipad-hls/vpid/$vpid/format/json"
        )
      }
    }
    return directUrls to selectorUrls.toList()
  }

  internal fun extractFrance24PageHints(html: String): Pair<List<String>, List<String>> {
    if (html.isBlank()) return emptyList<String>() to emptyList()
    val unescaped = unescapeHtmlAndJson(html)

    val directUrls =
      M3U8_REGEX.findAll(unescaped)
        .map { cleanUrl(it.value) }
        .filter { url ->
          val lower = url.lowercase(Locale.US)
          !lower.contains("radio") && !lower.contains(".mp3") && !lower.contains("f24_fr")
        }
        .sortedBy { url ->
          val lower = url.lowercase(Locale.US)
          when {
            lower.contains("f24_ar") -> 0
            lower.contains("france24") -> 1
            else -> 2
          }
        }
        .distinct()
        .toList()

    val dailymotionIds =
      DAILYMOTION_ID_REGEX.findAll(unescaped)
        .map { it.groupValues[1].trim() }
        .filter { it.length >= 5 }
        .distinct()
        .toList()

    return directUrls to dailymotionIds
  }

  internal fun extractDailymotionHlsFromMetadataJson(jsonString: String): List<String> {
    if (jsonString.isBlank()) return emptyList()
    val parsedViaOrgJson =
      runCatching {
        val root = JSONObject(jsonString)
        val qualities = root.optJSONObject("qualities") ?: return@runCatching emptyList()
        val results = LinkedHashSet<String>()
        val keys = listOf("auto", "1080", "720", "480", "380", "240")
        keys.forEach { key ->
          val arr = qualities.optJSONArray(key) ?: return@forEach
          for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val type = item.optString("type", "").lowercase(Locale.US)
            val url = unescapeHtmlAndJson(item.optString("url", "")).trim()
            if (url.startsWith("http") && (type.contains("mpegurl") || url.contains(".m3u8", ignoreCase = true))) {
              results.add(url)
            }
          }
        }
        results.toList()
      }
    if (parsedViaOrgJson.isSuccess) {
      return parsedViaOrgJson.getOrDefault(emptyList())
    }

    val results = LinkedHashSet<String>()
    JSON_LEAF_OBJECT_REGEX.findAll(jsonString).forEach { blockMatch ->
      val block = blockMatch.value
      val rawUrl = JSON_FIELD_URL_REGEX.find(block)?.groupValues?.get(1) ?: return@forEach
      val url = unescapeHtmlAndJson(rawUrl).trim()
      val type = unescapeHtmlAndJson(JSON_FIELD_TYPE_REGEX.find(block)?.groupValues?.get(1).orEmpty()).lowercase(Locale.US)
      if (url.startsWith("http") && (type.contains("mpegurl") || url.contains(".m3u8", ignoreCase = true))) {
        results.add(url)
      }
    }
    return results.toList()
  }

  internal fun parseNewsUpdatesFromM3u(m3uContent: String): Map<String, List<String>> {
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
          val lowerUrl = streamUrl.lowercase(Locale.US)
          if (lowerUrl.contains(".m3u8") && !lowerUrl.contains("radio") && !lowerUrl.contains(".mp3")) {
            val matchedKey = matchNewsM3uKey(currentTvgId, currentName, lowerUrl)
            if (matchedKey != null) {
              results.getOrPut(matchedKey) { LinkedHashSet() }.add(streamUrl)
            }
          }
          currentTvgId = ""
          currentName = ""
        }
      }
    }

    return results.mapValues { (_, set) -> set.toList() }
  }

  private fun matchNewsM3uKey(tvgId: String, name: String, lowerUrl: String): String? {
    val normId = tvgId.trim().lowercase(Locale.US)
    val normName =
      name
        .lowercase(Locale.US)
        .replace(Regex("""\([^)]*\)"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()

    if (
      normId.startsWith("bbcnewsarabic") ||
      normId.startsWith("bbcarabic") ||
      lowerUrl.contains("bbc_arabic") ||
      normName.contains("bbc arabic") ||
      normName.contains("bbc news arabic") ||
      normName.contains("بي بي سي")
    ) {
      return KEY_BBC_ARABIC
    }

    if (
      !normId.contains("french") &&
      !normName.contains("french") &&
      !normName.contains("français") &&
      !lowerUrl.contains("f24_fr") && (
        normId.startsWith("france24arabic") ||
          lowerUrl.contains("f24_ar") ||
          normName.contains("france 24 arabic") ||
          normName.contains("france 24 arabe") ||
          normName.contains("france24 arabic") ||
          normName.contains("فرانس 24")
        )
    ) {
      return KEY_FRANCE24_AR
    }

    if (
      !isStaleBeinUrl(lowerUrl) &&
      !normId.contains("xtra") &&
      !normName.contains("xtra") && (
        normId.startsWith("beinsportsnews") ||
          normId.startsWith("beinnews") ||
          lowerUrl.contains("beinsportsnews") ||
          normName.contains("bein sports news") ||
          normName.contains("bein news") ||
          normName.contains("بين سبورت الإخبارية") ||
          normName.contains("بي إن سبورت الإخبارية") ||
          normName.contains("الإخبارية") && normName.contains("bein")
        )
    ) {
      return KEY_BEIN_SPORTS_NEWS
    }

    return null
  }

  private fun cleanUrl(raw: String): String = raw.trim().trimEnd(',', ';', '\'', '"', ')')

  suspend fun resolveStream(
    channel: Channel,
    client: OkHttpClient,
  ): ResolvedNewsStream =
    withContext(Dispatchers.IO) {
      val key = canonicalKeyFor(channel)
      val configuredPrimary = channel.streamUrl.ifBlank { channel.backupStreamUrl }.trim()
      val configuredBackup = channel.backupStreamUrl.trim()

      if (key == null) {
        return@withContext ResolvedNewsStream(
          primaryUrl = configuredPrimary,
          fallbackUrl = configuredBackup,
        )
      }

      val probeClient =
        client.newBuilder()
          .connectTimeout(5, TimeUnit.SECONDS)
          .readTimeout(7, TimeUnit.SECONDS)
          .build()

      val candidates = LinkedHashSet<String>()
      when (key) {
        KEY_BBC_ARABIC -> {
          withTimeoutOrNull(4_500L) {
            gatherBbcCandidates(probeClient)
          }?.forEach { candidates.add(it) }
          if (configuredPrimary.isNotBlank() && !isStaleBbcUrl(configuredPrimary)) {
            candidates.add(configuredPrimary)
          }
          BBC_FALLBACK_CANDIDATES.forEach { candidates.add(it) }
          if (configuredBackup.isNotBlank()) candidates.add(configuredBackup)
        }

        KEY_FRANCE24_AR -> {
          withTimeoutOrNull(4_500L) {
            gatherFrance24Candidates(probeClient)
          }?.forEach { candidates.add(it) }
          if (configuredPrimary.isNotBlank()) candidates.add(configuredPrimary)
          FRANCE24_FALLBACK_CANDIDATES.forEach { candidates.add(it) }
          if (configuredBackup.isNotBlank()) candidates.add(configuredBackup)
        }

        KEY_BEIN_SPORTS_NEWS -> {
          withTimeoutOrNull(6_000L) {
            gatherBeinNewsCandidates(probeClient)
          }?.forEach { candidates.add(it) }
          if (configuredPrimary.isNotBlank() && !isStaleBeinUrl(configuredPrimary)) {
            candidates.add(configuredPrimary)
          }
          BEIN_NEWS_FALLBACK_CANDIDATES.forEach { candidates.add(it) }
          if (configuredBackup.isNotBlank() && !isStaleBeinUrl(configuredBackup)) {
            candidates.add(configuredBackup)
          }
        }
      }

      val verifiedPrimary = probeCandidateList(candidates.toList(), probeClient)
      if (verifiedPrimary != null) {
        val fallback =
          candidates.firstOrNull { !it.equals(verifiedPrimary, ignoreCase = true) }
            ?: configuredBackup
        AppLogger.log("Resolved $key live stream -> $verifiedPrimary")
        return@withContext ResolvedNewsStream(
          primaryUrl = verifiedPrimary,
          fallbackUrl = fallback,
          discoveredBaseUrl = verifiedPrimary,
          customHeaders = customHeadersForResolvedUrl(verifiedPrimary),
        )
      }

      // Secondary fallback: community iptv-org News/Arabic playlists
      val m3uCandidates =
        withTimeoutOrNull(5_000L) {
          fetchCommunityNewsM3uCached(probeClient)[key].orEmpty()
        }.orEmpty()
      if (m3uCandidates.isNotEmpty()) {
        val verifiedCommunity = probeCandidateList(m3uCandidates, probeClient)
        if (verifiedCommunity != null) {
          val fallback =
            candidates.firstOrNull { !it.equals(verifiedCommunity, ignoreCase = true) }
              ?: configuredBackup
          AppLogger.log("Resolved $key from community M3U -> $verifiedCommunity")
          return@withContext ResolvedNewsStream(
            primaryUrl = verifiedCommunity,
            fallbackUrl = fallback,
            discoveredBaseUrl = verifiedCommunity,
            customHeaders = customHeadersForResolvedUrl(verifiedCommunity),
          )
        }
      }

      val bestGuess = candidates.firstOrNull().orEmpty().ifBlank { configuredPrimary }
      ResolvedNewsStream(
        primaryUrl = bestGuess,
        fallbackUrl = configuredBackup,
        customHeaders = customHeadersForResolvedUrl(bestGuess),
      )
    }

  /**
   * Background updater for BBC News Arabic & France 24 Arabic.
   * Fetches official live pages / MediaSelector / fallback CDNs and verifies live `.m3u8` feeds.
   */
  suspend fun fetchLatestNewsUpdatesFromSources(
    client: OkHttpClient,
    currentChannels: List<Channel>,
  ): Map<String, String> =
    withContext(Dispatchers.IO) {
      val probeClient =
        client.newBuilder()
          .connectTimeout(5, TimeUnit.SECONDS)
          .readTimeout(7, TimeUnit.SECONDS)
          .build()

      val targets = listOf(KEY_BBC_ARABIC, KEY_FRANCE24_AR, KEY_BEIN_SPORTS_NEWS)
      val byKey =
        currentChannels
          .mapNotNull { ch -> canonicalKeyFor(ch)?.let { it to ch } }
          .toMap()

      val m3uMap =
        withTimeoutOrNull(5_000L) {
          fetchCommunityNewsM3uCached(probeClient, forceRefresh = true)
        }.orEmpty()

      coroutineScope {
        targets.map { key ->
          async {
            try {
              val candidates = LinkedHashSet<String>()
              when (key) {
                KEY_BBC_ARABIC -> {
                  withTimeoutOrNull(4_000L) { gatherBbcCandidates(probeClient) }
                    ?.forEach { candidates.add(it) }
                  byKey[key]?.streamUrl?.takeIf { it.isNotBlank() && !isStaleBbcUrl(it) }?.let {
                    candidates.add(it)
                  }
                  BBC_FALLBACK_CANDIDATES.forEach { candidates.add(it) }
                }

                KEY_FRANCE24_AR -> {
                  withTimeoutOrNull(4_000L) { gatherFrance24Candidates(probeClient) }
                    ?.forEach { candidates.add(it) }
                  byKey[key]?.streamUrl?.takeIf { it.isNotBlank() }?.let { candidates.add(it) }
                  FRANCE24_FALLBACK_CANDIDATES.forEach { candidates.add(it) }
                }

                KEY_BEIN_SPORTS_NEWS -> {
                  withTimeoutOrNull(5_500L) { gatherBeinNewsCandidates(probeClient) }
                    ?.forEach { candidates.add(it) }
                  byKey[key]?.streamUrl?.takeIf { it.isNotBlank() && !isStaleBeinUrl(it) }?.let {
                    candidates.add(it)
                  }
                  BEIN_NEWS_FALLBACK_CANDIDATES.forEach { candidates.add(it) }
                }
              }

              m3uMap[key]?.forEach { candidates.add(it) }
              byKey[key]?.backupStreamUrl?.takeIf { it.isNotBlank() && !isStaleBeinUrl(it) }?.let {
                candidates.add(it)
              }

              val verified = probeCandidateList(candidates.toList(), probeClient)
              if (verified != null) {
                AppLogger.log("News source sync verified $key -> $verified")
                key to verified
              } else {
                null
              }
            } catch (t: Throwable) {
              AppLogger.log("News source sync skipped $key: ${t.message}")
              null
            }
          }
        }.awaitAll().filterNotNull().toMap()
      }
    }

  fun isStaleBbcUrl(url: String): Boolean =
    url.contains("x=3/i=urn:bbc:pips:service:bbc_arabic_tv", ignoreCase = true) ||
      url.contains("b=5070016/main.m3u8", ignoreCase = true)

  fun isStaleBeinUrl(url: String): Boolean {
    val lower = url.lowercase(Locale.US)
    return lower.contains("aynaott.com/beinsports") ||
      lower.contains("amagi.tv") ||
      lower.contains("beinsports-live.kwikmotion.com")
  }

  private fun gatherBbcCandidates(client: OkHttpClient): List<String> {
    val found = LinkedHashSet<String>()
    val selectorEndpoints = LinkedHashSet<String>(BBC_MEDIASELECTOR_ENDPOINTS)

    val pageHtml =
      fetchTextUrl(
        url = BBC_ARABIC_LIVE_PAGE,
        client = client,
        referer = "https://www.bbc.com/",
      )
    if (!pageHtml.isNullOrBlank()) {
      val (directUrls, pageSelectors) = extractBbcPageHints(pageHtml)
      directUrls.forEach { found.add(it) }
      // Prioritize page-extracted selectors before static defaults
      val reordered = LinkedHashSet<String>(pageSelectors)
      reordered.addAll(selectorEndpoints)
      selectorEndpoints.clear()
      selectorEndpoints.addAll(reordered)
    }

    for (endpoint in selectorEndpoints.take(4)) {
      val json =
        fetchTextUrl(
          url = endpoint,
          client = client,
          referer = BBC_ARABIC_LIVE_PAGE,
        ) ?: continue
      val hlsUrls = extractHlsFromBbcMediaSelectorJson(json)
      hlsUrls.forEach { found.add(it) }
      if (hlsUrls.isNotEmpty()) break
    }

    return found.toList()
  }

  private fun gatherFrance24Candidates(client: OkHttpClient): List<String> {
    val found = LinkedHashSet<String>()
    for (pageUrl in listOf(FRANCE24_AR_LIVE_PAGE, FRANCE24_AR_LIVE_ALT)) {
      val html =
        fetchTextUrl(
          url = pageUrl,
          client = client,
          referer = "https://www.france24.com/",
        ) ?: continue

      val (directUrls, dailymotionIds) = extractFrance24PageHints(html)
      directUrls.forEach { found.add(it) }

      for (dmId in dailymotionIds.take(2)) {
        val metaJson =
          fetchTextUrl(
            url = "https://www.dailymotion.com/player/metadata/video/$dmId",
            client = client,
            referer = "https://www.dailymotion.com/",
          ) ?: continue
        extractDailymotionHlsFromMetadataJson(metaJson).forEach { found.add(it) }
      }

      if (found.isNotEmpty()) break
    }
    return found.toList()
  }

  internal fun extractYoutubeHlsUrlsFromHtml(html: String): List<String> {
    if (html.isBlank()) return emptyList()
    val unescaped = unescapeHtmlAndJson(html)
    val found = LinkedHashSet<String>()
    val ytHlsRegex = Regex(""""hlsManifestUrl"\s*:\s*"([^"]+)"""", RegexOption.IGNORE_CASE)
    ytHlsRegex.findAll(unescaped).forEach { match ->
      val url = cleanUrl(match.groupValues[1])
      if (url.startsWith("http")) found.add(url)
    }
    M3U8_REGEX.findAll(unescaped).forEach { match ->
      val url = cleanUrl(match.value)
      if (!url.contains("radio", ignoreCase = true) && !url.contains(".mp3", ignoreCase = true)) {
        found.add(url)
      }
    }
    return found.toList()
  }

  internal fun isBeinNewsBroadcastTitle(titleOrSnippet: String): Boolean {
    val lower = titleOrSnippet.lowercase(Locale.US)
    return titleOrSnippet.contains("الإخبارية") ||
      titleOrSnippet.contains("الاخبارية") ||
      lower.contains("bein sports news") ||
      lower.contains("bein news")
  }

  internal fun resolveYoutubeLiveFromQueries(
    channelUrls: List<String>,
    client: OkHttpClient,
    requiredKeywords: List<String> = emptyList(),
  ): List<String> {
    val found = LinkedHashSet<String>()
    for (url in channelUrls) {
      val ytHtml = fetchTextUrl(url = url, client = client, referer = "https://www.youtube.com/") ?: continue
      if (requiredKeywords.isNotEmpty()) {
        val canonicalLiveMatch =
          Regex("""<link[^>]+rel=["']canonical["'][^>]+href=["'][^"']*watch\?v=([a-zA-Z0-9_-]{11})["']""")
            .find(ytHtml)?.groupValues?.get(1)
        val pageTitle =
          Regex("""<title>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(ytHtml)?.groupValues?.get(1).orEmpty()
        if (canonicalLiveMatch != null && requiredKeywords.any { pageTitle.contains(it, ignoreCase = true) }) {
          extractYoutubeHlsUrlsFromHtml(ytHtml).forEach { found.add(it) }
          fetchYoutubeLiveHlsViaInnertube(canonicalLiveMatch, client)?.let { (hlsUrl, ua) ->
            urlSpecificUserAgent[hlsUrl.trim()] = ua
            found.add(hlsUrl)
          }
          if (found.isNotEmpty()) break
        }

        val matchingVidIds =
          Regex(""""videoId"\s*:\s*"([a-zA-Z0-9_-]{11})".{0,450}?"title"\s*:\s*\{.{0,120}?"text"\s*:\s*"([^"]{3,180})"""")
            .findAll(ytHtml)
            .filter { m ->
              val titleText = unescapeHtmlAndJson(m.groupValues[2])
              requiredKeywords.any { kw -> titleText.contains(kw, ignoreCase = true) }
            }
            .map { it.groupValues[1] }
            .distinct()
            .take(2)
            .toList()
        for (vidId in matchingVidIds) {
          fetchYoutubeLiveHlsViaInnertube(vidId, client)?.let { (hlsUrl, ua) ->
            urlSpecificUserAgent[hlsUrl.trim()] = ua
            found.add(hlsUrl)
          }
        }
        if (found.isNotEmpty()) break
      } else {
        extractYoutubeHlsUrlsFromHtml(ytHtml).forEach { found.add(it) }
        val vidIds =
          (Regex(""""videoId"\s*:\s*"([a-zA-Z0-9_-]{11})"""").findAll(ytHtml) +
            Regex("""watch\?v=([a-zA-Z0-9_-]{11})""").findAll(ytHtml))
            .mapNotNull { it.groupValues.getOrNull(1) }
            .distinct()
            .take(2)
            .toList()
        for (vidId in vidIds) {
          fetchYoutubeLiveHlsViaInnertube(vidId, client)?.let { (hlsUrl, ua) ->
            urlSpecificUserAgent[hlsUrl.trim()] = ua
            found.add(hlsUrl)
          }
        }
        if (found.isNotEmpty()) break
      }
    }
    return found.toList()
  }

  private fun gatherBeinNewsCandidates(client: OkHttpClient): List<String> {
    val found = LinkedHashSet<String>()
    val pageHtml =
      fetchTextUrl(
        url = BEIN_NEWS_LIVE_PAGE,
        client = client,
        referer = "https://www.beinsports.com/",
      )
    if (!pageHtml.isNullOrBlank()) {
      val unescaped = unescapeHtmlAndJson(pageHtml)
      M3U8_REGEX.findAll(unescaped).forEach { m ->
        val u = cleanUrl(m.value)
        if (!u.contains("radio", ignoreCase = true) && !isStaleBeinUrl(u)) found.add(u)
      }
      DAILYMOTION_ID_REGEX.findAll(unescaped).take(2).forEach { m ->
        val dmId = m.groupValues[1].trim()
        val metaJson =
          fetchTextUrl(
            url = "https://www.dailymotion.com/player/metadata/video/$dmId",
            client = client,
            referer = "https://www.dailymotion.com/",
          )
        if (!metaJson.isNullOrBlank()) {
          extractDailymotionHlsFromMetadataJson(metaJson).forEach { found.add(it) }
        }
      }
    }

    // Official beIN Sports YouTube live channel ONLY when title explicitly indicates News (الإخبارية)
    resolveYoutubeLiveFromQueries(
      channelUrls = listOf(BEIN_NEWS_YOUTUBE_SEARCH, BEIN_NEWS_YOUTUBE_LIVE),
      client = client,
      requiredKeywords = listOf("الإخبارية", "الاخبارية", "beIN SPORTS News", "beIN News"),
    ).forEach { found.add(it) }

    return found.toList()
  }

  private fun fetchYoutubeLiveHlsViaInnertube(videoId: String, client: OkHttpClient): Pair<String, String>? {
    data class YtClientSpec(
      val idNum: String,
      val version: String,
      val payload: String,
      val ua: String,
    )
    val clients =
      listOf(
        YtClientSpec(
          idNum = "5",
          version = "19.45.4",
          payload =
            """{"context":{"client":{"clientName":"IOS","clientVersion":"19.45.4","deviceMake":"Apple","deviceModel":"iPhone16,2","osName":"iPhone","osVersion":"18.1.0","hl":"ar","gl":"QA"}},"videoId":"$videoId"}""",
          ua = "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X)",
        ),
        YtClientSpec(
          idNum = "28",
          version = "1.60.19",
          payload =
            """{"context":{"client":{"clientName":"ANDROID_VR","clientVersion":"1.60.19","deviceMake":"Oculus","deviceModel":"Quest 3","osName":"Android","osVersion":"12L","androidSdkVersion":32,"hl":"ar","gl":"QA"}},"videoId":"$videoId"}""",
          ua = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; Quest 3)",
        ),
      )
    for (spec in clients) {
      val url =
        runCatching {
          val body = okhttp3.RequestBody.create(null, spec.payload.toByteArray(Charsets.UTF_8))
          val req =
            Request.Builder()
              .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
              .post(body)
              .header("User-Agent", spec.ua)
              .header("X-YouTube-Client-Name", spec.idNum)
              .header("X-YouTube-Client-Version", spec.version)
              .header("Content-Type", "application/json")
              .header("Origin", "https://www.youtube.com")
              .build()
          client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val text = resp.body?.string().orEmpty()
            extractYoutubeHlsUrlsFromHtml(text).firstOrNull()
          }
        }.getOrNull()
      if (!url.isNullOrBlank()) return url to spec.ua
    }
    return null
  }

  private fun fetchCommunityNewsM3uCached(
    client: OkHttpClient,
    forceRefresh: Boolean = false,
  ): Map<String, List<String>> {
    val now = System.currentTimeMillis()
    if (!forceRefresh && cachedCommunityM3u.isNotEmpty() && now - cachedCommunityM3uAtMs <= M3U_CACHE_TTL_MS) {
      return cachedCommunityM3u
    }
    val combined = mutableMapOf<String, LinkedHashSet<String>>()
    for (sourceUrl in listOf(IPTV_ORG_QA_M3U_URL, IPTV_ORG_SPORTS_M3U_URL, IPTV_ORG_ARA_M3U_URL, IPTV_ORG_NEWS_M3U_URL)) {
      val body = fetchTextUrl(sourceUrl, client, referer = "https://iptv-org.github.io/") ?: continue
      parseNewsUpdatesFromM3u(body).forEach { (key, urls) ->
        combined.getOrPut(key) { LinkedHashSet() }.addAll(urls)
      }
      if (KEY_BBC_ARABIC in combined && KEY_FRANCE24_AR in combined && KEY_BEIN_SPORTS_NEWS in combined) break
    }
    if (combined.isNotEmpty()) {
      cachedCommunityM3u = combined.mapValues { (_, set) -> set.toList() }
      cachedCommunityM3uAtMs = now
      AppLogger.log("News community M3U synced keys=${cachedCommunityM3u.keys}")
    }
    return cachedCommunityM3u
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
        if (!resp.isSuccessful) {
          AppLogger.log("News fetch HTTP ${resp.code} -> ${url.substringBefore("?")}")
          return null
        }
        resp.body?.string()
      }
    } catch (_: Throwable) {
      null
    }
  }

  private fun probeCandidateList(candidates: List<String>, client: OkHttpClient): String? {
    val deduped =
      candidates
        .map { it.trim() }
        .filter { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
        .distinct()

    for (candidate in deduped) {
      if (probeHlsManifest(candidate, client)) {
        return candidate
      }
    }
    return null
  }

  private fun probeHlsManifest(manifestUrl: String, client: OkHttpClient): Boolean {
    return try {
      val specificUa = urlSpecificUserAgent[manifestUrl.trim()].orEmpty().ifBlank { AppConstants.STREAM_USER_AGENT }
      val req =
        Request.Builder()
          .url(manifestUrl)
          .header("User-Agent", specificUa)
          .header("Accept", "application/vnd.apple.mpegurl, application/x-mpegurl, */*")
          .build()

      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) {
          AppLogger.log("News probe HTTP ${resp.code} -> ${manifestUrl.substringBefore("?")}")
          return false
        }
        val body = resp.body?.string().orEmpty()
        if (!FranceTntStreamResolver.isClearPlayableHlsManifest(body)) {
          return false
        }

        val firstVariantLine = extractFirstVariantUri(body)
        if (!firstVariantLine.isNullOrBlank()) {
          val resolvedChild = resp.request.url.resolve(firstVariantLine)?.toString()
          if (!resolvedChild.isNullOrBlank()) {
            val childReq =
              Request.Builder()
                .url(resolvedChild)
                .header("User-Agent", specificUa)
                .build()
            client.newCall(childReq).execute().use { childResp ->
              if (!childResp.isSuccessful) {
                AppLogger.log("News child probe HTTP ${childResp.code} -> ${resolvedChild.substringBefore("?")}")
                return false
              }
              val childBody = childResp.body?.string().orEmpty()
              return FranceTntStreamResolver.isClearPlayableHlsManifest(childBody) &&
                (childBody.contains("#EXTINF", ignoreCase = true) ||
                  childBody.contains("#EXT-X-TARGETDURATION", ignoreCase = true) ||
                  childBody.contains("#EXT-X-STREAM-INF", ignoreCase = true))
            }
          }
        }
        body.contains("#EXTINF", ignoreCase = true) ||
          body.contains("#EXT-X-TARGETDURATION", ignoreCase = true) ||
          body.contains("#EXT-X-STREAM-INF", ignoreCase = true)
      }
    } catch (t: Throwable) {
      AppLogger.log("News probe failed (${manifestUrl.substringBefore("?")}): ${t.message}")
      false
    }
  }

  private fun extractFirstVariantUri(masterPlaylist: String): String? {
    var expectUriNext = false
    for (raw in masterPlaylist.lines()) {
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
}
