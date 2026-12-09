package com.example

import androidx.compose.ui.unit.LayoutDirection
import com.example.config.AppConstants
import com.example.data.LogoCacheManager
import com.example.data.MoroccanEpgProvider
import com.example.data.PlaylistRepository
import com.example.data.RecordingRepository
import com.example.dvr.DvrAlarmScheduler
import com.example.i18n.AppLanguage
import com.example.i18n.AppStringsProvider
import com.example.model.Channel
import com.example.model.ChannelEpg
import com.example.model.DailyRecordingRule
import com.example.model.EpgProgram
import com.example.model.EpgTimeFormatter
import com.example.model.EpgTimeZoneMode
import com.example.model.PlaylistData
import com.example.model.RecordingItem
import com.example.model.RecordingRetentionPolicy
import com.example.model.RemotePreferences
import com.example.model.ScheduledRecording
import com.example.network.ChannelSourceOverride
import com.example.network.DohProvider
import com.example.network.DynamicDohDns
import com.example.network.DynamicNetworkProxySelector
import com.example.network.FranceTntSourcePriority
import com.example.network.NetworkPreferences
import com.example.network.NetworkProxyMode
import com.example.network.NetworkRuntimeConfig
import com.example.player.FranceTntStreamResolver
import com.example.player.HlsDvrRecorder
import com.example.player.MoroccanPartnerResolver
import com.example.player.MubasherPlayerManager
import com.example.player.NewsStreamResolver
import com.example.player.PlaybackProgressState
import com.example.player.PlaybackStatus
import com.example.player.SnrtStreamResolver
import com.example.player.SnrtTokenStore
import com.example.ui.CategoryKeys
import com.example.ui.MubasherUiState
import com.example.ui.MubasherViewModel
import com.example.ui.components.isProgramWithinTimeshift
import com.example.util.AppUpdateChecker
import com.example.util.UiSoundEffects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

class ExampleUnitTest {
  @Test
  fun defaultLanguageIsEnglishLtrAndArabicIsRtl() {
    assertEquals(AppLanguage.ENGLISH, AppLanguage.fromCode(null))
    assertEquals(LayoutDirection.Ltr, AppLanguage.ENGLISH.layoutDirection)
    assertEquals(LayoutDirection.Rtl, AppLanguage.ARABIC.layoutDirection)
    assertEquals(LayoutDirection.Ltr, AppLanguage.FRENCH.layoutDirection)

    val enStrings = AppStringsProvider.forLanguage(AppLanguage.ENGLISH)
    val arStrings = AppStringsProvider.forLanguage(AppLanguage.ARABIC)
    val frStrings = AppStringsProvider.forLanguage(AppLanguage.FRENCH)
    assertEquals("Settings", enStrings.settingsTitle)
    assertEquals("الإعدادات", arStrings.settingsTitle)
    assertEquals("Paramètres", frStrings.settingsTitle)
  }

  @Test
  fun channelDisplayNameRespectsLanguage() {
    val ch =
      Channel(
        number = 1,
        id = "aj",
        nameAr = "الجزيرة",
        nameEn = "Al Jazeera",
        logoUrl = "https://example.com/aj.png",
        streamUrl = "https://example.com/aj.m3u8",
        epgId = "AlJazeera.qa",
      )
    assertEquals("Al Jazeera", ch.displayName(AppLanguage.ENGLISH))
    assertEquals("الجزيرة", ch.displayName(AppLanguage.ARABIC))
    assertEquals("Al Jazeera", ch.displayName(AppLanguage.FRENCH))
  }

  @Test
  fun builtInDefaultPlaylistUrlMatchesSpecification() {
    assertTrue(
      AppConstants.DEFAULT_PLAYLIST_URL ==
        "https://gist.githubusercontent.com/rakki29/48dc78847aac15c0d07a38749b38c259/raw/newslive.m3u"
    )
  }

  @Test
  fun allLanguagesProvideFull24HourEpgTitles() {
    AppLanguage.entries.forEach { lang ->
      val strings = AppStringsProvider.forLanguage(lang)
      assertEquals(24, strings.epgHourlyTitles.size)
    }
  }

  @Test
  fun allSevenSnrtChannelsPresentWithValidStreamsLogosAndEpgIds() {
    val snrt = PlaylistRepository.BUILT_IN_SNRT_CHANNELS
    assertEquals(7, snrt.size)

    val expected =
      mapOf(
        "snrt_al_aoula" to Triple(
          "https://cdn.live.easybroadcast.io/abr_corp/73_aloula_w1dqfwm/playlist_dvr.m3u8",
          "https://upload.wikimedia.org/wikipedia/commons/e/e4/%D8%B4%D8%B9%D8%A7%D8%B1_%D9%82%D9%86%D8%A7%D8%A9_%D8%A7%D9%84%D8%A3%D9%88%D9%84%D9%89_Al_Aoula_Tv_Logo.png",
          "AlAoula.ma",
        ),
        "snrt_laayoune" to Triple(
          "https://cdn.live.easybroadcast.io/abr_corp/73_laayoune_pgagr52/playlist_dvr.m3u8",
          "https://commons.wikimedia.org/wiki/Special:FilePath/Laayoune_Tv.png?width=320",
          "AlAoulaLaayoune.ma",
        ),
        "snrt_al_maghribia" to Triple(
          "https://cdn.live.easybroadcast.io/abr_corp/73_almaghribia_83tz85q/playlist_dvr.m3u8",
          "https://upload.wikimedia.org/wikipedia/commons/e/e3/Almaghribiax2.png",
          "AlMaghribia.ma",
        ),
        "snrt_arryadia" to Triple(
          "https://cdn.live.easybroadcast.io/abr_corp/73_arryadia_k2tgcj0/playlist_dvr.m3u8",
          "https://upload.wikimedia.org/wikipedia/commons/0/03/Logo%2Barryadia%2Bmorocco.png",
          "Arryadia.ma",
        ),
        "snrt_tamazight" to Triple(
          "https://cdn.live.easybroadcast.io/abr_corp/73_tamazight_tccybxt/playlist_dvr.m3u8",
          "https://commons.wikimedia.org/wiki/Special:FilePath/Tamazight-tv-chaine.png?width=320",
          "TamazightTV.ma",
        ),
        "snrt_athaqafia" to Triple(
          "https://cdn.live.easybroadcast.io/abr_corp/73_arrabia_hthcj4p/playlist_dvr.m3u8",
          "https://commons.wikimedia.org/wiki/Special:FilePath/Logo_tv_med_arrabia_nouveau.png?width=320",
          "Athaqafia.ma",
        ),
        "snrt_assadissa" to Triple(
          "https://cdn.live.easybroadcast.io/abr_corp/73_assadissa_7b7u5n1/playlist_dvr.m3u8",
          "https://upload.wikimedia.org/wikipedia/commons/7/7e/Assadissa.png",
          "Assadissa.ma",
        ),
      )

    expected.forEach { (id, info) ->
      val channel = snrt.firstOrNull { it.id == id }
      assertNotNull("Missing channel $id", channel)
      assertEquals(info.first, channel!!.streamUrl)
      assertEquals(info.second, channel.logoUrl)
      assertEquals(info.third, channel.epgId)
      assertEquals(PlaylistRepository.CATEGORY_SNRT_MAROC, channel.category)
      assertEquals("MA", channel.country)
      assertTrue(channel.backupStreamUrl.isNotBlank())
    }

    assertTrue(
      PlaylistRepository.INSTANT_FALLBACK_CHANNELS.map { it.id }.containsAll(expected.keys)
    )
  }

  @Test
  fun ensureBuiltInSnrtChannelsUpgradesStaleCacheAndAvoidsDuplicates() {
    val staleSnrt =
      Channel(
        number = 11,
        id = "snrt_al_aoula",
        nameAr = "الأولى",
        nameEn = "Al Aoula",
        logoUrl = "https://www.snrtlive.ma/assets/img/channels/aoula.png",
        streamUrl = "https://live.snrtlive.ma/aoula/smil:aoula.smil/playlist.m3u8",
        epgId = "AlAoula.ma",
        category = "News",
      )
    val stale2m =
      Channel(
        number = 18,
        id = "ma_2m",
        nameAr = "دوزيم 2M",
        nameEn = "2M TV",
        logoUrl = "",
        streamUrl = "http://185.9.2.18/chid_218/index.m3u8",
        epgId = "2M.ma",
        category = "SNRT Maroc",
      )
    val slowMedi1 =
      Channel(
        number = 19,
        id = "ma_medi1tv",
        nameAr = "ميدي 1 تيفي",
        nameEn = "Medi1 TV",
        logoUrl = "",
        streamUrl = "https://cdn.live.easybroadcast.io/abr_corp/83_medi1tv-arabic_g90v4ec/playlist_dvr.m3u8",
        epgId = "Medi1TV.ma",
        category = "SNRT Maroc",
      )
    val newsCh =
      Channel(
        number = 1,
        id = "aljazeera_ar",
        nameAr = "الجزيرة",
        nameEn = "Al Jazeera",
        logoUrl = "",
        streamUrl = "https://live-hls-web-aja.getaj.net/AJA/index.m3u8",
        epgId = "AlJazeera.qa",
        category = "news",
      )

    val mergedOnce =
      PlaylistRepository.ensureBuiltInSnrtChannels(
        PlaylistData(
          updatedAt = "12:00",
          epgUrl = "",
          channels = listOf(newsCh, staleSnrt, stale2m, slowMedi1),
        )
      )
    assertEquals(104, mergedOnce.channels.size)
    assertEquals((1..mergedOnce.channels.size).toList(), mergedOnce.channels.map { it.number })
    val upgradedAoula = mergedOnce.channels.first { it.id == "snrt_al_aoula" }
    assertTrue(upgradedAoula.streamUrl.contains("easybroadcast.io"))
    assertFalse(upgradedAoula.logoUrl.contains("assets/img/channels"))
    assertEquals(PlaylistRepository.CATEGORY_SNRT_MAROC, upgradedAoula.category)

    val upgraded2m = mergedOnce.channels.first { it.id == "ma_2m" }
    assertEquals(MoroccanPartnerResolver.CANONICAL_2M_PRIMARY, upgraded2m.streamUrl)
    assertFalse(MoroccanPartnerResolver.isRawIpUrl(upgraded2m.streamUrl))

    val upgradedMedi1 = mergedOnce.channels.first { it.id == "ma_medi1tv" }
    assertEquals(MoroccanPartnerResolver.CANONICAL_MEDI1TV_PRIMARY, upgradedMedi1.streamUrl)

    val mergedTwice = PlaylistRepository.ensureBuiltInSnrtChannels(mergedOnce)
    assertEquals(104, mergedTwice.channels.size)
  }

  @Test
  fun newsAndSnrtMarocAndFranceTntCategoriesAreStrictlySeparated() {
    val state =
      MubasherUiState(
        channels = PlaylistRepository.INSTANT_FALLBACK_CHANNELS,
        selectedCategory = CategoryKeys.NEWS,
      )

    assertTrue(CategoryKeys.NEWS in state.availableCategories)
    assertTrue(CategoryKeys.SNRT_MAROC in state.availableCategories)
    assertTrue(CategoryKeys.FRANCE_TNT in state.availableCategories)
    assertTrue(CategoryKeys.VAVOO in state.availableCategories)
    assertEquals(7, state.sidebarChannels.size)
    assertTrue(
      state.sidebarChannels.none {
        it.id.startsWith("snrt_") || it.id.startsWith("ma_") || it.id.startsWith("fr_")
      }
    )

    val snrtOnlyState = state.copy(selectedCategory = CategoryKeys.SNRT_MAROC)
    assertEquals(9, snrtOnlyState.sidebarChannels.size)
    assertTrue(
      snrtOnlyState.sidebarChannels.all { it.category == PlaylistRepository.CATEGORY_SNRT_MAROC }
    )
    assertTrue(snrtOnlyState.sidebarChannels.any { it.id == "ma_2m" })
    assertTrue(snrtOnlyState.sidebarChannels.any { it.id == "ma_medi1tv" })

    val franceOnlyState = state.copy(selectedCategory = CategoryKeys.FRANCE_TNT)
    assertEquals(44, franceOnlyState.sidebarChannels.size)
    assertFalse(franceOnlyState.sidebarChannels.any { it.id == "fr_kto" })
    assertTrue(
      franceOnlyState.sidebarChannels.all { it.category == PlaylistRepository.CATEGORY_FRANCE_TNT }
    )
    assertTrue(franceOnlyState.sidebarChannels.any { it.id == "fr_france24" })
    assertTrue(franceOnlyState.sidebarChannels.any { it.id == "fr_arte" })
    assertTrue(franceOnlyState.sidebarChannels.any { it.id == "fr_franceinfo" })
    assertTrue(franceOnlyState.sidebarChannels.any { it.id == "fr_france2" })
    assertTrue(franceOnlyState.sidebarChannels.any { it.id == "fr_lequipe" })
    assertTrue(franceOnlyState.sidebarChannels.any { it.id == "fr_tf1" })
    assertTrue(franceOnlyState.sidebarChannels.any { it.id == "fr_m6" })
    assertTrue(franceOnlyState.sidebarChannels.any { it.id == "fr_lci" })
    assertTrue(franceOnlyState.sidebarChannels.any { it.id == "fr_w9" })
    assertTrue(franceOnlyState.sidebarChannels.any { it.id == "fr_rmcstory" })
    assertTrue(franceOnlyState.sidebarChannels.any { it.id == "fr_cstar" })
  }

