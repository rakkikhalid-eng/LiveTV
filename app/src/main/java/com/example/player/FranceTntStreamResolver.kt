package com.example.player

import com.example.config.AppConstants
import com.example.model.Channel
import com.example.network.ChannelSourceOverride
import com.example.network.FranceTntSourcePriority
import com.example.network.NetworkPreferences
import com.example.network.NetworkRuntimeConfig
import com.example.util.AppLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class ResolvedFranceTntStream(
  val primaryUrl: String,
  val fallbackUrl: String,
  val discoveredBaseUrl: String = "",
  val customHeaders: Map<String, String> = emptyMap(),
)

/**
 * Dynamic HLS stream resolver & background updater for free-to-air French TNT & public channels
 * whose streams resolve via official broadcaster APIs (ARTE config API, France 24 FR, ftven mondial,
 * Canal+, TV5Monde, Redge CDN, ParaTV, Dailymotion live_onair API, and iptv-org/Free-TV playlists).
 */
object FranceTntStreamResolver {
  const val KEY_FRANCE24_FR = "fr_france24"
  const val KEY_ARTE_FR = "fr_arte"
  const val KEY_TV5_FBS = "fr_tv5monde_fbs"
  const val KEY_TV5_INFO = "fr_tv5monde_info"
  const val KEY_FRANCEINFO = "fr_franceinfo"
  const val KEY_BFMTV = "fr_bfmtv"
  const val KEY_CNEWS = "fr_cnews"
  const val KEY_EURONEWS_FR = "fr_euronews"
  const val KEY_BFM_BUSINESS = "fr_bfmbusiness"
  const val KEY_LEQUIPE = "fr_lequipe"
  const val KEY_FRANCE2 = "fr_france2"
  const val KEY_FRANCE3 = "fr_france3"
  const val KEY_FRANCE5 = "fr_france5"
  const val KEY_TF1 = "fr_tf1"
  const val KEY_M6 = "fr_m6"
  const val KEY_FRANCE4 = "fr_france4"
  const val KEY_W9 = "fr_w9"
  const val KEY_TMC = "fr_tmc"
  const val KEY_TFX = "fr_tfx"
  const val KEY_LCI = "fr_lci"
  const val KEY_GULLI = "fr_gulli"
  const val KEY_6TER = "fr_6ter"
  const val KEY_RMC_STORY = "fr_rmcstory"
  const val KEY_RMC_DECOUVERTE = "fr_rmcdecouverte"
  const val KEY_CSTAR = "fr_cstar"
  const val KEY_INFOSPORT = "fr_infosport"
  const val KEY_CANALPLUS = "fr_canalplus"
  const val KEY_CANALPLUS_CINEMA = "fr_canalplus_cinema"
  const val KEY_CANALPLUS_SERIES = "fr_canalplus_series"
  const val KEY_CANALPLUS_FAMILY = "fr_canalplus_family"
  const val KEY_CANALPLUS_DOCS = "fr_canalplus_docs"
  const val KEY_CANALPLUS_BOXOFFICE = "fr_canalplus_boxoffice"
  const val KEY_CANALPLUS_GRAND_ECRAN = "fr_canalplus_grand_ecran"
  const val KEY_OCS = "fr_ocs"
  const val KEY_CANALPLUS_LIVE1 = "fr_canalplus_live1"
  const val KEY_CANALPLUS_LIVE2 = "fr_canalplus_live2"
  const val KEY_CANALPLUS_LIVE3 = "fr_canalplus_live3"
  const val KEY_CANALPLUS_LIVE4 = "fr_canalplus_live4"
  const val KEY_CANALPLUS_LIVE5 = "fr_canalplus_live5"
  const val KEY_CANALPLUS_LIVE6 = "fr_canalplus_live6"
  const val KEY_CANALPLUS_LIVE7 = "fr_canalplus_live7"
  const val KEY_CANALPLUS_LIVE8 = "fr_canalplus_live8"
  const val KEY_CANALPLUS_LIVE9 = "fr_canalplus_live9"
  const val KEY_CANALPLUS_LIVE10 = "fr_canalplus_live10"
  const val KEY_CANALPLUS_LIVE11 = "fr_canalplus_live11"
  const val KEY_CANALPLUS_LIVE12 = "fr_canalplus_live12"
  const val KEY_TF1_SERIES_FILMS = "fr_tf1_series_films"
  const val KEY_CHERIE25 = "fr_cherie25"
  const val KEY_RTL9 = "fr_rtl9"
  const val KEY_PARIS_PREMIERE = "fr_paris_premiere"
  const val KEY_TEVA = "fr_teva"
  const val KEY_CANALPLUS_SPORT = "fr_canalplus_sport"
  const val KEY_CANALPLUS_FOOT = "fr_canalplus_foot"
  const val KEY_CANALPLUS_SPORT360 = "fr_canalplus_sport360"
  // Vavoo Sports
  const val KEY_EUROSPORT1 = "fr_eurosport1"
  const val KEY_EUROSPORT2 = "fr_eurosport2"
  const val KEY_BEIN_SPORTS1 = "fr_bein_sports1"
  const val KEY_BEIN_SPORTS2 = "fr_bein_sports2"
  const val KEY_BEIN_SPORTS3 = "fr_bein_sports3"
  const val KEY_RMC_SPORT1 = "fr_rmc_sport1"
  const val KEY_RMC_SPORT2 = "fr_rmc_sport2"
  const val KEY_AUTOMOTO = "fr_automoto"
  const val KEY_EQUIDIA = "fr_equidia"
  // Vavoo Enfants
  const val KEY_DISNEY_CHANNEL = "fr_disney_channel"
  const val KEY_CARTOON_NETWORK = "fr_cartoon_network"
  const val KEY_BOOMERANG = "fr_boomerang"
  const val KEY_NICKELODEON = "fr_nickelodeon"
  const val KEY_TIJI = "fr_tiji"
  const val KEY_CANAL_J = "fr_canal_j"
  const val KEY_TELETOON_PLUS = "fr_teletoon_plus"
  const val KEY_PIWI_PLUS = "fr_piwi_plus"
  const val KEY_MANGAS = "fr_mangas"
  // Vavoo Musique
  const val KEY_M6_MUSIC = "fr_m6_music"
  const val KEY_MCM = "fr_mcm"
  const val KEY_NRJ_HITS = "fr_nrj_hits"
  const val KEY_RFM_TV = "fr_rfm_tv"
  const val KEY_TRACE_URBAN = "fr_trace_urban"
  const val KEY_MTV_HITS = "fr_mtv_hits"
  const val KEY_MEZZO = "fr_mezzo"
  const val KEY_MELODY = "fr_melody"
  // Vavoo Documentaires
  const val KEY_PLANETE_PLUS = "fr_planete_plus"
  const val KEY_PLANETE_CRIME = "fr_planete_crime"
  const val KEY_PLANETE_AVENTURE = "fr_planete_aventure"
  const val KEY_NAT_GEO = "fr_nat_geo"
  const val KEY_NAT_GEO_WILD = "fr_nat_geo_wild"
  const val KEY_DISCOVERY = "fr_discovery"
  const val KEY_DISCOVERY_SCIENCE = "fr_discovery_science"
  const val KEY_USHUAIA_TV = "fr_ushuaia_tv"
  const val KEY_HISTOIRE_TV = "fr_histoire_tv"
  const val KEY_TOUTE_LHISTOIRE = "fr_toute_lhistoire"
  const val KEY_SEASONS = "fr_seasons"
  const val KEY_ANIMAUX = "fr_animaux"

  val CANALPLUS_LIVE_KEYS =
    listOf(
      KEY_CANALPLUS_LIVE1,
      KEY_CANALPLUS_LIVE2,
      KEY_CANALPLUS_LIVE3,
      KEY_CANALPLUS_LIVE4,
      KEY_CANALPLUS_LIVE5,
      KEY_CANALPLUS_LIVE6,
      KEY_CANALPLUS_LIVE7,
      KEY_CANALPLUS_LIVE8,
      KEY_CANALPLUS_LIVE9,
      KEY_CANALPLUS_LIVE10,
      KEY_CANALPLUS_LIVE11,
      KEY_CANALPLUS_LIVE12,
    )

  val FRANCE_TV_GROUP_KEYS = listOf(KEY_FRANCE2, KEY_FRANCE3, KEY_FRANCE4, KEY_FRANCE5, KEY_FRANCEINFO)
  val TF1_GROUP_KEYS = listOf(KEY_TF1, KEY_TMC, KEY_TFX, KEY_TF1_SERIES_FILMS, KEY_LCI)
  val M6_GROUP_KEYS = listOf(KEY_M6, KEY_W9, KEY_6TER, KEY_GULLI, KEY_PARIS_PREMIERE, KEY_TEVA, KEY_M6_MUSIC)
  val CANALPLUS_CINEMA_GROUP_KEYS =
    listOf(
      KEY_CANALPLUS,
      KEY_CANALPLUS_CINEMA,
      KEY_CANALPLUS_SERIES,
      KEY_CANALPLUS_FAMILY,
      KEY_CANALPLUS_DOCS,
      KEY_CANALPLUS_BOXOFFICE,
      KEY_CANALPLUS_GRAND_ECRAN,
      KEY_OCS,
    ) + CANALPLUS_LIVE_KEYS
  val NEWS_INFO_GROUP_KEYS =
    listOf(KEY_FRANCE24_FR, KEY_BFMTV, KEY_CNEWS, KEY_BFM_BUSINESS, KEY_EURONEWS_FR)
  val CULTURE_SPORTS_GROUP_KEYS =
    listOf(
      KEY_ARTE_FR,
      KEY_TV5_FBS,
      KEY_TV5_INFO,
      KEY_LEQUIPE,
      KEY_INFOSPORT,
      KEY_CANALPLUS_SPORT,
      KEY_CANALPLUS_FOOT,
      KEY_CANALPLUS_SPORT360,
      KEY_EUROSPORT1,
      KEY_EUROSPORT2,
      KEY_BEIN_SPORTS1,
      KEY_BEIN_SPORTS2,
      KEY_BEIN_SPORTS3,
      KEY_RMC_SPORT1,
      KEY_RMC_SPORT2,
      KEY_AUTOMOTO,
      KEY_EQUIDIA,
      KEY_RMC_STORY,
      KEY_RMC_DECOUVERTE,
      KEY_CSTAR,
      KEY_CHERIE25,
      KEY_RTL9,
      KEY_DISNEY_CHANNEL,
      KEY_CARTOON_NETWORK,
      KEY_BOOMERANG,
      KEY_NICKELODEON,
      KEY_TIJI,
      KEY_CANAL_J,
      KEY_TELETOON_PLUS,
      KEY_PIWI_PLUS,
      KEY_MANGAS,
      KEY_MCM,
      KEY_NRJ_HITS,
      KEY_RFM_TV,
      KEY_TRACE_URBAN,
      KEY_MTV_HITS,
      KEY_MEZZO,
      KEY_MELODY,
      KEY_PLANETE_PLUS,
      KEY_PLANETE_CRIME,
      KEY_PLANETE_AVENTURE,
      KEY_NAT_GEO,
      KEY_NAT_GEO_WILD,
      KEY_DISCOVERY,
      KEY_DISCOVERY_SCIENCE,
      KEY_USHUAIA_TV,
      KEY_HISTOIRE_TV,
      KEY_TOUTE_LHISTOIRE,
      KEY_SEASONS,
      KEY_ANIMAUX,
    )

  const val CANONICAL_FRANCE24_FR_PRIMARY =
    "https://live.france24.com/hls/live/2037179/F24_FR_HI_HLS/master.m3u8"
  const val CANONICAL_FRANCE24_FR_BACKUP =
    "https://cdn.france24.com/hls/live/2037179/F24_FR_HI_HLS/master.m3u8"

  const val CANONICAL_ARTE_FR_REDGE =
    "https://n-5-2.eu.cdn-redge.media/livehls/oeu/mt/live/arte_fr/live.livx/playlist.m3u8"
  const val CANONICAL_ARTE_FR_PRIMARY = CANONICAL_ARTE_FR_REDGE
  const val CANONICAL_ARTE_FR_BACKUP =
    "https://artesimulcast.akamaized.net/hls/live/2031003/artelive_fr/master_v720.m3u8"
  const val ARTE_FR_PLAYER_CONFIG_API = "https://api.arte.tv/api/player/v2/config/fr/LIVE"

  const val CANONICAL_TV5_FBS_PRIMARY =
    "https://n-5-2.eu.cdn-redge.media/livehls/oeu/mt/live/tv5_monde_fbs/live.livx/playlist.m3u8"
  const val CANONICAL_TV5_FBS_BACKUP =
    "https://ott.tv5monde.com/Content/HLS/Live/channel(europe)/variant.m3u8"

  const val CANONICAL_TV5_INFO_PRIMARY =
    "https://ott.tv5monde.com/Content/HLS/Live/channel(info)/variant.m3u8"
  const val CANONICAL_TV5_INFO_BACKUP =
    "https://ott.tv5monde.com/Content/HLS/Live/channel(europe)/variant.m3u8"

