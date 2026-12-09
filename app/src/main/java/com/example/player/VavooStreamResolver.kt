package com.example.player

import com.example.util.AppLogger
import java.net.Proxy
import java.text.Normalizer
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class VavooCatalogItem(
  val name: String,
  val url: String,
  val group: String = "",
  val country: String = "",
  val logo: String = "",
)

data class ResolvedVavooStream(
  val primaryUrl: String,
  val backupUrl: String = "",
  val customHeaders: Map<String, String> = emptyMap(),
)

/**
 * Dynamic resolver for Vavoo TV (MediaHubMX & Live2) French channels.
 * Fetches temporary MediaHubMX signatures (`ping`), loads the France channel catalog
 * with variant aggregation (`.b`, `.c`, `(6)`, `FHD`, `HD`, `SD`), and resolves live
 * stream URLs + required HTTP headers on demand without needing an external VPN/proxy.
 */
object VavooStreamResolver {
  const val VAVOO_SCHEME_PREFIX = "vavoo://fr/"

  private const val PING_URL = "https://www.vavoo.tv/api/app/ping"
  private val CATALOG_URLS =
    listOf(
      "https://vavoo.to/mediahubmx-catalog.json",
      "https://kool.to/mediahubmx-catalog.json",
    )
  private val RESOLVE_URLS =
    listOf(
      "https://vavoo.to/mediahubmx-resolve.json",
      "https://kool.to/mediahubmx-resolve.json",
    )
  private val LIVE2_INDEX_URLS =
    listOf(
      "https://vavoo.to/live2/index?output=json",
      "https://vavoo.to/live2/index",
      "https://kool.to/live2/index?output=json",
      "https://kool.to/live2/index",
    )

  private const val UA_PING = "okhttp/4.11.0"
  private const val UA_MEDIAHUB = "MediaHubMX/2"
  private const val UA_VAVOO = "VAVOO/2.6"
  private const val VAVOO_REFERER = "https://vavoo.to/"
  private const val VAVOO_ORIGIN = "https://vavoo.to"

  private const val SIG_TTL_MS = 20L * 60L * 1000L
  private const val CATALOG_TTL_MS = 30L * 60L * 1000L
  private const val RESOLVED_STREAM_TTL_MS = 8L * 60L * 1000L
  private const val MAX_CATALOG_PAGES = 15

  private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

  private val sigMutex = Mutex()
  private val catalogMutex = Mutex()

  private val deviceId: String = UUID.randomUUID().toString().replace("-", "").take(16)

  @Volatile private var cachedSig: String? = null
  @Volatile private var cachedSigAtMs: Long = 0L

  @Volatile private var cachedCatalogByKey: Map<String, List<VavooCatalogItem>> = emptyMap()
  @Volatile private var cachedCatalogAtMs: Long = 0L

  private data class CachedResolvedEntry(
    val stream: ResolvedVavooStream,
    val timestampMs: Long,
  )

  private val resolvedStreamCache = ConcurrentHashMap<String, CachedResolvedEntry>()

  fun isVavooUri(url: String?): Boolean =
    url?.trim()?.startsWith(VAVOO_SCHEME_PREFIX, ignoreCase = true) == true

  fun vavooUriFor(canonicalKey: String): String =
    "$VAVOO_SCHEME_PREFIX${canonicalKey.trim().lowercase(Locale.US)}"

  fun extractKeyFromVavooUri(url: String?): String? {
    val clean = url?.trim().orEmpty()
    if (!clean.startsWith(VAVOO_SCHEME_PREFIX, ignoreCase = true)) return null
    return clean
      .substring(VAVOO_SCHEME_PREFIX.length)
      .substringBefore('?')
      .substringBefore('#')
      .trim()
      .lowercase(Locale.US)
      .takeIf { it.isNotEmpty() }
  }

  fun isVavooHttpStreamUrl(url: String?): Boolean {
    val lower = url?.trim()?.lowercase(Locale.US).orEmpty()
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
    return lower.contains("vavoo.to/") ||
      lower.contains("vavoo.tv/") ||
      lower.contains("kool.to/") ||
      lower.contains("/live2/play") ||
      lower.contains("vavoo_auth=")
  }

  fun defaultStreamHeaders(url: String = "https://vavoo.to/live2/play"): Map<String, String> =
    defaultVavooHeadersForUrl(url, cachedSig)

  fun clearAllCache() {
    cachedSig = null
    cachedSigAtMs = 0L
    cachedCatalogByKey = emptyMap()
    cachedCatalogAtMs = 0L
    resolvedStreamCache.clear()
  }

  fun invalidateResolvedCache(key: String? = null) {
    if (key.isNullOrBlank()) {
      resolvedStreamCache.clear()
    } else {
      resolvedStreamCache.remove(key.trim().lowercase(Locale.US))
    }
  }

  private fun directHttpClient(baseClient: OkHttpClient): OkHttpClient =
    baseClient
      .newBuilder()
      .proxy(Proxy.NO_PROXY)
      .connectTimeout(5, TimeUnit.SECONDS)
      .readTimeout(8, TimeUnit.SECONDS)
      .followRedirects(true)
      .followSslRedirects(true)
      .build()

  suspend fun resolveByUriOrChannel(
    uriOrKey: String,
    client: OkHttpClient,
    forceRefresh: Boolean = false,
  ): ResolvedVavooStream? {
    val key = extractKeyFromVavooUri(uriOrKey) ?: uriOrKey.trim().lowercase(Locale.US)
    if (key.isBlank()) return null
    return resolveChannelStream(key, client, forceRefresh = forceRefresh)
  }

