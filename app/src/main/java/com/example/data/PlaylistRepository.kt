package com.example.data

import android.content.Context
import android.util.Xml
import com.example.BuildConfig
import com.example.R
import com.example.config.AppConstants
import com.example.i18n.AppLanguage
import com.example.i18n.AppStringsProvider
import com.example.model.Channel
import com.example.model.ChannelEpg
import com.example.model.DpadUpDownAction
import com.example.model.EpgProgram
import com.example.model.EpgTimeZoneMode
import com.example.model.OkButtonAction
import com.example.model.PlaylistData
import com.example.model.PlaylistSource
import com.example.model.RemotePreferences
import com.example.network.ChannelSourceOverride
import com.example.network.DohProvider
import com.example.network.NetworkPreferences
import com.example.network.NetworkProxyMode
import com.example.network.NetworkRuntimeConfig
import com.example.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

class PlaylistRepository(private val context: Context) {

  data class StartupSnapshot(
    val language: AppLanguage,
    val remotePreferences: RemotePreferences,
    val networkPreferences: NetworkPreferences,
    val epgTimeZoneMode: EpgTimeZoneMode = EpgTimeZoneMode.MOROCCO,
    val themeMode: com.example.model.AppThemeMode = com.example.model.AppThemeMode.DEFAULT,
    val playlistSources: List<PlaylistSource>,
    val activeSource: PlaylistSource,
    val playlistData: PlaylistData,
    val favorites: Set<String>,
    val lastChannelId: String?,
    val selectedCategory: String = com.example.ui.CategoryKeys.ALL,
  )