  @Test
  fun findEpgForChannelSupportsTvgIdAliasesAndCaseInsensitivity() {
    val arryadia = PlaylistRepository.BUILT_IN_SNRT_CHANNELS.first { it.id == "snrt_arryadia" }
    val prog = EpgProgram("arriyadia.ma", "Botola Pro Live", "", 100L, 200L)
    val epgMap = mapOf("arriyadia.ma" to ChannelEpg(current = prog, next = null))

    val resolved = PlaylistRepository.findEpgForChannel(arryadia, epgMap)
    assertNotNull(resolved)
    assertEquals("Botola Pro Live", resolved?.current?.title)

    AppLanguage.entries.forEach { lang ->
      assertNotNull(PlaylistRepository.snrtHourlyTitles(arryadia, lang))
    }
  }

  @Test
  fun snrtStreamResolverExtractsPageUrlAndSignsEasyBroadcastToken() {
    SnrtTokenStore.clearAll()
    val sampleHtml =
      """<script>var src = "https:\/\/cdn.live.easybroadcast.io\/abr_corp\/73_aloula_w1dqfwm\/playlist_dvr.m3u8";</script>"""
    val extracted = SnrtStreamResolver.extractM3u8FromHtml(sampleHtml)
    assertEquals(
      "https://cdn.live.easybroadcast.io/abr_corp/73_aloula_w1dqfwm/playlist_dvr.m3u8",
      extracted,
    )

    val signed =
      SnrtStreamResolver.applyTokenResponse(
        extracted!!,
        "token=abc123xyz&expires=1893456000",
      )
    assertEquals(
      "https://cdn.live.easybroadcast.io/abr_corp/73_aloula_w1dqfwm/playlist_dvr.m3u8?token=abc123xyz&expires=1893456000",
      signed,
    )

    val childQuery =
      SnrtTokenStore.getTokenQueryFor(
        "https://cdn.live.easybroadcast.io/abr_corp/73_aloula_w1dqfwm/corp/73_aloula_w1dqfwm_720p/chunks_dvr.m3u8"
      )
    assertEquals("token=abc123xyz&expires=1893456000", childQuery)
  }

  @Test
  fun snrtTokenStoreStrictlyIsolatesChannelsAndNeverUsesAbrCorpKey() {
    SnrtTokenStore.clearAll()
    val arryadiaUrl = "https://cdn.live.easybroadcast.io/abr_corp/73_arryadia_k2tgcj0/playlist_dvr.m3u8"
    val aloulaUrl = "https://cdn.live.easybroadcast.io/abr_corp/73_aloula_w1dqfwm/playlist_dvr.m3u8"
    val aloulaSegmentUrl =
      "https://edge01.cdn.live.easybroadcast.io/abr_corp/73_aloula_w1dqfwm_720p/12345.ts"

    assertEquals("73_arryadia_k2tgcj0", SnrtTokenStore.extractStreamKey(arryadiaUrl))
    assertEquals("73_aloula_w1dqfwm", SnrtTokenStore.extractStreamKey(aloulaUrl))
    assertEquals("73_aloula_w1dqfwm", SnrtTokenStore.extractStreamKey(aloulaSegmentUrl))

    SnrtTokenStore.putTokenQuery(arryadiaUrl, "token=arryadia_tok&expires=1893456000")
    assertEquals("token=arryadia_tok&expires=1893456000", SnrtTokenStore.getTokenQueryFor(arryadiaUrl))
    // Al Aoula must NOT receive Arryadia's token!
    assertEquals(null, SnrtTokenStore.getTokenQueryFor(aloulaUrl))
  }

  @Test
  fun snrtStreamResolverExtractsIframesIdsAndMaM3uUpdatesModeledOnArryadia() {
    val iframeAndIdHtml =
      """
      <iframe src="https://snrt.player.easybroadcast.io/embed/player.html?stream=73_laayoune_pgagr52"></iframe>
      <script>window.snrtCfg = {"streamId": "73_laayoune_pgagr52"};</script>
      """.trimIndent()

    val iframes = SnrtStreamResolver.extractPlayerIframeUrls(iframeAndIdHtml)
    assertEquals(
      listOf("https://snrt.player.easybroadcast.io/embed/player.html?stream=73_laayoune_pgagr52"),
      iframes,
    )

    val candidates = SnrtStreamResolver.extractStreamCandidatesFromHtml(iframeAndIdHtml)
    assertTrue(
      "https://cdn.live.easybroadcast.io/abr_corp/73_laayoune_pgagr52/playlist_dvr.m3u8" in candidates
    )
    assertTrue(
      "https://cdn.live.easybroadcast.io/ts_corp/73_laayoune_pgagr52/playlist_dvr.m3u8" in candidates
    )

    val sampleMaM3u =
      """
      #EXTM3U
      #EXTINF:-1 tvg-id="2M.ma",2M Monde
      https://example.com/2m.m3u8
      #EXTINF:-1 tvg-id="AlAoula.ma",Al Aoula
      https://cdn.live.easybroadcast.io/abr_corp/73_aloula_new123/playlist_dvr.m3u8
      #EXTINF:-1 tvg-id="Assadissa.ma",Assadissa
      https://cdnamd-hls-globecast.akamaized.net/live/ramdisk/assadissa/hls_snrt/index.m3u8
      """.trimIndent()

    val parsedUpdates = SnrtStreamResolver.parseSnrtUpdatesFromM3u(sampleMaM3u)
    assertEquals(2, parsedUpdates.size)
    assertTrue(
      "https://cdn.live.easybroadcast.io/abr_corp/73_aloula_new123/playlist_dvr.m3u8" in
        parsedUpdates["snrt_al_aoula"].orEmpty()
    )
    assertTrue(
      "https://cdnamd-hls-globecast.akamaized.net/live/ramdisk/assadissa/hls_snrt/index.m3u8" in
        parsedUpdates["snrt_assadissa"].orEmpty()
    )
  }

  @Test
  fun newsStreamResolverExtractsBbcMediaSelectorAndFrance24LiveStreams() {
    val bbcSelectorJson =
      """
      {
        "media": [
          {
            "kind": "video",
            "connection": [
              {
                "protocol": "https",
                "transferFormat": "dash",
                "href": "https:\/\/vs-cmaf-push-ww-live.akamaized.net\/x=4\/i=urn:bbc:pips:service:bbc_arabic_tv\/pc_hd_abr_v2.mpd"
              },
              {
                "protocol": "https",
                "transferFormat": "hls",
                "href": "https:\/\/vs-hls-push-ww-live.akamaized.net\/x=4\/i=urn:bbc:pips:service:bbc_arabic_tv\/pc_hd_abr_v2.m3u8"
              }
            ]
          }
        ]
      }
      """.trimIndent()

    val bbcStreams = NewsStreamResolver.extractHlsFromBbcMediaSelectorJson(bbcSelectorJson)
    assertEquals(
      listOf("https://vs-hls-push-ww-live.akamaized.net/x=4/i=urn:bbc:pips:service:bbc_arabic_tv/pc_hd_abr_v2.m3u8"),
      bbcStreams,
    )

    val france24PageHtml =
      """
      <script>window.playerConfig = {"hls": "https:\/\/live.france24.com\/hls\/live\/2037222\/F24_AR_HI_HLS\/master.m3u8"};</script>
      <iframe src="https://www.dailymotion.com/embed/video/x84499x"></iframe>
      """.trimIndent()
    val (f24Direct, f24DmIds) = NewsStreamResolver.extractFrance24PageHints(france24PageHtml)
    assertEquals(
      listOf("https://live.france24.com/hls/live/2037222/F24_AR_HI_HLS/master.m3u8"),
      f24Direct,
    )
    assertEquals(listOf("x84499x"), f24DmIds)

    val dmMetadataJson =
      """
      {
        "qualities": {
          "auto": [
            {"type": "application\/x-mpegURL", "url": "https:\/\/www.dailymotion.com\/cdn\/live\/video\/x84499x.m3u8?sec=123"}
          ]
        }
      }
      """.trimIndent()
    assertEquals(
      listOf("https://www.dailymotion.com/cdn/live/video/x84499x.m3u8?sec=123"),
      NewsStreamResolver.extractDailymotionHlsFromMetadataJson(dmMetadataJson),
    )

    val m3u =
      """
      #EXTM3U
      #EXTINF:-1 tvg-id="BBCNewsArabic.uk",BBC Arabic
      https://vs-hls-push-ww-live.akamaized.net/x=4/i=urn:bbc:pips:service:bbc_arabic_tv/pc_hd_abr_v2.m3u8
      #EXTINF:-1 tvg-id="France24Arabic.fr",France 24 Arabic
      https://cdn.france24.com/hls/live/2037222/F24_AR_HI_HLS/master.m3u8
      """.trimIndent()
    val parsed = NewsStreamResolver.parseNewsUpdatesFromM3u(m3u)
    assertEquals(1, parsed[NewsStreamResolver.KEY_BBC_ARABIC]?.size)
    assertEquals(1, parsed[NewsStreamResolver.KEY_FRANCE24_AR]?.size)
  }

  @Test
  fun ensureBuiltInSnrtChannelsUpgradesStaleBbcAndFrance24Urls() {
    val staleBbc =
      Channel(
        number = 6,
        id = "bbcnewsarabic_uk_6",
        nameAr = "بي بي سي عربي",
        nameEn = "BBC News Arabic",
        logoUrl = "",
        streamUrl = "https://vs-hls-pushb-ww.live.cf.md.bbci.co.uk/x=3/i=urn:bbc:pips:service:bbc_arabic_tv/t=3840/v=pv14/b=5070016/main.m3u8",
        epgId = "BBCNewsArabic.uk",
        category = "News",
      )
    val staleF24 =
      Channel(
        number = 5,
        id = "france24arabic_fr_5",
        nameAr = "فرانس 24",
        nameEn = "France 24 Arabic",
        logoUrl = "",
        streamUrl = "https://live.france24.com/hls/live/2037222/F24_AR_HI_HLS/master_5000.m3u8",
        epgId = "France24Arabic.fr",
        category = "News",
      )

    val upgraded =
      PlaylistRepository.ensureBuiltInSnrtChannels(
        PlaylistData(updatedAt = "12:00", epgUrl = "", channels = listOf(staleF24, staleBbc))
      )
    val bbcOut = upgraded.channels.first { it.epgId == "BBCNewsArabic.uk" }
    val f24Out = upgraded.channels.first { it.epgId == "France24Arabic.fr" }
    assertEquals(NewsStreamResolver.BBC_CANONICAL_PRIMARY, bbcOut.streamUrl)
    assertEquals(NewsStreamResolver.FRANCE24_CANONICAL_PRIMARY, f24Out.streamUrl)
    assertTrue(upgraded.channels.any { it.id == "ma_2m" })
    assertTrue(upgraded.channels.any { it.id == "ma_medi1tv" })
  }

