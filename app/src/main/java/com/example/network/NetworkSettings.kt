package com.example.network

import com.example.data.PlaylistRepository
import com.example.model.Channel
import com.example.ui.CategoryKeys
import com.example.util.AppLogger
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.net.URLEncoder
import java.util.Locale

enum class DohProvider(
  val key: String,
  val dohEndpointUrl: String,
  val bootstrapHost: String,
  val bootstrapIps: List<String>,
) {
  SYSTEM(
    key = "system",
    dohEndpointUrl = "",
    bootstrapHost = "",
    bootstrapIps = emptyList(),
  ),
  DNS_SB(
    key = "dns_sb",
    dohEndpointUrl = "https://doh.dns.sb/dns-query",
    bootstrapHost = "doh.dns.sb",
    bootstrapIps = listOf("185.222.222.222", "45.11.45.11"),
  ),
  CLOUDFLARE(
    key = "cloudflare",
    dohEndpointUrl = "https://cloudflare-dns.com/dns-query",
    bootstrapHost = "cloudflare-dns.com",
    bootstrapIps = listOf("1.1.1.1", "1.0.0.1"),
  ),
  GOOGLE(
    key = "google",
    dohEndpointUrl = "https://dns.google/dns-query",
    bootstrapHost = "dns.google",
    bootstrapIps = listOf("8.8.8.8", "8.8.4.4"),
  ),
  QUAD9(
    key = "quad9",
    dohEndpointUrl = "https://dns.quad9.net/dns-query",
    bootstrapHost = "dns.quad9.net",
    bootstrapIps = listOf("9.9.9.9", "149.112.112.112"),
  );

  companion object {
    fun fromKey(raw: String?): DohProvider =
      entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: SYSTEM
  }
}

enum class NetworkProxyMode(
  val key: String,
  val defaultPort: Int,
) {
  NONE("none", 8080),
  HTTP("http", 8080),
  SOCKS("socks", 1080);

  fun toJavaProxyType(): Proxy.Type =
    when (this) {
      NONE -> Proxy.Type.DIRECT
      HTTP -> Proxy.Type.HTTP
      SOCKS -> Proxy.Type.SOCKS
    }

  companion object {
    fun fromKey(raw: String?): NetworkProxyMode =
      entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: NONE
  }
}

enum class FranceTntSourcePriority(
  val key: String,
) {
  NONE("none"),
  AUTO("auto"),
  PARATV_FIRST("paratv_first"),
  REDGE_FIRST("redge_first"),
  OFFICIAL_FIRST("official_first"),
  VAVOO_FIRST("vavoo_first"),
  OTHER_FIRST("other_first");

  companion object {
    fun fromKey(raw: String?): FranceTntSourcePriority =
      entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: AUTO
  }
}

enum class ChannelSourceOverride(
  val key: String,
) {
  OFF("off"),
  AUTO("auto"),
  PARATV("paratv"),
  REDGE("redge"),
  OFFICIAL("official"),
  VAVOO("vavoo");

  companion object {
    fun fromKey(raw: String?): ChannelSourceOverride =
      entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: OFF
  }
}

data class NetworkPreferences(
  val dohProvider: DohProvider = DohProvider.SYSTEM,
  val hlsProxyUrl: String = "",
  val proxyFranceTntOnly: Boolean = true,
  val networkProxyMode: NetworkProxyMode = NetworkProxyMode.NONE,
  val networkProxyHost: String = "",
  val networkProxyPort: Int = 8080,
  val franceTntSourcePriority: FranceTntSourcePriority = FranceTntSourcePriority.AUTO,
  val rememberWorkingFranceStreams: Boolean = true,
  val franceChannelSourceOverrides: Map<String, ChannelSourceOverride> = emptyMap(),
) {
  val hasActiveLocalProxy: Boolean
    get() =
      networkProxyMode != NetworkProxyMode.NONE &&
        networkProxyHost.isNotBlank() &&
        networkProxyPort in 1..65535

  val hasAnyActiveProxy: Boolean
    get() = hasActiveLocalProxy || (hlsProxyUrl.isNotBlank() && NetworkRuntimeConfig.isValidProxyTemplate(hlsProxyUrl))

  fun overrideForChannel(channelKey: String?): ChannelSourceOverride =
    if (channelKey.isNullOrBlank()) ChannelSourceOverride.OFF
    else franceChannelSourceOverrides[channelKey] ?: ChannelSourceOverride.OFF
}

