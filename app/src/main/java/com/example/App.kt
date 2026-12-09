package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.config.AppConstants
import com.example.network.DohProvider
import com.example.network.DynamicDohDns
import com.example.network.DynamicNetworkProxySelector
import com.example.network.NetworkPreferences
import com.example.network.NetworkProxyMode
import com.example.network.NetworkRuntimeConfig
import com.example.network.PersistentSessionCookieJar
import com.example.util.AppLogger
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class App : Application(), ImageLoaderFactory {

  val sessionCookieJar = PersistentSessionCookieJar()

  val sharedOkHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .proxySelector(DynamicNetworkProxySelector)
      .dns(DynamicDohDns)
      .cookieJar(sessionCookieJar)
      .connectTimeout(10, TimeUnit.SECONDS)
      .readTimeout(18, TimeUnit.SECONDS)
      .followRedirects(true)
      .followSslRedirects(true)
      .addInterceptor { chain ->
        val original = chain.request()
        val host = original.url.host.lowercase()
        val urlStr = original.url.toString()

        val tokenInjectedUrl =
          if (host.endsWith("easybroadcast.io") &&
            host != "token.easybroadcast.io" &&
            original.url.queryParameter("token").isNullOrBlank()
          ) {
            val cachedQuery = com.example.player.SnrtTokenStore.getTokenQueryFor(urlStr)
            if (!cachedQuery.isNullOrBlank()) {
              val existingQuery = original.url.encodedQuery
              val mergedQuery =
                if (existingQuery.isNullOrBlank()) cachedQuery
                else "$existingQuery&$cachedQuery"
              original.url.newBuilder().encodedQuery(mergedQuery).build()
            } else {
              original.url
            }
          } else {
            original.url
          }

        val isGitHubHost =
          host == "github.com" ||
            host.endsWith(".github.com") ||
            host.endsWith(".githubusercontent.com")

        val proxiedUrlStr =
          if (isGitHubHost) tokenInjectedUrl.toString()
          else NetworkRuntimeConfig.maybeRewriteWithProxy(tokenInjectedUrl.toString())
        val finalUrl = proxiedUrlStr.toHttpUrlOrNull() ?: tokenInjectedUrl
        val isProxied = finalUrl.host != tokenInjectedUrl.host

        val explicitUa = original.header("User-Agent")?.trim().orEmpty()
        val userAgent =
          when {
            explicitUa.isNotEmpty() -> explicitUa
            host.endsWith("wikimedia.org") || host.endsWith("wikipedia.org") ->
              "LiveTV/${BuildConfig.VERSION_NAME} (https://github.com/rakki.khalid/LiveTV)"
            else -> AppConstants.STREAM_USER_AGENT
          }

        val isFrenchRequest =
          host.endsWith("arte.tv") ||
            urlStr.contains("artelive_fr", ignoreCase = true) ||
            urlStr.contains("F24_FR", ignoreCase = true) ||
            urlStr.contains("france24.com/fr", ignoreCase = true) ||
            host.endsWith("tv5monde.com") ||
            urlStr.contains("tv5_monde", ignoreCase = true) ||
            host.endsWith("francetvinfo.fr") ||
            host.endsWith("francetv.fr") ||
            host.endsWith("france.tv") ||
            host.endsWith("ftven.fr") ||
            urlStr.contains("frinfo", ignoreCase = true) ||
            host.endsWith("bfmtv.com") ||
            host.endsWith("sfr.net") ||
            urlStr.contains("BFM_TV", ignoreCase = true) ||
            urlStr.contains("BFM_BUSINESS", ignoreCase = true) ||
            host.endsWith("cnews.fr") ||
            host.endsWith("canalplus-cdn.net") ||
            urlStr.contains("cnews", ignoreCase = true) ||
            host.endsWith("euronews.com") ||
            host.endsWith("alteox.app") ||
            host.endsWith("lequipe.fr") ||
            host.endsWith("tf1.fr") ||
            host.endsWith("tf1info.fr") ||
            host.endsWith("tf1plus.fr") ||
            host.endsWith("lci.fr") ||
            host.endsWith("m6.fr") ||
            host.endsWith("6play.fr") ||
            host.endsWith("m6plus.fr") ||
            host.endsWith("m6web.fr") ||
            host.endsWith("bedrock.tech") ||
            host.endsWith("gulli.fr") ||
            host.endsWith("rmcbfmplay.com") ||
            host.endsWith("rmcstory.fr") ||
            host.endsWith("rmcdecouverte.com") ||
            host.endsWith("cstar.fr") ||
            host.endsWith("mycanal.fr") ||
            host.endsWith("canalplus.com") ||
            urlStr.contains("infosport", ignoreCase = true) ||
            host.endsWith("dailymotion.com") ||
            host.endsWith("dmxleo.com") ||
            host.endsWith("dmcdn.net") ||
            host.endsWith("dm-event.net")

        val acceptLanguage =
          if (isFrenchRequest) {
            "fr-FR,fr;q=0.9,en-US;q=0.7,en;q=0.6"
          } else {
            "ar,fr;q=0.9,en-US;q=0.8,en;q=0.7"
          }

        val builder =
          original
            .newBuilder()
            .url(finalUrl)
            .header("User-Agent", userAgent)
            .header("Accept-Language", acceptLanguage)

        val hasExplicitReferer = original.header("Referer") != null
        val needsMedi1Headers =
          host.endsWith("medi1tv.com") ||
            urlStr.contains("83_medi1", ignoreCase = true) ||
            urlStr.contains("medi1tv", ignoreCase = true)
        val needsRadio2mGlobecastHeaders =
          host.equals("cdn-globecast.akamaized.net", ignoreCase = true) &&
            (urlStr.contains("2m_monde", ignoreCase = true) || urlStr.contains("2m_maroc", ignoreCase = true))
        val needs2mHeaders =
          !needsRadio2mGlobecastHeaders && (
            host.endsWith("2m.ma") ||
              host.endsWith("my2m.ma") ||
              host.endsWith("soread.ma") ||
              (host.endsWith("akamaized.net") && (
                urlStr.contains("2m_monde", ignoreCase = true) ||
                  urlStr.contains("2m_maroc", ignoreCase = true)
                ))
            )
        val needsSnrtHeaders =
          !needsMedi1Headers && (
            host.endsWith("snrtlive.ma") ||
              host.endsWith("easybroadcast.io") ||
              (host.endsWith("akamaized.net") && (
                urlStr.contains("snrt", ignoreCase = true) ||
                  urlStr.contains("al_aoula", ignoreCase = true) ||
                  urlStr.contains("al_maghribia", ignoreCase = true) ||
                  urlStr.contains("arriadia", ignoreCase = true) ||
                  urlStr.contains("arrabiaa", ignoreCase = true) ||
                  urlStr.contains("assadissa", ignoreCase = true)
                ))
            )
        val needsDailymotionHeaders =
          host.endsWith("dailymotion.com") ||
            host.endsWith("dmxleo.com") ||
            host.endsWith("dmcdn.net") ||
            host.endsWith("dm-event.net")
        val needsFrance24Headers =
          host.endsWith("france24.com") ||
            urlStr.contains("F24_AR", ignoreCase = true) ||
            urlStr.contains("F24_FR", ignoreCase = true)
        val needsArteHeaders =
          host.endsWith("arte.tv") || urlStr.contains("artelive_fr", ignoreCase = true)
        val needsTv5Headers =
          host.endsWith("tv5monde.com") || urlStr.contains("tv5_monde", ignoreCase = true)
        val needsBfmHeaders =
          host.endsWith("bfmtv.com") ||
            host.endsWith("sfr.net") ||
            urlStr.contains("BFM_TV", ignoreCase = true) ||
            urlStr.contains("BFM_BUSINESS", ignoreCase = true)
        val needsCnewsHeaders =
          host.endsWith("cnews.fr") || host.endsWith("canalplus-cdn.net") || urlStr.contains("cnews", ignoreCase = true)
        val needsFranceInfoHeaders =
          host.endsWith("francetvinfo.fr") ||
            host.endsWith("francetv.fr") ||
            host.endsWith("france.tv") ||
            host.endsWith("ftven.fr") ||
            urlStr.contains("France_Info", ignoreCase = true) ||
            urlStr.contains("frinfo", ignoreCase = true)
        val needsLequipeHeaders = host.endsWith("lequipe.fr")
        val needsEuronewsHeaders = host.endsWith("euronews.com") || host.endsWith("alteox.app")
        val needsTf1Headers =
          host.endsWith("tf1.fr") || host.endsWith("tf1info.fr") || host.endsWith("tf1plus.fr") || host.endsWith("lci.fr")
        val needsM6Headers =
          host.endsWith("m6.fr") ||
            host.endsWith("6play.fr") ||
            host.endsWith("m6plus.fr") ||
            host.endsWith("m6web.fr") ||
            host.endsWith("bedrock.tech") ||
            host.endsWith("gulli.fr")
        val needsRmcHeaders =
          host.endsWith("rmcbfmplay.com") ||
            host.endsWith("rmcstory.fr") ||
            host.endsWith("rmcdecouverte.com")
        val needsBbcHeaders =
          host.endsWith("bbc.com") ||
            host.endsWith("bbc.co.uk") ||
            host.endsWith("bbci.co.uk") ||
            (host.endsWith("akamaized.net") && (
              urlStr.contains("bbc_arabic", ignoreCase = true) ||
                urlStr.contains("bbc:pips", ignoreCase = true)
              ))
        val needsInfosportHeaders =
          host.endsWith("canalplus.com") ||
            host.endsWith("mycanal.fr") ||
            urlStr.contains("infosport", ignoreCase = true)
        val needsBeinHeaders =
          host.endsWith("beinsports.com") ||
            host.endsWith("kwikmotion.com") ||
            urlStr.contains("beinsports", ignoreCase = true)
        val needsAlJazeera360Headers =
          host.endsWith("aljazeera360.com") ||
            host.endsWith("aljazeera.net") ||
            host.endsWith("onvesper.com") ||
            host.endsWith("getaj.net")
        val needsYoutubeHeaders =
          host.endsWith("youtube.com") ||
            host.endsWith("youtu.be") ||
            host.endsWith("googlevideo.com")

        if (!hasExplicitReferer && !isProxied) {
          when {
            needsDailymotionHeaders -> {
              builder.header("Referer", "https://www.dailymotion.com/")
              builder.header("Origin", "https://www.dailymotion.com")
            }
            needsMedi1Headers -> {
              builder.header("Referer", "https://www.medi1tv.com/")
              builder.header("Origin", "https://www.medi1tv.com")
            }
            needsRadio2mGlobecastHeaders -> {
              builder.header("Referer", "http://www.radio2m.ma/")
              builder.header("Origin", "http://www.radio2m.ma")
            }
            needs2mHeaders -> {
              builder.header("Referer", "https://www.2m.ma/")
              builder.header("Origin", "https://www.2m.ma")
            }
            needsSnrtHeaders -> {
              builder.header("Referer", "https://snrtlive.ma/")
              builder.header("Origin", "https://snrtlive.ma")
            }
            needsFrance24Headers -> {
              builder.header("Referer", "https://www.france24.com/")
              builder.header("Origin", "https://www.france24.com")
            }
            needsArteHeaders -> {
              builder.header("Referer", "https://www.arte.tv/")
              builder.header("Origin", "https://www.arte.tv")
            }
            needsTv5Headers -> {
              builder.header("Referer", "https://www.tv5monde.com/")
              builder.header("Origin", "https://www.tv5monde.com")
            }
            needsBfmHeaders -> {
              builder.header("Referer", "https://www.bfmtv.com/")
              builder.header("Origin", "https://www.bfmtv.com")
            }
            needsCnewsHeaders -> {
              builder.header("Referer", "https://www.cnews.fr/")
              builder.header("Origin", "https://www.cnews.fr")
            }
            needsFranceInfoHeaders -> {
              builder.header("Referer", "https://www.francetvinfo.fr/")
              builder.header("Origin", "https://www.francetvinfo.fr")
            }
            needsLequipeHeaders -> {
              builder.header("Referer", "https://www.lequipe.fr/")
              builder.header("Origin", "https://www.lequipe.fr")
            }
            needsEuronewsHeaders -> {
              builder.header("Referer", "https://fr.euronews.com/")
              builder.header("Origin", "https://fr.euronews.com")
            }
            needsTf1Headers -> {
              builder.header("Referer", "https://www.tf1.fr/")
              builder.header("Origin", "https://www.tf1.fr")
            }
            needsM6Headers -> {
              builder.header("Referer", "https://www.m6.fr/")
              builder.header("Origin", "https://www.m6.fr")
            }
            needsRmcHeaders -> {
              builder.header("Referer", "https://www.rmcbfmplay.com/")
              builder.header("Origin", "https://www.rmcbfmplay.com")
            }
            needsBbcHeaders -> {
              builder.header("Referer", "https://www.bbc.com/")
              builder.header("Origin", "https://www.bbc.com")
            }
            needsInfosportHeaders -> {
              builder.header("Referer", "https://www.canalplus.com/")
              builder.header("Origin", "https://www.canalplus.com")
            }
            needsBeinHeaders -> {
              builder.header("Referer", "https://www.beinsports.com/")
              builder.header("Origin", "https://www.beinsports.com")
            }
            needsAlJazeera360Headers -> {
              builder.header("Referer", "https://www.aljazeera360.com/")
              builder.header("Origin", "https://www.aljazeera360.com")
            }
            needsYoutubeHeaders -> {
              builder.header("Referer", "https://www.youtube.com/")
              builder.header("Origin", "https://www.youtube.com")
            }
          }
        }
        chain.proceed(builder.build())
      }
      .build()
  }

  override fun onCreate() {
    super.onCreate()
    try {
      com.example.data.LogoCacheManager.initialize(this)
      val prefs = getSharedPreferences(AppConstants.PREFS_NAME, MODE_PRIVATE)
      val proxyMode = NetworkProxyMode.fromKey(prefs.getString(AppConstants.KEY_NETWORK_PROXY_MODE, null))
      val frPriority =
        com.example.network.FranceTntSourcePriority.fromKey(
          prefs.getString(AppConstants.KEY_FRANCE_TNT_SOURCE_PRIORITY, null)
        )
      val rememberFrLinks =
        prefs.getBoolean(AppConstants.KEY_REMEMBER_FRANCE_WORKING_URLS, true)
      val frOverrides =
        buildMap {
          val raw = prefs.getString(AppConstants.KEY_FRANCE_CHANNEL_SOURCE_OVERRIDES_JSON, null)
          if (!raw.isNullOrBlank()) {
            runCatching {
              val obj = org.json.JSONObject(raw)
              obj.keys().forEach { key ->
                val mode = com.example.network.ChannelSourceOverride.fromKey(obj.optString(key, "off"))
                if (mode != com.example.network.ChannelSourceOverride.OFF) {
                  put(key, mode)
                }
              }
            }
          }
        }
      NetworkRuntimeConfig.update(
        NetworkPreferences(
          dohProvider = DohProvider.fromKey(prefs.getString(AppConstants.KEY_DOH_PROVIDER, null)),
          hlsProxyUrl = prefs.getString(AppConstants.KEY_HLS_PROXY_URL, "").orEmpty(),
          proxyFranceTntOnly = prefs.getBoolean(AppConstants.KEY_PROXY_FRANCE_ONLY, true),
          networkProxyMode = proxyMode,
          networkProxyHost = prefs.getString(AppConstants.KEY_NETWORK_PROXY_HOST, "").orEmpty(),
          networkProxyPort = prefs.getInt(AppConstants.KEY_NETWORK_PROXY_PORT, proxyMode.defaultPort),
          franceTntSourcePriority = frPriority,
          rememberWorkingFranceStreams = rememberFrLinks,
          franceChannelSourceOverrides = frOverrides,
        )
      )
      AppLogger.log("App.onCreate: fast startup initialized.")
      val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
      Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
        AppLogger.logError("UncaughtException on ${thread.name}", throwable)
        if (thread.name != "main") {
          return@setDefaultUncaughtExceptionHandler
        }
        previousHandler?.uncaughtException(thread, throwable)
      }
    } catch (t: Throwable) {
      AppLogger.logError("App.onCreate", t)
    }
  }

  fun evictConnections() {
    runCatching { sharedOkHttpClient.connectionPool.evictAll() }
  }

  override fun newImageLoader(): ImageLoader {
    return try {
      ImageLoader.Builder(this)
        .okHttpClient(sharedOkHttpClient)
        .memoryCache {
          MemoryCache.Builder(this)
            .maxSizePercent(0.18)
            .build()
        }
        .diskCache {
          DiskCache.Builder()
            .directory(cacheDir.resolve("logo_image_cache"))
            .maxSizeBytes(24L * 1024L * 1024L)
            .build()
        }
        .crossfade(false)
        .build()
    } catch (t: Throwable) {
      AppLogger.logError("App.newImageLoader", t)
      ImageLoader.Builder(this).build()
    }
  }

  companion object {
    fun sharedClient(context: android.content.Context): OkHttpClient {
      val app = context.applicationContext as? App
      return app?.sharedOkHttpClient ?: OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
    }
  }
}