  const val CANONICAL_FRANCEINFO_PRIMARY =
    "https://simulcast-p.ftven.fr/simulcast/France_Info/hls_monde_frinfo/index.m3u8"
  const val CANONICAL_BFMTV_PRIMARY =
    "https://ncdn-live-bfm.pfd.sfr.net/shls/LIVE\$BFM_TV/index.m3u8"
  const val CANONICAL_CNEWS_PRIMARY =
    "https://hls-m010.live-lv3.canalplus-cdn.net/live/disk/cnews-clair-hd/ios-v3-hd-clair/cnews-clair-hd.m3u8"
  const val CANONICAL_EURONEWS_FR_PRIMARY =
    "https://euronews.alteox.app/hls/fr_stream.m3u8"
  const val CANONICAL_BFM_BUSINESS_PRIMARY =
    "https://ncdn-live-bfm.pfd.sfr.net/shls/LIVE\$BFM_BUSINESS/index.m3u8"
  const val CANONICAL_LEQUIPE_PRIMARY =
    "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/lequipe/lequipe-dm.m3u8"
  const val CANONICAL_FRANCE2_REDGE =
    "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/france_2/live.livx/playlist.m3u8"
  const val CANONICAL_FRANCE2_PRIMARY = CANONICAL_FRANCE2_REDGE
  const val CANONICAL_FRANCE3_REDGE =
    "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/france_3/live.livx/playlist.m3u8"
  const val CANONICAL_FRANCE3_PRIMARY = CANONICAL_FRANCE3_REDGE
  const val CANONICAL_FRANCE5_REDGE =
    "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/france_5/live.livx/playlist.m3u8"
  const val CANONICAL_FRANCE5_PRIMARY = CANONICAL_FRANCE5_REDGE
  const val CANONICAL_TF1_REDGE =
    "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/tf1/live.livx/playlist.m3u8"
  const val CANONICAL_TF1_PARATV =
    "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/tf1.m3u8"
  const val CANONICAL_TF1_PRIMARY = CANONICAL_TF1_REDGE
  const val CANONICAL_M6_REDGE =
    "https://n-5-2.eu.cdn-redge.media/livehls/oeu/mt/live/m6_fr/live.livx/playlist.m3u8"
  const val CANONICAL_M6_PRIMARY = CANONICAL_M6_REDGE
  const val CANONICAL_FRANCE4_REDGE =
    "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/france_4/live.livx/playlist.m3u8"
  const val CANONICAL_FRANCE4_PRIMARY = CANONICAL_FRANCE4_REDGE
  const val CANONICAL_W9_REDGE =
    "https://n-5-2.eu.cdn-redge.media/livehls/oeu/mt/live/w9_fr/live.livx/playlist.m3u8"
  const val CANONICAL_W9_PRIMARY = CANONICAL_W9_REDGE
  const val CANONICAL_TMC_REDGE =
    "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/tmc_fr/live.livx/playlist.m3u8"
  const val CANONICAL_TMC_PRIMARY =
    "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/tmc.m3u8"
  const val CANONICAL_TFX_REDGE =
    "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/tfx_fr/live.livx/playlist.m3u8"
  const val CANONICAL_TFX_PRIMARY =
    "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/tfx.m3u8"
  const val CANONICAL_LCI_REDGE =
    "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/lci/live.livx/playlist.m3u8"
  const val CANONICAL_LCI_PRIMARY =
    "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/lci.m3u8"
  const val CANONICAL_GULLI_REDGE =
    "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/gulli/live.livx/playlist.m3u8"
  const val CANONICAL_GULLI_PRIMARY =
    "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/m6plus/gulli.m3u8"
  const val CANONICAL_6TER_REDGE =
    "https://n-5-2.eu.cdn-redge.media/livehls/oeu/mt/live/6ter_fr/live.livx/playlist.m3u8"
  const val CANONICAL_6TER_PRIMARY = CANONICAL_6TER_REDGE
  const val CANONICAL_RMC_STORY_PRIMARY =
    "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/rmc/rmcstory.m3u8"
  const val CANONICAL_RMC_DECOUVERTE_PRIMARY =
    "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/rmc/rmcdecouverte.m3u8"
  const val CANONICAL_CSTAR_PRIMARY =
    "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/canalplus/cstar-dm.m3u8"
  const val CANONICAL_INFOSPORT_REDGE =
    "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/infosport/live.livx/playlist.m3u8"
  const val CANONICAL_INFOSPORT_PARATV =
    "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/canalplus/infosport-dm.m3u8"
  const val CANONICAL_INFOSPORT_CLAIR =
    "https://hls-m010.live-lv3.canalplus-cdn.net/live/disk/infosportplus-clair-hd/ios-v3-hd-clair/infosportplus-clair-hd.m3u8"
  const val CANONICAL_INFOSPORT_PRIMARY = CANONICAL_INFOSPORT_CLAIR

  const val IPTV_ORG_FR_M3U_URL = "https://iptv-org.github.io/iptv/countries/fr.m3u"
  const val IPTV_ORG_FRA_M3U_URL = "https://iptv-org.github.io/iptv/languages/fra.m3u"
  const val FREE_TV_FR_M3U_URL =
    "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlists/playlist_france.m3u8"
  const val SCHUMIJO_FR_M3U_URL =
    "https://raw.githubusercontent.com/schumijo/iptv/main/fr.m3u8"
  const val PARATV_MAIN_M3U_URL =
    "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/playlists/paratv/main/paratv.m3u"
  const val PARATV_RMC_BFM_M3U_URL =
    "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/playlists/paratv/group/rmc-bfm/rmc-bfm.m3u"
  const val PARATV_CANALPLUS_M3U_URL =
    "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/playlists/paratv/group/canalplus/canalplus.m3u"

  private val PARATV_M3U_SOURCES = listOf(PARATV_MAIN_M3U_URL, PARATV_RMC_BFM_M3U_URL, PARATV_CANALPLUS_M3U_URL)
  private val OTHER_M3U_SOURCES =
    listOf(FREE_TV_FR_M3U_URL, SCHUMIJO_FR_M3U_URL, IPTV_ORG_FR_M3U_URL, IPTV_ORG_FRA_M3U_URL)

  private const val ACCEPT_LANGUAGE_FR = "fr-FR,fr;q=0.9,en-US;q=0.7,en;q=0.6"
  private const val RESOLVED_CACHE_TTL_MS = 10L * 60L * 1000L
  private const val M3U_CACHE_TTL_MS = 15L * 60L * 1000L

  private data class ChannelSpec(
    val key: String,
    val pageUrls: List<String>,
    val dailymotionProfiles: List<String>,
    val dailymotionIds: List<String>,
    val staticCandidates: List<String>,
    val referer: String,
    val isFastStaticCdn: Boolean,
  )