object NetworkRuntimeConfig {
  @Volatile
  private var currentPrefs: NetworkPreferences = NetworkPreferences()

  @Volatile
  private var activePlaybackIsFranceTnt: Boolean = false

  @Volatile
  private var activePlaybackIsVavoo: Boolean = false

  fun get(): NetworkPreferences = currentPrefs

  fun isActivePlaybackFranceTnt(): Boolean = activePlaybackIsFranceTnt

  fun isActivePlaybackVavoo(): Boolean = activePlaybackIsVavoo

  fun setActivePlaybackFranceTnt(isFranceTnt: Boolean) {
    activePlaybackIsFranceTnt = isFranceTnt
    if (!isFranceTnt) {
      activePlaybackIsVavoo = false
    }
  }

  fun setActivePlaybackVavoo(isVavoo: Boolean) {
    activePlaybackIsVavoo = isVavoo
  }

  fun setActivePlaybackChannel(channel: Channel?) {
    activePlaybackIsFranceTnt = isFranceTntChannel(channel)
    activePlaybackIsVavoo = com.example.player.VavooStreamResolver.isVavooUri(channel?.streamUrl)
  }

  fun isFranceTntChannel(channel: Channel?): Boolean {
    if (channel == null) return false
    val idLower = channel.id.lowercase(Locale.US)
    val epgLower = channel.epgId.lowercase(Locale.US)
    if (idLower == "fr_bfmbusiness" || epgLower == "bfmbusiness.fr") {
      return false
    }
    val normCategory = CategoryKeys.normalize(channel.category)
    if (normCategory.equals(PlaylistRepository.CATEGORY_FRANCE_TNT, ignoreCase = true)) {
      return true
    }
    if (channel.country.equals("FR", ignoreCase = true)) {
      if (!idLower.contains("france24_ar") && !epgLower.contains("france24arabic")) {
        return true
      }
    }
    return false
  }

  fun update(prefs: NetworkPreferences) {
    val sanitizedHlsProxy = prefs.hlsProxyUrl.trim()
    val sanitizedHost = sanitizeHost(prefs.networkProxyHost)
    val sanitizedPort =
      if (prefs.networkProxyPort in 1..65535) prefs.networkProxyPort
      else prefs.networkProxyMode.defaultPort
    currentPrefs =
      prefs.copy(
        hlsProxyUrl = sanitizedHlsProxy,
        networkProxyHost = sanitizedHost,
        networkProxyPort = sanitizedPort,
      )
  }

  private val FRANCE_TNT_PROXY_HOSTS =
    listOf(
      "france24.com",
      "arte.tv",
      "ftven.fr",
      "francetv.fr",
      "francetvinfo.fr",
      "france.tv",
      "tv5monde.com",
      "bfmtv.com",
      "sfr.net",
      "cnews.fr",
      "canalplus-cdn.net",
      "dailymotion.com",
      "dmxleo.com",
      "dmcdn.net",
      "dm-event.net",
      "euronews.com",
      "alteox.app",
      "lequipe.fr",
      "tf1.fr",
      "tf1info.fr",
      "tf1plus.fr",
      "lci.fr",
      "6play.fr",
      "m6.fr",
      "m6web.fr",
      "m6plus.fr",
      "bedrock.tech",
      "gulli.fr",
      "rmcbfmplay.com",
      "rmcstory.fr",
      "rmcdecouverte.com",
      "cstar.fr",
      "mycanal.fr",
    )

  private val NON_PROXIED_HOSTS =
    listOf(
      "wikimedia.org",
      "wikipedia.org",
      "snrt.ma",
      "telerama.fr",
      "lefigaro.fr",
      "vavoo.tv",
      "vavoo.to",
      "kool.to",
      "doh.dns.sb",
      "cloudflare-dns.com",
      "dns.google",
      "dns.quad9.net",
      "raw.githubusercontent.com",
      "gist.githubusercontent.com",
      "objects.githubusercontent.com",
      "release-assets.githubusercontent.com",
      "github.com",
      "api.github.com",
      "iptv-org.github.io",
    )