  private val prefs by lazy {
    context.getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)
  }

  private val httpClient: OkHttpClient by lazy {
    com.example.App.sharedClient(context)
  }

  // --- Language Preferences ---

  fun getLanguage(): AppLanguage =
    try {
      AppLanguage.fromCode(prefs.getString(AppConstants.KEY_APP_LANGUAGE, AppLanguage.ENGLISH.code))
    } catch (t: Throwable) {
      AppLogger.logError("getLanguage", t)
      AppLanguage.ENGLISH
    }

  fun saveLanguage(language: AppLanguage) {
    try {
      prefs.edit().putString(AppConstants.KEY_APP_LANGUAGE, language.code).apply()
    } catch (t: Throwable) {
      AppLogger.logError("saveLanguage", t)
    }
  }

  // --- Remote Control Preferences ---

  fun getRemotePreferences(): RemotePreferences =
    try {
      val rawTimeout =
        prefs.getInt(AppConstants.KEY_OSD_TIMEOUT_SECONDS, AppConstants.DEFAULT_OSD_TIMEOUT_SECONDS)
      RemotePreferences(
        upDownAction =
          DpadUpDownAction.fromKey(
            prefs.getString(AppConstants.KEY_DPAD_UPDOWN_MODE, DpadUpDownAction.PREV_NEXT.key)
          ),
        okAction =
          OkButtonAction.fromKey(
            prefs.getString(AppConstants.KEY_OK_BUTTON_ACTION, OkButtonAction.SHOW_INFO_BAR.key)
          ),
        osdTimeoutSeconds = if (rawTimeout <= 0) 0 else rawTimeout.coerceIn(3, 30),
        uiFocusSoundEnabled = prefs.getBoolean(AppConstants.KEY_UI_FOCUS_SOUND_ENABLED, true),
        showPlayerTopIcons = prefs.getBoolean(AppConstants.KEY_SHOW_PLAYER_TOP_ICONS, true),
      )
    } catch (t: Throwable) {
      AppLogger.logError("getRemotePreferences", t)
      RemotePreferences()
    }

  fun saveRemotePreferences(remotePrefs: RemotePreferences) {
    try {
      val cleanTimeout =
        if (remotePrefs.osdTimeoutSeconds <= 0) 0
        else remotePrefs.osdTimeoutSeconds.coerceIn(3, 30)
      prefs
        .edit()
        .putString(AppConstants.KEY_DPAD_UPDOWN_MODE, remotePrefs.upDownAction.key)
        .putString(AppConstants.KEY_OK_BUTTON_ACTION, remotePrefs.okAction.key)
        .putInt(AppConstants.KEY_OSD_TIMEOUT_SECONDS, cleanTimeout)
        .putBoolean(AppConstants.KEY_UI_FOCUS_SOUND_ENABLED, remotePrefs.uiFocusSoundEnabled)
        .putBoolean(AppConstants.KEY_SHOW_PLAYER_TOP_ICONS, remotePrefs.showPlayerTopIcons)
        .apply()
    } catch (t: Throwable) {
      AppLogger.logError("saveRemotePreferences", t)
    }
  }

  // --- Network (Encrypted DNS & HLS Proxy) Preferences ---

  fun getNetworkPreferences(): NetworkPreferences =
    try {
      val mode =
        NetworkProxyMode.fromKey(
          prefs.getString(AppConstants.KEY_NETWORK_PROXY_MODE, NetworkProxyMode.NONE.key)
        )
      val port =
        prefs.getInt(AppConstants.KEY_NETWORK_PROXY_PORT, mode.defaultPort)
          .let { if (it in 1..65535) it else mode.defaultPort }
      NetworkPreferences(
        dohProvider =
          DohProvider.fromKey(
            prefs.getString(AppConstants.KEY_DOH_PROVIDER, DohProvider.SYSTEM.key)
          ),
        hlsProxyUrl = prefs.getString(AppConstants.KEY_HLS_PROXY_URL, "").orEmpty().trim(),
        proxyFranceTntOnly = prefs.getBoolean(AppConstants.KEY_PROXY_FRANCE_ONLY, true),
        networkProxyMode = mode,
        networkProxyHost =
          NetworkRuntimeConfig.sanitizeHost(
            prefs.getString(AppConstants.KEY_NETWORK_PROXY_HOST, "").orEmpty()
          ),
        networkProxyPort = port,
        franceTntSourcePriority =
          com.example.network.FranceTntSourcePriority.fromKey(
            prefs.getString(
              AppConstants.KEY_FRANCE_TNT_SOURCE_PRIORITY,
              com.example.network.FranceTntSourcePriority.AUTO.key,
            )
          ),
        rememberWorkingFranceStreams =
          prefs.getBoolean(AppConstants.KEY_REMEMBER_FRANCE_WORKING_URLS, true),
        franceChannelSourceOverrides = getFranceChannelSourceOverrides(),
      )
    } catch (t: Throwable) {
      AppLogger.logError("getNetworkPreferences", t)
      NetworkPreferences()
    }

  fun getFranceChannelSourceOverrides(): Map<String, ChannelSourceOverride> =
    try {
      val raw = prefs.getString(AppConstants.KEY_FRANCE_CHANNEL_SOURCE_OVERRIDES_JSON, null)
      if (raw.isNullOrBlank()) {
        emptyMap()
      } else {
        val obj = JSONObject(raw)
        val map = LinkedHashMap<String, ChannelSourceOverride>()
        obj.keys().forEach { key ->
          val mode = ChannelSourceOverride.fromKey(obj.optString(key, ""))
          if (mode != ChannelSourceOverride.OFF) {
            map[key] = mode
          }
        }
        map
      }
    } catch (t: Throwable) {
      AppLogger.logError("getFranceChannelSourceOverrides", t)
      emptyMap()
    }

  private fun saveFranceChannelSourceOverrides(overrides: Map<String, ChannelSourceOverride>) {
    try {
      val obj = JSONObject()
      overrides.forEach { (k, v) ->
        if (k.isNotBlank() && v != ChannelSourceOverride.OFF) {
          obj.put(k, v.key)
        }
      }
      prefs
        .edit()
        .putString(AppConstants.KEY_FRANCE_CHANNEL_SOURCE_OVERRIDES_JSON, obj.toString())
        .apply()
    } catch (t: Throwable) {
      AppLogger.logError("saveFranceChannelSourceOverrides", t)
    }
  }

  fun saveNetworkPreferences(networkPrefs: NetworkPreferences) {
    try {
      val cleanProxy = networkPrefs.hlsProxyUrl.trim()
      val cleanHost = NetworkRuntimeConfig.sanitizeHost(networkPrefs.networkProxyHost)
      val cleanPort =
        if (networkPrefs.networkProxyPort in 1..65535) networkPrefs.networkProxyPort
        else networkPrefs.networkProxyMode.defaultPort
      saveFranceChannelSourceOverrides(networkPrefs.franceChannelSourceOverrides)
      prefs
        .edit()
        .putString(AppConstants.KEY_DOH_PROVIDER, networkPrefs.dohProvider.key)
        .putString(AppConstants.KEY_HLS_PROXY_URL, cleanProxy)
        .putBoolean(AppConstants.KEY_PROXY_FRANCE_ONLY, networkPrefs.proxyFranceTntOnly)
        .putString(AppConstants.KEY_NETWORK_PROXY_MODE, networkPrefs.networkProxyMode.key)
        .putString(AppConstants.KEY_NETWORK_PROXY_HOST, cleanHost)
        .putInt(AppConstants.KEY_NETWORK_PROXY_PORT, cleanPort)
        .putString(
          AppConstants.KEY_FRANCE_TNT_SOURCE_PRIORITY,
          networkPrefs.franceTntSourcePriority.key,
        )
        .putBoolean(
          AppConstants.KEY_REMEMBER_FRANCE_WORKING_URLS,
          networkPrefs.rememberWorkingFranceStreams,
        )
        .apply()
      NetworkRuntimeConfig.update(
        networkPrefs.copy(
          hlsProxyUrl = cleanProxy,
          networkProxyHost = cleanHost,
          networkProxyPort = cleanPort,
        )
      )
    } catch (t: Throwable) {
      AppLogger.logError("saveNetworkPreferences", t)
    }
  }

  fun getRememberedFranceUrls(): Map<String, String> =
    try {
      val raw = prefs.getString(AppConstants.KEY_REMEMBERED_FRANCE_URLS_JSON, null)
      if (raw.isNullOrBlank()) {
        emptyMap()
      } else {
        val obj = JSONObject(raw)
        val map = LinkedHashMap<String, String>()
        obj.keys().forEach { key ->
          val value = obj.optString(key, "").trim()
          if (value.isNotEmpty()) map[key] = value
        }
        map
      }
    } catch (t: Throwable) {
      AppLogger.logError("getRememberedFranceUrls", t)
      emptyMap()
    }

  fun saveRememberedFranceUrls(urls: Map<String, String>) {
    try {
      val obj = JSONObject()
      urls.forEach { (k, v) ->
        val clean = v.trim()
        if (k.isNotBlank() && clean.isNotEmpty()) {
          obj.put(k, clean)
        }
      }
      prefs.edit().putString(AppConstants.KEY_REMEMBERED_FRANCE_URLS_JSON, obj.toString()).apply()
    } catch (t: Throwable) {
      AppLogger.logError("saveRememberedFranceUrls", t)
    }
  }

  fun clearRememberedFranceUrls() {
    try {
      prefs.edit().remove(AppConstants.KEY_REMEMBERED_FRANCE_URLS_JSON).apply()
      com.example.player.FranceTntStreamResolver.clearRememberedUrls()
    } catch (t: Throwable) {
      AppLogger.logError("clearRememberedFranceUrls", t)
    }
  }

  // --- Favorites & Last Channel ---

  fun getFavoriteChannelIds(): Set<String> =
    try {
      prefs.getStringSet(AppConstants.KEY_FAVORITE_CHANNEL_IDS, emptySet())?.toSet() ?: emptySet()
    } catch (t: Throwable) {
      AppLogger.logError("getFavoriteChannelIds", t)
      emptySet()
    }

  fun saveFavoriteChannelIds(ids: Set<String>) {
    try {
      prefs.edit().putStringSet(AppConstants.KEY_FAVORITE_CHANNEL_IDS, ids.toSet()).apply()
    } catch (t: Throwable) {
      AppLogger.logError("saveFavoriteChannelIds", t)
    }
  }

  fun getLastChannelId(): String? =
    try {
      prefs.getString(AppConstants.KEY_LAST_CHANNEL_ID, null)?.takeIf { it.isNotBlank() }
    } catch (t: Throwable) {
      AppLogger.logError("getLastChannelId", t)
      null
    }

  fun saveLastChannelId(channelId: String) {
    try {
      prefs.edit().putString(AppConstants.KEY_LAST_CHANNEL_ID, channelId).apply()
    } catch (t: Throwable) {
      AppLogger.logError("saveLastChannelId", t)
    }
  }

  fun getSelectedCategory(): String =
    try {
      val saved = prefs.getString(AppConstants.KEY_SELECTED_CATEGORY, null)?.trim().orEmpty()
      when {
        saved.isEmpty() -> com.example.ui.CategoryKeys.ALL
        saved.equals(com.example.ui.CategoryKeys.ALL, ignoreCase = true) -> com.example.ui.CategoryKeys.ALL
        saved.equals(com.example.ui.CategoryKeys.FAVORITES, ignoreCase = true) -> com.example.ui.CategoryKeys.FAVORITES
        saved.equals(com.example.ui.CategoryKeys.RECORDINGS, ignoreCase = true) -> com.example.ui.CategoryKeys.RECORDINGS
        else -> normalizeCategoryKey(saved)
      }
    } catch (t: Throwable) {
      AppLogger.logError("getSelectedCategory", t)
      com.example.ui.CategoryKeys.ALL
    }

  fun saveSelectedCategory(category: String) {
    try {
      val trimmed = category.trim()
      val normalized =
        when {
          trimmed.isEmpty() -> com.example.ui.CategoryKeys.ALL
          trimmed.equals(com.example.ui.CategoryKeys.ALL, ignoreCase = true) -> com.example.ui.CategoryKeys.ALL
          trimmed.equals(com.example.ui.CategoryKeys.FAVORITES, ignoreCase = true) -> com.example.ui.CategoryKeys.FAVORITES
          trimmed.equals(com.example.ui.CategoryKeys.RECORDINGS, ignoreCase = true) -> com.example.ui.CategoryKeys.RECORDINGS
          else -> normalizeCategoryKey(trimmed)
        }
      prefs.edit().putString(AppConstants.KEY_SELECTED_CATEGORY, normalized).apply()
    } catch (t: Throwable) {
      AppLogger.logError("saveSelectedCategory", t)
    }
  }

  fun getEpgTimeZoneMode(): EpgTimeZoneMode =
    try {
      EpgTimeZoneMode.fromKey(
        prefs.getString(AppConstants.KEY_EPG_TIMEZONE_MODE, EpgTimeZoneMode.MOROCCO.key)
      )
    } catch (t: Throwable) {
      AppLogger.logError("getEpgTimeZoneMode", t)
      EpgTimeZoneMode.MOROCCO
    }

  fun saveEpgTimeZoneMode(mode: EpgTimeZoneMode) {
    try {
      prefs.edit().putString(AppConstants.KEY_EPG_TIMEZONE_MODE, mode.key).apply()
    } catch (t: Throwable) {
      AppLogger.logError("saveEpgTimeZoneMode", t)
    }
  }

  fun getThemeMode(): com.example.model.AppThemeMode =
    try {
      com.example.model.AppThemeMode.fromKey(
        prefs.getString(AppConstants.KEY_APP_THEME_MODE, com.example.model.AppThemeMode.DEFAULT.key)
      )
    } catch (t: Throwable) {
      AppLogger.logError("getThemeMode", t)
      com.example.model.AppThemeMode.DEFAULT
    }

  fun saveThemeMode(mode: com.example.model.AppThemeMode) {
    try {
      prefs.edit().putString(AppConstants.KEY_APP_THEME_MODE, mode.key).apply()
    } catch (t: Throwable) {
      AppLogger.logError("saveThemeMode", t)
    }
  }

  private fun migrateOnAppUpgradeIfNeeded() {
    try {
      val storedVersion = prefs.getInt(AppConstants.KEY_LAST_APP_VERSION_CODE, 0)
      if (storedVersion >= BuildConfig.VERSION_CODE) return
      prefs
        .edit()
        .putInt(AppConstants.KEY_LAST_APP_VERSION_CODE, BuildConfig.VERSION_CODE)
        .remove(AppConstants.KEY_SNRT_LAST_SYNC_MS)
        .remove(AppConstants.KEY_REMEMBERED_FRANCE_URLS_JSON)
        .apply()
      AppLogger.log("Upgraded app data schema from versionCode=$storedVersion to ${BuildConfig.VERSION_CODE}")
    } catch (t: Throwable) {
      AppLogger.logError("migrateOnAppUpgradeIfNeeded", t)
    }
  }

  // --- Playlist Sources (Built-in Gist + Custom M3U) ---

  fun getDefaultPlaylistSource(language: AppLanguage = getLanguage()): PlaylistSource {
    val overrideUrl =
      try {
        prefs.getString(AppConstants.KEY_DEFAULT_PLAYLIST_URL_OVERRIDE, null)?.trim()
      } catch (_: Throwable) {
        null
      }
    val effectiveUrl =
      if (!overrideUrl.isNullOrBlank()) overrideUrl else AppConstants.DEFAULT_PLAYLIST_URL
    return PlaylistSource(
      id = AppConstants.DEFAULT_PLAYLIST_ID,
      name = AppStringsProvider.forLanguage(language).defaultPlaylistName,
      url = effectiveUrl,
      isDefault = true,
    )
  }

  fun getCustomPlaylists(): List<PlaylistSource> {
    return try {
      val raw = prefs.getString(AppConstants.KEY_CUSTOM_PLAYLISTS_JSON, null) ?: return emptyList()
      val arr = JSONArray(raw)
      val list = mutableListOf<PlaylistSource>()
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val id = obj.optString("id", "").trim()
        val name = obj.optString("name", "").trim()
        val url = obj.optString("url", "").trim()
        if (id.isNotEmpty() && name.isNotEmpty() && url.isNotEmpty()) {
          list.add(PlaylistSource(id = id, name = name, url = url, isDefault = false))
        }
      }
      list
    } catch (t: Throwable) {
      AppLogger.logError("getCustomPlaylists", t)
      emptyList()
    }
  }

  fun getAllPlaylistSources(language: AppLanguage = getLanguage()): List<PlaylistSource> =
    listOf(getDefaultPlaylistSource(language)) + getCustomPlaylists()

  fun getActivePlaylistId(): String =
    try {
      prefs.getString(AppConstants.KEY_ACTIVE_PLAYLIST_ID, AppConstants.DEFAULT_PLAYLIST_ID)
        ?: AppConstants.DEFAULT_PLAYLIST_ID
    } catch (_: Throwable) {
      AppConstants.DEFAULT_PLAYLIST_ID
    }

  fun getActivePlaylistSource(language: AppLanguage = getLanguage()): PlaylistSource {
    val activeId = getActivePlaylistId()
    val all = getAllPlaylistSources(language)
    return all.firstOrNull { it.id == activeId } ?: all.first()
  }

  fun setActivePlaylistId(playlistId: String) {
    try {
      prefs.edit().putString(AppConstants.KEY_ACTIVE_PLAYLIST_ID, playlistId).apply()
    } catch (t: Throwable) {
      AppLogger.logError("setActivePlaylistId", t)
    }
  }

  fun addCustomPlaylist(name: String, url: String): PlaylistSource {
    val source =
      PlaylistSource(
        id = "custom_${UUID.randomUUID().toString().take(8)}",
        name = name.trim(),
        url = url.trim(),
        isDefault = false,
      )
    val updated = getCustomPlaylists() + source
    saveCustomPlaylists(updated)
    setActivePlaylistId(source.id)
    return source
  }

  fun removeCustomPlaylist(playlistId: String) {
    val updated = getCustomPlaylists().filterNot { it.id == playlistId }
    saveCustomPlaylists(updated)
    if (getActivePlaylistId() == playlistId) {
      setActivePlaylistId(AppConstants.DEFAULT_PLAYLIST_ID)
    }
    try {
      prefs.edit().remove("${AppConstants.KEY_CACHED_PLAYLIST_RAW}$playlistId").apply()
    } catch (_: Throwable) {
    }
  }

  fun updateActivePlaylistUrl(newUrl: String) {
    val cleanUrl = newUrl.trim()
    val activeId = getActivePlaylistId()
    if (activeId == AppConstants.DEFAULT_PLAYLIST_ID) {
      prefs.edit().putString(AppConstants.KEY_DEFAULT_PLAYLIST_URL_OVERRIDE, cleanUrl).apply()
    } else {
      val updated =
        getCustomPlaylists().map {
          if (it.id == activeId) it.copy(url = cleanUrl) else it
        }
      saveCustomPlaylists(updated)
    }
    try {
      prefs.edit().remove("${AppConstants.KEY_CACHED_PLAYLIST_RAW}$activeId").apply()
    } catch (_: Throwable) {
    }
  }

  fun resetToDefaultPlaylist() {
    try {
      prefs
        .edit()
        .putString(AppConstants.KEY_ACTIVE_PLAYLIST_ID, AppConstants.DEFAULT_PLAYLIST_ID)
        .remove(AppConstants.KEY_DEFAULT_PLAYLIST_URL_OVERRIDE)
        .remove(AppConstants.KEY_CHANNEL_OVERRIDES_JSON)
        .remove(AppConstants.KEY_SNRT_DISCOVERED_URLS_JSON)
        .remove(AppConstants.KEY_REMEMBERED_FRANCE_URLS_JSON)
        .remove(AppConstants.KEY_SNRT_LAST_SYNC_MS)
        .remove("${AppConstants.KEY_CACHED_PLAYLIST_RAW}${AppConstants.DEFAULT_PLAYLIST_ID}")
        .apply()
      com.example.player.FranceTntStreamResolver.clearRememberedUrls()
      AppLogger.log("Reset playlist & channel links to built-in default Gist.")
    } catch (t: Throwable) {
      AppLogger.logError("resetToDefaultPlaylist", t)
    }
  }

  private fun saveCustomPlaylists(list: List<PlaylistSource>) {
    try {
      val arr = JSONArray()
      list.forEach { item ->
        arr.put(
          JSONObject().apply {
            put("id", item.id)
            put("name", item.name)
            put("url", item.url)
          }
        )
      }
      prefs.edit().putString(AppConstants.KEY_CUSTOM_PLAYLISTS_JSON, arr.toString()).apply()
    } catch (t: Throwable) {
      AppLogger.logError("saveCustomPlaylists", t)
    }
  }

  // --- Individual Channel Link Overrides ---

  fun getChannelOverrides(): Map<String, String> {
    return try {
      val raw = prefs.getString(AppConstants.KEY_CHANNEL_OVERRIDES_JSON, null) ?: return emptyMap()
      val obj = JSONObject(raw)
      val map = mutableMapOf<String, String>()
      obj.keys().forEach { key ->
        val value = obj.optString(key, "").trim()
        if (value.isNotEmpty()) map[key] = value
      }
      map
    } catch (t: Throwable) {
      AppLogger.logError("getChannelOverrides", t)
      emptyMap()
    }
  }

  fun saveChannelOverride(channelId: String, newStreamUrl: String) {
    try {
      val map = getChannelOverrides().toMutableMap()
      val clean = newStreamUrl.trim()
      if (clean.isEmpty()) map.remove(channelId) else map[channelId] = clean
      val obj = JSONObject()
      map.forEach { (k, v) -> obj.put(k, v) }
      prefs.edit().putString(AppConstants.KEY_CHANNEL_OVERRIDES_JSON, obj.toString()).apply()
    } catch (t: Throwable) {
      AppLogger.logError("saveChannelOverride", t)
    }
  }

  fun getDiscoveredSnrtUrls(): Map<String, String> {
    return try {
      val raw = prefs.getString(AppConstants.KEY_SNRT_DISCOVERED_URLS_JSON, null) ?: return emptyMap()
      val obj = JSONObject(raw)
      val map = mutableMapOf<String, String>()
      obj.keys().forEach { key ->
        if (key.startsWith("fr_", ignoreCase = true)) return@forEach
        val value = obj.optString(key, "").trim()
        if (
          value.isNotEmpty() &&
            !value.contains("live.snrtlive.ma", ignoreCase = true) &&
            !com.example.player.MoroccanPartnerResolver.isRawIpUrl(value)
        ) {
          map[key] = value
        }
      }
      map
    } catch (t: Throwable) {
      AppLogger.logError("getDiscoveredSnrtUrls", t)
      emptyMap()
    }
  }

  fun saveDiscoveredSnrtUrl(channelId: String, newStreamUrl: String) {
    if (channelId.startsWith("fr_", ignoreCase = true)) return
    val clean = newStreamUrl.trim().substringBefore("?")
    if (
      clean.isEmpty() ||
        clean.contains("live.snrtlive.ma", ignoreCase = true) ||
        com.example.player.MoroccanPartnerResolver.isRawIpUrl(clean)
    ) {
      return
    }
    saveDiscoveredSnrtUrls(mapOf(channelId to clean))
  }

  fun saveDiscoveredSnrtUrls(updates: Map<String, String>) {
    if (updates.isEmpty()) return
    try {
      val merged = getDiscoveredSnrtUrls().toMutableMap()
      updates.forEach { (id, url) ->
        if (id.startsWith("fr_", ignoreCase = true)) return@forEach
        val clean = url.trim().substringBefore("?")
        if (
          clean.isNotEmpty() &&
            !clean.contains("live.snrtlive.ma", ignoreCase = true) &&
            !com.example.player.MoroccanPartnerResolver.isRawIpUrl(clean)
        ) {
          merged[id] = clean
        }
      }
      val obj = JSONObject()
      merged.forEach { (k, v) -> obj.put(k, v) }
      prefs.edit().putString(AppConstants.KEY_SNRT_DISCOVERED_URLS_JSON, obj.toString()).apply()
    } catch (t: Throwable) {
      AppLogger.logError("saveDiscoveredSnrtUrls", t)
    }
  }

  // --- Per-Category Channel Order Persistence ---

  fun getCategoryChannelOrders(): Map<String, List<String>> {
    return try {
      val raw = prefs.getString(AppConstants.KEY_CATEGORY_CHANNEL_ORDER_JSON, null) ?: return emptyMap()
      val obj = JSONObject(raw)
      val map = mutableMapOf<String, List<String>>()
      obj.keys().forEach { key ->
        val arr = obj.optJSONArray(key) ?: return@forEach
        val list = buildList {
          for (i in 0 until arr.length()) {
            val item = arr.optString(i, "").trim()
            if (item.isNotEmpty()) add(item)
          }
        }
        if (list.isNotEmpty()) {
          map[normalizeCategoryKey(key)] = list
        }
      }
      map
    } catch (t: Throwable) {
      AppLogger.logError("getCategoryChannelOrders", t)
      emptyMap()
    }
  }

  fun saveCategoryChannelOrder(categoryKey: String, orderedChannels: List<Channel>) {
    try {
      val normCat = normalizeCategoryKey(categoryKey)
      val map = getCategoryChannelOrders().toMutableMap()
      val keys = orderedChannels.map { preferredOrderKey(it) }
      if (keys.isEmpty()) {
        map.remove(normCat)
      } else {
        map[normCat] = keys
      }
      val obj = JSONObject()
      map.forEach { (cat, ids) ->
        val arr = JSONArray()
        ids.forEach { arr.put(it) }
        obj.put(cat, arr)
      }
      prefs.edit().putString(AppConstants.KEY_CATEGORY_CHANNEL_ORDER_JSON, obj.toString()).apply()
    } catch (t: Throwable) {
      AppLogger.logError("saveCategoryChannelOrder", t)
    }
  }

  fun resetCategoryChannelOrder(categoryKey: String) {
    try {
      val normCat = normalizeCategoryKey(categoryKey)
      val map = getCategoryChannelOrders().toMutableMap()
      map.remove(normCat)
      val obj = JSONObject()
      map.forEach { (cat, ids) ->
        val arr = JSONArray()
        ids.forEach { arr.put(it) }
        obj.put(cat, arr)
      }
      prefs.edit().putString(AppConstants.KEY_CATEGORY_CHANNEL_ORDER_JSON, obj.toString()).apply()
    } catch (t: Throwable) {
      AppLogger.logError("resetCategoryChannelOrder", t)
    }
  }

  suspend fun refreshSnrtChannelsFromSource(
    channels: List<Channel>,
    force: Boolean = false,
  ): List<Channel> =
    withContext(Dispatchers.IO) {
      val hasSnrt = channels.any { com.example.player.SnrtStreamResolver.isSnrtOrEasyBroadcast(it) }
      val hasPartners = channels.any { com.example.player.MoroccanPartnerResolver.needsDynamicResolution(it) }
      val hasDynamicNews = channels.any { com.example.player.NewsStreamResolver.needsDynamicResolution(it) }
      val hasFranceTnt = channels.any { com.example.player.FranceTntStreamResolver.needsDynamicResolution(it) }
      if (!hasSnrt && !hasPartners && !hasDynamicNews && !hasFranceTnt) return@withContext channels

      val now = System.currentTimeMillis()
      val lastSync =
        try {
          prefs.getLong(AppConstants.KEY_SNRT_LAST_SYNC_MS, 0L)
        } catch (_: Throwable) {
          0L
        }
      val minIntervalMs = 15L * 60L * 1000L
      if (!force && lastSync > 0L && now - lastSync < minIntervalMs) {
        return@withContext channels
      }

      return@withContext try {
        val snrtUpdates =
          if (hasSnrt) {
            com.example.player.SnrtStreamResolver.fetchLatestSnrtUpdatesFromSources(
              client = httpClient,
              currentChannels = channels,
            )
          } else {
            emptyMap()
          }
        val partnerUpdates =
          if (hasPartners) {
            com.example.player.MoroccanPartnerResolver.fetchLatestPartnerUpdatesFromSources(
              client = httpClient,
              currentChannels = channels,
            )
          } else {
            emptyMap()
          }
        val newsUpdates =
          if (hasDynamicNews) {
            com.example.player.NewsStreamResolver.fetchLatestNewsUpdatesFromSources(
              client = httpClient,
              currentChannels = channels,
            )
          } else {
            emptyMap()
          }
        val franceUpdates =
          if (hasFranceTnt) {
            com.example.player.FranceTntStreamResolver.fetchLatestFranceUpdatesFromSources(
              client = httpClient,
              currentChannels = channels,
            )
          } else {
            emptyMap()
          }

        val snrtAndPartnerUpdates = snrtUpdates + partnerUpdates + newsUpdates
        val updates = snrtAndPartnerUpdates + franceUpdates
        prefs.edit().putLong(AppConstants.KEY_SNRT_LAST_SYNC_MS, now).apply()
        if (updates.isEmpty()) return@withContext channels

        saveDiscoveredSnrtUrls(snrtAndPartnerUpdates)
        val manualOverrides = getChannelOverrides()
        channels.map { ch ->
          val manual = manualOverrides[ch.id]
          val canonicalPartnerKey = com.example.player.MoroccanPartnerResolver.canonicalKeyFor(ch)
          val canonicalNewsKey = com.example.player.NewsStreamResolver.canonicalKeyFor(ch)
          val canonicalFranceKey = com.example.player.FranceTntStreamResolver.canonicalKeyFor(ch)
          val fresh =
            updates[ch.id]
              ?: canonicalPartnerKey?.let { updates[it] }
              ?: canonicalNewsKey?.let { updates[it] }
              ?: canonicalFranceKey?.let { updates[it] }
          when {
            !manual.isNullOrBlank() -> ch.copy(streamUrl = manual)
            !fresh.isNullOrBlank() && fresh != ch.streamUrl -> ch.copy(streamUrl = fresh)
            else -> ch
          }
        }
      } catch (t: Throwable) {
        AppLogger.logError("refreshSnrtChannelsFromSource", t)
        channels
      }
    }

  private fun applyChannelOverrides(data: PlaylistData): PlaylistData {
    val discovered = getDiscoveredSnrtUrls()
    val overrides = getChannelOverrides()
    val categoryOrders = getCategoryChannelOrders()

    val updatedChannels =
      if (discovered.isEmpty() && overrides.isEmpty()) {
        data.channels
      } else {
        data.channels.map { ch ->
          val manualOverride = overrides[ch.id]
          val canonicalPartnerKey = com.example.player.MoroccanPartnerResolver.canonicalKeyFor(ch)
          val canonicalNewsKey = com.example.player.NewsStreamResolver.canonicalKeyFor(ch)
          val rawAutoDiscovered =
            if (com.example.player.FranceTntStreamResolver.canonicalKeyFor(ch) != null) {
              null
            } else {
              discovered[ch.id]
                ?: canonicalPartnerKey?.let { discovered[it] }
                ?: canonicalNewsKey?.let { discovered[it] }
            }
          val autoDiscovered =
            rawAutoDiscovered?.takeUnless { candidate ->
              com.example.player.MoroccanPartnerResolver.isRawIpUrl(candidate) ||
                (canonicalPartnerKey != null &&
                  com.example.player.MoroccanPartnerResolver.isStalePartnerUrl(canonicalPartnerKey, candidate))
            }
          when {
            !manualOverride.isNullOrBlank() -> ch.copy(streamUrl = manualOverride)
            !autoDiscovered.isNullOrBlank() -> ch.copy(streamUrl = autoDiscovered)
            else -> ch
          }
        }
      }

    val orderedChannels = applyCategoryChannelOrders(updatedChannels, categoryOrders)
    return data.copy(channels = orderedChannels)
  }

  // --- Loading & Parsing ---

  suspend fun loadStartupSnapshot(): StartupSnapshot =
    withContext(Dispatchers.IO) {
      migrateOnAppUpgradeIfNeeded()
      val lang = getLanguage()
      val remotePrefs = getRemotePreferences()
      val networkPrefs = getNetworkPreferences()
      val epgTimeZoneMode = getEpgTimeZoneMode()
      val themeMode = getThemeMode()
      NetworkRuntimeConfig.update(networkPrefs)
      com.example.player.FranceTntStreamResolver.onRememberedUrlsChanged = { updatedMap ->
        saveRememberedFranceUrls(updatedMap)
      }
      com.example.player.FranceTntStreamResolver.syncRememberedUrlsFromStore(getRememberedFranceUrls())
      val sources = getAllPlaylistSources(lang)
      val activeSource = getActivePlaylistSource(lang)
      val playlist = loadCachedOrBundledPlaylist(activeSource.id)
      val favorites = getFavoriteChannelIds()
      val lastChannelId = getLastChannelId()
      val selectedCategory = getSelectedCategory()
      StartupSnapshot(
        language = lang,
        remotePreferences = remotePrefs,
        networkPreferences = networkPrefs,
        epgTimeZoneMode = epgTimeZoneMode,
        themeMode = themeMode,
        playlistSources = sources,
        activeSource = activeSource,
        playlistData = playlist,
        favorites = favorites,
        lastChannelId = lastChannelId,
        selectedCategory = selectedCategory,
      )
    }

  suspend fun loadCachedOrBundledPlaylist(playlistId: String = getActivePlaylistId()): PlaylistData =
    withContext(Dispatchers.IO) {
      val isDefault = playlistId == AppConstants.DEFAULT_PLAYLIST_ID
      try {
        val cachedRaw = prefs.getString("${AppConstants.KEY_CACHED_PLAYLIST_RAW}$playlistId", null)
        if (!cachedRaw.isNullOrBlank()) {
          val parsed = parsePlaylistContent(cachedRaw)
          if (parsed.channels.isNotEmpty()) {
            val normalized = if (isDefault) ensureBuiltInSnrtChannels(parsed) else parsed
            AppLogger.log("Loaded ${normalized.channels.size} channels from cache ($playlistId)")
            return@withContext applyChannelOverrides(normalized)
          }
        }
      } catch (t: Throwable) {
        AppLogger.logError("loadCachedPlaylist", t)
      }

      return@withContext try {
        val bundledJson =
          context.resources.openRawResource(R.raw.default_playlist).bufferedReader().use {
            it.readText()
          }
        val bundled = parsePlaylistContent(bundledJson)
        val normalized = if (isDefault) ensureBuiltInSnrtChannels(bundled) else bundled
        AppLogger.log("Loaded ${normalized.channels.size} fallback channels from default_playlist.json")
        applyChannelOverrides(normalized)
      } catch (t: Throwable) {
        AppLogger.logError("loadBundledPlaylist", t)
        val fallback = PlaylistData(updatedAt = "", epgUrl = "", channels = INSTANT_FALLBACK_CHANNELS)
        applyChannelOverrides(fallback)
      }
    }

  suspend fun fetchPlaylist(source: PlaylistSource = getActivePlaylistSource()): Result<PlaylistData> =
    withContext(Dispatchers.IO) {
      val targetUrl = source.url.trim()
      if (targetUrl.isEmpty()) {
        return@withContext Result.failure(IllegalArgumentException("Playlist URL is empty"))
      }

      try {
        AppLogger.log("Fetching playlist '${source.name}' -> $targetUrl")
        val request =
          Request.Builder()
            .url(targetUrl)
            .header("User-Agent", AppConstants.STREAM_USER_AGENT)
            .header("Cache-Control", "no-cache")
            .build()

        httpClient.newCall(request).execute().use { response ->
          if (!response.isSuccessful) {
            val msg = "HTTP ${response.code} fetching playlist"
            AppLogger.log(msg)
            return@withContext Result.failure(IllegalStateException(msg))
          }
          val body = response.body?.string().orEmpty()
          if (body.isBlank()) {
            val msg = "Empty playlist response"
            AppLogger.log(msg)
            return@withContext Result.failure(IllegalStateException(msg))
          }

          val parsed = parsePlaylistContent(body)
          if (parsed.channels.isEmpty()) {
            val msg = "Playlist parsed 0 channels"
            AppLogger.log(msg)
            return@withContext Result.failure(IllegalStateException(msg))
          }

          val normalized =
            if (source.id == AppConstants.DEFAULT_PLAYLIST_ID) {
              ensureBuiltInSnrtChannels(parsed)
            } else {
              parsed
            }

          prefs
            .edit()
            .putString("${AppConstants.KEY_CACHED_PLAYLIST_RAW}${source.id}", body)
            .apply()

          AppLogger.log("Synced '${source.name}' (${normalized.channels.size} channels)")
          Result.success(applyChannelOverrides(normalized))
        }
      } catch (t: Throwable) {
        AppLogger.logError("fetchPlaylist(${source.name})", t)
        Result.failure(t)
      }
    }

  private fun epgCacheFile(): File = File(context.cacheDir, "cached_epg.xml")

  private fun readCachedEpgXml(): String? =
    try {
      val file = epgCacheFile()
      if (file.exists() && file.length() > 0L) {
        file.readText(Charsets.UTF_8)
      } else {
        prefs.getString(AppConstants.KEY_CACHED_EPG_XML, null)
      }
    } catch (t: Throwable) {
      AppLogger.logError("readCachedEpgXml", t)
      null
    }

  private fun writeCachedEpgXml(xml: String) {
    try {
      epgCacheFile().writeText(xml, Charsets.UTF_8)
    } catch (t: Throwable) {
      AppLogger.logError("writeCachedEpgXml", t)
    }
  }

  internal fun decodeEpgPayload(bytes: ByteArray, sourceUrl: String): String {
    if (bytes.isEmpty()) return ""
    val isGzip =
      sourceUrl.endsWith(".gz", ignoreCase = true) ||
        (bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte())
    return if (isGzip) {
      GZIPInputStream(ByteArrayInputStream(bytes)).bufferedReader(Charsets.UTF_8).use {
        it.readText()
      }
    } else {
      bytes.toString(Charsets.UTF_8)
    }
  }

  suspend fun loadCachedEpg(language: AppLanguage = getLanguage()): Map<String, ChannelEpg> =
    withContext(Dispatchers.IO) {
      val moroccanMap = MoroccanEpgProvider.loadCachedMoroccanEpg(context.cacheDir, language)
      val cachedXml = readCachedEpgXml()
      val xmltvMap = if (!cachedXml.isNullOrBlank()) parseXmlTv(cachedXml) else emptyMap()
      xmltvMap + moroccanMap
    }

  suspend fun fetchEpg(epgUrlOverride: String): Map<String, ChannelEpg> =
    withContext(Dispatchers.IO) {
      val language = getLanguage()
      val effectiveUrl =
        epgUrlOverride
          .ifBlank { AppConstants.OPTIONAL_XMLTV_EPG_URL }
          .ifBlank { AppConstants.DEFAULT_FRENCH_XMLTV_EPG_URL }
          .trim()

      coroutineScope {
        val moroccanDeferred =
          async {
            MoroccanEpgProvider.fetchMoroccanEpgMap(
              httpClient = httpClient,
              cacheDir = context.cacheDir,
              language = language,
            )
          }

        val xmltvMap =
          if (effectiveUrl.isBlank()) {
            val cachedXml = readCachedEpgXml()
            if (!cachedXml.isNullOrBlank()) parseXmlTv(cachedXml) else emptyMap()
          } else {
            try {
              AppLogger.log("Fetching XMLTV EPG: $effectiveUrl")
              val request =
                Request.Builder()
                  .url(effectiveUrl)
                  .header("User-Agent", AppConstants.STREAM_USER_AGENT)
                  .build()
              httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                  AppLogger.log("EPG HTTP ${response.code}")
                  val cachedXml = readCachedEpgXml()
                  if (!cachedXml.isNullOrBlank()) parseXmlTv(cachedXml) else emptyMap()
                } else {
                  val bytes = response.body?.bytes() ?: ByteArray(0)
                  val xml = decodeEpgPayload(bytes, effectiveUrl)
                  if (xml.isBlank()) {
                    val cachedXml = readCachedEpgXml()
                    if (!cachedXml.isNullOrBlank()) parseXmlTv(cachedXml) else emptyMap()
                  } else {
                    writeCachedEpgXml(xml)
                    val parsed = parseXmlTv(xml)
                    AppLogger.log("Parsed EPG for ${parsed.size} channels")
                    parsed
                  }
                }
              }
            } catch (t: Throwable) {
              AppLogger.logError("fetchEpg", t)
              val cachedXml = readCachedEpgXml()
              if (!cachedXml.isNullOrBlank()) parseXmlTv(cachedXml) else emptyMap()
            }
          }

        val moroccanMap = runCatching { moroccanDeferred.await() }.getOrDefault(emptyMap())
        xmltvMap + moroccanMap
      }
    }

  fun buildHourlyScheduleEpg(
    channel: Channel,
    language: AppLanguage,
    nowMillis: Long = System.currentTimeMillis(),
    timeZoneMode: EpgTimeZoneMode = EpgTimeZoneMode.MOROCCO,
  ): ChannelEpg {
    val strings = AppStringsProvider.forLanguage(language)
    val cal = Calendar.getInstance(timeZoneMode.toTimeZone()).apply {
      timeInMillis = nowMillis
      set(Calendar.HOUR_OF_DAY, 0)
      set(Calendar.MINUTE, 0)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }
    val dayStart = cal.timeInMillis
    val hourMs = 60L * 60L * 1000L
    val currentHourIndex = ((nowMillis - dayStart) / hourMs).toInt().coerceIn(0, 23)

    val epgKey = channel.epgId.ifBlank { channel.id }
    val titles = snrtHourlyTitles(channel, language) ?: strings.epgHourlyTitles
    val channelsSlotOffset = (channel.number - 1).coerceAtLeast(0)

    val fullDaySchedule =
      (-12 until 24).mapNotNull { hour ->
        val start = dayStart + hour * hourMs
        val end = start + hourMs
        if (end < nowMillis - 12L * hourMs) return@mapNotNull null
        val isCurrent = nowMillis in start until end
        val modIndex = ((hour + channelsSlotOffset) % titles.size + titles.size) % titles.size
        val title =
          if (isCurrent && channel.programTitle.isNotBlank()) {
            channel.programTitle
          } else {
            titles[modIndex]
          }
        val desc =
          if (Math.floorMod(hour, 2) == 0) strings.defaultCurrentDesc else strings.defaultNextDesc
        EpgProgram(
          channelId = epgKey,
          title = title,
          description = desc,
          startMillis = start,
          endMillis = end,
        )
      }

    val currentProgram =
      fullDaySchedule.firstOrNull { nowMillis in it.startMillis until it.endMillis }
        ?: fullDaySchedule.firstOrNull()
    val nextProgram =
      if (currentProgram != null) {
        fullDaySchedule.firstOrNull { it.startMillis >= currentProgram.endMillis }
      } else {
        null
      } ?: EpgProgram(
        channelId = epgKey,
        title = titles[channelsSlotOffset % titles.size],
        description = strings.defaultNextDesc,
        startMillis = dayStart + 24 * hourMs,
        endMillis = dayStart + 25 * hourMs,
      )

    return ChannelEpg(
      current = currentProgram,
      next = nextProgram,
      upcoming = fullDaySchedule,
    )
  }

  internal fun parsePlaylistContent(rawContent: String): PlaylistData {
    val trimmed = rawContent.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
    return if (trimmed.startsWith("{")) {
      parsePlaylistJson(trimmed)
    } else {
      parseM3uPlaylist(trimmed)
    }
  }

  internal fun parseM3uPlaylist(m3uContent: String): PlaylistData {
    val channels = mutableListOf<Channel>()
    var epgUrl = ""

    var pendingId = ""
    var pendingName = ""
    var pendingLogo = ""
    var pendingGroup = "News"
    var hasPendingExtInf = false

    val attrRegex = Regex("""([\w-]+)="([^"]*)"""")

    m3uContent.lineSequence().forEach { rawLine ->
      val line = rawLine.trim()
      if (line.isEmpty()) return@forEach

      when {
        line.startsWith("#EXTM3U", ignoreCase = true) -> {
          attrRegex.findAll(line).forEach { match ->
            val key = match.groupValues[1].lowercase(Locale.US)
            val value = match.groupValues[2].trim()
            if ((key == "url-tvg" || key == "x-tvg-url") && value.isNotEmpty()) {
              epgUrl = value
            }
          }
        }

        line.startsWith("#EXTINF", ignoreCase = true) -> {
          hasPendingExtInf = true
          pendingId = ""
          pendingLogo = ""
          pendingGroup = "News"
          pendingName = ""

          val headerPart = line.substringBeforeLast(",", line)
          val commaPart = line.substringAfterLast(",", "").trim()
          var tvgName = ""

          attrRegex.findAll(headerPart).forEach { match ->
            val key = match.groupValues[1].lowercase(Locale.US)
            val value = match.groupValues[2].trim()
            when (key) {
              "tvg-id" -> pendingId = value
              "tvg-name" -> tvgName = value
              "tvg-logo" -> pendingLogo = value
              "group-title" -> if (value.isNotEmpty()) pendingGroup = value
            }
          }
          pendingName = commaPart.ifBlank { tvgName }.ifBlank { "Channel ${channels.size + 1}" }
        }

        line.startsWith("#") -> {
          // Skip other M3U metadata tags (#EXTVLCOPT, #KODIPROP, #EXTGRP, comments)
        }

        line.startsWith("http://", ignoreCase = true) ||
          line.startsWith("https://", ignoreCase = true) ||
          line.startsWith("rtmp://", ignoreCase = true) -> {
          val index = channels.size + 1
          val displayTitle =
            if (hasPendingExtInf && pendingName.isNotBlank()) pendingName
            else "Channel $index"

          val derivedId =
            pendingId.ifBlank {
              displayTitle.lowercase(Locale.US)
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .ifBlank { "ch_$index" }
            } + "_$index"

          // Extract clean Arabic / English names if formatted as "NameAr (NameEn)" or single string
          val arMatch = Regex("""[\u0600-\u06FF]""").containsMatchIn(displayTitle)
          val nameEn: String
          val nameAr: String
          if (displayTitle.contains("(") && displayTitle.contains(")")) {
            val beforeParen = displayTitle.substringBefore("(").trim()
            val insideParen = displayTitle.substringAfter("(").substringBeforeLast(")").trim()
            if (Regex("""[\u0600-\u06FF]""").containsMatchIn(beforeParen)) {
              nameAr = beforeParen
              nameEn = insideParen.ifBlank { beforeParen }
            } else {
              nameEn = beforeParen
              nameAr = insideParen.ifBlank { beforeParen }
            }
          } else if (arMatch) {
            nameAr = displayTitle
            nameEn = pendingId.substringBefore(".").ifBlank { displayTitle }
          } else {
            nameEn = displayTitle
            nameAr = displayTitle
          }

          channels.add(
            Channel(
              number = index,
              id = derivedId,
              nameAr = nameAr,
              nameEn = nameEn,
              logoUrl = pendingLogo,
              streamUrl = line,
              backupStreamUrl = "",
              programTitle = "",
              epgId = pendingId.ifBlank { derivedId },
              category = pendingGroup.ifBlank { "News" },
              country = "",
              status = "online",
            )
          )

          hasPendingExtInf = false
          pendingId = ""
          pendingName = ""
          pendingLogo = ""
          pendingGroup = "News"
        }
      }
    }

    return PlaylistData(
      updatedAt = SimpleDateFormat("HH:mm", Locale.US).format(System.currentTimeMillis()),
      epgUrl = epgUrl,
      channels = channels,
    )
  }

  internal fun parsePlaylistJson(jsonString: String): PlaylistData {
    val root = JSONObject(jsonString)
    val updatedAt = root.optString("updated_at", "")
    val epgUrl = root.optString("epg_url", "")
    val channelsArray = root.optJSONArray("channels")
    val list = mutableListOf<Channel>()

    if (channelsArray != null) {
      for (i in 0 until channelsArray.length()) {
        val obj = channelsArray.optJSONObject(i) ?: continue
        val id = obj.optString("id", "").trim()
        if (id.isEmpty()) continue
        list.add(
          Channel(
            number = obj.optInt("number", i + 1),
            id = id,
            nameAr = obj.optString("name_ar", ""),
            nameEn = obj.optString("name_en", ""),
            logoUrl = obj.optString("logo_url", ""),
            streamUrl = obj.optString("stream_url", "").trim(),
            backupStreamUrl = obj.optString("backup_stream_url", "").trim(),
            programTitle = obj.optString("program_title", "").trim(),
            epgId = obj.optString("epg_id", id),
            category = obj.optString("category", "News"),
            country = obj.optString("country", ""),
            status = obj.optString("status", "online"),
          )
        )
      }
    }

    return PlaylistData(
      updatedAt = updatedAt,
      epgUrl = epgUrl,
      channels = list,
    )
  }

  internal fun parseXmlTv(xmlContent: String): Map<String, ChannelEpg> {
    val now = System.currentTimeMillis()
    val programsByChannel = mutableMapOf<String, MutableList<EpgProgram>>()
    val displayNamesToChannelId = mutableMapOf<String, String>()

    val parser = Xml.newPullParser()
    parser.setInput(StringReader(xmlContent))

    var currentChannelDefId = ""
    var insideChannelDef = false

    var currentChannelId = ""
    var currentStart = 0L
    var currentStop = 0L
    var currentTitle = ""
    var currentSubtitle = ""
    var currentDesc = ""
    var currentCategory = ""
    var currentEpisodeNum = ""
    var currentIconUrl = ""
    var insideProgramme = false
    var currentTag = ""
    val textBuffer = StringBuilder()

    var eventType = parser.eventType
    while (eventType != XmlPullParser.END_DOCUMENT) {
      when (eventType) {
        XmlPullParser.START_TAG -> {
          currentTag = parser.name.orEmpty().lowercase(Locale.US)
          textBuffer.setLength(0)
          when (currentTag) {
            "channel" -> {
              insideChannelDef = true
              currentChannelDefId = parser.getAttributeValue(null, "id").orEmpty().trim()
            }
            "programme" -> {
              insideProgramme = true
              currentChannelId = parser.getAttributeValue(null, "channel").orEmpty().trim()
              currentStart = parseXmlTvTime(parser.getAttributeValue(null, "start").orEmpty())
              currentStop = parseXmlTvTime(parser.getAttributeValue(null, "stop").orEmpty())
              currentTitle = ""
              currentSubtitle = ""
              currentDesc = ""
              currentCategory = ""
              currentEpisodeNum = ""
              currentIconUrl = ""
            }
            "icon" -> {
              if (insideProgramme && currentIconUrl.isEmpty()) {
                currentIconUrl = parser.getAttributeValue(null, "src").orEmpty().trim()
              }
            }
          }
        }
        XmlPullParser.TEXT -> {
          if (insideProgramme || insideChannelDef) {
            textBuffer.append(parser.text.orEmpty())
          }
        }
        XmlPullParser.END_TAG -> {
          val tagName = parser.name.orEmpty().lowercase(Locale.US)
          val text = textBuffer.toString().trim()
          if (insideChannelDef) {
            if (tagName == "display-name" && text.isNotEmpty() && currentChannelDefId.isNotEmpty()) {
              displayNamesToChannelId.putIfAbsent(text.lowercase(Locale.US), currentChannelDefId)
            } else if (tagName == "channel") {
              insideChannelDef = false
              currentChannelDefId = ""
            }
          } else if (insideProgramme) {
            if (text.isNotEmpty()) {
              when (tagName) {
                "title" -> if (currentTitle.isEmpty()) currentTitle = text
                "sub-title" -> if (currentSubtitle.isEmpty()) currentSubtitle = text
                "desc" -> if (currentDesc.isEmpty()) currentDesc = text
                "category" -> {
                  currentCategory =
                    if (currentCategory.isEmpty()) text else "$currentCategory • $text"
                }
                "episode-num" -> if (currentEpisodeNum.isEmpty()) currentEpisodeNum = text
              }
            }
            if (tagName == "programme") {
              if (currentChannelId.isNotEmpty() &&
                currentTitle.isNotEmpty() &&
                currentStop >= now - 12L * 3_600_000L
              ) {
                val list = programsByChannel.getOrPut(currentChannelId) { mutableListOf() }
                list.add(
                  EpgProgram(
                    channelId = currentChannelId,
                    title = currentTitle,
                    description = currentDesc,
                    startMillis = currentStart,
                    endMillis = currentStop,
                    subtitle = currentSubtitle,
                    category = currentCategory,
                    episodeNum = currentEpisodeNum,
                    iconUrl = currentIconUrl,
                  )
                )
              }
              insideProgramme = false
            }
          }
          textBuffer.setLength(0)
          currentTag = ""
        }
      }
      eventType = parser.next()
    }

    val channelEpgs =
      programsByChannel.mapValues { (_, list) ->
        val sorted = list.sortedBy { it.startMillis }
        val current = sorted.firstOrNull { now in it.startMillis..it.endMillis }
        val next = sorted.firstOrNull { it.startMillis > now }
        val upcoming = sorted.filter { it.endMillis >= now - 12L * 3_600_000L }.take(96)
        ChannelEpg(current = current, next = next, upcoming = upcoming)
      }.toMutableMap()

    displayNamesToChannelId.forEach { (displayNameLower, xmlId) ->
      val aliasKey = "name:$displayNameLower"
      if (!channelEpgs.containsKey(aliasKey)) {
        channelEpgs[xmlId]?.let { channelEpgs[aliasKey] = it }
      }
    }

    return channelEpgs
  }

  private fun parseXmlTvTime(raw: String): Long {
    val clean = raw.trim()
    if (clean.isEmpty()) return 0L
    val formats =
      listOf(
        "yyyyMMddHHmmss Z",
        "yyyyMMddHHmmssZ",
        "yyyyMMddHHmmss",
      )
    for (pattern in formats) {
      runCatching {
        val sdf = SimpleDateFormat(pattern, Locale.US)
        if (!pattern.contains("Z")) sdf.timeZone = TimeZone.getTimeZone("UTC")
        sdf.parse(clean)?.time?.let { return it }
      }
    }
    return 0L
  }

  enum class VavooSubCategory(val categoryKey: String) {
    GENERAL("vavoo_general"),
    CANAL_PLUS("vavoo_canal_plus"),
    CANAL_LIVE("vavoo_canal_live"),
    SPORTS("vavoo_sports"),
    ENFANTS("vavoo_enfants"),
    MUSIQUE("vavoo_musique"),
    DOCUMENTAIRES("vavoo_documentaires");

    companion object {
      fun fromKey(raw: String?): VavooSubCategory? =
        entries.firstOrNull { it.categoryKey.equals(raw?.trim(), ignoreCase = true) }
    }
  }

  companion object {
    const val CATEGORY_NEWS = "News"
    const val CATEGORY_SNRT_MAROC = "SNRT Maroc"
    const val CATEGORY_FRANCE_TNT = "France TNT"
    const val CATEGORY_VAVOO = "Vavoo"

    val VAVOO_GENERAL_IDS: List<String> =
      listOf(
        "fr_tf1",
        "fr_france2",
        "fr_france3",
        "fr_france4",
        "fr_france5",
        "fr_m6",
        "fr_canalplus",
        "fr_w9",
        "fr_tmc",
        "fr_tfx",
        "fr_6ter",
        "fr_tf1_series_films",
        "fr_cherie25",
        "fr_rtl9",
        "fr_paris_premiere",
        "fr_teva",
        "fr_tv5monde_fbs",
        "fr_tv5monde_info",
        "fr_france24",
        "fr_franceinfo",
        "fr_bfmtv",
        "fr_cnews",
        "fr_euronews",
        "fr_bfmbusiness",
        "fr_lci",
      )

    val VAVOO_CANAL_PLUS_IDS: List<String> =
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

    val VAVOO_CANAL_LIVE_IDS: List<String> =
      (1..12).map { "fr_canalplus_live$it" }

    val VAVOO_SPORTS_IDS: List<String> =
      listOf(
        "fr_infosport",
        "fr_lequipe",
        "fr_canalplus_sport",
        "fr_canalplus_foot",
        "fr_canalplus_sport360",
        "fr_eurosport1",
        "fr_eurosport2",
        "fr_bein_sports1",
        "fr_bein_sports2",
        "fr_bein_sports3",
        "fr_rmc_sport1",
        "fr_rmc_sport2",
        "fr_automoto",
        "fr_equidia",
      )

    val VAVOO_ENFANTS_IDS: List<String> =
      listOf(
        "fr_gulli",
        "fr_canalplus_family",
        "fr_disney_channel",
        "fr_cartoon_network",
        "fr_boomerang",
        "fr_nickelodeon",
        "fr_tiji",
        "fr_canal_j",
        "fr_teletoon_plus",
        "fr_piwi_plus",
        "fr_mangas",
      )

    val VAVOO_MUSIQUE_IDS: List<String> =
      listOf(
        "fr_cstar",
        "fr_m6_music",
        "fr_mcm",
        "fr_nrj_hits",
        "fr_rfm_tv",
        "fr_trace_urban",
        "fr_mtv_hits",
        "fr_mezzo",
        "fr_melody",
      )

    val VAVOO_DOCUMENTAIRES_IDS: List<String> =
      listOf(
        "fr_arte",
        "fr_rmcdecouverte",
        "fr_rmcstory",
        "fr_canalplus_docs",
        "fr_planete_plus",
        "fr_planete_crime",
        "fr_planete_aventure",
        "fr_nat_geo",
        "fr_nat_geo_wild",
        "fr_discovery",
        "fr_discovery_science",
        "fr_ushuaia_tv",
        "fr_histoire_tv",
        "fr_toute_lhistoire",
        "fr_seasons",
        "fr_animaux",
      )

    private val ALL_VAVOO_IDS_ORDERED: List<String> =
      (
        VAVOO_GENERAL_IDS +
          VAVOO_CANAL_PLUS_IDS +
          VAVOO_CANAL_LIVE_IDS +
          VAVOO_SPORTS_IDS +
          VAVOO_ENFANTS_IDS +
          VAVOO_MUSIQUE_IDS +
          VAVOO_DOCUMENTAIRES_IDS
        ).distinct()

    fun orderedIdsForVavooSubCategory(subCategory: VavooSubCategory?): List<String> =
      when (subCategory) {
        VavooSubCategory.GENERAL -> VAVOO_GENERAL_IDS
        VavooSubCategory.CANAL_PLUS -> VAVOO_CANAL_PLUS_IDS
        VavooSubCategory.CANAL_LIVE -> VAVOO_CANAL_LIVE_IDS
        VavooSubCategory.SPORTS -> VAVOO_SPORTS_IDS
        VavooSubCategory.ENFANTS -> VAVOO_ENFANTS_IDS
        VavooSubCategory.MUSIQUE -> VAVOO_MUSIQUE_IDS
        VavooSubCategory.DOCUMENTAIRES -> VAVOO_DOCUMENTAIRES_IDS
        null -> ALL_VAVOO_IDS_ORDERED
      }

    fun filterChannelsForVavoo(
      channels: List<Channel>,
      subCategory: VavooSubCategory?,
    ): List<Channel> {
      val orderedIds = orderedIdsForVavooSubCategory(subCategory)
      val byId = channels.associateBy { it.id.trim().lowercase(Locale.US) }
      val mapped = orderedIds.mapNotNull { id -> byId[id] }
      if (subCategory != null) return mapped
      val mappedIds = mapped.map { it.id.trim().lowercase(Locale.US) }.toSet()
      val extraVavoo =
        channels.filter { ch ->
          ch.category.equals(CATEGORY_VAVOO, ignoreCase = true) &&
            ch.id.trim().lowercase(Locale.US) !in mappedIds
        }
      return mapped + extraVavoo
    }

    private val EPG_TVG_ALIASES: Map<String, List<String>> =
      mapOf(
        "AlAoula.ma" to listOf("AlAoula.ma", "AlAoulaHD.ma", "AlAoulaInter.ma", "AlAoulaEurope.ma", "snrt_al_aoula"),
        "AlAoulaLaayoune.ma" to listOf("AlAoulaLaayoune.ma", "LaayouneTV.ma", "Laayoune.ma", "snrt_laayoune"),
        "AlMaghribia.ma" to listOf("AlMaghribia.ma", "AlMaghribiya.ma", "snrt_al_maghribia"),
        "Arryadia.ma" to listOf("Arryadia.ma", "Arriyadia.ma", "ArryadiaLive.ma", "ArryadiaHD.ma", "snrt_arryadia"),
        "TamazightTV.ma" to listOf("TamazightTV.ma", "Tamazight.ma", "snrt_tamazight"),
        "Athaqafia.ma" to listOf("Athaqafia.ma", "Arrabiaa.ma", "AlThaqafia.ma", "snrt_athaqafia"),
        "Assadissa.ma" to listOf("Assadissa.ma", "AlSadissa.ma", "snrt_assadissa"),
        "2M.ma" to listOf("2M.ma", "2MMonde.ma", "2MMaroc.ma", "ma_2m"),
        "Medi1TV.ma" to listOf("Medi1TV.ma", "Medi1TVArabic.ma", "Medi1TVMaghreb.ma", "ma_medi1tv"),
        "France24French.fr" to listOf("France24French.fr", "France24.fr", "France24Fr.fr", "fr_france24"),
        "Arte.fr" to listOf("Arte.fr", "ARTE.fr", "fr_arte"),
        "TV5MondeFBS.fr" to listOf("TV5MondeFBS.fr", "TV5Monde.fr", "TV5MondeEurope.fr", "fr_tv5monde_fbs"),
        "TV5MondeInfo.fr" to listOf("TV5MondeInfo.fr", "fr_tv5monde_info"),
        "FranceInfo.fr" to listOf("FranceInfo.fr", "franceinfo.fr", "Franceinfo.fr", "fr_franceinfo"),
        "BFMTV.fr" to listOf("BFMTV.fr", "BFMTV.mc", "BFM.fr", "fr_bfmtv"),
        "CNews.fr" to listOf("CNews.fr", "CNEWS.fr", "fr_cnews"),
        "EuronewsFrench.fr" to listOf("EuronewsFrench.fr", "Euronews.fr", "fr_euronews"),
        "BFMBusiness.fr" to listOf("BFMBusiness.fr", "fr_bfmbusiness"),
        "LEquipe.fr" to listOf("LEquipe.fr", "LEquipe21.fr", "LaChaineLEquipe.fr", "fr_lequipe"),
        "France2.fr" to listOf("France2.fr", "fr_france2"),
        "France3.fr" to listOf("France3.fr", "fr_france3"),
        "France4.fr" to listOf("France4.fr", "fr_france4"),
        "France5.fr" to listOf("France5.fr", "fr_france5"),
        "TF1.fr" to listOf("TF1.fr", "fr_tf1"),
        "M6.fr" to listOf("M6.fr", "fr_m6"),
        "W9.fr" to listOf("W9.fr", "fr_w9"),
        "TMC.fr" to listOf("TMC.fr", "fr_tmc"),
        "TFX.fr" to listOf("TFX.fr", "NT1.fr", "fr_tfx"),
        "LCI.fr" to listOf("LCI.fr", "fr_lci"),
        "Gulli.fr" to listOf("Gulli.fr", "fr_gulli"),
        "6ter.fr" to listOf("6ter.fr", "fr_6ter"),
        "RMCStory.fr" to listOf("RMCStory.fr", "Numero23.fr", "fr_rmcstory"),
        "RMCDecouverte.fr" to listOf("RMCDecouverte.fr", "RMCDécouverte.fr", "fr_rmcdecouverte"),
        "CStar.fr" to listOf("CStar.fr", "CSTAR.fr", "D17.fr", "fr_cstar"),
        "InfosportPlus.fr" to listOf("InfosportPlus.fr", "Infosport.fr", "fr_infosport"),
        "CanalPlus.fr" to listOf("CanalPlus.fr", "Canal+.fr", "Canal.fr", "fr_canalplus"),
        "CanalPlusCinema.fr" to listOf("CanalPlusCinema.fr", "CanalPlusCinemas.fr", "Canal+Cinema.fr", "Canal+Cinémas.fr", "fr_canalplus_cinema"),
        "CanalPlusSeries.fr" to listOf("CanalPlusSeries.fr", "Canal+Series.fr", "Canal+Séries.fr", "fr_canalplus_series"),
        "CanalPlusKids.fr" to listOf("CanalPlusKids.fr", "CanalPlusFamily.fr", "Canal+Kids.fr", "Canal+Family.fr", "fr_canalplus_family"),
        "CanalPlusDocs.fr" to listOf("CanalPlusDocs.fr", "Canal+Docs.fr", "fr_canalplus_docs"),
        "CanalPlusBoxOffice.fr" to listOf("CanalPlusBoxOffice.fr", "Canal+BoxOffice.fr", "fr_canalplus_boxoffice"),
        "CanalPlusGrandEcran.fr" to listOf("CanalPlusGrandEcran.fr", "Canal+GrandEcran.fr", "Canal+GrandÉcran.fr", "fr_canalplus_grand_ecran"),
        "OCS.fr" to listOf("OCS.fr", "OCSMax.fr", "OCSChoc.fr", "OCSGeants.fr", "fr_ocs"),
        "CanalPlusLive1.fr" to listOf("CanalPlusLive1.fr", "Canal+Live1.fr", "CanalPlusEvent1.fr", "fr_canalplus_live1"),
        "CanalPlusLive2.fr" to listOf("CanalPlusLive2.fr", "Canal+Live2.fr", "CanalPlusEvent2.fr", "fr_canalplus_live2"),
        "CanalPlusLive3.fr" to listOf("CanalPlusLive3.fr", "Canal+Live3.fr", "fr_canalplus_live3"),
        "CanalPlusLive4.fr" to listOf("CanalPlusLive4.fr", "Canal+Live4.fr", "fr_canalplus_live4"),
        "CanalPlusLive5.fr" to listOf("CanalPlusLive5.fr", "Canal+Live5.fr", "fr_canalplus_live5"),
        "CanalPlusLive6.fr" to listOf("CanalPlusLive6.fr", "Canal+Live6.fr", "fr_canalplus_live6"),
        "CanalPlusLive7.fr" to listOf("CanalPlusLive7.fr", "Canal+Live7.fr", "fr_canalplus_live7"),
        "CanalPlusLive8.fr" to listOf("CanalPlusLive8.fr", "Canal+Live8.fr", "fr_canalplus_live8"),
        "CanalPlusLive9.fr" to listOf("CanalPlusLive9.fr", "Canal+Live9.fr", "fr_canalplus_live9"),
        "CanalPlusLive10.fr" to listOf("CanalPlusLive10.fr", "Canal+Live10.fr", "fr_canalplus_live10"),
        "CanalPlusLive11.fr" to listOf("CanalPlusLive11.fr", "Canal+Live11.fr", "fr_canalplus_live11"),
        "CanalPlusLive12.fr" to listOf("CanalPlusLive12.fr", "Canal+Live12.fr", "fr_canalplus_live12"),
        "TF1SeriesFilms.fr" to listOf("TF1SeriesFilms.fr", "TF1SériesFilms.fr", "HD1.fr", "fr_tf1_series_films"),
        "Cherie25.fr" to listOf("Cherie25.fr", "Chérie25.fr", "fr_cherie25"),
        "RTL9.fr" to listOf("RTL9.fr", "fr_rtl9"),
        "ParisPremiere.fr" to listOf("ParisPremiere.fr", "ParisPremière.fr", "fr_paris_premiere"),
        "Teva.fr" to listOf("Teva.fr", "Téva.fr", "fr_teva"),
        "CanalPlusSport.fr" to listOf("CanalPlusSport.fr", "Canal+Sport.fr", "fr_canalplus_sport"),
        "CanalPlusFoot.fr" to listOf("CanalPlusFoot.fr", "Canal+Foot.fr", "fr_canalplus_foot"),
        "CanalPlusSport360.fr" to listOf("CanalPlusSport360.fr", "Canal+Sport360.fr", "CanalPlusDecale.fr", "fr_canalplus_sport360"),
        "Eurosport1.fr" to listOf("Eurosport1.fr", "Eurosport.fr", "fr_eurosport1"),
        "Eurosport2.fr" to listOf("Eurosport2.fr", "fr_eurosport2"),
        "beINSports1.fr" to listOf("beINSports1.fr", "beINSport1.fr", "fr_bein_sports1"),
        "beINSports2.fr" to listOf("beINSports2.fr", "beINSport2.fr", "fr_bein_sports2"),
        "beINSports3.fr" to listOf("beINSports3.fr", "beINSport3.fr", "fr_bein_sports3"),
        "RMCSport1.fr" to listOf("RMCSport1.fr", "fr_rmc_sport1"),
        "RMCSport2.fr" to listOf("RMCSport2.fr", "fr_rmc_sport2"),
        "Automoto.fr" to listOf("Automoto.fr", "ABMoteurs.fr", "fr_automoto"),
        "Equidia.fr" to listOf("Equidia.fr", "fr_equidia"),
        "DisneyChannel.fr" to listOf("DisneyChannel.fr", "fr_disney_channel"),
        "CartoonNetwork.fr" to listOf("CartoonNetwork.fr", "fr_cartoon_network"),
        "Boomerang.fr" to listOf("Boomerang.fr", "fr_boomerang"),
        "Nickelodeon.fr" to listOf("Nickelodeon.fr", "fr_nickelodeon"),
        "Tiji.fr" to listOf("Tiji.fr", "TiJi.fr", "fr_tiji"),
        "CanalJ.fr" to listOf("CanalJ.fr", "fr_canal_j"),
        "TeletoonPlus.fr" to listOf("TeletoonPlus.fr", "Télétoon.fr", "fr_teletoon_plus"),
        "PiwiPlus.fr" to listOf("PiwiPlus.fr", "Piwi.fr", "fr_piwi_plus"),
        "Mangas.fr" to listOf("Mangas.fr", "fr_mangas"),
        "M6Music.fr" to listOf("M6Music.fr", "fr_m6_music"),
        "MCM.fr" to listOf("MCM.fr", "fr_mcm"),
        "NRJHits.fr" to listOf("NRJHits.fr", "fr_nrj_hits"),
        "RFMTV.fr" to listOf("RFMTV.fr", "fr_rfm_tv"),
        "TraceUrban.fr" to listOf("TraceUrban.fr", "fr_trace_urban"),
        "MTVHits.fr" to listOf("MTVHits.fr", "MTV.fr", "fr_mtv_hits"),
        "Mezzo.fr" to listOf("Mezzo.fr", "fr_mezzo"),
        "Melody.fr" to listOf("Melody.fr", "fr_melody"),
        "PlanetePlus.fr" to listOf("PlanetePlus.fr", "Planète+.fr", "fr_planete_plus"),
        "PlanetePlusCrime.fr" to listOf("PlanetePlusCrime.fr", "PlaneteCI.fr", "fr_planete_crime"),
        "PlanetePlusAventure.fr" to listOf("PlanetePlusAventure.fr", "PlaneteAE.fr", "fr_planete_aventure"),
        "NationalGeographic.fr" to listOf("NationalGeographic.fr", "NatGeo.fr", "fr_nat_geo"),
        "NatGeoWild.fr" to listOf("NatGeoWild.fr", "NationalGeographicWild.fr", "fr_nat_geo_wild"),
        "DiscoveryChannel.fr" to listOf("DiscoveryChannel.fr", "Discovery.fr", "fr_discovery"),
        "DiscoveryScience.fr" to listOf("DiscoveryScience.fr", "fr_discovery_science"),
        "UshuaiaTV.fr" to listOf("UshuaiaTV.fr", "UshuaïaTV.fr", "fr_ushuaia_tv"),
        "HistoireTV.fr" to listOf("HistoireTV.fr", "Histoire.fr", "fr_histoire_tv"),
        "TouteLHistoire.fr" to listOf("TouteLHistoire.fr", "fr_toute_lhistoire"),
        "Seasons.fr" to listOf("Seasons.fr", "fr_seasons"),
        "Animaux.fr" to listOf("Animaux.fr", "fr_animaux"),
        "beINNews.qa" to listOf("beINNews.qa", "beINSportsNews.qa", "sports_bein_news"),
      )

    val BUILT_IN_SNRT_CHANNELS: List<Channel> =
      listOf(
        Channel(
          number = 12,
          id = "snrt_al_aoula",
          nameAr = "الأولى",
          nameEn = "Al Aoula",
          logoUrl = "https://upload.wikimedia.org/wikipedia/commons/e/e4/%D8%B4%D8%B9%D8%A7%D8%B1_%D9%82%D9%86%D8%A7%D8%A9_%D8%A7%D9%84%D8%A3%D9%88%D9%84%D9%89_Al_Aoula_Tv_Logo.png",
          streamUrl = "https://cdn.live.easybroadcast.io/abr_corp/73_aloula_w1dqfwm/playlist_dvr.m3u8",
          backupStreamUrl = "https://cdnamd-hls-globecast.akamaized.net/live/ramdisk/al_aoula_inter/hls_snrt/al_aoula_inter.m3u8",
          programTitle = "الأخبار والبرامج الوطنية المغربية",
          epgId = "AlAoula.ma",
          category = CATEGORY_SNRT_MAROC,
          country = "MA",
          status = "online",
        ),
        Channel(
          number = 13,
          id = "snrt_laayoune",
          nameAr = "العيون",
          nameEn = "Laayoune TV",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Laayoune_Tv.png?width=320",
          streamUrl = "https://cdn.live.easybroadcast.io/abr_corp/73_laayoune_pgagr52/playlist_dvr.m3u8",
          backupStreamUrl = "https://cdnamd-hls-globecast.akamaized.net/live/ramdisk/al_aoula_laayoune/hls_snrt/index.m3u8",
          programTitle = "أخبار الأقاليم الجنوبية",
          epgId = "AlAoulaLaayoune.ma",
          category = CATEGORY_SNRT_MAROC,
          country = "MA",
          status = "online",
        ),
        Channel(
          number = 14,
          id = "snrt_al_maghribia",
          nameAr = "المغربية",
          nameEn = "Al Maghribia",
          logoUrl = "https://upload.wikimedia.org/wikipedia/commons/e/e3/Almaghribiax2.png",
          streamUrl = "https://cdn.live.easybroadcast.io/abr_corp/73_almaghribia_83tz85q/playlist_dvr.m3u8",
          backupStreamUrl = "https://cdnamd-hls-globecast.akamaized.net/live/ramdisk/al_maghribia_snrt/hls_snrt/index.m3u8",
          programTitle = "النشرات الإخبارية المغربية",
          epgId = "AlMaghribia.ma",
          category = CATEGORY_SNRT_MAROC,
          country = "MA",
          status = "online",
        ),
        Channel(
          number = 15,
          id = "snrt_arryadia",
          nameAr = "الرياضية",
          nameEn = "Arryadia",
          logoUrl = "https://upload.wikimedia.org/wikipedia/commons/0/03/Logo%2Barryadia%2Bmorocco.png",
          streamUrl = "https://cdn.live.easybroadcast.io/abr_corp/73_arryadia_k2tgcj0/playlist_dvr.m3u8",
          backupStreamUrl = "https://cdnamd-hls-globecast.akamaized.net/live/ramdisk/arriadia/hls_snrt/index.m3u8",
          programTitle = "الأخبار والتغطية الرياضية المباشرة",
          epgId = "Arryadia.ma",
          category = CATEGORY_SNRT_MAROC,
          country = "MA",
          status = "online",
        ),
        Channel(
          number = 16,
          id = "snrt_tamazight",
          nameAr = "تمازيغت",
          nameEn = "Tamazight",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Tamazight-tv-chaine.png?width=320",
          streamUrl = "https://cdn.live.easybroadcast.io/abr_corp/73_tamazight_tccybxt/playlist_dvr.m3u8",
          backupStreamUrl = "https://cdn.live.easybroadcast.io/ts_corp/73_tamazight_tccybxt/playlist_dvr.m3u8",
          programTitle = "النشرة الإخبارية والثقافة الأمازيغية",
          epgId = "TamazightTV.ma",
          category = CATEGORY_SNRT_MAROC,
          country = "MA",
          status = "online",
        ),
        Channel(
          number = 17,
          id = "snrt_athaqafia",
          nameAr = "الثقافية",
          nameEn = "Athaqafia",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Logo_tv_med_arrabia_nouveau.png?width=320",
          streamUrl = "https://cdn.live.easybroadcast.io/abr_corp/73_arrabia_hthcj4p/playlist_dvr.m3u8",
          backupStreamUrl = "https://cdnamd-hls-globecast.akamaized.net/live/ramdisk/arrabiaa/hls_snrt/index.m3u8",
          programTitle = "البرامج الثقافية والوثائقية",
          epgId = "Athaqafia.ma",
          category = CATEGORY_SNRT_MAROC,
          country = "MA",
          status = "online",
        ),
        Channel(
          number = 18,
          id = "snrt_assadissa",
          nameAr = "السادسة",
          nameEn = "Assadissa",
          logoUrl = "https://upload.wikimedia.org/wikipedia/commons/7/7e/Assadissa.png",
          streamUrl = "https://cdn.live.easybroadcast.io/abr_corp/73_assadissa_7b7u5n1/playlist_dvr.m3u8",
          backupStreamUrl = "https://cdnamd-hls-globecast.akamaized.net/live/ramdisk/assadissa/hls_snrt/index.m3u8",
          programTitle = "تلاوات قرآنية وبرامج دينية",
          epgId = "Assadissa.ma",
          category = CATEGORY_SNRT_MAROC,
          country = "MA",
          status = "online",
        ),
      )

    val BUILT_IN_MOROCCAN_PARTNER_CHANNELS: List<Channel> =
      listOf(
        Channel(
          number = 19,
          id = "ma_2m",
          nameAr = "دوزيم 2M",
          nameEn = "2M TV",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/2M_TV_logo.png?width=320",
          streamUrl = com.example.player.MoroccanPartnerResolver.CANONICAL_2M_PRIMARY,
          backupStreamUrl = com.example.player.MoroccanPartnerResolver.CANONICAL_2M_BACKUP,
          programTitle = "البرامج والأخبار المغربية على دوزيم",
          epgId = "2M.ma",
          category = CATEGORY_SNRT_MAROC,
          country = "MA",
          status = "online",
        ),
        Channel(
          number = 20,
          id = "ma_medi1tv",
          nameAr = "ميدي 1 تيفي",
          nameEn = "Medi1 TV",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Medi_1_TV_logo.png?width=320",
          streamUrl = com.example.player.MoroccanPartnerResolver.CANONICAL_MEDI1TV_PRIMARY,
          backupStreamUrl = com.example.player.MoroccanPartnerResolver.CANONICAL_MEDI1TV_BACKUP,
          programTitle = "الأخبار المغاربية والدولية المباشرة",
          epgId = "Medi1TV.ma",
          category = CATEGORY_SNRT_MAROC,
          country = "MA",
          status = "online",
        ),
      )

    val ALL_BUILT_IN_MOROCCAN_CHANNELS: List<Channel> =
      BUILT_IN_SNRT_CHANNELS + BUILT_IN_MOROCCAN_PARTNER_CHANNELS

    val BUILT_IN_FRANCE_TNT_CHANNELS: List<Channel> =
      listOf(
        Channel(
          number = 21,
          id = "fr_france24",
          nameAr = "فرانس 24 (فرنسية)",
          nameEn = "France 24 Français",
          logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c1/France_24_logo_%282013%29.svg/250px-France_24_logo_%282013%29.svg.png",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_FRANCE24_FR_PRIMARY,
          backupStreamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_FRANCE24_FR_BACKUP,
          programTitle = "L'information mondiale en direct",
          epgId = "France24French.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 22,
          id = "fr_arte",
          nameAr = "آرتي (ARTE الفرنسية)",
          nameEn = "ARTE Français",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Arte_Logo_2017.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_ARTE_FR_PRIMARY,
          backupStreamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_ARTE_FR_BACKUP,
          programTitle = "Culture, documentaires et cinéma",
          epgId = "Arte.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 23,
          id = "fr_tv5monde_fbs",
          nameAr = "TV5 موند (فرنسا بلجيكا سويسرا)",
          nameEn = "TV5Monde FBS",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Logo_TV5_Monde_-_2021.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_TV5_FBS_PRIMARY,
          backupStreamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_TV5_FBS_BACKUP,
          programTitle = "La chaîne francophone internationale",
          epgId = "TV5MondeFBS.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 24,
          id = "fr_tv5monde_info",
          nameAr = "TV5 موند إخبارية",
          nameEn = "TV5Monde Info",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/TV5Monde_Logo.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_TV5_INFO_PRIMARY,
          backupStreamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_TV5_INFO_BACKUP,
          programTitle = "Le journal continu TV5Monde",
          epgId = "TV5MondeInfo.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 25,
          id = "fr_franceinfo",
          nameAr = "فرانس أنفو (franceinfo:)",
          nameEn = "franceinfo:",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Franceinfo.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_FRANCEINFO_PRIMARY,
          backupStreamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_FRANCEINFO),
          programTitle = "L'actualité en temps réel • France Télévisions",
          epgId = "FranceInfo.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 26,
          id = "fr_bfmtv",
          nameAr = "بي إف إم تيفي (BFMTV)",
          nameEn = "BFMTV",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Logo_BFMTV_2019.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_BFMTV_PRIMARY,
          backupStreamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_BFMTV),
          programTitle = "Première chaîne d'information de France",
          epgId = "BFMTV.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 27,
          id = "fr_cnews",
          nameAr = "سي نيوز (CNEWS)",
          nameEn = "CNEWS",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/CNews_logo.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_CNEWS_PRIMARY,
          backupStreamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_CNEWS),
          programTitle = "Le direct CNEWS",
          epgId = "CNews.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 28,
          id = "fr_euronews",
          nameAr = "يورونيوز (فرنسية)",
          nameEn = "Euronews Français",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Euronews._2016_alternative_logo.png?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_EURONEWS_FR_PRIMARY,
          backupStreamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_EURONEWS_FR),
          programTitle = "L'actualité européenne en français",
          epgId = "EuronewsFrench.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 29,
          id = "fr_bfmbusiness",
          nameAr = "بي إف إم بزنس (BFM Business)",
          nameEn = "BFM Business",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Logo_BFM_Business_2020.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_BFM_BUSINESS_PRIMARY,
          backupStreamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_BFM_BUSINESS),
          programTitle = "Économie, bourse et entreprises en direct",
          epgId = "BFMBusiness.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 30,
          id = "fr_lequipe",
          nameAr = "ليكيب الرياضية (L'Équipe)",
          nameEn = "L'Équipe",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Logo-lequipe.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_LEQUIPE_PRIMARY,
          backupStreamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_LEQUIPE),
          programTitle = "Sport en direct, débats et compétitions",
          epgId = "LEquipe.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 31,
          id = "fr_france2",
          nameAr = "فرانس 2 (France 2)",
          nameEn = "France 2",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/France_2_2018.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_FRANCE2_PRIMARY,
          backupStreamUrl = "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/francetv/backup/france2.m3u8",
          programTitle = "France Télévisions • Chaîne généraliste",
          epgId = "France2.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 32,
          id = "fr_france3",
          nameAr = "فرانس 3 (France 3)",
          nameEn = "France 3",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/France_3_2018.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_FRANCE3_PRIMARY,
          backupStreamUrl = "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/francetv/backup/france3.m3u8",
          programTitle = "France Télévisions • Information et régions",
          epgId = "France3.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 33,
          id = "fr_france5",
          nameAr = "فرانس 5 (France 5)",
          nameEn = "France 5",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/France_5_2018.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_FRANCE5_PRIMARY,
          backupStreamUrl = "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/francetv/backup/france5.m3u8",
          programTitle = "France Télévisions • Culture et documentaires",
          epgId = "France5.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 34,
          id = "fr_tf1",
          nameAr = "تي إف 1 (TF1)",
          nameEn = "TF1",
          logoUrl = "https://fr.wikipedia.org/wiki/Special:FilePath/Logo_TF1_2013.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_TF1_PRIMARY,
          backupStreamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_TF1_PARATV,
          programTitle = "TF1+ • Chaîne généraliste en direct",
          epgId = "TF1.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 35,
          id = "fr_m6",
          nameAr = "إم 6 (M6)",
          nameEn = "M6",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Logo_M6_(2020).svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_M6_PRIMARY,
          backupStreamUrl = "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/m6plus/m6.m3u8",
          programTitle = "M6+ • Chaîne généraliste en direct",
          epgId = "M6.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 36,
          id = "fr_france4",
          nameAr = "فرانس 4 (France 4)",
          nameEn = "France 4",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/France_4_2018.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_FRANCE4_PRIMARY,
          backupStreamUrl = "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/francetv/backup/france4.m3u8",
          programTitle = "France Télévisions • Culture et jeunesse",
          epgId = "France4.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 37,
          id = "fr_w9",
          nameAr = "دبليو 9 (W9)",
          nameEn = "W9",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/W9_2018.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_W9_PRIMARY,
          backupStreamUrl = "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/m6plus/w9.m3u8",
          programTitle = "M6+ • Divertissement et musique",
          epgId = "W9.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 38,
          id = "fr_tmc",
          nameAr = "تي إم سي (TMC)",
          nameEn = "TMC",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/TMC_logo_2016.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_TMC_PRIMARY,
          backupStreamUrl = "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/backup/tmc.m3u8",
          programTitle = "TF1+ • Divertissement et magazines",
          epgId = "TMC.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 39,
          id = "fr_tfx",
          nameAr = "تي إف إكس (TFX)",
          nameEn = "TFX",
          logoUrl = "https://fr.wikipedia.org/wiki/Special:FilePath/TFX_logo.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_TFX_PRIMARY,
          backupStreamUrl = "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/backup/tfx.m3u8",
          programTitle = "TF1+ • Séries et divertissement",
          epgId = "TFX.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 40,
          id = "fr_lci",
          nameAr = "إل سي آي (LCI)",
          nameEn = "LCI",
          logoUrl = "https://fr.wikipedia.org/wiki/Special:FilePath/LCI_-_Logo_(Ao%C3%BBt_2017).svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_LCI_PRIMARY,
          backupStreamUrl = "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/tf1plus/backup/lci.m3u8",
          programTitle = "L'info en continu • Groupe TF1",
          epgId = "LCI.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 41,
          id = "fr_gulli",
          nameAr = "غولي (Gulli)",
          nameEn = "Gulli",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Logo_Gulli_2023.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_GULLI_PRIMARY,
          backupStreamUrl = "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/m6/gulli.m3u8",
          programTitle = "Jeunesse et famille en direct",
          epgId = "Gulli.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 42,
          id = "fr_6ter",
          nameAr = "6 تير (6ter)",
          nameEn = "6ter",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Logo_6ter_2016.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_6TER_PRIMARY,
          backupStreamUrl = "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/m6plus/6ter.m3u8",
          programTitle = "M6+ • Cinéma, séries et famille",
          epgId = "6ter.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 43,
          id = "fr_rmcstory",
          nameAr = "آر إم سي ستوري (RMC Story)",
          nameEn = "RMC Story",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/RMC_Story_logo_2018.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_RMC_STORY_PRIMARY,
          backupStreamUrl = "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/bfmrmc/rmcstory.m3u8",
          programTitle = "RMC BFM Play • Documentaires et société",
          epgId = "RMCStory.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 44,
          id = "fr_rmcdecouverte",
          nameAr = "آر إم سي ديكوفيرت (RMC Découverte)",
          nameEn = "RMC Découverte",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Logo_RMC_D%C3%A9couverte_2017.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_RMC_DECOUVERTE_PRIMARY,
          backupStreamUrl = "https://raw.githubusercontent.com/Paradise-91/ParaTV/main/streams/bfmrmc/rmcdecouverte.m3u8",
          programTitle = "RMC BFM Play • Découverte et sciences",
          epgId = "RMCDecouverte.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 45,
          id = "fr_cstar",
          nameAr = "سي ستار (CStar)",
          nameEn = "CStar",
          logoUrl = "https://fr.wikipedia.org/wiki/Special:FilePath/Logo_CStar_2016.svg?width=320",
          streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_CSTAR_PRIMARY,
          backupStreamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_CSTAR),
          programTitle = "Musique, clips et divertissement",
          epgId = "CStar.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 46,
          id = "fr_canalplus",
          nameAr = "كنال+ (Canal+)",
          nameEn = "Canal+",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Canal%2B_2024.svg?width=320",
          streamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_CANALPLUS),
          backupStreamUrl = "",
          programTitle = "Cinéma, séries et sport en direct",
          epgId = "CanalPlus.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 47,
          id = "fr_canalplus_cinema",
          nameAr = "كنال+ سينما(ز) (Canal+ Cinéma)",
          nameEn = "Canal+ Cinéma(s)",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Canal%2B_Cin%C3%A9ma(s)_2023.svg?width=320",
          streamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_CANALPLUS_CINEMA),
          backupStreamUrl = "",
          programTitle = "Cinéma et grands films en direct",
          epgId = "CanalPlusCinema.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 48,
          id = "fr_canalplus_series",
          nameAr = "كنال+ سيريز (Canal+ Séries)",
          nameEn = "Canal+ Séries",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Canal%2B_S%C3%A9ries_2023.svg?width=320",
          streamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_CANALPLUS_SERIES),
          backupStreamUrl = "",
          programTitle = "Séries françaises et internationales",
          epgId = "CanalPlusSeries.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 49,
          id = "fr_canalplus_family",
          nameAr = "كنال+ فاميلي / كيدز (Canal+ Kids)",
          nameEn = "Canal+ Family",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Canal%2B_Kids_2023.svg?width=320",
          streamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_CANALPLUS_FAMILY),
          backupStreamUrl = "",
          programTitle = "Cinéma et divertissement en famille",
          epgId = "CanalPlusKids.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 50,
          id = "fr_canalplus_docs",
          nameAr = "كنال+ دوكس (Canal+ Docs)",
          nameEn = "Canal+ Docs",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Canal%2B_Docs_2023.svg?width=320",
          streamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_CANALPLUS_DOCS),
          backupStreamUrl = "",
          programTitle = "Documentaires et découverte",
          epgId = "CanalPlusDocs.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 51,
          id = "fr_canalplus_boxoffice",
          nameAr = "كنال+ بوكس أوفيس (Canal+ Box Office)",
          nameEn = "Canal+ Box Office",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Canal%2B_Box_Office_2023.svg?width=320",
          streamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_CANALPLUS_BOXOFFICE),
          backupStreamUrl = "",
          programTitle = "Grands succès du box-office",
          epgId = "CanalPlusBoxOffice.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 52,
          id = "fr_canalplus_grand_ecran",
          nameAr = "كنال+ غراند إيكران (Canal+ Grand Écran)",
          nameEn = "Canal+ Grand Écran",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Canal%2B_Grand_%C3%89cran_2023.svg?width=320",
          streamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_CANALPLUS_GRAND_ECRAN),
          backupStreamUrl = "",
          programTitle = "Les grands classiques du cinéma",
          epgId = "CanalPlusGrandEcran.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 53,
          id = "fr_ocs",
          nameAr = "أو سي إس (OCS)",
          nameEn = "OCS",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Logo_OCS_2022.svg?width=320",
          streamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_OCS),
          backupStreamUrl = "",
          programTitle = "Cinéma et séries OCS",
          epgId = "OCS.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 54,
          id = "fr_canalplus_live1",
          nameAr = "كنال+ لايف 1 (Canal+ Live 1)",
          nameEn = "Canal+ Live 1",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Canal%2B_2024.svg?width=320",
          streamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_CANALPLUS_LIVE1),
          backupStreamUrl = "",
          programTitle = "Événements et direct Canal+",
          epgId = "CanalPlusLive1.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 55,
          id = "fr_canalplus_live2",
          nameAr = "كنال+ لايف 2 (Canal+ Live 2)",
          nameEn = "Canal+ Live 2",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Canal%2B_2024.svg?width=320",
          streamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_CANALPLUS_LIVE2),
          backupStreamUrl = "",
          programTitle = "Événements et direct Canal+",
          epgId = "CanalPlusLive2.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 56,
          id = "fr_tf1_series_films",
          nameAr = "تي إف 1 سيريز أفلام (TF1 Séries Films)",
          nameEn = "TF1 Séries Films",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/TF1_S%C3%A9ries_Films_2018.svg?width=320",
          streamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_TF1_SERIES_FILMS),
          backupStreamUrl = "",
          programTitle = "TF1+ • Séries et cinéma",
          epgId = "TF1SeriesFilms.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 57,
          id = "fr_cherie25",
          nameAr = "شيري 25 (Chérie 25)",
          nameEn = "Chérie 25",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Ch%C3%A9rie_25_logo_2015.svg?width=320",
          streamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_CHERIE25),
          backupStreamUrl = "",
          programTitle = "Cinéma, fictions et magazines",
          epgId = "Cherie25.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 58,
          id = "fr_rtl9",
          nameAr = "آر تي إل 9 (RTL9)",
          nameEn = "RTL9",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/RTL9_2017.svg?width=320",
          streamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_RTL9),
          backupStreamUrl = "",
          programTitle = "Cinéma et séries d'action",
          epgId = "RTL9.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 59,
          id = "fr_paris_premiere",
          nameAr = "باريس بروميير (Paris Première)",
          nameEn = "Paris Première",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Paris_Premi%C3%A8re_2014.svg?width=320",
          streamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_PARIS_PREMIERE),
          backupStreamUrl = "",
          programTitle = "Culture, cinéma et spectacles",
          epgId = "ParisPremiere.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 60,
          id = "fr_teva",
          nameAr = "تيفا (Téva)",
          nameEn = "Téva",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Logo_T%C3%A9va_2024.svg?width=320",
          streamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_TEVA),
          backupStreamUrl = "",
          programTitle = "M6+ • Séries et lifestyle",
          epgId = "Teva.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 61,
          id = "fr_canalplus_sport",
          nameAr = "كنال+ سبورت (Canal+ Sport)",
          nameEn = "Canal+ Sport",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Canal%2B_Sport_2023.svg?width=320",
          streamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_CANALPLUS_SPORT),
          backupStreamUrl = "",
          programTitle = "Compétitions et magazines sportifs",
          epgId = "CanalPlusSport.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 62,
          id = "fr_canalplus_foot",
          nameAr = "كنال+ فوت (Canal+ Foot)",
          nameEn = "Canal+ Foot",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Canal%2B_Foot_2023.svg?width=320",
          streamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_CANALPLUS_FOOT),
          backupStreamUrl = "",
          programTitle = "Football européen et ligues majeures",
          epgId = "CanalPlusFoot.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
        Channel(
          number = 63,
          id = "fr_canalplus_sport360",
          nameAr = "كنال+ سبورت 360 (Canal+ Sport 360)",
          nameEn = "Canal+ Sport 360",
          logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Canal%2B_Sport_360_2023.svg?width=320",
          streamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_CANALPLUS_SPORT360),
          backupStreamUrl = "",
          programTitle = "Sports mécaniques, rugby et omnisports",
          epgId = "CanalPlusSport360.fr",
          category = CATEGORY_FRANCE_TNT,
          country = "FR",
          status = "online",
        ),
      )

    private val BASE_NEWS_CHANNELS: List<Channel> =
      listOf(
        Channel(
          number = 1,
          id = "aljazeera_ar",
          nameAr = "الجزيرة",
          nameEn = "Al Jazeera Arabic",
          logoUrl = "https://upload.wikimedia.org/wikipedia/ar/thumb/7/71/Aljazeera.svg/240px-Aljazeera.svg.png",
          streamUrl = "https://live-hls-web-aja.getaj.net/AJA/index.m3u8",
          backupStreamUrl = "https://live-hls-web-aja-cdn.getaj.net/AJA/index.m3u8",
          programTitle = "24/7 Live News Coverage",
          epgId = "AlJazeera.qa",
          category = CATEGORY_NEWS,
          country = "QA",
        ),
        Channel(
          number = 2,
          id = "aljazeera_now",
          nameAr = "الجزيرة الآن",
          nameEn = "Al Jazeera Now",
          logoUrl = "https://upload.wikimedia.org/wikipedia/ar/thumb/7/71/Aljazeera.svg/240px-Aljazeera.svg.png",
          streamUrl = "https://live-hls-web-ajm.getaj.net/AJM/index.m3u8",
          backupStreamUrl = "https://live-hls-web-ajm24-fa.getaj.net/AJM24/index.m3u8",
          programTitle = "البث المباشر للأخبار العاجلة",
          epgId = "AlJazeeraMubasher.qa",
          category = CATEGORY_NEWS,
          country = "QA",
        ),
        Channel(
          number = 3,
          id = "alarabiya",
          nameAr = "العربية",
          nameEn = "Al Arabiya",
          logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/e/e0/Al-Arabiya_new_logo.svg/250px-Al-Arabiya_new_logo.svg.png",
          streamUrl = "https://live.alarabiya.net/alarabiapublish/alarabiya.smil/playlist.m3u8",
          backupStreamUrl = "https://live.alarabiya.net/alarabiapublish/alarabiya.smil/playlist_1080p.m3u8",
          programTitle = "Main News Bulletin",
          epgId = "AlArabiya.ae",
          category = CATEGORY_NEWS,
          country = "SA",
        ),
        Channel(
          number = 4,
          id = "alhadath",
          nameAr = "الحدث",
          nameEn = "Al Hadath",
          logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/3/3e/Al_Hadath_TV_logo_2023.svg/250px-Al_Hadath_TV_logo_2023.svg.png",
          streamUrl = "https://av.alarabiya.net/alarabiapublish/alhadath.smil/playlist.m3u8",
          backupStreamUrl = "https://live.alarabiya.net/alarabiapublish/alhadath.smil/playlist.m3u8",
          programTitle = "Breaking News & Analysis",
          epgId = "AlHadath.ae",
          category = CATEGORY_NEWS,
          country = "SA",
        ),
        Channel(
          number = 5,
          id = "skynews_arabia",
          nameAr = "سكاي نيوز عربية",
          nameEn = "Sky News Arabia",
          logoUrl = "https://upload.wikimedia.org/wikipedia/en/thumb/f/fd/Sky_News_Arabia_2022_logo.svg/320px-Sky_News_Arabia_2022_logo.svg.png",
          streamUrl = "https://stream.skynewsarabia.com/ott/ott.m3u8",
          backupStreamUrl = "https://live-stream.skynewsarabia.com/c-horizontal-channel/horizontal-stream/index.m3u8",
          programTitle = "Live Newsroom",
          epgId = "SkyNewsArabia.ae",
          category = CATEGORY_NEWS,
          country = "AE",
        ),
        Channel(
          number = 6,
          id = "france24_ar",
          nameAr = "فرانس 24",
          nameEn = "France 24 Arabic",
          logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c1/France_24_logo_%282013%29.svg/250px-France_24_logo_%282013%29.svg.png",
          streamUrl = com.example.player.NewsStreamResolver.FRANCE24_CANONICAL_PRIMARY,
          backupStreamUrl = com.example.player.NewsStreamResolver.FRANCE24_CANONICAL_BACKUP,
          programTitle = "World News 24/7",
          epgId = "France24Arabic.fr",
          category = CATEGORY_NEWS,
          country = "FR",
        ),
      )

    val BUILT_IN_NEWS_EXTRA_CHANNELS: List<Channel> =
      listOf(
        Channel(
          number = 64,
          id = "sports_bein_news",
          nameAr = "بين سبورت الإخبارية",
          nameEn = "beIN Sports News",
          logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/3/3e/BeIN_Sports_logo.svg/320px-BeIN_Sports_logo.svg.png",
          streamUrl = com.example.player.NewsStreamResolver.BEIN_NEWS_CANONICAL_PRIMARY,
          backupStreamUrl = com.example.player.NewsStreamResolver.BEIN_NEWS_CANONICAL_BACKUP,
          programTitle = "الأخبار الرياضية المباشرة والتغطيات الخاصة",
          epgId = "beINNews.qa",
          category = CATEGORY_NEWS,
          country = "QA",
          status = "online",
        ),
      )

    val BUILT_IN_VAVOO_EXTRA_CHANNELS: List<Channel> =
      buildList {
        add(
          Channel(
            number = 65,
            id = "fr_infosport",
            nameAr = "إنفوسبورت+",
            nameEn = "Infosport+",
            logoUrl = "https://fr.wikipedia.org/wiki/Special:FilePath/Infosport%2B_2015.svg?width=320",
            streamUrl = com.example.player.FranceTntStreamResolver.CANONICAL_INFOSPORT_PRIMARY,
            backupStreamUrl = com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_INFOSPORT),
            programTitle = "Toute l'actualité sportive en direct",
            epgId = "InfosportPlus.fr",
            category = CATEGORY_FRANCE_TNT,
            country = "FR",
            status = "online",
          )
        )
        // Canal+ Live 3..12
        for (liveIdx in 3..12) {
          val key = "fr_canalplus_live$liveIdx"
          add(
            Channel(
              number = 63 + liveIdx,
              id = key,
              nameAr = "كنال+ لايف $liveIdx (Canal+ Live $liveIdx)",
              nameEn = "Canal+ Live $liveIdx",
              logoUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/Canal%2B_2024.svg?width=320",
              streamUrl = com.example.player.VavooStreamResolver.vavooUriFor(key),
              backupStreamUrl = "",
              programTitle = "Événements et direct Canal+",
              epgId = "CanalPlusLive$liveIdx.fr",
              category = CATEGORY_VAVOO,
              country = "FR",
              status = "online",
            )
          )
        }
        fun vavooChannel(
          id: String,
          nameAr: String,
          nameEn: String,
          logoUrl: String,
          programTitle: String,
          epgId: String,
        ) = Channel(
          number = 0,
          id = id,
          nameAr = nameAr,
          nameEn = nameEn,
          logoUrl = logoUrl,
          streamUrl = com.example.player.VavooStreamResolver.vavooUriFor(id),
          backupStreamUrl = "",
          programTitle = programTitle,
          epgId = epgId,
          category = CATEGORY_VAVOO,
          country = "FR",
          status = "online",
        )
        // Vavoo Sports
        add(vavooChannel("fr_eurosport1", "يوروسبورت 1 (Eurosport 1)", "Eurosport 1", "https://commons.wikimedia.org/wiki/Special:FilePath/Eurosport_1_logo_(2015).svg?width=320", "Compétitions sportives en direct", "Eurosport1.fr"))
        add(vavooChannel("fr_eurosport2", "يوروسبورت 2 (Eurosport 2)", "Eurosport 2", "https://commons.wikimedia.org/wiki/Special:FilePath/Eurosport_2_logo_(2015).svg?width=320", "Sport international en direct", "Eurosport2.fr"))
        add(vavooChannel("fr_bein_sports1", "بين سبورت 1 فرنسية (beIN Sports 1)", "beIN Sports 1 FR", "https://upload.wikimedia.org/wikipedia/commons/thumb/3/3e/BeIN_Sports_logo.svg/320px-BeIN_Sports_logo.svg.png", "Football et grands événements", "beINSports1.fr"))
        add(vavooChannel("fr_bein_sports2", "بين سبورت 2 فرنسية (beIN Sports 2)", "beIN Sports 2 FR", "https://upload.wikimedia.org/wikipedia/commons/thumb/3/3e/BeIN_Sports_logo.svg/320px-BeIN_Sports_logo.svg.png", "Ligues européennes en direct", "beINSports2.fr"))
        add(vavooChannel("fr_bein_sports3", "بين سبورت 3 فرنسية (beIN Sports 3)", "beIN Sports 3 FR", "https://upload.wikimedia.org/wikipedia/commons/thumb/3/3e/BeIN_Sports_logo.svg/320px-BeIN_Sports_logo.svg.png", "Tennis, handball et omnisports", "beINSports3.fr"))
        add(vavooChannel("fr_rmc_sport1", "آر إم سي سبورت 1 (RMC Sport 1)", "RMC Sport 1", "https://commons.wikimedia.org/wiki/Special:FilePath/Logo_RMC_Sport_2018.svg?width=320", "Football et sports de combat", "RMCSport1.fr"))
        add(vavooChannel("fr_rmc_sport2", "آر إم سي سبورت 2 (RMC Sport 2)", "RMC Sport 2", "https://commons.wikimedia.org/wiki/Special:FilePath/Logo_RMC_Sport_2018.svg?width=320", "Omnisports et compétitions en direct", "RMCSport2.fr"))
        add(vavooChannel("fr_automoto", "أوتوموتو (Automoto)", "Automoto La Chaîne", "https://commons.wikimedia.org/wiki/Special:FilePath/Automoto_la_chaine.png?width=320", "Sports mécaniques et automobile", "Automoto.fr"))
        add(vavooChannel("fr_equidia", "إيكويديا (Equidia)", "Equidia", "https://commons.wikimedia.org/wiki/Special:FilePath/Equidia_logo_2018.svg?width=320", "Courses hippiques en direct", "Equidia.fr"))
        // Vavoo Enfants
        add(vavooChannel("fr_disney_channel", "ديزني تشانيل (Disney Channel)", "Disney Channel FR", "https://commons.wikimedia.org/wiki/Special:FilePath/2024_Disney_Channel_logo.svg?width=320", "Dessins animés et séries jeunesse", "DisneyChannel.fr"))
        add(vavooChannel("fr_cartoon_network", "كارتون نتورك (Cartoon Network)", "Cartoon Network FR", "https://commons.wikimedia.org/wiki/Special:FilePath/Cartoon_Network_2010_logo.svg?width=320", "Animation et humour jeunesse", "CartoonNetwork.fr"))
        add(vavooChannel("fr_boomerang", "بوميرانغ (Boomerang)", "Boomerang FR", "https://commons.wikimedia.org/wiki/Special:FilePath/Boomerang_logo_2014.svg?width=320", "Classiques de l'animation", "Boomerang.fr"))
        add(vavooChannel("fr_nickelodeon", "نيكلوديون (Nickelodeon)", "Nickelodeon FR", "https://commons.wikimedia.org/wiki/Special:FilePath/Nickelodeon_2023_logo.svg?width=320", "Séries et animation jeunesse", "Nickelodeon.fr"))
        add(vavooChannel("fr_tiji", "تيجي (TiJi)", "TiJi", "https://commons.wikimedia.org/wiki/Special:FilePath/TiJi_2016.svg?width=320", "Éveil et programmes tout-petits", "Tiji.fr"))
        add(vavooChannel("fr_canal_j", "كنال جي (Canal J)", "Canal J", "https://commons.wikimedia.org/wiki/Special:FilePath/Logo_Canal_J_2016.svg?width=320", "Aventures et animation jeunesse", "CanalJ.fr"))
        add(vavooChannel("fr_teletoon_plus", "تيليتون+ (TéléTOON+)", "TéléTOON+", "https://commons.wikimedia.org/wiki/Special:FilePath/T%C3%A9l%C3%A9toon%2B_2017.svg?width=320", "Dessins animés et jeunesse", "TeletoonPlus.fr"))
        add(vavooChannel("fr_piwi_plus", "بيوي+ (Piwi+)", "Piwi+", "https://commons.wikimedia.org/wiki/Special:FilePath/Piwi%2B_logo_2017.svg?width=320", "Programmes préscolaires", "PiwiPlus.fr"))
        add(vavooChannel("fr_mangas", "مانغاز (Mangas)", "Mangas", "https://commons.wikimedia.org/wiki/Special:FilePath/Logo_Mangas_2014.svg?width=320", "Animés japonais et mangas", "Mangas.fr"))
        // Vavoo Musique
        add(vavooChannel("fr_m6_music", "إم 6 ميوزيك (M6 Music)", "M6 Music", "https://commons.wikimedia.org/wiki/Special:FilePath/M6_Music_logo_2020.svg?width=320", "Clips et hits musicaux", "M6Music.fr"))
        add(vavooChannel("fr_mcm", "إم سي إم (MCM)", "MCM", "https://commons.wikimedia.org/wiki/Special:FilePath/MCM_2021.svg?width=320", "Musique pop et divertissement", "MCM.fr"))
        add(vavooChannel("fr_nrj_hits", "إن آر جي هيتس (NRJ Hits)", "NRJ Hits", "https://commons.wikimedia.org/wiki/Special:FilePath/NRJ_Hits_logo.svg?width=320", "Les plus grands hits du moment", "NRJHits.fr"))
        add(vavooChannel("fr_rfm_tv", "آر إف إم تيفي (RFM TV)", "RFM TV", "https://commons.wikimedia.org/wiki/Special:FilePath/RFM_TV_2014.svg?width=320", "Le meilleur de la musique", "RFMTV.fr"))
        add(vavooChannel("fr_trace_urban", "تراس أوربان (Trace Urban)", "Trace Urban", "https://commons.wikimedia.org/wiki/Special:FilePath/TRACE_Urban_logo.svg?width=320", "Musique urbaine, hip-hop et R&B", "TraceUrban.fr"))
        add(vavooChannel("fr_mtv_hits", "إم تي في هيتس (MTV Hits)", "MTV Hits FR", "https://commons.wikimedia.org/wiki/Special:FilePath/MTV_Hits_2021_logo.svg?width=320", "Clips musicaux non-stop", "MTVHits.fr"))
        add(vavooChannel("fr_mezzo", "ميزو (Mezzo)", "Mezzo", "https://commons.wikimedia.org/wiki/Special:FilePath/Mezzo_logo_2017.svg?width=320", "Musique classique, opéra et jazz", "Mezzo.fr"))
        add(vavooChannel("fr_melody", "ميلودي (Melody)", "Melody TV", "https://commons.wikimedia.org/wiki/Special:FilePath/Melody_logo_2014.svg?width=320", "Variétés et chanson française", "Melody.fr"))
        // Vavoo Documentaires
        add(vavooChannel("fr_planete_plus", "بلانيت+ (Planète+)", "Planète+", "https://commons.wikimedia.org/wiki/Special:FilePath/Plan%C3%A8te%2B_2016.svg?width=320", "Documentaires histoire et société", "PlanetePlus.fr"))
        add(vavooChannel("fr_planete_crime", "بلانيت+ كرايم (Planète+ Crime)", "Planète+ Crime", "https://commons.wikimedia.org/wiki/Special:FilePath/Plan%C3%A8te%2B_Crime_2021.svg?width=320", "Enquêtes et faits divers", "PlanetePlusCrime.fr"))
        add(vavooChannel("fr_planete_aventure", "بلانيت+ أفنتور (Planète+ Aventure)", "Planète+ Aventure", "https://commons.wikimedia.org/wiki/Special:FilePath/Plan%C3%A8te%2B_Aventure_2021.svg?width=320", "Aventure, nature et exploration", "PlanetePlusAventure.fr"))
        add(vavooChannel("fr_nat_geo", "ناشيونال جيوغرافيك (National Geographic)", "National Geographic FR", "https://commons.wikimedia.org/wiki/Special:FilePath/Natgeologo.svg?width=320", "Science, nature et découvertes", "NationalGeographic.fr"))
        add(vavooChannel("fr_nat_geo_wild", "ناشيونال جيوغرافيك وايلد (Nat Geo Wild)", "Nat Geo Wild FR", "https://commons.wikimedia.org/wiki/Special:FilePath/National_Geographic_Wild_logo.svg?width=320", "Faune sauvage et nature", "NatGeoWild.fr"))
        add(vavooChannel("fr_discovery", "ديسكفري (Discovery Channel)", "Discovery Channel FR", "https://commons.wikimedia.org/wiki/Special:FilePath/2019_Discovery_logo.svg?width=320", "Ingénierie, survie et découvertes", "DiscoveryChannel.fr"))
        add(vavooChannel("fr_discovery_science", "ديسكفري ساينس (Discovery Science)", "Discovery Science FR", "https://commons.wikimedia.org/wiki/Special:FilePath/Discovery_Science_2017.svg?width=320", "Sciences, espace et technologies", "DiscoveryScience.fr"))
        add(vavooChannel("fr_ushuaia_tv", "أوشوايا تيفي (Ushuaïa TV)", "Ushuaïa TV", "https://commons.wikimedia.org/wiki/Special:FilePath/Ushua%C3%AFa_TV_logo_2015.svg?width=320", "Environnement et grands espaces", "UshuaiaTV.fr"))
        add(vavooChannel("fr_histoire_tv", "هيستوار تيفي (Histoire TV)", "Histoire TV", "https://commons.wikimedia.org/wiki/Special:FilePath/Histoire_TV_2019.svg?width=320", "Histoire, civilisations et patrimoine", "HistoireTV.fr"))
        add(vavooChannel("fr_toute_lhistoire", "توت ليستوار (Toute l'Histoire)", "Toute l'Histoire", "https://commons.wikimedia.org/wiki/Special:FilePath/Logo_Toute_l%27Histoire_2015.svg?width=320", "Documentaires historiques", "TouteLHistoire.fr"))
        add(vavooChannel("fr_seasons", "سيزونز (Seasons)", "Seasons", "https://commons.wikimedia.org/wiki/Special:FilePath/Seasons_2015.svg?width=320", "Nature, pêche et plein air", "Seasons.fr"))
        add(vavooChannel("fr_animaux", "أنيمو (Animaux)", "Animaux", "https://commons.wikimedia.org/wiki/Special:FilePath/Animaux_logo_2014.svg?width=320", "Monde animalier et biodiversité", "Animaux.fr"))
      }

    val INSTANT_FALLBACK_CHANNELS: List<Channel> =
      (BASE_NEWS_CHANNELS + ALL_BUILT_IN_MOROCCAN_CHANNELS + BUILT_IN_FRANCE_TNT_CHANNELS + BUILT_IN_NEWS_EXTRA_CHANNELS + BUILT_IN_VAVOO_EXTRA_CHANNELS)
        .mapIndexed { index, ch ->
          ch.copy(number = index + 1)
        }

    fun normalizeCategoryKey(raw: String): String {
      val trimmed = raw.trim()
      return when {
        trimmed.equals(CATEGORY_NEWS, ignoreCase = true) ||
          trimmed.equals("الأخبار", ignoreCase = true) ||
          trimmed.equals("actualités", ignoreCase = true) -> CATEGORY_NEWS
        trimmed.equals(CATEGORY_SNRT_MAROC, ignoreCase = true) ||
          trimmed.equals("snrt", ignoreCase = true) ||
          trimmed.equals("maroc", ignoreCase = true) ||
          trimmed.equals("moroccan tv", ignoreCase = true) ||
          trimmed.equals("chaînes maroc", ignoreCase = true) ||
          trimmed.equals("القنوات المغربية", ignoreCase = true) -> CATEGORY_SNRT_MAROC
        trimmed.equals(CATEGORY_FRANCE_TNT, ignoreCase = true) ||
          trimmed.equals("tnt", ignoreCase = true) ||
          trimmed.equals("tnt france", ignoreCase = true) ||
          trimmed.equals("tnt الفرنسية", ignoreCase = true) -> CATEGORY_FRANCE_TNT
        trimmed.equals(CATEGORY_VAVOO, ignoreCase = true) -> CATEGORY_VAVOO
        VavooSubCategory.fromKey(trimmed) != null -> VavooSubCategory.fromKey(trimmed)!!.categoryKey
        else -> trimmed
      }
    }

    fun preferredOrderKey(channel: Channel): String {
      val epg = channel.epgId.trim().lowercase(Locale.US)
      val id = channel.id.trim().lowercase(Locale.US)
      return if (epg.isNotEmpty() && epg != id) "epg:$epg" else "id:$id"
    }

    fun stableOrderKeysFor(channel: Channel): Set<String> {
      val set = LinkedHashSet<String>()
      val id = channel.id.trim().lowercase(Locale.US)
      val epg = channel.epgId.trim().lowercase(Locale.US)
      if (id.isNotEmpty()) {
        set.add("id:$id")
        set.add(id)
      }
      if (epg.isNotEmpty()) {
        set.add("epg:$epg")
        set.add(epg)
      }
      return set
    }

    fun applyCategoryChannelOrders(
      channels: List<Channel>,
      customOrders: Map<String, List<String>>,
    ): List<Channel> {
      if (channels.isEmpty() || customOrders.isEmpty()) return channels

      val normalizedOrders =
        customOrders.entries.associate { (k, v) -> normalizeCategoryKey(k).lowercase(Locale.US) to v }

      val categoriesOrder =
        channels
          .map { normalizeCategoryKey(it.category) }
          .distinctBy { it.lowercase(Locale.US) }

      val byCategory =
        channels.groupBy { normalizeCategoryKey(it.category).lowercase(Locale.US) }

      val reordered = ArrayList<Channel>(channels.size)
      categoriesOrder.forEach { cat ->
        val catKey = cat.lowercase(Locale.US)
        val group = byCategory[catKey].orEmpty()
        val desiredOrder = normalizedOrders[catKey]
        if (desiredOrder.isNullOrEmpty()) {
          reordered.addAll(group)
        } else {
          val remaining = group.toMutableList()
          desiredOrder.forEach { targetKey ->
            val normTarget = targetKey.trim().lowercase(Locale.US)
            val idx = remaining.indexOfFirst { ch -> normTarget in stableOrderKeysFor(ch) }
            if (idx >= 0) {
              reordered.add(remaining.removeAt(idx))
            }
          }
          reordered.addAll(remaining)
        }
      }

      return reordered.mapIndexed { idx, ch -> ch.copy(number = idx + 1) }
    }

    private val REMOVED_CHANNEL_IDS =
      setOf(
        "fr_lcp",
        "fr_publicsenat",
        "lcp",
        "publicsenat",
        "lcp.fr",
        "publicsenat.fr",
        "fr_kto",
        "kto",
        "ktotv.fr",
        "kto.fr",
      )

    fun ensureBuiltInSnrtChannels(data: PlaylistData): PlaylistData {
      val moroccanById = ALL_BUILT_IN_MOROCCAN_CHANNELS.associateBy { it.id.trim().lowercase(Locale.US) }
      val moroccanByEpg = ALL_BUILT_IN_MOROCCAN_CHANNELS.associateBy { it.epgId.trim().lowercase(Locale.US) }
      val franceById = BUILT_IN_FRANCE_TNT_CHANNELS.associateBy { it.id.trim().lowercase(Locale.US) }
      val franceByEpg = BUILT_IN_FRANCE_TNT_CHANNELS.associateBy { it.epgId.trim().lowercase(Locale.US) }

      val filteredChannels =
        data.channels.filterNot { existing ->
          existing.id.trim().lowercase(Locale.US) in REMOVED_CHANNEL_IDS ||
            existing.epgId.trim().lowercase(Locale.US) in REMOVED_CHANNEL_IDS
        }

      val upgradedExisting =
        filteredChannels.map { existing ->
          val canonical =
            moroccanById[existing.id.trim().lowercase(Locale.US)]
              ?: moroccanByEpg[existing.epgId.trim().lowercase(Locale.US)]
          if (canonical != null) {
            val partnerKey = com.example.player.MoroccanPartnerResolver.canonicalKeyFor(existing)
            val isStalePartner =
              partnerKey != null &&
                com.example.player.MoroccanPartnerResolver.isStalePartnerUrl(partnerKey, existing.streamUrl)
            val isStalePartnerBackup =
              partnerKey != null &&
                com.example.player.MoroccanPartnerResolver.isStalePartnerUrl(partnerKey, existing.backupStreamUrl)
            val hasBrokenSnrtStream =
              existing.streamUrl.contains("live.snrtlive.ma", ignoreCase = true) ||
                existing.streamUrl.isBlank() ||
                isStalePartner
            val hasBrokenSnrtLogo =
              existing.logoUrl.contains("snrtlive.ma/assets/img/channels", ignoreCase = true) ||
                existing.logoUrl.isBlank()
            existing.copy(
              streamUrl = if (hasBrokenSnrtStream) canonical.streamUrl else existing.streamUrl,
              backupStreamUrl =
                if (existing.backupStreamUrl.isBlank() || isStalePartnerBackup) {
                  canonical.backupStreamUrl
                } else {
                  existing.backupStreamUrl
                },
              logoUrl = if (hasBrokenSnrtLogo) canonical.logoUrl else existing.logoUrl,
              category = canonical.category,
            )
          } else {
            val frCanonical =
              franceById[existing.id.trim().lowercase(Locale.US)]
                ?: franceByEpg[existing.epgId.trim().lowercase(Locale.US)]
            if (frCanonical != null) {
              val isStaleFranceTv =
                frCanonical.id in setOf("fr_france2", "fr_france3", "fr_france4", "fr_france5") &&
                  existing.streamUrl.contains("/streams/francetv/", ignoreCase = true)
              val isStaleTf1 =
                frCanonical.id == "fr_tf1" &&
                  (existing.streamUrl.contains("/streams/tf1/", ignoreCase = true) ||
                    existing.streamUrl.contains("/streams/tf1plus/", ignoreCase = true))
              val isStaleArte =
                frCanonical.id == "fr_arte" &&
                  (existing.streamUrl.endsWith("/artelive_fr/index.m3u8", ignoreCase = true) ||
                    existing.streamUrl.contains("artesimulcast.akamaized.net", ignoreCase = true))
              val isStaleM6Group =
                frCanonical.id in setOf("fr_m6", "fr_w9", "fr_6ter") &&
                  (existing.streamUrl.contains("/streams/m6/", ignoreCase = true) ||
                    existing.streamUrl.contains("/streams/m6plus/", ignoreCase = true))
              val hasBrokenFrStream =
                existing.streamUrl.isBlank() ||
                  com.example.player.MoroccanPartnerResolver.isRawIpUrl(existing.streamUrl) ||
                  (frCanonical.id == "fr_france24" && (existing.streamUrl.contains("F24_AR", ignoreCase = true) || existing.streamUrl.contains("/2037222/"))) ||
                  isStaleFranceTv ||
                  isStaleTf1 ||
                  isStaleArte ||
                  isStaleM6Group ||
                  (frCanonical.id in setOf("fr_franceinfo", "fr_cnews", "fr_euronews") && !existing.streamUrl.contains(".m3u8", ignoreCase = true))
              val hasLegacyBrokenFrLogo =
                existing.logoUrl.isBlank() ||
                  existing.logoUrl.contains("Arte_Logo_2017.png", ignoreCase = true) ||
                  existing.logoUrl.contains("TV5Monde_logo_2021.png", ignoreCase = true) ||
                  existing.logoUrl.contains("TV5Monde_Info_logo.png", ignoreCase = true) ||
                  existing.logoUrl.contains("Franceinfo_logo_2016.png", ignoreCase = true) ||
                  existing.logoUrl.contains("BFMTV_2019.png", ignoreCase = true) ||
                  existing.logoUrl.contains("CNews_logo_2017.png", ignoreCase = true) ||
                  existing.logoUrl.contains("LCP_logo_2021.png", ignoreCase = true) ||
                  existing.logoUrl.contains("Public_Senat_logo_2019.png", ignoreCase = true) ||
                  existing.logoUrl.contains("Logo_BFM_Business.svg", ignoreCase = true) ||
                  (frCanonical.id == "fr_bfmbusiness" && !existing.logoUrl.contains("Logo_BFM_Business_2020", ignoreCase = true))
              val hasNonPlayableFrBackup =
                existing.backupStreamUrl.isNotBlank() &&
                  !com.example.player.FranceTntStreamResolver.isPlayableStreamUrl(existing.backupStreamUrl)
              existing.copy(
                streamUrl = if (hasBrokenFrStream) frCanonical.streamUrl else existing.streamUrl,
                backupStreamUrl =
                  if (existing.backupStreamUrl.isBlank() || hasBrokenFrStream || hasNonPlayableFrBackup) {
                    frCanonical.backupStreamUrl
                  } else {
                    existing.backupStreamUrl
                  },
                logoUrl = if (hasLegacyBrokenFrLogo) frCanonical.logoUrl else existing.logoUrl,
                category = frCanonical.category,
              )
            } else {
              when {
                existing.id.equals(com.example.player.FranceTntStreamResolver.KEY_INFOSPORT, ignoreCase = true) ||
                  existing.epgId.equals("InfosportPlus.fr", ignoreCase = true) -> {
                  val isFairPlayOrStale =
                    existing.streamUrl.isBlank() ||
                      existing.streamUrl.contains("cdn-redge.media", ignoreCase = true) ||
                      existing.streamUrl.contains("indisponible", ignoreCase = true)
                  val isStaleBackup =
                    existing.backupStreamUrl.isBlank() ||
                      existing.backupStreamUrl.contains("cdn-redge.media", ignoreCase = true)
                  existing.copy(
                    streamUrl =
                      if (isFairPlayOrStale) {
                        com.example.player.FranceTntStreamResolver.CANONICAL_INFOSPORT_PRIMARY
                      } else {
                        existing.streamUrl
                      },
                    backupStreamUrl =
                      if (isStaleBackup) {
                        com.example.player.VavooStreamResolver.vavooUriFor(com.example.player.FranceTntStreamResolver.KEY_INFOSPORT)
                      } else {
                        existing.backupStreamUrl
                      },
                    category = CATEGORY_FRANCE_TNT,
                  )
                }

                com.example.player.NewsStreamResolver.canonicalKeyFor(existing) ==
                  com.example.player.NewsStreamResolver.KEY_BBC_ARABIC -> {
                  val isStaleBbc = com.example.player.NewsStreamResolver.isStaleBbcUrl(existing.streamUrl)
                  existing.copy(
                    streamUrl =
                      if (isStaleBbc || existing.streamUrl.isBlank()) {
                        com.example.player.NewsStreamResolver.BBC_CANONICAL_PRIMARY
                      } else {
                        existing.streamUrl
                      },
                    backupStreamUrl =
                      existing.backupStreamUrl.ifBlank {
                        com.example.player.NewsStreamResolver.BBC_CANONICAL_BACKUP
                      },
                  )
                }

                com.example.player.NewsStreamResolver.canonicalKeyFor(existing) ==
                  com.example.player.NewsStreamResolver.KEY_FRANCE24_AR -> {
                  val isStaleF24 =
                    existing.streamUrl.contains("master_5000.m3u8", ignoreCase = true) ||
                      existing.streamUrl.isBlank()
                  existing.copy(
                    streamUrl =
                      if (isStaleF24) {
                        com.example.player.NewsStreamResolver.FRANCE24_CANONICAL_PRIMARY
                      } else {
                        existing.streamUrl
                      },
                    backupStreamUrl =
                      existing.backupStreamUrl.ifBlank {
                        com.example.player.NewsStreamResolver.FRANCE24_CANONICAL_BACKUP
                      },
                  )
                }

                com.example.player.NewsStreamResolver.canonicalKeyFor(existing) ==
                  com.example.player.NewsStreamResolver.KEY_BEIN_SPORTS_NEWS -> {
                  val isStaleBein = com.example.player.NewsStreamResolver.isStaleBeinUrl(existing.streamUrl)
                  val isStaleBeinBackup =
                    existing.backupStreamUrl.isBlank() ||
                      com.example.player.NewsStreamResolver.isStaleBeinUrl(existing.backupStreamUrl)
                  existing.copy(
                    streamUrl =
                      if (isStaleBein || existing.streamUrl.isBlank()) {
                        com.example.player.NewsStreamResolver.BEIN_NEWS_CANONICAL_PRIMARY
                      } else {
                        existing.streamUrl
                      },
                    backupStreamUrl =
                      if (isStaleBeinBackup) {
                        com.example.player.NewsStreamResolver.BEIN_NEWS_CANONICAL_BACKUP
                      } else {
                        existing.backupStreamUrl
                      },
                    category = CATEGORY_NEWS,
                  )
                }

                else -> existing
              }
            }
          }
        }

      val existingUrls =
        upgradedExisting
          .map { normalizeStreamUrl(it.streamUrl) }
          .filter { it.isNotEmpty() }
          .toSet()
      val existingIds =
        upgradedExisting
          .flatMap { listOf(it.id.trim().lowercase(Locale.US), it.epgId.trim().lowercase(Locale.US)) }
          .filter { it.isNotEmpty() }
          .toSet()

      val upgradedWithAlJazeeraNow =
        upgradedExisting.toMutableList().apply {
          val aljazeeraNow = BASE_NEWS_CHANNELS.first { it.id == "aljazeera_now" }
          val ajIdx = indexOfFirst { it.id.equals("aljazeera_ar", ignoreCase = true) }
          val hasAlJazeeraNow =
            normalizeStreamUrl(aljazeeraNow.streamUrl) in existingUrls ||
              "aljazeera_now" in existingIds ||
              "aljazeeramubasher.qa" in existingIds
          if (ajIdx >= 0 && !hasAlJazeeraNow) {
            add(ajIdx + 1, aljazeeraNow)
          }
        }

      val missingMoroccan =
        ALL_BUILT_IN_MOROCCAN_CHANNELS.filter { ch ->
          val normUrl = normalizeStreamUrl(ch.streamUrl)
          val normId = ch.id.trim().lowercase(Locale.US)
          val normEpg = ch.epgId.trim().lowercase(Locale.US)
          normUrl !in existingUrls && normId !in existingIds && normEpg !in existingIds
        }

      val missingFranceTnt =
        BUILT_IN_FRANCE_TNT_CHANNELS.filter { ch ->
          val normUrl = normalizeStreamUrl(ch.streamUrl)
          val normId = ch.id.trim().lowercase(Locale.US)
          val normEpg = ch.epgId.trim().lowercase(Locale.US)
          normUrl !in existingUrls && normId !in existingIds && normEpg !in existingIds
        }

      val missingNewsExtras =
        BUILT_IN_NEWS_EXTRA_CHANNELS.filter { ch ->
          val normUrl = normalizeStreamUrl(ch.streamUrl)
          val normId = ch.id.trim().lowercase(Locale.US)
          val normEpg = ch.epgId.trim().lowercase(Locale.US)
          normUrl !in existingUrls && normId !in existingIds && normEpg !in existingIds
        }

      val missingVavooExtras =
        BUILT_IN_VAVOO_EXTRA_CHANNELS.filter { ch ->
          val normUrl = normalizeStreamUrl(ch.streamUrl)
          val normId = ch.id.trim().lowercase(Locale.US)
          val normEpg = ch.epgId.trim().lowercase(Locale.US)
          normUrl !in existingUrls && normId !in existingIds && normEpg !in existingIds
        }

      val merged =
        (upgradedWithAlJazeeraNow + missingMoroccan + missingFranceTnt + missingNewsExtras + missingVavooExtras)
          .mapIndexed { idx, channel ->
            channel.copy(number = idx + 1)
          }
      return data.copy(channels = merged)
    }

    @Volatile private var cachedEpgSourceRef: Map<String, ChannelEpg>? = null
    @Volatile private var cachedNormalizedEpgMap: Map<String, ChannelEpg> = emptyMap()
    @Volatile private var cachedStrippedEpgMap: Map<String, ChannelEpg> = emptyMap()

    private fun getOrBuildEpgIndexes(
      epgMap: Map<String, ChannelEpg>,
    ): Pair<Map<String, ChannelEpg>, Map<String, ChannelEpg>> {
      if (cachedEpgSourceRef === epgMap) {
        return cachedNormalizedEpgMap to cachedStrippedEpgMap
      }
      val normalized = HashMap<String, ChannelEpg>(epgMap.size * 2)
      val stripped = HashMap<String, ChannelEpg>(epgMap.size)
      epgMap.forEach { (k, v) ->
        normalized.putIfAbsent(k.trim().lowercase(Locale.US), v)
        if (!k.startsWith("name:")) {
          val token = k.substringBefore('.').lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
          if (token.length >= 2) {
            stripped.putIfAbsent(token, v)
          }
        }
      }
      cachedNormalizedEpgMap = normalized
      cachedStrippedEpgMap = stripped
      cachedEpgSourceRef = epgMap
      return normalized to stripped
    }

    fun findEpgForChannel(
      channel: Channel,
      epgMap: Map<String, ChannelEpg>,
    ): ChannelEpg? {
      if (epgMap.isEmpty()) return null

      channel.epgId.takeIf { it.isNotBlank() }?.let { epgMap[it]?.let { found -> return found } }
      channel.id.takeIf { it.isNotBlank() }?.let { epgMap[it]?.let { found -> return found } }

      val (normalizedMap, strippedMap) = getOrBuildEpgIndexes(epgMap)

      val candidates = buildList {
        if (channel.epgId.isNotBlank()) add(channel.epgId)
        if (channel.id.isNotBlank()) add(channel.id)
        EPG_TVG_ALIASES[channel.epgId]?.let { addAll(it) }
        EPG_TVG_ALIASES.entries
          .firstOrNull { (_, aliases) -> aliases.any { it.equals(channel.epgId, ignoreCase = true) } }
          ?.let { addAll(it.value) }
        if (channel.nameEn.isNotBlank()) add("name:${channel.nameEn.trim().lowercase(Locale.US)}")
        if (channel.nameAr.isNotBlank()) add("name:${channel.nameAr.trim().lowercase(Locale.US)}")
      }

      for (key in candidates) {
        epgMap[key]?.let { return it }
        normalizedMap[key.trim().lowercase(Locale.US)]?.let { return it }
      }

      val tokenCandidates =
        listOf(channel.epgId.substringBefore('.'), channel.nameEn, channel.id.removePrefix("fr_"))
          .map { it.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "") }
      for (token in tokenCandidates) {
        if (token.length >= 2) {
          strippedMap[token]?.let { return it }
        }
      }
      return null
    }

    fun snrtHourlyTitles(channel: Channel, language: AppLanguage): List<String>? {
      val isFranceTnt =
        channel.id.startsWith("fr_") ||
          channel.category.equals(CATEGORY_FRANCE_TNT, ignoreCase = true) ||
          channel.category.equals(CATEGORY_VAVOO, ignoreCase = true)
      if (isFranceTnt) {
        return when (channel.id) {
          "fr_arte" ->
            when (language) {
              AppLanguage.ARABIC -> listOf("مجلة الثقافة والفنون", "وثائقيات آرتي الخاصة", "أخبار المساء الأوروبية 28 دقيقة", "سينما ومسرح", "الاكتشافات العلمية")
              AppLanguage.FRENCH -> listOf("ARTE Journal", "28 Minutes", "Documentaire Découverte", "Cinéma d'auteur", "Invitation au Voyage")
              AppLanguage.ENGLISH -> listOf("ARTE Journal", "28 Minutes Debate", "ARTE Documentary", "European Cinema", "Arts & Culture")
            }
          "fr_lequipe" ->
            when (language) {
              AppLanguage.ARABIC -> listOf("استوديو ليكيب المباشر", "مباريات وملخصات", "تحليلات كرة القدم الأوروبية", "أخبار الرياضة", "بث ليكيب")
              AppLanguage.FRENCH -> listOf("L'Équipe de Greg", "L'Équipe du Soir", "Compétitions en direct", "Journal des sports", "Magazines L'Équipe")
              AppLanguage.ENGLISH -> listOf("L'Équipe Live Desk", "Sports Highlights", "European Football Debate", "Sports News", "L'Équipe Broadcast")
            }
          "fr_infosport" ->
            when (language) {
              AppLanguage.ARABIC -> listOf("موجز الأخبار الرياضية", "إنفوسبورت+ مباشر", "آخر أخبار البطولات", "استوديو التحليل الرياضي", "حصاد الرياضة")
              AppLanguage.FRENCH -> listOf("Le Journal des Sports", "Infosport+ En Direct", "L'essentiel du sport", "Débats & Résultats", "Le Grand Journal Sportif")
              AppLanguage.ENGLISH -> listOf("Sports News Flash", "Infosport+ Live", "Top League Updates", "Sports Desk Analysis", "Evening Sports Wrap")
            }
          "fr_canalplus_sport", "fr_canalplus_foot", "fr_canalplus_sport360",
          "fr_eurosport1", "fr_eurosport2", "fr_bein_sports1", "fr_bein_sports2", "fr_bein_sports3",
          "fr_rmc_sport1", "fr_rmc_sport2", "fr_automoto", "fr_equidia" ->
            when (language) {
              AppLanguage.ARABIC -> listOf("استوديو التحليل الرياضي", "نقل مباشر لأبرز البطولات", "ملخص المباريات والأهداف", "مساء الكرة الأوروبية", "بث رياضي مباشر")
              AppLanguage.FRENCH -> listOf("Studio Sport En Direct", "Compétitions en Direct", "Jour de Foot & Résumés", "Avant-match & Analyse", "Multisports Live")
              AppLanguage.ENGLISH -> listOf("Live Match Coverage", "European Football Studio", "Match Highlights & Analysis", "Champions Coverage", "Sports Live")
            }
          "fr_canalplus", "fr_canalplus_cinema", "fr_canalplus_series", "fr_canalplus_family",
          "fr_canalplus_docs", "fr_canalplus_boxoffice", "fr_canalplus_grand_ecran", "fr_ocs",
          "fr_canalplus_live1", "fr_canalplus_live2", "fr_canalplus_live3", "fr_canalplus_live4",
          "fr_canalplus_live5", "fr_canalplus_live6", "fr_canalplus_live7", "fr_canalplus_live8",
          "fr_canalplus_live9", "fr_canalplus_live10", "fr_canalplus_live11", "fr_canalplus_live12" ->
            when (language) {
              AppLanguage.ARABIC -> listOf("سينما العرض الأول", "مسلسلات حصرية", "سهرة الفيلم الكبير", "وثائقيات وبرامج خاصة", "بث كنال+ المباشر")
              AppLanguage.FRENCH -> listOf("Cinéma en Exclusivité", "Séries Création Originale", "Le Grand Film du Soir", "Documentaire & Culture", "Canal+ En Direct")
              AppLanguage.ENGLISH -> listOf("Premiere Cinema", "Original Series Showcase", "Evening Feature Film", "Documentary Spotlight", "Canal+ Live")
            }
          "fr_bfmbusiness" ->
            when (language) {
              AppLanguage.ARABIC -> listOf("أسواق المال والأعمال", "أخبار الاقتصاد الفرنسي والأوروبي", "حوار الشركات", "تداول البورصة", "مباشر BFM Business")
              AppLanguage.FRENCH -> listOf("Good Morning Business", "BFM Bourse", "Tech & Co", "Grand Journal de l'Éco", "BFM Business Direct")
              AppLanguage.ENGLISH -> listOf("Business & Markets", "European Economy", "Tech & Industry", "Finance Desk", "BFM Business Live")
            }
          else ->
            when (language) {
              AppLanguage.ARABIC -> listOf("نشرة الأخبار المباشرة", "تحليلات الساعة", "اقتصاد وأسواق فرنسا وأوروبا", "العناوين العاجلة", "النشرة المسائية الفرنسية")
              AppLanguage.FRENCH -> listOf("Le Journal en direct", "L'info en continu", "Édition spéciale & débats", "Économie & France", "Le Grand Soir")
              AppLanguage.ENGLISH -> listOf("France TNT Live News", "Continuous News Desk", "French & European Affairs", "Economy & Society", "Evening Edition")
            }
        }
      }

      if (channel.id == "sports_bein_news") {
        return when (language) {
          AppLanguage.ARABIC -> listOf("النشرة الرياضية الرئيسية", "الحصاد الرياضي اليومي", "تغطية خاصة لأبرز الدوريات", "موجز أخبار الرياضة", "بث بين سبورت الإخبارية")
          AppLanguage.FRENCH -> listOf("Journal sportif beIN", "Le Grand Résumé", "Spécial Ligues Majeures", "Flash Infos Sport", "beIN Sports News Direct")
          AppLanguage.ENGLISH -> listOf("beIN Sports News Bulletin", "Daily Sports Harvest", "Top Leagues Special", "Sports News Flash", "beIN Sports News Live")
        }
      }

      val isMoroccan =
        channel.id.startsWith("snrt_") ||
          channel.id.startsWith("ma_") ||
          channel.category.equals(CATEGORY_SNRT_MAROC, ignoreCase = true) ||
          channel.streamUrl.contains("snrtlive.ma", ignoreCase = true)
      if (!isMoroccan) return null

      return when (channel.id) {
        "ma_2m" ->
          when (language) {
            AppLanguage.ARABIC -> listOf("الظهيرة الإخبارية", "المجلة المغربية", "النشرة المسائية دوزيم", "برامج ومسلسلات دوزيم", "البث المباشر للقناة الثانية 2M")
            AppLanguage.FRENCH -> listOf("Journal de 2M", "Grand Angle", "Le JT du Soir", "Culture et Société", "2M Maroc En Direct")
            AppLanguage.ENGLISH -> listOf("2M Midday News", "Morocco Magazine", "2M Evening Bulletin", "Culture & Society", "2M TV Live Broadcast")
          }
        "ma_medi1tv" ->
          when (language) {
            AppLanguage.ARABIC -> listOf("حصاد ميدي 1 تيفي", "ملف للنقاش المغاربي", "نشرة الأخبار الاقتصادية", "أفريقيا والمغرب اليوم", "مباشر ميدي 1 تيفي")
            AppLanguage.FRENCH -> listOf("Le Grand Journal Medi1TV", "Débat Maghreb", "Économie & Marchés", "Afrique et Maroc", "Medi1TV En Direct")
            AppLanguage.ENGLISH -> listOf("Medi1TV News Harvest", "Maghreb Debate", "Economic Desk", "Africa & Morocco Today", "Medi1TV Live")
          }
        "snrt_arryadia" ->
          when (language) {
            AppLanguage.ARABIC -> listOf("موجز الأخبار الرياضية", "ستوديو البطولة الاحترافية", "ملخص الملاعب المغربية", "تحليل دوري أبطال أفريقيا", "الرياضة اليوم مباشرة")
            AppLanguage.FRENCH -> listOf("Journal sportif", "Botola Pro Live", "Analyse football marocain", "Compétitions africaines", "Arryadia Direct")
            AppLanguage.ENGLISH -> listOf("Sports News Bulletin", "Botola Pro Coverage", "Moroccan League Highlights", "African Football Desk", "Arryadia Live Sports")
          }
        "snrt_assadissa" ->
          when (language) {
            AppLanguage.ARABIC -> listOf("تلاوات قرآنية برواية ورش", "الدروس الحسنية والحديث النبوي", "الفقه وأصوله", "السيرة النبوية المباركة", "برامج التوجيه الديني")
            AppLanguage.FRENCH -> listOf("Récitation du Saint Coran", "Sciences religieuses", "Fiqh et jurisprudence", "Biographie du Prophète", "Assadissa Direct")
            AppLanguage.ENGLISH -> listOf("Holy Quran Recitation", "Islamic Studies", "Fiqh & Jurisprudence", "Prophetic Biography", "Assadissa Live")
          }
        "snrt_athaqafia" ->
          when (language) {
            AppLanguage.ARABIC -> listOf("أفلام وثائقية مغربية", "منابر الفكر والثقافة", "تراث وحضارة المغرب", "دروس جامعية ومحاضرات", "مجلة الإبداع والفنون")
            AppLanguage.FRENCH -> listOf("Documentaires marocains", "Débats culturels", "Patrimoine et histoire", "Conférences universitaires", "Arts et création")
            AppLanguage.ENGLISH -> listOf("Moroccan Documentaries", "Culture & Ideas Forum", "Heritage & Civilization", "Academic Lectures", "Arts & Literature")
          }
        "snrt_tamazight" ->
          when (language) {
            AppLanguage.ARABIC -> listOf("النشرة الإخبارية الأمازيغية", "شؤون جهوية ومحلية", "التراث والثقافة الأمازيغية", "برامج المجتمع والتنمية", "مساء تمازيغت المباشر")
            AppLanguage.FRENCH -> listOf("Journal en amazigh", "Chroniques régionales", "Patrimoine amazigh", "Société et développement", "Tamazight Direct")
            AppLanguage.ENGLISH -> listOf("Amazigh News Bulletin", "Regional Affairs", "Amazigh Culture & Heritage", "Society & Development", "Tamazight Live")
          }
        "snrt_laayoune" ->
          when (language) {
            AppLanguage.ARABIC -> listOf("نشرة أخبار الأقاليم الجنوبية", "قضايا التنمية بالصحراء المغربية", "بانوراما الصحراء", "التراث الحساني الأصيل", "مباشر من العيون")
            AppLanguage.FRENCH -> listOf("Journal des provinces du Sud", "Développement régional", "Panorama du Sahara", "Patrimoine hassani", "En direct de Laâyoune")
            AppLanguage.ENGLISH -> listOf("Southern Provinces News", "Regional Development Focus", "Sahara Panorama", "Hassani Heritage", "Live from Laayoune")
          }
        else ->
          when (language) {
            AppLanguage.ARABIC -> listOf("النشرة الإخبارية الرئيسية", "موجز أنباء المغرب", "ملفات وطنية ودولية", "التغطية الاقتصادية والمجتمعية", "البث المباشر للأولى والمغربية")
            AppLanguage.FRENCH -> listOf("Journal télévisé principal", "Flash info Maroc", "Dossiers nationaux", "Économie et société", "SNRT En Direct")
            AppLanguage.ENGLISH -> listOf("Main National News Bulletin", "Morocco News Briefing", "National & World Affairs", "Economy & Society Report", "SNRT Live Broadcast")
          }
      }
    }

    private fun normalizeStreamUrl(url: String): String =
      url.trim().lowercase(Locale.US).trimEnd('/')
  }
}
