package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.PlaylistRepository
import com.example.model.Channel
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.test.runTest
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
class PlaylistRepositoryTest {

  @Test
  fun `loads all 113 bundled and Vavoo channels across categories without removed channels`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = PlaylistRepository(context)
    val playlist = repo.loadCachedOrBundledPlaylist()

    assertEquals(113, playlist.channels.size)
    assertEquals("https://xmltvfr.fr/xmltv/xmltv_tnt.xml.gz", playlist.epgUrl)
    assertEquals("aljazeera_ar", playlist.channels[0].id)
    assertEquals("الجزيرة", playlist.channels[0].nameAr)
    assertEquals("aljazeera_now", playlist.channels[1].id)
    assertEquals("الجزيرة الآن", playlist.channels[1].nameAr)
    assertEquals("snrt_al_aoula", playlist.channels[11].id)
    assertEquals("ma_2m", playlist.channels[18].id)
    assertEquals("fr_france24", playlist.channels[20].id)
    assertEquals("fr_euronews", playlist.channels[27].id)
    assertEquals("fr_france5", playlist.channels[32].id)
    assertEquals("fr_tf1", playlist.channels[33].id)
    assertEquals("fr_m6", playlist.channels[34].id)
    assertEquals("fr_cstar", playlist.channels[44].id)
    assertEquals("vavoo://fr/fr_cstar", playlist.channels[44].backupStreamUrl)
    assertEquals("vavoo://fr/fr_franceinfo", playlist.channels.first { it.id == "fr_franceinfo" }.backupStreamUrl)
    assertEquals("fr_canalplus", playlist.channels[45].id)
    assertEquals("vavoo://fr/fr_canalplus", playlist.channels[45].streamUrl)
    assertEquals("fr_canalplus_sport360", playlist.channels[62].id)
    assertEquals("vavoo://fr/fr_canalplus_sport360", playlist.channels[62].streamUrl)
    assertEquals("sports_bein_news", playlist.channels[63].id)
    assertEquals(PlaylistRepository.CATEGORY_NEWS, playlist.channels[63].category)
    assertEquals("fr_infosport", playlist.channels[64].id)
    assertEquals(PlaylistRepository.CATEGORY_FRANCE_TNT, playlist.channels[64].category)
    assertTrue(playlist.channels.any { it.id == "fr_canalplus_live12" && it.category == PlaylistRepository.CATEGORY_VAVOO })
    assertTrue(playlist.channels.any { it.id == "fr_eurosport1" && it.category == PlaylistRepository.CATEGORY_VAVOO })
    assertFalse(
      playlist.channels.any {
        it.id == "fr_lcp" || it.id == "fr_publicsenat" || it.id == "fr_kto"
      }
    )
  }

  @Test
  fun `parses xmltv programme entries with rich fields aliases and gzip payload`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = PlaylistRepository(context)

    val now = System.currentTimeMillis()
    val sdf = java.text.SimpleDateFormat("yyyyMMddHHmmss Z", java.util.Locale.US)
    val startNow = sdf.format(java.util.Date(now - 600_000L))
    val endNow = sdf.format(java.util.Date(now + 600_000L))
    val startNext = sdf.format(java.util.Date(now + 600_000L))
    val endNext = sdf.format(java.util.Date(now + 1_800_000L))

    val xml =
      """
      <?xml version="1.0" encoding="UTF-8"?>
      <tv>
        <channel id="NT1.fr">
          <display-name>TFX</display-name>
        </channel>
        <channel id="LEquipe21.fr">
          <display-name>L'Équipe</display-name>
        </channel>
        <channel id="Numero23.fr">
          <display-name>RMC Story</display-name>
        </channel>
        <programme start="$startNow" stop="$endNow" channel="AlJazeera.qa">
          <title lang="ar">نشرة الأخبار</title>
          <sub-title>تغطية خاصة</sub-title>
          <desc>تفاصيل كاملة للأحداث الجارية</desc>
          <category>News</category>
          <episode-num system="onscreen">S01E05</episode-num>
          <icon src="https://example.com/poster.jpg" />
        </programme>
        <programme start="$startNext" stop="$endNext" channel="AlJazeera.qa">
          <title lang="ar">ما وراء الخبر</title>
        </programme>
        <programme start="$startNow" stop="$endNow" channel="NT1.fr">
          <title lang="fr">Journal TFX</title>
        </programme>
        <programme start="$startNow" stop="$endNow" channel="LEquipe21.fr">
          <title lang="fr">L'Équipe du Soir</title>
        </programme>
        <programme start="$startNow" stop="$endNow" channel="Numero23.fr">
          <title lang="fr">RMC Découverte Doc</title>
        </programme>
      </tv>
      """.trimIndent()

    val gzippedBytes =
      ByteArrayOutputStream().use { bos ->
        GZIPOutputStream(bos).use { gzip ->
          gzip.write(xml.toByteArray(Charsets.UTF_8))
        }
        bos.toByteArray()
      }
    val decodedXml = repo.decodeEpgPayload(gzippedBytes, "https://xmltvfr.fr/xmltv/xmltv_tnt.xml.gz")
    assertTrue(decodedXml.contains("Journal TFX"))

    val parsed = repo.parseXmlTv(decodedXml)
    val epg = parsed["AlJazeera.qa"]
    assertNotNull(epg)
    assertEquals("نشرة الأخبار", epg?.current?.title)
    assertEquals("تغطية خاصة", epg?.current?.subtitle)
    assertEquals("تفاصيل كاملة للأحداث الجارية", epg?.current?.description)
    assertEquals("News", epg?.current?.category)
    assertEquals("S01E05", epg?.current?.episodeNum)
    assertEquals("https://example.com/poster.jpg", epg?.current?.iconUrl)
    assertEquals("ما وراء الخبر", epg?.next?.title)

    val tfxChannel = Channel(1, "fr_tfx", "TFX", "TFX", "", "", epgId = "TFX.fr")
    val lequipeChannel = Channel(2, "fr_lequipe", "L'Équipe", "L'Équipe", "", "", epgId = "LEquipe.fr")
    val rmcStoryChannel = Channel(3, "fr_rmcstory", "RMC Story", "RMC Story", "", "", epgId = "RMCStory.fr")

    assertEquals("Journal TFX", PlaylistRepository.findEpgForChannel(tfxChannel, parsed)?.current?.title)
    assertEquals("L'Équipe du Soir", PlaylistRepository.findEpgForChannel(lequipeChannel, parsed)?.current?.title)
    assertEquals("RMC Découverte Doc", PlaylistRepository.findEpgForChannel(rmcStoryChannel, parsed)?.current?.title)
  }
}
