package com.example.data

import com.example.config.AppConstants
import com.example.i18n.AppLanguage
import com.example.model.Channel
import com.example.model.ChannelEpg
import com.example.model.EpgProgram
import com.example.util.AppLogger
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

object MoroccanEpgProvider {
  private val MOROCCO_WALL_TIMEZONE: TimeZone
    get() = TimeZone.getTimeZone("GMT")

  private val FRANCE_PARIS_TIMEZONE: TimeZone
    get() = TimeZone.getTimeZone("Europe/Paris")

  private val SNRT_PROGRAMMES_SLUG_BY_EPG_ID =
    mapOf(
      "AlAoula.ma" to "alaoula",
      "AlMaghribia.ma" to "almaghribia",
      "Arryadia.ma" to "arryadia",
      "Athaqafia.ma" to "arrabia",
      "Assadissa.ma" to "assadissa",
      "TamazightTV.ma" to "tamazight",
      "AlAoulaLaayoune.ma" to "laayoune",
    )

  private val SNRT_NODE_BY_EPG_ID =
    mapOf(
      "AlAoula.ma" to "1208",
      "AlAoulaLaayoune.ma" to "4069",
      "Arryadia.ma" to "4070",
      "Athaqafia.ma" to "4071",
      "AlMaghribia.ma" to "4072",
      "Assadissa.ma" to "4073",
      "TamazightTV.ma" to "4075",
    )

  const val LE_FIGARO_2M_URL =
    "https://tvmag.lefigaro.fr/programme-tv/chaine/340/tous-les-programmes-de-2m-maroc"
  const val TELERAMA_2M_URL = "https://television.telerama.fr/chaine/2m-maroc"
  private const val EPG_PW_2M_URL = "https://epg.pw/api/epg.json?channel_id=445700"
  private const val CACHE_FILE_NAME = "cached_moroccan_epg_v4.json"
  private const val CACHE_TTL_MILLIS = 2L * 60L * 60L * 1000L

  private data class MoroccanSlot(
    val hour: Int,
    val minute: Int,
    val titleAr: String,
    val titleFr: String,
    val titleEn: String,
    val categoryAr: String,
    val categoryFr: String,
    val categoryEn: String,
    val descAr: String,
    val descFr: String,
    val descEn: String,
  )

  private data class ParsedScheduleEntry(
    val minutesOfDay: Int,
    val title: String,
    val description: String = "",
    val category: String = "",
    val durationMinutes: Int = 0,
  )

  fun loadCachedMoroccanEpg(
    cacheDir: File,
    language: AppLanguage,
    nowMillis: Long = System.currentTimeMillis(),
  ): Map<String, ChannelEpg> {
    val cachedFile = File(cacheDir, CACHE_FILE_NAME)
    val parsedLive =
      if (cachedFile.exists() && cachedFile.length() > 0L) {
        readCacheJson(cachedFile, nowMillis)
      } else {
        emptyMap()
      }
    return supplementAllMoroccanChannels(parsedLive, language, nowMillis)
  }

  suspend fun fetchMoroccanEpgMap(
    httpClient: OkHttpClient,
    cacheDir: File,
    language: AppLanguage,
    nowMillis: Long = System.currentTimeMillis(),
    forceRefresh: Boolean = false,
  ): Map<String, ChannelEpg> =
    withContext(Dispatchers.IO) {
      val cachedFile = File(cacheDir, CACHE_FILE_NAME)
      if (!forceRefresh && cachedFile.exists() && cachedFile.length() > 0L) {
        val age = nowMillis - cachedFile.lastModified()
        if (age in 0L until CACHE_TTL_MILLIS) {
          val fromCache = readCacheJson(cachedFile, nowMillis)
          if (fromCache.isNotEmpty()) {
            return@withContext supplementAllMoroccanChannels(fromCache, language, nowMillis)
          }
        }
      }

      val fetched = LinkedHashMap<String, ChannelEpg>()
      try {
        coroutineScope {
          val snrtJobs =
            SNRT_PROGRAMMES_SLUG_BY_EPG_ID.keys.map { epgId ->
              epgId to
                async {
                  val slug = SNRT_PROGRAMMES_SLUG_BY_EPG_ID[epgId]
                  val nodeId = SNRT_NODE_BY_EPG_ID[epgId]
                  val candidateUrls =
                    buildList {
                      if (slug != null) {
                        if (language == AppLanguage.ARABIC) {
                          add("https://www.snrt.ma/ar/programmes/$slug")
                          add("https://www.snrt.ma/fr/programmes/$slug")
                        } else {
                          add("https://www.snrt.ma/fr/programmes/$slug")
                          add("https://www.snrt.ma/ar/programmes/$slug")
                        }
                      }
                      if (nodeId != null) {
                        add("https://www.snrt.ma/ar/node/$nodeId")
                      }
                    }

                  for (url in candidateUrls) {
                    val parsed =
                      runCatching {
                        val req =
                          Request.Builder()
                            .url(url)
                            .header("User-Agent", AppConstants.STREAM_USER_AGENT)
                            .header(
                              "Accept",
                              "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                            )
                            .header("Accept-Language", "fr-FR,fr;q=0.9,ar;q=0.8,en;q=0.7")
                            .build()
                        httpClient.newCall(req).execute().use { resp ->
                          if (!resp.isSuccessful) return@runCatching null
                          val html = resp.body?.string().orEmpty()
                          if (html.isBlank()) return@runCatching null
                          parseSnrtProgramScheduleHtml(html, epgId, nowMillis)
                        }
                      }.getOrNull()
                    if (parsed != null && parsed.upcoming.size >= 2) {
                      return@async parsed
                    }
                  }
                  null
                }
            }

          val twoMJob =
            async {
              val leFigaro =
                runCatching {
                  val req =
                    Request.Builder()
                      .url(LE_FIGARO_2M_URL)
                      .header("User-Agent", AppConstants.STREAM_USER_AGENT)
                      .header(
                        "Accept",
                        "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                      )
                      .header("Accept-Language", "fr-FR,fr;q=0.9,ar;q=0.8,en;q=0.7")
                      .header("Referer", "https://tvmag.lefigaro.fr/")
                      .build()
                  httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    val html = resp.body?.string().orEmpty()
                    if (html.isBlank()) return@runCatching null
                    parseLeFigaro2mHtml(html, "2M.ma", nowMillis, language)
                  }
                }.getOrNull()
              if (leFigaro != null && leFigaro.upcoming.size >= 2) {
                return@async leFigaro
              }

              val telerama =
                runCatching {
                  val req =
                    Request.Builder()
                      .url(TELERAMA_2M_URL)
                      .header("User-Agent", AppConstants.STREAM_USER_AGENT)
                      .header(
                        "Accept",
                        "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                      )
                      .header("Accept-Language", "fr-FR,fr;q=0.9,en;q=0.7")
                      .header("Referer", "https://television.telerama.fr/")
                      .build()
                  httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    val html = resp.body?.string().orEmpty()
                    if (html.isBlank()) return@runCatching null
                    parseTeleramaProgramScheduleHtml(html, "2M.ma", nowMillis, language)
                  }
                }.getOrNull()
              if (telerama != null && telerama.upcoming.size >= 2) {
                return@async telerama
              }

              runCatching {
                val req =
                  Request.Builder()
                    .url(EPG_PW_2M_URL)
                    .header("User-Agent", AppConstants.STREAM_USER_AGENT)
                    .header("Accept", "application/json")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                  if (!resp.isSuccessful) return@runCatching null
                  val body = resp.body?.string().orEmpty()
                  if (body.isBlank()) return@runCatching null
                  parseEpgPwJson(body, "2M.ma", nowMillis, language)
                }
              }.getOrNull()
            }

          snrtJobs.forEach { (epgId, deferred) ->
            deferred.await()?.let { fetched[epgId] = it }
          }
          twoMJob.await()?.let { rawTwoM ->
            sanitizeAndEnrich2mEpg(rawTwoM, language, nowMillis)?.let {
              fetched["2M.ma"] = it
            }
          }
        }
      } catch (t: Throwable) {
        AppLogger.logError("MoroccanEpgProvider.fetchMoroccanEpgMap", t)
      }

      if (fetched.isNotEmpty()) {
        writeCacheJson(cachedFile, fetched)
      } else if (cachedFile.exists() && cachedFile.length() > 0L) {
        fetched.putAll(readCacheJson(cachedFile, nowMillis))
      }

      supplementAllMoroccanChannels(fetched, language, nowMillis)
    }