  private val SPECS: Map<String, ChannelSpec> =
    listOf(
      ChannelSpec(
        key = KEY_FRANCE24_FR,
        pageUrls = listOf("https://www.france24.com/fr/direct"),
        dailymotionProfiles = emptyList(),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(
          CANONICAL_FRANCE24_FR_PRIMARY,
          CANONICAL_FRANCE24_FR_BACKUP,
          "https://live.france24.com/hls/live/2037179/F24_FR_HI_HLS/master_5000.m3u8",
          "https://cdn.france24.com/hls/live/2037179/F24_FR_HI_HLS/master_5000.m3u8",
          "https://live.france24.com/hls/live/2037179/F24_FR_LO_HLS/master.m3u8",
        ),
        referer = "https://www.france24.com/",
        isFastStaticCdn = true,
      ),
      ChannelSpec(
        key = KEY_ARTE_FR,
        pageUrls = listOf("https://www.arte.tv/fr/direct/"),
        dailymotionProfiles = listOf("ARTE"),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(
          CANONICAL_ARTE_FR_REDGE,
          CANONICAL_ARTE_FR_BACKUP,
          "https://artesimulcast.akamaized.net/hls/live/2031003/artelive_fr/master.m3u8",
          "https://artesimulcast.akamaized.net/hls/live/2031003-b/artelive_fr/master_v720.m3u8",
          "https://artesimulcast.akamaized.net/hls/live/2031003/artelive_fr/index.m3u8",
          "https://artelive-fr.akamaized.net/hls/live/2031003/artelive_fr/index.m3u8",
        ),
        referer = "https://www.arte.tv/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_TV5_FBS,
        pageUrls = listOf("https://www.tv5monde.com/"),
        dailymotionProfiles = emptyList(),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(
          CANONICAL_TV5_FBS_PRIMARY,
          CANONICAL_TV5_FBS_BACKUP,
        ),
        referer = "https://www.tv5monde.com/",
        isFastStaticCdn = true,
      ),
      ChannelSpec(
        key = KEY_TV5_INFO,
        pageUrls = listOf("https://www.tv5monde.com/"),
        dailymotionProfiles = emptyList(),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(
          CANONICAL_TV5_INFO_PRIMARY,
          CANONICAL_TV5_INFO_BACKUP,
        ),
        referer = "https://www.tv5monde.com/",
        isFastStaticCdn = true,
      ),
      ChannelSpec(
        key = KEY_FRANCEINFO,
        pageUrls = listOf("https://www.francetvinfo.fr/en-direct/tv.html"),
        dailymotionProfiles = listOf("franceinfo"),
        dailymotionIds = listOf("x4rdeu6"),
        staticCandidates = listOf(CANONICAL_FRANCEINFO_PRIMARY),
        referer = "https://www.francetvinfo.fr/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_BFMTV,
        pageUrls = listOf("https://www.bfmtv.com/mediaplayer/live-video/"),
        dailymotionProfiles = listOf("BFMTV"),
        dailymotionIds = listOf("xgz4t1", "x843t8y"),
        staticCandidates = listOf(CANONICAL_BFMTV_PRIMARY),
        referer = "https://www.bfmtv.com/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_CNEWS,
        pageUrls = listOf("https://www.cnews.fr/le-direct", "https://www.dailymotion.com/CNEWS"),
        dailymotionProfiles = listOf("CNEWS"),
        dailymotionIds = listOf("x8c1h7s", "x3b68jn"),
        staticCandidates = listOf(CANONICAL_CNEWS_PRIMARY),
        referer = "https://www.cnews.fr/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_EURONEWS_FR,
        pageUrls = listOf("https://fr.euronews.com/live"),
        dailymotionProfiles = emptyList(),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(CANONICAL_EURONEWS_FR_PRIMARY),
        referer = "https://fr.euronews.com/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_BFM_BUSINESS,
        pageUrls = listOf("https://www.bfmtv.com/economie/replay-emissions/bfm-business-en-direct/"),
        dailymotionProfiles = listOf("bfmbusiness"),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(
          CANONICAL_BFM_BUSINESS_PRIMARY,
          "${CANONICAL_BFM_BUSINESS_PRIMARY}?start=LIVE&end=END",
        ),
        referer = "https://www.bfmtv.com/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_LEQUIPE,
        pageUrls = listOf("https://www.lequipe.fr/tv/"),
        dailymotionProfiles = listOf("lequipe"),
        dailymotionIds = listOf("x2lefik"),
        staticCandidates = listOf(CANONICAL_LEQUIPE_PRIMARY),
        referer = "https://www.lequipe.fr/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_FRANCE2,
        pageUrls = listOf("https://www.france.tv/france-2/direct.html"),
        dailymotionProfiles = emptyList(),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(
          CANONICAL_FRANCE2_REDGE,
          "https://n-5-2.eu.cdn-redge.media/livehls/oeu/mt/live/france_2/live.livx/playlist.m3u8",
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/francetv/backup/france2.m3u8",
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/francetv/france2.m3u8",
        ),
        referer = "https://www.france.tv/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_FRANCE3,
        pageUrls = listOf("https://www.france.tv/france-3/direct.html"),
        dailymotionProfiles = emptyList(),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(
          CANONICAL_FRANCE3_REDGE,
          "https://n-5-2.eu.cdn-redge.media/livehls/oeu/mt/live/france_3/live.livx/playlist.m3u8",
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/francetv/backup/france3.m3u8",
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/francetv/france3.m3u8",
        ),
        referer = "https://www.france.tv/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_FRANCE5,
        pageUrls = listOf("https://www.france.tv/france-5/direct.html"),
        dailymotionProfiles = emptyList(),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(
          CANONICAL_FRANCE5_REDGE,
          "https://n-5-2.eu.cdn-redge.media/livehls/oeu/mt/live/france_5/live.livx/playlist.m3u8",
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/francetv/backup/france5.m3u8",
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/francetv/france5.m3u8",
        ),
        referer = "https://www.france.tv/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_TF1,
        pageUrls = listOf("https://www.tf1.fr/tf1/direct"),
        dailymotionProfiles = emptyList(),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(
          CANONICAL_TF1_REDGE,
          "https://n-5-2.eu.cdn-redge.media/livehls/oeu/mt/live/tf1/live.livx/playlist.m3u8",
          "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/tf1_fr/live.livx/playlist.m3u8",
          CANONICAL_TF1_PARATV,
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/backup/tf1.m3u8",
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1/tf1.m3u8",
        ),
        referer = "https://www.tf1.fr/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_M6,
        pageUrls = listOf("https://www.m6.fr/m6/direct"),
        dailymotionProfiles = emptyList(),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(
          CANONICAL_M6_REDGE,
          "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/m6_fr/live.livx/playlist.m3u8",
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/m6plus/m6.m3u8",
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/m6/m6.m3u8",
        ),
        referer = "https://www.m6.fr/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_FRANCE4,
        pageUrls = listOf("https://www.france.tv/france-4/direct.html"),
        dailymotionProfiles = emptyList(),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(
          CANONICAL_FRANCE4_REDGE,
          "https://n-5-2.eu.cdn-redge.media/livehls/oeu/mt/live/france_4/live.livx/playlist.m3u8",
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/francetv/backup/france4.m3u8",
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/francetv/france4.m3u8",
        ),
        referer = "https://www.france.tv/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_W9,
        pageUrls = listOf("https://www.m6.fr/w9/direct"),
        dailymotionProfiles = emptyList(),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(
          CANONICAL_W9_REDGE,
          "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/w9_fr/live.livx/playlist.m3u8",
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/m6plus/w9.m3u8",
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/m6/w9.m3u8",
        ),
        referer = "https://www.m6.fr/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_TMC,
        pageUrls = listOf("https://www.tf1.fr/tmc/direct"),
        dailymotionProfiles = emptyList(),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(
          CANONICAL_TMC_REDGE,
          "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/tmc/live.livx/playlist.m3u8",
          CANONICAL_TMC_PRIMARY,
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/backup/tmc.m3u8",
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1/tmc.m3u8",
        ),
        referer = "https://www.tf1.fr/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_TFX,
        pageUrls = listOf("https://www.tf1.fr/tfx/direct"),
        dailymotionProfiles = emptyList(),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(
          CANONICAL_TFX_REDGE,
          "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/tfx/live.livx/playlist.m3u8",
          CANONICAL_TFX_PRIMARY,
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/backup/tfx.m3u8",
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1/tfx.m3u8",
        ),
        referer = "https://www.tf1.fr/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_LCI,
        pageUrls = listOf("https://www.tf1info.fr/direct/"),
        dailymotionProfiles = emptyList(),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(
          CANONICAL_LCI_REDGE,
          "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/lci_fr/live.livx/playlist.m3u8",
          CANONICAL_LCI_PRIMARY,
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/backup/lci.m3u8",
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1/lci.m3u8",
        ),
        referer = "https://www.tf1info.fr/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_GULLI,
        pageUrls = listOf("https://replay.gulli.fr/"),
        dailymotionProfiles = emptyList(),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(
          CANONICAL_GULLI_REDGE,
          "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/gulli_fr/live.livx/playlist.m3u8",
          CANONICAL_GULLI_PRIMARY,
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/m6/gulli.m3u8",
        ),
        referer = "https://www.gulli.fr/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_6TER,
        pageUrls = listOf("https://www.m6.fr/6ter/direct"),
        dailymotionProfiles = emptyList(),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(
          CANONICAL_6TER_REDGE,
          "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/6ter_fr/live.livx/playlist.m3u8",
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/m6plus/6ter.m3u8",
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/m6/6ter.m3u8",
        ),
        referer = "https://www.m6.fr/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_RMC_STORY,
        pageUrls = listOf("https://www.rmcbfmplay.com/"),
        dailymotionProfiles = emptyList(),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(
          CANONICAL_RMC_STORY_PRIMARY,
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/bfmrmc/rmcstory.m3u8",
        ),
        referer = "https://www.rmcbfmplay.com/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_RMC_DECOUVERTE,
        pageUrls = listOf("https://www.rmcbfmplay.com/"),
        dailymotionProfiles = emptyList(),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(
          CANONICAL_RMC_DECOUVERTE_PRIMARY,
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/bfmrmc/rmcdecouverte.m3u8",
        ),
        referer = "https://www.rmcbfmplay.com/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_CSTAR,
        pageUrls = listOf("https://www.dailymotion.com/cstar"),
        dailymotionProfiles = listOf("cstar"),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(CANONICAL_CSTAR_PRIMARY),
        referer = "https://www.dailymotion.com/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(
        key = KEY_INFOSPORT,
        pageUrls = listOf(
          "https://www.canalplus.com/chaines/infosportplus",
          "https://www.dailymotion.com/infosportplus",
          "https://www.dailymotion.com/CANALPLUS",
        ),
        dailymotionProfiles = listOf("infosportplus", "CANALPLUS", "CanalPlusSport"),
        dailymotionIds = emptyList(),
        staticCandidates = listOf(
          CANONICAL_INFOSPORT_CLAIR,
          "https://hls-m010.live-lv3.canalplus-cdn.net/live/disk/infosportplus-clair-hd/hls-v3-hd-clair/infosportplus-clair-hd.m3u8",
          "https://hls-m010.live-lv3.canalplus-cdn.net/live/disk/infosportplus-hd/ios-v3-hd-clair/infosportplus-hd.m3u8",
          CANONICAL_INFOSPORT_REDGE,
          "https://n-5-2.eu.cdn-redge.media/livehls/oeu/mt/live/infosport/live.livx/playlist.m3u8",
          "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/infosport_fr/live.livx/playlist.m3u8",
          "https://n-5-2.eu.cdn-redge.media/livehls/oeu/mt/live/infosport_fr/live.livx/playlist.m3u8",
          CANONICAL_INFOSPORT_PARATV,
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/canalplus/infosportplus.m3u8",
          "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/canalplus/infosport.m3u8",
        ),
        referer = "https://www.canalplus.com/",
        isFastStaticCdn = false,
      ),
      ChannelSpec(KEY_CANALPLUS, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_CINEMA, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_CINEMA)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_SERIES, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_SERIES)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_FAMILY, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_FAMILY)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_DOCS, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_DOCS)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_BOXOFFICE, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_BOXOFFICE)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_GRAND_ECRAN, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_GRAND_ECRAN)), "https://vavoo.to/", false),
      ChannelSpec(KEY_OCS, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_OCS)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_LIVE1, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_LIVE1)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_LIVE2, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_LIVE2)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_LIVE3, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_LIVE3)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_LIVE4, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_LIVE4)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_LIVE5, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_LIVE5)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_LIVE6, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_LIVE6)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_LIVE7, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_LIVE7)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_LIVE8, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_LIVE8)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_LIVE9, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_LIVE9)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_LIVE10, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_LIVE10)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_LIVE11, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_LIVE11)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_LIVE12, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_LIVE12)), "https://vavoo.to/", false),
      ChannelSpec(KEY_TF1_SERIES_FILMS, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_TF1_SERIES_FILMS)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CHERIE25, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CHERIE25)), "https://vavoo.to/", false),
      ChannelSpec(KEY_RTL9, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_RTL9)), "https://vavoo.to/", false),
      ChannelSpec(KEY_PARIS_PREMIERE, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_PARIS_PREMIERE)), "https://vavoo.to/", false),
      ChannelSpec(KEY_TEVA, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_TEVA)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_SPORT, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_SPORT)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_FOOT, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_FOOT)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANALPLUS_SPORT360, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANALPLUS_SPORT360)), "https://vavoo.to/", false),
      ChannelSpec(KEY_EUROSPORT1, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_EUROSPORT1)), "https://vavoo.to/", false),
      ChannelSpec(KEY_EUROSPORT2, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_EUROSPORT2)), "https://vavoo.to/", false),
      ChannelSpec(KEY_BEIN_SPORTS1, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_BEIN_SPORTS1)), "https://vavoo.to/", false),
      ChannelSpec(KEY_BEIN_SPORTS2, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_BEIN_SPORTS2)), "https://vavoo.to/", false),
      ChannelSpec(KEY_BEIN_SPORTS3, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_BEIN_SPORTS3)), "https://vavoo.to/", false),
      ChannelSpec(KEY_RMC_SPORT1, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_RMC_SPORT1)), "https://vavoo.to/", false),
      ChannelSpec(KEY_RMC_SPORT2, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_RMC_SPORT2)), "https://vavoo.to/", false),
      ChannelSpec(KEY_AUTOMOTO, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_AUTOMOTO)), "https://vavoo.to/", false),
      ChannelSpec(KEY_EQUIDIA, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_EQUIDIA)), "https://vavoo.to/", false),
      ChannelSpec(KEY_DISNEY_CHANNEL, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_DISNEY_CHANNEL)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CARTOON_NETWORK, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CARTOON_NETWORK)), "https://vavoo.to/", false),
      ChannelSpec(KEY_BOOMERANG, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_BOOMERANG)), "https://vavoo.to/", false),
      ChannelSpec(KEY_NICKELODEON, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_NICKELODEON)), "https://vavoo.to/", false),
      ChannelSpec(KEY_TIJI, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_TIJI)), "https://vavoo.to/", false),
      ChannelSpec(KEY_CANAL_J, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_CANAL_J)), "https://vavoo.to/", false),
      ChannelSpec(KEY_TELETOON_PLUS, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_TELETOON_PLUS)), "https://vavoo.to/", false),
      ChannelSpec(KEY_PIWI_PLUS, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_PIWI_PLUS)), "https://vavoo.to/", false),
      ChannelSpec(KEY_MANGAS, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_MANGAS)), "https://vavoo.to/", false),
      ChannelSpec(KEY_M6_MUSIC, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_M6_MUSIC)), "https://vavoo.to/", false),
      ChannelSpec(KEY_MCM, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_MCM)), "https://vavoo.to/", false),
      ChannelSpec(KEY_NRJ_HITS, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_NRJ_HITS)), "https://vavoo.to/", false),
      ChannelSpec(KEY_RFM_TV, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_RFM_TV)), "https://vavoo.to/", false),
      ChannelSpec(KEY_TRACE_URBAN, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_TRACE_URBAN)), "https://vavoo.to/", false),
      ChannelSpec(KEY_MTV_HITS, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_MTV_HITS)), "https://vavoo.to/", false),
      ChannelSpec(KEY_MEZZO, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_MEZZO)), "https://vavoo.to/", false),
      ChannelSpec(KEY_MELODY, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_MELODY)), "https://vavoo.to/", false),
      ChannelSpec(KEY_PLANETE_PLUS, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_PLANETE_PLUS)), "https://vavoo.to/", false),
      ChannelSpec(KEY_PLANETE_CRIME, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_PLANETE_CRIME)), "https://vavoo.to/", false),
      ChannelSpec(KEY_PLANETE_AVENTURE, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_PLANETE_AVENTURE)), "https://vavoo.to/", false),
      ChannelSpec(KEY_NAT_GEO, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_NAT_GEO)), "https://vavoo.to/", false),
      ChannelSpec(KEY_NAT_GEO_WILD, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_NAT_GEO_WILD)), "https://vavoo.to/", false),
      ChannelSpec(KEY_DISCOVERY, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_DISCOVERY)), "https://vavoo.to/", false),
      ChannelSpec(KEY_DISCOVERY_SCIENCE, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_DISCOVERY_SCIENCE)), "https://vavoo.to/", false),
      ChannelSpec(KEY_USHUAIA_TV, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_USHUAIA_TV)), "https://vavoo.to/", false),
      ChannelSpec(KEY_HISTOIRE_TV, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_HISTOIRE_TV)), "https://vavoo.to/", false),
      ChannelSpec(KEY_TOUTE_LHISTOIRE, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_TOUTE_LHISTOIRE)), "https://vavoo.to/", false),
      ChannelSpec(KEY_SEASONS, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_SEASONS)), "https://vavoo.to/", false),
      ChannelSpec(KEY_ANIMAUX, emptyList(), emptyList(), emptyList(), listOf(VavooStreamResolver.vavooUriFor(KEY_ANIMAUX)), "https://vavoo.to/", false),
    ).associateBy { it.key }

  private data class CachedEntry(
    val result: ResolvedFranceTntStream,
    val timestampMs: Long,
  )

  private val resolvedCache = ConcurrentHashMap<String, CachedEntry>()
  private val rememberedWorkingUrls = ConcurrentHashMap<String, String>()

  @Volatile var onRememberedUrlsChanged: ((Map<String, String>) -> Unit)? = null

  @Volatile private var cachedParaTvM3u: Map<String, List<String>> = emptyMap()
  @Volatile private var cachedOtherM3u: Map<String, List<String>> = emptyMap()
  @Volatile private var cachedFrM3uAtMs: Long = 0L

  private val RAW_IP_HOST_REGEX = Regex("""^\d{1,3}(?:\.\d{1,3}){3}$""")
  private val M3U8_REGEX =
    Regex("""https?://[^\s"'<>\\]+\.m3u8(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)
  private val PROTOCOL_REL_M3U8_REGEX =
    Regex("""//[^\s"'<>\\]+\.m3u8(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)
  private val DAILYMOTION_ID_REGEX =
    Regex(
      """(?:dailymotion\.com/(?:embed/)?video/|geo\.dailymotion\.com/player[^"']*[?&]video=|dailymotion[_-]?id["'\s:=]+|data-video=["']|["']videoId["']\s*:\s*["']|dmPlayer[^"']{0,40}video["'\s:=]+)([a-z0-9]{5,12})""",
      RegexOption.IGNORE_CASE,
    )
  private val JSON_URL_VALUE_REGEX =
    Regex(""""url"\s*:\s*"([^"]+\.m3u8[^"]*)"""", RegexOption.IGNORE_CASE)
  private val JSON_ID_VALUE_REGEX =
    Regex(""""id"\s*:\s*"([a-z0-9]{5,12})"""", RegexOption.IGNORE_CASE)
  private val ATTR_REGEX = Regex("""([\w-]+)="([^"]*)"""")

  fun canonicalKeyFor(channel: Channel): String? {
    val id = channel.id.trim().lowercase(Locale.US)
    val epg = channel.epgId.trim().lowercase(Locale.US)
    val url = channel.streamUrl.trim().lowercase(Locale.US)
    val nameEn = channel.nameEn.trim().lowercase(Locale.US)
    val nameAr = channel.nameAr.trim()

    if (id in SPECS) return id
    VavooStreamResolver.extractKeyFromVavooUri(channel.streamUrl)?.takeIf { it in SPECS }?.let { return it }

    return when {
      (epg.startsWith("france24") || id.contains("france24") || nameEn.contains("france 24")) &&
        (id.startsWith("fr_") || epg.contains("french") || url.contains("f24_fr") || nameEn.contains("français") || nameEn.contains("french") || nameAr.contains("فرنسية")) ->
        KEY_FRANCE24_FR
      url.contains("f24_fr") -> KEY_FRANCE24_FR
      id.contains("canalplus_sport360") || epg.startsWith("canalplussport360") || nameEn.contains("canal+ sport 360") ->
        KEY_CANALPLUS_SPORT360
      id.contains("canalplus_sport") || epg.startsWith("canalplussport.") || nameEn == "canal+ sport" ->
        KEY_CANALPLUS_SPORT
      id.contains("canalplus_foot") || epg.startsWith("canalplusfoot") || nameEn.contains("canal+ foot") ->
        KEY_CANALPLUS_FOOT
      id.contains("canalplus_live12") || epg.startsWith("canalpluslive12") || nameEn == "canal+ live 12" -> KEY_CANALPLUS_LIVE12
      id.contains("canalplus_live11") || epg.startsWith("canalpluslive11") || nameEn == "canal+ live 11" -> KEY_CANALPLUS_LIVE11
      id.contains("canalplus_live10") || epg.startsWith("canalpluslive10") || nameEn == "canal+ live 10" -> KEY_CANALPLUS_LIVE10
      id.contains("canalplus_live9") || epg.startsWith("canalpluslive9") || nameEn == "canal+ live 9" -> KEY_CANALPLUS_LIVE9
      id.contains("canalplus_live8") || epg.startsWith("canalpluslive8") || nameEn == "canal+ live 8" -> KEY_CANALPLUS_LIVE8
      id.contains("canalplus_live7") || epg.startsWith("canalpluslive7") || nameEn == "canal+ live 7" -> KEY_CANALPLUS_LIVE7
      id.contains("canalplus_live6") || epg.startsWith("canalpluslive6") || nameEn == "canal+ live 6" -> KEY_CANALPLUS_LIVE6
      id.contains("canalplus_live5") || epg.startsWith("canalpluslive5") || nameEn == "canal+ live 5" -> KEY_CANALPLUS_LIVE5
      id.contains("canalplus_live4") || epg.startsWith("canalpluslive4") || nameEn == "canal+ live 4" -> KEY_CANALPLUS_LIVE4
      id.contains("canalplus_live3") || epg.startsWith("canalpluslive3") || nameEn == "canal+ live 3" -> KEY_CANALPLUS_LIVE3
      id.contains("canalplus_live1") || epg.startsWith("canalpluslive1") || nameEn == "canal+ live 1" ->
        KEY_CANALPLUS_LIVE1
      id.contains("canalplus_live2") || epg.startsWith("canalpluslive2") || nameEn == "canal+ live 2" ->
        KEY_CANALPLUS_LIVE2
      id.contains("canalplus_cinema") || epg.startsWith("canalpluscinema") || nameEn.contains("canal+ cinéma") || nameEn.contains("canal+ cinema") ->
        KEY_CANALPLUS_CINEMA
      id.contains("canalplus_series") || epg.startsWith("canalplusseries") || nameEn.contains("canal+ séries") || nameEn.contains("canal+ series") ->
        KEY_CANALPLUS_SERIES
      id.contains("canalplus_family") || epg.startsWith("canalpluskids") || nameEn.contains("canal+ family") || nameEn.contains("canal+ kids") ->
        KEY_CANALPLUS_FAMILY
      id.contains("canalplus_docs") || epg.startsWith("canalplusdocs") || nameEn.contains("canal+ docs") ->
        KEY_CANALPLUS_DOCS
      id.contains("canalplus_boxoffice") || epg.startsWith("canalplusboxoffice") || nameEn.contains("canal+ box office") ->
        KEY_CANALPLUS_BOXOFFICE
      id.contains("canalplus_grand_ecran") || epg.startsWith("canalplusgrandecran") || nameEn.contains("canal+ grand écran") || nameEn.contains("canal+ grand ecran") ->
        KEY_CANALPLUS_GRAND_ECRAN
      id == "fr_canalplus" || epg == "canalplus.fr" || nameEn == "canal+" ->
        KEY_CANALPLUS
      id == "fr_ocs" || epg == "ocs.fr" || nameEn == "ocs" ->
        KEY_OCS
      id.contains("tf1_series") || epg.startsWith("tf1seriesfilms") || nameEn.contains("tf1 séries films") || nameEn.contains("tf1 series films") ->
        KEY_TF1_SERIES_FILMS
      id.contains("cherie25") || epg.startsWith("cherie25") || nameEn.contains("chérie 25") || nameEn.contains("cherie 25") ->
        KEY_CHERIE25
      id.contains("rtl9") || epg.startsWith("rtl9") || nameEn == "rtl9" ->
        KEY_RTL9
      id.contains("paris_premiere") || epg.startsWith("parispremiere") || nameEn.contains("paris première") || nameEn.contains("paris premiere") ->
        KEY_PARIS_PREMIERE
      id == "fr_teva" || epg.startsWith("teva.") || nameEn == "téva" || nameEn == "teva" ->
        KEY_TEVA
      id.contains("arte") || epg.startsWith("arte.") || url.contains("artelive_fr") || nameEn == "arte" || nameEn.startsWith("arte ") ->
        KEY_ARTE_FR
      id.contains("tv5monde_info") || url.contains("channel(info)") -> KEY_TV5_INFO
      id.contains("tv5") || epg.contains("tv5monde") || url.contains("tv5_monde") || url.contains("tv5monde") || nameEn.contains("tv5monde") ->
        KEY_TV5_INFO.takeIf { nameEn.contains("info") } ?: KEY_TV5_FBS
      id.contains("franceinfo") || epg.contains("franceinfo") || url.contains("x4rdeu6") || url.contains("frinfo") || nameEn.contains("franceinfo") ->
        KEY_FRANCEINFO
      id.contains("bfmbusiness") || epg.contains("bfmbusiness") || url.contains("bfm_business") || nameEn.contains("bfm business") ->
        KEY_BFM_BUSINESS
      id.contains("bfmtv") || epg.startsWith("bfmtv.") || url.contains("bfm_tv") || nameEn == "bfmtv" ->
        KEY_BFMTV
      id.contains("cnews") || epg.startsWith("cnews.") || url.contains("cnews") || nameEn == "cnews" ->
        KEY_CNEWS
      id.contains("lequipe") || epg.contains("lequipe") || url.contains("lequipe") || url.contains("x2lefik") || nameEn.contains("l'équipe") || nameEn.contains("lequipe") ->
        KEY_LEQUIPE
      id == "fr_france2" || id == "france2" || id.startsWith("france2_") || epg.startsWith("france2.") || url.contains("france2.m3u8") || nameEn == "france 2" ->
        KEY_FRANCE2
      id == "fr_france3" || id == "france3" || id.startsWith("france3_") || epg.startsWith("france3.") || url.contains("france3.m3u8") || nameEn == "france 3" ->
        KEY_FRANCE3
      id == "fr_france4" || id == "france4" || id.startsWith("france4_") || epg.startsWith("france4.") || url.contains("france4.m3u8") || nameEn == "france 4" ->
        KEY_FRANCE4
      id == "fr_france5" || id == "france5" || id.startsWith("france5_") || epg.startsWith("france5.") || url.contains("france5.m3u8") || nameEn == "france 5" ->
        KEY_FRANCE5
      id == "fr_tf1" || id == "tf1" || id.startsWith("tf1_") || epg.startsWith("tf1.") || url.endsWith("/tf1.m3u8") || nameEn == "tf1" ->
        KEY_TF1
      id == "fr_m6" || id == "m6" || id.startsWith("m6_") || epg.startsWith("m6.") || url.endsWith("/m6.m3u8") || nameEn == "m6" ->
        KEY_M6
      id == "fr_w9" || id == "w9" || id.startsWith("w9_") || epg.startsWith("w9.") || url.endsWith("/w9.m3u8") || nameEn == "w9" ->
        KEY_W9
      id == "fr_tmc" || id == "tmc" || id.startsWith("tmc_") || epg.startsWith("tmc.") || url.endsWith("/tmc.m3u8") || nameEn == "tmc" ->
        KEY_TMC
      id == "fr_tfx" || id == "tfx" || id.startsWith("tfx_") || epg.startsWith("tfx.") || url.endsWith("/tfx.m3u8") || nameEn == "tfx" ->
        KEY_TFX
      id == "fr_lci" || id == "lci" || id.startsWith("lci_") || epg.startsWith("lci.") || url.endsWith("/lci.m3u8") || nameEn == "lci" ->
        KEY_LCI
      id == "fr_gulli" || id == "gulli" || id.startsWith("gulli_") || epg.startsWith("gulli.") || url.contains("gulli.m3u8") || nameEn == "gulli" ->
        KEY_GULLI
      id == "fr_6ter" || id == "6ter" || id.startsWith("6ter_") || epg.startsWith("6ter.") || url.contains("6ter.m3u8") || nameEn == "6ter" ->
        KEY_6TER
      id.contains("rmcstory") || epg.startsWith("rmcstory") || url.contains("rmcstory") || nameEn.contains("rmc story") ->
        KEY_RMC_STORY
      id.contains("rmcdecouverte") || epg.startsWith("rmcdecouverte") || url.contains("rmcdecouverte") || nameEn.contains("rmc découverte") || nameEn.contains("rmc decouverte") ->
        KEY_RMC_DECOUVERTE
      id.contains("cstar") || epg.startsWith("cstar.") || url.contains("cstar") || nameEn == "cstar" ->
        KEY_CSTAR
      id.contains("infosport") || epg.contains("infosport") || url.contains("infosport") || nameEn.contains("infosport") ->
        KEY_INFOSPORT
      id.contains("euronews") || epg.contains("euronews") || url.contains("euronews") || nameEn.contains("euronews") ->
        KEY_EURONEWS_FR
      else -> null
    }
  }

  fun needsDynamicResolution(channel: Channel): Boolean = canonicalKeyFor(channel) != null

  internal fun proxyScopeFor(prefs: NetworkPreferences = NetworkRuntimeConfig.get()): String =
    if (prefs.hasAnyActiveProxy) "proxy" else "direct"

  private fun scopedKey(
    key: String,
    prefs: NetworkPreferences = NetworkRuntimeConfig.get(),
  ): String = "${proxyScopeFor(prefs)}:$key"

  fun syncRememberedUrlsFromStore(persisted: Map<String, String>) {
    rememberedWorkingUrls.clear()
    persisted.forEach { (k, v) ->
      if (k.isNotBlank() && (isDirectHlsUrl(v) || VavooStreamResolver.isVavooUri(v))) {
        rememberedWorkingUrls[k] = v
      }
    }
  }

  fun exportRememberedUrls(): Map<String, String> = HashMap(rememberedWorkingUrls)

  internal fun getRememberedUrl(
    key: String,
    prefs: NetworkPreferences = NetworkRuntimeConfig.get(),
  ): String? {
    val candidate = rememberedWorkingUrls[scopedKey(key, prefs)] ?: return null
    return candidate.takeIf { isAllowedCandidateForKey(key, it) }
  }

  internal fun rememberWorkingUrl(
    key: String,
    url: String,
    prefs: NetworkPreferences = NetworkRuntimeConfig.get(),
  ) {
    if (!prefs.rememberWorkingFranceStreams) return
    val rawClean = url.trim()
    val normalized =
      if (VavooStreamResolver.isVavooHttpStreamUrl(rawClean)) {
        VavooStreamResolver.vavooUriFor(key)
      } else {
        rawClean
      }
    if (!isAllowedCandidateForKey(key, normalized)) return
    val sKey = scopedKey(key, prefs)
    val previous = rememberedWorkingUrls[sKey]
    if (previous != normalized) {
      rememberedWorkingUrls[sKey] = normalized
      onRememberedUrlsChanged?.invoke(exportRememberedUrls())
    }
  }

  fun invalidateRememberedUrl(
    channel: Channel,
    failedUrl: String? = null,
    prefs: NetworkPreferences = NetworkRuntimeConfig.get(),
  ) {
    val key = canonicalKeyFor(channel) ?: return
    VavooStreamResolver.invalidateResolvedCache(key)
    val sKey = scopedKey(key, prefs)
    resolvedCache.remove(sKey)
    val currentRemembered = rememberedWorkingUrls[sKey]
    if (currentRemembered != null &&
      (failedUrl.isNullOrBlank() ||
        currentRemembered.equals(failedUrl.trim(), ignoreCase = true) ||
        (VavooStreamResolver.isVavooUri(currentRemembered) && VavooStreamResolver.isVavooHttpStreamUrl(failedUrl)))
    ) {
      rememberedWorkingUrls.remove(sKey)
      onRememberedUrlsChanged?.invoke(exportRememberedUrls())
    }
  }

  fun clearRememberedUrls() {
    rememberedWorkingUrls.clear()
    resolvedCache.clear()
    VavooStreamResolver.clearAllCache()
    onRememberedUrlsChanged?.invoke(emptyMap())
  }

  fun clearCacheFor(channel: Channel) {
    val key = canonicalKeyFor(channel) ?: return
    resolvedCache.remove("direct:$key")
    resolvedCache.remove("proxy:$key")
    VavooStreamResolver.invalidateResolvedCache(key)
  }

  fun clearAllCache() {
    resolvedCache.clear()
    cachedParaTvM3u = emptyMap()
    cachedOtherM3u = emptyMap()
    cachedFrM3uAtMs = 0L
    VavooStreamResolver.clearAllCache()
  }

  internal fun isPlayableStreamUrl(url: String): Boolean {
    if (VavooStreamResolver.isVavooUri(url)) return true
    val lower = url.trim().lowercase(Locale.US)
    if (!lower.startsWith("https://") && !lower.startsWith("http://")) return false
    if (isRawIpUrl(lower)) return false
    if (lower.endsWith(".html") || lower.endsWith(".htm") || lower.endsWith("/direct") || lower.endsWith("/direct/")) {
      return false
    }
    return lower.contains(".m3u8") ||
      lower.contains(".mpd") ||
      lower.contains("m3u8") ||
      lower.contains("/hls/") ||
      lower.contains("/shls/") ||
      lower.contains("playlist") ||
      lower.contains("manifest") ||
      VavooStreamResolver.isVavooHttpStreamUrl(lower)
  }

  private fun isRawIpUrl(url: String): Boolean {
    val host =
      runCatching { URI(url).host.orEmpty() }
        .getOrDefault("")
        .ifBlank { url.substringAfter("://", "").substringBefore("/").substringBefore(":") }
    return RAW_IP_HOST_REGEX.matches(host)
  }

  private fun isDirectHlsUrl(url: String): Boolean {
    val lower = url.lowercase(Locale.US)
    if (!lower.startsWith("https://") && !lower.startsWith("http://")) return false
    if (isRawIpUrl(lower)) return false
    if (lower.contains(".mp3") || lower.contains(".aac") || lower.contains("radiofrance")) return false
    return lower.contains(".m3u8")
  }

  internal fun isVavooUrl(url: String): Boolean =
    VavooStreamResolver.isVavooUri(url) || VavooStreamResolver.isVavooHttpStreamUrl(url)

  private fun isDirectCandidateUrl(url: String): Boolean =
    isDirectHlsUrl(url) || isVavooUrl(url)

  private fun isAllowedCandidateForKey(key: String, url: String): Boolean {
    if (!isDirectCandidateUrl(url)) return false
    val lower = url.lowercase(Locale.US)
    if (key == KEY_FRANCE24_FR && (lower.contains("f24_ar") || lower.contains("/2037222/"))) {
      return false
    }
    return true
  }

  private fun unescapeText(raw: String): String =
    raw
      .replace("\\/", "/")
      .replace("\\u002F", "/", ignoreCase = true)
      .replace("\\u0026", "&", ignoreCase = true)
      .replace("\\u003A", ":", ignoreCase = true)
      .replace("&amp;", "&", ignoreCase = true)

  private fun cleanUrl(raw: String): String = raw.trim().trimEnd(',', ';', '\'', '"', ')')

  data class PageHints(
    val directM3u8s: List<String>,
    val dailymotionIds: List<String>,
  )

  internal fun extractPageHints(html: String): PageHints {
    if (html.isBlank()) return PageHints(emptyList(), emptyList())
    val unescaped = unescapeText(html)
    val direct = LinkedHashSet<String>()
    M3U8_REGEX.findAll(unescaped).forEach { m ->
      val url = cleanUrl(m.value)
      if (isDirectHlsUrl(url)) direct.add(url)
    }
    PROTOCOL_REL_M3U8_REGEX.findAll(unescaped).forEach { m ->
      val url = cleanUrl("https:${m.value}")
      if (isDirectHlsUrl(url)) direct.add(url)
    }
    val dmIds =
      DAILYMOTION_ID_REGEX.findAll(unescaped)
        .map { it.groupValues[1].trim() }
        .filter { it.length in 5..12 && it.startsWith("x", ignoreCase = true) }
        .distinct()
        .take(3)
        .toList()
    return PageHints(directM3u8s = direct.toList(), dailymotionIds = dmIds)
  }

  internal fun extractArteLiveHlsFromConfigJson(jsonString: String): List<String> {
    if (jsonString.isBlank()) return emptyList()
    val parsedViaOrgJson =
      runCatching {
        val root = JSONObject(jsonString)
        val attrs = root.optJSONObject("data")?.optJSONObject("attributes") ?: return@runCatching emptyList()
        val streams = attrs.optJSONArray("streams") ?: return@runCatching emptyList()
        val nonGeoBlocked = LinkedHashSet<String>()
        val otherHls = LinkedHashSet<String>()
        for (i in 0 until streams.length()) {
          val stream = streams.optJSONObject(i) ?: continue
          val url = unescapeText(stream.optString("url", "")).trim()
          val protocol = stream.optString("protocol", "").lowercase(Locale.US)
          if (!isDirectHlsUrl(url) && !protocol.contains("hls")) continue
          if (!url.startsWith("http")) continue
          val geoblocking = stream.opt("geoblocking")
          val isGeoBlocked =
            geoblocking != null &&
              geoblocking != JSONObject.NULL &&
              geoblocking.toString() != "{}"
          if (!isGeoBlocked) {
            nonGeoBlocked.add(url)
          } else {
            otherHls.add(url)
          }
        }
        (nonGeoBlocked + otherHls).toList()
      }
    if (parsedViaOrgJson.isSuccess && parsedViaOrgJson.getOrDefault(emptyList()).isNotEmpty()) {
      return parsedViaOrgJson.getOrDefault(emptyList())
    }

    val results = LinkedHashSet<String>()
    val unescaped = unescapeText(jsonString)
    JSON_URL_VALUE_REGEX.findAll(unescaped).forEach { match ->
      val url = cleanUrl(match.groupValues[1])
      if (isDirectHlsUrl(url)) results.add(url)
    }
    return results.toList()
  }

  internal fun extractDailymotionLiveIdsFromJson(jsonString: String): List<String> {
    if (jsonString.isBlank()) return emptyList()
    val parsedViaOrgJson =
      runCatching {
        val root = JSONObject(jsonString)
        val list = root.optJSONArray("list") ?: return@runCatching emptyList()
        buildList {
          for (i in 0 until list.length()) {
            val id = list.optJSONObject(i)?.optString("id", "").orEmpty().trim()
            if (id.length in 5..12 && id.startsWith("x", ignoreCase = true)) add(id)
          }
        }.distinct()
      }
    if (parsedViaOrgJson.isSuccess && parsedViaOrgJson.getOrDefault(emptyList()).isNotEmpty()) {
      return parsedViaOrgJson.getOrDefault(emptyList())
    }
    return JSON_ID_VALUE_REGEX.findAll(jsonString)
      .map { it.groupValues[1].trim() }
      .filter { it.length in 5..12 && it.startsWith("x", ignoreCase = true) }
      .distinct()
      .toList()
  }

  internal fun parseFranceUpdatesFromM3u(m3uContent: String): Map<String, List<String>> {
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

        line.startsWith("https://", ignoreCase = true) || line.startsWith("http://", ignoreCase = true) -> {
          val streamUrl = line.substringBefore("|").trim()
          if (isDirectHlsUrl(streamUrl)) {
            val matchedKey = matchFranceM3uKey(currentTvgId, currentName, streamUrl)
            if (matchedKey != null && isAllowedCandidateForKey(matchedKey, streamUrl)) {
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

  private fun matchFranceM3uKey(tvgId: String, name: String, streamUrl: String): String? {
    val normId = tvgId.trim().lowercase(Locale.US)
    val normName =
      name.lowercase(Locale.US)
        .replace(Regex("""\([^)]*\)"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
    val normUrl = streamUrl.lowercase(Locale.US)

    return when {
      normUrl.contains("f24_ar") || normUrl.contains("/2037222/") -> null
      normId.startsWith("france24french") || normUrl.contains("f24_fr") || normName == "france 24 french" || normName == "france 24 français" ->
        KEY_FRANCE24_FR
      normId.startsWith("arte.fr") || normUrl.contains("artelive_fr") || normName == "arte" || normName == "arte français" ->
        KEY_ARTE_FR
      normId.startsWith("tv5mondeinfo") || normUrl.contains("channel(info)") || normName.contains("tv5monde info") ->
        KEY_TV5_INFO
      normId.startsWith("tv5mondefbs") || normId.startsWith("tv5mondeeurope") || normUrl.contains("tv5_monde") || normName.contains("tv5monde") ->
        KEY_TV5_FBS
      normId.startsWith("franceinfo") || normName == "franceinfo" || normName.startsWith("franceinfo:") || normName == "france info" ->
        KEY_FRANCEINFO
      normId.startsWith("bfmbusiness") || normUrl.contains("bfm_business") || normName.contains("bfm business") ->
        KEY_BFM_BUSINESS
      normId.startsWith("bfmtv") || normUrl.contains("bfm_tv") || normName == "bfmtv" || normName == "bfm tv" ->
        KEY_BFMTV
      normId.startsWith("cnews") || normName == "cnews" || normName == "c news" ->
        KEY_CNEWS
      normId.startsWith("lequipe") || normUrl.contains("lequipe") || normName == "l'équipe" || normName == "la chaine l'equipe" || normName == "la chaîne l'équipe" || normName == "lequipe" ->
        KEY_LEQUIPE
      normId.startsWith("france2.") || normName == "france 2" ->
        KEY_FRANCE2
      normId.startsWith("france3.") || normName == "france 3" ->
        KEY_FRANCE3
      normId.startsWith("france4.") || normName == "france 4" ->
        KEY_FRANCE4
      normId.startsWith("france5.") || normName == "france 5" ->
        KEY_FRANCE5
      normId.startsWith("tf1.") || normName == "tf1" ->
        KEY_TF1
      normId.startsWith("m6.") || normName == "m6" ->
        KEY_M6
      normId.startsWith("w9.") || normName == "w9" ->
        KEY_W9
      normId.startsWith("tmc.") || normName == "tmc" ->
        KEY_TMC
      normId.startsWith("tfx.") || normName == "tfx" ->
        KEY_TFX
      normId.startsWith("lci.") || normName == "lci" ->
        KEY_LCI
      normId.startsWith("gulli.") || normName == "gulli" ->
        KEY_GULLI
      normId.startsWith("6ter.") || normName == "6ter" ->
        KEY_6TER
      normId.startsWith("rmcstory") || normName == "rmc story" ->
        KEY_RMC_STORY
      normId.startsWith("rmcdecouverte") || normName == "rmc découverte" || normName == "rmc decouverte" ->
        KEY_RMC_DECOUVERTE
      normId.startsWith("cstar.") || normName == "cstar" ->
        KEY_CSTAR
      normId.startsWith("infosport") || normUrl.contains("infosport") || normName.contains("infosport") ->
        KEY_INFOSPORT
      normId.startsWith("canalplussport360") || normName.contains("canal+ sport 360") ->
        KEY_CANALPLUS_SPORT360
      normId.startsWith("canalplussport") || normName == "canal+ sport" ->
        KEY_CANALPLUS_SPORT
      normId.startsWith("canalplusfoot") || normName.contains("canal+ foot") ->
        KEY_CANALPLUS_FOOT
      normId.startsWith("canalpluscinema") || normName.contains("canal+ cinéma") || normName.contains("canal+ cinema") ->
        KEY_CANALPLUS_CINEMA
      normId.startsWith("canalplusseries") || normName.contains("canal+ séries") || normName.contains("canal+ series") ->
        KEY_CANALPLUS_SERIES
      normId.startsWith("canalpluskids") || normName.contains("canal+ family") || normName.contains("canal+ kids") ->
        KEY_CANALPLUS_FAMILY
      normId.startsWith("canalplusdocs") || normName.contains("canal+ docs") ->
        KEY_CANALPLUS_DOCS
      normId.startsWith("canalplusboxoffice") || normName.contains("canal+ box office") ->
        KEY_CANALPLUS_BOXOFFICE
      normId.startsWith("canalplusgrandecran") || normName.contains("canal+ grand écran") ->
        KEY_CANALPLUS_GRAND_ECRAN
      normId.startsWith("canalpluslive1") || normName == "canal+ live 1" ->
        KEY_CANALPLUS_LIVE1
      normId.startsWith("canalpluslive2") || normName == "canal+ live 2" ->
        KEY_CANALPLUS_LIVE2
      normId.startsWith("canalplus.") || normName == "canal+" ->
        KEY_CANALPLUS
      normId.startsWith("ocs.") || normName == "ocs" ->
        KEY_OCS
      normId.startsWith("tf1seriesfilms") || normName.contains("tf1 séries films") ->
        KEY_TF1_SERIES_FILMS
      normId.startsWith("cherie25") || normName.contains("chérie 25") || normName.contains("cherie 25") ->
        KEY_CHERIE25
      normId.startsWith("rtl9") || normName == "rtl9" ->
        KEY_RTL9
      normId.startsWith("parispremiere") || normName.contains("paris première") ->
        KEY_PARIS_PREMIERE
      normId.startsWith("teva.") || normName == "téva" || normName == "teva" ->
        KEY_TEVA
      (normId.startsWith("euronews") && normId.contains("fr")) || normUrl.contains("euronews-fr") || normUrl.contains("fr_stream.m3u8") || normName == "euronews french" || normName == "euronews français" ->
        KEY_EURONEWS_FR
      else -> null
    }
  }

  private fun isParaTvUrl(url: String): Boolean =
    url.contains("Paradise-91/ParaTV", ignoreCase = true)

  internal fun isRedgeUrl(url: String): Boolean =
    url.contains("cdn-redge.media", ignoreCase = true)

  internal fun matchesChannelOverrideTier(url: String, overrideMode: ChannelSourceOverride): Boolean =
    when (overrideMode) {
      ChannelSourceOverride.OFF,
      ChannelSourceOverride.AUTO -> true
      ChannelSourceOverride.PARATV -> isParaTvUrl(url)
      ChannelSourceOverride.REDGE -> isRedgeUrl(url)
      ChannelSourceOverride.OFFICIAL -> !isParaTvUrl(url) && !isRedgeUrl(url) && !isVavooUrl(url)
      ChannelSourceOverride.VAVOO -> isVavooUrl(url)
    }

  internal fun isExplicitSingleSourceOverride(
    channel: Channel?,
    prefs: NetworkPreferences = NetworkRuntimeConfig.get(),
  ): Boolean {
    val key = channel?.let { canonicalKeyFor(it) } ?: return false
    return prefs.overrideForChannel(key) in setOf(
      ChannelSourceOverride.REDGE,
      ChannelSourceOverride.PARATV,
      ChannelSourceOverride.OFFICIAL,
      ChannelSourceOverride.VAVOO,
    )
  }

  internal fun isUrlAllowedByChannelOverride(
    channel: Channel?,
    url: String,
    prefs: NetworkPreferences = NetworkRuntimeConfig.get(),
  ): Boolean {
    val key = channel?.let { canonicalKeyFor(it) } ?: return true
    return matchesChannelOverrideTier(url, prefs.overrideForChannel(key))
  }

  internal fun candidatesForOverride(
    overrideMode: ChannelSourceOverride,
    priority: FranceTntSourcePriority,
    configuredUrls: List<String>,
    paraTvUrls: List<String>,
    redgeUrls: List<String>,
    officialUrls: List<String>,
    otherUrls: List<String>,
    vavooUrls: List<String> = emptyList(),
  ): List<String> {
    val raw =
      when (overrideMode) {
        ChannelSourceOverride.REDGE -> redgeUrls + configuredUrls.filter { isRedgeUrl(it) }
        ChannelSourceOverride.PARATV -> paraTvUrls + configuredUrls.filter { isParaTvUrl(it) }
        ChannelSourceOverride.OFFICIAL ->
          officialUrls + configuredUrls.filter { !isParaTvUrl(it) && !isRedgeUrl(it) && !isVavooUrl(it) }
        ChannelSourceOverride.VAVOO ->
          vavooUrls + configuredUrls.filter { isVavooUrl(it) }
        ChannelSourceOverride.AUTO ->
          orderCandidatesByPriority(
            priority = FranceTntSourcePriority.AUTO,
            configuredUrls = configuredUrls,
            paraTvUrls = paraTvUrls,
            redgeUrls = redgeUrls,
            officialUrls = officialUrls,
            otherUrls = otherUrls,
            vavooUrls = vavooUrls,
          )
        ChannelSourceOverride.OFF ->
          orderCandidatesByPriority(
            priority = priority,
            configuredUrls = configuredUrls,
            paraTvUrls = paraTvUrls,
            redgeUrls = redgeUrls,
            officialUrls = officialUrls,
            otherUrls = otherUrls,
            vavooUrls = vavooUrls,
          )
      }
    return raw.filter { isDirectCandidateUrl(it) }.distinct()
  }

  internal fun effectivePriorityForChannel(
    key: String,
    prefs: NetworkPreferences = NetworkRuntimeConfig.get(),
  ): FranceTntSourcePriority =
    when (prefs.overrideForChannel(key)) {
      ChannelSourceOverride.OFF -> prefs.franceTntSourcePriority
      ChannelSourceOverride.AUTO -> FranceTntSourcePriority.AUTO
      ChannelSourceOverride.PARATV -> FranceTntSourcePriority.PARATV_FIRST
      ChannelSourceOverride.REDGE -> FranceTntSourcePriority.REDGE_FIRST
      ChannelSourceOverride.OFFICIAL -> FranceTntSourcePriority.OFFICIAL_FIRST
      ChannelSourceOverride.VAVOO -> FranceTntSourcePriority.VAVOO_FIRST
    }

  internal fun orderCandidatesByPriority(
    priority: FranceTntSourcePriority,
    configuredUrls: List<String>,
    paraTvUrls: List<String>,
    officialUrls: List<String>,
    otherUrls: List<String>,
  ): List<String> =
    orderCandidatesByPriority(
      priority = priority,
      configuredUrls = configuredUrls,
      paraTvUrls = paraTvUrls,
      redgeUrls = emptyList(),
      officialUrls = officialUrls,
      otherUrls = otherUrls,
      vavooUrls = emptyList(),
    )

  internal fun orderCandidatesByPriority(
    priority: FranceTntSourcePriority,
    configuredUrls: List<String>,
    paraTvUrls: List<String>,
    redgeUrls: List<String>,
    officialUrls: List<String>,
    otherUrls: List<String>,
    vavooUrls: List<String> = emptyList(),
  ): List<String> {
    val nonVavooConfigured = configuredUrls.filterNot { isVavooUrl(it) }
    val vavooConfigured = configuredUrls.filter { isVavooUrl(it) }
    val ordered =
      when (priority) {
        FranceTntSourcePriority.NONE ->
          configuredUrls + redgeUrls + officialUrls + paraTvUrls + otherUrls + vavooUrls
        FranceTntSourcePriority.AUTO ->
          if (redgeUrls.isNotEmpty()) {
            redgeUrls + paraTvUrls + officialUrls + otherUrls + nonVavooConfigured + vavooUrls + vavooConfigured
          } else {
            paraTvUrls + officialUrls + otherUrls + nonVavooConfigured + vavooUrls + vavooConfigured
          }
        FranceTntSourcePriority.PARATV_FIRST ->
          paraTvUrls + nonVavooConfigured + redgeUrls + officialUrls + otherUrls + vavooUrls + vavooConfigured
        FranceTntSourcePriority.REDGE_FIRST ->
          redgeUrls + paraTvUrls + officialUrls + otherUrls + nonVavooConfigured + vavooUrls + vavooConfigured
        FranceTntSourcePriority.OFFICIAL_FIRST ->
          officialUrls + redgeUrls + paraTvUrls + otherUrls + nonVavooConfigured + vavooUrls + vavooConfigured
        FranceTntSourcePriority.VAVOO_FIRST ->
          vavooUrls + vavooConfigured + redgeUrls + paraTvUrls + officialUrls + otherUrls + nonVavooConfigured
        FranceTntSourcePriority.OTHER_FIRST ->
          otherUrls + redgeUrls + paraTvUrls + officialUrls + nonVavooConfigured + vavooUrls + vavooConfigured
      }
    return ordered.filter { isDirectCandidateUrl(it) }.distinct()
  }

  suspend fun resolveStream(
    channel: Channel,
    client: OkHttpClient,
    forceRefresh: Boolean = false,
  ): ResolvedFranceTntStream =
    withContext(Dispatchers.IO) {
      val key = canonicalKeyFor(channel)
      val configuredPrimary = channel.streamUrl.ifBlank { channel.backupStreamUrl }.trim()
      val configuredBackup = channel.backupStreamUrl.trim()

      if (key == null) {
        val safeBackup = configuredBackup.takeIf { isPlayableStreamUrl(it) }.orEmpty()
        return@withContext ResolvedFranceTntStream(configuredPrimary, safeBackup)
      }

      val prefs = NetworkRuntimeConfig.get()
      val channelOverride = prefs.overrideForChannel(key)
      val priority = effectivePriorityForChannel(key, prefs)
      val sKey = scopedKey(key, prefs)
      val spec = SPECS[key]
      val referer = spec?.referer ?: "https://www.france24.com/"
      val probeTimeoutMs = if (prefs.hasAnyActiveProxy) 4_000L else 2_600L

      val vavooCandidates = listOf(VavooStreamResolver.vavooUriFor(key))
      val configuredCandidates =
        listOf(configuredPrimary, configuredBackup).filter { isAllowedCandidateForKey(key, it) }
      val staticRedge =
        spec?.staticCandidates?.filter { isRedgeUrl(it) && isAllowedCandidateForKey(key, it) }.orEmpty()
      val staticParaTv =
        spec?.staticCandidates?.filter { isParaTvUrl(it) && isAllowedCandidateForKey(key, it) }.orEmpty()
      val staticOfficial =
        spec?.staticCandidates?.filter {
          !isParaTvUrl(it) && !isRedgeUrl(it) && !isVavooUrl(it) && isAllowedCandidateForKey(key, it)
        }.orEmpty()

      if (!forceRefresh) {
        val cached = resolvedCache[sKey]
        if (cached != null &&
          System.currentTimeMillis() - cached.timestampMs <= RESOLVED_CACHE_TTL_MS &&
          matchesChannelOverrideTier(cached.result.primaryUrl, channelOverride) &&
          !VavooStreamResolver.isVavooUri(cached.result.primaryUrl)
        ) {
          return@withContext cached.result
        }

        if (prefs.rememberWorkingFranceStreams) {
          val remembered = getRememberedUrl(key, prefs)
          if (!remembered.isNullOrBlank() && matchesChannelOverrideTier(remembered, channelOverride)) {
            val pool =
              candidatesForOverride(
                overrideMode = channelOverride,
                priority = priority,
                configuredUrls = configuredCandidates,
                paraTvUrls = staticParaTv + cachedParaTvM3u[key].orEmpty(),
                redgeUrls = staticRedge,
                officialUrls = staticOfficial,
                otherUrls = cachedOtherM3u[key].orEmpty(),
                vavooUrls = vavooCandidates,
              )
            if (VavooStreamResolver.isVavooUri(remembered)) {
              val vavoo = VavooStreamResolver.resolveChannelStream(key, client, forceRefresh = false)
              if (vavoo != null) {
                val fallback =
                  vavoo.backupUrl.takeIf { it.isNotBlank() && !it.equals(vavoo.primaryUrl, true) }
                    ?: pool.firstOrNull { !VavooStreamResolver.isVavooUri(it) }.orEmpty()
                val res = ResolvedFranceTntStream(vavoo.primaryUrl, fallback, vavoo.primaryUrl, vavoo.customHeaders)
                resolvedCache[sKey] = CachedEntry(res, System.currentTimeMillis())
                AppLogger.log("Using remembered Vavoo source for $key -> ${vavoo.primaryUrl.substringBefore("?")}")
                return@withContext res
              }
            } else {
              val fallback =
                pool.firstOrNull { !it.equals(remembered, ignoreCase = true) }
                  ?: vavooCandidates.firstOrNull().orEmpty()
              val fastRemembered = ResolvedFranceTntStream(remembered, fallback, remembered)
              resolvedCache[sKey] = CachedEntry(fastRemembered, System.currentTimeMillis())
              AppLogger.log("Using remembered working stream for $key (${proxyScopeFor(prefs)}) -> $remembered")
              return@withContext fastRemembered
            }
          }
        }

        if (spec?.isFastStaticCdn == true &&
          channelOverride == ChannelSourceOverride.OFF &&
          priority in setOf(
            FranceTntSourcePriority.NONE,
            FranceTntSourcePriority.AUTO,
            FranceTntSourcePriority.OFFICIAL_FIRST,
          ) &&
          !VavooStreamResolver.isVavooUri(configuredPrimary) &&
          isAllowedCandidateForKey(key, configuredPrimary)
        ) {
          val fastFallback =
            (staticRedge + staticOfficial + staticParaTv + vavooCandidates)
              .firstOrNull { !it.equals(configuredPrimary, ignoreCase = true) && isDirectCandidateUrl(it) }
              .orEmpty()
          val fast = ResolvedFranceTntStream(configuredPrimary, fastFallback)
          resolvedCache[sKey] = CachedEntry(fast, System.currentTimeMillis())
          return@withContext fast
        }
      } else {
        resolvedCache.remove(sKey)
      }

      val probeClient =
        client.newBuilder()
          .connectTimeout(if (prefs.hasAnyActiveProxy) 5 else 4, TimeUnit.SECONDS)
          .readTimeout(if (prefs.hasAnyActiveProxy) 7 else 5, TimeUnit.SECONDS)
          .build()

      suspend fun collectOfficialDynamic(includePages: Boolean): List<String> =
        coroutineScope {
          val arteJob = async {
            if (key != KEY_ARTE_FR) return@async emptyList()
            val json = fetchTextUrl(ARTE_FR_PLAYER_CONFIG_API, probeClient, "https://www.arte.tv/")
              ?: return@async emptyList()
            extractArteLiveHlsFromConfigJson(json)
          }
          val dmJob = async {
            val dmFound = LinkedHashSet<String>()
            val dynamicIds = LinkedHashSet<String>()
            spec?.dailymotionProfiles?.forEach { profile ->
              val liveJson =
                fetchTextUrl(
                  url = "https://api.dailymotion.com/user/$profile/videos?live_onair=true&fields=id",
                  client = probeClient,
                  referer = "https://www.dailymotion.com/",
                )
              if (!liveJson.isNullOrBlank()) {
                extractDailymotionLiveIdsFromJson(liveJson).forEach { dynamicIds.add(it) }
              }
            }
            if (key == KEY_INFOSPORT && dynamicIds.isEmpty()) {
              val searchLiveJson =
                fetchTextUrl(
                  url = "https://api.dailymotion.com/videos?search=infosport&live_onair=true&fields=id",
                  client = probeClient,
                  referer = "https://www.dailymotion.com/",
                )
              if (!searchLiveJson.isNullOrBlank()) {
                extractDailymotionLiveIdsFromJson(searchLiveJson).forEach { dynamicIds.add(it) }
              }
            }
            spec?.dailymotionIds?.forEach { dynamicIds.add(it) }
            dynamicIds.take(3).forEach { dmId ->
              resolveDailymotionHls(dmId, probeClient, referer).forEach { dmFound.add(it) }
            }
            if (key == KEY_INFOSPORT && dmFound.isEmpty()) {
              NewsStreamResolver.resolveYoutubeLiveFromQueries(
                channelUrls = listOf(
                  "https://www.youtube.com/results?search_query=INFOSPORT%2B+en+direct&sp=EgJAAQ%253D%253D",
                  "https://www.youtube.com/@CANALplusSport/live",
                ),
                client = probeClient,
                requiredKeywords = listOf("infosport", "canal+", "canal plus", "sport"),
              ).forEach { dmFound.add(it) }
            }
            dmFound.toList()
          }
          val pageJob = async {
            if (!includePages) return@async emptyList()
            val pageFound = LinkedHashSet<String>()
            for (pageUrl in spec?.pageUrls.orEmpty()) {
              val html = fetchTextUrl(pageUrl, probeClient, referer) ?: continue
              val hints = extractPageHints(html)
              hints.directM3u8s
                .filter { isAllowedCandidateForKey(key, it) }
                .forEach { pageFound.add(it) }
              hints.dailymotionIds.forEach { dmId ->
                resolveDailymotionHls(dmId, probeClient, pageUrl).forEach { pageFound.add(it) }
              }
              if (pageFound.isNotEmpty()) break
            }
            pageFound.toList()
          }
          val collected = LinkedHashSet<String>()
          withTimeoutOrNull(if (prefs.hasAnyActiveProxy) 4_500L else 3_200L) {
            arteJob.await().forEach { if (isAllowedCandidateForKey(key, it)) collected.add(it) }
            dmJob.await().forEach { if (isAllowedCandidateForKey(key, it)) collected.add(it) }
            pageJob.await().forEach { if (isAllowedCandidateForKey(key, it)) collected.add(it) }
          }
          collected.toList()
        }

      fun cacheAndRememberWinner(winner: String, pool: List<String>): ResolvedFranceTntStream {
        val fallback =
          pool.firstOrNull { !it.equals(winner, ignoreCase = true) && isDirectCandidateUrl(it) }
            ?: vavooCandidates.firstOrNull().orEmpty()
        val headers = NewsStreamResolver.customHeadersForResolvedUrl(winner)
        val res = ResolvedFranceTntStream(winner, fallback, winner, headers)
        resolvedCache[sKey] = CachedEntry(res, System.currentTimeMillis())
        rememberWorkingUrl(key, winner, prefs)
        AppLogger.log("Resolved $key [${channelOverride.key}/${priority.key}/${proxyScopeFor(prefs)}] -> $winner")
        return res
      }

      suspend fun resolveVavooFallbackOrNull(nonVavooFallbackPool: List<String>): ResolvedFranceTntStream? {
        val vavoo =
          VavooStreamResolver.resolveChannelStream(
            canonicalKey = key,
            client = client,
            forceRefresh = forceRefresh,
          ) ?: return null
        val fallback =
          vavoo.backupUrl.takeIf { it.isNotBlank() && !it.equals(vavoo.primaryUrl, true) }
            ?: nonVavooFallbackPool.firstOrNull { isDirectHlsUrl(it) }.orEmpty()
        val res =
          ResolvedFranceTntStream(
            primaryUrl = vavoo.primaryUrl,
            fallbackUrl = fallback,
            discoveredBaseUrl = vavoo.primaryUrl,
            customHeaders = vavoo.customHeaders,
          )
        resolvedCache[sKey] = CachedEntry(res, System.currentTimeMillis())
        rememberWorkingUrl(key, VavooStreamResolver.vavooUriFor(key), prefs)
        AppLogger.log("Resolved $key via Vavoo [${channelOverride.key}/${priority.key}] -> ${vavoo.primaryUrl.substringBefore("?")}")
        return res
      }

      // Start with already-cached M3Us at 0ms latency so channel switching stays instant.
      var paraTvMap = cachedParaTvM3u
      var otherMap = cachedOtherM3u
      if (channelOverride in setOf(ChannelSourceOverride.OFF, ChannelSourceOverride.AUTO) &&
        priority == FranceTntSourcePriority.OTHER_FIRST &&
        (forceRefresh || otherMap[key].isNullOrEmpty())
      ) {
        val refreshed =
          withTimeoutOrNull(3_200L) { fetchFrM3uByTierCached(probeClient, forceRefresh = forceRefresh) }
        if (refreshed != null) {
          paraTvMap = refreshed.first
          otherMap = refreshed.second
        }
      }

      val redgeCandidates =
        (staticRedge + configuredCandidates.filter { isRedgeUrl(it) })
          .filter { isAllowedCandidateForKey(key, it) }
          .distinct()
      var paraTvCandidates =
        (staticParaTv + paraTvMap[key].orEmpty() + configuredCandidates.filter { isParaTvUrl(it) })
          .filter { isAllowedCandidateForKey(key, it) }
          .distinct()
      var otherCandidates =
        otherMap[key].orEmpty()
          .filter { isAllowedCandidateForKey(key, it) && !isRedgeUrl(it) && !isVavooUrl(it) }
          .distinct()

      // Strict per-channel single-source overrides: NEVER cross-fallback into conflicting tiers.
      when (channelOverride) {
        ChannelSourceOverride.REDGE -> {
          val winner =
            probeFirstWorkingFast(redgeCandidates, probeClient, referer, timeoutMs = probeTimeoutMs)
          if (winner != null) {
            return@withContext cacheAndRememberWinner(winner, redgeCandidates)
          }
          if (key == KEY_INFOSPORT) {
            AppLogger.log("Redge stream for $key requires FairPlay DRM or failed probe; checking clear alternatives")
            val dynamicOfficial = collectOfficialDynamic(includePages = true)
            val clearPool =
              (dynamicOfficial + staticOfficial + paraTvCandidates + otherCandidates)
                .filter { isDirectHlsUrl(it) }
                .distinct()
            val clearWinner =
              probeFirstWorkingFast(clearPool, probeClient, referer, timeoutMs = probeTimeoutMs)
            if (clearWinner != null) {
              return@withContext cacheAndRememberWinner(clearWinner, clearPool)
            }
          }
          val redgePrimary = redgeCandidates.firstOrNull().orEmpty()
          val redgeBackup = redgeCandidates.getOrElse(1) { "" }
          return@withContext ResolvedFranceTntStream(
            primaryUrl = redgePrimary.ifBlank { configuredPrimary },
            fallbackUrl = redgeBackup,
          )
        }

        ChannelSourceOverride.PARATV -> {
          val wave1Winner =
            probeFirstWorkingFast(paraTvCandidates, probeClient, referer, timeoutMs = probeTimeoutMs)
          if (wave1Winner != null) {
            return@withContext cacheAndRememberWinner(wave1Winner, paraTvCandidates)
          }
          val refreshed =
            withTimeoutOrNull(3_200L) { fetchFrM3uByTierCached(probeClient, forceRefresh = true) }
          if (refreshed != null) {
            paraTvCandidates =
              (staticParaTv + refreshed.first[key].orEmpty() + configuredCandidates.filter { isParaTvUrl(it) })
                .filter { isAllowedCandidateForKey(key, it) }
                .distinct()
            val wave2Winner =
              probeFirstWorkingFast(paraTvCandidates, probeClient, referer, timeoutMs = probeTimeoutMs)
            if (wave2Winner != null) {
              return@withContext cacheAndRememberWinner(wave2Winner, paraTvCandidates)
            }
          }
          val paraPrimary = paraTvCandidates.firstOrNull().orEmpty()
          val paraBackup = paraTvCandidates.getOrElse(1) { "" }
          return@withContext ResolvedFranceTntStream(
            primaryUrl = paraPrimary.ifBlank { configuredPrimary },
            fallbackUrl = paraBackup,
          )
        }

        ChannelSourceOverride.OFFICIAL -> {
          val officialDynamic = collectOfficialDynamic(includePages = true)
          val officialCandidates =
            (if (key == KEY_CNEWS) {
              officialDynamic + staticOfficial + configuredCandidates.filter { !isParaTvUrl(it) && !isRedgeUrl(it) && !isVavooUrl(it) }
            } else {
              staticOfficial + officialDynamic + configuredCandidates.filter { !isParaTvUrl(it) && !isRedgeUrl(it) && !isVavooUrl(it) }
            }).filter { isAllowedCandidateForKey(key, it) }.distinct()
          val officialWinner =
            probeFirstWorkingFast(officialCandidates, probeClient, referer, timeoutMs = probeTimeoutMs)
          if (officialWinner != null) {
            return@withContext cacheAndRememberWinner(officialWinner, officialCandidates)
          }
          val officialPrimary = officialCandidates.firstOrNull().orEmpty()
          val officialBackup = officialCandidates.getOrElse(1) { "" }
          return@withContext ResolvedFranceTntStream(
            primaryUrl = officialPrimary.ifBlank { configuredPrimary },
            fallbackUrl = officialBackup,
          )
        }

        ChannelSourceOverride.VAVOO -> {
          resolveVavooFallbackOrNull(emptyList())?.let { return@withContext it }
          return@withContext ResolvedFranceTntStream(
            primaryUrl = VavooStreamResolver.vavooUriFor(key),
            fallbackUrl = "",
          )
        }

        ChannelSourceOverride.OFF,
        ChannelSourceOverride.AUTO -> Unit
      }

      // Smart multi-tier resolution (OFF / AUTO) without blocking on remote M3Us first
      suspend fun ensureRemoteM3uLoaded() {
        val refreshed =
          withTimeoutOrNull(3_200L) { fetchFrM3uByTierCached(probeClient, forceRefresh = forceRefresh) }
        if (refreshed != null) {
          paraTvMap = refreshed.first
          otherMap = refreshed.second
          paraTvCandidates =
            (staticParaTv + paraTvMap[key].orEmpty() + configuredCandidates.filter { isParaTvUrl(it) })
              .filter { isAllowedCandidateForKey(key, it) }
              .distinct()
          otherCandidates =
            otherMap[key].orEmpty()
              .filter { isAllowedCandidateForKey(key, it) && !isRedgeUrl(it) && !isVavooUrl(it) }
              .distinct()
        }
      }

      when (priority) {
        FranceTntSourcePriority.NONE -> {
          val wave1Pool =
            orderCandidatesByPriority(
              priority = FranceTntSourcePriority.NONE,
              configuredUrls = configuredCandidates,
              paraTvUrls = paraTvCandidates,
              redgeUrls = redgeCandidates,
              officialUrls = staticOfficial,
              otherUrls = otherCandidates,
              vavooUrls = vavooCandidates,
            )
          val wave1Winner =
            probeFirstWorkingFast(wave1Pool, probeClient, referer, timeoutMs = probeTimeoutMs)
          if (wave1Winner != null) {
            return@withContext cacheAndRememberWinner(wave1Winner, wave1Pool)
          }
          val dynamicOfficial = collectOfficialDynamic(includePages = true)
          ensureRemoteM3uLoaded()
          val wave2Pool =
            orderCandidatesByPriority(
              priority = FranceTntSourcePriority.NONE,
              configuredUrls = configuredCandidates,
              paraTvUrls = paraTvCandidates,
              redgeUrls = redgeCandidates,
              officialUrls = (staticOfficial + dynamicOfficial).distinct(),
              otherUrls = otherCandidates,
              vavooUrls = vavooCandidates,
            ).filterNot { it in wave1Pool }
          val wave2Winner =
            probeFirstWorkingFast(wave2Pool, probeClient, referer, timeoutMs = probeTimeoutMs)
          if (wave2Winner != null) {
            return@withContext cacheAndRememberWinner(wave2Winner, wave2Pool + wave1Pool)
          }
        }

        FranceTntSourcePriority.PARATV_FIRST -> {
          val paraWinner =
            probeFirstWorkingFast(paraTvCandidates, probeClient, referer, timeoutMs = probeTimeoutMs)
          if (paraWinner != null) {
            return@withContext cacheAndRememberWinner(
              paraWinner,
              paraTvCandidates + redgeCandidates + staticOfficial + otherCandidates + vavooCandidates,
            )
          }
          ensureRemoteM3uLoaded()
          val officialCandidates =
            (collectOfficialDynamic(includePages = true) +
              staticOfficial +
              configuredCandidates.filter { !isParaTvUrl(it) && !isRedgeUrl(it) && !isVavooUrl(it) })
              .filter { isAllowedCandidateForKey(key, it) }
              .distinct()
          val secondaryPool =
            (paraTvCandidates + redgeCandidates + officialCandidates + otherCandidates + vavooCandidates)
              .filter { isAllowedCandidateForKey(key, it) }
              .distinct()
          val fallbackWinner =
            probeFirstWorkingFast(secondaryPool, probeClient, referer, timeoutMs = probeTimeoutMs)
          if (fallbackWinner != null) {
            return@withContext cacheAndRememberWinner(fallbackWinner, secondaryPool + paraTvCandidates + vavooCandidates)
          }
        }

        FranceTntSourcePriority.REDGE_FIRST -> {
          val redgeWinner =
            probeFirstWorkingFast(redgeCandidates, probeClient, referer, timeoutMs = probeTimeoutMs)
          if (redgeWinner != null) {
            return@withContext cacheAndRememberWinner(
              redgeWinner,
              redgeCandidates + paraTvCandidates + staticOfficial + otherCandidates + vavooCandidates,
            )
          }
          ensureRemoteM3uLoaded()
          val officialCandidates =
            (collectOfficialDynamic(includePages = true) +
              staticOfficial +
              configuredCandidates.filter { !isParaTvUrl(it) && !isRedgeUrl(it) && !isVavooUrl(it) })
              .filter { isAllowedCandidateForKey(key, it) }
              .distinct()
          val secondaryPool =
            (paraTvCandidates + officialCandidates + otherCandidates + vavooCandidates)
              .filter { isAllowedCandidateForKey(key, it) }
              .distinct()
          val fallbackWinner =
            probeFirstWorkingFast(secondaryPool, probeClient, referer, timeoutMs = probeTimeoutMs)
          if (fallbackWinner != null) {
            return@withContext cacheAndRememberWinner(fallbackWinner, secondaryPool + redgeCandidates + vavooCandidates)
          }
        }

        FranceTntSourcePriority.OFFICIAL_FIRST -> {
          val officialDynamic = collectOfficialDynamic(includePages = true)
          val officialCandidates =
            (if (key == KEY_CNEWS) {
              officialDynamic + staticOfficial + configuredCandidates.filter { !isParaTvUrl(it) && !isRedgeUrl(it) && !isVavooUrl(it) }
            } else {
              staticOfficial + officialDynamic + configuredCandidates.filter { !isParaTvUrl(it) && !isRedgeUrl(it) && !isVavooUrl(it) }
            }).filter { isAllowedCandidateForKey(key, it) }.distinct()
          val officialWinner =
            probeFirstWorkingFast(officialCandidates, probeClient, referer, timeoutMs = probeTimeoutMs)
          if (officialWinner != null) {
            return@withContext cacheAndRememberWinner(
              officialWinner,
              officialCandidates + redgeCandidates + paraTvCandidates + otherCandidates + vavooCandidates,
            )
          }
          ensureRemoteM3uLoaded()
          val secondaryPool = (redgeCandidates + paraTvCandidates + otherCandidates + vavooCandidates).distinct()
          val secondaryWinner =
            probeFirstWorkingFast(secondaryPool, probeClient, referer, timeoutMs = probeTimeoutMs)
          if (secondaryWinner != null) {
            return@withContext cacheAndRememberWinner(secondaryWinner, secondaryPool + officialCandidates + vavooCandidates)
          }
        }

        FranceTntSourcePriority.VAVOO_FIRST -> {
          resolveVavooFallbackOrNull(
            redgeCandidates + paraTvCandidates + staticOfficial + otherCandidates,
          )?.let { return@withContext it }
          ensureRemoteM3uLoaded()
          val officialCandidates =
            (collectOfficialDynamic(includePages = true) + staticOfficial).distinct()
          val fallbackPool =
            (redgeCandidates + paraTvCandidates + officialCandidates + otherCandidates + configuredCandidates)
              .filter { isDirectHlsUrl(it) }
              .distinct()
          val fallbackWinner =
            probeFirstWorkingFast(fallbackPool, probeClient, referer, timeoutMs = probeTimeoutMs)
          if (fallbackWinner != null) {
            return@withContext cacheAndRememberWinner(fallbackWinner, fallbackPool + vavooCandidates)
          }
        }

        FranceTntSourcePriority.OTHER_FIRST -> {
          val otherWinner =
            probeFirstWorkingFast(otherCandidates, probeClient, referer, timeoutMs = probeTimeoutMs)
          if (otherWinner != null) {
            return@withContext cacheAndRememberWinner(
              otherWinner,
              otherCandidates + redgeCandidates + paraTvCandidates + staticOfficial + vavooCandidates,
            )
          }
          val officialCandidates =
            (collectOfficialDynamic(includePages = true) + staticOfficial).distinct()
          val secondaryPool = (redgeCandidates + paraTvCandidates + officialCandidates + configuredCandidates + vavooCandidates).distinct()
          val secondaryWinner =
            probeFirstWorkingFast(secondaryPool, probeClient, referer, timeoutMs = probeTimeoutMs)
          if (secondaryWinner != null) {
            return@withContext cacheAndRememberWinner(secondaryWinner, secondaryPool + otherCandidates + vavooCandidates)
          }
        }

        FranceTntSourcePriority.AUTO -> {
          val fastStaticPool =
            orderCandidatesByPriority(
              priority = FranceTntSourcePriority.AUTO,
              configuredUrls = configuredCandidates,
              paraTvUrls = paraTvCandidates,
              redgeUrls = redgeCandidates,
              officialUrls = staticOfficial,
              otherUrls = otherCandidates,
              vavooUrls = vavooCandidates,
            )
          val wave1Winner =
            probeFirstWorkingFast(fastStaticPool, probeClient, referer, timeoutMs = probeTimeoutMs)
          if (wave1Winner != null) {
            return@withContext cacheAndRememberWinner(wave1Winner, fastStaticPool)
          }
          // If this channel has NO non-Vavoo HTTP sources (e.g. Canal+ / OCS / RTL9) or wave1 failed,
          // try official/M3U wave2 only when there are non-Vavoo candidates to discover.
          val hasNonVavooPotential =
            spec?.pageUrls?.isNotEmpty() == true ||
              spec?.dailymotionProfiles?.isNotEmpty() == true ||
              spec?.dailymotionIds?.isNotEmpty() == true ||
              configuredCandidates.any { isDirectHlsUrl(it) } ||
              redgeCandidates.isNotEmpty() ||
              paraTvCandidates.isNotEmpty()
          if (hasNonVavooPotential) {
            val officialDynamic = collectOfficialDynamic(includePages = true)
            ensureRemoteM3uLoaded()
            val wave2Pool =
              orderCandidatesByPriority(
                priority = FranceTntSourcePriority.AUTO,
                configuredUrls = configuredCandidates,
                paraTvUrls = paraTvCandidates,
                redgeUrls = redgeCandidates,
                officialUrls = (staticOfficial + officialDynamic).distinct(),
                otherUrls = otherCandidates,
                vavooUrls = vavooCandidates,
              ).filterNot { it in fastStaticPool }
            if (wave2Pool.isNotEmpty()) {
              val wave2Winner =
                probeFirstWorkingFast(wave2Pool, probeClient, referer, timeoutMs = probeTimeoutMs)
              if (wave2Winner != null) {
                return@withContext cacheAndRememberWinner(wave2Winner, wave2Pool + fastStaticPool)
              }
            }
          }
        }
      }

      // Dynamic Vavoo fallback when all primary tiers failed or for Vavoo-backed Canal+/TNT channels
      val fallbackOrderPool =
        orderCandidatesByPriority(
          priority = priority,
          configuredUrls = configuredCandidates,
          paraTvUrls = paraTvCandidates,
          redgeUrls = redgeCandidates,
          officialUrls = staticOfficial,
          otherUrls = otherCandidates,
          vavooUrls = vavooCandidates,
        )
      resolveVavooFallbackOrNull(fallbackOrderPool)?.let { return@withContext it }

      val fallbackBest =
        fallbackOrderPool.firstOrNull { isDirectCandidateUrl(it) }
          ?: configuredPrimary
      val safeBackup =
        fallbackOrderPool.firstOrNull { isDirectCandidateUrl(it) && !it.equals(fallbackBest, ignoreCase = true) }
          ?: vavooCandidates.firstOrNull { !it.equals(fallbackBest, ignoreCase = true) }.orEmpty()
      ResolvedFranceTntStream(fallbackBest, safeBackup)
    }

  suspend fun fetchLatestFranceUpdatesFromSources(
    client: OkHttpClient,
    currentChannels: List<Channel>,
  ): Map<String, String> =
    withContext(Dispatchers.IO) {
      val prefs = NetworkRuntimeConfig.get()
      val probeClient =
        client.newBuilder()
          .connectTimeout(4, TimeUnit.SECONDS)
          .readTimeout(6, TimeUnit.SECONDS)
          .build()

      val (paraTvM3u, otherM3u) =
        withTimeoutOrNull(5_000L) { fetchFrM3uByTierCached(probeClient, forceRefresh = true) }
          ?: (cachedParaTvM3u to cachedOtherM3u)
      val targetChannels = currentChannels.mapNotNull { ch -> canonicalKeyFor(ch)?.let { it to ch } }.toMap()

      coroutineScope {
        targetChannels.entries.map { (key, ch) ->
          async {
            try {
              val spec = SPECS[key] ?: return@async null
              val priority = effectivePriorityForChannel(key, prefs)
              val configured = listOf(ch.streamUrl, ch.backupStreamUrl).filter { isAllowedCandidateForKey(key, it) }
              val redgeUrls =
                spec.staticCandidates.filter { isRedgeUrl(it) && isAllowedCandidateForKey(key, it) }
              val paraTvUrls =
                (spec.staticCandidates.filter { isParaTvUrl(it) } + paraTvM3u[key].orEmpty())
                  .filter { isAllowedCandidateForKey(key, it) }
              val officialUrls = LinkedHashSet<String>()
              spec.staticCandidates.filter { !isParaTvUrl(it) && !isRedgeUrl(it) }.forEach {
                if (isAllowedCandidateForKey(key, it)) officialUrls.add(it)
              }
              if (key == KEY_ARTE_FR) {
                val arteJson = fetchTextUrl(ARTE_FR_PLAYER_CONFIG_API, probeClient, "https://www.arte.tv/")
                if (!arteJson.isNullOrBlank()) {
                  extractArteLiveHlsFromConfigJson(arteJson)
                    .filter { isAllowedCandidateForKey(key, it) }
                    .forEach { officialUrls.add(it) }
                }
              }
              val otherUrls = otherM3u[key].orEmpty().filter { isAllowedCandidateForKey(key, it) && !isRedgeUrl(it) }
              val overrideMode = prefs.overrideForChannel(key)
              val orderedCandidates =
                candidatesForOverride(
                  overrideMode = overrideMode,
                  priority = priority,
                  configuredUrls = configured,
                  paraTvUrls = paraTvUrls,
                  redgeUrls = redgeUrls,
                  officialUrls = officialUrls.toList(),
                  otherUrls = otherUrls,
                )
              val winner =
                probeFirstWorkingFast(
                  candidates = orderedCandidates,
                  client = probeClient,
                  referer = spec.referer,
                  timeoutMs = if (prefs.hasAnyActiveProxy) 3_500L else 2_500L,
                )
              if (winner != null) {
                val sKey = scopedKey(key, prefs)
                val backup =
                  orderedCandidates.firstOrNull { !it.equals(winner, ignoreCase = true) }.orEmpty()
                resolvedCache[sKey] =
                  CachedEntry(
                    ResolvedFranceTntStream(winner, backup, winner),
                    System.currentTimeMillis(),
                  )
                rememberWorkingUrl(key, winner, prefs)
                key to winner
              } else {
                null
              }
            } catch (_: Throwable) {
              null
            }
          }
        }.awaitAll().filterNotNull().toMap()
      }
    }

  internal fun effectiveRefererForUrl(url: String, defaultReferer: String): String {
    val lower = url.lowercase(Locale.US)
    return when {
      lower.contains("dailymotion.com") ||
        lower.contains("dmxleo.com") ||
        lower.contains("dmcdn.net") ||
        lower.contains("dm-event.net") -> "https://www.dailymotion.com/"
      lower.contains("artelive") || lower.contains("arte.tv") -> "https://www.arte.tv/"
      lower.contains("ftven.fr") || lower.contains("francetv") -> "https://www.france.tv/"
      lower.contains("tf1plus") || lower.contains("tf1.fr") -> "https://www.tf1.fr/"
      lower.contains("m6plus") || lower.contains("m6.fr") || lower.contains("6play") || lower.contains("bedrock.tech") -> "https://www.m6.fr/"
      lower.contains("rmcbfm") -> "https://www.rmcbfmplay.com/"
      else -> defaultReferer
    }
  }

  /**
   * Races up to 8 candidate HLS playlists in parallel and resolves IMMEDIATELY as soon as the
   * first live playlist responds with HTTP 2xx + valid #EXTM3U (cancelling slow/dead remaining probes).
   */
  private suspend fun probeFirstWorkingFast(
    candidates: List<String>,
    client: OkHttpClient,
    referer: String,
    timeoutMs: Long,
  ): String? {
    val clean = candidates.filter { isDirectHlsUrl(it) }.distinct().take(8)
    if (clean.isEmpty()) return null
    return withTimeoutOrNull(timeoutMs) {
      val firstWinner = CompletableDeferred<String?>()
      val remaining = AtomicInteger(clean.size)
      coroutineScope {
        val jobs =
          clean.map { url ->
            async {
              val ok = probeM3u8Quick(url, client, referer)
              if (ok) {
                firstWinner.complete(url)
              } else if (remaining.decrementAndGet() == 0 && !firstWinner.isCompleted) {
                firstWinner.complete(null)
              }
            }
          }
        val winner = firstWinner.await()
        jobs.forEach { it.cancel() }
        winner
      }
    }
  }

  internal fun isClearPlayableHlsManifest(manifestText: String): Boolean {
    if (!manifestText.contains("#EXTM3U", ignoreCase = true)) return false
    val upper = manifestText.uppercase(Locale.US)
    if (upper.contains("METHOD=SAMPLE-AES") ||
      upper.contains("SKD://") ||
      upper.contains("COM.APPLE.STREAMINGKEYDELIVERY") ||
      upper.contains("INDISPONIBLE.TS")
    ) {
      return false
    }
    return true
  }

  private fun probeM3u8Quick(url: String, client: OkHttpClient, referer: String): Boolean {
    return try {
      val ytHeaders = NewsStreamResolver.customHeadersForResolvedUrl(url)
      val effectiveUa = ytHeaders["User-Agent"].orEmpty().ifBlank { AppConstants.STREAM_USER_AGENT }
      val effectiveReferer = ytHeaders["Referer"].orEmpty().ifBlank { effectiveRefererForUrl(url, referer) }
      val effectiveOrigin = ytHeaders["Origin"].orEmpty().ifBlank { effectiveReferer.trimEnd('/') }
      val req =
        Request.Builder()
          .url(url)
          .header("User-Agent", effectiveUa)
          .header("Referer", effectiveReferer)
          .header("Origin", effectiveOrigin)
          .header("Accept-Language", ACCEPT_LANGUAGE_FR)
          .header("Accept", "application/vnd.apple.mpegurl, application/x-mpegurl, */*")
          .build()
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return false
        val body = resp.body?.string().orEmpty()
        if (!isClearPlayableHlsManifest(body)) {
          AppLogger.log("FranceTNT probe rejected DRM/unavailable master manifest -> ${url.substringBefore("?")}")
          return false
        }

        val firstVariant = extractFirstVariantUri(body)
        if (!firstVariant.isNullOrBlank()) {
          val resolvedChild = resp.request.url.resolve(firstVariant)?.toString()
          if (!resolvedChild.isNullOrBlank()) {
            val childReferer = ytHeaders["Referer"].orEmpty().ifBlank { effectiveRefererForUrl(resolvedChild, effectiveReferer) }
            val childReq =
              Request.Builder()
                .url(resolvedChild)
                .header("User-Agent", effectiveUa)
                .header("Referer", childReferer)
                .header("Origin", childReferer.trimEnd('/'))
                .header("Accept-Language", ACCEPT_LANGUAGE_FR)
                .build()
            client.newCall(childReq).execute().use { childResp ->
              if (!childResp.isSuccessful) return false
              val childBody = childResp.body?.string().orEmpty()
              val childOk = isClearPlayableHlsManifest(childBody)
              if (!childOk) {
                AppLogger.log("FranceTNT probe rejected FairPlay/DRM or unavailable child manifest -> ${resolvedChild.substringBefore("?")}")
              }
              return childOk
            }
          }
        }
        true
      }
    } catch (_: Throwable) {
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

  private fun resolveDailymotionHls(
    dmId: String,
    client: OkHttpClient,
    embedderUrl: String = "https://www.dailymotion.com/",
  ): List<String> {
    val encodedEmbedder =
      runCatching { java.net.URLEncoder.encode(embedderUrl, "UTF-8") }
        .getOrDefault("https%3A%2F%2Fwww.dailymotion.com%2F")
    val metaJson =
      fetchTextUrl(
        url = "https://www.dailymotion.com/player/metadata/video/$dmId?embedder=$encodedEmbedder&locale=fr",
        client = client,
        referer = "https://www.dailymotion.com/",
      ) ?: return emptyList()
    return NewsStreamResolver.extractDailymotionHlsFromMetadataJson(metaJson)
  }

  private suspend fun fetchFrM3uByTierCached(
    client: OkHttpClient,
    forceRefresh: Boolean = false,
  ): Pair<Map<String, List<String>>, Map<String, List<String>>> =
    coroutineScope {
      val now = System.currentTimeMillis()
      if (!forceRefresh &&
        (cachedParaTvM3u.isNotEmpty() || cachedOtherM3u.isNotEmpty()) &&
        now - cachedFrM3uAtMs <= M3U_CACHE_TTL_MS
      ) {
        return@coroutineScope cachedParaTvM3u to cachedOtherM3u
      }

      suspend fun fetchPool(urls: List<String>): Map<String, List<String>> {
        val parsedList =
          urls.map { m3uUrl ->
            async(Dispatchers.IO) {
              val referer =
                if (m3uUrl.contains("github", ignoreCase = true)) "https://github.com/"
                else "https://iptv-org.github.io/"
              val body = fetchTextUrl(m3uUrl, client, referer = referer) ?: return@async emptyMap()
              parseFranceUpdatesFromM3u(body)
            }
          }.awaitAll()
        val combined = mutableMapOf<String, LinkedHashSet<String>>()
        parsedList.forEach { parsed ->
          parsed.forEach { (k, items) ->
            combined.getOrPut(k) { LinkedHashSet() }.addAll(items)
          }
        }
        return combined.mapValues { (_, set) -> set.toList() }
      }

      val paraJob = async { fetchPool(PARATV_M3U_SOURCES) }
      val otherJob = async { fetchPool(OTHER_M3U_SOURCES) }
      val paraRes = paraJob.await()
      val otherRes = otherJob.await()

      if (paraRes.isNotEmpty() || otherRes.isNotEmpty()) {
        if (paraRes.isNotEmpty()) cachedParaTvM3u = paraRes
        if (otherRes.isNotEmpty()) cachedOtherM3u = otherRes
        cachedFrM3uAtMs = now
        AppLogger.log("France TNT M3U synced paraTv=${paraRes.keys.size} other=${otherRes.keys.size}")
      }
      cachedParaTvM3u to cachedOtherM3u
    }

  private fun fetchTextUrl(url: String, client: OkHttpClient, referer: String): String? {
    return try {
      val req =
        Request.Builder()
          .url(url)
          .header("User-Agent", AppConstants.STREAM_USER_AGENT)
          .header("Referer", referer)
          .header("Accept-Language", ACCEPT_LANGUAGE_FR)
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
}