  suspend fun resolveChannelStream(
    canonicalKey: String,
    client: OkHttpClient,
    forceRefresh: Boolean = false,
  ): ResolvedVavooStream? =
    withContext(Dispatchers.IO) {
      val key = canonicalKey.trim().lowercase(Locale.US)
      if (key.isEmpty()) return@withContext null

      if (!forceRefresh) {
        val cached = resolvedStreamCache[key]
        if (cached != null && System.currentTimeMillis() - cached.timestampMs <= RESOLVED_STREAM_TTL_MS) {
          return@withContext cached.stream
        }
      } else {
        resolvedStreamCache.remove(key)
      }

      val directClient = directHttpClient(client)
      val variants = getCatalogVariantsForKey(key, directClient, forceRefresh = forceRefresh)
      if (variants.isEmpty()) {
        AppLogger.log("Vavoo: no France catalog match for key=$key")
        return@withContext null
      }

      var sig = getOrFetchSig(directClient, forceRefresh = forceRefresh)
      val resolvedCandidates = mutableListOf<ResolvedVavooStream>()

      for (item in variants.take(6)) {
        val resolved =
          resolveCatalogItem(
            item = item,
            client = directClient,
            sig = sig,
            retryOnAuthFailure = { freshSig ->
              sig = freshSig
            },
          ) ?: continue
        resolvedCandidates.add(resolved)
        if (resolvedCandidates.size >= 2 && probeResolvedStream(resolved, directClient)) {
          val backup =
            resolvedCandidates.firstOrNull { !it.primaryUrl.equals(resolved.primaryUrl, ignoreCase = true) }
              ?.primaryUrl
              ?: variants.getOrNull(1)?.let { vavooUriFor(key) }.orEmpty()
          val winner = resolved.copy(backupUrl = backup)
          resolvedStreamCache[key] = CachedResolvedEntry(winner, System.currentTimeMillis())
          AppLogger.log("Vavoo resolved & verified [$key] (${item.name}) -> ${winner.primaryUrl.substringBefore("?")}")
          return@withContext winner
        }
      }

      // If first verified candidate was found earlier or none responded within fast probe timeout, pick best resolved URL.
      val firstWorking =
        resolvedCandidates.firstOrNull { probeResolvedStream(it, directClient) }
          ?: resolvedCandidates.firstOrNull()
      if (firstWorking != null) {
        val backup =
          resolvedCandidates
            .firstOrNull { !it.primaryUrl.equals(firstWorking.primaryUrl, ignoreCase = true) }
            ?.primaryUrl
            .orEmpty()
        val winner = firstWorking.copy(backupUrl = backup)
        resolvedStreamCache[key] = CachedResolvedEntry(winner, System.currentTimeMillis())
        AppLogger.log("Vavoo resolved [$key] -> ${winner.primaryUrl.substringBefore("?")}")
        return@withContext winner
      }

      null
    }

  private suspend fun getOrFetchSig(
    client: OkHttpClient,
    forceRefresh: Boolean = false,
  ): String? =
    sigMutex.withLock {
      val now = System.currentTimeMillis()
      val existing = cachedSig
      if (!forceRefresh && !existing.isNullOrBlank() && now - cachedSigAtMs <= SIG_TTL_MS) {
        return@withLock existing
      }
      val fetched = fetchAddonSig(client)
      if (!fetched.isNullOrBlank()) {
        cachedSig = fetched
        cachedSigAtMs = now
      }
      cachedSig
    }