  private val EXPLICIT_DIRECT_STREAM_HOSTS =
    listOf(
      "snrtlive.ma",
      "easybroadcast.io",
      "2m.ma",
      "my2m.ma",
      "soread.ma",
      "radio2m.ma",
      "medi1tv.com",
      "getaj.net",
      "alarabiya.net",
      "skynewsarabia.com",
      "bbc.com",
      "bbc.co.uk",
      "bbci.co.uk",
      "asharq.com",
      "octivid.com",
      "alghad.tv",
      "almayadeen.net",
      "alaraby.com",
      "alaraby.tv",
    )

  fun sanitizeHost(rawHost: String): String {
    var trimmed = rawHost.trim()
    val schemeSep = trimmed.indexOf("://")
    if (schemeSep >= 0) {
      trimmed = trimmed.substring(schemeSep + 3)
    }
    trimmed = trimmed.substringBefore('/').substringBefore('?').substringBefore('#').trim()
    if (trimmed.startsWith("[") && trimmed.contains("]")) {
      return trimmed.substringAfter("[").substringBefore("]").trim()
    }
    val colonIdx = trimmed.indexOf(':')
    if (colonIdx > 0 && trimmed.indexOf(':', colonIdx + 1) < 0) {
      trimmed = trimmed.substring(0, colonIdx)
    }
    return trimmed.trim()
  }

  fun parseHostAndPort(
    rawHost: String,
    rawPort: String,
    mode: NetworkProxyMode,
  ): Pair<String, Int> {
    var hostInput = rawHost.trim()
    val schemeSep = hostInput.indexOf("://")
    if (schemeSep >= 0) {
      hostInput = hostInput.substring(schemeSep + 3)
    }
    hostInput = hostInput.substringBefore('/').substringBefore('?').substringBefore('#').trim()

    var extractedPort: Int? = null
    if (hostInput.startsWith("[") && hostInput.contains("]")) {
      val afterBracket = hostInput.substringAfter("]")
      hostInput = hostInput.substringAfter("[").substringBefore("]").trim()
      if (afterBracket.startsWith(":")) {
        extractedPort = afterBracket.drop(1).trim().toIntOrNull()
      }
    } else {
      val firstColon = hostInput.indexOf(':')
      if (firstColon > 0 && hostInput.indexOf(':', firstColon + 1) < 0) {
        extractedPort = hostInput.substring(firstColon + 1).trim().toIntOrNull()
        hostInput = hostInput.substring(0, firstColon).trim()
      }
    }

    val typedPort = rawPort.trim().toIntOrNull()
    val effectivePort =
      when {
        extractedPort != null && extractedPort in 1..65535 -> extractedPort
        typedPort != null && typedPort in 1..65535 -> typedPort
        else -> mode.defaultPort
      }
    return hostInput to effectivePort
  }

  fun isValidNetworkProxy(
    mode: NetworkProxyMode,
    host: String,
    port: Int,
  ): Boolean {
    if (mode == NetworkProxyMode.NONE) return true
    val cleanHost = sanitizeHost(host)
    if (cleanHost.isBlank()) return false
    if (cleanHost.any { it.isWhitespace() }) return false
    return port in 1..65535
  }

  fun isValidProxyTemplate(raw: String): Boolean {
    val clean = raw.trim()
    if (clean.isEmpty()) return true
    if (!clean.startsWith("http://", ignoreCase = true) &&
      !clean.startsWith("https://", ignoreCase = true)
    ) {
      return false
    }
    val host = extractHost(clean)
    return host.isNotBlank()
  }

  fun isPrivateOrLocalHost(host: String): Boolean {
    val clean = host.trim().lowercase(Locale.US)
    if (clean.isEmpty()) return false
    if (clean == "localhost" || clean.endsWith(".local") || clean == "::1" || clean.startsWith("fe80:")) {
      return true
    }
    if (clean.startsWith("127.") ||
      clean.startsWith("10.") ||
      clean.startsWith("192.168.") ||
      clean.startsWith("169.254.")
    ) {
      return true
    }
    if (clean.startsWith("172.")) {
      val secondOctet = clean.removePrefix("172.").substringBefore('.').toIntOrNull()
      if (secondOctet != null && secondOctet in 16..31) return true
    }
    return false
  }

