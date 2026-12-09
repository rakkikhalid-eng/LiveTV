package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.PlaylistRepository
import com.example.i18n.AppLanguage
import com.example.i18n.AppStringsProvider
import com.example.model.AppThemeMode
import com.example.model.Channel
import com.example.model.PlaylistData
import com.example.network.ChannelSourceOverride
import com.example.network.FranceTntSourcePriority
import com.example.player.FranceTntStreamResolver
import com.example.player.NewsStreamResolver
import com.example.player.VavooCatalogItem
import com.example.player.VavooStreamResolver
import com.example.ui.CategoryKeys
import com.example.ui.MubasherUiState
import com.example.util.AppUpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReceiverThemeAndVavooTest {

  @Test
  fun `drawer categories omit catchup and top-level sports and include structured 7 Vavoo sub-categories`() {
    val state = MubasherUiState()
    assertEquals(
      listOf(
        CategoryKeys.ALL,
        CategoryKeys.FAVORITES,
        CategoryKeys.RECORDINGS,
        CategoryKeys.NEWS,
        CategoryKeys.SNRT_MAROC,
        CategoryKeys.FRANCE_TNT,
        CategoryKeys.VAVOO,
      ),
      state.availableCategories,
    )
    assertEquals(7, PlaylistRepository.VavooSubCategory.entries.size)

    // 1. Vavoo General includes standalone Canal+ but not Canal+ Live / Canal+ Cinéma
    val generalIds =
      state.copy(selectedCategory = CategoryKeys.VAVOO_GENERAL).sidebarChannels.map { it.id }
    assertTrue("fr_tf1" in generalIds)
    assertTrue("fr_france2" in generalIds)
    assertTrue("fr_m6" in generalIds)
    assertTrue("fr_canalplus" in generalIds)
    assertFalse("fr_canalplus_cinema" in generalIds)
    assertFalse("fr_canalplus_live1" in generalIds)

    // 2. Canal+ includes all Canal+ cinema/sport/series channels
    val canalIds =
      state.copy(selectedCategory = CategoryKeys.VAVOO_CANAL_PLUS).sidebarChannels.map { it.id }
    assertTrue(
      canalIds.containsAll(
        listOf(
          "fr_canalplus",
          "fr_canalplus_cinema",
          "fr_canalplus_series",
          "fr_canalplus_family",
          "fr_canalplus_docs",
          "fr_canalplus_boxoffice",
          "fr_canalplus_grand_ecran",
          "fr_ocs",
          "fr_canalplus_sport",
          "fr_canalplus_foot",
          "fr_canalplus_sport360",
        )
      )
    )

    // 3. Canal+ Live contains all 12 Canal+ Live channels
    val liveIds =
      state.copy(selectedCategory = CategoryKeys.VAVOO_CANAL_LIVE).sidebarChannels.map { it.id }
    assertEquals((1..12).map { "fr_canalplus_live$it" }, liveIds)

    // 4. Vavoo Sports starts with Infosport+ and includes Eurosport, beIN FR, RMC Sport
    val sportsIds =
      state.copy(selectedCategory = CategoryKeys.VAVOO_SPORTS).sidebarChannels.map { it.id }
    assertEquals("fr_infosport", sportsIds.firstOrNull())
    assertTrue(
      sportsIds.containsAll(
        listOf(
          "fr_lequipe",
          "fr_eurosport1",
          "fr_eurosport2",
          "fr_bein_sports1",
          "fr_rmc_sport1",
        )
      )
    )

    // 5..7 Enfants, Musique, Documentaires
    val enfantsIds =
      state.copy(selectedCategory = CategoryKeys.VAVOO_ENFANTS).sidebarChannels.map { it.id }
    assertTrue(enfantsIds.containsAll(listOf("fr_gulli", "fr_disney_channel", "fr_mangas")))

    val musiqueIds =
      state.copy(selectedCategory = CategoryKeys.VAVOO_MUSIQUE).sidebarChannels.map { it.id }
    assertTrue(musiqueIds.containsAll(listOf("fr_cstar", "fr_m6_music", "fr_mcm", "fr_mezzo")))

    val docsIds =
      state.copy(selectedCategory = CategoryKeys.VAVOO_DOCUMENTAIRES).sidebarChannels.map { it.id }
    assertTrue(docsIds.containsAll(listOf("fr_arte", "fr_planete_plus", "fr_nat_geo", "fr_discovery")))
  }

  @Test
  fun `theme mode defaults to DEFAULT and persists RECEIVER theme in repository`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = PlaylistRepository(context)
    assertEquals(AppThemeMode.DEFAULT, MubasherUiState().themeMode)

    repo.saveThemeMode(AppThemeMode.RECEIVER)
    assertEquals(AppThemeMode.RECEIVER, repo.getThemeMode())

    repo.saveThemeMode(AppThemeMode.DEFAULT)
    assertEquals(AppThemeMode.DEFAULT, repo.getThemeMode())

    AppLanguage.entries.forEach { lang ->
      val s = AppStringsProvider.forLanguage(lang)
      assertTrue(s.vavooCategory.isNotBlank())
      assertTrue(s.vavooSubGeneral.isNotBlank())
      assertTrue(s.themeDefaultLabel.isNotBlank())
      assertTrue(s.themeReceiverLabel.isNotBlank())
    }
  }

  @Test
  fun `liveTv update checker strictly allows only rakkikhalid-eng LiveTV urls`() {
    assertTrue(
      AppUpdateChecker.isAllowedRepoUrl(
        "https://github.com/rakkikhalid-eng/LiveTV/releases/download/v2.4/LiveTV-v2.4.apk"
      )
    )
    assertTrue(
      AppUpdateChecker.isAllowedRepoUrl(
        "https://api.github.com/repos/rakkikhalid-eng/LiveTV/releases/latest"
      )
    )
    assertFalse(
      AppUpdateChecker.isAllowedRepoUrl(
        "https://github.com/rakki.khalid/LiveTV/releases/latest"
      )
    )
    assertFalse(
      AppUpdateChecker.isAllowedRepoUrl(
        "https://github.com/rakki29/LiveTV/releases/download/v2.1/LiveTV-v2.1.apk"
      )
    )
    assertFalse(
      AppUpdateChecker.isAllowedRepoUrl(
        "https://github.com/rakkikhalid-eng/MubasherTV/releases/download/v2.0/app.apk"
      )
    )
    assertFalse(
      AppUpdateChecker.isAllowedRepoUrl(
        "http://github.com/rakkikhalid-eng/LiveTV/releases/latest"
      )
    )
    assertFalse(AppUpdateChecker.isAllowedRepoUrl("https://evil.example.com/LiveTV.apk"))
  }

  @Test
  fun `vavoo resolver indexes Canal Live 1 to 12 and new sports kids music doc channels`() {
    val items =
      listOf(
        VavooCatalogItem("CANAL+ LIVE 3", "http://v/cl3", "France"),
        VavooCatalogItem("CANAL+ LIVE 12", "http://v/cl12", "France"),
        VavooCatalogItem("EUROSPORT 1 FHD", "http://v/es1", "France"),
        VavooCatalogItem("BEIN SPORTS 1 FHD", "http://v/bein1", "France"),
        VavooCatalogItem("DISNEY CHANNEL FR", "http://v/disney", "France"),
        VavooCatalogItem("M6 MUSIC", "http://v/m6m", "France"),
        VavooCatalogItem("PLANETE+ FHD", "http://v/planete", "France"),
        VavooCatalogItem("NATIONAL GEOGRAPHIC FR", "http://v/natgeo", "France"),
      )
    val indexed = VavooStreamResolver.indexFrenchCatalogItems(items)
    assertEquals(listOf("http://v/cl3"), indexed[FranceTntStreamResolver.KEY_CANALPLUS_LIVE3]?.map { it.url })
    assertEquals(listOf("http://v/cl12"), indexed[FranceTntStreamResolver.KEY_CANALPLUS_LIVE12]?.map { it.url })
    assertEquals(listOf("http://v/es1"), indexed[FranceTntStreamResolver.KEY_EUROSPORT1]?.map { it.url })
    assertEquals(listOf("http://v/bein1"), indexed[FranceTntStreamResolver.KEY_BEIN_SPORTS1]?.map { it.url })
    assertEquals(listOf("http://v/disney"), indexed[FranceTntStreamResolver.KEY_DISNEY_CHANNEL]?.map { it.url })
    assertEquals(listOf("http://v/m6m"), indexed[FranceTntStreamResolver.KEY_M6_MUSIC]?.map { it.url })
    assertEquals(listOf("http://v/planete"), indexed[FranceTntStreamResolver.KEY_PLANETE_PLUS]?.map { it.url })
    assertEquals(listOf("http://v/natgeo"), indexed[FranceTntStreamResolver.KEY_NAT_GEO]?.map { it.url })
  }

  @Test
  fun `infosport canonical resolution supports paratv and redge overrides`() {
    val channel =
      Channel(
        number = 65,
        id = "fr_infosport",
        nameAr = "إنفو سبورت+",
        nameEn = "Infosport+",
        logoUrl = "",
        category = PlaylistRepository.CATEGORY_FRANCE_TNT,
        streamUrl = FranceTntStreamResolver.CANONICAL_INFOSPORT_PARATV,
        backupStreamUrl = FranceTntStreamResolver.CANONICAL_INFOSPORT_REDGE,
        epgId = "InfosportPlus.fr",
      )
    assertEquals(FranceTntStreamResolver.KEY_INFOSPORT, FranceTntStreamResolver.canonicalKeyFor(channel))

    val paratvUrls =
      FranceTntStreamResolver.candidatesForOverride(
        overrideMode = ChannelSourceOverride.PARATV,
        priority = FranceTntSourcePriority.PARATV_FIRST,
        configuredUrls = listOf(channel.streamUrl, channel.backupStreamUrl),
        paraTvUrls = listOf(FranceTntStreamResolver.CANONICAL_INFOSPORT_PARATV),
        redgeUrls = listOf(FranceTntStreamResolver.CANONICAL_INFOSPORT_REDGE),
        officialUrls = emptyList(),
        otherUrls = emptyList(),
      )
    val redgeUrls =
      FranceTntStreamResolver.candidatesForOverride(
        overrideMode = ChannelSourceOverride.REDGE,
        priority = FranceTntSourcePriority.REDGE_FIRST,
        configuredUrls = listOf(channel.streamUrl, channel.backupStreamUrl),
        paraTvUrls = listOf(FranceTntStreamResolver.CANONICAL_INFOSPORT_PARATV),
        redgeUrls = listOf(FranceTntStreamResolver.CANONICAL_INFOSPORT_REDGE),
        officialUrls = emptyList(),
        otherUrls = emptyList(),
      )

    assertTrue(paratvUrls.firstOrNull()?.contains("ParaTV") == true)
    assertTrue(redgeUrls.any { it.contains("redge", ignoreCase = true) || it.contains("infosport", ignoreCase = true) })
  }

  @Test
  fun `bein sports news resolves canonical key and youtube live fallback`() {
    val channel =
      Channel(
        number = 64,
        id = "sports_bein_news",
        nameAr = "بي إن سبورتس الإخبارية",
        nameEn = "beIN Sports News",
        logoUrl = "",
        category = PlaylistRepository.CATEGORY_NEWS,
        streamUrl = NewsStreamResolver.BEIN_NEWS_CANONICAL_PRIMARY,
        backupStreamUrl = NewsStreamResolver.BEIN_NEWS_CANONICAL_BACKUP,
        epgId = "beINNews.qa",
      )
    assertEquals(NewsStreamResolver.KEY_BEIN_SPORTS_NEWS, NewsStreamResolver.canonicalKeyFor(channel))

    val ytHtml = """{"hlsManifestUrl":"https:\/\/manifest.googlevideo.com\/api\/manifest\/hls_variant\/expire\/123456\/file\/index.m3u8"}"""
    val extracted = NewsStreamResolver.extractYoutubeHlsUrlsFromHtml(ytHtml)
    assertEquals(1, extracted.size)
    assertTrue(extracted.first().endsWith(".m3u8"))
  }

  @Test
  fun `france tnt resolver rejects FairPlay DRM manifests and keeps clear streams`() {
    val fairPlayManifest =
      """
      #EXTM3U
      #EXT-X-SESSION-KEY:METHOD=SAMPLE-AES,URI="skd://fairplay.example/key",KEYFORMAT="com.apple.streamingkeydelivery"
      #EXTINF:6.0,
      seg1.ts
      """.trimIndent()
    assertFalse(FranceTntStreamResolver.isClearPlayableHlsManifest(fairPlayManifest))

    val unavailableManifest =
      """
      #EXTM3U
      #EXTINF:10.0,
      https://cdn.example.com/indisponible.ts
      """.trimIndent()
    assertFalse(FranceTntStreamResolver.isClearPlayableHlsManifest(unavailableManifest))

    val clearManifest =
      """
      #EXTM3U
      #EXT-X-STREAM-INF:BANDWIDTH=2400000,RESOLUTION=1280x720
      720p/index.m3u8
      """.trimIndent()
    assertTrue(FranceTntStreamResolver.isClearPlayableHlsManifest(clearManifest))
  }

  @Test
  fun `playlist migration upgrades stale infosport redge and bein news urls and strips Sports category`() {
    val staleInfosport =
      Channel(
        number = 47,
        id = "fr_infosport",
        nameAr = "إنفو سبورت+",
        nameEn = "Infosport+",
        logoUrl = "",
        category = "Sports",
        streamUrl = "https://r.eu.cdn-redge.media/livehls/oeu/fr/live/infosport/live.livx/playlist.m3u8",
        epgId = "InfosportPlus.fr",
      )
    val staleBein =
      Channel(
        number = 46,
        id = "sports_bein_news",
        nameAr = "بي إن سبورتس الإخبارية",
        nameEn = "beIN Sports News",
        logoUrl = "",
        category = "Sports",
        streamUrl = "https://beinsports-live.kwikmotion.com/beinsportsnewslive/playlist.m3u8",
        epgId = "beINNews.qa",
      )
    val migrated =
      PlaylistRepository.ensureBuiltInSnrtChannels(
        PlaylistData(updatedAt = "12:00", epgUrl = "", channels = listOf(staleBein, staleInfosport))
      )
    val outInfosport = migrated.channels.first { it.id == "fr_infosport" }
    val outBein = migrated.channels.first { it.id == "sports_bein_news" }
    assertFalse(outInfosport.streamUrl.contains("cdn-redge.media", ignoreCase = true))
    assertEquals(PlaylistRepository.CATEGORY_FRANCE_TNT, outInfosport.category)
    assertEquals(NewsStreamResolver.BEIN_NEWS_CANONICAL_PRIMARY, outBein.streamUrl)
    assertEquals(PlaylistRepository.CATEGORY_NEWS, outBein.category)
  }
}
