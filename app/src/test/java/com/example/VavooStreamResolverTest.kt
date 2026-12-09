package com.example

import com.example.data.PlaylistRepository
import com.example.model.Channel
import com.example.model.PlaylistData
import com.example.network.ChannelSourceOverride
import com.example.network.FranceTntSourcePriority
import com.example.network.NetworkPreferences
import com.example.network.NetworkProxyMode
import com.example.network.NetworkRuntimeConfig
import com.example.player.FranceTntStreamResolver
import com.example.player.VavooCatalogItem
import com.example.player.VavooStreamResolver
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VavooStreamResolverTest {

  @Test
  fun `buildPingPayload and parseAddonSigFromPingJson handle top-level and nested responses`() {
    val payloadJson = JSONObject(VavooStreamResolver.buildPingPayload("device-abc-123"))
    assertEquals("device-abc-123", payloadJson.getString("id"))
    assertEquals("fr", payloadJson.getString("language"))
    assertTrue(payloadJson.getBoolean("hasAddon"))
    assertEquals("tv.vavoo.app", payloadJson.getString("package"))

    assertEquals(
      "sig_top_123",
      VavooStreamResolver.parseAddonSigFromPingJson("""{"addonSig":"sig_top_123"}"""),
    )
    assertEquals(
      "sig_alt_456",
      VavooStreamResolver.parseAddonSigFromPingJson("""{"signature":"sig_alt_456"}"""),
    )
    assertEquals(
      "sig_nested_789",
      VavooStreamResolver.parseAddonSigFromPingJson("""{"data":{"addonSig":"sig_nested_789"}}"""),
    )
    assertNull(VavooStreamResolver.parseAddonSigFromPingJson("{}"))
    assertNull(VavooStreamResolver.parseAddonSigFromPingJson(""))
  }

  @Test
  fun `parseCatalogItemsJson and parseLive2IndexJson extract French items and cursors`() {
    val catalogJson =
      """
      {
        "items": [
          {"name": "TF1 FHD", "url": "https://vavoo.to/vto-iptv/play/tf1-fhd", "group": "France", "country": "FR"},
          {"name": "CANAL+ UHD", "url": "https://vavoo.to/vto-iptv/play/cplus-uhd", "group": "France", "logo": "https://img/cplus.png"},
          {"name": "Skip Blank Url", "url": "", "group": "France"}
        ],
        "nextCursor": "cursor_42"
      }
      """.trimIndent()
    val (catalogItems, nextCursor) = VavooStreamResolver.parseCatalogItemsJson(catalogJson)
    assertEquals(2, catalogItems.size)
    assertEquals("TF1 FHD", catalogItems[0].name)
    assertEquals("https://img/cplus.png", catalogItems[1].logo)
    assertEquals("cursor_42", nextCursor)

    val live2ArrayJson =
      """
      [
        {"name": "FRANCE 2 HD", "url": "https://vavoo.to/live2/play/123.ts", "group": "France"},
        {"name": "ZDF HD", "url": "https://vavoo.to/live2/play/999.ts", "group": "Germany"},
        {"name": "OCS FHD", "url": "https://vavoo.to/live2/play/456.ts", "country": "FR"}
      ]
      """.trimIndent()
    val live2FromArray = VavooStreamResolver.parseLive2IndexJson(live2ArrayJson)
    assertEquals(2, live2FromArray.size)
    assertEquals(listOf("FRANCE 2 HD", "OCS FHD"), live2FromArray.map { it.name })

    val live2ObjJson = """{"channels":[{"name":"RTL9","url":"https://kool.to/live2/play/rtl9","group":"France"}]}"""
    val live2FromObj = VavooStreamResolver.parseLive2IndexJson(live2ObjJson)
    assertEquals(1, live2FromObj.size)
    assertEquals("RTL9", live2FromObj.first().name)
  }

  @Test
  fun `parseResolveResponseJson parses headers arrays nested streams and injects Vavoo defaults`() {
    val directObj =
      """
      {
        "url": "https://vavoo.to/live2/play/tf1_auth.m3u8?vavoo_auth=tok1",
        "headers": {
          "user-agent": "CustomUA/2.0",
          "cookie": "sid=xyz"
        }
      }
      """.trimIndent()
    val parsedDirect = VavooStreamResolver.parseResolveResponseJson(directObj)
    assertNotNull(parsedDirect)
    assertEquals("https://vavoo.to/live2/play/tf1_auth.m3u8?vavoo_auth=tok1", parsedDirect?.primaryUrl)
    assertEquals("CustomUA/2.0", parsedDirect?.customHeaders?.get("User-Agent"))
    assertEquals("sid=xyz", parsedDirect?.customHeaders?.get("Cookie"))
    assertEquals("https://vavoo.to/", parsedDirect?.customHeaders?.get("Referer"))
    assertEquals("https://vavoo.to", parsedDirect?.customHeaders?.get("Origin"))

    val arrayJson =
      """
      [
        {"url": "https://vavoo.to/live2/play/primary.ts"},
        {"url": "https://vavoo.to/live2/play/backup.ts"}
      ]
      """.trimIndent()
    val parsedArray = VavooStreamResolver.parseResolveResponseJson(arrayJson)
    assertEquals("https://vavoo.to/live2/play/primary.ts", parsedArray?.primaryUrl)
    assertEquals("https://vavoo.to/live2/play/backup.ts", parsedArray?.backupUrl)
    assertEquals("VAVOO/2.6", parsedArray?.customHeaders?.get("User-Agent"))

    val nestedJson =
      """
      {
        "streams": [
          {"url": "https://vavoo.to/live2/play/nested1.m3u8"},
          {"url": "https://kool.to/live2/play/nested2.m3u8"}
        ]
      }
      """.trimIndent()
    val parsedNested = VavooStreamResolver.parseResolveResponseJson(nestedJson)
    assertEquals("https://vavoo.to/live2/play/nested1.m3u8", parsedNested?.primaryUrl)
    assertEquals("https://kool.to/live2/play/nested2.m3u8", parsedNested?.backupUrl)
  }

  @Test
  fun `catalog indexing deduplicates mirrors ranks UHD over FHD over HD over SD and maps all French and Canal+ keys`() {
    val items =
      listOf(
        VavooCatalogItem("TF1 SD", "http://v/tf1-sd", "France"),
        VavooCatalogItem("TF1 .b FHD", "http://v/tf1-b", "France"),
        VavooCatalogItem("TF1 (6)", "http://v/tf1-6", "France"),
        VavooCatalogItem("TF1 FHD", "http://v/tf1-fhd", "France"),
        VavooCatalogItem("TF1 UHD", "http://v/tf1-uhd", "France"),
        VavooCatalogItem("TF1 SERIES FILMS FHD", "http://v/tf1-sf", "France"),
        VavooCatalogItem("FRANCE 2 .c", "http://v/f2-c", "France"),
        VavooCatalogItem("FRANCE 2 FHD", "http://v/f2-fhd", "France"),
        VavooCatalogItem("FRANCE 24 [FR]", "http://v/f24-fr", "France"),
        VavooCatalogItem("FRANCE 24 ARABIC", "http://v/f24-ar", "France"),
        VavooCatalogItem("CANAL+ UHD", "http://v/cplus-uhd", "France"),
        VavooCatalogItem("CANAL+ CINEMA FHD", "http://v/cplus-cin", "France"),
        VavooCatalogItem("CANAL+ SERIES", "http://v/cplus-ser", "France"),
        VavooCatalogItem("CANAL+ KIDS", "http://v/cplus-kids", "France"),
        VavooCatalogItem("CANAL+ DOCS", "http://v/cplus-docs", "France"),
        VavooCatalogItem("CANAL+ BOX OFFICE", "http://v/cplus-bo", "France"),
        VavooCatalogItem("CANAL+ GRAND ECRAN", "http://v/cplus-ge", "France"),
        VavooCatalogItem("CANAL+ LIVE 1", "http://v/cplus-l1", "France"),
        VavooCatalogItem("CANAL+ LIVE 2", "http://v/cplus-l2", "France"),
        VavooCatalogItem("CANAL+ SPORT FHD", "http://v/cplus-sp", "France"),
        VavooCatalogItem("CANAL+ FOOT UHD", "http://v/cplus-ft", "France"),
        VavooCatalogItem("CANAL+ SPORT 360 FHD", "http://v/cplus-sp360", "France"),
        VavooCatalogItem("INFOSPORT+", "http://v/infosport", "France"),
        VavooCatalogItem("OCS MAX", "http://v/ocs", "France"),
        VavooCatalogItem("RTL9 FHD", "http://v/rtl9", "France"),
        VavooCatalogItem("CHÉRIE 25", "http://v/cherie25", "France"),
        VavooCatalogItem("PARIS PREMIÈRE", "http://v/paris-p", "France"),
        VavooCatalogItem("TÉVA", "http://v/teva", "France"),
        VavooCatalogItem("SKY CINEMA", "http://v/sky-uk", "UK"),
      )

    val indexed = VavooStreamResolver.indexFrenchCatalogItems(items)

    // TF1: UHD > FHD > .b FHD > SD > (6), and TF1 Series Films stays separated from TF1
    assertEquals(
      listOf("http://v/tf1-uhd", "http://v/tf1-fhd", "http://v/tf1-b", "http://v/tf1-sd", "http://v/tf1-6"),
      indexed[FranceTntStreamResolver.KEY_TF1]?.map { it.url },
    )
    assertEquals(listOf("http://v/tf1-sf"), indexed[FranceTntStreamResolver.KEY_TF1_SERIES_FILMS]?.map { it.url })

    // France 2 keeps FHD ahead of .c mirror; France 24 Arabic does NOT pollute FR France 24
    assertEquals(listOf("http://v/f2-fhd", "http://v/f2-c"), indexed[FranceTntStreamResolver.KEY_FRANCE2]?.map { it.url })
    assertEquals(listOf("http://v/f24-fr"), indexed[FranceTntStreamResolver.KEY_FRANCE24_FR]?.map { it.url })

    // Canal+ family, Sports 360 vs Sport, Infosport+, OCS, RTL9, Cherie 25, Paris Premiere, Teva
    assertEquals(listOf("http://v/cplus-uhd"), indexed[FranceTntStreamResolver.KEY_CANALPLUS]?.map { it.url })
    assertEquals(listOf("http://v/cplus-cin"), indexed[FranceTntStreamResolver.KEY_CANALPLUS_CINEMA]?.map { it.url })
    assertEquals(listOf("http://v/cplus-ser"), indexed[FranceTntStreamResolver.KEY_CANALPLUS_SERIES]?.map { it.url })
    assertEquals(listOf("http://v/cplus-kids"), indexed[FranceTntStreamResolver.KEY_CANALPLUS_FAMILY]?.map { it.url })
    assertEquals(listOf("http://v/cplus-docs"), indexed[FranceTntStreamResolver.KEY_CANALPLUS_DOCS]?.map { it.url })
    assertEquals(listOf("http://v/cplus-bo"), indexed[FranceTntStreamResolver.KEY_CANALPLUS_BOXOFFICE]?.map { it.url })
    assertEquals(listOf("http://v/cplus-ge"), indexed[FranceTntStreamResolver.KEY_CANALPLUS_GRAND_ECRAN]?.map { it.url })
    assertEquals(listOf("http://v/cplus-l1"), indexed[FranceTntStreamResolver.KEY_CANALPLUS_LIVE1]?.map { it.url })
    assertEquals(listOf("http://v/cplus-l2"), indexed[FranceTntStreamResolver.KEY_CANALPLUS_LIVE2]?.map { it.url })
    assertEquals(listOf("http://v/cplus-sp"), indexed[FranceTntStreamResolver.KEY_CANALPLUS_SPORT]?.map { it.url })
    assertEquals(listOf("http://v/cplus-ft"), indexed[FranceTntStreamResolver.KEY_CANALPLUS_FOOT]?.map { it.url })
    assertEquals(listOf("http://v/cplus-sp360"), indexed[FranceTntStreamResolver.KEY_CANALPLUS_SPORT360]?.map { it.url })
    assertEquals(listOf("http://v/infosport"), indexed[FranceTntStreamResolver.KEY_INFOSPORT]?.map { it.url })
    assertEquals(listOf("http://v/ocs"), indexed[FranceTntStreamResolver.KEY_OCS]?.map { it.url })
    assertEquals(listOf("http://v/rtl9"), indexed[FranceTntStreamResolver.KEY_RTL9]?.map { it.url })
    assertEquals(listOf("http://v/cherie25"), indexed[FranceTntStreamResolver.KEY_CHERIE25]?.map { it.url })
    assertEquals(listOf("http://v/paris-p"), indexed[FranceTntStreamResolver.KEY_PARIS_PREMIERE]?.map { it.url })
    assertEquals(listOf("http://v/teva"), indexed[FranceTntStreamResolver.KEY_TEVA]?.map { it.url })

    assertTrue(
      VavooStreamResolver.rankVariantName("TF1 UHD") > VavooStreamResolver.rankVariantName("TF1 FHD")
    )
    assertTrue(
      VavooStreamResolver.rankVariantName("TF1 FHD") > VavooStreamResolver.rankVariantName("TF1 HD")
    )
    assertTrue(
      VavooStreamResolver.rankVariantName("TF1 HD") > VavooStreamResolver.rankVariantName("TF1 SD")
    )
    assertTrue(
      VavooStreamResolver.rankVariantName("TF1 FHD") > VavooStreamResolver.rankVariantName("TF1 FHD .b")
    )
  }

  @Test
  fun `france tnt resolver handles Vavoo source overrides priorities and canonical keys`() {
    val canalPlus = PlaylistRepository.BUILT_IN_FRANCE_TNT_CHANNELS.first { it.id == "fr_canalplus" }
    val tf1Series = PlaylistRepository.BUILT_IN_FRANCE_TNT_CHANNELS.first { it.id == "fr_tf1_series_films" }
    val canalSport360 = PlaylistRepository.BUILT_IN_FRANCE_TNT_CHANNELS.first { it.id == "fr_canalplus_sport360" }

    assertEquals(FranceTntStreamResolver.KEY_CANALPLUS, FranceTntStreamResolver.canonicalKeyFor(canalPlus))
    assertEquals(FranceTntStreamResolver.KEY_TF1_SERIES_FILMS, FranceTntStreamResolver.canonicalKeyFor(tf1Series))
    assertEquals(FranceTntStreamResolver.KEY_CANALPLUS_SPORT360, FranceTntStreamResolver.canonicalKeyFor(canalSport360))

    val redge = listOf("https://r.eu.cdn-redge.media/livehls/oeu/mt/live/tf1/live.livx/playlist.m3u8")
    val paraTv = listOf("https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/tf1.m3u8")
    val official = listOf("https://www.tf1.fr/stream.m3u8")
    val vavoo = listOf(VavooStreamResolver.vavooUriFor(FranceTntStreamResolver.KEY_TF1))

    // AUTO preserves Redge/ParaTV/Official first and appends Vavoo as fallback
    val autoOrdered =
      FranceTntStreamResolver.orderCandidatesByPriority(
        priority = FranceTntSourcePriority.AUTO,
        configuredUrls = redge + paraTv,
        paraTvUrls = paraTv,
        redgeUrls = redge,
        officialUrls = official,
        otherUrls = emptyList(),
        vavooUrls = vavoo,
      )
    assertEquals(redge.first(), autoOrdered.first())
    assertEquals(vavoo.first(), autoOrdered.last())

    // VAVOO_FIRST places Vavoo URI before Redge/ParaTV/Official
    val vavooFirstOrdered =
      FranceTntStreamResolver.orderCandidatesByPriority(
        priority = FranceTntSourcePriority.VAVOO_FIRST,
        configuredUrls = redge,
        paraTvUrls = paraTv,
        redgeUrls = redge,
        officialUrls = official,
        otherUrls = emptyList(),
        vavooUrls = vavoo,
      )
    assertEquals(vavoo.first(), vavooFirstOrdered.first())
    assertTrue(vavooFirstOrdered.containsAll(redge + paraTv + official))

    // Per-channel ChannelSourceOverride.VAVOO restricts candidates to Vavoo URIs
    val vavooOverride =
      FranceTntStreamResolver.candidatesForOverride(
        overrideMode = ChannelSourceOverride.VAVOO,
        priority = FranceTntSourcePriority.REDGE_FIRST,
        configuredUrls = redge + vavoo,
        paraTvUrls = paraTv,
        redgeUrls = redge,
        officialUrls = official,
        otherUrls = emptyList(),
        vavooUrls = vavoo,
      )
    assertEquals(vavoo, vavooOverride)
  }

  @Test
  fun `network runtime config bypasses proxies for Vavoo hosts live2 play and active Vavoo playback`() {
    val prefsGlobalProxy =
      NetworkPreferences(
        proxyFranceTntOnly = false,
        networkProxyMode = NetworkProxyMode.HTTP,
        networkProxyHost = "192.168.1.50",
        networkProxyPort = 8080,
        hlsProxyUrl = "https://worker.example.dev/",
      )

    try {
      NetworkRuntimeConfig.setActivePlaybackVavoo(false)

      // Vavoo / Kool / live2/play endpoints always bypass both network proxy and HLS proxy
      assertFalse(NetworkRuntimeConfig.shouldUseNetworkProxy("https://www.vavoo.tv/tv/ping", prefsGlobalProxy))
      assertFalse(NetworkRuntimeConfig.shouldUseNetworkProxy("https://vavoo.to/live2/play/123.ts", prefsGlobalProxy))
      assertFalse(NetworkRuntimeConfig.shouldUseNetworkProxy("https://kool.to/mediahubmx-resolve.json", prefsGlobalProxy))
      assertFalse(NetworkRuntimeConfig.shouldUseNetworkProxy("https://cdn.example.net/live2/play?vavoo_auth=abc", prefsGlobalProxy))

      assertFalse(NetworkRuntimeConfig.shouldProxyUrl("https://vavoo.to/live2/play/123.m3u8", prefsGlobalProxy))
      assertFalse(NetworkRuntimeConfig.shouldProxyUrl("https://kool.to/live2/play/456.ts", prefsGlobalProxy))

      // Regular non-Vavoo stream still uses global proxy when activePlaybackIsVavoo == false
      assertTrue(NetworkRuntimeConfig.shouldUseNetworkProxy("https://example.cdn.net/hls/live.m3u8", prefsGlobalProxy))
      assertTrue(NetworkRuntimeConfig.shouldProxyUrl("https://example.cdn.net/hls/live.m3u8", prefsGlobalProxy))

      // Active Vavoo playback bypasses proxies even if resolved CDN URL omits vavoo.to hostname
      NetworkRuntimeConfig.setActivePlaybackVavoo(true)
      assertFalse(NetworkRuntimeConfig.shouldUseNetworkProxy("https://cdn-edge-99.example.net/stream/video.ts", prefsGlobalProxy))
      assertFalse(NetworkRuntimeConfig.shouldProxyUrl("https://cdn-edge-99.example.net/stream/video.ts", prefsGlobalProxy))
    } finally {
      NetworkRuntimeConfig.setActivePlaybackVavoo(false)
    }
  }

  @Test
  fun `playlist migration appends all 18 Vavoo channels and upgrades empty backups without overwriting valid primaries`() {
    val existingTf1 =
      Channel(
        number = 34,
        id = "fr_tf1",
        nameAr = "تي إف 1 (TF1)",
        nameEn = "TF1",
        logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/TF1_logo_2013.svg?width=320",
        streamUrl = FranceTntStreamResolver.CANONICAL_TF1_REDGE,
        backupStreamUrl = FranceTntStreamResolver.CANONICAL_TF1_PARATV,
        epgId = "TF1.fr",
        category = PlaylistRepository.CATEGORY_FRANCE_TNT,
        country = "FR",
      )
    val existingCstarNoBackup =
      Channel(
        number = 45,
        id = "fr_cstar",
        nameAr = "سي ستار (CStar)",
        nameEn = "CStar",
        logoUrl = "https://fr.wikipedia.org/wiki/Special:FilePath/Logo_CStar_2016.svg?width=320",
        streamUrl = FranceTntStreamResolver.CANONICAL_CSTAR_PRIMARY,
        backupStreamUrl = "",
        epgId = "CStar.fr",
        category = PlaylistRepository.CATEGORY_FRANCE_TNT,
        country = "FR",
      )

    val migrated =
      PlaylistRepository.ensureBuiltInSnrtChannels(
        PlaylistData(
          updatedAt = "12:00",
          epgUrl = "",
          channels = listOf(existingTf1, existingCstarNoBackup),
        )
      )

    // Existing valid primary stream on TF1 is preserved untouched
    val outTf1 = migrated.channels.first { it.id == "fr_tf1" }
    assertEquals(FranceTntStreamResolver.CANONICAL_TF1_REDGE, outTf1.streamUrl)
    assertEquals(FranceTntStreamResolver.CANONICAL_TF1_PARATV, outTf1.backupStreamUrl)

    // Existing CStar with empty backup receives its canonical Vavoo backup URI while preserving primary
    val outCstar = migrated.channels.first { it.id == "fr_cstar" }
    assertEquals(FranceTntStreamResolver.CANONICAL_CSTAR_PRIMARY, outCstar.streamUrl)
    assertEquals("vavoo://fr/fr_cstar", outCstar.backupStreamUrl)

    // All 18 new Vavoo-backed French & Canal+ channels are appended
    val expectedNewIds =
      listOf(
        "fr_canalplus",
        "fr_canalplus_cinema",
        "fr_canalplus_series",
        "fr_canalplus_family",
        "fr_canalplus_docs",
        "fr_canalplus_boxoffice",
        "fr_canalplus_grand_ecran",
        "fr_ocs",
        "fr_canalplus_live1",
        "fr_canalplus_live2",
        "fr_tf1_series_films",
        "fr_cherie25",
        "fr_rtl9",
        "fr_paris_premiere",
        "fr_teva",
        "fr_canalplus_sport",
        "fr_canalplus_foot",
        "fr_canalplus_sport360",
      )
    val ids = migrated.channels.map { it.id }.toSet()
    expectedNewIds.forEach { expectedId ->
      assertTrue("Missing migrated channel $expectedId", expectedId in ids)
    }
  }
}