  @Test
  fun moroccanPartnerResolverExtracts2mMedi1AndHyphenatedTokenKeys() {
    SnrtTokenStore.clearAll()

    val twoMChannel = PlaylistRepository.BUILT_IN_MOROCCAN_PARTNER_CHANNELS.first { it.id == "ma_2m" }
    val medi1Channel = PlaylistRepository.BUILT_IN_MOROCCAN_PARTNER_CHANNELS.first { it.id == "ma_medi1tv" }
    assertEquals(MoroccanPartnerResolver.KEY_2M, MoroccanPartnerResolver.canonicalKeyFor(twoMChannel))
    assertEquals(MoroccanPartnerResolver.KEY_MEDI1TV, MoroccanPartnerResolver.canonicalKeyFor(medi1Channel))
    // Ensure Medi1TV routes through MoroccanPartnerResolver (medi1tv.com Referer) and not SnrtStreamResolver
    assertFalse(SnrtStreamResolver.isSnrtOrEasyBroadcast(medi1Channel))

    val hyphenUrl = "https://cdn.live.easybroadcast.io/abr_corp/83_medi1tv-arabic_g90v4ec/playlist_dvr.m3u8"
    assertEquals("83_medi1tv-arabic_g90v4ec", SnrtTokenStore.extractStreamKey(hyphenUrl))
    SnrtTokenStore.putTokenQuery(hyphenUrl, "token=m1tok&expires=1893456000")
    assertEquals(
      "token=m1tok&expires=1893456000",
      SnrtTokenStore.getTokenQueryFor("https://cdn.live.easybroadcast.io/abr_corp/83_medi1tv-arabic_g90v4ec/tracks-v1a1/mono.m3u8"),
    )

    val twoMHtml =
      """
      <script>window.liveConfig = {"hls": "https:\/\/cdnamd-hls-globecast.akamaized.net\/live\/ramdisk\/2m_monde\/hls_video_ts\/2m_monde.m3u8"};</script>
      <iframe src="https://www.dailymotion.com/embed/video/x842mlive"></iframe>
      """.trimIndent()
    val twoMHints = MoroccanPartnerResolver.extract2mPageHints(twoMHtml)
    assertEquals(
      listOf("https://cdnamd-hls-globecast.akamaized.net/live/ramdisk/2m_monde/hls_video_ts/2m_monde.m3u8"),
      twoMHints.directM3u8s,
    )
    assertEquals(listOf("x842mlive"), twoMHints.dailymotionIds)

    val medi1Html =
      """
      <script>player.setup({streamId: "83_medi1tv-arabic_g90v4ec", backup: "https:\/\/streaming1.medi1tv.com\/live\/smil:medi1ar.smil\/playlist.m3u8"});</script>
      """.trimIndent()
    val medi1Hints = MoroccanPartnerResolver.extractMedi1PageHints(medi1Html)
    assertTrue(
      "https://cdn.live.easybroadcast.io/abr_corp/83_medi1tv-arabic_g90v4ec/playlist.m3u8" in
        medi1Hints.directM3u8s
    )
    assertTrue(
      "https://streaming1.medi1tv.com/live/smil:medi1ar.smil/playlist.m3u8" in
        medi1Hints.directM3u8s
    )

    assertTrue(MoroccanPartnerResolver.isRawIpUrl("http://185.9.2.18/chid_218/index.m3u8"))
    assertFalse(MoroccanPartnerResolver.isRawIpUrl(MoroccanPartnerResolver.CANONICAL_2M_PRIMARY))
    assertTrue(
      MoroccanPartnerResolver.isStalePartnerUrl(
        MoroccanPartnerResolver.KEY_2M,
        "http://185.9.2.18/chid_218/index.m3u8",
      )
    )
    assertTrue(
      MoroccanPartnerResolver.isStalePartnerUrl(
        MoroccanPartnerResolver.KEY_MEDI1TV,
        "https://cdn.live.easybroadcast.io/abr_corp/83_medi1tv-arabic_g90v4ec/playlist_dvr.m3u8",
      )
    )
    assertEquals(
      "http://www.radio2m.ma/",
      MoroccanPartnerResolver.refererOriginForUrl(
        MoroccanPartnerResolver.CANONICAL_2M_GLOBECAST_EDS,
        MoroccanPartnerResolver.KEY_2M,
      ).first,
    )

    assertTrue(
      MoroccanPartnerResolver.isStalePartnerUrl(
        MoroccanPartnerResolver.KEY_2M,
        "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/2m_monde/live.livx/playlist.m3u8",
      )
    )

    val m3u =
      """
      #EXTM3U
      #EXTINF:-1 tvg-id="2M.ma",2M Monde
      http://185.9.2.18/chid_218/index.m3u8
      #EXTINF:-1 tvg-id="2M.ma",2M Monde Redge Stale
      https://r.eu.cdn-redge.media/livehls/oeu/mt/live/2m_monde/live.livx/playlist.m3u8
      #EXTINF:-1 tvg-id="2M.ma",2M Monde Official
      ${MoroccanPartnerResolver.CANONICAL_2M_GLOBECAST_EDS}
      #EXTINF:-1 tvg-id="Medi1TV.ma",Medi1 TV
      https://cdn.live.easybroadcast.io/abr_corp/83_medi1tv-arabic_g90v4ec/playlist.m3u8
      """.trimIndent()
    val parsed = MoroccanPartnerResolver.parsePartnerUpdatesFromM3u(m3u)
    assertEquals(
      listOf(MoroccanPartnerResolver.CANONICAL_2M_PRIMARY),
      parsed[MoroccanPartnerResolver.KEY_2M],
    )
    assertTrue((parsed[MoroccanPartnerResolver.KEY_MEDI1TV]?.size ?: 0) >= 1)
  }