  private fun isExplicitDirectNonFranceUrl(lowerUrl: String, targetHost: String): Boolean {
    if (NON_PROXIED_HOSTS.any { targetHost == it || targetHost.endsWith(".$it") }) {
      return true
    }
    if (EXPLICIT_DIRECT_STREAM_HOSTS.any { targetHost == it || targetHost.endsWith(".$it") }) {
      return true
    }
    if (targetHost.endsWith("france24.com") &&
      (lowerUrl.contains("f24_ar") || lowerUrl.contains("/2037222/"))
    ) {
      return true
    }
    if (lowerUrl.contains("bfm_business") || lowerUrl.contains("bfmbusiness")) {
      return true
    }
    if (targetHost.endsWith("cdn-redge.media") &&
      (lowerUrl.contains("m6_fr") ||
        lowerUrl.contains("w9_fr") ||
        lowerUrl.contains("6ter_fr") ||
        lowerUrl.contains("arte_fr") ||
        lowerUrl.contains("/tf1/") ||
        lowerUrl.contains("/tf1_fr/") ||
        lowerUrl.contains("/tmc/") ||
        lowerUrl.contains("/tmc_fr/") ||
        lowerUrl.contains("/tfx/") ||
        lowerUrl.contains("/tfx_fr/") ||
        lowerUrl.contains("/lci/") ||
        lowerUrl.contains("/lci_fr/") ||
        lowerUrl.contains("/gulli/") ||
        lowerUrl.contains("/gulli_fr/") ||
        lowerUrl.contains("france_2") ||
        lowerUrl.contains("france_3") ||
        lowerUrl.contains("france_4") ||
        lowerUrl.contains("france_5"))
    ) {
      return true
    }
    return lowerUrl.contains("al_aoula") ||
      lowerUrl.contains("al_maghribia") ||
      lowerUrl.contains("arryadia") ||
      lowerUrl.contains("arrabia") ||
      lowerUrl.contains("assadissa") ||
      lowerUrl.contains("tamazight") ||
      lowerUrl.contains("laayoune") ||
      lowerUrl.contains("2m_monde") ||
      lowerUrl.contains("2m_maroc") ||
      lowerUrl.contains("83_medi1") ||
      lowerUrl.contains("medi1tv") ||
      lowerUrl.contains("bbc_arabic") ||
      lowerUrl.contains("bbc:pips")
  }

  private fun isFranceTntUrl(lowerUrl: String, targetHost: String): Boolean {
    if (lowerUrl.contains("bfm_business") || lowerUrl.contains("bfmbusiness")) {
      return false
    }
    if (FRANCE_TNT_PROXY_HOSTS.any { targetHost == it || targetHost.endsWith(".$it") }) {
      return !(targetHost.endsWith("france24.com") &&
        (lowerUrl.contains("f24_ar") || lowerUrl.contains("/2037222/")))
    }
    if (targetHost.endsWith("cdn-redge.media") && lowerUrl.contains("tv5_monde")) {
      return true
    }
    if (targetHost.endsWith("akamaized.net")) {
      return lowerUrl.contains("artelive") ||
        lowerUrl.contains("france") ||
        lowerUrl.contains("lequipe") ||
        lowerUrl.contains("ftven") ||
        lowerUrl.contains("tv5_monde") ||
        lowerUrl.contains("bfm_tv") ||
        lowerUrl.contains("cnews") ||
        lowerUrl.contains("tf1") ||
        lowerUrl.contains("m6") ||
        lowerUrl.contains("6play") ||
        lowerUrl.contains("gulli")
    }
    return false
  }

  fun shouldUseNetworkProxy(
    url: String,
    prefs: NetworkPreferences = currentPrefs,
  ): Boolean {
    if (prefs.networkProxyMode == NetworkProxyMode.NONE) return false
    val proxyHost = sanitizeHost(prefs.networkProxyHost).lowercase(Locale.US)
    if (proxyHost.isEmpty() || prefs.networkProxyPort !in 1..65535) return false

    val lower = url.trim().lowercase(Locale.US)
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false

    val targetHost = extractHost(lower)
    if (targetHost.isEmpty() || targetHost == proxyHost || isPrivateOrLocalHost(targetHost)) {
      return false
    }

    if (NON_PROXIED_HOSTS.any { targetHost == it || targetHost.endsWith(".$it") }) {
      return false
    }

    if (activePlaybackIsVavoo || com.example.player.VavooStreamResolver.isVavooHttpStreamUrl(lower)) {
      return false
    }

    val hlsWorkerHost = extractHost(prefs.hlsProxyUrl.trim().lowercase(Locale.US))
    if (hlsWorkerHost.isNotEmpty() && targetHost == hlsWorkerHost) {
      return false
    }

    if (!prefs.proxyFranceTntOnly) {
      return true
    }

    if (isExplicitDirectNonFranceUrl(lower, targetHost)) {
      return false
    }

    if (isFranceTntUrl(lower, targetHost)) {
      return true
    }

    // Active French TNT playback often redirects manifests/segments to generic CDNs
    // (akamaized, cloudfront, fastly, llnwd, etc.) whose URLs may omit channel keywords.
    return activePlaybackIsFranceTnt
  }

