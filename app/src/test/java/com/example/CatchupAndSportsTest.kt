package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AlJazeera360AccountStore
import com.example.data.CatchupRepository
import com.example.data.PlaylistRepository
import com.example.model.CatchupEpisode
import com.example.model.CatchupShow
import com.example.model.CatchupSortOrder
import com.example.model.Channel
import com.example.model.PlaylistData
import com.example.network.ChannelSourceOverride
import com.example.player.FranceTntStreamResolver
import com.example.player.NewsStreamResolver
import com.example.ui.CategoryKeys
import com.example.ui.MubasherUiState
import com.example.util.AppUpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CatchupAndSportsTest {

  @Test
  fun `sports category includes bein news as #1 followed by arryadia lequipe and infosport`() {
    val state = MubasherUiState(selectedCategory = CategoryKeys.SPORTS)
    assertTrue(state.availableCategories.contains(CategoryKeys.SPORTS))

    val sportsIds = state.sidebarChannels.map { it.id }
    assertEquals(
      listOf(
        "sports_bein_news",
        "snrt_arryadia",
        "fr_lequipe",
        "fr_infosport",
        "fr_canalplus_sport",
        "fr_canalplus_foot",
        "fr_canalplus_sport360",
      ),
      sportsIds,
    )
  }

  @Test
  fun `infosport canonical resolution supports paratv and redge overrides`() {
    val channel =
      Channel(
        number = 47,
        id = "fr_infosport",
        nameAr = "إنفو سبورت+",
        nameEn = "Infosport+",
        logoUrl = "",
        category = PlaylistRepository.CATEGORY_SPORTS,
        streamUrl = FranceTntStreamResolver.CANONICAL_INFOSPORT_PARATV,
        backupStreamUrl = FranceTntStreamResolver.CANONICAL_INFOSPORT_REDGE,
        epgId = "InfosportPlus.fr",
      )
    assertEquals(FranceTntStreamResolver.KEY_INFOSPORT, FranceTntStreamResolver.canonicalKeyFor(channel))

    val paratvUrls =
      FranceTntStreamResolver.candidatesForOverride(
        overrideMode = ChannelSourceOverride.PARATV,
        priority = com.example.network.FranceTntSourcePriority.PARATV_FIRST,
        configuredUrls = listOf(channel.streamUrl, channel.backupStreamUrl),
        paraTvUrls = listOf(FranceTntStreamResolver.CANONICAL_INFOSPORT_PARATV),
        redgeUrls = listOf(FranceTntStreamResolver.CANONICAL_INFOSPORT_REDGE),
        officialUrls = emptyList(),
        otherUrls = emptyList(),
      )
    val redgeUrls =
      FranceTntStreamResolver.candidatesForOverride(
        overrideMode = ChannelSourceOverride.REDGE,
        priority = com.example.network.FranceTntSourcePriority.REDGE_FIRST,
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
        number = 46,
        id = "sports_bein_news",
        nameAr = "بي إن سبورتس الإخبارية",
        nameEn = "beIN Sports News",
        logoUrl = "",
        category = PlaylistRepository.CATEGORY_SPORTS,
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
  fun `2m replay html and youtube rss parsers extract playable episodes`() {
    val show2m =
      CatchupShow(
        id = "2m_news_jt",
        channelId = CatchupRepository.CHANNEL_2M,
        titleAr = "النشرات الإخبارية",
        titleEn = "JT News Bulletins",
        titleFr = "Journaux Télévisés",
        descriptionAr = "النشرة الإخبارية",
        descriptionEn = "News",
        descriptionFr = "JT",
        queryHint = "2M JT النشرة الإخبارية",
      )

    val html2m =
      """
      <script>
      {"title":"النشرة المسائية 2M 07/12/2026","url":"/ar/replay/jt-soir","date":"2026-12-07","dailymotion_id":"x9abc12","description":"النشرة المسائية الكاملة"}
      </script>
      """.trimIndent()
    val parsed2m = CatchupRepository.parse2mReplayHtml(html2m, show2m, "https://www.2m.ma/ar/replay")
    assertEquals(1, parsed2m.size)
    assertEquals("x9abc12", parsed2m.first().dailymotionVideoId)
    assertEquals("https://www.2m.ma/ar/replay/jt-soir", parsed2m.first().sourcePageUrl)

    val rssXml =
      """
      <?xml version="1.0" encoding="UTF-8"?>
      <feed xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns:media="http://search.yahoo.com/mrss/">
        <entry>
          <yt:videoId>dQw4w9WgXcQ</yt:videoId>
          <title>شاهد على العصر - الحلقة الأولى</title>
          <published>2026-12-01T18:00:00+00:00</published>
          <media:group>
            <media:thumbnail url="https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"/>
            <media:description>شهادة تاريخية</media:description>
          </media:group>
        </entry>
      </feed>
      """.trimIndent()
    val showAj =
      CatchupShow(
        id = "aj_shahed",
        channelId = CatchupRepository.CHANNEL_ALJAZEERA,
        titleAr = "شاهد على العصر",
        titleEn = "Shahed ala Al-Asr",
        titleFr = "Shahed ala Al-Asr",
        descriptionAr = "شهادات تاريخية",
        descriptionEn = "Witness",
        descriptionFr = "Témoin",
        queryHint = "شاهد على العصر",
      )
    val rssEpisodes = CatchupRepository.parseYoutubeRssEntries(rssXml, CatchupRepository.CHANNEL_ALJAZEERA, showAj)
    assertEquals(1, rssEpisodes.size)
    assertEquals("dQw4w9WgXcQ", rssEpisodes.first().youtubeVideoId)
    assertEquals("2026-12-01", rssEpisodes.first().publishedDate)
  }

  @Test
  fun `aljazeera360 episode parser and account store inject auth headers and stream urls`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = AlJazeera360AccountStore(context)
    store.clear()
    assertFalse(store.loadState().isSignedIn)

    store.saveSession(
      email = "viewer@example.com",
      displayName = "Viewer",
      accessToken = "jwt_token_1234567890",
      cookies = "aj360_session=abc123",
    )
    val loaded = store.loadState()
    assertTrue(loaded.isSignedIn)
    assertTrue(loaded.hasAccessToken)
    assertTrue(loaded.hasSessionCookies)

    val headers = store.authHeadersForUrl("https://www.aljazeera360.com/ar/watch/test")
    assertEquals("Bearer jwt_token_1234567890", headers["Authorization"])
    assertEquals("aj360_session=abc123", headers["Cookie"])
    assertTrue(store.authHeadersForUrl("https://www.2m.ma/ar/replay").isEmpty())
    store.clear()

    val show =
      CatchupShow(
        id = "aj_ittijah",
        channelId = CatchupRepository.CHANNEL_ALJAZEERA,
        titleAr = "الاتجاه المعاكس",
        titleEn = "The Opposite Direction",
        titleFr = "La Direction Opposée",
        descriptionAr = "برنامج حواري",
        descriptionEn = "Debate",
        descriptionFr = "Débat",
        queryHint = "الاتجاه المعاكس",
      )
    val nextHtml =
      """
      <script id="__NEXT_DATA__" type="application/json">
      {"props":{"items":[{"title":"الاتجاه المعاكس: التحديات الإقليمية","slug":"/ar/watch/ittijah-ep1","publishedAt":"2026-12-06T20:00:00Z","duration":"2850","streamUrl":"https://cdn.aljazeera360.com/vod/ep1/master.m3u8"}]}}
      </script>
      """.trimIndent()
    val episodes = CatchupRepository.parseAlJazeera360Episodes(nextHtml, show, "https://www.aljazeera360.com")
    assertEquals(1, episodes.size)
    assertEquals("https://cdn.aljazeera360.com/vod/ep1/master.m3u8", episodes.first().directStreamUrl)
    assertEquals("47:30", episodes.first().durationText)

    val ytJson = """{"streamingData":{"hlsManifestUrl":"https://manifest.googlevideo.com/api/manifest/hls_playlist/master.m3u8","formats":[{"itag":22,"url":"https://rr1.googlevideo.com/videoplayback?itag=22&mime=video/mp4"}]}}"""
    val streams = CatchupRepository.extractYoutubeStreamUrlsFromPlayerResponse(ytJson)
    assertNotNull(streams)
    assertTrue(streams?.first?.contains("master.m3u8") == true)
    assertTrue(streams?.second?.contains("itag=22") == true)
  }

  @Test
  fun `liveTv update checker strictly allows only rakki khalid LiveTV urls`() {
    assertTrue(AppUpdateChecker.isAllowedRepoUrl("https://github.com/rakki.khalid/LiveTV/releases/download/v2.2/LiveTV-v2.2.apk"))
    assertTrue(AppUpdateChecker.isAllowedRepoUrl("https://api.github.com/repos/rakki.khalid/LiveTV/releases/latest"))
    assertTrue(AppUpdateChecker.isAllowedRepoUrl("https://github.com/rakki-khalid/LiveTV/releases/latest"))
    assertFalse(AppUpdateChecker.isAllowedRepoUrl("https://github.com/rakki29/LiveTV/releases/download/v2.1/LiveTV-v2.1.apk"))
    assertFalse(AppUpdateChecker.isAllowedRepoUrl("https://github.com/rakki.khalid/MubasherTV/releases/download/v2.0/app.apk"))
    assertFalse(AppUpdateChecker.isAllowedRepoUrl("http://github.com/rakki.khalid/LiveTV/releases/latest"))
    assertFalse(AppUpdateChecker.isAllowedRepoUrl("https://evil.example.com/LiveTV.apk"))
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
  fun `catchup extracts vesper authorisationToken parses dates prunes stale archive and sorts newest first`() {
    val vesperJson = """{"authorisationToken":"vesper_jwt_abc123456789","refreshToken":"ref_1","user":{"email":"u@test.com"}}"""
    assertEquals("vesper_jwt_abc123456789", CatchupRepository.extractAccessTokenFromAuthJson(vesperJson))

    val now = 1_796_688_000_000L // ~2026-12-07
    val tsIso = CatchupRepository.parsePublishedTimestampMs("2026-12-06T20:00:00Z", now)
    val tsRelAr = CatchupRepository.parsePublishedTimestampMs("منذ 3 أيام", now)
    val tsOld = CatchupRepository.parsePublishedTimestampMs("2015-05-01T10:00:00Z", now)
    assertTrue(tsIso > 0L)
    assertTrue(tsRelAr in (now - 4L * 86_400_000L)..(now - 2L * 86_400_000L))

    val oldDm =
      CatchupEpisode(
        id = "dm_old",
        channelId = CatchupRepository.CHANNEL_2M,
        showId = "2m_rachid_show",
        showTitle = "رشيد شو",
        title = "Archive 2015",
        publishedDate = "2015-05-01",
        publishedTimestampMs = tsOld,
        dailymotionVideoId = "x2old15",
      )
    val recentYt =
      CatchupEpisode(
        id = "yt_recent",
        channelId = CatchupRepository.CHANNEL_2M,
        showId = "2m_rachid_show",
        showTitle = "رشيد شو",
        title = "New Episode 2026",
        publishedDate = "2026-12-06",
        publishedTimestampMs = tsIso,
        youtubeVideoId = "newYt123456",
      )
    val undated =
      CatchupEpisode(
        id = "undated_1",
        channelId = CatchupRepository.CHANNEL_2M,
        showId = "2m_rachid_show",
        showTitle = "رشيد شو",
        title = "Undated Clip",
        publishedDate = "",
      )

    val pruned = CatchupRepository.pruneStaleArchiveEpisodes(listOf(oldDm, recentYt, undated))
    assertEquals(listOf(recentYt, undated), pruned)

    val midRecent = recentYt.copy(id = "yt_older_recent", publishedDate = "2026-12-04", publishedTimestampMs = tsRelAr)
    val newestFirst = CatchupRepository.sortEpisodes(listOf(undated, midRecent, recentYt), CatchupSortOrder.NEWEST_FIRST)
    assertEquals(listOf("yt_recent", "yt_older_recent", "undated_1"), newestFirst.map { it.id })

    val oldestFirst = CatchupRepository.sortEpisodes(listOf(undated, recentYt, midRecent), CatchupSortOrder.OLDEST_FIRST)
    assertEquals(listOf("yt_older_recent", "yt_recent", "undated_1"), oldestFirst.map { it.id })
  }

  @Test
  fun `playlist migration upgrades stale infosport redge and bein news urls`() {
    val staleInfosport =
      Channel(
        number = 47,
        id = "fr_infosport",
        nameAr = "إنفو سبورت+",
        nameEn = "Infosport+",
        logoUrl = "",
        category = PlaylistRepository.CATEGORY_SPORTS,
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
        category = PlaylistRepository.CATEGORY_SPORTS,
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
    assertEquals(NewsStreamResolver.BEIN_NEWS_CANONICAL_PRIMARY, outBein.streamUrl)

    assertTrue(NewsStreamResolver.isStaleBeinUrl("https://tvsen6.aynaott.com/beinsports/index.m3u8"))
    assertTrue(NewsStreamResolver.isStaleBeinUrl("https://bein-xtra-bein.amagi.tv/playlist.m3u8"))
    assertFalse(NewsStreamResolver.isStaleBeinUrl(NewsStreamResolver.BEIN_NEWS_CANONICAL_PRIMARY))

    val migratedAyna =
      PlaylistRepository.ensureBuiltInSnrtChannels(
        PlaylistData(
          updatedAt = "12:00",
          epgUrl = "",
          channels = listOf(staleBein.copy(streamUrl = "https://tvsen6.aynaott.com/beinsports/index.m3u8")),
        )
      )
    assertEquals(
      NewsStreamResolver.BEIN_NEWS_CANONICAL_PRIMARY,
      migratedAyna.channels.first { it.id == "sports_bein_news" }.streamUrl,
    )
  }

  @Test
  fun `aj360 rejects guest cloudflare cookies and placeholder session while accepting jwt email and vesper config`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = AlJazeera360AccountStore(context)
    store.clear()
    val repo = CatchupRepository(context, client = okhttp3.OkHttpClient())

    val guestState =
      repo.saveWebViewSession(
        email = "AlJazeera 360 Web Session",
        accessToken = "",
        cookies = "__cf_bm=abc123; OptanonConsent=yes; _ga=GA1.2.3.4",
      )
    assertFalse(guestState.isSignedIn)
    assertFalse(store.loadState().isSignedIn)

    val payloadB64 =
      java.util.Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString("""{"email":"viewer@aljazeera.net","sub":"user_123"}""".toByteArray())
    val fakeJwt = "eyJhbGciOiJIUzI1NiJ9.$payloadB64.sig123456"
    assertEquals("viewer@aljazeera.net", CatchupRepository.extractEmailFromJwt(fakeJwt))

    val signedState =
      repo.saveWebViewSession(
        email = "AlJazeera 360 Web Session",
        accessToken = "Bearer $fakeJwt",
        cookies = "__cf_bm=abc123",
      )
    assertTrue(signedState.isSignedIn)
    assertEquals("viewer@aljazeera.net", signedState.email)
    store.clear()

    val chunkJs =
      """
      var cfg = {
        baseUrl: "https://dce-frontoffice.imggaming.com",
        apiKey: "857a1e5d-e35e-4fdf-805b-a87b6f8364bf",
        Realm: "dce.aljazeera",
        "x-app-var": "5.22.1"
      };
      """.trimIndent()
    val vesperCfg = CatchupRepository.extractVesperConfigFromScriptOrHtml(chunkJs)
    assertNotNull(vesperCfg)
    assertEquals("https://dce-frontoffice.imggaming.com", vesperCfg?.apiBase)
    assertEquals("857a1e5d-e35e-4fdf-805b-a87b6f8364bf", vesperCfg?.apiKey)
    assertEquals("dce.aljazeera", vesperCfg?.realm)
    assertEquals("5.22.1", vesperCfg?.appVar)
  }

  @Test
  fun `dailymotion and youtube playback helpers preserve streams and headers`() {
    val dmMetadataJson =
      """
      {
        "qualities": {
          "auto": [
            {"type": "application/x-mpegURL", "url": "https://www.dailymotion.com/cdn/manifest/video/x9abc12.m3u8"}
          ],
          "720": [
            {"type": "video/mp4", "url": "https://vod.dmcdn.net/sec2(abc)/video/720.mp4"}
          ]
        }
      }
      """.trimIndent()
    val dmStreams = CatchupRepository.extractDailymotionPlayableStreams(dmMetadataJson)
    assertNotNull(dmStreams)
    assertEquals("https://www.dailymotion.com/cdn/manifest/video/x9abc12.m3u8", dmStreams?.first)
    assertEquals("https://vod.dmcdn.net/sec2(abc)/video/720.mp4", dmStreams?.second)

    val dmMp4Only =
      """
      {
        "qualities": {
          "480": [
            {"type": "video/mp4", "url": "https://vod.dmcdn.net/video/480.mp4"}
          ]
        }
      }
      """.trimIndent()
    val dmFallback = CatchupRepository.extractDailymotionPlayableStreams(dmMp4Only)
    assertEquals("https://vod.dmcdn.net/video/480.mp4", dmFallback?.first)

    val headers = CatchupRepository.buildYoutubePlaybackHeaders("com.google.ios.youtube/19.29.1")
    assertEquals("com.google.ios.youtube/19.29.1", headers["User-Agent"])
    assertEquals("https://www.youtube.com/", headers["Referer"])
    assertEquals("https://www.youtube.com", headers["Origin"])
  }
}
