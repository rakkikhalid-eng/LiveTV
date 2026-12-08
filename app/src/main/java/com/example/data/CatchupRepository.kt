package com.example.data

import android.content.Context
import com.example.config.AppConstants
import com.example.i18n.AppLanguage
import com.example.model.AlJazeera360AccountState
import com.example.model.CatchupChannelSource
import com.example.model.CatchupEpisode
import com.example.model.CatchupShow
import com.example.model.CatchupSortOrder
import com.example.model.ResolvedCatchupMedia
import com.example.util.AppLogger
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class AlJazeera360AccountStore(context: Context) {
  private val prefs =
    context.applicationContext.getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)

  fun loadState(): AlJazeera360AccountState {
    val rawEmail = prefs.getString(AppConstants.KEY_ALJAZEERA360_EMAIL, "").orEmpty().trim()
    val rawDisplayName = prefs.getString(AppConstants.KEY_ALJAZEERA360_DISPLAY_NAME, "").orEmpty().trim()
    val token = prefs.getString(AppConstants.KEY_ALJAZEERA360_TOKEN, "").orEmpty().trim()
    val cookies = prefs.getString(AppConstants.KEY_ALJAZEERA360_COOKIES, "").orEmpty().trim()
    val cleanEmail = rawEmail.takeUnless { CatchupRepository.isPlaceholderAccountEmail(it) }.orEmpty()
    val cleanDisplay = rawDisplayName.takeUnless { CatchupRepository.isPlaceholderAccountEmail(it) }.orEmpty()
    val hasAuthCookies = CatchupRepository.hasAuthenticatedCookie(cookies)
    val signedIn = token.isNotBlank() || hasAuthCookies
    return AlJazeera360AccountState(
      isSignedIn = signedIn,
      email = cleanEmail,
      displayName = cleanDisplay.ifBlank { cleanEmail },
      hasAccessToken = token.isNotBlank(),
      hasSessionCookies = cookies.isNotBlank(),
    )
  }

  fun getAccessToken(): String =
    prefs.getString(AppConstants.KEY_ALJAZEERA360_TOKEN, "").orEmpty().trim()

  fun getSessionCookies(): String =
    prefs.getString(AppConstants.KEY_ALJAZEERA360_COOKIES, "").orEmpty().trim()

  fun saveSession(
    email: String,
    displayName: String = "",
    accessToken: String = "",
    cookies: String = "",
  ) {
    val safeEmail = email.trim().takeUnless { CatchupRepository.isPlaceholderAccountEmail(it) }.orEmpty()
    val safeDisplay = displayName.trim().takeUnless { CatchupRepository.isPlaceholderAccountEmail(it) }.orEmpty()
    prefs.edit()
      .putString(AppConstants.KEY_ALJAZEERA360_EMAIL, safeEmail)
      .putString(AppConstants.KEY_ALJAZEERA360_DISPLAY_NAME, safeDisplay.ifBlank { safeEmail })
      .putString(AppConstants.KEY_ALJAZEERA360_TOKEN, accessToken.trim())
      .putString(AppConstants.KEY_ALJAZEERA360_COOKIES, cookies.trim())
      .apply()
  }

  fun clear() {
    prefs.edit()
      .remove(AppConstants.KEY_ALJAZEERA360_EMAIL)
      .remove(AppConstants.KEY_ALJAZEERA360_DISPLAY_NAME)
      .remove(AppConstants.KEY_ALJAZEERA360_TOKEN)
      .remove(AppConstants.KEY_ALJAZEERA360_COOKIES)
      .apply()
  }

  fun authHeadersForUrl(url: String): Map<String, String> {
    val isAjOrVesper =
      url.contains("aljazeera", ignoreCase = true) ||
        url.contains("onvesper.com", ignoreCase = true) ||
        url.contains("imggaming.com", ignoreCase = true)
    if (!isAjOrVesper) return emptyMap()
    val map = LinkedHashMap<String, String>()
    val token = getAccessToken()
    if (token.isNotBlank()) {
      map["Authorization"] = if (token.startsWith("Bearer ", ignoreCase = true)) token else "Bearer $token"
    }
    val cookies = getSessionCookies()
    if (cookies.isNotBlank()) {
      map["Cookie"] = cookies
    }
    return map
  }
}