  private fun fetchAddonSig(client: OkHttpClient): String? {
    return try {
      val payload = buildPingPayload(deviceId)
      val req =
        Request.Builder()
          .url(PING_URL)
          .post(payload.toRequestBody(JSON_MEDIA_TYPE))
          .header("User-Agent", UA_PING)
          .header("Accept", "application/json")
          .build()
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) {
          AppLogger.log("Vavoo ping HTTP ${resp.code}")
          return null
        }
        val body = resp.body?.string().orEmpty()
        parseAddonSigFromPingJson(body)
      }
    } catch (t: Throwable) {
      AppLogger.logError("Vavoo.fetchAddonSig", t)
      null
    }
  }

  private suspend fun getCatalogVariantsForKey(
    key: String,
    client: OkHttpClient,
    forceRefresh: Boolean = false,
  ): List<VavooCatalogItem> {
    val map = getOrLoadFranceCatalog(client, forceRefresh = forceRefresh)
    return map[key].orEmpty()
  }

  private suspend fun getOrLoadFranceCatalog(
    client: OkHttpClient,
    forceRefresh: Boolean = false,
  ): Map<String, List<VavooCatalogItem>> =
    catalogMutex.withLock {
      val now = System.currentTimeMillis()
      if (!forceRefresh &&
        cachedCatalogByKey.isNotEmpty() &&
        now - cachedCatalogAtMs <= CATALOG_TTL_MS
      ) {
        return@withLock cachedCatalogByKey
      }

      var sig = getOrFetchSig(client, forceRefresh = forceRefresh)
      val collectedItems = mutableListOf<VavooCatalogItem>()

      // Try MediaHubMX catalog endpoints first
      for (catalogUrl in CATALOG_URLS) {
        val items =
          fetchMediaHubCatalog(
            catalogUrl = catalogUrl,
            client = client,
            sig = sig,
            onAuthRefresh = {
              sig = fetchAddonSig(client)?.also { fresh ->
                cachedSig = fresh
                cachedSigAtMs = System.currentTimeMillis()
              }
              sig
            },
          )
        if (items.isNotEmpty()) {
          collectedItems.addAll(items)
          break
        }
      }

      // Fallback or complement via live2/index if MediaHubMX returned empty
      if (collectedItems.isEmpty()) {
        for (live2Url in LIVE2_INDEX_URLS) {
          val items = fetchLive2Index(live2Url, client, sig)
          if (items.isNotEmpty()) {
            collectedItems.addAll(items)
            break
          }
        }
      }

      if (collectedItems.isNotEmpty()) {
        val grouped = indexFrenchCatalogItems(collectedItems)
        if (grouped.isNotEmpty()) {
          cachedCatalogByKey = grouped
          cachedCatalogAtMs = now
          AppLogger.log("Vavoo France catalog indexed: ${grouped.size} channels from ${collectedItems.size} items")
        }
      }
      cachedCatalogByKey
    }

  private fun fetchMediaHubCatalog(
    catalogUrl: String,
    client: OkHttpClient,
    sig: String?,
    onAuthRefresh: () -> String?,
  ): List<VavooCatalogItem> {
    var activeSig = sig
    val allItems = mutableListOf<VavooCatalogItem>()
    var cursor: String? = "0"
    val seenCursors = HashSet<String>()

    for (page in 0 until MAX_CATALOG_PAGES) {
      val bodyJson =
        JSONObject().apply {
          put("language", "fr")
          put("region", "FR")
          put("catalogId", "vto-iptv")
          put("id", "vto-iptv")
          put("adult", false)
          put("search", "")
          put("sort", "name")
          put("filter", JSONObject().apply { put("group", "France") })
          put("cursor", cursor?.toLongOrNull() ?: if (cursor == null || cursor == "0") JSONObject.NULL else cursor)
          put("clientVersion", "3.0.2")
        }

      val builder =
        Request.Builder()
          .url(catalogUrl)
          .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
          .header("User-Agent", UA_MEDIAHUB)
          .header("Accept", "application/json")
      if (!activeSig.isNullOrBlank()) {
        builder.header("mediahubmx-signature", activeSig!!)
      }

      var responseCode = 0
      var responseBody: String? = null
      try {
        client.newCall(builder.build()).execute().use { resp ->
          responseCode = resp.code
          if (resp.isSuccessful) {
            responseBody = resp.body?.string()
          }
        }
      } catch (t: Throwable) {
        AppLogger.log("Vavoo catalog fetch error ($catalogUrl): ${t.message}")
        break
      }

      if ((responseCode == 401 || responseCode == 403) && page == 0) {
        val refreshedSig = onAuthRefresh()
        if (!refreshedSig.isNullOrBlank() && refreshedSig != activeSig) {
          activeSig = refreshedSig
          val retryBuilder =
            Request.Builder()
              .url(catalogUrl)
              .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
              .header("User-Agent", UA_MEDIAHUB)
              .header("Accept", "application/json")
              .header("mediahubmx-signature", refreshedSig)
          try {
            client.newCall(retryBuilder.build()).execute().use { retryResp ->
              if (retryResp.isSuccessful) {
                responseBody = retryResp.body?.string()
              }
            }
          } catch (_: Throwable) {
          }
        }
      }

      val jsonText = responseBody ?: break
      val (pageItems, nextCursor) = parseCatalogItemsJson(jsonText)
      if (pageItems.isEmpty()) break
      allItems.addAll(pageItems)

      if (nextCursor.isNullOrBlank() || nextCursor == "null" || !seenCursors.add(nextCursor)) {
        break
      }
      cursor = nextCursor
    }

    return allItems
  }

  private fun fetchLive2Index(
    url: String,
    client: OkHttpClient,
    sig: String?,
  ): List<VavooCatalogItem> {
    return try {
      val builder =
        Request.Builder()
          .url(url)
          .get()
          .header("User-Agent", UA_VAVOO)
          .header("Accept", "application/json")
      if (!sig.isNullOrBlank()) {
        builder.header("mediahubmx-signature", sig)
      }
      client.newCall(builder.build()).execute().use { resp ->
        if (!resp.isSuccessful) return emptyList()
        val body = resp.body?.string().orEmpty()
        parseLive2IndexJson(body)
      }
    } catch (t: Throwable) {
      AppLogger.log("Vavoo live2 index error ($url): ${t.message}")
      emptyList()
    }
  }

  private suspend fun resolveCatalogItem(
    item: VavooCatalogItem,
    client: OkHttpClient,
    sig: String?,
    retryOnAuthFailure: (String?) -> Unit,
  ): ResolvedVavooStream? {
    var activeSig = sig
    val endpoints =
      if (item.url.contains("kool.to", ignoreCase = true)) {
        listOf(RESOLVE_URLS[1], RESOLVE_URLS[0])
      } else {
        RESOLVE_URLS
      }

    for (resolveEndpoint in endpoints) {
      val payload =
        JSONObject().apply {
          put("language", "fr")
          put("region", "FR")
          put("url", item.url)
          put("clientVersion", "3.0.2")
        }.toString()

      val attemptCall: (String?) -> Pair<Int, String?> = { signature ->
        val reqBuilder =
          Request.Builder()
            .url(resolveEndpoint)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .header("User-Agent", UA_MEDIAHUB)
            .header("Accept", "application/json")
        if (!signature.isNullOrBlank()) {
          reqBuilder.header("mediahubmx-signature", signature)
        }
        try {
          client.newCall(reqBuilder.build()).execute().use { resp ->
            resp.code to (if (resp.isSuccessful) resp.body?.string() else null)
          }
        } catch (_: Throwable) {
          0 to null
        }
      }

      var (code, body) = attemptCall(activeSig)
      if ((code == 401 || code == 403 || body.isNullOrBlank()) && code != 0) {
        val freshSig = getOrFetchSig(client, forceRefresh = true)
        if (!freshSig.isNullOrBlank() && freshSig != activeSig) {
          activeSig = freshSig
          retryOnAuthFailure(freshSig)
          val retry = attemptCall(activeSig)
          code = retry.first
          body = retry.second
        }
      }

      if (!body.isNullOrBlank()) {
        val parsed = parseResolveResponseJson(body, fallbackUrl = item.url)
        if (parsed != null) return parsed
      }
    }

    // If item itself is already a direct live2/play URL, allow direct play with VAVOO headers
    if (item.url.contains("/live2/play", ignoreCase = true)) {
      val headers = defaultVavooHeadersForUrl(item.url, activeSig)
      return ResolvedVavooStream(
        primaryUrl = item.url,
        customHeaders = headers,
      )
    }

    return null
  }

  private fun probeResolvedStream(
    resolved: ResolvedVavooStream,
    client: OkHttpClient,
  ): Boolean {
    return try {
      val url = resolved.primaryUrl.trim()
      if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
        return false
      }
      val headers = resolved.customHeaders
      val ua = headers["User-Agent"].orEmpty().ifBlank { UA_VAVOO }
      val reqBuilder =
        Request.Builder()
          .url(url)
          .get()
          .header("User-Agent", ua)
          .header("Range", "bytes=0-16383")
      headers.forEach { (k, v) ->
        if (!k.equals("User-Agent", ignoreCase = true) && k.isNotBlank() && v.isNotBlank()) {
          reqBuilder.header(k, v)
        }
      }
      client.newCall(reqBuilder.build()).execute().use { resp ->
        if (resp.code in 200..299 || resp.code == 206) {
          val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.US)
          if (contentType.contains("text/html")) return false
          val peek = resp.body?.source()?.let { source ->
            runCatching {
              source.request(512)
              source.buffer.clone().readUtf8(minOf(source.buffer.size, 512L))
            }.getOrNull()
          }.orEmpty()
          if (peek.contains("#EXTM3U", ignoreCase = true)) {
            return FranceTntStreamResolver.isClearPlayableHlsManifest(peek)
          }
          true
        } else {
          false
        }
      }
    } catch (_: Throwable) {
      false
    }
  }

  internal fun buildPingPayload(uniqueDeviceId: String = deviceId): String {
    val root =
      JSONObject().apply {
        put("token", JSONObject.NULL)
        put("reason", "app-blur")
        put("locale", "fr")
        put("theme", "dark")
        put(
          "metadata",
          JSONObject().apply {
            put(
              "device",
              JSONObject().apply {
                put("type", "Handset")
                put("brand", "google")
                put("model", "Pixel")
                put("name", "sdk")
                put("uniqueId", uniqueDeviceId)
              },
            )
            put(
              "os",
              JSONObject().apply {
                put("name", "android")
                put("version", "13")
                put("abis", JSONArray().apply { put("arm64-v8a") })
                put("host", "android")
              },
            )
            put(
              "app",
              JSONObject().apply {
                put("platform", "android")
                put("version", "3.1.21")
                put("buildId", "289515000")
                put("engine", "hbc85")
                put(
                  "signatures",
                  JSONArray().apply {
                    put("6e8a975e3cbf07d5de823a760d4c2547f86c1403105020adee5de67ac510999e")
                  },
                )
                put("installer", "com.android.vending")
              },
            )
            put(
              "version",
              JSONObject().apply {
                put("package", "tv.vavoo.app")
                put("binary", "3.1.21")
                put("js", "3.1.21")
              },
            )
          },
        )
        put("appFocusTime", 0)
        put("playerActive", false)
        put("playDuration", 0)
        put("devMode", false)
        put("hasAddon", true)
        put("castConnected", false)
        put("package", "tv.vavoo.app")
        put("version", "3.1.21")
        put("sdk", 33)
        put("id", uniqueDeviceId)
        put("language", "fr")
        put("root", false)
        put("apiLevel", 33)
      }
    return root.toString()
  }

  internal fun parseAddonSigFromPingJson(json: String): String? {
    if (json.isBlank()) return null
    return runCatching {
      val root = JSONObject(json)
      val direct =
        root.optString("addonSig", "")
          .ifBlank { root.optString("signature", "") }
          .ifBlank { root.optString("addonSignature", "") }
      if (direct.isNotBlank()) return@runCatching direct.trim()
      val dataObj = root.optJSONObject("data")
      dataObj
        ?.optString("addonSig", "")
        ?.ifBlank { dataObj.optString("signature", "") }
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
    }.getOrNull()
  }

  internal fun parseCatalogItemsJson(json: String): Pair<List<VavooCatalogItem>, String?> {
    if (json.isBlank()) return emptyList<VavooCatalogItem>() to null
    return runCatching {
      val root = JSONObject(json)
      val arr =
        root.optJSONArray("items")
          ?: root.optJSONArray("channels")
          ?: root.optJSONArray("features")
          ?: JSONArray()
      val items = buildList {
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          val name = obj.optString("name", "").ifBlank { obj.optString("title", "") }.trim()
          val url = obj.optString("url", "").trim()
          val group = obj.optString("group", "").trim()
          val country = obj.optString("country", "").trim()
          val logo = obj.optString("logo", "").ifBlank { obj.optString("poster", "") }.trim()
          if (name.isNotEmpty() && url.isNotEmpty()) {
            add(VavooCatalogItem(name = name, url = url, group = group, country = country, logo = logo))
          }
        }
      }
      val rawCursor = root.opt("nextCursor")
      val nextCursor =
        when (rawCursor) {
          null, JSONObject.NULL -> null
          else -> rawCursor.toString().trim().takeIf { it.isNotEmpty() && it != "null" }
        }
      items to nextCursor
    }.getOrDefault(emptyList<VavooCatalogItem>() to null)
  }

  internal fun parseLive2IndexJson(json: String): List<VavooCatalogItem> {
    if (json.isBlank()) return emptyList()
    return runCatching {
      val trimmed = json.trim()
      val arr =
        if (trimmed.startsWith("[")) {
          JSONArray(trimmed)
        } else {
          val root = JSONObject(trimmed)
          root.optJSONArray("items") ?: root.optJSONArray("channels") ?: JSONArray()
        }
      buildList {
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          val group = obj.optString("group", "").ifBlank { obj.optString("country", "") }.trim()
          val country = obj.optString("country", "").trim()
          val isFrench =
            group.equals("France", ignoreCase = true) ||
              group.equals("FR", ignoreCase = true) ||
              country.equals("France", ignoreCase = true) ||
              country.equals("FR", ignoreCase = true)
          if (!isFrench && group.isNotEmpty()) continue
          val name = obj.optString("name", "").trim()
          val url = obj.optString("url", "").trim()
          val logo = obj.optString("logo", "").trim()
          if (name.isNotEmpty() && url.isNotEmpty()) {
            add(VavooCatalogItem(name = name, url = url, group = group, country = country, logo = logo))
          }
        }
      }
    }.getOrDefault(emptyList())
  }

  internal fun parseResolveResponseJson(
    json: String,
    fallbackUrl: String = "",
  ): ResolvedVavooStream? {
    if (json.isBlank()) return null
    return runCatching {
      val trimmed = json.trim()
      val candidates = mutableListOf<Pair<String, Map<String, String>>>()

      fun extractFromObj(obj: JSONObject?) {
        if (obj == null) return
        val streamUrl = obj.optString("url", "").trim()
        if (streamUrl.startsWith("http://", ignoreCase = true) ||
          streamUrl.startsWith("https://", ignoreCase = true)
        ) {
          val hdrMap = LinkedHashMap<String, String>()
          val hdrObj = obj.optJSONObject("headers")
          hdrObj?.keys()?.forEach { key ->
            val v = hdrObj.optString(key, "").trim()
            if (key.isNotBlank() && v.isNotBlank()) {
              hdrMap[canonicalHeaderName(key)] = v
            }
          }
          if (hdrMap.none { it.key.equals("User-Agent", ignoreCase = true) } &&
            isVavooHttpStreamUrl(streamUrl)
          ) {
            hdrMap["User-Agent"] = UA_VAVOO
          }
          if (hdrMap.none { it.key.equals("Referer", ignoreCase = true) } &&
            isVavooHttpStreamUrl(streamUrl)
          ) {
            hdrMap["Referer"] = VAVOO_REFERER
            hdrMap["Origin"] = VAVOO_ORIGIN
          }
          candidates.add(streamUrl to hdrMap)
        }
        val nested = obj.optJSONArray("streams")
        if (nested != null) {
          for (i in 0 until nested.length()) {
            extractFromObj(nested.optJSONObject(i))
          }
        }
      }

      if (trimmed.startsWith("[")) {
        val arr = JSONArray(trimmed)
        for (i in 0 until arr.length()) {
          extractFromObj(arr.optJSONObject(i))
        }
      } else {
        extractFromObj(JSONObject(trimmed))
      }

      val first = candidates.firstOrNull()
      if (first != null) {
        val backup = candidates.getOrNull(1)?.first.orEmpty()
        ResolvedVavooStream(
          primaryUrl = first.first,
          backupUrl = backup,
          customHeaders = first.second,
        )
      } else if (fallbackUrl.startsWith("http", ignoreCase = true) &&
        fallbackUrl.contains("/live2/play", ignoreCase = true)
      ) {
        ResolvedVavooStream(
          primaryUrl = fallbackUrl,
          customHeaders = defaultVavooHeadersForUrl(fallbackUrl, null),
        )
      } else {
        null
      }
    }.getOrNull()
  }

  private fun defaultVavooHeadersForUrl(
    url: String,
    sig: String?,
  ): Map<String, String> =
    buildMap {
      put("User-Agent", UA_VAVOO)
      if (isVavooHttpStreamUrl(url)) {
        put("Referer", VAVOO_REFERER)
        put("Origin", VAVOO_ORIGIN)
      }
      if (!sig.isNullOrBlank()) {
        put("mediahubmx-signature", sig)
      }
    }

  private fun canonicalHeaderName(raw: String): String =
    when (raw.trim().lowercase(Locale.US)) {
      "user-agent" -> "User-Agent"
      "referer", "referrer" -> "Referer"
      "origin" -> "Origin"
      "cookie" -> "Cookie"
      "authorization" -> "Authorization"
      else -> raw.trim()
    }

  internal fun indexFrenchCatalogItems(items: List<VavooCatalogItem>): Map<String, List<VavooCatalogItem>> {
    val grouped = LinkedHashMap<String, MutableList<VavooCatalogItem>>()
    for (item in items) {
      val groupClean = item.group.trim()
      val countryClean = item.country.trim()
      if (groupClean.isNotEmpty() &&
        !groupClean.equals("France", ignoreCase = true) &&
        !groupClean.equals("FR", ignoreCase = true) &&
        !countryClean.equals("France", ignoreCase = true) &&
        !countryClean.equals("FR", ignoreCase = true)
      ) {
        continue
      }
      val keys = matchCanonicalKeys(item.name)
      for (k in keys) {
        grouped.getOrPut(k) { mutableListOf() }.add(item)
      }
    }
    return grouped.mapValues { (_, list) ->
      list
        .distinctBy { it.url.trim() }
        .sortedByDescending { rankVariantName(it.name) }
    }
  }

  internal fun normalizeChannelTitle(raw: String): String {
    val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
    val ascii = Regex("""\p{Mn}+""").replace(decomposed, "")
    var s = ascii.lowercase(Locale.US)
    s = s.replace("c+", "canal plus ")
    s = s.replace("+", " plus ")
    s = s.replace("&", " and ")
    // Remove bracketed tags like [FR], (FR), (6), (1)
    s = s.replace(Regex("""\[[^\]]*]"""), " ")
    s = s.replace(Regex("""\([^)]*\)"""), " ")
    // Remove mirror suffix markers like .b, .c, _b, _c
    s = s.replace(Regex("""(?:^|\s|\.)(?:b|c)(?=\s|$)"""), " ")
    // Normalize apostrophes / hyphens / underscores / dots
    s = s.replace("'", " ")
    s = s.replace("’", " ")
    s = s.replace(Regex("""[^a-z0-9\s]"""), " ")
    // Remove quality / technical markers
    s =
      s.replace(
        Regex("""\b(?:uhd|fhd|hd|sd|4k|1080p?|720p?|hevc|h265|h264|raw|vip|live|backup|alt|fr|france|french|francais|tv|chaine)\b"""),
        " ",
      )
    return s.replace(Regex("""\s+"""), " ").trim()
  }

  internal fun rankVariantName(rawName: String): Int {
    val upper = rawName.uppercase(Locale.US)
    var score = 100
    when {
      upper.contains("UHD") || upper.contains("4K") -> score += 40
      upper.contains("FHD") || upper.contains("1080") -> score += 30
      upper.contains("HD") || upper.contains("720") -> score += 20
      upper.contains("SD") -> score += 5
      else -> score += 15
    }
    if (upper.contains(" .B") || upper.endsWith(".B")) score -= 20
    if (upper.contains(" .C") || upper.endsWith(".C")) score -= 30
    if (Regex("""\(\d+\)""").containsMatchIn(upper)) score -= 15
    if (upper.contains("BACKUP") || upper.contains("ALT")) score -= 25
    if (upper.contains("HEVC") || upper.contains("H265")) score -= 2
    if (upper.contains("FR") || upper.contains("[FR]")) score += 5
    return score
  }

  internal fun matchCanonicalKeys(rawName: String): Set<String> {
    val decomposed = Normalizer.normalize(rawName, Normalizer.Form.NFD)
    val lowerAscii =
      Regex("""\p{Mn}+""")
        .replace(decomposed, "")
        .lowercase(Locale.US)
        .replace("'", "")
        .replace("’", "")
        .replace("+", " plus ")
        .replace(Regex("""\[[^\]]*]"""), " ")
        .replace(Regex("""\([^)]*\)"""), " ")
        .replace(Regex("""\s\.[bc](?=\s|$)"""), " ")
        .replace(Regex("""[^a-z0-9\s]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()

    val cleanTokens =
      lowerAscii
        .replace(
          Regex("""\b(?:uhd|fhd|hd|sd|4k|1080p?|720p?|hevc|h265|h264|raw|vip|backup|alt|fr)\b"""),
          " ",
        )
        .replace(Regex("""\s+"""), " ")
        .trim()

    if (cleanTokens.isEmpty()) return emptySet()

    // Canal+ Live 1..12 via safe regex match so Live 10/11/12 never collide with Live 1
    Regex("""^canal plus live\s*(\d{1,2})\b""").find(cleanTokens)?.let { match ->
      val liveNum = match.groupValues[1].toIntOrNull()
      val key =
        when (liveNum) {
          1 -> FranceTntStreamResolver.KEY_CANALPLUS_LIVE1
          2 -> FranceTntStreamResolver.KEY_CANALPLUS_LIVE2
          3 -> FranceTntStreamResolver.KEY_CANALPLUS_LIVE3
          4 -> FranceTntStreamResolver.KEY_CANALPLUS_LIVE4
          5 -> FranceTntStreamResolver.KEY_CANALPLUS_LIVE5
          6 -> FranceTntStreamResolver.KEY_CANALPLUS_LIVE6
          7 -> FranceTntStreamResolver.KEY_CANALPLUS_LIVE7
          8 -> FranceTntStreamResolver.KEY_CANALPLUS_LIVE8
          9 -> FranceTntStreamResolver.KEY_CANALPLUS_LIVE9
          10 -> FranceTntStreamResolver.KEY_CANALPLUS_LIVE10
          11 -> FranceTntStreamResolver.KEY_CANALPLUS_LIVE11
          12 -> FranceTntStreamResolver.KEY_CANALPLUS_LIVE12
          else -> null
        }
      if (key != null) return setOf(key)
    }

    // Check specific multi-word & Canal+ channels before shorter base channels
    return when {
      // Canal+ Sports (360 before Sport!)
      cleanTokens == "canal plus sport 360" || cleanTokens == "canal plus sport360" || cleanTokens == "canal sport 360" ->
        setOf(FranceTntStreamResolver.KEY_CANALPLUS_SPORT360)
      cleanTokens == "canal plus sport" || cleanTokens == "canal sport" ->
        setOf(FranceTntStreamResolver.KEY_CANALPLUS_SPORT)
      cleanTokens == "canal plus foot" || cleanTokens == "canal foot" ->
        setOf(FranceTntStreamResolver.KEY_CANALPLUS_FOOT)
      cleanTokens.startsWith("canal plus cinema") || cleanTokens == "canal cinema" ->
        setOf(FranceTntStreamResolver.KEY_CANALPLUS_CINEMA)
      cleanTokens.startsWith("canal plus serie") || cleanTokens == "canal series" ->
        setOf(FranceTntStreamResolver.KEY_CANALPLUS_SERIES)
      cleanTokens.startsWith("canal plus family") || cleanTokens.startsWith("canal plus kids") || cleanTokens == "canal family" ->
        setOf(FranceTntStreamResolver.KEY_CANALPLUS_FAMILY)
      cleanTokens.startsWith("canal plus doc") || cleanTokens == "canal docs" ->
        setOf(FranceTntStreamResolver.KEY_CANALPLUS_DOCS)
      cleanTokens.startsWith("canal plus box office") || cleanTokens == "canal box office" ->
        setOf(FranceTntStreamResolver.KEY_CANALPLUS_BOXOFFICE)
      cleanTokens.startsWith("canal plus grand ecran") || cleanTokens == "canal grand ecran" ->
        setOf(FranceTntStreamResolver.KEY_CANALPLUS_GRAND_ECRAN)
      cleanTokens == "canal plus" || cleanTokens == "canal" ->
        setOf(FranceTntStreamResolver.KEY_CANALPLUS)
      cleanTokens == "ocs" || cleanTokens == "ocs max" || cleanTokens == "cine plus ocs" ->
        setOf(FranceTntStreamResolver.KEY_OCS)

      // French Sports
      cleanTokens.startsWith("infosport") ->
        setOf(FranceTntStreamResolver.KEY_INFOSPORT)
      cleanTokens == "lequipe" || cleanTokens == "l equipe" || cleanTokens == "la chaine lequipe" || cleanTokens == "lequipe 21" || cleanTokens == "lequipe tv" ->
        setOf(FranceTntStreamResolver.KEY_LEQUIPE)
      cleanTokens == "eurosport 1" || cleanTokens == "eurosport1" || cleanTokens == "eurosport 1 france" ->
        setOf(FranceTntStreamResolver.KEY_EUROSPORT1)
      cleanTokens == "eurosport 2" || cleanTokens == "eurosport2" || cleanTokens == "eurosport 2 france" ->
        setOf(FranceTntStreamResolver.KEY_EUROSPORT2)
      cleanTokens == "bein sports 1" || cleanTokens == "bein sport 1" || cleanTokens == "bein sports1" || cleanTokens == "bein sport1" ->
        setOf(FranceTntStreamResolver.KEY_BEIN_SPORTS1)
      cleanTokens == "bein sports 2" || cleanTokens == "bein sport 2" || cleanTokens == "bein sports2" || cleanTokens == "bein sport2" ->
        setOf(FranceTntStreamResolver.KEY_BEIN_SPORTS2)
      cleanTokens == "bein sports 3" || cleanTokens == "bein sport 3" || cleanTokens == "bein sports3" || cleanTokens == "bein sport3" ->
        setOf(FranceTntStreamResolver.KEY_BEIN_SPORTS3)
      cleanTokens == "rmc sport 1" || cleanTokens == "rmc sport1" ->
        setOf(FranceTntStreamResolver.KEY_RMC_SPORT1)
      cleanTokens == "rmc sport 2" || cleanTokens == "rmc sport2" ->
        setOf(FranceTntStreamResolver.KEY_RMC_SPORT2)
      cleanTokens == "automoto" || cleanTokens == "automoto la chaine" ->
        setOf(FranceTntStreamResolver.KEY_AUTOMOTO)
      cleanTokens == "equidia" ->
        setOf(FranceTntStreamResolver.KEY_EQUIDIA)

      // TF1 group (TF1 Series Films before TF1!)
      cleanTokens.startsWith("tf1 series") || cleanTokens == "hd1" ->
        setOf(FranceTntStreamResolver.KEY_TF1_SERIES_FILMS)
      cleanTokens == "tf1" || cleanTokens == "tf 1" ->
        setOf(FranceTntStreamResolver.KEY_TF1)
      cleanTokens == "tmc" ->
        setOf(FranceTntStreamResolver.KEY_TMC)
      cleanTokens == "tfx" || cleanTokens == "nt1" ->
        setOf(FranceTntStreamResolver.KEY_TFX)
      cleanTokens == "lci" ->
        setOf(FranceTntStreamResolver.KEY_LCI)

      // France 24 before France 2/France TV!
      cleanTokens.startsWith("france 24") || cleanTokens.startsWith("france24") ->
        if (cleanTokens.contains("arabic") || cleanTokens.contains("english") || cleanTokens.contains("espanol")) {
          emptySet()
        } else {
          setOf(FranceTntStreamResolver.KEY_FRANCE24_FR)
        }
      cleanTokens == "france 2" || cleanTokens == "france2" ->
        setOf(FranceTntStreamResolver.KEY_FRANCE2)
      cleanTokens == "france 3" || cleanTokens == "france3" || cleanTokens == "france 3 national" ->
        setOf(FranceTntStreamResolver.KEY_FRANCE3)
      cleanTokens == "france 4" || cleanTokens == "france4" ->
        setOf(FranceTntStreamResolver.KEY_FRANCE4)
      cleanTokens == "france 5" || cleanTokens == "france5" ->
        setOf(FranceTntStreamResolver.KEY_FRANCE5)
      cleanTokens == "franceinfo" || cleanTokens == "france info" ->
        setOf(FranceTntStreamResolver.KEY_FRANCEINFO)

      // M6 group (M6 Music before M6!)
      cleanTokens == "m6 music" || cleanTokens == "m6 music hits" ->
        setOf(FranceTntStreamResolver.KEY_M6_MUSIC)
      cleanTokens == "m6" || cleanTokens == "m 6" ->
        setOf(FranceTntStreamResolver.KEY_M6)
      cleanTokens == "w9" || cleanTokens == "w 9" ->
        setOf(FranceTntStreamResolver.KEY_W9)
      cleanTokens == "6ter" || cleanTokens == "6 ter" ->
        setOf(FranceTntStreamResolver.KEY_6TER)
      cleanTokens == "gulli" ->
        setOf(FranceTntStreamResolver.KEY_GULLI)
      cleanTokens == "paris premiere" ->
        setOf(FranceTntStreamResolver.KEY_PARIS_PREMIERE)
      cleanTokens == "teva" ->
        setOf(FranceTntStreamResolver.KEY_TEVA)

      // RMC / Canal TNT / Culture / News
      cleanTokens == "rmc story" || cleanTokens == "numero 23" ->
        setOf(FranceTntStreamResolver.KEY_RMC_STORY)
      cleanTokens == "rmc decouverte" ->
        setOf(FranceTntStreamResolver.KEY_RMC_DECOUVERTE)
      cleanTokens == "cstar" || cleanTokens == "c star" || cleanTokens == "d17" ->
        setOf(FranceTntStreamResolver.KEY_CSTAR)
      cleanTokens == "cnews" || cleanTokens == "c news" || cleanTokens == "i tele" || cleanTokens == "itele" ->
        setOf(FranceTntStreamResolver.KEY_CNEWS)
      cleanTokens == "bfm business" || cleanTokens == "bfmbusiness" ->
        setOf(FranceTntStreamResolver.KEY_BFM_BUSINESS)
      cleanTokens == "bfmtv" || cleanTokens == "bfm tv" ->
        setOf(FranceTntStreamResolver.KEY_BFMTV)
      cleanTokens == "euronews" || cleanTokens == "euronews francais" || cleanTokens == "euronews french" ->
        setOf(FranceTntStreamResolver.KEY_EURONEWS_FR)
      cleanTokens == "arte" || cleanTokens == "arte francais" ->
        setOf(FranceTntStreamResolver.KEY_ARTE_FR)
      cleanTokens == "tv5monde info" || cleanTokens == "tv5 monde info" ->
        setOf(FranceTntStreamResolver.KEY_TV5_INFO)
      cleanTokens == "tv5monde" || cleanTokens == "tv5 monde" || cleanTokens == "tv5monde fbs" || cleanTokens == "tv5 monde fbs" || cleanTokens == "tv5monde europe" ->
        setOf(FranceTntStreamResolver.KEY_TV5_FBS)
      cleanTokens == "cherie 25" || cleanTokens == "cherie25" ->
        setOf(FranceTntStreamResolver.KEY_CHERIE25)
      cleanTokens == "rtl9" || cleanTokens == "rtl 9" ->
        setOf(FranceTntStreamResolver.KEY_RTL9)

      // Enfants
      cleanTokens == "disney channel" || cleanTokens == "disney" ->
        setOf(FranceTntStreamResolver.KEY_DISNEY_CHANNEL)
      cleanTokens == "cartoon network" ->
        setOf(FranceTntStreamResolver.KEY_CARTOON_NETWORK)
      cleanTokens == "boomerang" ->
        setOf(FranceTntStreamResolver.KEY_BOOMERANG)
      cleanTokens == "nickelodeon" || cleanTokens == "nick" ->
        setOf(FranceTntStreamResolver.KEY_NICKELODEON)
      cleanTokens == "tiji" ->
        setOf(FranceTntStreamResolver.KEY_TIJI)
      cleanTokens == "canal j" ->
        setOf(FranceTntStreamResolver.KEY_CANAL_J)
      cleanTokens == "teletoon plus" || cleanTokens == "teletoon" ->
        setOf(FranceTntStreamResolver.KEY_TELETOON_PLUS)
      cleanTokens == "piwi plus" || cleanTokens == "piwi" ->
        setOf(FranceTntStreamResolver.KEY_PIWI_PLUS)
      cleanTokens == "mangas" || cleanTokens == "manga" ->
        setOf(FranceTntStreamResolver.KEY_MANGAS)

      // Musique
      cleanTokens == "mcm" || cleanTokens == "mcm top" ->
        setOf(FranceTntStreamResolver.KEY_MCM)
      cleanTokens == "nrj hits" || cleanTokens == "nrj hit" ->
        setOf(FranceTntStreamResolver.KEY_NRJ_HITS)
      cleanTokens == "rfm tv" || cleanTokens == "rfm" ->
        setOf(FranceTntStreamResolver.KEY_RFM_TV)
      cleanTokens == "trace urban" ->
        setOf(FranceTntStreamResolver.KEY_TRACE_URBAN)
      cleanTokens == "mtv hits" || cleanTokens == "mtv" ->
        setOf(FranceTntStreamResolver.KEY_MTV_HITS)
      cleanTokens == "mezzo" ->
        setOf(FranceTntStreamResolver.KEY_MEZZO)
      cleanTokens == "melody" || cleanTokens == "melody tv" ->
        setOf(FranceTntStreamResolver.KEY_MELODY)

      // Documentaires (specific sub-channels before general!)
      cleanTokens.startsWith("planete plus crime") || cleanTokens == "planete crime" ->
        setOf(FranceTntStreamResolver.KEY_PLANETE_CRIME)
      cleanTokens.startsWith("planete plus aventure") || cleanTokens == "planete aventure" || cleanTokens == "planete ae" ->
        setOf(FranceTntStreamResolver.KEY_PLANETE_AVENTURE)
      cleanTokens == "planete plus" || cleanTokens == "planete" ->
        setOf(FranceTntStreamResolver.KEY_PLANETE_PLUS)
      cleanTokens.contains("nat geo wild") || cleanTokens.contains("national geographic wild") ->
        setOf(FranceTntStreamResolver.KEY_NAT_GEO_WILD)
      cleanTokens == "national geographic" || cleanTokens == "nat geo" ->
        setOf(FranceTntStreamResolver.KEY_NAT_GEO)
      cleanTokens == "discovery science" ->
        setOf(FranceTntStreamResolver.KEY_DISCOVERY_SCIENCE)
      cleanTokens == "discovery" || cleanTokens == "discovery channel" ->
        setOf(FranceTntStreamResolver.KEY_DISCOVERY)
      cleanTokens == "ushuaia tv" || cleanTokens == "ushuaia" ->
        setOf(FranceTntStreamResolver.KEY_USHUAIA_TV)
      cleanTokens == "toute lhistoire" || cleanTokens == "toute l histoire" ->
        setOf(FranceTntStreamResolver.KEY_TOUTE_LHISTOIRE)
      cleanTokens == "histoire tv" || cleanTokens == "histoire" ->
        setOf(FranceTntStreamResolver.KEY_HISTOIRE_TV)
      cleanTokens == "seasons" ->
        setOf(FranceTntStreamResolver.KEY_SEASONS)
      cleanTokens == "animaux" ->
        setOf(FranceTntStreamResolver.KEY_ANIMAUX)

      else -> emptySet()
    }
  }
}
