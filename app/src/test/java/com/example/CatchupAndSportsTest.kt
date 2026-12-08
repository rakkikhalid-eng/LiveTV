package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AlJazeera360AccountStore
import com.example.data.CatchupRepository
import com.example.data.PlaylistRepository
import com.example.model.CatchupShow
import com.example.model.Channel
import com.example.network.ChannelSourceOverride
import com.example.player.FranceTntStreamResolver
import com.example.player.NewsStreamResolver
import com.example.ui.CategoryKeys
import com.example.ui.MubasherUiState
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
      listOf("sports_bein_news", "snrt_arryadia", "fr_lequipe", "fr_infosport"),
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
}