  fun shouldProxyUrl(
    url: String,
    prefs: NetworkPreferences = currentPrefs,
  ): Boolean {
    val cleanTemplate = prefs.hlsProxyUrl.trim()
    if (cleanTemplate.isEmpty() || !isValidProxyTemplate(cleanTemplate)) return false
    val lower = url.trim().lowercase(Locale.US)
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false

    val targetHost = extractHost(lower)
    val proxyHost = extractHost(cleanTemplate.lowercase(Locale.US))
    if (targetHost.isEmpty() || (proxyHost.isNotEmpty() && targetHost == proxyHost)) {
      return false
    }
    if (isPrivateOrLocalHost(targetHost)) {
      return false
    }
    if (NON_PROXIED_HOSTS.any { targetHost == it || targetHost.endsWith(".$it") }) {
      return false
    }
    if (activePlaybackIsVavoo || com.example.player.VavooStreamResolver.isVavooHttpStreamUrl(lower)) {
      return false
    }
    if (!prefs.proxyFranceTntOnly) {
      return true
    }

    if (isExplicitDirectNonFranceUrl(lower, targetHost)) {
      return false
    }

    return isFranceTntUrl(lower, targetHost) || activePlaybackIsFranceTnt
  }

  fun buildProxiedUrl(
    originalUrl: String,
    proxyTemplate: String = currentPrefs.hlsProxyUrl,
  ): String {
    val cleanTemplate = proxyTemplate.trim()
    if (cleanTemplate.isEmpty()) return originalUrl

    val encoded = URLEncoder.encode(originalUrl, "UTF-8")
    return when {
      cleanTemplate.contains("{url}") -> cleanTemplate.replace("{url}", encoded)
      cleanTemplate.endsWith("url=", ignoreCase = true) -> "$cleanTemplate$encoded"
      cleanTemplate.contains("?url=", ignoreCase = true) ||
        cleanTemplate.contains("&url=", ignoreCase = true) -> {
        originalUrl
      }
      cleanTemplate.contains("?") -> {
        val sep = if (cleanTemplate.endsWith("&") || cleanTemplate.endsWith("?")) "" else "&"
        "$cleanTemplate${sep}url=$encoded"
      }
      else -> {
        val base = cleanTemplate.trimEnd('/')
        "$base/?url=$encoded"
      }
    }
  }

  fun maybeRewriteWithProxy(
    originalUrl: String,
    prefs: NetworkPreferences = currentPrefs,
  ): String {
    if (!shouldProxyUrl(originalUrl, prefs)) return originalUrl
    return buildProxiedUrl(originalUrl, prefs.hlsProxyUrl)
  }

  private fun extractHost(url: String): String =
    runCatching { URI(url).host.orEmpty().lowercase(Locale.US) }
      .getOrDefault("")
}

object DynamicNetworkProxySelector : ProxySelector() {
  override fun select(uri: URI?): List<Proxy> {
    if (uri == null) return listOf(Proxy.NO_PROXY)
    val prefs = NetworkRuntimeConfig.get()
    if (!NetworkRuntimeConfig.shouldUseNetworkProxy(uri.toString(), prefs)) {
      return listOf(Proxy.NO_PROXY)
    }
    val host = NetworkRuntimeConfig.sanitizeHost(prefs.networkProxyHost)
    val port = prefs.networkProxyPort
    if (host.isBlank() || port !in 1..65535) {
      return listOf(Proxy.NO_PROXY)
    }
    val proxyType = prefs.networkProxyMode.toJavaProxyType()
    if (proxyType == Proxy.Type.DIRECT) {
      return listOf(Proxy.NO_PROXY)
    }
    return listOf(Proxy(proxyType, InetSocketAddress.createUnresolved(host, port)))
  }

  override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {
    AppLogger.log("Local proxy connectFailed (${uri?.host ?: "?"} via $sa): ${ioe?.message}")
  }
}