  @Test
  fun franceTntStreamResolverExtractsHintsParsesM3uAndBlocksRawIps() {
    val france24Fr = PlaylistRepository.BUILT_IN_FRANCE_TNT_CHANNELS.first { it.id == "fr_france24" }
    val arte = PlaylistRepository.BUILT_IN_FRANCE_TNT_CHANNELS.first { it.id == "fr_arte" }
    val franceinfo = PlaylistRepository.BUILT_IN_FRANCE_TNT_CHANNELS.first { it.id == "fr_franceinfo" }
    val france24Ar = PlaylistRepository.INSTANT_FALLBACK_CHANNELS.first { it.id == "france24_ar" }

    assertEquals(FranceTntStreamResolver.KEY_FRANCE24_FR, FranceTntStreamResolver.canonicalKeyFor(france24Fr))
    assertEquals(FranceTntStreamResolver.KEY_ARTE_FR, FranceTntStreamResolver.canonicalKeyFor(arte))
    assertEquals(FranceTntStreamResolver.KEY_FRANCEINFO, FranceTntStreamResolver.canonicalKeyFor(franceinfo))
    // Arabic France 24 must NOT collide with French TNT France 24, and French France 24 must NOT collide with NewsStreamResolver
    assertEquals(null, FranceTntStreamResolver.canonicalKeyFor(france24Ar))
    assertEquals(null, NewsStreamResolver.canonicalKeyFor(france24Fr))
    assertEquals(NewsStreamResolver.KEY_FRANCE24_AR, NewsStreamResolver.canonicalKeyFor(france24Ar))

    val tf1 = PlaylistRepository.BUILT_IN_FRANCE_TNT_CHANNELS.first { it.id == "fr_tf1" }
    val m6 = PlaylistRepository.BUILT_IN_FRANCE_TNT_CHANNELS.first { it.id == "fr_m6" }
    val lci = PlaylistRepository.BUILT_IN_FRANCE_TNT_CHANNELS.first { it.id == "fr_lci" }
    val bfmBusiness = PlaylistRepository.BUILT_IN_FRANCE_TNT_CHANNELS.first { it.id == "fr_bfmbusiness" }

    assertEquals(FranceTntStreamResolver.KEY_TF1, FranceTntStreamResolver.canonicalKeyFor(tf1))
    assertEquals(FranceTntStreamResolver.KEY_M6, FranceTntStreamResolver.canonicalKeyFor(m6))
    assertEquals(FranceTntStreamResolver.KEY_LCI, FranceTntStreamResolver.canonicalKeyFor(lci))
    assertEquals(FranceTntStreamResolver.KEY_BFM_BUSINESS, FranceTntStreamResolver.canonicalKeyFor(bfmBusiness))
    assertTrue(bfmBusiness.logoUrl.contains("Logo_BFM_Business_2020.svg"))

    // Verify all 43 French logos use valid Wikimedia Commons / fr.wikipedia URLs (KTO removed)
    assertEquals(43, PlaylistRepository.BUILT_IN_FRANCE_TNT_CHANNELS.size)
    PlaylistRepository.BUILT_IN_FRANCE_TNT_CHANNELS.forEach { ch ->
      assertTrue("Missing logo for ${ch.id}", ch.logoUrl.startsWith("https://"))
      if (ch.id != "fr_euronews" && ch.id != "fr_france24") {
        assertTrue("Expected verified SVG thumbnail URL for ${ch.id}", ch.logoUrl.contains(".svg?width="))
      }
    }

    // Legacy broken BFM Business logo upgrades cleanly on app upgrade
    val legacyBfmBiz = bfmBusiness.copy(logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Logo_BFM_Business.svg?width=320")
    val repaired =
      PlaylistRepository.ensureBuiltInSnrtChannels(
        PlaylistData(updatedAt = "12:00", epgUrl = "", channels = listOf(legacyBfmBiz))
      )
    assertEquals(
      "https://commons.wikimedia.org/wiki/Special:FilePath/Logo_BFM_Business_2020.svg?width=320",
      repaired.channels.first { it.id == "fr_bfmbusiness" }.logoUrl,
    )

    val arteConfigJson =
      """
      {"data":{"attributes":{"streams":[
        {"url":"https:\/\/artesimulcast.akamaized.net\/hls\/live\/2031003\/artelive_fr\/master_v720.m3u8","protocol":"HLS","geoblocking":null}
      ]}}}
      """.trimIndent()
    assertEquals(
      listOf("https://artesimulcast.akamaized.net/hls/live/2031003/artelive_fr/master_v720.m3u8"),
      FranceTntStreamResolver.extractArteLiveHlsFromConfigJson(arteConfigJson),
    )

    val dmLiveJson = """{"list":[{"id":"x4rdeu6"},{"id":"x8c1h7s"}]}"""
    assertEquals(listOf("x4rdeu6", "x8c1h7s"), FranceTntStreamResolver.extractDailymotionLiveIdsFromJson(dmLiveJson))

    val pageHtml =
      """
      <script>cfg = {hls: "https:\/\/artesimulcast.akamaized.net\/hls\/live\/2031003\/artelive_fr\/index.m3u8"};</script>
      <iframe src="https://www.dailymotion.com/embed/video/x4rdeu6"></iframe>
      <script src="https://geo.dailymotion.com/player/x5tv2.js?video=x82599a"></script>
      """.trimIndent()
    val hints = FranceTntStreamResolver.extractPageHints(pageHtml)
    assertEquals(
      listOf("https://artesimulcast.akamaized.net/hls/live/2031003/artelive_fr/index.m3u8"),
      hints.directM3u8s,
    )
    assertEquals(listOf("x4rdeu6", "x82599a"), hints.dailymotionIds)

    val frM3u =
      """
      #EXTM3U
      #EXTINF:-1 tvg-id="BFMTV.fr",BFMTV
      http://198.51.100.12/bfmtv/index.m3u8
      #EXTINF:-1 tvg-id="BFMTV.fr",BFMTV Official
      https://ncdn-live-bfm.pfd.sfr.net/shls/LIVE${'$'}BFM_TV/index.m3u8
      #EXTINF:-1 tvg-id="Arte.fr",ARTE Français
      https://artesimulcast.akamaized.net/hls/live/2031003/artelive_fr/index.m3u8
      #EXTINF:-1 tvg-id="TF1.fr",TF1
      https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/tf1.m3u8
      #EXTINF:-1 tvg-id="M6.fr",M6
      https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/m6plus/m6.m3u8
      """.trimIndent()
    val updates = FranceTntStreamResolver.parseFranceUpdatesFromM3u(frM3u)
    assertEquals(
      listOf("https://ncdn-live-bfm.pfd.sfr.net/shls/LIVE\$BFM_TV/index.m3u8"),
      updates[FranceTntStreamResolver.KEY_BFMTV],
    )
    assertEquals(
      listOf("https://artesimulcast.akamaized.net/hls/live/2031003/artelive_fr/index.m3u8"),
      updates[FranceTntStreamResolver.KEY_ARTE_FR],
    )
    assertEquals(
      listOf("https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/tf1.m3u8"),
      updates[FranceTntStreamResolver.KEY_TF1],
    )
    assertEquals(
      listOf("https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/m6plus/m6.m3u8"),
      updates[FranceTntStreamResolver.KEY_M6],
    )
    assertEquals(
      "https://www.tf1.fr/",
      FranceTntStreamResolver.effectiveRefererForUrl(
        FranceTntStreamResolver.CANONICAL_TF1_PARATV,
        "https://default.example/",
      ),
    )
    assertEquals("https://default.example/", FranceTntStreamResolver.effectiveRefererForUrl(tf1.streamUrl, "https://default.example/"))
    assertEquals(
      "https://www.m6.fr/",
      FranceTntStreamResolver.effectiveRefererForUrl(
        "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/m6plus/m6.m3u8",
        "https://default.example/",
      ),
    )
    assertEquals("https://default.example/", FranceTntStreamResolver.effectiveRefererForUrl(m6.streamUrl, "https://default.example/"))

    AppLanguage.entries.forEach { lang ->
      assertNotNull(PlaylistRepository.snrtHourlyTitles(arte, lang))
      assertNotNull(PlaylistRepository.snrtHourlyTitles(franceinfo, lang))
    }
  }

  @Test
  fun applyCategoryChannelOrdersReordersIndependentlyPerCategory() {
    val initial = PlaylistRepository.INSTANT_FALLBACK_CHANNELS
    val customOrders =
      mapOf(
        PlaylistRepository.CATEGORY_SNRT_MAROC to listOf("epg:2m.ma", "epg:medi1tv.ma", "epg:arryadia.ma"),
        PlaylistRepository.CATEGORY_NEWS to listOf("epg:bbcnewsarabic.uk", "epg:france24arabic.fr"),
      )

    val reordered = PlaylistRepository.applyCategoryChannelOrders(initial, customOrders)
    assertEquals(initial.size, reordered.size)
    assertEquals((1..initial.size).toList(), reordered.map { it.number })

    val newsOrdered = reordered.filter { it.category == PlaylistRepository.CATEGORY_NEWS }
    assertEquals("france24_ar", newsOrdered[0].id)
    assertEquals("aljazeera_ar", newsOrdered[1].id)

    val marocOrdered = reordered.filter { it.category == PlaylistRepository.CATEGORY_SNRT_MAROC }
    assertEquals("ma_2m", marocOrdered[0].id)
    assertEquals("ma_medi1tv", marocOrdered[1].id)
    assertEquals("snrt_arryadia", marocOrdered[2].id)
    assertEquals(9, marocOrdered.size)

    val franceOrdered = reordered.filter { it.category == PlaylistRepository.CATEGORY_FRANCE_TNT }
    assertEquals(44, franceOrdered.size)
  }

  @Test
  fun dynamicDohDnsEncodesWireQueryAndDecodesAAndAaaaResponses() {
    val query = DynamicDohDns.buildDnsWireQuery("arte.tv", recordType = 1, transactionId = 0x4242)
    assertTrue(query.size > 12)
    assertEquals(0x42.toByte(), query[0])
    assertEquals(0x42.toByte(), query[1])
    assertEquals(0x01.toByte(), query[5]) // QDCOUNT = 1

    // Build synthetic RFC 1035/8484 A-record response matching the query question
    val packet = ByteArrayOutputStream()
    // Header: ID=0x4242, Flags=0x8180 (QR=1, RD=1, RA=1, RCODE=0), QD=1, AN=1, NS=0, AR=0
    packet.write(byteArrayOf(0x42, 0x42, 0x81.toByte(), 0x80.toByte(), 0x00, 0x01, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00))
    // Echo Question section from query[12..]
    packet.write(query, 12, query.size - 12)
    // Answer: compressed pointer 0xC0 0x0C, TYPE=1 (A), CLASS=1 (IN), TTL=120, RDLENGTH=4, IP=93.184.216.34
    packet.write(
      byteArrayOf(
        0xC0.toByte(), 0x0C,
        0x00, 0x01,
        0x00, 0x01,
        0x00, 0x00, 0x00, 0x78,
        0x00, 0x04,
        93, 184.toByte(), 216.toByte(), 34,
      )
    )

    val (addresses, ttl) = DynamicDohDns.parseDnsWireResponse(packet.toByteArray(), expectedType = 1)
    assertEquals(1, addresses.size)
    assertEquals("93.184.216.34", addresses[0].hostAddress)
    assertEquals(120L, ttl)
  }

  @Test
  fun networkRuntimeConfigRoutesFranceTntThroughHlsProxyWithoutTouchingMoroccanOrNewsStreams() {
    val prefs =
      NetworkPreferences(
        dohProvider = DohProvider.DNS_SB,
        hlsProxyUrl = "https://my-relay.workers.dev/?url=",
        proxyFranceTntOnly = true,
      )

    assertTrue(NetworkRuntimeConfig.isValidProxyTemplate(prefs.hlsProxyUrl))
    assertFalse(NetworkRuntimeConfig.isValidProxyTemplate("ftp://invalid"))

    // French TNT streams & Dailymotion embeds should proxy cleanly
    val arteUrl = "https://artesimulcast.akamaized.net/hls/live/2031003/artelive_fr/master_v720.m3u8"
    val proxiedArte = NetworkRuntimeConfig.maybeRewriteWithProxy(arteUrl, prefs)
    assertTrue(proxiedArte.startsWith("https://my-relay.workers.dev/?url=https%3A%2F%2F"))
    // Avoid double-wrapping already proxied URL
    assertFalse(NetworkRuntimeConfig.shouldProxyUrl(proxiedArte, prefs))

    val publicSenatDm = "https://www.dailymotion.com/player/metadata/video/x82599a"
    assertTrue(NetworkRuntimeConfig.shouldProxyUrl(publicSenatDm, prefs))

    // Moroccan & Arabic News streams must remain direct when proxyFranceTntOnly = true
    assertFalse(
      NetworkRuntimeConfig.shouldProxyUrl(
        MoroccanPartnerResolver.CANONICAL_2M_GLOBECAST_EDS,
        prefs,
      )
    )
    assertFalse(
      NetworkRuntimeConfig.shouldProxyUrl(
        "https://live.france24.com/hls/live/2037222/F24_AR_HI_HLS/master.m3u8",
        prefs,
      )
    )
    assertTrue(
      NetworkRuntimeConfig.shouldProxyUrl(
        "https://live.france24.com/hls/live/2037179/F24_FR_HI_HLS/master.m3u8",
        prefs,
      )
    )
    // Logos and DoH resolvers never route through HLS proxy
    assertFalse(
      NetworkRuntimeConfig.shouldProxyUrl(
        "https://commons.wikimedia.org/wiki/Special:FilePath/Arte_Logo_2017.svg?width=320",
        prefs.copy(proxyFranceTntOnly = false),
      )
    )
  }

  @Test
  fun selectingAlreadyActiveChannelReusesPlaybackUnlessErroredOrSwitched() {
    assertTrue(
      MubasherViewModel.shouldReuseActivePlayback(
        currentChannelId = "aljazeera_ar",
        targetChannelId = "aljazeera_ar",
        status = PlaybackStatus.Playing,
      )
    )
    assertTrue(
      MubasherViewModel.shouldReuseActivePlayback(
        currentChannelId = "fr_bfmtv",
        targetChannelId = "fr_bfmtv",
        status = PlaybackStatus.Buffering,
      )
    )
    assertTrue(
      MubasherViewModel.shouldReuseActivePlayback(
        currentChannelId = "fr_arte",
        targetChannelId = "fr_arte",
        status = PlaybackStatus.Reconnecting(1, 4),
      )
    )
    // Clicking a failing/idle channel or switching to a different channel must tune
    assertFalse(
      MubasherViewModel.shouldReuseActivePlayback(
        currentChannelId = "fr_arte",
        targetChannelId = "fr_arte",
        status = PlaybackStatus.Error("HTTP 403", isGeoBlocked = true),
      )
    )
    assertFalse(
      MubasherViewModel.shouldReuseActivePlayback(
        currentChannelId = "fr_arte",
        targetChannelId = "fr_arte",
        status = PlaybackStatus.Idle,
      )
    )
    assertFalse(
      MubasherViewModel.shouldReuseActivePlayback(
        currentChannelId = "aljazeera_ar",
        targetChannelId = "alarabiya",
        status = PlaybackStatus.Playing,
      )
    )
  }

  @Test
  fun nextAndPreviousChannelWrapWithinSelectedCategoryInsteadOfAllChannels() {
    val all = PlaylistRepository.INSTANT_FALLBACK_CHANNELS
    val franceState = MubasherUiState(channels = all, selectedCategory = CategoryKeys.FRANCE_TNT)
    val franceFirstGlobalIdx = all.indexOfFirst { it.id == "fr_france24" }
    val franceLastGlobalIdx = all.indexOfFirst { it.id == franceState.sidebarChannels.last().id }

    // From last channel of France TNT, Next must wrap back to first channel of France TNT (NOT News index 0)
    assertEquals(
      franceFirstGlobalIdx,
      MubasherViewModel.resolveAdjacentChannelIndex(
        allChannels = all,
        scopedChannels = franceState.sidebarChannels,
        currentIndex = franceLastGlobalIdx,
        step = +1,
      ),
    )

    // From first channel of France TNT, Previous must wrap back to last channel of France TNT
    assertEquals(
      franceLastGlobalIdx,
      MubasherViewModel.resolveAdjacentChannelIndex(
        allChannels = all,
        scopedChannels = franceState.sidebarChannels,
        currentIndex = franceFirstGlobalIdx,
        step = -1,
      ),
    )

    // Moroccan TV category wraps strictly between Al Aoula and Medi1 TV
    val marocState = MubasherUiState(channels = all, selectedCategory = CategoryKeys.SNRT_MAROC)
    val aoulaGlobalIdx = all.indexOfFirst { it.id == "snrt_al_aoula" }
    val medi1GlobalIdx = all.indexOfFirst { it.id == "ma_medi1tv" }
    assertEquals(
      aoulaGlobalIdx,
      MubasherViewModel.resolveAdjacentChannelIndex(
        allChannels = all,
        scopedChannels = marocState.sidebarChannels,
        currentIndex = medi1GlobalIdx,
        step = +1,
      ),
    )

    // Favorites wraps within favorited channels only
    val favState =
      MubasherUiState(
        channels = all,
        selectedCategory = CategoryKeys.FAVORITES,
        favoriteIds = setOf("aljazeera_ar", "ma_2m"),
      )
    val ajIdx = all.indexOfFirst { it.id == "aljazeera_ar" }
    val twoMIdx = all.indexOfFirst { it.id == "ma_2m" }
    assertEquals(
      ajIdx,
      MubasherViewModel.resolveAdjacentChannelIndex(
        allChannels = all,
        scopedChannels = favState.sidebarChannels,
        currentIndex = twoMIdx,
        step = +1,
      ),
    )

    // Empty favorites safely falls back to all channels
    val emptyFavState =
      MubasherUiState(
        channels = all,
        selectedCategory = CategoryKeys.FAVORITES,
        favoriteIds = emptySet(),
      )
    assertEquals(
      0,
      MubasherViewModel.resolveAdjacentChannelIndex(
        allChannels = all,
        scopedChannels = emptyFavState.sidebarChannels,
        currentIndex = all.lastIndex,
        step = +1,
      ),
    )
  }

  @Test
  fun localNetworkProxyParsesEveryProxyAndIsolatesFranceTntTraffic() {
    try {
      // 1. Host & port parsing (including pasted scheme or host:port)
      val (parsedHost, parsedPort) =
        NetworkRuntimeConfig.parseHostAndPort("http://192.168.1.42:8080/", "", NetworkProxyMode.HTTP)
      assertEquals("192.168.1.42", parsedHost)
      assertEquals(8080, parsedPort)
      assertTrue(NetworkRuntimeConfig.isValidNetworkProxy(NetworkProxyMode.HTTP, parsedHost, parsedPort))
      assertFalse(NetworkRuntimeConfig.isValidNetworkProxy(NetworkProxyMode.HTTP, "", 8080))
      assertFalse(NetworkRuntimeConfig.isValidNetworkProxy(NetworkProxyMode.SOCKS, "192.168.1.42", 70000))
      assertTrue(NetworkRuntimeConfig.isValidNetworkProxy(NetworkProxyMode.NONE, "", 8080))

      // 2. Configure Every Proxy HTTP on 192.168.1.42:8080 scoped to France TNT only
      NetworkRuntimeConfig.update(
        NetworkPreferences(
          networkProxyMode = NetworkProxyMode.HTTP,
          networkProxyHost = "192.168.1.42",
          networkProxyPort = 8080,
          proxyFranceTntOnly = true,
        )
      )

      val france2 = PlaylistRepository.BUILT_IN_FRANCE_TNT_CHANNELS.first { it.id == "fr_france2" }
      NetworkRuntimeConfig.setActivePlaybackChannel(france2)
      assertTrue(NetworkRuntimeConfig.isActivePlaybackFranceTnt())

      // France TNT stream & generic CDN chunk during France 2 playback go through Every Proxy
      val frProxies =
        DynamicNetworkProxySelector.select(
          java.net.URI("https://live-francetv.akamaized.net/chunk_001.ts")
        )
      assertEquals(1, frProxies.size)
      assertEquals(java.net.Proxy.Type.HTTP, frProxies[0].type())
      val addr = frProxies[0].address() as java.net.InetSocketAddress
      assertEquals("192.168.1.42", addr.hostString)
      assertEquals(8080, addr.port)

      val genericFranceChunk =
        DynamicNetworkProxySelector.select(
          java.net.URI("https://d123456.cloudfront.net/hls/seg-91.m4s")
        )
      assertEquals(java.net.Proxy.Type.HTTP, genericFranceChunk[0].type())

      // Even while watching France 2, background Moroccan/News/Logo/DoH/GitHub/LAN requests stay DIRECT
      listOf(
        "https://cdn.live.easybroadcast.io/abr_corp/73_aloula_w1dqfwm/playlist_dvr.m3u8",
        MoroccanPartnerResolver.CANONICAL_2M_GLOBECAST_EDS,
        "https://live-hls-web-aja.getaj.net/AJA/index.m3u8",
        "https://live.france24.com/hls/live/2037222/F24_AR_HI_HLS/master.m3u8",
        "https://commons.wikimedia.org/wiki/Special:FilePath/France_2_2018.svg?width=320",
        "https://doh.dns.sb/dns-query",
        "https://gist.githubusercontent.com/rakki29/test.m3u",
        "http://192.168.1.42:8080/status",
      ).forEach { directUrl ->
        val selected = DynamicNetworkProxySelector.select(java.net.URI(directUrl))
        assertEquals("Expected NO_PROXY for $directUrl", java.net.Proxy.NO_PROXY, selected[0])
      }

      // Switching playback to Al Jazeera disables generic-CDN proxy fallback while still proxying explicit France hosts
      val aj = PlaylistRepository.INSTANT_FALLBACK_CHANNELS.first { it.id == "aljazeera_ar" }
      NetworkRuntimeConfig.setActivePlaybackChannel(aj)
      assertFalse(NetworkRuntimeConfig.isActivePlaybackFranceTnt())
      assertEquals(
        java.net.Proxy.NO_PROXY,
        DynamicNetworkProxySelector.select(java.net.URI("https://d123456.cloudfront.net/hls/seg.m4s"))[0],
      )

      // BFM Business is free-to-air outside France and blocked behind VPN/proxy IPs, so keep it direct
      val bfmBusiness = PlaylistRepository.BUILT_IN_FRANCE_TNT_CHANNELS.first { it.id == "fr_bfmbusiness" }
      NetworkRuntimeConfig.setActivePlaybackChannel(bfmBusiness)
      assertFalse(NetworkRuntimeConfig.isActivePlaybackFranceTnt())
      assertEquals(
        java.net.Proxy.NO_PROXY,
        DynamicNetworkProxySelector.select(java.net.URI(bfmBusiness.streamUrl))[0],
      )
      assertFalse(NetworkRuntimeConfig.shouldProxyUrl(bfmBusiness.streamUrl, NetworkPreferences(hlsProxyUrl = "https://relay.workers.dev/?url=", proxyFranceTntOnly = true)))

      // GitHub API release checks always bypass user proxy
      assertEquals(
        java.net.Proxy.NO_PROXY,
        DynamicNetworkProxySelector.select(java.net.URI("https://api.github.com/repos/rakkikhalid-eng/LiveTV/releases/latest"))[0],
      )

      // 3. When proxyFranceTntOnly = false with SOCKS5, non-France channels also use SOCKS proxy
      NetworkRuntimeConfig.update(
        NetworkPreferences(
          networkProxyMode = NetworkProxyMode.SOCKS,
          networkProxyHost = "192.168.1.42",
          networkProxyPort = 1080,
          proxyFranceTntOnly = false,
        )
      )
      val socksAj =
        DynamicNetworkProxySelector.select(java.net.URI("https://live-hls-web-aja.getaj.net/AJA/index.m3u8"))
      assertEquals(java.net.Proxy.Type.SOCKS, socksAj[0].type())
      assertEquals(1080, (socksAj[0].address() as java.net.InetSocketAddress).port)
    } finally {
      NetworkRuntimeConfig.update(NetworkPreferences())
      NetworkRuntimeConfig.setActivePlaybackFranceTnt(false)
    }
  }

  @Test
  fun categoryPersistenceRestoresSavedCategoryAndFallsBackSafely() {
    val available =
      listOf(
        CategoryKeys.ALL,
        CategoryKeys.FAVORITES,
        CategoryKeys.NEWS,
        CategoryKeys.SNRT_MAROC,
        CategoryKeys.FRANCE_TNT,
      )
    assertEquals(
      CategoryKeys.FRANCE_TNT,
      MubasherViewModel.resolveRestoredCategory("France TNT", available),
    )
    assertEquals(
      CategoryKeys.SNRT_MAROC,
      MubasherViewModel.resolveRestoredCategory("snrt maroc", available),
    )
    assertEquals(
      CategoryKeys.FAVORITES,
      MubasherViewModel.resolveRestoredCategory(CategoryKeys.FAVORITES, available),
    )
    assertEquals(
      CategoryKeys.ALL,
      MubasherViewModel.resolveRestoredCategory("  ", available),
    )
    assertEquals(
      CategoryKeys.ALL,
      MubasherViewModel.resolveRestoredCategory("RemovedCustomGroup", available),
    )
  }

  @Test
  fun appUpdateCheckerParsesLatestReleaseAndComparesSemanticVersions() {
    assertTrue(AppUpdateChecker.isNewerVersion("v1.1", "1.0"))
    assertTrue(AppUpdateChecker.isNewerVersion("v1.2.0", "1.1"))
    assertTrue(AppUpdateChecker.isNewerVersion("2.0", "1.9.5"))
    assertFalse(AppUpdateChecker.isNewerVersion("v1.1", "1.1"))
    assertFalse(AppUpdateChecker.isNewerVersion("v1.0.5", "1.1"))

    val releaseJson =
      """
      {
        "tag_name": "v1.2",
        "name": "LiveTV v1.2",
        "body": "Bug fixes and TNT improvements",
        "html_url": "https://github.com/rakkikhalid-eng/LiveTV/releases/tag/v1.2",
        "assets": [
          {
            "name": "LiveTV-v1.2.apk",
            "browser_download_url": "https://github.com/rakkikhalid-eng/LiveTV/releases/download/v1.2/LiveTV-v1.2.apk"
          }
        ]
      }
      """.trimIndent()
    val info = AppUpdateChecker.parseLatestReleaseJson(releaseJson, currentVersion = "1.1")
    assertEquals("1.2", info.latestVersion)
    assertTrue(info.hasUpdate)
    assertEquals(
      "https://github.com/rakkikhalid-eng/LiveTV/releases/download/v1.2/LiveTV-v1.2.apk",
      info.downloadUrl,
    )
  }

  @Test
  fun franceTntSourcePriorityOrdersCandidatesCorrectly() {
    val configured = listOf("https://www.tf1.fr/tf1/direct", "https://cdn.example.com/configured/tf1.m3u8")
    val paraTv = listOf("https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/tf1.m3u8")
    val official = listOf("https://live-hls.tf1.fr/tf1/master.m3u8")
    val other = listOf("https://mirror.example.org/free-tv/tf1.m3u8")

    val autoOrder =
      FranceTntStreamResolver.orderCandidatesByPriority(
        priority = FranceTntSourcePriority.AUTO,
        configuredUrls = configured,
        paraTvUrls = paraTv,
        officialUrls = official,
        otherUrls = other,
      )
    assertFalse(autoOrder.any { it.contains("/tf1/direct") })
    assertEquals(
      listOf(
        "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/tf1.m3u8",
        "https://live-hls.tf1.fr/tf1/master.m3u8",
        "https://mirror.example.org/free-tv/tf1.m3u8",
        "https://cdn.example.com/configured/tf1.m3u8",
      ),
      autoOrder,
    )

    val paraTvOrder =
      FranceTntStreamResolver.orderCandidatesByPriority(
        priority = FranceTntSourcePriority.PARATV_FIRST,
        configuredUrls = configured,
        paraTvUrls = paraTv,
        officialUrls = official,
        otherUrls = other,
      )
    assertEquals(
      listOf(
        "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/tf1.m3u8",
        "https://cdn.example.com/configured/tf1.m3u8",
        "https://live-hls.tf1.fr/tf1/master.m3u8",
        "https://mirror.example.org/free-tv/tf1.m3u8",
      ),
      paraTvOrder,
    )

    val officialOrder =
      FranceTntStreamResolver.orderCandidatesByPriority(
        priority = FranceTntSourcePriority.OFFICIAL_FIRST,
        configuredUrls = configured,
        paraTvUrls = paraTv,
        officialUrls = official,
        otherUrls = other,
      )
    assertEquals(
      listOf(
        "https://live-hls.tf1.fr/tf1/master.m3u8",
        "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/tf1.m3u8",
        "https://mirror.example.org/free-tv/tf1.m3u8",
        "https://cdn.example.com/configured/tf1.m3u8",
      ),
      officialOrder,
    )

    val otherOrder =
      FranceTntStreamResolver.orderCandidatesByPriority(
        priority = FranceTntSourcePriority.OTHER_FIRST,
        configuredUrls = configured,
        paraTvUrls = paraTv,
        officialUrls = official,
        otherUrls = other,
      )
    assertEquals(
      listOf(
        "https://mirror.example.org/free-tv/tf1.m3u8",
        "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/tf1.m3u8",
        "https://live-hls.tf1.fr/tf1/master.m3u8",
        "https://cdn.example.com/configured/tf1.m3u8",
      ),
      otherOrder,
    )
  }

  @Test
  fun franceTntIsPlayableStreamUrlRejectsWebpagesAndBuiltInBackupsAreClean() {
    assertFalse(FranceTntStreamResolver.isPlayableStreamUrl("https://www.tf1.fr/tf1/direct"))
    assertFalse(FranceTntStreamResolver.isPlayableStreamUrl("https://www.france.tv/france-4/direct.html"))
    assertFalse(FranceTntStreamResolver.isPlayableStreamUrl(""))

    assertTrue(
      FranceTntStreamResolver.isPlayableStreamUrl(
        "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/tf1.m3u8"
      )
    )
    assertTrue(
      FranceTntStreamResolver.isPlayableStreamUrl(
        FranceTntStreamResolver.CANONICAL_M6_REDGE
      )
    )

    assertFalse(
      PlaylistRepository.BUILT_IN_FRANCE_TNT_CHANNELS.any {
        it.id == "fr_lcp" || it.id == "fr_publicsenat"
      }
    )

    PlaylistRepository.BUILT_IN_FRANCE_TNT_CHANNELS.forEach { channel ->
      assertTrue(
        "Built-in French channel ${channel.id} has non-playable backupStreamUrl: ${channel.backupStreamUrl}",
        channel.backupStreamUrl.isBlank() ||
          FranceTntStreamResolver.isPlayableStreamUrl(channel.backupStreamUrl),
      )
    }
  }

  @Test
  fun franceTntRememberedUrlsIsolateProxyAndDirectModes() {
    val directPrefs = NetworkPreferences(rememberWorkingFranceStreams = true)
    val proxyPrefs =
      NetworkPreferences(
        networkProxyMode = NetworkProxyMode.HTTP,
        networkProxyHost = "192.168.1.42",
        networkProxyPort = 8080,
        rememberWorkingFranceStreams = true,
      )
    val directUrl = "https://cdn.example.com/direct/tf1.m3u8"
    val proxyUrl = "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/tf1.m3u8"
    val tf1Channel = PlaylistRepository.BUILT_IN_FRANCE_TNT_CHANNELS.first { it.id == "fr_tf1" }

    try {
      FranceTntStreamResolver.clearRememberedUrls()

      FranceTntStreamResolver.rememberWorkingUrl(
        FranceTntStreamResolver.KEY_TF1,
        directUrl,
        directPrefs,
      )
      FranceTntStreamResolver.rememberWorkingUrl(
        FranceTntStreamResolver.KEY_TF1,
        proxyUrl,
        proxyPrefs,
      )

      assertEquals(
        directUrl,
        FranceTntStreamResolver.getRememberedUrl(FranceTntStreamResolver.KEY_TF1, directPrefs),
      )
      assertEquals(
        proxyUrl,
        FranceTntStreamResolver.getRememberedUrl(FranceTntStreamResolver.KEY_TF1, proxyPrefs),
      )

      // Invalidating a failed URL in proxy scope keeps direct scope intact
      FranceTntStreamResolver.invalidateRememberedUrl(tf1Channel, proxyUrl, proxyPrefs)
      assertEquals(
        null,
        FranceTntStreamResolver.getRememberedUrl(FranceTntStreamResolver.KEY_TF1, proxyPrefs),
      )
      assertEquals(
        directUrl,
        FranceTntStreamResolver.getRememberedUrl(FranceTntStreamResolver.KEY_TF1, directPrefs),
      )

      FranceTntStreamResolver.clearRememberedUrls()
      assertEquals(
        null,
        FranceTntStreamResolver.getRememberedUrl(FranceTntStreamResolver.KEY_TF1, directPrefs),
      )
    } finally {
      FranceTntStreamResolver.clearRememberedUrls()
      NetworkRuntimeConfig.update(NetworkPreferences())
    }
  }

  @Test
  fun franceTntRedgePriorityAndPerChannelOverridesWorkForTf1AndM6Groups() {
    val prefs =
      NetworkPreferences(
        franceTntSourcePriority = FranceTntSourcePriority.OFFICIAL_FIRST,
        franceChannelSourceOverrides =
          mapOf(
            FranceTntStreamResolver.KEY_TF1 to ChannelSourceOverride.PARATV,
            FranceTntStreamResolver.KEY_M6 to ChannelSourceOverride.REDGE,
            FranceTntStreamResolver.KEY_W9 to ChannelSourceOverride.OFF,
            FranceTntStreamResolver.KEY_TMC to ChannelSourceOverride.AUTO,
          ),
      )

    assertEquals(
      FranceTntSourcePriority.PARATV_FIRST,
      FranceTntStreamResolver.effectivePriorityForChannel(FranceTntStreamResolver.KEY_TF1, prefs),
    )
    assertEquals(
      FranceTntSourcePriority.REDGE_FIRST,
      FranceTntStreamResolver.effectivePriorityForChannel(FranceTntStreamResolver.KEY_M6, prefs),
    )
    assertEquals(
      FranceTntSourcePriority.OFFICIAL_FIRST,
      FranceTntStreamResolver.effectivePriorityForChannel(FranceTntStreamResolver.KEY_W9, prefs),
    )
    assertEquals(
      FranceTntSourcePriority.AUTO,
      FranceTntStreamResolver.effectivePriorityForChannel(FranceTntStreamResolver.KEY_TMC, prefs),
    )

    val redgeOrder =
      FranceTntStreamResolver.orderCandidatesByPriority(
        priority = FranceTntSourcePriority.REDGE_FIRST,
        configuredUrls = listOf("https://cdn.example.com/m6.m3u8"),
        paraTvUrls = listOf("https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/m6plus/m6.m3u8"),
        redgeUrls = listOf(FranceTntStreamResolver.CANONICAL_M6_REDGE),
        officialUrls = listOf("https://live-hls.6play.fr/m6/master.m3u8"),
        otherUrls = emptyList(),
      )
    assertEquals(FranceTntStreamResolver.CANONICAL_M6_REDGE, redgeOrder.first())
  }

  @Test
  fun redgeCdnBypassesProxyEvenInFranceTntProxyMode() {
    val proxyPrefs =
      NetworkPreferences(
        proxyFranceTntOnly = true,
        networkProxyMode = NetworkProxyMode.HTTP,
        networkProxyHost = "192.168.1.25",
        networkProxyPort = 8080,
      )
    try {
      NetworkRuntimeConfig.setActivePlaybackFranceTnt(true)
      assertFalse(
        NetworkRuntimeConfig.shouldUseNetworkProxy(
          FranceTntStreamResolver.CANONICAL_M6_REDGE,
          proxyPrefs,
        )
      )
      assertFalse(
        NetworkRuntimeConfig.shouldUseNetworkProxy(
          FranceTntStreamResolver.CANONICAL_ARTE_FR_REDGE,
          proxyPrefs,
        )
      )
      assertTrue(
        NetworkRuntimeConfig.shouldUseNetworkProxy(
          "https://ott.tv5monde.com/Content/HLS/Live/channel(info)/variant.m3u8",
          proxyPrefs,
        )
      )
    } finally {
      NetworkRuntimeConfig.setActivePlaybackFranceTnt(false)
    }
  }

  @Test
  fun recordingsCategoryAppearsRightAfterFavoritesAndDoesNotTrapColdLaunch() {
    val sampleChannels =
      listOf(
        Channel(1, "aj", "الجزيرة", "Al Jazeera", "", "https://example.com/aj.m3u8", epgId = "AlJazeera.qa", category = "News"),
        Channel(2, "fr_tf1", "TF1", "TF1", "", "https://example.com/tf1.m3u8", epgId = "TF1.fr", category = "France TNT"),
      )
    val state = MubasherUiState(channels = sampleChannels)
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
    assertEquals(
      CategoryKeys.ALL,
      MubasherViewModel.resolveRestoredCategory(CategoryKeys.RECORDINGS, state.availableCategories),
    )
    assertEquals(
      CategoryKeys.FAVORITES,
      MubasherViewModel.resolveRestoredCategory(CategoryKeys.FAVORITES, state.availableCategories),
    )
  }

  @Test
  fun epgTimeFormatterRespectsGmtAndMoroccoTimeZones() {
    // 2026-01-15 12:30:00 UTC -> Morocco returned to GMT (UTC+0), so both match 12:30
    val janUtcMillis = 1768480200000L
    assertEquals("12:30", EpgTimeFormatter.formatTime(janUtcMillis, EpgTimeZoneMode.GMT))
    assertEquals("12:30", EpgTimeFormatter.formatTime(janUtcMillis, EpgTimeZoneMode.MOROCCO))
    assertEquals("2026-01-15 12:30", EpgTimeFormatter.formatDateTime(janUtcMillis, EpgTimeZoneMode.GMT))
  }

  @Test
  fun hlsDvrRecorderParsesMasterVariantsAndSelectsExactQuality() {
    val master =
      """
      #EXTM3U
      #EXT-X-STREAM-INF:BANDWIDTH=900000,RESOLUTION=640x360
      low/index.m3u8
      #EXT-X-STREAM-INF:BANDWIDTH=2400000,RESOLUTION=1280x720
      hd/index.m3u8
      #EXT-X-STREAM-INF:BANDWIDTH=5200000,RESOLUTION=1920x1080
      fhd/index.m3u8
      """.trimIndent()

    val variants = HlsDvrRecorder.parseMasterVariants(master, "https://cdn.example.com/live/master.m3u8")
    assertEquals(3, variants.size)
    assertEquals("https://cdn.example.com/live/hd/index.m3u8", variants[1].url)

    val picked720 = HlsDvrRecorder.selectVariant(variants, preferredHeight = 720, preferredBitrate = 0)
    assertEquals(720, picked720?.height)

    val pickedAuto = HlsDvrRecorder.selectVariant(variants, preferredHeight = 0, preferredBitrate = 0)
    assertEquals(1080, pickedAuto?.height)
  }

  @Test
  fun scheduledRecordingUses15SecondPreRollAndRetentionFiltersExpiredItems() {
    assertEquals(15_000L, ScheduledRecording.PRE_ROLL_MILLIS)
    val schedule =
      ScheduledRecording(
        id = "sched_1",
        channelId = "fr_tf1",
        channelNameAr = "TF1",
        channelNameEn = "TF1",
        programTitle = "Journal 20h",
        programStartMillis = 100_000L,
        programEndMillis = 400_000L,
      )
    assertEquals(85_000L, schedule.triggerStartMillis)

    val now = 1_000_000_000L
    val fresh = RecordingItem("r1", "fr_tf1", "TF1", "TF1", "New", "/tmp/a.ts", now - 3_600_000L, now - 1_800_000L, 1_800_000L, 1024L)
    val old = RecordingItem("r2", "fr_tf1", "TF1", "TF1", "Old", "/tmp/b.ts", now - 90_000_000L, now - 89_000_000L, 1_000_000L, 1024L)

    val (keep24, expired24) =
      RecordingRepository.filterExpiredRecordings(
        listOf(fresh, old),
        RecordingRetentionPolicy.HOURS_24.maxAgeMillis!!,
        now,
      )
    assertEquals(listOf(fresh), keep24)
    assertEquals(listOf(old), expired24)
  }

  @Test
  fun appUpdateCheckerDetectsDirectApkAssetAndHtmlFallback() {
    val withApkJson =
      """
      {
        "tag_name": "v1.3",
        "name": "LiveTV 1.3",
        "body": "Bug fixes",
        "html_url": "https://github.com/rakkikhalid-eng/LiveTV/releases/tag/v1.3",
        "assets": [
          {
            "name": "LiveTV-v1.3.apk",
            "browser_download_url": "https://github.com/rakkikhalid-eng/LiveTV/releases/download/v1.3/LiveTV-v1.3.apk"
          }
        ]
      }
      """.trimIndent()

    val apkInfo = AppUpdateChecker.parseLatestReleaseJson(withApkJson, "1.2")
    assertTrue(apkInfo.hasUpdate)
    assertTrue(apkInfo.isDirectApk)
    assertEquals("https://github.com/rakkikhalid-eng/LiveTV/releases/download/v1.3/LiveTV-v1.3.apk", apkInfo.downloadUrl)

    val withoutApkJson =
      """
      {
        "tag_name": "v1.3",
        "name": "LiveTV 1.3",
        "html_url": "https://github.com/rakkikhalid-eng/LiveTV/releases/tag/v1.3",
        "assets": []
      }
      """.trimIndent()
    val htmlInfo = AppUpdateChecker.parseLatestReleaseJson(withoutApkJson, "1.2")
    assertTrue(htmlInfo.hasUpdate)
    assertFalse(htmlInfo.isDirectApk)
    assertEquals("https://github.com/rakkikhalid-eng/LiveTV/releases/tag/v1.3", htmlInfo.downloadUrl)
  }

  @Test
  fun franceTntSourcePriorityNoneAndStrictOverrideIsolation() {
    assertEquals(FranceTntSourcePriority.NONE, FranceTntSourcePriority.fromKey("none"))

    val configured = listOf("https://cdn.example.com/configured/tf1.m3u8")
    val redge = listOf(FranceTntStreamResolver.CANONICAL_TF1_REDGE)
    val paraTv = listOf(FranceTntStreamResolver.CANONICAL_TF1_PARATV)
    val official = listOf("https://live-hls.tf1.fr/tf1/master.m3u8")
    val other = listOf("https://mirror.example.org/free-tv/tf1.m3u8")

    val noneOrder =
      FranceTntStreamResolver.orderCandidatesByPriority(
        priority = FranceTntSourcePriority.NONE,
        configuredUrls = configured,
        paraTvUrls = paraTv,
        redgeUrls = redge,
        officialUrls = official,
        otherUrls = other,
      )
    assertEquals(
      listOf(
        "https://cdn.example.com/configured/tf1.m3u8",
        FranceTntStreamResolver.CANONICAL_TF1_REDGE,
        "https://live-hls.tf1.fr/tf1/master.m3u8",
        FranceTntStreamResolver.CANONICAL_TF1_PARATV,
        "https://mirror.example.org/free-tv/tf1.m3u8",
      ),
      noneOrder,
    )

    // Strict REDGE override NEVER mixes ParaTV/Official/Other links into candidates
    val strictRedge =
      FranceTntStreamResolver.candidatesForOverride(
        overrideMode = ChannelSourceOverride.REDGE,
        priority = FranceTntSourcePriority.PARATV_FIRST,
        configuredUrls = paraTv,
        paraTvUrls = paraTv,
        redgeUrls = redge,
        officialUrls = official,
        otherUrls = other,
      )
    assertEquals(redge, strictRedge)

    // Strict PARATV override NEVER mixes Redge/Official links into candidates
    val strictPara =
      FranceTntStreamResolver.candidatesForOverride(
        overrideMode = ChannelSourceOverride.PARATV,
        priority = FranceTntSourcePriority.REDGE_FIRST,
        configuredUrls = redge,
        paraTvUrls = paraTv,
        redgeUrls = redge,
        officialUrls = official,
        otherUrls = other,
      )
    assertEquals(paraTv, strictPara)

    // Strict OFFICIAL override NEVER mixes ParaTV or Redge links
    val strictOfficial =
      FranceTntStreamResolver.candidatesForOverride(
        overrideMode = ChannelSourceOverride.OFFICIAL,
        priority = FranceTntSourcePriority.REDGE_FIRST,
        configuredUrls = redge + paraTv,
        paraTvUrls = paraTv,
        redgeUrls = redge,
        officialUrls = official,
        otherUrls = other,
      )
    assertEquals(official, strictOfficial)
  }

  @Test
  fun allFrenchAndVavooChannelsCoveredAcross6SettingsGroupsAndRedgeBypassWorks() {
    val groupedKeys =
      FranceTntStreamResolver.FRANCE_TV_GROUP_KEYS +
        FranceTntStreamResolver.TF1_GROUP_KEYS +
        FranceTntStreamResolver.M6_GROUP_KEYS +
        FranceTntStreamResolver.CANALPLUS_CINEMA_GROUP_KEYS +
        FranceTntStreamResolver.NEWS_INFO_GROUP_KEYS +
        FranceTntStreamResolver.CULTURE_SPORTS_GROUP_KEYS

    assertEquals(groupedKeys.size, groupedKeys.distinct().size)
    val builtInKeys =
      (PlaylistRepository.BUILT_IN_FRANCE_TNT_CHANNELS + PlaylistRepository.BUILT_IN_VAVOO_EXTRA_CHANNELS)
        .mapNotNull { FranceTntStreamResolver.canonicalKeyFor(it) }
    assertEquals(builtInKeys.toSet(), groupedKeys.toSet())

    val proxyPrefs =
      NetworkPreferences(
        proxyFranceTntOnly = true,
        networkProxyMode = NetworkProxyMode.HTTP,
        networkProxyHost = "192.168.1.25",
        networkProxyPort = 8080,
      )
    try {
      NetworkRuntimeConfig.setActivePlaybackFranceTnt(true)
      assertFalse(
        NetworkRuntimeConfig.shouldUseNetworkProxy(
          FranceTntStreamResolver.CANONICAL_FRANCE2_REDGE,
          proxyPrefs,
        )
      )
      assertFalse(
        NetworkRuntimeConfig.shouldUseNetworkProxy(
          FranceTntStreamResolver.CANONICAL_TF1_REDGE,
          proxyPrefs,
        )
      )
      assertFalse(
        NetworkRuntimeConfig.shouldUseNetworkProxy(
          FranceTntStreamResolver.CANONICAL_GULLI_REDGE,
          proxyPrefs,
        )
      )
    } finally {
      NetworkRuntimeConfig.setActivePlaybackFranceTnt(false)
    }
  }

  @Test
  fun uiSoundEffectsBuildsValidWavHeader() {
    val wav = UiSoundEffects.buildSoftFocusTickWav()
    assertTrue(wav.size > 44)
    assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
    assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
    assertTrue(wav.drop(44).any { it.toInt() != 0 })
  }

  @Test
  fun channelEpgAtTimeResolvesCurrentAndNextForTimestamp() {
    val p1 = EpgProgram("ch1", "Morning Show", "Desc 1", 1_000L, 2_000L)
    val p2 = EpgProgram("ch1", "Noon News", "Desc 2", 2_000L, 3_000L)
    val p3 = EpgProgram("ch1", "Afternoon Desk", "Desc 3", 3_000L, 4_000L)
    val base = ChannelEpg(current = p1, next = p2, upcoming = listOf(p1, p2, p3))

    val resolved = base.atTime(2_500L)
    assertEquals("Noon News", resolved.current?.title)
    assertEquals("Afternoon Desk", resolved.next?.title)
  }

  @Test
  fun moroccanEpgProviderParsesSnrtHtmlEpgPwJsonAndStructuredGrid() {
    val now = 1768480200000L // 2026-01-15 12:30 UTC (13:30 Morocco)
    val snrtHtml =
      """
      <div class="schedule">
        <span class="heure">12:00</span><h3 class="title">نشرة الأخبار</h3>
        <span class="heure">13:30</span><h3 class="title">الأولى مباشرة</h3>
        <span class="heure">15:00</span><h3 class="title">وثائقي</h3>
      </div>
      """.trimIndent()
    val snrtEpg = MoroccanEpgProvider.parseSnrtProgramScheduleHtml(snrtHtml, "AlAoula.ma", now)
    assertNotNull(snrtEpg)
    assertTrue((snrtEpg?.upcoming?.size ?: 0) >= 2)

    val epgPwJson =
      """
      {
        "epg_list": [
          { "title": "2M Midi", "start_timestamp": ${(now - 1_800_000L) / 1000L}, "end_timestamp": ${(now + 1_800_000L) / 1000L}, "desc": "Journal" },
          { "title": "Grand Format", "start_timestamp": ${(now + 1_800_000L) / 1000L}, "end_timestamp": ${(now + 5_400_000L) / 1000L}, "desc": "Magazine" }
        ]
      }
      """.trimIndent()
    val twoMEpg = MoroccanEpgProvider.parseEpgPwJson(epgPwJson, "2M.ma", now)
    assertNotNull(twoMEpg)
    assertEquals("2M Midi", twoMEpg?.current?.title)
    assertEquals("Grand Format", twoMEpg?.next?.title)

    val ch = Channel(1, "ma_alaoula", "الأولى", "Al Aoula", "", "https://example.com/aoula.m3u8", epgId = "AlAoula.ma", category = "SNRT Maroc")
    val structured = MoroccanEpgProvider.buildStructuredMoroccanSchedule(ch, AppLanguage.ARABIC, now)
    assertNotNull(structured.current)
    assertNotNull(structured.next)
    assertTrue(structured.upcoming.size >= 8)
  }

  @Test
  fun dvrAlarmSchedulerComputesScheduledAndDailyTriggersAndSkipsTriggeredDays() {
    val now = 1768480200000L // 2026-01-15 12:30 UTC/GMT (Morocco GMT)
    val oneShot =
      ScheduledRecording(
        id = "sched_1",
        channelId = "fr_tf1",
        channelNameAr = "TF1",
        channelNameEn = "TF1",
        programTitle = "JT 20h",
        programStartMillis = now + 3_600_000L,
        programEndMillis = now + 5_400_000L,
      )
    val daily =
      DailyRecordingRule(
        id = "daily_1",
        channelId = "ma_2m",
        channelNameAr = "2M",
        channelNameEn = "2M",
        programTitleQuery = "2M Info",
        startTimeHhMm = "13:00",
        durationMinutes = 45,
        enabled = true,
      )

    // 13:00 Morocco (GMT) is 30 min after 12:30 -> daily triggers before 1h oneShot
    val first =
      DvrAlarmScheduler.computeNextTrigger(
        scheduled = listOf(oneShot),
        dailyRules = listOf(daily),
        timeZoneMode = EpgTimeZoneMode.MOROCCO,
        nowMillis = now,
        triggeredDailyKeys = emptySet(),
      )
    assertNotNull(first)
    assertEquals("daily_1", first?.dailyRuleId)

    // Once today's daily rule is marked triggered, oneShot becomes next trigger
    val dayStamp = DvrAlarmScheduler.dayStampFor(now, EpgTimeZoneMode.MOROCCO)
    val second =
      DvrAlarmScheduler.computeNextTrigger(
        scheduled = listOf(oneShot),
        dailyRules = listOf(daily),
        timeZoneMode = EpgTimeZoneMode.MOROCCO,
        nowMillis = now,
        triggeredDailyKeys = setOf("daily_1:$dayStamp"),
      )
    assertNotNull(second)
    assertEquals("sched_1", second?.scheduleId)

    // Disabled rule + no schedules -> null
    assertNull(
      DvrAlarmScheduler.computeNextTrigger(
        scheduled = emptyList(),
        dailyRules = listOf(daily.copy(enabled = false)),
        timeZoneMode = EpgTimeZoneMode.MOROCCO,
        nowMillis = now,
      )
    )
  }

  @Test
  fun appUpdateCheckerParsesReleaseListFallbackJson() {
    val arrayJson =
      """
      [
        {
          "tag_name": "v1.4",
          "name": "LiveTV v1.4",
          "draft": false,
          "html_url": "https://github.com/rakkikhalid-eng/LiveTV/releases/tag/v1.4",
          "assets": [
            {
              "name": "LiveTV-v1.4.apk",
              "browser_download_url": "https://github.com/rakkikhalid-eng/LiveTV/releases/download/v1.4/LiveTV-v1.4.apk"
            }
          ]
        }
      ]
      """.trimIndent()
    val parsed = AppUpdateChecker.parseReleaseListJson(arrayJson, currentVersion = "1.3")
    assertNotNull(parsed)
    assertEquals("1.4", parsed?.latestVersion)
    assertTrue(parsed?.hasUpdate == true)
    assertTrue(parsed?.isDirectApk == true)
  }

  @Test
  fun appUpdateCheckerHandlesEmptyReleasesArrayGracefully() {
    val emptyParsed = AppUpdateChecker.parseReleaseListJson("[]", currentVersion = "1.5")
    assertNotNull(emptyParsed)
    assertFalse(emptyParsed?.hasUpdate == true)
    assertTrue(emptyParsed?.noReleasesPublished == true)
    assertEquals(AppUpdateChecker.GITHUB_RELEASES_PAGE_URL, emptyParsed?.downloadUrl)
  }

  @Test
  fun timeshiftHelpersCalculateSeekPositionAndFormatDynamicWindow() {
    // Insufficient window (<= 60s) or invalid start returns null
    assertNull(MubasherPlayerManager.calculateTimeshiftSeekPositionMs(1_000_000L, 45_000L, 1_010_000L))
    assertNull(MubasherPlayerManager.calculateTimeshiftSeekPositionMs(0L, 3_600_000L, 1_010_000L))

    val windowStart = 1_000_000_000L
    val duration2h = 7_200_000L
    // Future target beyond windowEnd returns null
    assertNull(
      MubasherPlayerManager.calculateTimeshiftSeekPositionMs(
        windowStart,
        duration2h,
        windowStart + duration2h + 60_000L,
      )
    )
    // Target earlier than windowStart clamps to 0L
    assertEquals(
      0L,
      MubasherPlayerManager.calculateTimeshiftSeekPositionMs(windowStart, duration2h, windowStart - 120_000L),
    )
    // Exact offset inside DVR window
    assertEquals(
      1_800_000L,
      MubasherPlayerManager.calculateTimeshiftSeekPositionMs(windowStart, duration2h, windowStart + 1_800_000L),
    )

    // Dynamic duration label formatting
    assertEquals("45m", MubasherPlayerManager.formatTimeshiftDurationLabel(45L * 60_000L, AppLanguage.ENGLISH))
    assertEquals("45د", MubasherPlayerManager.formatTimeshiftDurationLabel(45L * 60_000L, AppLanguage.ARABIC))
    assertEquals("2h", MubasherPlayerManager.formatTimeshiftDurationLabel(2L * 3_600_000L, AppLanguage.ENGLISH))
    assertEquals("2س", MubasherPlayerManager.formatTimeshiftDurationLabel(2L * 3_600_000L, AppLanguage.ARABIC))
    assertEquals("2h 30m", MubasherPlayerManager.formatTimeshiftDurationLabel(150L * 60_000L, AppLanguage.ENGLISH))
    assertEquals("2س 30د", MubasherPlayerManager.formatTimeshiftDurationLabel(150L * 60_000L, AppLanguage.ARABIC))
  }

  @Test
  fun isProgramWithinTimeshiftEvaluatesActiveAndCachedChannelWindows() {
    val ch = Channel(1, "snrt_al_aoula", "الأولى", "Al Aoula", "", "https://example.com/aoula.m3u8", epgId = "AlAoula.ma")
    val now = 1_700_000_000_000L
    val twoHoursMs = 2L * 3_600_000L
    val activeProgress =
      PlaybackProgressState(
        dvrWindowMs = twoHoursMs,
        windowStartEpochMs = now - twoHoursMs,
      )

    val eligiblePast = EpgProgram("snrt_al_aoula", "Past Show", "Desc", now - 3_600_000L, now - 1_800_000L)
    val expiredPast = EpgProgram("snrt_al_aoula", "Old Show", "Desc", now - 4L * 3_600_000L, now - 3L * 3_600_000L)
    val futureProgram = EpgProgram("snrt_al_aoula", "Upcoming", "Desc", now + 1_800_000L, now + 3_600_000L)

    assertTrue(
      isProgramWithinTimeshift(
        channel = ch,
        program = eligiblePast,
        nowMillis = now,
        activeChannelId = "snrt_al_aoula",
        activePlaybackProgress = activeProgress,
        channelTimeshiftWindowsMs = emptyMap(),
      )
    )
    assertFalse(
      isProgramWithinTimeshift(
        channel = ch,
        program = expiredPast,
        nowMillis = now,
        activeChannelId = "snrt_al_aoula",
        activePlaybackProgress = activeProgress,
        channelTimeshiftWindowsMs = emptyMap(),
      )
    )
    assertFalse(
      isProgramWithinTimeshift(
        channel = ch,
        program = futureProgram,
        nowMillis = now,
        activeChannelId = "snrt_al_aoula",
        activePlaybackProgress = activeProgress,
        channelTimeshiftWindowsMs = emptyMap(),
      )
    )

    // Non-active channel uses cached per-channel DVR window
    assertTrue(
      isProgramWithinTimeshift(
        channel = ch,
        program = eligiblePast,
        nowMillis = now,
        activeChannelId = "ma_2m",
        activePlaybackProgress = PlaybackProgressState(),
        channelTimeshiftWindowsMs = mapOf("snrt_al_aoula" to twoHoursMs),
      )
    )
    assertFalse(
      isProgramWithinTimeshift(
        channel = ch,
        program = eligiblePast,
        nowMillis = now,
        activeChannelId = "ma_2m",
        activePlaybackProgress = PlaybackProgressState(),
        channelTimeshiftWindowsMs = emptyMap(),
      )
    )
  }

  @Test
  fun remotePreferencesSupportsAlwaysVisibleOsdAndTopIconsToggle() {
    val defaults = RemotePreferences()
    assertEquals(7, defaults.osdTimeoutSeconds)
    assertTrue(defaults.showPlayerTopIcons)

    val custom = RemotePreferences(osdTimeoutSeconds = 0, showPlayerTopIcons = false)
    assertEquals(0, custom.osdTimeoutSeconds)
    assertFalse(custom.showPlayerTopIcons)
  }

  @Test
  fun teleramaAndSnrtProgramParsersHandleFranceToGmtConversionAndCards() {
    // 2026-01-15 19:30:00 UTC (in Jan, Paris CET = UTC+1 so 20h30 Paris == 19:30 GMT)
    val jan1930Utc = 1768505400000L
    val teleramaHtml =
      """
      <section>
        <div class="program-card">
          <span class="time">19h45</span>
          <h3 class="program-title">Journal en arabe</h3>
          <span class="genre">Information</span>
          <p>Les dernières actualités nationales et internationales sur 2M.</p>
          <span>45 min</span>
        </div>
        <div class="program-card">
          <span class="time">20h30</span>
          <h3 class="program-title">Journal en français</h3>
          <span class="genre">Information</span>
          <p>Édition du soir en direct de Casablanca.</p>
        </div>
        <div class="program-card">
          <span class="time">21h15</span>
          <h3 class="program-title">Rachid Show</h3>
          <span class="genre">Divertissement</span>
          <p>Talk show culturel et artistique avec invités.</p>
        </div>
      </section>
      """.trimIndent()

    val parsed2m = MoroccanEpgProvider.parseTeleramaProgramScheduleHtml(teleramaHtml, "2M.ma", jan1930Utc)
    assertNotNull(parsed2m)
    assertEquals("Journal en français", parsed2m?.current?.title)
    assertEquals("Rachid Show", parsed2m?.next?.title)
    // 20h30 Europe/Paris (CET = UTC+1) -> 19:30 GMT
    assertEquals("19:30", EpgTimeFormatter.formatTime(parsed2m?.current?.startMillis ?: 0L, EpgTimeZoneMode.MOROCCO))
    assertEquals("20:15", EpgTimeFormatter.formatTime(parsed2m?.next?.startMillis ?: 0L, EpgTimeZoneMode.MOROCCO))

    val snrtCardHtml =
      """
      <div class="views-row">
        <span class="heure">19:00</span>
        <h3 class="title">Journal Régional</h3>
        <span class="category">Info</span>
        <div class="description">Edition dédiée aux régions du Royaume.</div>
      </div>
      <div class="views-row">
        <span class="heure">20:30</span>
        <h3 class="title">Al Aoula 20h30</h3>
        <span class="category">Journal</span>
        <div class="description">Le grand journal télévisé sur Al Aoula.</div>
      </div>
      """.trimIndent()

    val parsedSnrt = MoroccanEpgProvider.parseSnrtProgramScheduleHtml(snrtCardHtml, "AlAoula.ma", jan1930Utc)
    assertNotNull(parsedSnrt)
    assertEquals("Journal Régional", parsedSnrt?.current?.title)
    assertEquals("Al Aoula 20h30", parsedSnrt?.next?.title)
    assertEquals("Edition dédiée aux régions du Royaume.", parsedSnrt?.current?.description)
  }

  @Test
  fun appUpdateCheckerAtomAndExpandedAssetsFallbackWorkWithoutApi() {
    val atomWithRelease =
      """
      <?xml version="1.0" encoding="UTF-8"?>
      <feed xmlns="http://www.w3.org/2005/Atom">
        <title>Release notes from LiveTV</title>
        <entry>
          <id>tag:github.com,2008:Repository/999/v1.6</id>
          <link rel="alternate" type="text/html" href="https://github.com/rakkikhalid-eng/LiveTV/releases/tag/v1.6"/>
          <title>LiveTV v1.6</title>
          <content type="html">&lt;p&gt;SNRT EPG and Logo cache.&lt;/p&gt;</content>
        </entry>
      </feed>
      """.trimIndent()

    val parsedPair = AppUpdateChecker.parseReleasesAtomXml(atomWithRelease, currentVersion = "1.5")
    assertNotNull(parsedPair)
    val (info, tag) = parsedPair!!
    assertEquals("v1.6", tag)
    assertEquals("1.6", info.latestVersion)
    assertTrue(info.hasUpdate)
    assertFalse(info.isDirectApk)
    assertEquals("SNRT EPG and Logo cache.", info.releaseNotes)

    val expandedAssetsHtml =
      """
      <div class="Box">
        <a href="/rakkikhalid-eng/LiveTV/releases/download/v1.6/LiveTV-v1.6.apk" rel="nofollow">
          <span>LiveTV-v1.6.apk</span>
        </a>
      </div>
      """.trimIndent()
    assertEquals(
      "https://github.com/rakkikhalid-eng/LiveTV/releases/download/v1.6/LiveTV-v1.6.apk",
      AppUpdateChecker.extractApkUrlFromExpandedAssetsHtml(expandedAssetsHtml),
    )

    val emptyAtom =
      """
      <?xml version="1.0" encoding="UTF-8"?>
      <feed xmlns="http://www.w3.org/2005/Atom">
        <title>Release notes from LiveTV</title>
      </feed>
      """.trimIndent()
    val emptyPair = AppUpdateChecker.parseReleasesAtomXml(emptyAtom, currentVersion = "1.5")
    assertNotNull(emptyPair)
    assertTrue(emptyPair!!.first.noReleasesPublished)
    assertFalse(emptyPair.first.hasUpdate)
  }

  @Test
  fun logoCacheManagerGeneratesStableLocalFilesAndValidatesRasterImages() {
    val url = "https://upload.wikimedia.org/wikipedia/commons/thumb/a/a1/TF1_2013.png/320px-TF1_2013.png"
    val f1 = LogoCacheManager.localFileForUrl(File("/tmp/test_files"), url)
    val f2 = LogoCacheManager.localFileForUrl(File("/tmp/test_files"), url)
    assertEquals(f1.absolutePath, f2.absolutePath)
    assertTrue(f1.name.endsWith(".png"))

    val fakePng = ByteArray(128)
    fakePng[0] = 0x89.toByte()
    fakePng[1] = 0x50.toByte()
    fakePng[2] = 0x4E.toByte()
    fakePng[3] = 0x47.toByte()
    assertTrue(LogoCacheManager.isValidRasterImageBytes(fakePng, "image/png"))

    val fakeSvg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"100\" height=\"100\"></svg>".toByteArray()
    assertFalse(LogoCacheManager.isValidRasterImageBytes(fakeSvg, "image/svg+xml"))
    assertFalse(LogoCacheManager.isValidRasterImageBytes("<html><body>403</body></html>".repeat(4).toByteArray(), "text/html"))

    assertEquals("0 KB", LogoCacheManager.formatStorageSize(0L))
    assertEquals("512 KB", LogoCacheManager.formatStorageSize(512L * 1024L))
    assertEquals("2.0 MB", LogoCacheManager.formatStorageSize(2L * 1024L * 1024L))
  }

  @Test
  fun startupChannelAlwaysDefaultsToAlJazeeraAndHandlesBackgroundLifecycle() {
    val list = PlaylistRepository.INSTANT_FALLBACK_CHANNELS
    assertEquals(0, MubasherViewModel.resolveInitialStartupChannelIndex(list))
    assertEquals("aljazeera_now", list[1].id)

    val rotated = listOf(list[2], list[3], list[0], list[1])
    assertEquals(2, MubasherViewModel.resolveInitialStartupChannelIndex(rotated))

    val activeCh = list[0]
    assertEquals(
      activeCh,
      MubasherViewModel.shouldResumeOnForeground(
        wasStoppedInBackground = true,
        isPlayingLocalRecording = false,
        currentChannel = activeCh,
      ),
    )
    assertNull(
      MubasherViewModel.shouldResumeOnForeground(
        wasStoppedInBackground = false,
        isPlayingLocalRecording = false,
        currentChannel = activeCh,
      ),
    )
    assertNull(
      MubasherViewModel.shouldResumeOnForeground(
        wasStoppedInBackground = true,
        isPlayingLocalRecording = true,
        currentChannel = activeCh,
      ),
    )
  }

  @Test
  fun snrtTimeshiftFilterRejectsOneMinuteLiveBuffersAndParsesDvrDuration() {
    assertFalse(SnrtStreamResolver.isRealTimeshiftWindow(0L))
    assertFalse(SnrtStreamResolver.isRealTimeshiftWindow(60_000L))
    assertFalse(SnrtStreamResolver.isRealTimeshiftWindow(120_000L))
    assertTrue(SnrtStreamResolver.isRealTimeshiftWindow(AppConstants.MIN_TIMESHIFT_WINDOW_MS))
    assertTrue(SnrtStreamResolver.isRealTimeshiftWindow(6L * 3_600_000L))

    val mediaPlaylist =
      """
      #EXTM3U
      #EXT-X-VERSION:3
      #EXT-X-TARGETDURATION:10
      #EXTINF:10.0,
      seg1.ts
      #EXTINF:10.0,
      seg2.ts
      #EXTINF:10.0,
      seg3.ts
      """.trimIndent()
    assertEquals(30_000L, SnrtStreamResolver.parseHlsDvrWindowMs(mediaPlaylist))

    val dvrManifest =
      buildString {
        appendLine("#EXTM3U")
        appendLine("#EXT-X-TARGETDURATION:10")
        repeat(24) { idx ->
          appendLine("#EXTINF:10.0,")
          appendLine("seg_$idx.ts")
        }
      }
    val dvrMs = SnrtStreamResolver.parseHlsDvrWindowMs(dvrManifest)
    assertEquals(240_000L, dvrMs)
    assertTrue(SnrtStreamResolver.isRealTimeshiftWindow(dvrMs))
  }

  @Test
  fun leFigaro2mParserCalibratesProgramsToMoroccoGmtAnchors() {
    // 2026-01-15 13:00:00 UTC/GMT; Figaro HTML shows Paris winter time (CET = UTC+1)
    // and anchors: 12:45 الأخبار العربية, 20:00 Info Soir, 20:45 المسائية (GMT).
    val nowGmt = 1768482000000L
    val figaroHtml =
      """
      <section>
        <div class="program-card">
          <span class="time">13:45</span>
          <h3 class="program-title">الأخبار العربية</h3>
          <span class="genre">Information</span>
        </div>
        <div class="program-card">
          <span class="time">21:00</span>
          <h3 class="program-title">Info Soir</h3>
          <span class="genre">Information</span>
        </div>
        <div class="program-card">
          <span class="time">21:45</span>
          <h3 class="program-title">المسائية</h3>
          <span class="genre">Information</span>
        </div>
      </section>
      """.trimIndent()

    val parsed = MoroccanEpgProvider.parseLeFigaro2mHtml(figaroHtml, "2M.ma", nowGmt)
    assertNotNull(parsed)
    val byTitle = parsed!!.upcoming.associateBy { it.title }
    assertEquals("12:45", EpgTimeFormatter.formatTime(byTitle["الأخبار العربية"]!!.startMillis, EpgTimeZoneMode.MOROCCO))
    assertEquals("20:00", EpgTimeFormatter.formatTime(byTitle["Info Soir"]!!.startMillis, EpgTimeZoneMode.MOROCCO))
    assertEquals("20:45", EpgTimeFormatter.formatTime(byTitle["المسائية"]!!.startMillis, EpgTimeZoneMode.MOROCCO))

    // Also confirm direct calibration repairs shifted +1h GMT feeds using those exact anchors
    val shiftedInput =
      byTitle.values.map {
        it.copy(startMillis = it.startMillis + 3_600_000L, endMillis = it.endMillis + 3_600_000L)
      }
    val recalibrated = MoroccanEpgProvider.calibrate2mProgramsToMoroccoGmt(shiftedInput).associateBy { it.title }
    assertEquals("12:45", EpgTimeFormatter.formatTime(recalibrated["الأخبار العربية"]!!.startMillis, EpgTimeZoneMode.MOROCCO))
    assertEquals("20:00", EpgTimeFormatter.formatTime(recalibrated["Info Soir"]!!.startMillis, EpgTimeZoneMode.MOROCCO))
    assertEquals("20:45", EpgTimeFormatter.formatTime(recalibrated["المسائية"]!!.startMillis, EpgTimeZoneMode.MOROCCO))
  }

  @Test
  fun dvrAlarmSchedulerComputesFuturePreRollTriggerTime() {
    val now = 1_768_480_000_000L
    // Already-past trigger (missed while box was off) clamps to now + 1500ms for immediate boot/alarm catch-up
    assertEquals(now + 1_500L, DvrAlarmScheduler.computeAlarmTriggerTimeMs(now - 30_000L, now))
    // Upcoming future trigger stays exact
    assertEquals(now + 120_000L, DvrAlarmScheduler.computeAlarmTriggerTimeMs(now + 120_000L, now))
  }

  @Test
  fun twoMEpgFallbackAndLiveEnrichmentProvideTitlesAndBriefDescriptions() {
    val nowGmt = 1_768_482_000_000L

    // Fallback structured schedule for 2M must include real titles AND brief non-duplicate descriptions in all 3 languages
    for (lang in listOf(AppLanguage.ARABIC, AppLanguage.FRENCH, AppLanguage.ENGLISH)) {
      val emptyCacheDir = File(System.getProperty("java.io.tmpdir"), "epg_test_empty_${lang.name}")
      val map = MoroccanEpgProvider.loadCachedMoroccanEpg(emptyCacheDir, lang, nowGmt)
      val twoM = map["2M.ma"]
      assertNotNull(twoM)
      assertTrue(twoM!!.upcoming.size >= 10)
      twoM.upcoming.forEach { prog ->
        assertTrue("Expected valid title for ${prog.title}", prog.title.isNotBlank())
        assertTrue("Expected brief description for ${prog.title}", prog.description.isNotBlank())
        assertFalse(
          "Description for '${prog.title}' must not just repeat the title",
          prog.description.equals(prog.title, ignoreCase = true),
        )
      }
    }

    // Live Figaro scrape without descriptions should be enriched with brief descriptions rather than duplicating titles
    val sparseDescHtml =
      """
      <section>
        <div class="program-card">
          <span class="time">13:45</span>
          <h3 class="program-title">الأخبار العربية</h3>
          <span class="genre">Information</span>
        </div>
        <div class="program-card">
          <span class="time">21:00</span>
          <h3 class="program-title">Info Soir</h3>
          <span class="genre">Information</span>
        </div>
        <div class="program-card">
          <span class="time">21:45</span>
          <h3 class="program-title">المسائية</h3>
          <span class="genre">Information</span>
        </div>
      </section>
      """.trimIndent()
    val enriched = MoroccanEpgProvider.parseLeFigaro2mHtml(sparseDescHtml, "2M.ma", nowGmt, AppLanguage.ARABIC)
    assertNotNull(enriched)
    enriched!!.upcoming.forEach { prog ->
      assertTrue(prog.description.isNotBlank())
      assertFalse(prog.description.equals(prog.title, ignoreCase = true))
    }

    // Generic/titleless HTML must be rejected by LeFigaro/Télérama 2M parser so structured 2M schedule is used instead
    val titlelessHtml =
      """
      <section>
        <div class="program-card"><span class="time">13:45</span><h3 class="program-title">2M</h3></div>
        <div class="program-card"><span class="time">21:00</span><h3 class="program-title">21:00</h3></div>
      </section>
      """.trimIndent()
    assertNull(MoroccanEpgProvider.parseLeFigaro2mHtml(titlelessHtml, "2M.ma", nowGmt, AppLanguage.ARABIC))
  }

  @Test
  fun startupUpdateStringsExistInAllLanguagesAndStateDefaultsHidden() {
    val defaultState = MubasherUiState()
    assertFalse(defaultState.isStartupUpdateDialogVisible)

    for (lang in listOf(AppLanguage.ARABIC, AppLanguage.FRENCH, AppLanguage.ENGLISH)) {
      val s = AppStringsProvider.forLanguage(lang)
      assertTrue(s.startupUpdateTitle.isNotBlank())
      assertTrue(s.startupUpdateNowButton.isNotBlank())
      assertTrue(s.startupUpdateIgnoreButton.isNotBlank())
      assertTrue(s.startupUpdateAlwaysInSettingsHint.isNotBlank())
      assertTrue(s.startupUpdateFallbackFeatures.isNotBlank())
      assertTrue(s.startupUpdateVersionBadge("1.9", "2.0").contains("2.0"))
    }
  }

  @Test
  fun twoMLiveFeedWithOnlyFutureProgramsBackfillsPast6hTimeshiftSlots() {
    // 2026-01-15 15:00:00 GMT; LeFigaro feed contains only evening programs (>= 20:00 GMT)
    val nowGmt = 1_768_489_200_000L
    val futureOnlyHtml =
      """
      <section>
        <div class="program-card">
          <span class="time">21:00</span>
          <h3 class="program-title">Info Soir</h3>
          <span class="genre">Information</span>
        </div>
        <div class="program-card">
          <span class="time">21:45</span>
          <h3 class="program-title">المسائية</h3>
          <span class="genre">Information</span>
        </div>
      </section>
      """.trimIndent()

    val parsed = MoroccanEpgProvider.parseLeFigaro2mHtml(futureOnlyHtml, "2M.ma", nowGmt, AppLanguage.ARABIC)
    assertNotNull(parsed)
    val sixHoursAgo = nowGmt - 6L * 3_600_000L
    val past6h = parsed!!.upcoming.filter { it.startMillis < nowGmt && it.endMillis > sixHoursAgo }
    assertTrue("Expected backfilled past 6h timeshift programs for 2M", past6h.size >= 3)
    assertTrue("Expected 12:45 news slot in 2M past 6h window", past6h.any { it.title == "الأخبار العربية" })
    // Live scraped programs are preserved without duplicates/overlaps
    val evening = parsed.upcoming.filter { it.title == "Info Soir" || it.title == "المسائية" }
    assertEquals(2, evening.size)
  }

  @Test
  fun safeLiveTimeshiftSeekMaintainsMarginFromExpiringEdgeAndAllowsMinorCdnLag() {
    val windowStart = 1_000_000_000L
    val duration2h = 7_200_000L
    // Target older than windowStart must stay >= 25_000ms away from expiring segment #0
    assertEquals(
      25_000L,
      MubasherPlayerManager.calculateSafeLiveTimeshiftSeekPositionMs(
        windowStart,
        duration2h,
        windowStart - 120_000L,
      ),
    )
    // Minor CDN lag (+45s past windowEnd) clamps safely to maxSeekablePos instead of aborting
    assertEquals(
      duration2h - 15_000L,
      MubasherPlayerManager.calculateSafeLiveTimeshiftSeekPositionMs(
        windowStart,
        duration2h,
        windowStart + duration2h + 45_000L,
      ),
    )
  }
}