class CatchupRepository(
  context: Context,
  private val client: OkHttpClient,
) {
  val accountStore = AlJazeera360AccountStore(context)

  private val ioClient: OkHttpClient by lazy {
    client.newBuilder()
      .connectTimeout(10, TimeUnit.SECONDS)
      .readTimeout(14, TimeUnit.SECONDS)
      .followRedirects(true)
      .build()
  }

  private val showCache = HashMap<String, List<CatchupShow>>()
  private val episodeCache = HashMap<String, List<CatchupEpisode>>()

  fun getCatchupChannels(): List<CatchupChannelSource> = BUILT_IN_CATCHUP_CHANNELS

  fun getAccountState(): AlJazeera360AccountState = accountStore.loadState()

  fun signOutAlJazeera360(): AlJazeera360AccountState {
    accountStore.clear()
    episodeCache.keys.removeAll { it.startsWith("${CHANNEL_ALJAZEERA}_") }
    return accountStore.loadState()
  }

  fun clearCache() {
    showCache.clear()
    episodeCache.clear()
  }

  fun saveWebViewSession(
    email: String,
    accessToken: String,
    cookies: String,
  ): AlJazeera360AccountState {
    val cleanToken =
      accessToken.trim().removePrefix("Bearer ").removePrefix("bearer ").trim()
    val cleanCookies = cookies.trim()
    val realAuth = cleanToken.isNotBlank() || hasAuthenticatedCookie(cleanCookies)
    if (!realAuth) {
      accountStore.clear()
      return accountStore.loadState()
    }
    val jwtIdentity = if (cleanToken.isNotBlank()) extractEmailFromJwt(cleanToken) else ""
    val cleanEmail =
      email.trim()
        .takeUnless { isPlaceholderAccountEmail(it) }
        .orEmpty()
        .ifBlank { jwtIdentity }
    val display = cleanEmail.ifBlank { "AlJazeera 360" }
    accountStore.saveSession(
      email = cleanEmail,
      displayName = display,
      accessToken = cleanToken,
      cookies = cleanCookies,
    )
    episodeCache.keys.removeAll { it.startsWith("${CHANNEL_ALJAZEERA}_") }
    showCache.remove(CHANNEL_ALJAZEERA)
    return accountStore.loadState()
  }

  suspend fun signInAlJazeera360(
    email: String,
    password: String,
    manualCookieOrToken: String = "",
  ): Result<AlJazeera360AccountState> =
    withContext(Dispatchers.IO) {
      val cleanEmail = email.trim()
      val cleanManual = manualCookieOrToken.trim()
      if (cleanManual.isNotBlank()) {
        val isToken =
          cleanManual.startsWith("Bearer ", ignoreCase = true) ||
            (!cleanManual.contains("=") && cleanManual.length >= 16)
        val token = if (isToken) cleanManual.removePrefix("Bearer ").removePrefix("bearer ").trim() else ""
        val cookie = if (!isToken) cleanManual else ""
        if (token.isBlank() && !hasAuthenticatedCookie(cookie)) {
          return@withContext Result.failure(
            IllegalArgumentException("Provided cookie/token does not contain an authenticated session")
          )
        }
        val jwtIdentity = if (token.isNotBlank()) extractEmailFromJwt(token) else ""
        val resolvedEmail = cleanEmail.ifBlank { jwtIdentity }
        accountStore.saveSession(
          email = resolvedEmail,
          displayName = resolvedEmail.ifBlank { "AlJazeera 360" },
          accessToken = token,
          cookies = cookie,
        )
        episodeCache.keys.removeAll { it.startsWith("${CHANNEL_ALJAZEERA}_") }
        showCache.remove(CHANNEL_ALJAZEERA)
        return@withContext Result.success(accountStore.loadState())
      }

      if (cleanEmail.isBlank() || password.isBlank()) {
        return@withContext Result.failure(IllegalArgumentException("Email and password are required"))
      }

      try {
        val collectedCookies = LinkedHashMap<String, String>()
        var signedInToken = ""
        var resolvedDisplayName = cleanEmail
        var lastHttpError = ""
        val vesperConfig = discoverLiveVesperConfig()

        // Step 1: Primary Al Jazeera 360 Endeavor / Vesper API v2 login ({"id": ..., "secret": ...})
        val vesperPayload =
          JSONObject()
            .put("id", cleanEmail)
            .put("secret", password)
            .toString()
        val loginCandidates =
          listOf(
            "${vesperConfig.apiBase.trimEnd('/')}/api/v2/login",
            "${vesperConfig.apiBase.trimEnd('/')}/api/v3/login",
            VESPER_LOGIN_URL,
          ).distinct()

        for (loginUrl in loginCandidates) {
          val vesperReq =
            Request.Builder()
              .url(loginUrl)
              .post(vesperPayload.toRequestBody("application/json; charset=utf-8".toMediaType()))
              .header("User-Agent", AppConstants.STREAM_USER_AGENT)
              .header("Accept", "application/json, text/plain, */*")
              .header("Content-Type", "application/json")
              .header("Realm", vesperConfig.realm)
              .header("x-api-key", vesperConfig.apiKey)
              .header("x-app-var", vesperConfig.appVar)
              .header("Origin", "https://www.aljazeera360.com")
              .header("Referer", "https://www.aljazeera360.com/")
              .build()

          runCatching {
            ioClient.newCall(vesperReq).execute().use { resp ->
              collectResponseCookies(resp.headers("Set-Cookie"), collectedCookies)
              val body = resp.body?.string().orEmpty()
              val token = extractAccessTokenFromAuthJson(body)
              if (token.isNotBlank()) {
                signedInToken = token
                resolvedDisplayName = extractDisplayNameFromAuthJson(body).ifBlank { cleanEmail }
              } else {
                if (!resp.isSuccessful) {
                  lastHttpError = "HTTP ${resp.code}"
                }
                AppLogger.log("AJ360 Vesper login ($loginUrl) HTTP ${resp.code}: ${body.take(180)}")
              }
            }
          }.onFailure { err ->
            AppLogger.log("AJ360 Vesper login exception: ${err.message}")
          }
          if (signedInToken.isNotBlank()) break
        }

        if (signedInToken.isNotBlank()) {
          val cookieHeader = collectedCookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
          accountStore.saveSession(
            email = cleanEmail,
            displayName = resolvedDisplayName,
            accessToken = signedInToken,
            cookies = cookieHeader,
          )
          episodeCache.keys.removeAll { it.startsWith("${CHANNEL_ALJAZEERA}_") }
          showCache.remove(CHANNEL_ALJAZEERA)
          return@withContext Result.success(accountStore.loadState())
        }

        // Step 2: Fallback discovery & credentials endpoints on aljazeera360.com / id.aljazeera.net
        var discoveredApiBase = "https://www.aljazeera360.com"
        var csrfToken = ""

        listOf("https://www.aljazeera360.com/home", "https://www.aljazeera360.com/ar/login", "https://www.aljazeera360.com/login")
          .forEach { pageUrl ->
            val req =
              Request.Builder()
                .url(pageUrl)
                .header("User-Agent", AppConstants.STREAM_USER_AGENT)
                .header("Referer", "https://www.aljazeera360.com/")
                .build()
            runCatching {
              ioClient.newCall(req).execute().use { resp ->
                collectResponseCookies(resp.headers("Set-Cookie"), collectedCookies)
                val body = resp.body?.string().orEmpty()
                if (body.isNotBlank()) {
                  val apiMatch =
                    Regex("""https?://[a-z0-9.-]*(?:aljazeera|onvesper)[a-z0-9.-]*/api(?:/v\d+)?""", RegexOption.IGNORE_CASE)
                      .find(body)
                  if (apiMatch != null) {
                    discoveredApiBase = apiMatch.value.substringBefore("/api")
                  }
                  val csrfMatch =
                    Regex("""name=["'](?:_csrf|csrfToken|__RequestVerificationToken)["'][^>]*value=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                      .find(body)
                  if (csrfMatch != null) {
                    csrfToken = csrfMatch.groupValues[1]
                  }
                }
              }
            }
          }

        val authJsonEndpoints =
          listOf(
            "$discoveredApiBase/api/v2/login",
            "$discoveredApiBase/api/auth/login",
            "$discoveredApiBase/api/v1/auth/login",
            "$discoveredApiBase/api/v2/auth/login",
            "https://www.aljazeera360.com/api/auth/login",
            "https://www.aljazeera360.com/api/auth/callback/credentials",
            "https://id.aljazeera.net/api/auth/login",
          ).distinct()

        val jsonPayload =
          JSONObject()
            .put("id", cleanEmail)
            .put("secret", password)
            .put("email", cleanEmail)
            .put("username", cleanEmail)
            .put("password", password)
            .apply {
              if (csrfToken.isNotBlank()) put("csrfToken", csrfToken)
            }
            .toString()

        for (endpoint in authJsonEndpoints) {
          val reqBuilder =
            Request.Builder()
              .url(endpoint)
              .post(jsonPayload.toRequestBody("application/json; charset=utf-8".toMediaType()))
              .header("User-Agent", AppConstants.STREAM_USER_AGENT)
              .header("Accept", "application/json, text/plain, */*")
              .header("Origin", "https://www.aljazeera360.com")
              .header("Referer", "https://www.aljazeera360.com/")
          if (endpoint.contains("onvesper.com", ignoreCase = true) ||
            endpoint.contains("imggaming.com", ignoreCase = true)
          ) {
            reqBuilder
              .header("Realm", vesperConfig.realm)
              .header("x-api-key", vesperConfig.apiKey)
              .header("x-app-var", vesperConfig.appVar)
          }
          if (collectedCookies.isNotEmpty()) {
            reqBuilder.header("Cookie", collectedCookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
          }

          val attemptSuccess =
            runCatching {
              ioClient.newCall(reqBuilder.build()).execute().use { resp ->
                collectResponseCookies(resp.headers("Set-Cookie"), collectedCookies)
                val body = resp.body?.string().orEmpty()
                val tokenFromBody = extractAccessTokenFromAuthJson(body)
                if (tokenFromBody.isNotBlank()) {
                  signedInToken = tokenFromBody
                  resolvedDisplayName = extractDisplayNameFromAuthJson(body).ifBlank { cleanEmail }
                  true
                } else {
                  val cookieHeaderNow = collectedCookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
                  if (resp.isSuccessful && hasAuthenticatedCookie(cookieHeaderNow)) {
                    true
                  } else {
                    if (!resp.isSuccessful && lastHttpError.isBlank()) {
                      lastHttpError = "HTTP ${resp.code}"
                    }
                    false
                  }
                }
              }
            }.getOrDefault(false)

          if (attemptSuccess) break
        }

        // Step 3: Form POST fallback if JSON login did not return token/session cookie
        val cookieHeaderMid = collectedCookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
        if (signedInToken.isBlank() && !hasAuthenticatedCookie(cookieHeaderMid)) {
          val formBody =
            FormBody.Builder()
              .add("email", cleanEmail)
              .add("username", cleanEmail)
              .add("password", password)
              .apply {
                if (csrfToken.isNotBlank()) add("csrfToken", csrfToken)
              }
              .build()
          for (formUrl in listOf("https://www.aljazeera360.com/api/auth/callback/credentials", "https://id.aljazeera.net/login")) {
            runCatching {
              val req =
                Request.Builder()
                  .url(formUrl)
                  .post(formBody)
                  .header("User-Agent", AppConstants.STREAM_USER_AGENT)
                  .header("Origin", "https://www.aljazeera360.com")
                  .header("Referer", "https://www.aljazeera360.com/")
                  .build()
              ioClient.newCall(req).execute().use { resp ->
                collectResponseCookies(resp.headers("Set-Cookie"), collectedCookies)
                val body = resp.body?.string().orEmpty()
                val token = extractAccessTokenFromAuthJson(body)
                if (token.isNotBlank()) signedInToken = token
              }
            }
            if (signedInToken.isNotBlank()) break
          }
        }

        val finalCookieHeader = collectedCookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
        val hasSessionCookie = hasAuthenticatedCookie(finalCookieHeader)

        if (signedInToken.isNotBlank() || hasSessionCookie) {
          accountStore.saveSession(
            email = cleanEmail,
            displayName = resolvedDisplayName,
            accessToken = signedInToken,
            cookies = finalCookieHeader,
          )
          episodeCache.keys.removeAll { it.startsWith("${CHANNEL_ALJAZEERA}_") }
          showCache.remove(CHANNEL_ALJAZEERA)
          Result.success(accountStore.loadState())
        } else {
          val errDetail = if (lastHttpError.isNotBlank()) "Auth failed ($lastHttpError)" else "Auth failed"
          Result.failure(IllegalStateException(errDetail))
        }
      } catch (t: Throwable) {
        AppLogger.logError("signInAlJazeera360", t)
        Result.failure(t)
      }
    }

  suspend fun fetchShows(
    channelId: String,
    language: AppLanguage,
    forceRefresh: Boolean = false,
  ): List<CatchupShow> =
    withContext(Dispatchers.IO) {
      if (!forceRefresh) {
        showCache[channelId]?.let { if (it.isNotEmpty()) return@withContext it }
      }

      val curated =
        when (channelId) {
          CHANNEL_ALJAZEERA -> CURATED_ALJAZEERA_SHOWS
          CHANNEL_2M -> CURATED_2M_SHOWS
          else -> emptyList()
        }

      val discovered =
        runCatching {
          when (channelId) {
            CHANNEL_ALJAZEERA -> discoverAlJazeeraShows()
            CHANNEL_2M -> discover2mShows(language)
            else -> emptyList()
          }
        }.getOrDefault(emptyList())

      val merged = LinkedHashMap<String, CatchupShow>()
      curated.forEach { merged[it.id] = it }
      discovered.forEach { show ->
        val normTitle = normalizeShowTitle(show.titleAr.ifBlank { show.titleEn })
        val alreadyExists =
          merged.values.any { existing ->
            normalizeShowTitle(existing.titleAr) == normTitle ||
              normalizeShowTitle(existing.titleEn) == normTitle
          }
        if (!alreadyExists && merged.size < 20) {
          merged[show.id] = show
        }
      }

      val list = merged.values.toList()
      if (list.isNotEmpty()) {
        showCache[channelId] = list
      }
      list
    }

  suspend fun fetchEpisodes(
    channelId: String,
    show: CatchupShow,
    language: AppLanguage,
    sortOrder: CatchupSortOrder = CatchupSortOrder.NEWEST_FIRST,
    forceRefresh: Boolean = false,
  ): List<CatchupEpisode> =
    withContext(Dispatchers.IO) {
      val cacheKey = "${channelId}_${show.id}_${language.code}"
      if (!forceRefresh) {
        episodeCache[cacheKey]?.let { cached ->
          if (cached.isNotEmpty()) return@withContext sortEpisodes(cached, sortOrder)
        }
      }

      val collected =
        when (channelId) {
          CHANNEL_2M -> fetch2mEpisodes(show, language)
          CHANNEL_ALJAZEERA -> fetchAlJazeeraEpisodes(show, language)
          else -> emptyList()
        }

      val cleaned =
        pruneStaleArchiveEpisodes(
          collected
            .filter { it.title.isNotBlank() }
            .distinctBy { ep ->
              ep.youtubeVideoId.ifBlank { ep.dailymotionVideoId.ifBlank { ep.sourcePageUrl.ifBlank { ep.title } } }
            },
        )
      val sorted = sortEpisodes(cleaned, sortOrder).take(30)

      if (sorted.isNotEmpty()) {
        episodeCache[cacheKey] = sorted
      }
      sorted
    }

  suspend fun resolvePlayableEpisodeStream(episode: CatchupEpisode): ResolvedCatchupMedia? =
    withContext(Dispatchers.IO) {
      val extraHeaders = accountStore.authHeadersForUrl(episode.sourcePageUrl)

      // 1) Direct HLS / MP4 already known on episode
      if (episode.directStreamUrl.startsWith("http") && isPlayableMediaUrl(episode.directStreamUrl)) {
        return@withContext ResolvedCatchupMedia(
          episode = episode,
          streamUrl = episode.directStreamUrl,
          customHeaders = extraHeaders,
        )
      }

      // 2) Dailymotion metadata API -> direct .m3u8 or progressive MP4
      if (episode.dailymotionVideoId.isNotBlank()) {
        fetchDailymotionStreamUrls(episode.dailymotionVideoId)?.let { (dmPrimary, dmBackup) ->
          return@withContext ResolvedCatchupMedia(
            episode = episode,
            streamUrl = dmPrimary,
            backupUrl = dmBackup,
            customHeaders = mapOf("Referer" to "https://www.dailymotion.com/", "Origin" to "https://www.dailymotion.com"),
          )
        }
      }

      // 3) Scrape official website page (2m.ma / aljazeera360.com / aljazeera.net)
      var sawAuthGate = false
      if (episode.sourcePageUrl.startsWith("http") && !episode.sourcePageUrl.contains("youtube.com", ignoreCase = true)) {
        val pageResult = fetchPageWithStatus(episode.sourcePageUrl, extraHeaders)
        if (pageResult.httpCode == 401 || pageResult.httpCode == 403) {
          sawAuthGate = true
        }
        val html = pageResult.body
        if (html.isNotBlank()) {
          if (html.contains("loginRequired", ignoreCase = true) ||
            html.contains("sign-in-required", ignoreCase = true) ||
            html.contains("\"requiresAuth\":true", ignoreCase = true)
          ) {
            sawAuthGate = true
          }
          val directUrls = extractDirectVideoUrlsFromHtml(html)
          val bestDirect = directUrls.firstOrNull()
          if (bestDirect != null) {
            return@withContext ResolvedCatchupMedia(
              episode = episode,
              streamUrl = bestDirect,
              backupUrl = directUrls.getOrElse(1) { "" },
              customHeaders = extraHeaders,
            )
          }
          val embeddedDm = extractDailymotionIdsFromHtml(html).firstOrNull()
          if (embeddedDm != null) {
            fetchDailymotionStreamUrls(embeddedDm)?.let { (dmPrimary, dmBackup) ->
              return@withContext ResolvedCatchupMedia(
                episode = episode,
                streamUrl = dmPrimary,
                backupUrl = dmBackup,
                customHeaders = mapOf("Referer" to "https://www.dailymotion.com/", "Origin" to "https://www.dailymotion.com"),
              )
            }
          }
          val embeddedYt = extractYoutubeVideoIdsFromHtml(html).firstOrNull()
          if (embeddedYt != null) {
            resolveYoutubePlayableStreams(embeddedYt)?.let { (primary, backup, ua) ->
              return@withContext ResolvedCatchupMedia(
                episode = episode,
                streamUrl = primary,
                backupUrl = backup,
                customHeaders = buildYoutubePlaybackHeaders(ua),
              )
            }
          }
          // Try Vesper/Dice API playback endpoint if signed in and content/vod ID exists in Next.js HTML
          val token = accountStore.getAccessToken()
          if (token.isNotBlank() && episode.sourcePageUrl.contains("aljazeera360", ignoreCase = true)) {
            resolveVesperContentStream(html, token)?.let { vesperUrl ->
              return@withContext ResolvedCatchupMedia(
                episode = episode,
                streamUrl = vesperUrl,
                customHeaders = extraHeaders,
              )
            }
          }
        }
      }

      // 4) YouTube video ID -> in-app Innertube / HTML streamingData resolution with matching User-Agent
      if (episode.youtubeVideoId.isNotBlank()) {
        resolveYoutubePlayableStreams(episode.youtubeVideoId)?.let { (primary, backup, ua) ->
          return@withContext ResolvedCatchupMedia(
            episode = episode,
            streamUrl = primary,
            backupUrl = backup,
            customHeaders = buildYoutubePlaybackHeaders(ua),
          )
        }
      }

      // 5) Title-based Dailymotion / YouTube fallback for unlinked 2m.ma / aj360 HTML items
      if (episode.title.isNotBlank() && (!sawAuthGate || accountStore.loadState().isSignedIn)) {
        if (episode.channelId == CHANNEL_2M) {
          val dmQuery = URLEncoder.encode(episode.title.take(64), "UTF-8")
          val dmApiUrl =
            "https://api.dailymotion.com/user/2MTV/videos?fields=id,title&search=$dmQuery&sort=recent&limit=5"
          fetchText(dmApiUrl, mapOf("Referer" to "https://www.dailymotion.com/"))?.let { json ->
            val dummyShow =
              CatchupShow(
                id = episode.showId,
                channelId = CHANNEL_2M,
                titleAr = episode.showTitle,
                titleEn = episode.showTitle,
                titleFr = episode.showTitle,
                descriptionAr = "",
                descriptionEn = "",
                descriptionFr = "",
              )
            val dmMatch = parseDailymotionApiVideos(json, CHANNEL_2M, dummyShow).firstOrNull()
            if (dmMatch != null) {
              fetchDailymotionStreamUrls(dmMatch.dailymotionVideoId)?.let { (dmPrimary, dmBackup) ->
                return@withContext ResolvedCatchupMedia(
                  episode = episode,
                  streamUrl = dmPrimary,
                  backupUrl = dmBackup,
                  customHeaders = mapOf("Referer" to "https://www.dailymotion.com/", "Origin" to "https://www.dailymotion.com"),
                )
              }
            }
          }
        }
        val ytQuery =
          if (episode.channelId == CHANNEL_2M) "2M TV ${episode.title.take(64)}"
          else "الجزيرة ${episode.title.take(64)}"
        val dummyShow =
          CatchupShow(
            id = episode.showId,
            channelId = episode.channelId,
            titleAr = episode.showTitle,
            titleEn = episode.showTitle,
            titleFr = episode.showTitle,
            descriptionAr = "",
            descriptionEn = "",
            descriptionFr = "",
          )
        val ytMatches =
          fetchYoutubeEpisodesForQuery(
            channelId = episode.channelId,
            show = dummyShow,
            query = ytQuery,
            filter2mChannel = episode.channelId == CHANNEL_2M,
          )
        for (candidate in ytMatches.take(3)) {
          if (candidate.youtubeVideoId.isNotBlank()) {
            resolveYoutubePlayableStreams(candidate.youtubeVideoId)?.let { (primary, backup, ua) ->
              return@withContext ResolvedCatchupMedia(
                episode = episode,
                streamUrl = primary,
                backupUrl = backup,
                customHeaders = buildYoutubePlaybackHeaders(ua),
              )
            }
          }
        }
      }

      if (sawAuthGate && episode.channelId == CHANNEL_ALJAZEERA && !accountStore.loadState().isSignedIn) {
        return@withContext ResolvedCatchupMedia(
          episode = episode,
          streamUrl = "",
          authRequired = true,
        )
      }

      null
    }

  private fun discoverLiveVesperConfig(): VesperClientConfig {
    val defaultCfg =
      VesperClientConfig(
        apiBase = "https://web.api.onvesper.com",
        apiKey = VESPER_API_KEY,
        realm = VESPER_REALM,
        appVar = VESPER_APP_VAR,
      )
    var bestApiBase = defaultCfg.apiBase
    var bestApiKey = defaultCfg.apiKey
    var bestRealm = defaultCfg.realm
    var bestAppVar = defaultCfg.appVar
    val chunkUrls = LinkedHashSet<String>()

    for (pageUrl in listOf("https://www.aljazeera360.com/login", "https://www.aljazeera360.com/ar/login")) {
      val html = fetchText(pageUrl) ?: continue
      extractVesperConfigFromScriptOrHtml(html)?.let { cfg ->
        if (cfg.apiBase.isNotBlank()) bestApiBase = cfg.apiBase
        if (cfg.apiKey.isNotBlank()) bestApiKey = cfg.apiKey
        if (cfg.realm.isNotBlank()) bestRealm = cfg.realm
        if (cfg.appVar.isNotBlank()) bestAppVar = cfg.appVar
      }
      Regex("""src=["']((?:https?://[^"']+)?/_next/static/chunks/[^"']+\.js(?:\?[^"']*)?)["']""", RegexOption.IGNORE_CASE)
        .findAll(html)
        .map { it.groupValues[1] }
        .forEach { src ->
          val full = if (src.startsWith("http")) src else "https://www.aljazeera360.com$src"
          chunkUrls.add(full)
        }
      if (chunkUrls.isNotEmpty()) break
    }

    val prioritizedChunks =
      chunkUrls.sortedBy { u ->
        when {
          u.contains("login", ignoreCase = true) || u.contains("app", ignoreCase = true) -> 0
          u.contains("layout", ignoreCase = true) || u.contains("main", ignoreCase = true) -> 1
          else -> 2
        }
      }.take(5)

    for (chunkUrl in prioritizedChunks) {
      val js = fetchText(chunkUrl) ?: continue
      extractVesperConfigFromScriptOrHtml(js)?.let { cfg ->
        if (cfg.apiBase.isNotBlank()) bestApiBase = cfg.apiBase
        if (cfg.apiKey.isNotBlank()) bestApiKey = cfg.apiKey
        if (cfg.realm.isNotBlank()) bestRealm = cfg.realm
        if (cfg.appVar.isNotBlank()) bestAppVar = cfg.appVar
      }
    }
    return VesperClientConfig(
      apiBase = bestApiBase,
      apiKey = bestApiKey,
      realm = bestRealm,
      appVar = bestAppVar,
    )
  }

  private fun resolveVesperContentStream(html: String, token: String): String? {
    val vodIdMatch =
      Regex(""""(?:vodId|id|videoId|contentId)"\s*:\s*"?(\d{4,10})"?""").find(html)?.groupValues?.get(1)
        ?: return null
    val cfg = discoverLiveVesperConfig()
    val base = cfg.apiBase.trimEnd('/')
    for (endpoint in listOf(
      "$base/api/v4/content/vod/$vodIdMatch?include_playback_details=URL",
      "$base/api/v3/content/vod/$vodIdMatch?include_playback_details=URL",
      "$base/api/v2/content/vod/$vodIdMatch?include_playback_details=URL",
    )) {
      val req =
        Request.Builder()
          .url(endpoint)
          .header("User-Agent", AppConstants.STREAM_USER_AGENT)
          .header("Accept", "application/json")
          .header("Authorization", "Bearer $token")
          .header("Realm", cfg.realm)
          .header("x-api-key", cfg.apiKey)
          .header("x-app-var", cfg.appVar)
          .header("Origin", "https://www.aljazeera360.com")
          .header("Referer", "https://www.aljazeera360.com/")
          .build()
      val url =
        runCatching {
          ioClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            extractDirectVideoUrlsFromHtml(resp.body?.string().orEmpty()).firstOrNull()
          }
        }.getOrNull()
      if (!url.isNullOrBlank()) return url
    }
    return null
  }

  private fun discoverAlJazeeraShows(): List<CatchupShow> {
    val found = mutableListOf<CatchupShow>()
    listOf(ALJAZEERA360_HOME, ALJAZEERA_PROGRAMS_URL).forEach { url ->
      val body = fetchText(url, accountStore.authHeadersForUrl(url)) ?: return@forEach
      found.addAll(parseAlJazeera360ShowsFromHtml(body, url))
    }
    return found
  }

  private fun discover2mShows(language: AppLanguage): List<CatchupShow> {
    val found = mutableListOf<CatchupShow>()
    val urls =
      if (language == AppLanguage.FRENCH) {
        listOf(M2_REPLAY_FR_URL, M2_REPLAY_AR_URL)
      } else {
        listOf(M2_REPLAY_AR_URL, M2_REPLAY_FR_URL)
      }
    urls.forEach { url ->
      val body = fetchText(url) ?: return@forEach
      found.addAll(parse2mShowsFromHtml(body))
    }
    return found
  }

  private fun fetch2mEpisodes(show: CatchupShow, language: AppLanguage): List<CatchupEpisode> {
    val results = mutableListOf<CatchupEpisode>()

    // Source A: Official 2MTV Dailymotion API sorted newest-first (most reliable playback)
    val dmQuery = URLEncoder.encode(show.queryHint.ifBlank { show.titleAr }, "UTF-8")
    val dmApiUrl =
      "https://api.dailymotion.com/user/2MTV/videos?fields=id,title,created_time,duration,thumbnail_480_url,description&search=$dmQuery&sort=recent&limit=20"
    fetchText(dmApiUrl, mapOf("Referer" to "https://www.dailymotion.com/"))?.let { json ->
      results.addAll(parseDailymotionApiVideos(json, CHANNEL_2M, show))
    }

    // Source B: Official 2MTV YouTube channel RSS + newest-first search feed
    val ytSearchQuery = "2M TV ${show.queryHint.ifBlank { show.titleAr }}"
    results.addAll(fetchYoutubeEpisodesForQuery(CHANNEL_2M, show, ytSearchQuery, filter2mChannel = true))
    val rssEpisodes = fetchYoutubeRssFeed(CHANNEL_2M, show, YOUTUBE_2M_CHANNEL_ID)
    val matchingRss = rssEpisodes.filter { doesTitleMatchShow(it.title, show) }
    results.addAll(matchingRss)

    // Source C: Direct 2m.ma show page & replay HTML/API endpoints (playable items first)
    val candidatePages =
      buildList {
        if (show.pageUrl.isNotBlank()) add(show.pageUrl)
        add(if (language == AppLanguage.FRENCH) M2_REPLAY_FR_URL else M2_REPLAY_AR_URL)
        add(M2_REPLAY_AR_URL)
        add(M2_REPLAY_FR_URL)
      }.distinct()

    val htmlDirectPlayable = mutableListOf<CatchupEpisode>()
    val htmlLinkFallback = mutableListOf<CatchupEpisode>()
    candidatePages.forEach { pageUrl ->
      val html = fetchText(pageUrl) ?: return@forEach
      val parsed = parse2mReplayHtml(html, show, pageUrl)
      parsed.forEach { ep ->
        if (ep.directStreamUrl.isNotBlank() || ep.dailymotionVideoId.isNotBlank() || ep.youtubeVideoId.isNotBlank()) {
          htmlDirectPlayable.add(ep)
        } else {
          htmlLinkFallback.add(ep)
        }
      }
    }
    results.addAll(htmlDirectPlayable)
    if (results.isEmpty()) {
      results.addAll(htmlLinkFallback)
      results.addAll(rssEpisodes)
    }

    return results
  }

  private fun fetchAlJazeeraEpisodes(show: CatchupShow, language: AppLanguage): List<CatchupEpisode> {
    val results = mutableListOf<CatchupEpisode>()
    val encodedQuery = URLEncoder.encode(show.titleAr.ifBlank { show.titleEn }, "UTF-8")

    // Source A: Al Jazeera 360 official pages / search / Next.js JSON with user session cookies/token
    val aj360Pages =
      buildList {
        if (show.pageUrl.isNotBlank()) add(show.pageUrl)
        add("https://www.aljazeera360.com/search?q=$encodedQuery")
        add("https://www.aljazeera360.com/ar/search?q=$encodedQuery")
        add(ALJAZEERA360_HOME)
        add("https://www.aljazeera.net/programs")
      }.distinct()

    aj360Pages.forEach { url ->
      val headers = accountStore.authHeadersForUrl(url)
      val body = fetchText(url, headers) ?: return@forEach
      val parsed = parseAlJazeera360Episodes(body, show, url)
      results.addAll(parsed)
    }

    // Source B: Official Al Jazeera Arabic YouTube Playlist (if known) or Channel Search + RSS
    if (show.youtubePlaylistId.isNotBlank()) {
      results.addAll(fetchYoutubePlaylistRss(CHANNEL_ALJAZEERA, show, show.youtubePlaylistId))
    }

    val searchQuery = "الجزيرة ${show.queryHint.ifBlank { show.titleAr }}"
    results.addAll(fetchYoutubeEpisodesForQuery(CHANNEL_ALJAZEERA, show, searchQuery, filter2mChannel = false))
    val ajRss = fetchYoutubeRssFeed(CHANNEL_ALJAZEERA, show, YOUTUBE_AJ_CHANNEL_ID)
    results.addAll(ajRss.filter { doesTitleMatchShow(it.title, show) })

    if (results.isEmpty()) {
      results.addAll(ajRss)
    }

    return results
  }

  private fun fetchYoutubeEpisodesForQuery(
    channelId: String,
    show: CatchupShow,
    query: String,
    filter2mChannel: Boolean,
  ): List<CatchupEpisode> {
    val encoded = URLEncoder.encode(query, "UTF-8")
    // Global YouTube search sorted by Upload Date (sp=CAI%253D) brings newest episodes first
    val uploadDateSortedUrl = "https://www.youtube.com/results?search_query=$encoded&sp=CAI%253D"
    val sortedHtml = fetchText(uploadDateSortedUrl, mapOf("Referer" to "https://www.youtube.com/"))
    val sortedParsed =
      if (!sortedHtml.isNullOrBlank()) parseYoutubeSearchHtml(sortedHtml, channelId, show) else emptyList()

    val channelSearchUrl =
      if (filter2mChannel) {
        "https://www.youtube.com/@2mtv/search?query=$encoded"
      } else {
        "https://www.youtube.com/@aljazeera/search?query=$encoded"
      }
    val channelHtml = fetchText(channelSearchUrl, mapOf("Referer" to "https://www.youtube.com/"))
    val channelParsed =
      if (!channelHtml.isNullOrBlank()) parseYoutubeSearchHtml(channelHtml, channelId, show) else emptyList()

    return (sortedParsed + channelParsed).distinctBy { it.youtubeVideoId }
  }

  private fun fetchYoutubePlaylistRss(
    channelId: String,
    show: CatchupShow,
    playlistId: String,
  ): List<CatchupEpisode> {
    val url = "https://www.youtube.com/feeds/videos.xml?playlist_id=$playlistId"
    val xml = fetchText(url, mapOf("Referer" to "https://www.youtube.com/")) ?: return emptyList()
    return parseYoutubeRssEntries(xml, channelId, show)
  }

  private fun fetchYoutubeRssFeed(
    channelId: String,
    show: CatchupShow,
    ytChannelId: String,
  ): List<CatchupEpisode> {
    val url = "https://www.youtube.com/feeds/videos.xml?channel_id=$ytChannelId"
    val xml = fetchText(url, mapOf("Referer" to "https://www.youtube.com/")) ?: return emptyList()
    return parseYoutubeRssEntries(xml, channelId, show)
  }

  private fun resolveYoutubePlayableStreams(videoId: String): Triple<String, String, String>? {
    // Attempt 1: YouTube Innertube clients yielding direct MP4/HLS without JS cipher decryption
    // IMPORTANT: Keep exact Innertube User-Agent for ExoPlayer requests to avoid googlevideo 403!
    val iosPayload =
      """{"context":{"client":{"clientName":"IOS","clientVersion":"19.45.4","deviceMake":"Apple","deviceModel":"iPhone16,2","osName":"iPhone","osVersion":"18.1.0","hl":"ar","gl":"MA"}},"videoId":"$videoId","contentCheckOk":true,"racyCheckOk":true}"""
    val vrPayload =
      """{"context":{"client":{"clientName":"ANDROID_VR","clientVersion":"1.60.19","deviceMake":"Oculus","deviceModel":"Quest 3","osName":"Android","osVersion":"12L","androidSdkVersion":32,"hl":"ar","gl":"MA"}},"videoId":"$videoId","contentCheckOk":true,"racyCheckOk":true}"""
    val androidPayload =
      """{"context":{"client":{"clientName":"ANDROID","clientVersion":"19.44.38","deviceMake":"Google","deviceModel":"Pixel 8","osName":"Android","osVersion":"14","androidSdkVersion":34,"hl":"ar","gl":"MA"}},"videoId":"$videoId","contentCheckOk":true,"racyCheckOk":true}"""
    val tvEmbedPayload =
      """{"context":{"client":{"clientName":"TVHTML5_SIMPLY_EMBEDDED_PLAYER","clientVersion":"2.0","clientScreen":"EMBED","hl":"ar","gl":"MA"},"thirdParty":{"embedUrl":"https://www.2m.ma/"}},"videoId":"$videoId","contentCheckOk":true,"racyCheckOk":true}"""

    data class InnertubeSpec(
      val clientIdNum: String,
      val clientVersion: String,
      val userAgent: String,
      val payload: String,
    )

    val clients =
      listOf(
        InnertubeSpec(
          clientIdNum = "5",
          clientVersion = "19.45.4",
          userAgent = "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X)",
          payload = iosPayload,
        ),
        InnertubeSpec(
          clientIdNum = "28",
          clientVersion = "1.60.19",
          userAgent = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
          payload = vrPayload,
        ),
        InnertubeSpec(
          clientIdNum = "3",
          clientVersion = "19.44.38",
          userAgent = "com.google.android.youtube/19.44.38 (Linux; U; Android 14; Pixel 8) gzip",
          payload = androidPayload,
        ),
        InnertubeSpec(
          clientIdNum = "85",
          clientVersion = "2.0",
          userAgent = AppConstants.STREAM_USER_AGENT,
          payload = tvEmbedPayload,
        ),
      )

    for (spec in clients) {
      val req =
        Request.Builder()
          .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
          .post(spec.payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
          .header("User-Agent", spec.userAgent)
          .header("X-YouTube-Client-Name", spec.clientIdNum)
          .header("X-YouTube-Client-Version", spec.clientVersion)
          .header("Content-Type", "application/json")
          .header("Origin", "https://www.youtube.com")
          .header("Referer", "https://www.youtube.com/")
          .build()

      val resolved =
        runCatching {
          ioClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            extractYoutubeStreamUrlsFromPlayerResponse(resp.body?.string().orEmpty())
          }
        }.getOrNull()

      if (resolved != null) {
        return Triple(resolved.first, resolved.second, spec.userAgent)
      }
    }

    // Attempt 2: Direct watch page & embed HTML ytInitialPlayerResponse extraction
    for (ytPageUrl in listOf("https://www.youtube.com/watch?v=$videoId", "https://www.youtube.com/embed/$videoId")) {
      val watchHtml = fetchText(ytPageUrl, mapOf("Referer" to "https://www.youtube.com/"))
      if (!watchHtml.isNullOrBlank()) {
        val fromHtml = extractYoutubeStreamUrlsFromPlayerResponse(watchHtml)
        if (fromHtml != null) {
          return Triple(fromHtml.first, fromHtml.second, AppConstants.STREAM_USER_AGENT)
        }
      }
    }
    return null
  }

  private fun fetchDailymotionStreamUrls(videoId: String): Pair<String, String>? {
    val embedUrls =
      listOf(
        "https://www.dailymotion.com/player/metadata/video/$videoId?embedder=https%3A%2F%2Fwww.2m.ma%2F&locale=ar",
        "https://www.dailymotion.com/player/metadata/video/$videoId",
      )
    for (url in embedUrls) {
      val json =
        fetchText(
          url,
          mapOf("Referer" to "https://www.dailymotion.com/", "Origin" to "https://www.dailymotion.com"),
        ) ?: continue
      val resolved = extractDailymotionPlayableStreams(json)
      if (resolved != null) return resolved
    }
    return null
  }

  private data class PageFetchResult(val httpCode: Int, val body: String)

  private fun fetchPageWithStatus(
    url: String,
    extraHeaders: Map<String, String> = emptyMap(),
  ): PageFetchResult {
    return try {
      val builder =
        Request.Builder()
          .url(url)
          .header("User-Agent", AppConstants.STREAM_USER_AGENT)
          .header("Accept", "text/html,application/xhtml+xml,application/json,*/*")
      extraHeaders.forEach { (k, v) -> builder.header(k, v) }
      ioClient.newCall(builder.build()).execute().use { resp ->
        PageFetchResult(resp.code, resp.body?.string().orEmpty())
      }
    } catch (t: Throwable) {
      AppLogger.log("Catchup fetch failed ($url): ${t.message}")
      PageFetchResult(0, "")
    }
  }

  private fun fetchText(
    url: String,
    extraHeaders: Map<String, String> = emptyMap(),
  ): String? {
    val res = fetchPageWithStatus(url, extraHeaders)
    return if (res.httpCode in 200..299 && res.body.isNotBlank()) res.body else null
  }

  companion object {
    const val CHANNEL_ALJAZEERA = "aj_news"
    const val CHANNEL_2M = "ma_2m"

    private const val ALJAZEERA360_HOME = "https://www.aljazeera360.com/home"
    private const val ALJAZEERA_PROGRAMS_URL = "https://www.aljazeera.net/programs"
    private const val M2_REPLAY_AR_URL = "https://www.2m.ma/ar/replay"
    private const val M2_REPLAY_FR_URL = "https://www.2m.ma/fr/replay"

    private const val VESPER_LOGIN_URL = "https://web.api.onvesper.com/api/v2/login"
    private const val VESPER_REALM = "dce.aljazeera"
    private const val VESPER_API_KEY = "857a1e5d-e35e-4fdf-805b-a87b6f8364bf"
    private const val VESPER_APP_VAR = "6.60.0"

    private const val YOUTUBE_AJ_CHANNEL_ID = "UCfiwzLy-8yKzIbsmZTzxDgw"
    private const val YOUTUBE_2M_CHANNEL_ID = "UClozwh5URilIQpDFeXch8qw"
    private const val ARCHIVE_CUTOFF_2023_MS = 1672531200000L // 2023-01-01T00:00:00Z

    val BUILT_IN_CATCHUP_CHANNELS: List<CatchupChannelSource> =
      listOf(
        CatchupChannelSource(
          id = CHANNEL_ALJAZEERA,
          nameAr = "الجزيرة الإخبارية",
          nameEn = "Al Jazeera News",
          nameFr = "Al Jazeera",
          subtitleAr = "aljazeera360.com • أشهر البرامج ونشرات الأخبار",
          subtitleEn = "aljazeera360.com • Flagship programs & bulletins",
          subtitleFr = "aljazeera360.com • Émissions phares & journaux",
          websiteDomain = "aljazeera360.com",
          logoUrl = "https://upload.wikimedia.org/wikipedia/ar/thumb/7/71/Aljazeera.svg/240px-Aljazeera.svg.png",
          requiresAccountSettings = true,
        ),
        CatchupChannelSource(
          id = CHANNEL_2M,
          nameAr = "دوزيم 2M",
          nameEn = "2M TV Maroc",
          nameFr = "2M Maroc",
          subtitleAr = "2m.ma • برامج ونشرات القناة الثانية",
          subtitleEn = "2m.ma • 2M TV replay shows & news",
          subtitleFr = "2m.ma • Replay 2M et journaux",
          websiteDomain = "2m.ma",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/2M_TV_logo.png?width=320",
          requiresAccountSettings = false,
        ),
      )

    val CURATED_ALJAZEERA_SHOWS: List<CatchupShow> =
      listOf(
        CatchupShow(
          id = "aj_opposite_direction",
          channelId = CHANNEL_ALJAZEERA,
          titleAr = "الاتجاه المعاكس",
          titleEn = "The Opposite Direction",
          titleFr = "La Direction Opposée",
          descriptionAr = "البرنامج الحواري الأسبوعي الأشهر مع فيصل القاسم لمناقشة القضايا الساخنة.",
          descriptionEn = "Flagship weekly debate program tackling major regional and global issues.",
          descriptionFr = "Le grand débat hebdomadaire sur l'actualité politique et sociale.",
          pageUrl = "https://www.aljazeera360.com/ar/show/the-opposite-direction",
          queryHint = "الاتجاه المعاكس",
        ),
        CatchupShow(
          id = "aj_witness_history",
          channelId = CHANNEL_ALJAZEERA,
          titleAr = "شاهد على العصر",
          titleEn = "Witness to History",
          titleFr = "Témoin de l'Histoire",
          descriptionAr = "شهادات تاريخية وسياسية حصرية لصناع القرار مع أحمد منصور.",
          descriptionEn = "In-depth historical interviews with political figures and witnesses.",
          descriptionFr = "Entretiens historiques exclusifs avec des témoins et décideurs.",
          pageUrl = "https://www.aljazeera360.com/ar/show/witness-on-history",
          queryHint = "شاهد على العصر",
        ),
        CatchupShow(
          id = "aj_behind_news",
          channelId = CHANNEL_ALJAZEERA,
          titleAr = "ما وراء الخبر",
          titleEn = "Behind the News",
          titleFr = "Derrière l'Info",
          descriptionAr = "قراءة تحليلية يومية معمقة لخلفيات وأبعاد أهم حدث في اليوم.",
          descriptionEn = "Daily analytical breakdown of the top headline story.",
          descriptionFr = "Analyse quotidienne approfondie du fait marquant du jour.",
          pageUrl = "https://www.aljazeera360.com/ar/show/behind-the-news",
          queryHint = "ما وراء الخبر",
        ),
        CatchupShow(
          id = "aj_without_limits",
          channelId = CHANNEL_ALJAZEERA,
          titleAr = "بلا حدود",
          titleEn = "Without Limits",
          titleFr = "Sans Limites",
          descriptionAr = "حوارات مباشرة مع شخصيات قيادية ومفكرين حول قضايا الساعة.",
          descriptionEn = "Live interviews with leaders and thinkers on pressing events.",
          descriptionFr = "Grands entretiens en direct avec des leaders et penseurs.",
          pageUrl = "https://www.aljazeera360.com/ar/show/without-limits",
          queryHint = "بلا حدود",
        ),
        CatchupShow(
          id = "aj_fawq_sulta",
          channelId = CHANNEL_ALJAZEERA,
          titleAr = "فوق السلطة",
          titleEn = "Fawq Al Sulta",
          titleFr = "Fawq Al Sulta",
          descriptionAr = "برنامج نقدي ساخر يتناول أبرز الأحداث الإعلامية والسياسية الأسبوعية.",
          descriptionEn = "Weekly satirical review of regional media and politics.",
          descriptionFr = "Revue hebdomadaire satirique de la presse et de la politique.",
          pageUrl = "https://www.aljazeera360.com/ar/show/fawq-al-sulta",
          queryHint = "فوق السلطة",
        ),
        CatchupShow(
          id = "aj_mutahari",
          channelId = CHANNEL_ALJAZEERA,
          titleAr = "المتحري",
          titleEn = "The Investigator",
          titleFr = "L'Enquêteur",
          descriptionAr = "تحقيقات استقصائية وملفات خاصة تكشف كواليس الأحداث.",
          descriptionEn = "Investigative documentary series uncovering hidden files.",
          descriptionFr = "Enquêtes d'investigation et dossiers exclusifs.",
          pageUrl = "https://www.aljazeera360.com/ar/show/the-investigator",
          queryHint = "المتحري",
        ),
        CatchupShow(
          id = "aj_news_harvest",
          channelId = CHANNEL_ALJAZEERA,
          titleAr = "نشرات الأخبار والحصاد",
          titleEn = "News Bulletins & Harvest",
          titleFr = "Journaux & Récolte Info",
          descriptionAr = "أحدث نشرات الأخبار وحصاد اليوم والتقارير الميدانية الكاملة.",
          descriptionEn = "Latest Al Jazeera news bulletins, daily harvest, and field reports.",
          descriptionFr = "Les derniers journaux télévisés et reportages d'Al Jazeera.",
          pageUrl = "https://www.aljazeera.net/news",
          queryHint = "نشرة الأخبار حصاد الجزيرة",
        ),
        CatchupShow(
          id = "aj_this_morning",
          channelId = CHANNEL_ALJAZEERA,
          titleAr = "الجزيرة هذا الصباح",
          titleEn = "Al Jazeera This Morning",
          titleFr = "Al Jazeera Ce Matin",
          descriptionAr = "المجلة الصباحية الشاملة للثقافة والتكنولوجيا والأخبار الخفيفة.",
          descriptionEn = "Morning magazine covering culture, science, society, and headlines.",
          descriptionFr = "Magazine matinal entre culture, société et actualités.",
          pageUrl = "https://www.aljazeera360.com/ar/show/this-morning",
          queryHint = "الجزيرة هذا الصباح",
        ),
        CatchupShow(
          id = "aj_sirri_lilghaya",
          channelId = CHANNEL_ALJAZEERA,
          titleAr = "سري للغاية",
          titleEn = "Top Secret",
          titleFr = "Top Secret",
          descriptionAr = "تحقيقات وثائقية استقصائية شهيرة مع يسري فودة.",
          descriptionEn = "Classic investigative documentaries uncovering major stories.",
          descriptionFr = "Série documentaire d'investigation emblématique.",
          pageUrl = "https://www.aljazeera360.com/ar/show/top-secret",
          queryHint = "سري للغاية",
        ),
      )

    val CURATED_2M_SHOWS: List<CatchupShow> =
      listOf(
        CatchupShow(
          id = "2m_news_jt",
          channelId = CHANNEL_2M,
          titleAr = "نشرات الأخبار (الظهيرة والمسائية)",
          titleEn = "2M News Bulletins (JT)",
          titleFr = "Journaux Télévisés 2M",
          descriptionAr = "نشرة الظهيرة، النشرة المسائية بالعربية، و Le JT بالفرنسية من دوزيم.",
          descriptionEn = "2M Arabic midday/evening news and French JT bulletins.",
          descriptionFr = "Les éditions d'information 2M en arabe et en français.",
          pageUrl = "https://www.2m.ma/ar/news",
          queryHint = "نشرة الأخبار",
        ),
        CatchupShow(
          id = "2m_mokhtafoun",
          channelId = CHANNEL_2M,
          titleAr = "مختفون",
          titleEn = "Mokhtafoun",
          titleFr = "Mokhtafoun",
          descriptionAr = "البرنامج الاجتماعي الإنساني الشهير للبحث عن المفقودين ولمّ شمل العائلات.",
          descriptionEn = "Human-interest social program helping reunite missing family members.",
          descriptionFr = "Émission sociale dédiée à la recherche de personnes disparues.",
          pageUrl = "https://www.2m.ma/ar/replay",
          queryHint = "مختفون",
        ),
        CatchupShow(
          id = "2m_masrah_jarima",
          channelId = CHANNEL_2M,
          titleAr = "مسرح الجريمة",
          titleEn = "Masrah Al Jarima",
          titleFr = "Scène de Crime",
          descriptionAr = "تحقيقات أمنية وقضائية تروي تفاصيل حل أعقد القضايا في المغرب.",
          descriptionEn = "Documentary investigations into solved criminal cases in Morocco.",
          descriptionFr = "Enquêtes policières et judiciaires au Maroc.",
          pageUrl = "https://www.2m.ma/ar/replay",
          queryHint = "مسرح الجريمة",
        ),
        CatchupShow(
          id = "2m_rachid_show",
          channelId = CHANNEL_2M,
          titleAr = "رشيد شو",
          titleEn = "Rachid Show",
          titleFr = "Rachid Show",
          descriptionAr = "البرنامج الترفيهي الأسبوعي مع رشيد العلالي ونجوم الفن والرياضة.",
          descriptionEn = "Popular Moroccan late-night talk show hosted by Rachid Allali.",
          descriptionFr = "Le talk-show hebdomadaire de divertissement sur 2M.",
          pageUrl = "https://www.2m.ma/ar/replay",
          queryHint = "رشيد شو",
        ),
        CatchupShow(
          id = "2m_sabahiyat",
          channelId = CHANNEL_2M,
          titleAr = "صباحيات 2M",
          titleEn = "Sabahiyat 2M",
          titleFr = "Sabahiyat 2M",
          descriptionAr = "مجلة الأسرة والمطبخ والصحة ونصائح الحياة اليومية.",
          descriptionEn = "Daily family, cooking, health, and lifestyle morning show.",
          descriptionFr = "Magazine matinal famille, cuisine et bien-être.",
          pageUrl = "https://www.2m.ma/ar/replay",
          queryHint = "صباحيات",
        ),
        CatchupShow(
          id = "2m_grand_angle",
          channelId = CHANNEL_2M,
          titleAr = "مباشرة معكم / Grand Angle",
          titleEn = "Direct Debate & Grand Angle",
          titleFr = "Grand Angle & Débats",
          descriptionAr = "نقاشات سياسية واقتصادية ومجتمعية ووثائقيات دوزيم الخاصة.",
          descriptionEn = "Political, economic, and societal debates and 2M special documentaries.",
          descriptionFr = "Débats de société, économie et documentaires spéciaux de 2M.",
          pageUrl = "https://www.2m.ma/fr/replay",
          queryHint = "مباشرة معكم",
        ),
      )

    internal data class VesperClientConfig(
      val apiBase: String,
      val apiKey: String,
      val realm: String,
      val appVar: String,
    )

    private val PLACEHOLDER_EMAILS =
      setOf("aljazeera 360 web session", "aljazeera 360 session", "aljazeera 360")

    private val NON_AUTH_COOKIE_KEYS =
      setOf(
        "__cf_bm",
        "cf_clearance",
        "__cflb",
        "_cfuvid",
        "_ga",
        "_gid",
        "_gat",
        "_fbp",
        "optanonconsent",
        "optanonalertboxclosed",
        "euconsent-v2",
        "awsalb",
        "awsalbcors",
        "locale",
        "lang",
        "next-i18next",
        "i18n_redirected",
        "theme",
        "__next_preview_data",
      )

    internal fun isPlaceholderAccountEmail(email: String): Boolean =
      email.trim().lowercase(Locale.US) in PLACEHOLDER_EMAILS

    internal fun hasAuthenticatedCookie(cookies: String): Boolean {
      if (cookies.isBlank()) return false
      return cookies.split(";").any { part ->
        val trimmed = part.trim()
        val eqIdx = trimmed.indexOf('=')
        if (eqIdx <= 0) return@any false
        val name = trimmed.substring(0, eqIdx).trim().lowercase(Locale.US)
        val value = trimmed.substring(eqIdx + 1).trim()
        if (name.isEmpty() || value.isEmpty() || value.equals("deleted", ignoreCase = true) || value.equals("null", ignoreCase = true)) {
          return@any false
        }
        if (name in NON_AUTH_COOKIE_KEYS || name.startsWith("_ga") || name.startsWith("cf_")) {
          return@any false
        }
        name.contains("session") ||
          name.contains("token") ||
          name.contains("auth") ||
          name.contains("jwt") ||
          name.contains("dice") ||
          name.contains("vesper") ||
          name.contains("aj360") ||
          name.contains("credential") ||
          name.contains("logged") ||
          name == "sid" ||
          name.endsWith("_sid") ||
          name.endsWith(".sid")
      }
    }

    internal fun extractEmailFromJwt(token: String): String {
      val clean = token.trim().removePrefix("Bearer ").removePrefix("bearer ").trim()
      val parts = clean.split(".")
      if (parts.size < 2) return ""
      return runCatching {
        val b64 = parts[1].replace('-', '+').replace('_', '/')
        val padded = b64 + "=".repeat((4 - b64.length % 4) % 4)
        val decoded = String(java.util.Base64.getDecoder().decode(padded), Charsets.UTF_8)
        val emailMatch =
          Regex(""""(?:email|preferred_username|user_email|upn)"\s*:\s*"([^"@]+@[^"]+)"""", RegexOption.IGNORE_CASE)
            .find(decoded)?.groupValues?.get(1).orEmpty()
        if (emailMatch.isNotBlank()) return@runCatching emailMatch
        val sub = Regex(""""sub"\s*:\s*"([^"]+@[^"]+)"""").find(decoded)?.groupValues?.get(1).orEmpty()
        sub
      }.getOrDefault("")
    }

    internal fun extractVesperConfigFromScriptOrHtml(content: String): VesperClientConfig? {
      if (content.isBlank()) return null
      val apiBase =
        Regex("""https?://[a-z0-9.-]*(?:onvesper\.com|imggaming\.com|diceplatform\.com)""", RegexOption.IGNORE_CASE)
          .find(content)?.value?.trimEnd('/').orEmpty()
      val apiKey =
        Regex(
          """(?:["']?x-api-key["']?|apiKey|API_KEY|vesperApiKey|diceApiKey)\s*[:=]\s*["']([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})["']""",
          RegexOption.IGNORE_CASE,
        ).find(content)?.groupValues?.get(1).orEmpty()
      val realm =
        Regex(
          """(?:["']?Realm["']?|realm)\s*[:=]\s*["'](dce\.[a-z0-9._-]+|aljazeera[a-z0-9._-]*)["']""",
          RegexOption.IGNORE_CASE,
        ).find(content)?.groupValues?.get(1).orEmpty()
      val appVar =
        Regex(
          """(?:["']?x-app-var["']?|appVar|appVersion)\s*[:=]\s*["'](\d+\.\d+\.\d+)["']""",
          RegexOption.IGNORE_CASE,
        ).find(content)?.groupValues?.get(1).orEmpty()

      if (apiBase.isBlank() && apiKey.isBlank() && realm.isBlank() && appVar.isBlank()) return null
      return VesperClientConfig(apiBase = apiBase, apiKey = apiKey, realm = realm, appVar = appVar)
    }

    internal fun buildYoutubePlaybackHeaders(userAgent: String): Map<String, String> =
      mapOf(
        "User-Agent" to userAgent.ifBlank { AppConstants.STREAM_USER_AGENT },
        "Referer" to "https://www.youtube.com/",
        "Origin" to "https://www.youtube.com",
      )

    internal fun extractDailymotionPlayableStreams(jsonString: String): Pair<String, String>? {
      if (jsonString.isBlank()) return null
      val hls = com.example.player.NewsStreamResolver.extractDailymotionHlsFromMetadataJson(jsonString)
      val mp4s = LinkedHashSet<String>()
      val parsedMp4 =
        runCatching {
          val root = JSONObject(jsonString)
          val qualities = root.optJSONObject("qualities") ?: return@runCatching emptyList()
          val out = LinkedHashSet<String>()
          listOf("720", "480", "380", "240", "1080").forEach { q ->
            val arr = qualities.optJSONArray(q) ?: return@forEach
            for (i in 0 until arr.length()) {
              val item = arr.optJSONObject(i) ?: continue
              val type = item.optString("type", "").lowercase(Locale.US)
              val url = unescapeText(item.optString("url", "")).trim()
              if (url.startsWith("http") && (type.contains("mp4") || url.contains(".mp4", ignoreCase = true))) {
                out.add(url)
              }
            }
          }
          out.toList()
        }
      if (parsedMp4.isSuccess) {
        mp4s.addAll(parsedMp4.getOrDefault(emptyList()))
      } else {
        Regex("""\{[^{}]*"type"\s*:\s*"video\\/mp4"[^{}]*\}""", RegexOption.IGNORE_CASE)
          .findAll(jsonString)
          .forEach { m ->
            Regex(""""url"\s*:\s*"([^"]+)"""").find(m.value)?.groupValues?.get(1)?.let { raw ->
              val u = unescapeText(raw).trim()
              if (u.startsWith("http")) mp4s.add(u)
            }
          }
        Regex("""https?://[^\s"'<>\\]+\.mp4(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)
          .findAll(unescapeText(jsonString))
          .forEach { m -> mp4s.add(m.value.trimEnd(',', ';', '\'', '"', ')')) }
      }
      val all = (hls + mp4s).distinct()
      val primary = all.firstOrNull() ?: return null
      val backup = all.getOrElse(1) { "" }
      return primary to backup
    }

    internal fun unescapeText(raw: String): String =
      raw
        .replace("\\/", "/")
        .replace("\\u002F", "/", ignoreCase = true)
        .replace("\\u0026", "&", ignoreCase = true)
        .replace("\\u003A", ":", ignoreCase = true)
        .replace("\\\"", "\"")
        .replace("&amp;", "&", ignoreCase = true)
        .replace("&quot;", "\"", ignoreCase = true)
        .replace("&#39;", "'", ignoreCase = true)
        .replace("&lt;", "<", ignoreCase = true)
        .replace("&gt;", ">", ignoreCase = true)

    private fun normalizeShowTitle(title: String): String =
      title.lowercase(Locale.US).replace(Regex("""[^\p{L}\p{N}]"""), "")

    internal fun extractAccessTokenFromAuthJson(json: String): String {
      if (json.isBlank()) return ""
      val tokenKeys =
        listOf(
          "authorisationToken",
          "authorizationToken",
          "accessToken",
          "access_token",
          "token",
          "jwt",
          "id_token",
        )
      val parsed =
        runCatching {
          val obj = JSONObject(json)
          tokenKeys.firstNotNullOfOrNull { key ->
            obj.optString(key, "").trim().takeIf { it.isNotBlank() }
          }
            ?: obj.optJSONObject("data")?.let { dataObj ->
              tokenKeys.firstNotNullOfOrNull { key ->
                dataObj.optString(key, "").trim().takeIf { it.isNotBlank() }
              }
            }
        }.getOrNull()
      if (!parsed.isNullOrBlank()) return parsed

      val regex =
        Regex(
          """"(?:authorisationToken|authorizationToken|accessToken|access_token|token|jwt|id_token)"\s*:\s*"([^"]{12,})"""",
          RegexOption.IGNORE_CASE,
        )
      return regex.find(json)?.groupValues?.get(1).orEmpty()
    }

    private fun extractDisplayNameFromAuthJson(json: String): String {
      val regex = Regex(""""(?:name|displayName|fullName)"\s*:\s*"([^"]+)"""", RegexOption.IGNORE_CASE)
      return regex.find(json)?.groupValues?.get(1).orEmpty()
    }

    private fun collectResponseCookies(setCookies: List<String>, target: MutableMap<String, String>) {
      setCookies.forEach { header ->
        val pair = header.substringBefore(";").trim()
        val eqIdx = pair.indexOf('=')
        if (eqIdx > 0) {
          val name = pair.substring(0, eqIdx).trim()
          val value = pair.substring(eqIdx + 1).trim()
          if (name.isNotBlank() && value.isNotBlank() && !value.equals("deleted", ignoreCase = true)) {
            target[name] = value
          }
        }
      }
    }

    private fun isPlayableMediaUrl(url: String): Boolean {
      val lower = url.lowercase(Locale.US)
      return (lower.startsWith("http://") || lower.startsWith("https://")) &&
        (lower.contains(".m3u8") || lower.contains(".mp4") || lower.contains("googlevideo.com/videoplayback"))
    }

    internal fun extractDirectVideoUrlsFromHtml(html: String): List<String> {
      if (html.isBlank()) return emptyList()
      val unescaped = unescapeText(html)
      val found = LinkedHashSet<String>()
      val mediaRegex =
        Regex("""https?://[^\s"'<>\\]+\.(?:m3u8|mp4)(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)
      mediaRegex.findAll(unescaped).forEach { m ->
        val url = m.value.trimEnd(',', ';', '\'', '"', ')')
        if (!url.contains(".mp3", ignoreCase = true) && !url.contains("preview_empty", ignoreCase = true)) {
          found.add(url)
        }
      }
      return found.toList()
    }

    internal fun extractDailymotionIdsFromHtml(html: String): List<String> {
      if (html.isBlank()) return emptyList()
      val unescaped = unescapeText(html)
      val dmRegex =
        Regex(
          """(?:dailymotion\.com/(?:embed/)?video/|geo\.dailymotion\.com/player[^"']*[?&]video=|dai\.ly/)([a-z0-9]{5,12})""",
          RegexOption.IGNORE_CASE,
        )
      return dmRegex.findAll(unescaped).map { it.groupValues[1] }.distinct().toList()
    }

    internal fun extractYoutubeVideoIdsFromHtml(html: String): List<String> {
      if (html.isBlank()) return emptyList()
      val unescaped = unescapeText(html)
      val ytRegex =
        Regex(
          """(?:youtube\.com/(?:watch\?v=|embed/|shorts/)|youtu\.be/)([a-zA-Z0-9_-]{11})""",
          RegexOption.IGNORE_CASE,
        )
      return ytRegex.findAll(unescaped).map { it.groupValues[1] }.distinct().toList()
    }

    internal fun extractYoutubeStreamUrlsFromPlayerResponse(rawText: String): Pair<String, String>? {
      if (rawText.isBlank()) return null
      val unescaped = unescapeText(rawText)
      val hlsMatch =
        Regex(""""hlsManifestUrl"\s*:\s*"([^"]+)"""", RegexOption.IGNORE_CASE).find(unescaped)
      val hlsUrl = hlsMatch?.groupValues?.get(1)?.trim().orEmpty()

      // Look for muxed progressive MP4 streams inside adaptive/formats blocks
      val urlRegex = Regex(""""url"\s*:\s*"(https://[^"]*googlevideo\.com/videoplayback[^"]+)"""")
      val directMp4s =
        urlRegex.findAll(unescaped)
          .map { it.groupValues[1].trim() }
          .filter { url ->
            !url.contains("mime=audio", ignoreCase = true) &&
              (url.contains("itag=22") || url.contains("itag=18") || url.contains("mime=video%2Fmp4") || url.contains("mime=video/mp4"))
          }
          .distinct()
          .toList()

      val bestDirectMp4 =
        directMp4s.firstOrNull { it.contains("itag=22") }
          ?: directMp4s.firstOrNull { it.contains("itag=18") }
          ?: directMp4s.firstOrNull()

      return when {
        hlsUrl.startsWith("http") -> hlsUrl to bestDirectMp4.orEmpty()
        !bestDirectMp4.isNullOrBlank() -> bestDirectMp4 to directMp4s.getOrElse(1) { "" }
        else -> null
      }
    }

    internal fun parse2mShowsFromHtml(html: String): List<CatchupShow> {
      if (html.isBlank()) return emptyList()
      val unescaped = unescapeText(html)
      val results = mutableListOf<CatchupShow>()
      val linkRegex =
        Regex("""<a[^>]+href=["'](/(?:ar|fr)/emission[^"']+|https?://(?:www\.)?2m\.ma/(?:ar|fr)/emission[^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
      linkRegex.findAll(unescaped).forEachIndexed { idx, match ->
        val href = match.groupValues[1].trim()
        val rawTitle = match.groupValues[2].replace(Regex("<[^>]+>"), " ").replace(Regex("""\s+"""), " ").trim()
        if (rawTitle.length >= 3) {
          val fullUrl = if (href.startsWith("http")) href else "https://www.2m.ma$href"
          results.add(
            CatchupShow(
              id = "2m_disc_${href.hashCode()}_$idx",
              channelId = CHANNEL_2M,
              titleAr = rawTitle,
              titleEn = rawTitle,
              titleFr = rawTitle,
              descriptionAr = "برنامج من شبكة دوزيم 2M",
              descriptionEn = "2M TV Replay Program",
              descriptionFr = "Émission Replay 2M",
              pageUrl = fullUrl,
              queryHint = rawTitle,
            )
          )
        }
      }
      return results.distinctBy { normalizeShowTitle(it.titleAr) }
    }

    internal fun parse2mReplayHtml(
      html: String,
      show: CatchupShow,
      basePageUrl: String,
    ): List<CatchupEpisode> {
      if (html.isBlank()) return emptyList()
      val unescaped = unescapeText(html)
      val results = mutableListOf<CatchupEpisode>()

      // 1) JSON-LD / NextJS / embedded JSON video cards
      val blockRegex = Regex("""\{[^{}]{0,900}"(?:title|name)"\s*:\s*"([^"]{4,140})"[^{}]{0,900}\}""")
      blockRegex.findAll(unescaped).forEachIndexed { idx, match ->
        val block = match.value
        if (block.length < 25) return@forEachIndexed
        val title = match.groupValues[1].trim()
        if (title.isBlank()) return@forEachIndexed
        val mediaUrl =
          Regex("""https?://[^\s"']+\.(?:m3u8|mp4)(?:\?[^\s"']*)?""").find(block)?.value.orEmpty()
        val dmId =
          Regex("""(?:dailymotion\.com/(?:embed/)?video/|dailymotion_?id["'\s:=]+|videoId["'\s:=]+)([a-z0-9]{5,12})""", RegexOption.IGNORE_CASE)
            .find(block)?.groupValues?.get(1).orEmpty()
        val ytId =
          Regex("""(?:youtube\.com/watch\?v=|youtu\.be/)([a-zA-Z0-9_-]{11})""").find(block)?.groupValues?.get(1).orEmpty()
        val pageSlug =
          Regex(""""(?:url|slug|link|permalink)"\s*:\s*"([^"]+)"""").find(block)?.groupValues?.get(1).orEmpty()
        val dateStr =
          Regex(""""(?:date|publishedAt|createdAt|uploadDate|created_time)"\s*:\s*"([^"]{6,30})"""")
            .find(block)?.groupValues?.get(1)?.take(10).orEmpty()
        val descStr =
          Regex(""""(?:description|summary|excerpt)"\s*:\s*"([^"]{4,260})"""")
            .find(block)?.groupValues?.get(1).orEmpty()

        val matchesShow =
          doesTitleMatchShow(title, show) ||
            show.id == "2m_news_jt" && (title.contains("JT", ignoreCase = true) || title.contains("الظهيرة") || title.contains("المسائية"))
        if ((mediaUrl.isNotBlank() || dmId.isNotBlank() || ytId.isNotBlank()) && (matchesShow || pageSlug.isNotBlank())) {
          val fullPageUrl =
            when {
              pageSlug.startsWith("http") -> pageSlug
              pageSlug.startsWith("/") -> "https://www.2m.ma$pageSlug"
              else -> basePageUrl
            }
          results.add(
            CatchupEpisode(
              id = "2m_json_${show.id}_$idx",
              channelId = CHANNEL_2M,
              showId = show.id,
              showTitle = show.titleAr.ifBlank { show.titleEn },
              title = title,
              publishedDate = dateStr,
              publishedTimestampMs = parsePublishedTimestampMs(dateStr),
              description = descStr.ifBlank { show.descriptionAr },
              sourcePageUrl = fullPageUrl,
              directStreamUrl = mediaUrl,
              dailymotionVideoId = dmId,
              youtubeVideoId = ytId,
            )
          )
        }
      }

      // 2) Direct video/replay anchors on 2m.ma HTML
      val anchorRegex =
        Regex("""<a[^>]+href=["']([^"']*(?:/video/|/replay/|/news/|dailymotion\.com|youtu)[^"']*)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
      anchorRegex.findAll(unescaped).forEachIndexed { idx, match ->
        val href = match.groupValues[1].trim()
        val rawTitle = match.groupValues[2].replace(Regex("<[^>]+>"), " ").replace(Regex("""\s+"""), " ").trim()
        if (rawTitle.length >= 6 && doesTitleMatchShow(rawTitle, show)) {
          val fullUrl = if (href.startsWith("http")) href else "https://www.2m.ma${if (href.startsWith("/")) href else "/$href"}"
          val dmId = extractDailymotionIdsFromHtml(fullUrl).firstOrNull().orEmpty()
          val ytId = extractYoutubeVideoIdsFromHtml(fullUrl).firstOrNull().orEmpty()
          results.add(
            CatchupEpisode(
              id = "2m_html_${show.id}_$idx",
              channelId = CHANNEL_2M,
              showId = show.id,
              showTitle = show.titleAr.ifBlank { show.titleEn },
              title = rawTitle,
              publishedDate = "",
              description = show.descriptionAr,
              sourcePageUrl = fullUrl,
              dailymotionVideoId = dmId,
              youtubeVideoId = ytId,
            )
          )
        }
      }

      return results
    }

    internal fun parseAlJazeera360ShowsFromHtml(html: String, baseUrl: String): List<CatchupShow> {
      if (html.isBlank()) return emptyList()
      val unescaped = unescapeText(html)
      val results = mutableListOf<CatchupShow>()
      val showBlockRegex =
        Regex("""<a[^>]+href=["']([^"']*(?:/show/|/programs/|/program/)[^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
      val domain = if (baseUrl.contains("aljazeera360")) "https://www.aljazeera360.com" else "https://www.aljazeera.net"

      showBlockRegex.findAll(unescaped).forEachIndexed { idx, match ->
        val href = match.groupValues[1].trim()
        val rawText = match.groupValues[2].replace(Regex("<[^>]+>"), " ").replace(Regex("""\s+"""), " ").trim()
        if (rawText.length in 3..70 && !rawText.contains("http")) {
          val fullUrl = if (href.startsWith("http")) href else "$domain${if (href.startsWith("/")) href else "/$href"}"
          results.add(
            CatchupShow(
              id = "aj_disc_${href.hashCode()}_$idx",
              channelId = CHANNEL_ALJAZEERA,
              titleAr = rawText,
              titleEn = rawText,
              titleFr = rawText,
              descriptionAr = "برنامج من شبكة الجزيرة الإعلامية",
              descriptionEn = "Al Jazeera Media Network program",
              descriptionFr = "Émission du réseau Al Jazeera",
              pageUrl = fullUrl,
              queryHint = rawText,
            )
          )
        }
      }
      return results.distinctBy { normalizeShowTitle(it.titleAr) }
    }

    internal fun parseAlJazeera360Episodes(
      html: String,
      show: CatchupShow,
      baseUrl: String,
    ): List<CatchupEpisode> {
      if (html.isBlank()) return emptyList()
      val unescaped = unescapeText(html)
      val results = mutableListOf<CatchupEpisode>()
      val domain = if (baseUrl.contains("aljazeera360")) "https://www.aljazeera360.com" else "https://www.aljazeera.net"

      // Parse Next.js __NEXT_DATA__ or JSON objects embedded in Al Jazeera 360 / AlJazeera.net
      val nextDataMatch =
        Regex("""<script[^>]+id=["']__NEXT_DATA__["'][^>]*>(.*?)</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
          .find(html)
      val jsonBlob = nextDataMatch?.groupValues?.get(1) ?: unescaped
      val itemRegex = Regex("""\{[^{}]{0,1200}"title"\s*:\s*"([^"]{5,160})"[^{}]{0,1200}\}""")
      itemRegex.findAll(jsonBlob).forEachIndexed { idx, match ->
        val block = match.value
        if (block.length < 25) return@forEachIndexed
        val title = unescapeText(match.groupValues[1]).trim()
        if (title.isBlank() || title.startsWith("http")) return@forEachIndexed
        val streamUrl = extractDirectVideoUrlsFromHtml(block).firstOrNull().orEmpty()
        val ytId =
          Regex("""(?:youtubeId|videoId)["'\s:=]+([a-zA-Z0-9_-]{11})""").find(block)?.groupValues?.get(1).orEmpty()
        val slug =
          Regex(""""(?:slug|url|link|webUrl)"\s*:\s*"([^"]+)"""").find(block)?.groupValues?.get(1).orEmpty()
        val date =
          Regex(""""(?:publishedAt|publishDate|date|createdAt)"\s*:\s*"([^"]{6,30})"""")
            .find(block)?.groupValues?.get(1)?.take(10).orEmpty()
        val duration =
          Regex(""""duration"\s*:\s*"?([0-9:]{2,10})"?""").find(block)?.groupValues?.get(1).orEmpty()
        val thumb =
          Regex("""https?://[^\s"']+\.(?:jpg|jpeg|png|webp)(?:\?[^\s"']*)?""", RegexOption.IGNORE_CASE)
            .find(block)?.value.orEmpty()
        val desc =
          Regex(""""(?:description|excerpt|summary)"\s*:\s*"([^"]{6,240})"""")
            .find(block)?.groupValues?.get(1)?.let { unescapeText(it) }.orEmpty()

        if ((streamUrl.isNotBlank() || ytId.isNotBlank() || slug.isNotBlank()) &&
          (doesTitleMatchShow(title, show) || baseUrl.contains("/show/"))
        ) {
          val pageUrl =
            when {
              slug.startsWith("http") -> slug
              slug.startsWith("/") -> "$domain$slug"
              slug.isNotBlank() -> "$domain/ar/watch/$slug"
              else -> baseUrl
            }
          results.add(
            CatchupEpisode(
              id = "aj_360_${show.id}_$idx",
              channelId = CHANNEL_ALJAZEERA,
              showId = show.id,
              showTitle = show.titleAr.ifBlank { show.titleEn },
              title = title,
              publishedDate = date,
              publishedTimestampMs = parsePublishedTimestampMs(date),
              durationText = formatDurationIfSeconds(duration),
              description = desc.ifBlank { show.descriptionAr },
              thumbnailUrl = thumb,
              sourcePageUrl = pageUrl,
              directStreamUrl = streamUrl,
              youtubeVideoId = ytId,
            )
          )
        }
      }
      return results
    }

    internal fun parseDailymotionApiVideos(
      jsonString: String,
      channelId: String,
      show: CatchupShow,
    ): List<CatchupEpisode> {
      if (jsonString.isBlank()) return emptyList()
      val results = mutableListOf<CatchupEpisode>()
      val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }

      val parsedViaOrgJson =
        runCatching {
          val obj = JSONObject(jsonString)
          val list: JSONArray = obj.optJSONArray("list") ?: return@runCatching emptyList()
          for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val id = item.optString("id", "").trim()
            val title = item.optString("title", "").trim()
            if (id.isBlank() || title.isBlank()) continue
            val createdSec = item.optLong("created_time", 0L)
            val timestampMs = if (createdSec > 0L) createdSec * 1000L else 0L
            val dateStr = if (createdSec > 0L) dateFmt.format(Date(timestampMs)) else ""
            val durationSec = item.optInt("duration", 0)
            val thumb = item.optString("thumbnail_480_url", "")
            val desc = item.optString("description", "").trim().take(240)
            results.add(
              CatchupEpisode(
                id = "dm_${id}",
                channelId = channelId,
                showId = show.id,
                showTitle = show.titleAr.ifBlank { show.titleEn },
                title = title,
                publishedDate = dateStr,
                publishedTimestampMs = timestampMs,
                durationText = formatSecondsToClock(durationSec),
                description = desc.ifBlank { show.descriptionAr },
                thumbnailUrl = thumb,
                sourcePageUrl = "https://www.dailymotion.com/video/$id",
                dailymotionVideoId = id,
              )
            )
          }
          results
        }
      if (parsedViaOrgJson.isSuccess && results.isNotEmpty()) return results

      // JVM unit test fallback parser when org.json is stubbed
      val blockRegex = Regex("""\{[^{}]*"id"\s*:\s*"([a-z0-9]{5,12})"[^{}]*\}""", RegexOption.IGNORE_CASE)
      blockRegex.findAll(unescapeText(jsonString)).forEach { m ->
        val block = m.value
        val id = m.groupValues[1]
        val title =
          Regex(""""title"\s*:\s*"([^"]+)"""").find(block)?.groupValues?.get(1)?.trim().orEmpty()
        if (title.isBlank()) return@forEach
        val createdSec =
          Regex(""""created_time"\s*:\s*(\d+)""").find(block)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val timestampMs = if (createdSec > 0L) createdSec * 1000L else 0L
        val dateStr = if (createdSec > 0L) dateFmt.format(Date(timestampMs)) else ""
        results.add(
          CatchupEpisode(
            id = "dm_$id",
            channelId = channelId,
            showId = show.id,
            showTitle = show.titleAr.ifBlank { show.titleEn },
            title = title,
            publishedDate = dateStr,
            publishedTimestampMs = timestampMs,
            description = show.descriptionAr,
            sourcePageUrl = "https://www.dailymotion.com/video/$id",
            dailymotionVideoId = id,
          )
        )
      }
      return results
    }

    internal fun parseYoutubeRssEntries(
      xml: String,
      channelId: String,
      show: CatchupShow,
    ): List<CatchupEpisode> {
      if (xml.isBlank()) return emptyList()
      val results = mutableListOf<CatchupEpisode>()
      val entryRegex = Regex("""<entry>(.*?)</entry>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
      entryRegex.findAll(xml).forEach { match ->
        val entry = match.groupValues[1]
        val vidId = Regex("""<yt:videoId>([^<]+)</yt:videoId>""").find(entry)?.groupValues?.get(1)?.trim().orEmpty()
        val title = Regex("""<title>([^<]+)</title>""").find(entry)?.groupValues?.get(1)?.let { unescapeText(it) }?.trim().orEmpty()
        val published = Regex("""<published>([^<]+)</published>""").find(entry)?.groupValues?.get(1)?.take(10).orEmpty()
        val thumb = Regex("""<media:thumbnail[^>]+url=["']([^"']+)["']""").find(entry)?.groupValues?.get(1).orEmpty()
        val desc = Regex("""<media:description>(.*?)</media:description>""", RegexOption.DOT_MATCHES_ALL)
          .find(entry)?.groupValues?.get(1)?.let { unescapeText(it) }?.trim()?.take(240).orEmpty()

        if (vidId.isNotBlank() && title.isNotBlank()) {
          results.add(
            CatchupEpisode(
              id = "yt_$vidId",
              channelId = channelId,
              showId = show.id,
              showTitle = show.titleAr.ifBlank { show.titleEn },
              title = title,
              publishedDate = published,
              publishedTimestampMs = parsePublishedTimestampMs(published),
              description = desc.ifBlank { show.descriptionAr },
              thumbnailUrl = thumb.ifBlank { "https://i.ytimg.com/vi/$vidId/hqdefault.jpg" },
              sourcePageUrl = "https://www.youtube.com/watch?v=$vidId",
              youtubeVideoId = vidId,
            )
          )
        }
      }
      return results
    }

    internal fun parseYoutubeSearchHtml(
      html: String,
      channelId: String,
      show: CatchupShow,
    ): List<CatchupEpisode> {
      if (html.isBlank()) return emptyList()
      val results = mutableListOf<CatchupEpisode>()
      val videoBlockRegex =
        Regex(""""videoRenderer":\{"videoId":"([a-zA-Z0-9_-]{11})".*?"title":\{"runs":\[\{"text":"([^"]{4,180})"\}""")
      videoBlockRegex.findAll(html).forEach { m ->
        val vidId = m.groupValues[1]
        val title = unescapeText(m.groupValues[2]).trim()
        val tailStart = m.range.last
        val tail = html.substring(tailStart, minOf(html.length, tailStart + 1400))
        val dateText =
          Regex(""""publishedTimeText":\{"simpleText":"([^"]{2,40})"\}""").find(tail)?.groupValues?.get(1).orEmpty()
        val lengthText =
          Regex(""""lengthText":\{[^}]*"simpleText":"([0-9:]{3,10})"\}""").find(tail)?.groupValues?.get(1).orEmpty()
        val snippet =
          Regex(""""detailedMetadataSnippets":\[\{"snippetText":\{"runs":\[\{"text":"([^"]{5,220})"\}""")
            .find(tail)?.groupValues?.get(1)?.let { unescapeText(it) }.orEmpty()

        results.add(
          CatchupEpisode(
            id = "yt_$vidId",
            channelId = channelId,
            showId = show.id,
            showTitle = show.titleAr.ifBlank { show.titleEn },
            title = title,
            publishedDate = dateText,
            publishedTimestampMs = parsePublishedTimestampMs(dateText),
            durationText = lengthText,
            description = snippet.ifBlank { show.descriptionAr },
            thumbnailUrl = "https://i.ytimg.com/vi/$vidId/hqdefault.jpg",
            sourcePageUrl = "https://www.youtube.com/watch?v=$vidId",
            youtubeVideoId = vidId,
          )
        )
      }
      return results.distinctBy { it.youtubeVideoId }
    }

    internal fun parsePublishedTimestampMs(
      raw: String,
      nowMillis: Long = System.currentTimeMillis(),
    ): Long {
      val clean = raw.trim()
      if (clean.isBlank()) return 0L

      // Pure numeric epoch timestamp (seconds or millis)
      if (clean.all { it.isDigit() } && clean.length in 9..13) {
        val num = clean.toLongOrNull() ?: return 0L
        return if (clean.length <= 10) num * 1000L else num
      }

      // Structured date formats (ISO, yyyy-MM-dd, dd/MM/yyyy, etc.)
      val isoFormats =
        listOf(
          "yyyy-MM-dd'T'HH:mm:ss'Z'",
          "yyyy-MM-dd'T'HH:mm:ssXXX",
          "yyyy-MM-dd HH:mm:ss",
          "yyyy-MM-dd",
          "yyyy/MM/dd",
          "dd/MM/yyyy",
          "dd-MM-yyyy",
        )
      val prefix = clean.take(25)
      for (pattern in isoFormats) {
        runCatching {
          val sdf =
            SimpleDateFormat(pattern, Locale.US).apply {
              isLenient = false
              timeZone = TimeZone.getTimeZone("UTC")
            }
          val parsed = sdf.parse(if (pattern.length <= 10) clean.take(10) else prefix)
          if (parsed != null) return parsed.time
        }
      }

      // Relative time strings in English, Arabic, and French
      val lower = clean.lowercase(Locale.US)
      val numMatch = Regex("""(\d+)""").find(lower)?.groupValues?.get(1)?.toLongOrNull() ?: 1L
      val dayMs = 86_400_000L
      return when {
        lower.contains("minute") || lower.contains("دقيق") || lower.contains("دقائق") ->
          (nowMillis - numMatch * 60_000L).coerceAtLeast(1L)
        lower.contains("ساعتين") -> (nowMillis - 2L * 3_600_000L).coerceAtLeast(1L)
        lower.contains("hour") || lower.contains("heure") || lower.contains("ساع") ->
          (nowMillis - numMatch * 3_600_000L).coerceAtLeast(1L)
        lower.contains("يومين") -> (nowMillis - 2L * dayMs).coerceAtLeast(1L)
        lower.contains("day") || lower.contains("jour") || lower.contains("يوم") || lower.contains("أيام") || lower.contains("ايام") ->
          (nowMillis - numMatch * dayMs).coerceAtLeast(1L)
        lower.contains("أسبوعين") || lower.contains("اسبوعين") ->
          (nowMillis - 14L * dayMs).coerceAtLeast(1L)
        lower.contains("week") || lower.contains("semaine") || lower.contains("أسبوع") || lower.contains("اسبوع") || lower.contains("أسابيع") ->
          (nowMillis - numMatch * 7L * dayMs).coerceAtLeast(1L)
        lower.contains("شهرين") -> (nowMillis - 60L * dayMs).coerceAtLeast(1L)
        lower.contains("month") || lower.contains("mois") || lower.contains("شهر") || lower.contains("أشهر") || lower.contains("اشهر") ->
          (nowMillis - numMatch * 30L * dayMs).coerceAtLeast(1L)
        lower.contains("سنتين") || lower.contains("عامين") ->
          (nowMillis - 730L * dayMs).coerceAtLeast(1L)
        lower.contains("year") || lower.contains("an") || lower.contains("سن") || lower.contains("عام") ->
          (nowMillis - numMatch * 365L * dayMs).coerceAtLeast(1L)
        else -> 0L
      }
    }

    internal fun pruneStaleArchiveEpisodes(episodes: List<CatchupEpisode>): List<CatchupEpisode> {
      if (episodes.size <= 1) return episodes
      val hasModernEpisode = episodes.any { it.publishedTimestampMs >= ARCHIVE_CUTOFF_2023_MS }
      if (!hasModernEpisode) return episodes
      return episodes.filterNot { ep ->
        ep.dailymotionVideoId.isNotBlank() &&
          ep.publishedTimestampMs in 1L until ARCHIVE_CUTOFF_2023_MS
      }
    }

    internal fun sortEpisodes(
      episodes: List<CatchupEpisode>,
      sortOrder: CatchupSortOrder,
    ): List<CatchupEpisode> {
      val withTimestamps =
        episodes.map { ep ->
          if (ep.publishedTimestampMs > 0L) ep
          else ep.copy(publishedTimestampMs = parsePublishedTimestampMs(ep.publishedDate))
        }
      val dated = withTimestamps.filter { it.publishedTimestampMs > 0L }
      val undated = withTimestamps.filter { it.publishedTimestampMs <= 0L }
      val sortedDated =
        when (sortOrder) {
          CatchupSortOrder.NEWEST_FIRST -> dated.sortedByDescending { it.publishedTimestampMs }
          CatchupSortOrder.OLDEST_FIRST -> dated.sortedBy { it.publishedTimestampMs }
        }
      return sortedDated + undated
    }

    private fun doesTitleMatchShow(title: String, show: CatchupShow): Boolean {
      val keywords =
        listOf(show.titleAr, show.titleEn, show.titleFr, show.queryHint)
          .filter { it.isNotBlank() }
          .flatMap { it.split(" ", "/", "-") }
          .map { it.trim().lowercase(Locale.US) }
          .filter { it.length >= 3 }
          .distinct()
      if (keywords.isEmpty()) return true
      val lowerTitle = title.lowercase(Locale.US)
      return keywords.any { lowerTitle.contains(it) }
    }

    private fun formatDurationIfSeconds(raw: String): String {
      if (raw.isBlank()) return ""
      if (raw.contains(":")) return raw
      val secs = raw.toIntOrNull() ?: return ""
      return formatSecondsToClock(secs)
    }

    private fun formatSecondsToClock(totalSec: Int): String {
      if (totalSec <= 0) return ""
      val hours = totalSec / 3600
      val mins = (totalSec % 3600) / 60
      val secs = totalSec % 60
      return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
      } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
      }
    }
  }
}