  internal fun parseSnrtProgramScheduleHtml(
    html: String,
    epgId: String,
    nowMillis: Long = System.currentTimeMillis(),
  ): ChannelEpg? {
    if (html.isBlank()) return null

    // 0. Check embedded JSON-LD BroadcastEvent entries first if present
    val jsonLdPrograms = extractJsonLdPrograms(html, epgId, "SNRT Maroc", nowMillis)
    if (jsonLdPrograms.size >= 2) {
      return ChannelEpg(upcoming = jsonLdPrograms.sortedBy { it.startMillis }).atTime(nowMillis)
    }

    val dayCal = Calendar.getInstance(MOROCCO_WALL_TIMEZONE).apply {
      timeInMillis = nowMillis
      set(Calendar.HOUR_OF_DAY, 0)
      set(Calendar.MINUTE, 0)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }

    val cleaned =
      html
        .replace(Regex("<script[^>]*>[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("<style[^>]*>[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")

    val entries = mutableListOf<ParsedScheduleEntry>()

    // Pattern 1: structured SNRT Drupal Views / schedule cards containing time + title (+ optional category & description)
    val cardStartRegex =
      Regex(
        """(?is)<(?:div|li|article|tr)[^>]*(?:views-row|programme|program|emission|grille|schedule-item|item)[^>]*>""",
      )
    val timeRegex = Regex("""(?<!\d)([01]?\d|2[0-3])\s*[:hH]\s*([0-5]\d)(?!\d)""")
    val cardTitleRegex =
      Regex("""(?is)<(?:h[1-5]|a|strong|span|div)[^>]*(?:title|titre|program|emission|name)[^>]*>([\s\S]{2,160}?)</(?:h[1-5]|a|strong|span|div)>""")
    val headingFallbackRegex = Regex("""(?is)<(?:h[1-5]|strong)[^>]*>([\s\S]{2,140}?)</(?:h[1-5]|strong)>""")
    val descRegex =
      Regex("""(?is)<(?:p|div|span)[^>]*(?:desc|resume|summary|body|synopsis|content|field--name-body)[^>]*>([\s\S]{4,400}?)</(?:p|div|span)>""")
    val catRegex =
      Regex("""(?is)<(?:span|div)[^>]*(?:cat|genre|type|theme|tag)[^>]*>([\s\S]{2,60}?)</(?:span|div)>""")

    extractCardBlocks(cleaned, cardStartRegex).forEach { block ->
      val tm = timeRegex.find(block) ?: return@forEach
      val hh = tm.groupValues[1].toIntOrNull() ?: return@forEach
      val mm = tm.groupValues[2].toIntOrNull() ?: return@forEach
      val rawTitle =
        cardTitleRegex.find(block)?.groupValues?.getOrNull(1)
          ?: headingFallbackRegex.find(block)?.groupValues?.getOrNull(1)
          ?: return@forEach
      val title = decodeHtmlText(rawTitle)
      if (title.length !in 2..140 || looksLikeUiNoise(title) || timeRegex.matches(title)) return@forEach
      val desc = decodeHtmlText(descRegex.find(block)?.groupValues?.getOrNull(1).orEmpty())
      val cat = decodeHtmlText(catRegex.find(block)?.groupValues?.getOrNull(1).orEmpty())
      entries.add(ParsedScheduleEntry(hh * 60 + mm, title, desc, cat))
    }

    // Pattern 2: inline time + title pairs
    if (entries.size < 3) {
      val blockRegex =
        Regex(
          """(?is)(?:heure|time|date)[^>]*>\s*([01]?\d|2[0-3])\s*[:hH]\s*([0-5]\d)\s*</[^>]+>[\s\S]{0,400}?(?:titre|title|program|nom)[^>]*>([\s\S]{2,140}?)</[^>]+>""",
        )
      blockRegex.findAll(cleaned).forEach { m ->
        val hh = m.groupValues[1].toIntOrNull() ?: return@forEach
        val mm = m.groupValues[2].toIntOrNull() ?: return@forEach
        val title = decodeHtmlText(m.groupValues[3])
        if (title.length in 2..140 && !looksLikeUiNoise(title)) {
          entries.add(ParsedScheduleEntry(hh * 60 + mm, title))
        }
      }
    }

    // Pattern 3: plain stripped line pairs like "12:45 النشرة الإخبارية" or "12h45" followed by title & synopsis
    if (entries.size < 3) {
      val plainLines =
        cleaned
          .replace(Regex("(?i)<br\\s*/?>|</p>|</div>|</li>|</tr>|</h[1-6]>"), "\n")
          .replace(Regex("<[^>]+>"), " ")
          .lineSequence()
          .map { decodeHtmlText(it) }
          .filter { it.isNotBlank() }
          .toList()

      val timeLineRegex = Regex("""^([01]?\d|2[0-3])\s*[:hH]\s*([0-5]\d)(?:\s*[-–|]?\s*(.*))?$""")
      var i = 0
      while (i < plainLines.size) {
        val m = timeLineRegex.find(plainLines[i])
        if (m != null) {
          val hh = m.groupValues[1].toIntOrNull()
          val mm = m.groupValues[2].toIntOrNull()
          var title = m.groupValues[3].trim()
          var desc = ""
          if (title.isEmpty() && i + 1 < plainLines.size && !timeLineRegex.containsMatchIn(plainLines[i + 1])) {
            title = plainLines[i + 1]
            if (i + 2 < plainLines.size && !timeLineRegex.containsMatchIn(plainLines[i + 2])) {
              val nextLine = plainLines[i + 2]
              if (nextLine.length > 10 && !looksLikeUiNoise(nextLine)) desc = nextLine
            }
          }
          if (hh != null && mm != null && title.length in 2..140 && !looksLikeUiNoise(title)) {
            entries.add(ParsedScheduleEntry(hh * 60 + mm, title, desc))
          }
        }
        i += 1
      }
    }

    val programs = buildChronologicalPrograms(entries, dayCal.timeInMillis, epgId, "SNRT Maroc", nowMillis)
    if (programs.size < 2) return null
    return ChannelEpg(upcoming = programs).atTime(nowMillis)
  }

  internal fun parseLeFigaro2mHtml(
    html: String,
    epgId: String = "2M.ma",
    nowMillis: Long = System.currentTimeMillis(),
    language: AppLanguage = AppLanguage.ARABIC,
  ): ChannelEpg? {
    if (html.isBlank()) return null

    val jsonLdPrograms = extractJsonLdPrograms(html, epgId, "2M Maroc", nowMillis)
    if (jsonLdPrograms.size >= 2) {
      val calibrated = calibrate2mProgramsToMoroccoGmt(jsonLdPrograms.sortedBy { it.startMillis })
      val candidate = ChannelEpg(upcoming = calibrated).atTime(nowMillis)
      val validated = sanitizeAndEnrich2mEpg(candidate, language, nowMillis)
      if (validated != null) return validated
    }

    val isoPrograms = extractEmbeddedIsoJsonPrograms(html, epgId, "2M Maroc", nowMillis)
    if (isoPrograms.size >= 2) {
      val calibrated = calibrate2mProgramsToMoroccoGmt(isoPrograms.sortedBy { it.startMillis })
      val candidate = ChannelEpg(upcoming = calibrated).atTime(nowMillis)
      val validated = sanitizeAndEnrich2mEpg(candidate, language, nowMillis)
      if (validated != null) return validated
    }

    return parseFrenchScheduleHtmlCore(html, epgId, nowMillis, language)
  }

  internal fun parseTeleramaProgramScheduleHtml(
    html: String,
    epgId: String = "2M.ma",
    nowMillis: Long = System.currentTimeMillis(),
    language: AppLanguage = AppLanguage.ARABIC,
  ): ChannelEpg? {
    if (html.isBlank()) return null

    // 1. JSON-LD BroadcastEvent / TVEpisode or embedded ISO timestamp JSON inside Télérama page
    val jsonLdPrograms = extractJsonLdPrograms(html, epgId, "2M Maroc", nowMillis)
    if (jsonLdPrograms.size >= 2) {
      val calibrated =
        if (epgId.equals("2M.ma", ignoreCase = true)) {
          calibrate2mProgramsToMoroccoGmt(jsonLdPrograms.sortedBy { it.startMillis })
        } else {
          jsonLdPrograms.sortedBy { it.startMillis }
        }
      val candidate = ChannelEpg(upcoming = calibrated).atTime(nowMillis)
      if (!epgId.equals("2M.ma", ignoreCase = true)) return candidate
      val validated = sanitizeAndEnrich2mEpg(candidate, language, nowMillis)
      if (validated != null) return validated
    }

    val isoPrograms = extractEmbeddedIsoJsonPrograms(html, epgId, "2M Maroc", nowMillis)
    if (isoPrograms.size >= 2) {
      val calibrated =
        if (epgId.equals("2M.ma", ignoreCase = true)) {
          calibrate2mProgramsToMoroccoGmt(isoPrograms.sortedBy { it.startMillis })
        } else {
          isoPrograms.sortedBy { it.startMillis }
        }
      val candidate = ChannelEpg(upcoming = calibrated).atTime(nowMillis)
      if (!epgId.equals("2M.ma", ignoreCase = true)) return candidate
      val validated = sanitizeAndEnrich2mEpg(candidate, language, nowMillis)
      if (validated != null) return validated
    }

    return parseFrenchScheduleHtmlCore(html, epgId, nowMillis, language)
  }

  private fun parseFrenchScheduleHtmlCore(
    html: String,
    epgId: String,
    nowMillis: Long,
    language: AppLanguage = AppLanguage.ARABIC,
  ): ChannelEpg? {

    // 2. HTML program cards / <time> blocks on French TV guides (Paris CET/CEST -> UTC)
    val parisDayCal = Calendar.getInstance(FRANCE_PARIS_TIMEZONE).apply {
      timeInMillis = nowMillis
      set(Calendar.HOUR_OF_DAY, 0)
      set(Calendar.MINUTE, 0)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }

    val cleaned =
      html
        .replace(Regex("<script[^>]*>[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("<style[^>]*>[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")

    val entries = mutableListOf<ParsedScheduleEntry>()
    val frTimeRegex = Regex("""(?<!\d)([01]?\d|2[0-3])\s*[hH:]\s*([0-5]\d)(?!\d)""")
    val durationRegex = Regex("""(?i)(?:(\d)\s*h\s*(\d{1,2})|(\d{1,3})\s*(?:mn|min))\b""")

    val cardStartRegex =
      Regex(
        """(?is)<(?:article|li|div)[^>]*(?:program|emission|grid|schedule|card|broadcast|timeline|cell)[^>]*>""",
      )
    val titleRegex =
      Regex("""(?is)<(?:h[1-5]|a|strong|span|div)[^>]*(?:title|titre|name|heading|emission)[^>]*>([\s\S]{2,180}?)</(?:h[1-5]|a|strong|span|div)>""")
    val headingRegex = Regex("""(?is)<h[1-5][^>]*>([\s\S]{2,150}?)</h[1-5]>""")
    val linkTitleRegex = Regex("""(?is)<a[^>]*>([\s\S]{2,150}?)</a>""")
    val genreRegex =
      Regex("""(?is)<(?:span|div|p)[^>]*(?:genre|category|type|theme|tag|subtitle)[^>]*>([\s\S]{2,60}?)</(?:span|div|p)>""")
    val descAttrRegex =
      Regex("""(?is)<(?:p|div|span)[^>]*(?:desc|resume|summary|synopsis|accroche|pitch)[^>]*>([\s\S]{8,420}?)</(?:p|div|span)>""")
    val descRegex =
      Regex("""(?is)<p[^>]*>([\s\S]{10,420}?)</p>""")

    extractCardBlocks(cleaned, cardStartRegex).forEach { block ->
      val tm = frTimeRegex.find(block) ?: return@forEach
      val hh = tm.groupValues[1].toIntOrNull() ?: return@forEach
      val mm = tm.groupValues[2].toIntOrNull() ?: return@forEach
      val candidateRawTitles = buildList {
        titleRegex.findAll(block).forEach { add(it.groupValues[1]) }
        headingRegex.findAll(block).forEach { add(it.groupValues[1]) }
        linkTitleRegex.findAll(block).forEach { add(it.groupValues[1]) }
      }
      val title =
        candidateRawTitles
          .asSequence()
          .map { stripLeadingTimePrefix(decodeHtmlText(it)) }
          .firstOrNull { isValidProgramTitle(it, epgId) }
          ?: return@forEach

      val genre =
        decodeHtmlText(genreRegex.find(block)?.groupValues?.getOrNull(1).orEmpty())
          .let { if (it.equals(title, ignoreCase = true) || frTimeRegex.matches(it)) "" else it }
      val rawDesc =
        descAttrRegex.find(block)?.groupValues?.getOrNull(1)
          ?: descRegex.find(block)?.groupValues?.getOrNull(1)
          ?: ""
      val desc =
        decodeHtmlText(rawDesc)
          .let {
            if (it.equals(title, ignoreCase = true) || it.equals(genre, ignoreCase = true) || looksLikeUiNoise(it)) {
              ""
            } else {
              it
            }
          }
      val durMatch = durationRegex.find(block)
      val durationMins =
        if (durMatch != null) {
          val hPart = durMatch.groupValues[1].toIntOrNull()
          val mPart = durMatch.groupValues[2].toIntOrNull()
          val plainM = durMatch.groupValues[3].toIntOrNull()
          if (hPart != null) hPart * 60 + (mPart ?: 0) else (plainM ?: 0)
        } else {
          0
        }
      entries.add(
        ParsedScheduleEntry(
          minutesOfDay = hh * 60 + mm,
          title = title,
          description = desc,
          category = genre.ifBlank { "2M Maroc" },
          durationMinutes = durationMins,
        )
      )
    }

    // 3. Plain line-pair fallback for French "20h15 - Le JT" or "20h15\nLe JT\nJournal télévisé"
    if (entries.size < 3) {
      val plainLines =
        cleaned
          .replace(Regex("(?i)<br\\s*/?>|</p>|</div>|</li>|</tr>|</h[1-6]>"), "\n")
          .replace(Regex("<[^>]+>"), " ")
          .lineSequence()
          .map { decodeHtmlText(it) }
          .filter { it.isNotBlank() }
          .toList()

      val lineTimeRegex = Regex("""^([01]?\d|2[0-3])\s*[hH:]\s*([0-5]\d)(?:\s*[-–|]?\s*(.*))?$""")
      var i = 0
      while (i < plainLines.size) {
        val m = lineTimeRegex.find(plainLines[i])
        if (m != null) {
          val hh = m.groupValues[1].toIntOrNull()
          val mm = m.groupValues[2].toIntOrNull()
          var title = stripLeadingTimePrefix(m.groupValues[3].trim())
          var cat = "2M Maroc"
          var desc = ""
          if (!isValidProgramTitle(title, epgId) &&
            i + 1 < plainLines.size &&
            !lineTimeRegex.containsMatchIn(plainLines[i + 1])
          ) {
            title = stripLeadingTimePrefix(plainLines[i + 1])
            if (i + 2 < plainLines.size && !lineTimeRegex.containsMatchIn(plainLines[i + 2])) {
              val line2 = plainLines[i + 2]
              if (!looksLikeUiNoise(line2)) {
                if (line2.length <= 28 && !line2.contains(".")) {
                  cat = line2
                  if (i + 3 < plainLines.size && !lineTimeRegex.containsMatchIn(plainLines[i + 3])) {
                    val line3 = plainLines[i + 3]
                    if (line3.length > 10 && !looksLikeUiNoise(line3)) desc = line3
                  }
                } else if (line2.length > 10) {
                  desc = line2
                }
              }
            }
          }
          if (hh != null && mm != null && isValidProgramTitle(title, epgId)) {
            entries.add(ParsedScheduleEntry(hh * 60 + mm, title, desc, cat))
          }
        }
        i += 1
      }
    }

    val rawPrograms = buildChronologicalPrograms(entries, parisDayCal.timeInMillis, epgId, "2M Maroc", nowMillis)
    if (rawPrograms.size < 2) return null
    val calibrated =
      if (epgId.equals("2M.ma", ignoreCase = true)) {
        calibrate2mProgramsToMoroccoGmt(rawPrograms)
      } else {
        rawPrograms
      }
    val channelEpg = ChannelEpg(upcoming = calibrated).atTime(nowMillis)
    return if (epgId.equals("2M.ma", ignoreCase = true)) {
      sanitizeAndEnrich2mEpg(channelEpg, language, nowMillis)
    } else {
      channelEpg
    }
  }

  /**
   * Calibrates 2M Maroc program timestamps against known fixed Morocco (GMT) anchors:
   * - الأخبار العربية: 12:45 GMT (765 min)
   * - Info Soir: 20:00 GMT (1200 min)
   * - المسائية: 20:45 GMT (1245 min)
   * Only applies an hourly shift (-60, -120, +60 min) when one or more anchors match
   * strictly closer than 0 min offset (preserving already-accurate GMT conversions).
   */
  internal fun calibrate2mProgramsToMoroccoGmt(programs: List<EpgProgram>): List<EpgProgram> {
    if (programs.isEmpty()) return programs
    val gmtCal = Calendar.getInstance(MOROCCO_WALL_TIMEZONE)

    fun minuteOfDayGmt(epochMs: Long): Int {
      gmtCal.timeInMillis = epochMs
      return gmtCal.get(Calendar.HOUR_OF_DAY) * 60 + gmtCal.get(Calendar.MINUTE)
    }

    fun expectedAnchorMinute(title: String, rawMod: Int): Int? {
      val low = title.lowercase(Locale.US)
      return when {
        low.contains("info soir") || low.contains("infosoir") -> 20 * 60 // 20:00 GMT
        title.contains("المسائية") || low.contains("al massaiya") || low.contains("massaiya") -> 20 * 60 + 45 // 20:45 GMT
        (title.contains("الأخبار العربية") ||
          (title.contains("أخبار") && title.contains("العربية"))) &&
          rawMod in (10 * 60 + 30)..(15 * 60 + 30) -> 12 * 60 + 45 // 12:45 GMT
        else -> null
      }
    }

    val anchored =
      programs.mapNotNull { prog ->
        val mod = minuteOfDayGmt(prog.startMillis)
        val expected = expectedAnchorMinute(prog.title, mod)
        if (expected != null) prog to expected else null
      }
    if (anchored.isEmpty()) return programs

    fun errorForShift(shiftMinutes: Int): Pair<Int, Int> {
      var matchedCount = 0
      var totalErr = 0
      anchored.forEach { (prog, targetMin) ->
        val mod = minuteOfDayGmt(prog.startMillis + shiftMinutes * 60_000L)
        val diff = kotlin.math.abs(mod - targetMin)
        if (diff <= 15) {
          matchedCount += 1
        }
        totalErr += diff
      }
      return matchedCount to totalErr
    }

    val (zeroMatches, zeroErr) = errorForShift(0)
    var bestShift = 0
    var bestMatches = zeroMatches
    var bestErr = zeroErr
    for (candidate in listOf(-60, -120, 60)) {
      val (m, err) = errorForShift(candidate)
      if (m > bestMatches || (m == bestMatches && m > 0 && err < bestErr)) {
        bestMatches = m
        bestErr = err
        bestShift = candidate
      }
    }

    if (bestShift == 0 || bestMatches == 0) return programs
    val shiftMs = bestShift * 60_000L
    return programs.map { p ->
      p.copy(
        startMillis = p.startMillis + shiftMs,
        endMillis = p.endMillis + shiftMs,
      )
    }
  }

  private fun extractCardBlocks(
    html: String,
    cardStartRegex: Regex,
  ): List<String> {
    val starts = cardStartRegex.findAll(html).toList()
    if (starts.isEmpty()) return emptyList()
    return starts.mapIndexedNotNull { idx, match ->
      val contentStart = match.range.last + 1
      val nextStart = starts.getOrNull(idx + 1)?.range?.first ?: html.length
      val contentEnd = minOf(nextStart, contentStart + 1800)
      if (contentEnd - contentStart < 15) null else html.substring(contentStart, contentEnd)
    }
  }

  private fun buildChronologicalPrograms(
    entries: List<ParsedScheduleEntry>,
    dayMidnightMillis: Long,
    epgId: String,
    defaultCategory: String,
    nowMillis: Long,
  ): List<EpgProgram> {
    if (entries.size < 2) return emptyList()
    val sortedUnique = mutableListOf<Pair<Long, ParsedScheduleEntry>>()
    var lastAbsMin = -1
    var dayOffset = 0
    for (entry in entries) {
      val minOfDay = entry.minutesOfDay
      if (lastAbsMin >= 0 && minOfDay < (lastAbsMin % 1440) - 60) {
        dayOffset += 1
      }
      val absMin = dayOffset * 1440 + minOfDay
      if (absMin == lastAbsMin) continue
      lastAbsMin = absMin
      val startMillis = dayMidnightMillis + absMin * 60_000L
      sortedUnique.add(startMillis to entry)
    }
    if (sortedUnique.size < 2) return emptyList()

    val retentionFloor = nowMillis - 12L * 3_600_000L
    return sortedUnique.mapIndexedNotNull { idx, (startMs, entry) ->
      val nextStartMs = sortedUnique.getOrNull(idx + 1)?.first
      val endMs =
        when {
          entry.durationMinutes in 5..360 -> {
            val durEnd = startMs + entry.durationMinutes * 60_000L
            if (nextStartMs != null && nextStartMs > startMs) minOf(durEnd, nextStartMs) else durEnd
          }
          nextStartMs != null -> nextStartMs.coerceAtLeast(startMs + 5 * 60_000L)
          else -> startMs + 60 * 60_000L
        }
      if (endMs < retentionFloor) return@mapIndexedNotNull null
      EpgProgram(
        channelId = epgId,
        title = entry.title,
        description = entry.description.ifBlank { entry.title },
        startMillis = startMs,
        endMillis = endMs,
        category = entry.category.ifBlank { defaultCategory },
      )
    }
  }

  private fun extractJsonLdPrograms(
    html: String,
    epgId: String,
    defaultCategory: String,
    nowMillis: Long,
  ): List<EpgProgram> {
    val ldRegex =
      Regex("""(?is)<script[^>]*type=["']application/ld\+json["'][^>]*>([\s\S]*?)</script>""")
    val out = mutableListOf<EpgProgram>()
    val retentionFloor = nowMillis - 12L * 3_600_000L

    fun collectFromNode(node: Any?) {
      when (node) {
        is JSONArray -> {
          for (i in 0 until node.length()) collectFromNode(node.opt(i))
        }
        is JSONObject -> {
          val startRaw = node.optString("startDate", "").trim()
          val endRaw = node.optString("endDate", "").trim()
          val rawTitle =
            (node.optJSONObject("workPresented")?.optString("name")
              ?: node.optJSONObject("workPresented")?.optString("title")
              ?: node.optString("name", "").ifBlank { node.optString("title", "") })
              .trim()
          val decodedTitle = stripLeadingTimePrefix(decodeHtmlText(rawTitle))
          if (startRaw.isNotEmpty() && isValidProgramTitle(decodedTitle, epgId)) {
            val startMs = parseFlexibleTimestamp(startRaw, 0L)
            val parsedEnd = if (endRaw.isNotEmpty()) parseFlexibleTimestamp(endRaw, 0L) else 0L
            val endMs = if (parsedEnd > startMs) parsedEnd else startMs + 45 * 60_000L
            if (startMs > 0L && endMs >= retentionFloor) {
              val rawDesc =
                (node.optJSONObject("workPresented")?.optString("description")
                  ?: node.optString("description", ""))
                  .trim()
              val cleanDesc =
                decodeHtmlText(rawDesc).let {
                  if (it.equals(decodedTitle, ignoreCase = true)) "" else it
                }
              val genre =
                (node.optJSONObject("workPresented")?.optString("genre")
                  ?: node.optString("genre", ""))
                  .trim()
              out.add(
                EpgProgram(
                  channelId = epgId,
                  title = decodedTitle,
                  description = cleanDesc.ifBlank { if (epgId.equals("2M.ma", true)) "" else decodedTitle },
                  startMillis = startMs,
                  endMillis = endMs,
                  category = decodeHtmlText(genre.ifBlank { defaultCategory }),
                )
              )
            }
          }
          val keys = node.keys()
          while (keys.hasNext()) {
            val k = keys.next()
            val child = node.opt(k)
            if (child is JSONArray || child is JSONObject) collectFromNode(child)
          }
        }
      }
    }

    ldRegex.findAll(html).forEach { m ->
      val jsonText = m.groupValues[1].trim()
      runCatching {
        if (jsonText.startsWith("[")) collectFromNode(JSONArray(jsonText))
        else if (jsonText.startsWith("{")) collectFromNode(JSONObject(jsonText))
      }
    }
    return out.distinctBy { it.startMillis to it.title }
  }

  private fun extractEmbeddedIsoJsonPrograms(
    html: String,
    epgId: String,
    defaultCategory: String,
    nowMillis: Long,
  ): List<EpgProgram> {
    val retentionFloor = nowMillis - 12L * 3_600_000L
    val titleFirstRegex =
      Regex(
        """\{[^{}]{0,600}"(?:title|name)"\s*:\s*"((?:\\.|[^"\\]){2,140})"[^{}]{0,600}"(?:startDate|start|start_date|horaire|beginning)"\s*:\s*"(\d{4}-\d{2}-\d{2}T[^"]+)"[^{}]{0,600}\}""",
      )
    val startFirstRegex =
      Regex(
        """\{[^{}]{0,600}"(?:startDate|start|start_date|horaire|beginning)"\s*:\s*"(\d{4}-\d{2}-\d{2}T[^"]+)"[^{}]{0,600}"(?:title|name)"\s*:\s*"((?:\\.|[^"\\]){2,140})"[^{}]{0,600}\}""",
      )
    val endRegex =
      Regex(""""(?:endDate|end|end_date|stop)"\s*:\s*"(\d{4}-\d{2}-\d{2}T[^"]+)"""")
    val descRegex =
      Regex(""""(?:description|resume|summary|synopsis)"\s*:\s*"((?:\\.|[^"\\]){2,350})"""")
    val out = mutableListOf<EpgProgram>()

    fun addMatch(rawBlock: String, rawTitle: String, rawStart: String) {
      val title =
        stripLeadingTimePrefix(
          decodeHtmlText(rawTitle.replace("\\\"", "\"").replace("\\/", "/")),
        )
      val startMs = parseFlexibleTimestamp(rawStart, 0L)
      if (!isValidProgramTitle(title, epgId) || startMs <= 0L) return
      val endStr = endRegex.find(rawBlock)?.groupValues?.getOrNull(1).orEmpty()
      val parsedEnd = if (endStr.isNotEmpty()) parseFlexibleTimestamp(endStr, 0L) else 0L
      val endMs = if (parsedEnd > startMs) parsedEnd else startMs + 45 * 60_000L
      if (endMs < retentionFloor) return
      val desc =
        descRegex.find(rawBlock)?.groupValues?.getOrNull(1)
          ?.replace("\\\"", "\"")
          ?.replace("\\/", "/")
          ?.let { decodeHtmlText(it) }
          ?.let { if (it.equals(title, ignoreCase = true)) "" else it }
          .orEmpty()
      out.add(
        EpgProgram(
          channelId = epgId,
          title = title,
          description = desc.ifBlank { if (epgId.equals("2M.ma", true)) "" else title },
          startMillis = startMs,
          endMillis = endMs,
          category = defaultCategory,
        )
      )
    }

    titleFirstRegex.findAll(html).forEach { m ->
      addMatch(m.value, m.groupValues[1], m.groupValues[2])
    }
    startFirstRegex.findAll(html).forEach { m ->
      addMatch(m.value, m.groupValues[2], m.groupValues[1])
    }
    return out.distinctBy { it.startMillis to it.title }
  }

  internal fun parseEpgPwJson(
    jsonStr: String,
    epgId: String,
    nowMillis: Long = System.currentTimeMillis(),
    language: AppLanguage = AppLanguage.ARABIC,
  ): ChannelEpg? {
    val orgJsonPrograms =
      runCatching {
        val root = JSONObject(jsonStr)
        val arr =
          root.optJSONArray("epg_list")
            ?: root.optJSONArray("list")
            ?: root.optJSONArray("data")
            ?: JSONArray(jsonStr)
        val list = mutableListOf<EpgProgram>()
        for (i in 0 until arr.length()) {
          val item = arr.optJSONObject(i) ?: continue
          val rawTitle = item.optString("title", "").ifBlank { item.optString("name", "") }.trim()
          val title = stripLeadingTimePrefix(decodeHtmlText(rawTitle))
          if (!isValidProgramTitle(title, epgId)) continue
          val startMs =
            parseFlexibleTimestamp(
              item.optString("start_date", "").ifBlank { item.optString("start", "") },
              item.optLong("start_timestamp", 0L),
            )
          val endMs =
            parseFlexibleTimestamp(
              item.optString("end_date", "").ifBlank { item.optString("stop", "") }.ifBlank { item.optString("end", "") },
              item.optLong("end_timestamp", 0L),
            )
          if (startMs <= 0L || endMs <= startMs) continue
          if (endMs < nowMillis - 12L * 3_600_000L) continue
          val desc =
            decodeHtmlText(item.optString("desc", "").ifBlank { item.optString("description", "") }.trim())
              .let { if (it.equals(title, ignoreCase = true)) "" else it }
          list.add(
            EpgProgram(
              channelId = epgId,
              title = title,
              description = desc.ifBlank { if (epgId.equals("2M.ma", true)) "" else title },
              startMillis = startMs,
              endMillis = endMs,
              category = "Maroc",
            )
          )
        }
        list
      }.getOrNull()

    val programs =
      if (!orgJsonPrograms.isNullOrEmpty()) {
        orgJsonPrograms
      } else {
        parseEpgPwJsonFallback(jsonStr, epgId, nowMillis)
      }

    if (programs.isEmpty()) return null
    val sorted =
      programs.sortedBy { it.startMillis }.take(96).let { list ->
        if (epgId.equals("2M.ma", ignoreCase = true)) calibrate2mProgramsToMoroccoGmt(list) else list
      }
    val channelEpg = ChannelEpg(upcoming = sorted).atTime(nowMillis)
    return if (epgId.equals("2M.ma", ignoreCase = true)) {
      sanitizeAndEnrich2mEpg(channelEpg, language, nowMillis)
    } else {
      channelEpg
    }
  }

  private fun parseEpgPwJsonFallback(
    jsonStr: String,
    epgId: String,
    nowMillis: Long,
  ): List<EpgProgram> {
    val arrStart = jsonStr.indexOf('[')
    if (arrStart < 0) return emptyList()
    val objects = mutableListOf<String>()
    var depth = 0
    var inString = false
    var escaped = false
    var objStart = -1
    for (i in (arrStart + 1) until jsonStr.length) {
      val ch = jsonStr[i]
      if (escaped) {
        escaped = false
        continue
      }
      if (ch == '\\' && inString) {
        escaped = true
        continue
      }
      if (ch == '"') {
        inString = !inString
        continue
      }
      if (inString) continue
      when (ch) {
        '{' -> {
          if (depth == 0) objStart = i
          depth++
        }
        '}' -> {
          if (depth > 0) {
            depth--
            if (depth == 0 && objStart >= 0) {
              objects.add(jsonStr.substring(objStart, i + 1))
              objStart = -1
            }
          }
        }
        ']' -> if (depth == 0) break
      }
    }

    fun strField(obj: String, key: String): String =
      Regex("\"${Regex.escape(key)}\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
        .find(obj)
        ?.groupValues
        ?.getOrNull(1)
        ?.replace("\\/", "/")
        ?.replace("\\\"", "\"")
        ?.replace("\\n", "\n")
        ?.trim()
        .orEmpty()

    fun longField(obj: String, key: String): Long =
      Regex("\"${Regex.escape(key)}\"\\s*:\\s*(\\d+)")
        .find(obj)
        ?.groupValues
        ?.getOrNull(1)
        ?.toLongOrNull()
        ?: 0L

    return objects.mapNotNull { obj ->
      val title = stripLeadingTimePrefix(decodeHtmlText(strField(obj, "title").ifBlank { strField(obj, "name") }))
      if (!isValidProgramTitle(title, epgId)) return@mapNotNull null
      val startMs =
        parseFlexibleTimestamp(
          strField(obj, "start_date").ifBlank { strField(obj, "start") },
          longField(obj, "start_timestamp"),
        )
      val endMs =
        parseFlexibleTimestamp(
          strField(obj, "end_date").ifBlank { strField(obj, "stop") }.ifBlank { strField(obj, "end") },
          longField(obj, "end_timestamp"),
        )
      if (startMs <= 0L || endMs <= startMs) return@mapNotNull null
      if (endMs < nowMillis - 12L * 3_600_000L) return@mapNotNull null
      val desc =
        decodeHtmlText(strField(obj, "desc").ifBlank { strField(obj, "description") })
          .let { if (it.equals(title, ignoreCase = true)) "" else it }
      EpgProgram(
        channelId = epgId,
        title = title,
        description = desc.ifBlank { if (epgId.equals("2M.ma", true)) "" else title },
        startMillis = startMs,
        endMillis = endMs,
        category = "Maroc",
      )
    }
  }

  fun buildStructuredMoroccanSchedule(
    channel: Channel,
    language: AppLanguage,
    nowMillis: Long = System.currentTimeMillis(),
  ): ChannelEpg {
    val cal = Calendar.getInstance(MOROCCO_WALL_TIMEZONE).apply {
      timeInMillis = nowMillis
      set(Calendar.HOUR_OF_DAY, 0)
      set(Calendar.MINUTE, 0)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }
    val todayMidnightMs = cal.timeInMillis
    val dayMs = 24L * 60L * 60L * 1000L
    val slots = moroccanGridForChannel(channel.id, channel.epgId)
    val epgKey = channel.epgId.ifBlank { channel.id }

    val programs = mutableListOf<EpgProgram>()
    // Build yesterday + today + tomorrow morning entries aligned to real Morocco GMT wall clock
    for (dayOffset in -1..1) {
      val baseMs = todayMidnightMs + dayOffset * dayMs
      for (i in slots.indices) {
        val slot = slots[i]
        val startMs = baseMs + (slot.hour * 60L + slot.minute) * 60_000L
        val nextStartMs =
          if (i + 1 < slots.size) {
            baseMs + (slots[i + 1].hour * 60L + slots[i + 1].minute) * 60_000L
          } else {
            val firstTomorrow = slots.first()
            baseMs + dayMs + (firstTomorrow.hour * 60L + firstTomorrow.minute) * 60_000L
          }
        val title =
          when (language) {
            AppLanguage.ARABIC -> slot.titleAr
            AppLanguage.FRENCH -> slot.titleFr
            AppLanguage.ENGLISH -> slot.titleEn
          }
        val category =
          when (language) {
            AppLanguage.ARABIC -> slot.categoryAr
            AppLanguage.FRENCH -> slot.categoryFr
            AppLanguage.ENGLISH -> slot.categoryEn
          }
        val desc =
          when (language) {
            AppLanguage.ARABIC -> slot.descAr
            AppLanguage.FRENCH -> slot.descFr
            AppLanguage.ENGLISH -> slot.descEn
          }
        programs.add(
          EpgProgram(
            channelId = epgKey,
            title = title,
            description = desc,
            startMillis = startMs,
            endMillis = nextStartMs,
            category = category,
          )
        )
      }
    }

    val filtered = programs.filter { it.endMillis >= nowMillis - 12L * 3_600_000L }.take(64)
    return ChannelEpg(upcoming = filtered).atTime(nowMillis)
  }

  private fun supplementAllMoroccanChannels(
    fetched: Map<String, ChannelEpg>,
    language: AppLanguage,
    nowMillis: Long,
  ): Map<String, ChannelEpg> {
    val result = LinkedHashMap<String, ChannelEpg>()
    fetched.forEach { (epgId, epg) ->
      if (epgId.equals("2M.ma", ignoreCase = true)) {
        sanitizeAndEnrich2mEpg(epg, language, nowMillis)?.let { result[epgId] = it }
      } else {
        result[epgId] = epg.atTime(nowMillis)
      }
    }
    PlaylistRepository.ALL_BUILT_IN_MOROCCAN_CHANNELS.forEach { ch ->
      val key = ch.epgId.ifBlank { ch.id }
      val existing = result[key]
      if (existing == null || existing.upcoming.isEmpty()) {
        result[key] = buildStructuredMoroccanSchedule(ch, language, nowMillis)
      } else {
        result[key] =
          backfillPastFromStructuredSchedule(
            existing = existing,
            channelId = ch.id,
            epgKey = key,
            language = language,
            nowMillis = nowMillis,
          )
      }
    }
    return result
  }

  internal fun sanitizeAndEnrich2mEpg(
    epg: ChannelEpg,
    language: AppLanguage,
    nowMillis: Long = System.currentTimeMillis(),
  ): ChannelEpg? {
    val validPrograms =
      epg.upcoming
        .mapNotNull { prog ->
          val cleanTitle = stripLeadingTimePrefix(decodeHtmlText(prog.title))
          if (!isValidProgramTitle(cleanTitle, "2M.ma")) return@mapNotNull null
          val cleanDesc = decodeHtmlText(prog.description)
          val needsBriefDesc =
            cleanDesc.isBlank() ||
              cleanDesc.equals(cleanTitle, ignoreCase = true) ||
              cleanDesc.length < 10 ||
              looksLikeUiNoise(cleanDesc)
          val enrichedDesc =
            if (needsBriefDesc) {
              buildBrief2mProgramDescription(cleanTitle, prog.category, prog.startMillis, language)
            } else {
              cleanDesc
            }
          prog.copy(
            title = cleanTitle,
            description = enrichedDesc,
          )
        }
    val distinctTitles = validPrograms.map { it.title.lowercase(Locale.US) }.distinct()
    if (validPrograms.size < 2 || distinctTitles.size < 2) {
      return null
    }
    val sanitized = ChannelEpg(upcoming = validPrograms.sortedBy { it.startMillis }).atTime(nowMillis)
    return backfillPastFromStructuredSchedule(
      existing = sanitized,
      channelId = "ma_2m",
      epgKey = "2M.ma",
      language = language,
      nowMillis = nowMillis,
    )
  }

  internal fun backfillPastFromStructuredSchedule(
    existing: ChannelEpg,
    channelId: String,
    epgKey: String,
    language: AppLanguage,
    nowMillis: Long = System.currentTimeMillis(),
  ): ChannelEpg {
    val pastWindowFloor = nowMillis - 12L * 3_600_000L
    val existingSorted =
      existing.upcoming
        .filter { it.endMillis > pastWindowFloor && it.startMillis < it.endMillis }
        .sortedBy { it.startMillis }
    if (existingSorted.isEmpty()) {
      return buildStructuredScheduleForKey(channelId, epgKey, language, nowMillis)
    }

    val structuredSlots =
      buildStructuredScheduleForKey(channelId, epgKey, language, nowMillis)
        .upcoming
        .filter { it.startMillis < nowMillis && it.endMillis > pastWindowFloor }

    val backfilled = mutableListOf<EpgProgram>()
    for (slot in structuredSlots) {
      var cursorStart = maxOf(slot.startMillis, pastWindowFloor)
      val slotEnd = slot.endMillis
      if (cursorStart >= slotEnd || cursorStart >= nowMillis) continue

      for (live in existingSorted) {
        if (live.endMillis <= cursorStart) continue
        if (live.startMillis >= slotEnd) break
        if (live.startMillis > cursorStart && cursorStart < nowMillis) {
          val pieceEnd = minOf(live.startMillis, slotEnd)
          if (pieceEnd - cursorStart >= 5L * 60_000L) {
            backfilled.add(slot.copy(startMillis = cursorStart, endMillis = pieceEnd))
          }
        }
        cursorStart = maxOf(cursorStart, live.endMillis)
        if (cursorStart >= slotEnd) break
      }

      if (cursorStart < slotEnd && cursorStart < nowMillis && (slotEnd - cursorStart) >= 5L * 60_000L) {
        backfilled.add(slot.copy(startMillis = cursorStart, endMillis = slotEnd))
      }
    }

    if (backfilled.isEmpty()) {
      return existing.atTime(nowMillis)
    }
    val merged =
      (existingSorted + backfilled)
        .sortedBy { it.startMillis }
        .distinctBy { it.startMillis to it.title }
    return ChannelEpg(upcoming = merged).atTime(nowMillis)
  }

  private fun buildStructuredScheduleForKey(
    channelId: String,
    epgKey: String,
    language: AppLanguage,
    nowMillis: Long,
  ): ChannelEpg {
    val cal = Calendar.getInstance(MOROCCO_WALL_TIMEZONE).apply {
      timeInMillis = nowMillis
      set(Calendar.HOUR_OF_DAY, 0)
      set(Calendar.MINUTE, 0)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }
    val todayMidnightMs = cal.timeInMillis
    val dayMs = 24L * 60L * 60L * 1000L
    val slots = moroccanGridForChannel(channelId, epgKey)
    val resolvedKey = epgKey.ifBlank { channelId }

    val programs = mutableListOf<EpgProgram>()
    for (dayOffset in -1..1) {
      val baseMs = todayMidnightMs + dayOffset * dayMs
      for (i in slots.indices) {
        val slot = slots[i]
        val startMs = baseMs + (slot.hour * 60L + slot.minute) * 60_000L
        val nextStartMs =
          if (i + 1 < slots.size) {
            baseMs + (slots[i + 1].hour * 60L + slots[i + 1].minute) * 60_000L
          } else {
            val firstTomorrow = slots.first()
            baseMs + dayMs + (firstTomorrow.hour * 60L + firstTomorrow.minute) * 60_000L
          }
        val title =
          when (language) {
            AppLanguage.ARABIC -> slot.titleAr
            AppLanguage.FRENCH -> slot.titleFr
            AppLanguage.ENGLISH -> slot.titleEn
          }
        val category =
          when (language) {
            AppLanguage.ARABIC -> slot.categoryAr
            AppLanguage.FRENCH -> slot.categoryFr
            AppLanguage.ENGLISH -> slot.categoryEn
          }
        val desc =
          when (language) {
            AppLanguage.ARABIC -> slot.descAr
            AppLanguage.FRENCH -> slot.descFr
            AppLanguage.ENGLISH -> slot.descEn
          }
        programs.add(
          EpgProgram(
            channelId = resolvedKey,
            title = title,
            description = desc,
            startMillis = startMs,
            endMillis = nextStartMs,
            category = category,
          )
        )
      }
    }

    val filtered = programs.filter { it.endMillis >= nowMillis - 12L * 3_600_000L }.take(64)
    return ChannelEpg(upcoming = filtered).atTime(nowMillis)
  }

  private fun buildBrief2mProgramDescription(
    title: String,
    category: String,
    startMillis: Long,
    language: AppLanguage,
  ): String {
    val lowTitle = title.lowercase(Locale.US)
    val lowCat = category.lowercase(Locale.US)

    // Match well-known 2M programs first
    val matchedSlot =
      DEUX_M_GRID.firstOrNull { slot ->
        when {
          lowTitle.contains("info soir") || lowTitle.contains("français") -> slot.titleFr.contains("Info Soir", true)
          title.contains("المسائية") || lowTitle.contains("massaiya") || lowTitle.contains("20h45") ->
            slot.titleAr == "المسائية"
          title.contains("الأخبار العربية") || lowTitle.contains("12h45") || lowTitle.contains("arabe") ->
            slot.titleAr == "الأخبار العربية"
          lowTitle.contains("sabahiyat") || title.contains("صباحيات") ->
            slot.titleFr.contains("Sabahiyat", true)
          lowTitle.contains("rachid") || title.contains("رشيد") ->
            slot.titleFr.contains("Rachid", true)
          lowTitle.contains("cuisine") || title.contains("طبخ") || title.contains("شهيوات") ->
            slot.titleFr.contains("Cuisine", true)
          else -> false
        }
      }
    if (matchedSlot != null) {
      return when (language) {
        AppLanguage.ARABIC -> matchedSlot.descAr
        AppLanguage.FRENCH -> matchedSlot.descFr
        AppLanguage.ENGLISH -> matchedSlot.descEn
      }
    }

    val gmtCal = Calendar.getInstance(MOROCCO_WALL_TIMEZONE).apply { timeInMillis = startMillis }
    val slotMod = gmtCal.get(Calendar.HOUR_OF_DAY) * 60 + gmtCal.get(Calendar.MINUTE)
    val byCategory =
      when {
        lowCat.contains("info") || lowCat.contains("journal") || lowCat.contains("أخبار") || lowTitle.contains("journal") || title.contains("أخبار") ->
          when (language) {
            AppLanguage.ARABIC -> "نشرة إخبارية تقدم مستجدات المغرب والعالم على القناة الثانية دوزيم."
            AppLanguage.FRENCH -> "Édition d'information couvrant l'actualité marocaine et internationale sur 2M."
            AppLanguage.ENGLISH -> "News bulletin covering national Moroccan and world developments on 2M."
          }
        lowCat.contains("série") || lowCat.contains("drama") || lowCat.contains("دراما") || lowTitle.contains("feuilleton") || title.contains("مسلسل") ->
          when (language) {
            AppLanguage.ARABIC -> "عمل درامي اجتماعي يعرض قصصاً من الواقع المغربي والعائلي على دوزيم."
            AppLanguage.FRENCH -> "Série dramatique quotidienne suivie par les téléspectateurs sur 2M Maroc."
            AppLanguage.ENGLISH -> "Popular drama series exploring Moroccan family and social stories on 2M."
          }
        lowCat.contains("ciné") || lowCat.contains("film") || lowCat.contains("فيلم") ->
          when (language) {
            AppLanguage.ARABIC -> "عرض سينمائي أو فيلم تلفزي مغربي مختار ضمن شبكة برامج دوزيم."
            AppLanguage.FRENCH -> "Téléfilm ou long métrage programmé sur 2M Maroc."
            AppLanguage.ENGLISH -> "Feature film or Moroccan TV movie presentation on 2M."
          }
        lowCat.contains("sport") || lowCat.contains("رياض") ->
          when (language) {
            AppLanguage.ARABIC -> "متابعة رياضية وتحليل لأبرز المنافسات والنتائج الوطنية والدولية."
            AppLanguage.FRENCH -> "Rendez-vous sportif consacré aux compétitions nationales et internationales."
            AppLanguage.ENGLISH -> "Sports magazine covering national competitions and highlights."
          }
        lowCat.contains("doc") || lowCat.contains("وثائق") || lowCat.contains("mag") || lowCat.contains("مجلة") ->
          when (language) {
            AppLanguage.ARABIC -> "برنامج وثائقي أو مجلة مجتمعية تسلط الضوء على قضايا ثقافية وإنسانية بالمغرب."
            AppLanguage.FRENCH -> "Magazine de société et documentaire autour des thématiques marocaines."
            AppLanguage.ENGLISH -> "Society magazine and documentary highlighting Moroccan culture and stories."
          }
        else -> null
      }
    if (byCategory != null) return byCategory

    // Time-slot fallback in DEUX_M_GRID
    val nearestSlot =
      DEUX_M_GRID.minByOrNull { s ->
        kotlin.math.abs((s.hour * 60 + s.minute) - slotMod)
      }
    if (nearestSlot != null) {
      return when (language) {
        AppLanguage.ARABIC -> nearestSlot.descAr
        AppLanguage.FRENCH -> nearestSlot.descFr
        AppLanguage.ENGLISH -> nearestSlot.descEn
      }
    }

    return when (language) {
      AppLanguage.ARABIC -> "برنامج من شبكة البث اليومية للقناة الثانية المغربية (دوزيم)."
      AppLanguage.FRENCH -> "Programme de la grille quotidienne de 2M Maroc."
      AppLanguage.ENGLISH -> "Scheduled broadcast on 2M Morocco."
    }
  }

  private fun stripLeadingTimePrefix(raw: String): String =
    raw
      .replace(Regex("""^(?:[01]?\d|2[0-3])\s*[hH:]\s*[0-5]\d(?:\s*[-–|•:]\s*)?"""), "")
      .trim()

  internal fun isValidProgramTitle(rawTitle: String, epgId: String = ""): Boolean {
    val clean = rawTitle.trim()
    if (clean.length !in 2..140) return false
    if (!clean.any { it.isLetter() }) return false
    if (looksLikeUiNoise(clean)) return false
    val timeOnly = Regex("""^(?:[01]?\d|2[0-3])\s*[:hH]\s*[0-5]\d(?:\s*(?:min|mn))?$""")
    if (timeOnly.matches(clean)) return false
    val durationOnly = Regex("""(?i)^\d{1,3}\s*(?:mn|min|h|sec|س|د)$""")
    if (durationOnly.matches(clean)) return false

    val low = clean.lowercase(Locale.US)
    val genericTitles =
      setOf(
        "programme",
        "program",
        "programme tv",
        "émission",
        "emission",
        "indisponible",
        "non communiqué",
        "à venir",
        "a venir",
        "unavailable",
        "no title",
        "sans titre",
        "broadcast",
        "maroc",
        "tv",
        "2m",
        "2m maroc",
        "2m tv",
        "دوزيم",
        "دوزيم 2m",
        "برنامج",
        "غير متوفر",
      )
    if (low in genericTitles) return false
    if (epgId.equals("2M.ma", ignoreCase = true) && (low == "2m monde" || low == "la deux")) {
      return false
    }
    return true
  }

  private fun parseFlexibleTimestamp(raw: String, epochSecOrMs: Long): Long {
    if (epochSecOrMs > 0L) {
      return if (epochSecOrMs < 10_000_000_000L) epochSecOrMs * 1000L else epochSecOrMs
    }
    val clean = raw.trim()
    if (clean.isEmpty()) return 0L
    val formats =
      listOf(
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ss",
        "yyyy-MM-dd HH:mm:ss Z",
        "yyyy-MM-dd HH:mm:ss",
        "yyyyMMddHHmmss Z",
      )
    for (pattern in formats) {
      runCatching {
        val sdf = SimpleDateFormat(pattern, Locale.US)
        if (pattern.endsWith("'Z'")) {
          sdf.timeZone = TimeZone.getTimeZone("UTC")
        } else if (!pattern.contains("Z") && !pattern.contains("X")) {
          sdf.timeZone = MOROCCO_WALL_TIMEZONE
        }
        sdf.parse(clean)?.time?.let { return it }
      }
    }
    return 0L
  }

  private fun decodeHtmlText(raw: String): String =
    raw
      .replace(Regex("<[^>]+>"), " ")
      .replace("&nbsp;", " ")
      .replace("&amp;", "&")
      .replace("&quot;", "\"")
      .replace("&#039;", "'")
      .replace("&#39;", "'")
      .replace("&rsquo;", "'")
      .replace("&lsquo;", "'")
      .replace("&eacute;", "é")
      .replace("&egrave;", "è")
      .replace("&ecirc;", "ê")
      .replace("&agrave;", "à")
      .replace("&ccedil;", "ç")
      .replace("&ocirc;", "ô")
      .replace(Regex("\\s+"), " ")
      .trim()

  private fun looksLikeUiNoise(text: String): Boolean {
    val low = text.lowercase(Locale.US)
    return low.contains("http") ||
      low.contains("cookie") ||
      low.contains("javascript") ||
      low == "direct" ||
      low == "live" ||
      low == "مباشر" ||
      low == "toutes les chaînes" ||
      low == "programme tv" ||
      low.startsWith("voir la fiche")
  }

  private fun writeCacheJson(file: File, map: Map<String, ChannelEpg>) {
    runCatching {
      val root = JSONObject()
      map.forEach { (epgId, chEpg) ->
        val arr = JSONArray()
        chEpg.upcoming.forEach { prog ->
          arr.put(
            JSONObject().apply {
              put("channelId", prog.channelId)
              put("title", prog.title)
              put("description", prog.description)
              put("startMillis", prog.startMillis)
              put("endMillis", prog.endMillis)
              put("category", prog.category)
            }
          )
        }
        root.put(epgId, arr)
      }
      file.writeText(root.toString(), Charsets.UTF_8)
    }
  }

  private fun readCacheJson(file: File, nowMillis: Long): Map<String, ChannelEpg> =
    runCatching {
      val root = JSONObject(file.readText(Charsets.UTF_8))
      val out = LinkedHashMap<String, ChannelEpg>()
      root.keys().forEach { epgId ->
        val arr = root.optJSONArray(epgId) ?: return@forEach
        val list = mutableListOf<EpgProgram>()
        for (i in 0 until arr.length()) {
          val o = arr.optJSONObject(i) ?: continue
          val start = o.optLong("startMillis", 0L)
          val end = o.optLong("endMillis", 0L)
          val title = o.optString("title", "").trim()
          if (title.isNotEmpty() && start > 0L && end > nowMillis - 12L * 3_600_000L) {
            list.add(
              EpgProgram(
                channelId = o.optString("channelId", epgId),
                title = title,
                description = o.optString("description", ""),
                startMillis = start,
                endMillis = end,
                category = o.optString("category", "SNRT Maroc"),
              )
            )
          }
        }
        if (list.isNotEmpty()) {
          out[epgId] = ChannelEpg(upcoming = list.sortedBy { it.startMillis }).atTime(nowMillis)
        }
      }
      out
    }.getOrDefault(emptyMap())

  private fun moroccanGridForChannel(channelId: String, epgId: String): List<MoroccanSlot> =
    when {
      channelId == "snrt_al_aoula" || epgId.equals("AlAoula.ma", true) -> AL_AOULA_GRID
      channelId == "ma_2m" || epgId.equals("2M.ma", true) -> DEUX_M_GRID
      channelId == "snrt_arryadia" || epgId.equals("Arryadia.ma", true) -> ARRYADIA_GRID
      channelId == "ma_medi1tv" || epgId.equals("Medi1TV.ma", true) -> MEDI1_GRID
      channelId == "snrt_assadissa" || epgId.equals("Assadissa.ma", true) -> ASSADISSA_GRID
      channelId == "snrt_athaqafia" || epgId.equals("Athaqafia.ma", true) -> ATHAQAFIA_GRID
      channelId == "snrt_tamazight" || epgId.equals("TamazightTV.ma", true) -> TAMAZIGHT_GRID
      channelId == "snrt_laayoune" || epgId.equals("AlAoulaLaayoune.ma", true) -> LAAYOUNE_GRID
      else -> AL_MAGHRIBIA_GRID
    }

  private fun slot(
    hour: Int,
    minute: Int,
    ar: String,
    fr: String,
    en: String,
    catAr: String = "وطنية",
    catFr: String = "Généraliste",
    catEn: String = "General",
    descAr: String = ar,
    descFr: String = fr,
    descEn: String = en,
  ) = MoroccanSlot(hour, minute, ar, fr, en, catAr, catFr, catEn, descAr, descFr, descEn)

  private val AL_AOULA_GRID =
    listOf(
      slot(0, 0, "نشرة منتصف الليل الإخبارية", "Journal de minuit", "Midnight News Bulletin", "أخبار", "Info", "News", "ملخص لأهم الأحداث الوطنية والدولية خلال اليوم."),
      slot(1, 0, "سهرات ووثائقيات مغربية", "Soirée et documentaires marocains", "Moroccan Evening & Documentaries", "وثائقي", "Documentaire", "Documentary"),
      slot(6, 0, "القرآن الكريم والصباح المبارك", "Récitation du Coran", "Morning Quran Recitation", "ديني", "Religion", "Faith"),
      slot(7, 30, "صباح الأولى المباشر", "Al Aoula Matin", "Al Aoula Morning Live", "مجلة", "Magazine", "Magazine", "فقرات صباحية متنوعة، نصائح صحية وأحوال الطقس بالمغرب."),
      slot(10, 0, "أمودو - رحلات في المغرب", "Amoudou - Découverte du Maroc", "Amoudou - Exploring Morocco", "وثائقي", "Documentaire", "Documentary"),
      slot(11, 30, "موجز أخبار المنتصف", "Flash Info", "Midday Brief", "أخبار", "Info", "News"),
      slot(12, 45, "النشرة الإخبارية الأولى (الظهيرة)", "Journal Télévisé 13h", "Main Midday News Bulletin", "أخبار", "Info", "News", "نشرة أخبار الظهيرة المفصلة على القناة الأولى المغربية."),
      slot(14, 0, "مسلسلات وبرامج الأسرة المغربية", "Séries et famille", "Moroccan Drama & Family", "دراما", "Série", "Drama"),
      slot(17, 0, "أخبار الجهات المغربية", "Journal des régions", "Regional News Report", "أخبار", "Info", "News"),
      slot(18, 30, "النشرة الأمازيغية / الفرنسية", "JT Amazigh & Français", "Amazigh & French News", "أخبار", "Info", "News"),
      slot(19, 30, "سلسلة المساء المغربية", "Série du soir", "Evening Moroccan Series", "دراما", "Série", "Drama"),
      slot(20, 30, "النشرة الإخبارية الرئيسية", "Le Grand Journal 20h30", "Al Aoula Main Evening News", "أخبار", "Info", "News", "النشرة المسائية الرئيسية لأخبار المغرب والعالم مع التقارير الميدانية."),
      slot(21, 30, "ملفات للنقاش / سهرة الأولى", "Débat & Soirée Al Aoula", "Al Aoula Prime Time Show", "حوار", "Débat", "Talk Show"),
      slot(23, 0, "مدار الاقتصاد والثقافة", "Économie & Culture", "Economy & Culture Tonight", "مجلة", "Magazine", "Magazine"),
    )

  private val DEUX_M_GRID =
    listOf(
      slot(
        0, 0,
        "أستوديو 2M والسهرات الفنية", "Soirée 2M & Musique", "2M Night Music & Talk",
        "منوعات", "Divertissement", "Entertainment",
        "سهرة موسيقية وحوارية مع أبرز الفنانين والمواهب المغربية.",
        "Soirée musicale et entretiens avec des artistes et talents marocains.",
        "Late-night music showcase and conversations with Moroccan artists.",
      ),
      slot(
        7, 0,
        "صباحيات دوزيم", "Sabahiyat 2M", "2M Morning Show",
        "مجلة", "Magazine", "Magazine",
        "برنامج صباحي نسائي وأسري شامل يقدم فقرات في الصحة والطبخ والموضة على القناة الثانية.",
        "Magazine matinal familial abordant bien-être, cuisine, décoration et vie quotidienne sur 2M.",
        "Daily family morning magazine covering wellness, lifestyle, and home tips on 2M.",
      ),
      slot(
        9, 30,
        "كوميديا وسيتكوم مغربي", "Sitcom Marocain", "Moroccan Sitcom",
        "كوميديا", "Comédie", "Comedy",
        "مواقف كوميدية عائلية طريفة من إنتاج الدراما التلفزية المغربية.",
        "Comédie familiale et situations humoristiques issues des productions marocaines de 2M.",
        "Lighthearted Moroccan family comedy and sitcom entertainment.",
      ),
      slot(
        11, 0,
        "الشيف في منزلكم / الطبخ المغربي", "Cuisine Marocaine & Astuces", "Moroccan Cuisine & Chef",
        "طبخ", "Cuisine", "Culinary",
        "وصفات مغربية أصيلة ونصائح مطبخية عملية مع أمهر الطهاة.",
        "Recettes traditionnelles marocaines et astuces culinaires présentées pas à pas.",
        "Authentic Moroccan recipes and practical cooking tips with guest chefs.",
      ),
      slot(
        12, 45,
        "الأخبار العربية", "Journal Télévisé 12h45", "2M Midday Arabic News",
        "أخبار", "Info", "News",
        "النشرة الإخبارية العربية للظهيرة وتغطية أبرز الأحداث الوطنية والدولية على دوزيم.",
        "Journal télévisé de la mi-journée en arabe consacré à l'actualité nationale et mondiale.",
        "2M Midday Arabic news bulletin with national and international reports.",
      ),
      slot(
        13, 45,
        "قصص إنسانية وأفلام تلفزية", "Téléfilm & Histoires Humaines", "Society Stories & TV Movie",
        "دراما", "Cinéma", "Movies",
        "دراما اجتماعية وأفلام تلفزية مغربية تسلط الضوء على قضايا الأسرة والمجتمع.",
        "Téléfilm marocain et récits humains explorant les réalités sociales et familiales.",
        "Moroccan TV drama and human-interest feature stories.",
      ),
      slot(
        17, 0,
        "موعد الظهيرة والرياضة", "Magazine & Sport 2M", "2M Afternoon Magazine",
        "منوعات", "Magazine", "Magazine",
        "مجلة مسائية متنوعة تجمع بين الأخبار الرياضية والأنشطة الثقافية والفنية.",
        "Magazine de fin d'après-midi mêlant actualité sportive, culture et découvertes.",
        "Afternoon magazine blending Moroccan sports updates, arts, and culture.",
      ),
      slot(
        18, 45,
        "مسلسل دوزيم اليومي", "Feuilleton Quotidien 2M", "2M Daily Drama Series",
        "دراما", "Série", "Drama",
        "حلقات متواصلة من الدراما المغربية والمدبلجة ضمن الموعد اليومي المسائي.",
        "Épisode quotidien du feuilleton dramatique suivi sur 2M Maroc.",
        "Daily evening drama series episode broadcast on 2M Morocco.",
      ),
      slot(
        20, 0,
        "Info Soir", "Info Soir 2M", "2M Info Soir",
        "أخبار", "Info", "News",
        "النشرة الإخبارية المسائية باللغة الفرنسية مع تقارير اقتصادية وميدانية (20:00 بتوقيت المغرب).",
        "Grand journal du soir en français avec reportages et analyses économiques à 20h00 GMT.",
        "2M evening French news edition featuring field reports and economic briefs.",
      ),
      slot(
        20, 45,
        "المسائية", "Journal Principal Al Massaiya", "2M Main Evening News (Al Massaiya)",
        "أخبار", "Info", "News",
        "النشرة الإخبارية المسائية الرئيسية باللغة العربية على القناة الثانية دوزيم (20:45 بتوقيت المغرب).",
        "Édition principale du soir en arabe (Al Massaiya) sur 2M à 20h45 GMT.",
        "2M flagship evening Arabic news bulletin (Al Massaiya) at 20:45 GMT.",
      ),
      slot(
        21, 35,
        "برنامج رشيد شو / ملفات كبرى", "Rachid Show / Grands Dossiers", "Rachid Show / Prime Special",
        "حوار", "Divertissement", "Talk Show",
        "لقاء حواري ترفيهي أو تحقيقات خاصة حول قضايا المجتمع المغربي وضيوف الفن والرياضة.",
        "Talk-show divertissant ou grand dossier d'actualité avec des invités de premier plan.",
        "Prime-time talk show or investigative special featuring prominent guests.",
      ),
      slot(
        23, 0,
        "تحقيقات ومجتمع دوزيم", "Enquêtes & Société 2M", "2M Investigations",
        "مجلة", "Magazine", "Magazine",
        "برنامج استقصائي يتناول ملفات اجتماعية واقتصادية مع شهادات حية من الميدان.",
        "Émission d'investigation abordant des dossiers de société avec reportages de terrain.",
        "Investigative magazine exploring social and economic topics across Morocco.",
      ),
    )

  private val ARRYADIA_GRID =
    listOf(
      slot(0, 0, "ملخصات المباريات والبطولات", "Résumés des matchs", "Match Highlights Replay", "رياضة", "Sport", "Sports"),
      slot(8, 0, "صباح الرياضية المباشر", "Matinale Arryadia", "Arryadia Morning Sports", "رياضة", "Sport", "Sports"),
      slot(11, 0, "الرياضات الأولمبية والفنون القتالية", "Sports Olympiques & Combat", "Olympic & Combat Sports", "رياضة", "Sport", "Sports"),
      slot(13, 0, "موجز أخبار الرياضة المغربية", "Flash Info Sport", "Moroccan Sports Bulletin", "أخبار رياضية", "Info Sport", "Sports News"),
      slot(15, 0, "مباريات البطولة الاحترافية (نقل مباشر)", "Botola Pro En Direct", "Botola Pro Live Action", "كرة القدم", "Football", "Football", "نقل وتحليل مباريات البطولة الوطنية الاحترافية لكرة القدم."),
      slot(18, 0, "كواليس الملاعب والأندية", "Coulisses des clubs", "Clubs & Stadium Behind the Scenes", "مجلة رياضية", "Magazine", "Magazine"),
      slot(20, 0, "ستوديو الرياضية - تحليل البطولة", "Studio Botola Pro", "Botola Pro Analysis Studio", "تحليل", "Analyse", "Analysis", "تحليل تقني وتكتيكي لنتائج البطولة المغربية والمنافسات الإفريقية."),
      slot(22, 0, "الحصاد الرياضي اليومي", "Journal Sportif du Soir", "Daily Sports Harvest", "أخبار رياضية", "Info Sport", "Sports News"),
    )

  private val MEDI1_GRID =
    listOf(
      slot(0, 0, "حصاد الليل الإخباري", "Le Grand Journal de la Nuit", "Midnight News Harvest", "أخبار", "Info", "News"),
      slot(6, 0, "ميدي 1 الصباحية (مباشر)", "Medi1 Matin Direct", "Medi1 Morning Live", "أخبار", "Info", "News", "نشرة إخبارية متواصلة وتغطية لأخبار المغرب وأفريقيا."),
      slot(10, 0, "ملفات اقتصادية وأسواق المال", "Économie & Marchés", "Economy & Markets", "اقتصاد", "Économie", "Economy"),
      slot(12, 0, "نشرات منتصف النهار المغاربية", "Le 12h Maghreb & Monde", "Maghreb Midday Desk", "أخبار", "Info", "News"),
      slot(14, 0, "أفريقيا والمغرب اليوم", "Afrique & Maroc Aujourd'hui", "Africa & Morocco Today", "حوار", "Débat", "Talk Show"),
      slot(17, 0, "الساعة الإخبارية المغاربية", "L'Heure Info Maghreb", "Maghreb News Hour", "أخبار", "Info", "News"),
      slot(19, 30, "ملف للنقاش - قضايا راهنة", "Débat & Enjeux", "Issues & Debate", "حوار", "Débat", "Debate", "حوار تحليلي بمشاركة خبراء ومحللين سياسيين واقتصاديين."),
      slot(21, 0, "النشرة الرئيسية ميدي 1 تيفي", "Le 21h Medi1TV", "Medi1TV Prime News", "أخبار", "Info", "News"),
      slot(22, 30, "بانوراما الصحافة الدولية", "Revue de Presse Internationale", "International Press Review", "أخبار", "Info", "News"),
    )

  private val ASSADISSA_GRID =
    listOf(
      slot(0, 0, "تلاوات قرآنية خاشعة برواية ورش", "Récitation du Saint Coran", "Holy Quran Recitation (Warsh)", "قرآن", "Coran", "Quran"),
      slot(6, 0, "أذكار الصباح وتفسير القرآن", "Exégèse & Invocations", "Morning Tafsir & Adhkar", "ديني", "Religion", "Religion"),
      slot(9, 0, "الدروس الحسنية والحديث النبوي", "Hadith & Sciences Islamiques", "Hadith & Islamic Studies", "ديني", "Religion", "Religion"),
      slot(12, 0, "الفقه وأصوله والقضايا المعاصرة", "Fiqh & Jurisprudence", "Fiqh & Jurisprudence", "ديني", "Religion", "Religion"),
      slot(15, 0, "السيرة النبوية المباركة", "Biographie du Prophète", "Prophetic Biography", "تاريخ", "Histoire", "History"),
      slot(18, 0, "مجالس الذكر والمديح المغربي", "Invocations et Madih", "Spiritual Gatherings", "تراث", "Patrimoine", "Heritage"),
      slot(21, 0, "برامج التوجيه الديني والأسري", "Orientation Religieuse & Famille", "Religious & Family Guidance", "ديني", "Religion", "Religion"),
    )

  private val ATHAQAFIA_GRID =
    listOf(
      slot(0, 0, "وثائقيات التراث والحضارة المغربية", "Documentaires Patrimoine", "Moroccan Heritage Documentaries", "ثقافة", "Culture", "Culture"),
      slot(8, 0, "دروس جامعية ومحاضرات أكاديمية", "Cours Universitaires", "University Lectures", "تعليم", "Éducation", "Education"),
      slot(12, 0, "منابر الفكر والأدب المغربي", "Lettres et Pensée", "Moroccan Thought & Literature", "ثقافة", "Culture", "Culture"),
      slot(16, 0, "التعريف بالمآثر التاريخية المغربية", "Monuments & Histoire", "Historic Monuments", "وثائقي", "Documentaire", "Documentary"),
      slot(20, 0, "مجلة الإبداع والفنون التشكيلية", "Arts & Création", "Arts & Creation Magazine", "فنون", "Arts", "Arts"),
    )

  private val TAMAZIGHT_GRID =
    listOf(
      slot(0, 0, "سهرات وفنون أمازيغية أصيلة", "Arts et Musique Amazighs", "Amazigh Arts & Music", "تراث", "Culture", "Culture"),
      slot(8, 0, "الصباح الأمازيغي", "Matinale Tamazight", "Tamazight Morning", "مجلة", "Magazine", "Magazine"),
      slot(13, 0, "النشرة الإخبارية الأمازيغية", "Journal en Amazigh", "Amazigh Midday News", "أخبار", "Info", "News"),
      slot(16, 0, "شؤون جهوية والتنمية القروية", "Affaires Régionales", "Regional Development", "مجتمع", "Société", "Society"),
      slot(20, 30, "المساء الإخباري بتمازيغت", "Le Grand Journal Tamazight", "Tamazight Evening News", "أخبار", "Info", "News"),
    )

  private val LAAYOUNE_GRID =
    listOf(
      slot(0, 0, "سمر التراث الحساني والموسيقى", "Patrimoine Hassani", "Hassani Music & Heritage", "تراث", "Patrimoine", "Heritage"),
      slot(9, 0, "صباح الصحراء المغربية", "Matinale de Laâyoune", "Laâyoune Morning", "مجلة", "Magazine", "Magazine"),
      slot(13, 0, "نشرة أخبار الأقاليم الجنوبية", "Journal des Provinces du Sud", "Southern Provinces News", "أخبار", "Info", "News"),
      slot(17, 0, "قضايا التنمية بالجهات الجنوبية", "Développement Régional", "Regional Growth", "اقتصاد", "Économie", "Economy"),
      slot(21, 0, "النشرة المسائية - مباشر من العيون", "Édition du Soir - Laâyoune", "Evening News from Laayoune", "أخبار", "Info", "News"),
    )

  private val AL_MAGHRIBIA_GRID =
    listOf(
      slot(0, 0, "إعادة برامج وقصص المغاربة بالخارج", "MRE & Magazines", "Moroccans Worldwide", "مجلة", "Magazine", "Magazine"),
      slot(8, 0, "مباشر المغرب الصباحي", "Maroc Matin", "Morocco Morning Live", "أخبار", "Info", "News"),
      slot(12, 30, "نشرة أخبار الظهيرة المغربية", "Journal de la Mi-Journée", "Morocco Midday News", "أخبار", "Info", "News"),
      slot(16, 0, "ملفات وطنية واقتصادية", "Dossiers Nationaux", "National & Economic Focus", "اقتصاد", "Économie", "Economy"),
      slot(20, 30, "النشرة الرئيسية - القناة المغربية", "Grand Journal Al Maghribia", "Al Maghribia Prime News", "أخبار", "Info", "News"),
      slot(22, 0, "سهرة الدراما والثقافة المغربية", "Soirée Culture & Drame", "Drama & Culture Evening", "ثقافة", "Culture", "Culture"),
    )
}
