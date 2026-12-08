package com.example.util

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class AppUpdateInfo(
  val latestVersion: String,
  val releaseName: String,
  val releaseNotes: String,
  val downloadUrl: String,
  val hasUpdate: Boolean,
  val isDirectApk: Boolean = downloadUrl.endsWith(".apk", ignoreCase = true),
  val noReleasesPublished: Boolean = false,
)

sealed interface AppUpdateState {
  data object Idle : AppUpdateState

  data object Checking : AppUpdateState

  data class UpToDate(
    val currentVersion: String,
    val noReleasesPublished: Boolean = false,
  ) : AppUpdateState

  data class Available(val info: AppUpdateInfo) : AppUpdateState

  data class Downloading(
    val info: AppUpdateInfo,
    val progressPercent: Int,
    val downloadedMb: Float,
    val totalMb: Float,
  ) : AppUpdateState

  data class ReadyToInstall(
    val info: AppUpdateInfo,
    val apkPath: String,
    val needsInstallPermission: Boolean = false,
  ) : AppUpdateState

  data class Error(
    val message: String,
    val isSignatureMismatch: Boolean = false,
  ) : AppUpdateState
}

sealed interface InstallOutcome {
  data class Started(val message: String) : InstallOutcome
  data class Failure(val message: String, val isSignatureMismatch: Boolean = false) : InstallOutcome
}

sealed interface ApkCompatibilityResult {
  data object Compatible : ApkCompatibilityResult
  data class SignatureMismatch(val message: String) : ApkCompatibilityResult
  data class PackageMismatch(val message: String) : ApkCompatibilityResult
}

class UpdateInstallStatusReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    if (intent == null) return
    val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
    val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
    AppLogger.log("PackageInstaller status=$status msg=$message")

    when (status) {
      PackageInstaller.STATUS_PENDING_USER_ACTION -> {
        val confirmIntent =
          IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
        if (confirmIntent != null) {
          confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          runCatching { context.startActivity(confirmIntent) }.onFailure { err ->
            AppLogger.logError("UpdateInstallStatusReceiver.startActivity", err)
            AppUpdateChecker.emitInstallOutcome(
              InstallOutcome.Failure(err.message ?: "Unable to open installer prompt")
            )
          }
        }
      }

      PackageInstaller.STATUS_SUCCESS -> {
        AppUpdateChecker.emitInstallOutcome(InstallOutcome.Started("OK"))
      }

      PackageInstaller.STATUS_FAILURE_CONFLICT -> {
        AppUpdateChecker.emitInstallOutcome(
          InstallOutcome.Failure(
            message.ifBlank { "Package signature conflict" },
            isSignatureMismatch = true,
          )
        )
      }

      else -> {
        val mismatch =
          message.contains("SIGNATURE", ignoreCase = true) ||
            message.contains("UPDATE_INCOMPATIBLE", ignoreCase = true) ||
            message.contains("CONFLICT", ignoreCase = true)
        AppUpdateChecker.emitInstallOutcome(
          InstallOutcome.Failure(
            message.ifBlank { "Install failed (status=$status)" },
            isSignatureMismatch = mismatch,
          )
        )
      }
    }
  }
}

object AppUpdateChecker {
  const val GITHUB_OWNER_REPO = "rakki.khalid/LiveTV"
  internal val ALLOWED_OWNER_REPOS =
    listOf("rakki.khalid/LiveTV", "rakki-khalid/LiveTV", "rakkikhalid/LiveTV")
  const val GITHUB_RELEASES_API_URL =
    "https://api.github.com/repos/rakki.khalid/LiveTV/releases/latest"
  const val GITHUB_RELEASES_LIST_URL =
    "https://api.github.com/repos/rakki.khalid/LiveTV/releases?per_page=5"
  const val GITHUB_RELEASES_ATOM_URL =
    "https://github.com/rakki.khalid/LiveTV/releases.atom"
  const val GITHUB_RELEASES_LATEST_WEB_URL =
    "https://github.com/rakki.khalid/LiveTV/releases/latest"
  const val GITHUB_RELEASES_PAGE_URL =
    "https://github.com/rakki.khalid/LiveTV/releases"

  private val _installOutcomes = MutableSharedFlow<InstallOutcome>(extraBufferCapacity = 8)
  val installOutcomes: SharedFlow<InstallOutcome> = _installOutcomes.asSharedFlow()

  internal fun emitInstallOutcome(outcome: InstallOutcome) {
    _installOutcomes.tryEmit(outcome)
  }

  fun isAllowedRepoUrl(url: String): Boolean {
    val clean = url.trim()
    if (clean.isEmpty()) return false
    if (clean.contains("MubasherTV", ignoreCase = true)) return false
    val uri = runCatching { java.net.URI(clean) }.getOrNull() ?: return false
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    val host = uri.host.orEmpty().lowercase(java.util.Locale.US)
    val path = uri.path.orEmpty()
    return when (host) {
      "github.com", "www.github.com" ->
        ALLOWED_OWNER_REPOS.any { repo ->
          path.startsWith("/$repo/", ignoreCase = true) ||
            path.equals("/$repo", ignoreCase = true)
        }
      "api.github.com" ->
        ALLOWED_OWNER_REPOS.any { repo ->
          path.startsWith("/repos/$repo/", ignoreCase = true) ||
            path.equals("/repos/$repo", ignoreCase = true)
        }
      else -> false
    }
  }

  internal fun buildExpandedAssetsUrl(
    tag: String,
    ownerRepo: String = GITHUB_OWNER_REPO,
  ): String {
    val encodedTag = java.net.URLEncoder.encode(tag.trim(), "UTF-8").replace("+", "%20")
    return "https://github.com/$ownerRepo/releases/expanded_assets/$encodedTag"
  }

  private fun buildDirectGitHubClient(baseClient: OkHttpClient): OkHttpClient =
    baseClient.newBuilder()
      .proxy(java.net.Proxy.NO_PROXY)
      .proxySelector(java.net.ProxySelector.getDefault())
      .apply {
        interceptors().clear()
        networkInterceptors().clear()
      }
      .build()

  suspend fun fetchLatestRelease(
    currentVersion: String,
    httpClient: OkHttpClient,
  ): Result<AppUpdateInfo> =
    withContext(Dispatchers.IO) {
      runCatching {
        val cleanClient = buildDirectGitHubClient(httpClient)
        var lastError: Throwable? = null

        var confirmedEmptyRepoPageUrl: String? = null
        for (ownerRepo in ALLOWED_OWNER_REPOS) {
          val apiLatestUrl = "https://api.github.com/repos/$ownerRepo/releases/latest"
          val apiListUrl = "https://api.github.com/repos/$ownerRepo/releases?per_page=5"

          val latestAttempt =
            runCatching { fetchReleaseObject(apiLatestUrl, currentVersion, cleanClient) }
              .onFailure { firstErr ->
                lastError = firstErr
                AppLogger.log("GitHub latest release API check failed ($ownerRepo: ${firstErr.message})")
              }
              .getOrNull()
          if (latestAttempt != null && (latestAttempt.isDirectApk || !latestAttempt.hasUpdate)) {
            return@runCatching latestAttempt
          }

          val listAttempt =
            runCatching { fetchReleaseListFallback(apiListUrl, ownerRepo, currentVersion, cleanClient) }
              .onFailure { listErr ->
                lastError = listErr
                AppLogger.log("GitHub release list API check failed ($ownerRepo: ${listErr.message})")
              }
              .getOrNull()
          if (listAttempt != null && !listAttempt.noReleasesPublished && (listAttempt.isDirectApk || !listAttempt.hasUpdate)) {
            return@runCatching listAttempt
          }

          // Bypass api.github.com IP rate-limits (HTTP 403/429) using GitHub Web / Atom feed
          val webAttempt =
            runCatching { fetchReleaseFromGitHubWeb(ownerRepo, currentVersion, cleanClient) }
              .onFailure { webErr ->
                AppLogger.log("GitHub web/Atom release fallback failed ($ownerRepo: ${webErr.message})")
                if (lastError == null) lastError = webErr
              }
              .getOrNull()
          if (webAttempt != null && !webAttempt.noReleasesPublished) {
            return@runCatching webAttempt
          }

          val candidate = listAttempt ?: latestAttempt ?: webAttempt
          if (candidate != null && !candidate.noReleasesPublished) {
            return@runCatching candidate
          }
          if (candidate?.noReleasesPublished == true && confirmedEmptyRepoPageUrl == null) {
            confirmedEmptyRepoPageUrl = "https://github.com/$ownerRepo/releases"
          }
        }

        if (confirmedEmptyRepoPageUrl != null) {
          return@runCatching AppUpdateInfo(
            latestVersion = normalizeVersionString(currentVersion),
            releaseName = "",
            releaseNotes = "",
            downloadUrl = confirmedEmptyRepoPageUrl,
            hasUpdate = false,
            isDirectApk = false,
            noReleasesPublished = true,
          )
        }

        lastError?.let { throw it }
          ?: AppUpdateInfo(
            latestVersion = normalizeVersionString(currentVersion),
            releaseName = "",
            releaseNotes = "",
            downloadUrl = GITHUB_RELEASES_PAGE_URL,
            hasUpdate = false,
            isDirectApk = false,
            noReleasesPublished = true,
          )
      }
    }

  private fun fetchReleaseObject(
    url: String,
    currentVersion: String,
    httpClient: OkHttpClient,
  ): AppUpdateInfo? {
    val request =
      Request.Builder()
        .url(url)
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")
        .header("User-Agent", "LiveTV/$currentVersion")
        .build()
    return httpClient.newCall(request).execute().use { response ->
      if (response.code == 404) return@use null
      if (!response.isSuccessful) error("HTTP ${response.code}")
      val body = response.body?.string().orEmpty()
      if (body.isBlank()) null else parseLatestReleaseJson(body, currentVersion)
    }
  }

  private fun fetchReleaseListFallback(
    listUrl: String,
    ownerRepo: String,
    currentVersion: String,
    httpClient: OkHttpClient,
  ): AppUpdateInfo? {
    val request =
      Request.Builder()
        .url(listUrl)
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")
        .header("User-Agent", "LiveTV/$currentVersion")
        .build()
    return httpClient.newCall(request).execute().use { response ->
      if (response.code == 404) return@use null
      if (!response.isSuccessful) error("HTTP ${response.code}")
      val body = response.body?.string().orEmpty()
      if (body.isBlank()) null else parseReleaseListJson(body, currentVersion, ownerRepo)
    }
  }

  private fun fetchReleaseFromGitHubWeb(
    ownerRepo: String,
    currentVersion: String,
    httpClient: OkHttpClient,
  ): AppUpdateInfo? {
    val atomUrl = "https://github.com/$ownerRepo/releases.atom"
    val latestWebUrl = "https://github.com/$ownerRepo/releases/latest"
    val releasesPageUrl = "https://github.com/$ownerRepo/releases"

    val atomParsed =
      runCatching {
        val atomReq =
          Request.Builder()
            .url(atomUrl)
            .header("Accept", "application/atom+xml,application/xml,text/xml;q=0.9,*/*;q=0.8")
            .header("User-Agent", "LiveTV/$currentVersion")
            .build()
        httpClient.newCall(atomReq).execute().use { resp ->
          if (!resp.isSuccessful) return@runCatching null
          val xml = resp.body?.string().orEmpty()
          if (xml.isBlank()) return@runCatching null
          parseReleasesAtomXml(xml, currentVersion, ownerRepo)
        }
      }.getOrNull()

    var baseInfo = atomParsed?.first
    var resolvedTag = atomParsed?.second.orEmpty()

    if (baseInfo == null) {
      val webRedirect =
        runCatching {
          val req =
            Request.Builder()
              .url(latestWebUrl)
              .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
              .header("User-Agent", "LiveTV/$currentVersion")
              .build()
          httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val finalUrl = resp.request.url.toString()
            if (!isAllowedRepoUrl(finalUrl)) return@runCatching null
            val tagMatch = Regex("/releases/tag/([^/?#]+)").find(finalUrl)
            if (tagMatch != null) {
              val rawTag = java.net.URLDecoder.decode(tagMatch.groupValues[1], "UTF-8").trim()
              val cleanVersion = normalizeVersionString(rawTag.ifEmpty { currentVersion })
              val html = resp.body?.string().orEmpty()
              val apkFromTagPage = extractApkUrlFromExpandedAssetsHtml(html)
              val hasUpd = isNewerVersion(rawTag, currentVersion)
              AppUpdateInfo(
                latestVersion = cleanVersion,
                releaseName = "v$cleanVersion",
                releaseNotes = "",
                downloadUrl = apkFromTagPage ?: finalUrl,
                hasUpdate = hasUpd,
                isDirectApk = !apkFromTagPage.isNullOrBlank(),
              ) to rawTag
            } else if (finalUrl.trimEnd('/').endsWith("/releases")) {
              AppUpdateInfo(
                latestVersion = normalizeVersionString(currentVersion),
                releaseName = "",
                releaseNotes = "",
                downloadUrl = releasesPageUrl,
                hasUpdate = false,
                isDirectApk = false,
                noReleasesPublished = true,
              ) to ""
            } else {
              null
            }
          }
        }.getOrNull()
      if (webRedirect != null) {
        baseInfo = webRedirect.first
        resolvedTag = webRedirect.second
      }
    }

    val info = baseInfo ?: return null
    if (info.noReleasesPublished || info.isDirectApk || resolvedTag.isBlank()) {
      return info
    }

    val expandedApkUrl =
      runCatching {
        val assetsReq =
          Request.Builder()
            .url(buildExpandedAssetsUrl(resolvedTag, ownerRepo))
            .header("Accept", "text/html,*/*;q=0.8")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("User-Agent", "LiveTV/$currentVersion")
            .build()
        httpClient.newCall(assetsReq).execute().use { resp ->
          if (!resp.isSuccessful) return@runCatching null
          extractApkUrlFromExpandedAssetsHtml(resp.body?.string().orEmpty())
        }
      }.getOrNull()

    val tagPageApkUrl =
      if (expandedApkUrl.isNullOrBlank() && info.downloadUrl.contains("/releases/tag/") && isAllowedRepoUrl(info.downloadUrl)) {
        runCatching {
          val tagReq =
            Request.Builder()
              .url(info.downloadUrl)
              .header("Accept", "text/html,*/*;q=0.8")
              .header("User-Agent", "LiveTV/$currentVersion")
              .build()
          httpClient.newCall(tagReq).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            extractApkUrlFromExpandedAssetsHtml(resp.body?.string().orEmpty())
          }
        }.getOrNull()
      } else {
        null
      }

    val directApk = expandedApkUrl ?: tagPageApkUrl
    return if (!directApk.isNullOrBlank()) {
      info.copy(downloadUrl = directApk, isDirectApk = true)
    } else {
      info
    }
  }

  internal fun parseReleasesAtomXml(
    xml: String,
    currentVersion: String,
    ownerRepo: String = GITHUB_OWNER_REPO,
  ): Pair<AppUpdateInfo, String>? {
    if (xml.isBlank() || !xml.contains("<feed", ignoreCase = true)) return null
    val entryMatch = Regex("""(?is)<entry\b[^>]*>([\s\S]*?)</entry>""").find(xml)
    if (entryMatch == null) {
      return AppUpdateInfo(
        latestVersion = normalizeVersionString(currentVersion),
        releaseName = "",
        releaseNotes = "",
        downloadUrl = "https://github.com/$ownerRepo/releases",
        hasUpdate = false,
        isDirectApk = false,
        noReleasesPublished = true,
      ) to ""
    }

    val entry = entryMatch.groupValues[1]
    val linkHref =
      Regex("""(?is)<link\b[^>]*href=["']([^"']+)["']""")
        .find(entry)
        ?.groupValues
        ?.getOrNull(1)
        ?.replace("&amp;", "&")
        ?.trim()
        .orEmpty()
    val rawTitle =
      Regex("""(?is)<title\b[^>]*>([\s\S]*?)</title>""")
        .find(entry)
        ?.groupValues
        ?.getOrNull(1)
        ?.let(::decodeXmlAndHtmlText)
        .orEmpty()
    val rawId =
      Regex("""(?is)<id\b[^>]*>([\s\S]*?)</id>""")
        .find(entry)
        ?.groupValues
        ?.getOrNull(1)
        ?.trim()
        .orEmpty()
    val rawContent =
      Regex("""(?is)<content\b[^>]*>([\s\S]*?)</content>""")
        .find(entry)
        ?.groupValues
        ?.getOrNull(1)
        ?.let(::decodeXmlAndHtmlText)
        .orEmpty()

    val tagFromLink = Regex("/releases/tag/([^/?#]+)").find(linkHref)?.groupValues?.getOrNull(1).orEmpty()
    val tagFromId = rawId.substringAfterLast('/').trim()
    val rawTag =
      when {
        tagFromLink.isNotBlank() -> java.net.URLDecoder.decode(tagFromLink, "UTF-8").trim()
        tagFromId.isNotBlank() -> tagFromId
        else -> rawTitle
      }
    if (rawTag.isBlank()) return null

    val cleanVersion = normalizeVersionString(rawTag.ifEmpty { currentVersion })
    val candidateUrl =
      when {
        linkHref.startsWith("http") -> linkHref
        linkHref.startsWith("/") -> "https://github.com$linkHref"
        else -> "https://github.com/$ownerRepo/releases/tag/$rawTag"
      }
    val releaseUrl =
      if (isAllowedRepoUrl(candidateUrl)) candidateUrl
      else "https://github.com/$ownerRepo/releases/tag/$rawTag"

    return AppUpdateInfo(
      latestVersion = cleanVersion,
      releaseName = rawTitle.ifBlank { "v$cleanVersion" },
      releaseNotes = rawContent,
      downloadUrl = releaseUrl,
      hasUpdate = isNewerVersion(latestTag = rawTag, currentVersion = currentVersion),
      isDirectApk = false,
    ) to rawTag
  }

  internal fun extractApkUrlFromExpandedAssetsHtml(html: String): String? {
    if (html.isBlank()) return null
    val matches =
      Regex("""(?is)<a\b[^>]*href=["']([^"']+\.apk(?:\?[^"']*)?)["']""")
        .findAll(html)
        .mapNotNull { m ->
          val rawHref = m.groupValues.getOrNull(1)?.replace("&amp;", "&")?.trim().orEmpty()
          if (rawHref.isBlank()) null
          else if (rawHref.startsWith("http", ignoreCase = true)) rawHref
          else "https://github.com/${rawHref.trimStart('/')}"
        }
    return matches.firstOrNull { isAllowedRepoUrl(it) }
  }

  private fun decodeXmlAndHtmlText(raw: String): String =
    raw
      .replace("&lt;", "<")
      .replace("&gt;", ">")
      .replace("&quot;", "\"")
      .replace("&#39;", "'")
      .replace("&apos;", "'")
      .replace("&amp;", "&")
      .replace(Regex("(?is)<br\\s*/?>|</p>|</li>"), "\n")
      .replace(Regex("<[^>]+>"), " ")
      .replace(Regex("[ \\t]+"), " ")
      .replace(Regex("\\n{3,}"), "\n\n")
      .trim()

  internal fun parseReleaseListJson(
    jsonArrayString: String,
    currentVersion: String,
    ownerRepo: String = GITHUB_OWNER_REPO,
  ): AppUpdateInfo? {
    val orgJsonCandidates =
      runCatching {
        val arr = JSONArray(jsonArrayString)
        val candidates = mutableListOf<AppUpdateInfo>()
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          if (obj.optBoolean("draft", false)) continue
          candidates.add(parseLatestReleaseJson(obj.toString(), currentVersion))
        }
        candidates
      }.getOrNull()

    val releasesUrl = "https://github.com/$ownerRepo/releases"
    if (orgJsonCandidates != null && orgJsonCandidates.isEmpty()) {
      return AppUpdateInfo(
        latestVersion = normalizeVersionString(currentVersion),
        releaseName = "",
        releaseNotes = "",
        downloadUrl = releasesUrl,
        hasUpdate = false,
        isDirectApk = false,
        noReleasesPublished = true,
      )
    }

    val candidates =
      if (!orgJsonCandidates.isNullOrEmpty()) {
        orgJsonCandidates
      } else {
        extractTopLevelJsonObjects(jsonArrayString)
          .filterNot { objJson ->
            Regex("\"draft\"\\s*:\\s*true", RegexOption.IGNORE_CASE).containsMatchIn(objJson)
          }
          .map { objJson -> parseLatestReleaseFallback(objJson, currentVersion) }
      }

    if (candidates.isEmpty() && jsonArrayString.trim().startsWith("[")) {
      return AppUpdateInfo(
        latestVersion = normalizeVersionString(currentVersion),
        releaseName = "",
        releaseNotes = "",
        downloadUrl = releasesUrl,
        hasUpdate = false,
        isDirectApk = false,
        noReleasesPublished = true,
      )
    }

    return candidates.firstOrNull { it.isDirectApk && it.hasUpdate }
      ?: candidates.firstOrNull { it.isDirectApk }
      ?: candidates.firstOrNull()
  }

  private fun extractTopLevelJsonObjects(jsonArrayString: String): List<String> {
    val trimmed = jsonArrayString.trim()
    val startIdx = trimmed.indexOf('[')
    if (startIdx < 0) return emptyList()
    val objects = mutableListOf<String>()
    var depth = 0
    var inString = false
    var escaped = false
    var objStart = -1
    for (i in (startIdx + 1) until trimmed.length) {
      val ch = trimmed[i]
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
              objects.add(trimmed.substring(objStart, i + 1))
              objStart = -1
            }
          }
        }
        ']' -> if (depth == 0) break
      }
    }
    return objects
  }

  suspend fun downloadApk(
    context: Context,
    info: AppUpdateInfo,
    httpClient: OkHttpClient,
    onProgress: (progressPercent: Int, downloadedMb: Float, totalMb: Float) -> Unit,
  ): Result<File> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (!info.isDirectApk && !info.downloadUrl.endsWith(".apk", ignoreCase = true)) {
          error("No direct .apk asset in latest release")
        }
        if (!isAllowedRepoUrl(info.downloadUrl)) {
          error("Untrusted update source URL (must belong to $GITHUB_OWNER_REPO)")
        }
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        updatesDir.listFiles()?.forEach { old ->
          if (old.isFile && old.name.endsWith(".apk", ignoreCase = true)) {
            runCatching { old.delete() }
          }
        }
        val safeVersion = info.latestVersion.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val targetFile = File(updatesDir, "LiveTV-v$safeVersion.apk")
        val tempFile = File(updatesDir, "LiveTV-v$safeVersion.apk.part")

        val request =
          Request.Builder()
            .url(info.downloadUrl)
            .header("User-Agent", "LiveTV/${info.latestVersion}")
            .build()

        val downloadClient = buildDirectGitHubClient(httpClient)
        downloadClient.newCall(request).execute().use { response ->
          if (!response.isSuccessful) {
            error("HTTP ${response.code}")
          }
          val body = response.body ?: error("Empty response body")
          val totalBytes = body.contentLength()
          var downloadedBytes = 0L
          var lastReportedPercent = -1

          body.byteStream().use { input ->
            FileOutputStream(tempFile).use { output ->
              val buffer = ByteArray(16 * 1024)
              while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                output.write(buffer, 0, read)
                downloadedBytes += read
                val pct =
                  if (totalBytes > 0L) {
                    ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                  } else {
                    -1
                  }
                if (pct != lastReportedPercent || pct == 100) {
                  lastReportedPercent = pct
                  onProgress(
                    pct.coerceAtLeast(0),
                    downloadedBytes / (1024f * 1024f),
                    if (totalBytes > 0L) totalBytes / (1024f * 1024f) else 0f,
                  )
                }
              }
              output.flush()
            }
          }
        }

        if (!tempFile.exists() || tempFile.length() < 100_000L) {
          runCatching { tempFile.delete() }
          error("Downloaded APK file is incomplete")
        }
        if (targetFile.exists()) {
          targetFile.delete()
        }
        if (!tempFile.renameTo(targetFile)) {
          tempFile.copyTo(targetFile, overwrite = true)
          tempFile.delete()
        }
        targetFile
      }
    }

  fun canRequestPackageInstalls(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(true)
    } else {
      true
    }
  }

  fun openUnknownSourcesSettings(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
    return runCatching {
      val intent =
        Intent(
          Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
          Uri.parse("package:${context.packageName}"),
        ).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(intent)
      true
    }.getOrDefault(false)
  }

  fun openUninstallApp(context: Context): Boolean =
    runCatching {
      val intent =
        Intent(
          Intent.ACTION_DELETE,
          Uri.parse("package:${context.packageName}"),
        ).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(intent)
      true
    }.getOrDefault(false)

  fun verifyApkCompatibility(
    context: Context,
    apkFile: File,
  ): ApkCompatibilityResult =
    runCatching {
      val pm = context.packageManager
      val flags =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
          @Suppress("DEPRECATION")
          PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        } else {
          @Suppress("DEPRECATION")
          PackageManager.GET_SIGNATURES
        }
      val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
        ?: return@runCatching ApkCompatibilityResult.Compatible
      val archivePkg = archiveInfo.packageName
      if (!archivePkg.isNullOrBlank() && archivePkg != context.packageName) {
        return@runCatching ApkCompatibilityResult.PackageMismatch(
          "Package ID mismatch ($archivePkg vs ${context.packageName})"
        )
      }
      val installedInfo = pm.getPackageInfo(context.packageName, flags)
      val installedHashes = extractCertSha256Set(installedInfo)
      val archiveHashes = extractCertSha256Set(archiveInfo)
      AppLogger.log(
        "APK cert check: installed=${installedHashes.map { it.take(12) }} archive=${archiveHashes.map { it.take(12) }}"
      )
      if (installedHashes.isNotEmpty() &&
        archiveHashes.isNotEmpty() &&
        (installedHashes intersect archiveHashes).isEmpty()
      ) {
        ApkCompatibilityResult.SignatureMismatch(
          "Signing certificate differs from currently installed app"
        )
      } else {
        ApkCompatibilityResult.Compatible
      }
    }.getOrDefault(ApkCompatibilityResult.Compatible)

  private fun extractCertSha256Set(info: PackageInfo): Set<String> {
    val hashes = mutableSetOf<String>()
    val digest = MessageDigest.getInstance("SHA-256")
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val si = info.signingInfo
      if (si != null) {
        val signers =
          if (si.hasMultipleSigners()) si.apkContentsSigners
          else si.signingCertificateHistory
        signers?.forEach { sig ->
          hashes.add(digest.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) })
        }
      }
    }
    @Suppress("DEPRECATION")
    info.signatures?.forEach { sig ->
      hashes.add(digest.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) })
    }
    return hashes
  }

  fun installApkViaPackageInstaller(
    context: Context,
    apkFile: File,
  ): Result<Unit> =
    runCatching {
      require(apkFile.exists() && apkFile.length() > 0L) { "APK file missing" }
      when (val compat = verifyApkCompatibility(context, apkFile)) {
        is ApkCompatibilityResult.SignatureMismatch -> {
          emitInstallOutcome(InstallOutcome.Failure(compat.message, isSignatureMismatch = true))
          error(compat.message)
        }
        is ApkCompatibilityResult.PackageMismatch -> {
          emitInstallOutcome(InstallOutcome.Failure(compat.message, isSignatureMismatch = false))
          error(compat.message)
        }
        ApkCompatibilityResult.Compatible -> Unit
      }

      val installer = context.packageManager.packageInstaller
      val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
      }
      val sessionId = installer.createSession(params)
      installer.openSession(sessionId).use { session ->
        session.openWrite("livetv_update.apk", 0L, apkFile.length()).use { out ->
          FileInputStream(apkFile).use { input ->
            input.copyTo(out)
          }
          session.fsync(out)
        }
        val callbackIntent = Intent(context, UpdateInstallStatusReceiver::class.java)
        val pendingFlags =
          PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val statusPendingIntent =
          PendingIntent.getBroadcast(
            context,
            sessionId,
            callbackIntent,
            pendingFlags,
          )
        session.commit(statusPendingIntent.intentSender)
      }
    }.recoverCatching { err ->
      if (verifyApkCompatibility(context, apkFile) is ApkCompatibilityResult.SignatureMismatch) {
        throw err
      }
      AppLogger.log("PackageInstaller session fallback to FileProvider VIEW: ${err.message}")
      launchApkInstaller(context, apkFile).getOrThrow()
    }

  fun launchApkInstaller(
    context: Context,
    apkFile: File,
  ): Result<Unit> =
    runCatching {
      require(apkFile.exists() && apkFile.length() > 0L) { "APK file missing" }
      val contentUri =
        FileProvider.getUriForFile(
          context,
          "${context.packageName}.fileprovider",
          apkFile,
        )
      val installIntent =
        Intent(Intent.ACTION_VIEW).apply {
          setDataAndType(contentUri, "application/vnd.android.package-archive")
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(installIntent)
    }

  internal fun parseLatestReleaseJson(
    jsonString: String,
    currentVersion: String,
  ): AppUpdateInfo {
    val parsedFromOrgJson =
      runCatching {
        val obj = JSONObject(jsonString)
        val rawTag = obj.optString("tag_name", "").trim()
        val cleanVersion = normalizeVersionString(rawTag.ifEmpty { currentVersion })
        val releaseName = obj.optString("name", "").trim().ifEmpty { "v$cleanVersion" }
        val releaseNotes = obj.optString("body", "").trim()
        val rawHtmlUrl = obj.optString("html_url", "").trim()
        val htmlUrl = if (isAllowedRepoUrl(rawHtmlUrl)) rawHtmlUrl else GITHUB_RELEASES_PAGE_URL

        var apkDownloadUrl = ""
        val assets = obj.optJSONArray("assets")
        if (assets != null) {
          for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val browserUrl = asset.optString("browser_download_url", "").trim()
            if (browserUrl.endsWith(".apk", ignoreCase = true) && isAllowedRepoUrl(browserUrl)) {
              apkDownloadUrl = browserUrl
              break
            }
          }
        }

        val targetUrl = apkDownloadUrl.ifEmpty { htmlUrl }
        AppUpdateInfo(
          latestVersion = cleanVersion,
          releaseName = releaseName,
          releaseNotes = releaseNotes,
          downloadUrl = targetUrl,
          hasUpdate = isNewerVersion(latestTag = rawTag, currentVersion = currentVersion),
          isDirectApk = apkDownloadUrl.isNotEmpty(),
        )
      }.getOrNull()

    return parsedFromOrgJson ?: parseLatestReleaseFallback(jsonString, currentVersion)
  }

  private fun parseLatestReleaseFallback(
    jsonString: String,
    currentVersion: String,
  ): AppUpdateInfo {
    val rawTag = extractJsonStringField(jsonString, "tag_name").orEmpty().trim()
    val cleanVersion = normalizeVersionString(rawTag.ifEmpty { currentVersion })
    val releaseName =
      extractJsonStringField(jsonString, "name")?.trim()?.ifEmpty { "v$cleanVersion" }
        ?: "v$cleanVersion"
    val releaseNotes = extractJsonStringField(jsonString, "body").orEmpty().trim()
    val rawHtmlUrl = extractJsonStringField(jsonString, "html_url")?.trim().orEmpty()
    val htmlUrl = if (isAllowedRepoUrl(rawHtmlUrl)) rawHtmlUrl else GITHUB_RELEASES_PAGE_URL

    val rawApkUrl =
      Regex("\"browser_download_url\"\\s*:\\s*\"([^\"]+\\.apk)\"", RegexOption.IGNORE_CASE)
        .findAll(jsonString)
        .mapNotNull { it.groupValues.getOrNull(1)?.replace("\\/", "/")?.trim() }
        .firstOrNull { isAllowedRepoUrl(it) }
        .orEmpty()

    return AppUpdateInfo(
      latestVersion = cleanVersion,
      releaseName = releaseName,
      releaseNotes = releaseNotes,
      downloadUrl = rawApkUrl.ifEmpty { htmlUrl },
      hasUpdate = isNewerVersion(latestTag = rawTag, currentVersion = currentVersion),
      isDirectApk = rawApkUrl.isNotEmpty(),
    )
  }

  private fun extractJsonStringField(jsonString: String, fieldName: String): String? {
    val pattern =
      Regex("\"${Regex.escape(fieldName)}\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
    val rawValue = pattern.find(jsonString)?.groupValues?.getOrNull(1) ?: return null
    return rawValue
      .replace("\\/", "/")
      .replace("\\\"", "\"")
      .replace("\\n", "\n")
      .replace("\\r", "\r")
      .replace("\\t", "\t")
      .replace("\\\\", "\\")
  }

  fun normalizeVersionString(raw: String): String =
    raw.trim().removePrefix("v").removePrefix("V").trim()

  fun isNewerVersion(latestTag: String, currentVersion: String): Boolean {
    val latestParts = parseNumericVersionParts(latestTag)
    val currentParts = parseNumericVersionParts(currentVersion)
    if (latestParts.isEmpty() || currentParts.isEmpty()) return false
    val maxLen = maxOf(latestParts.size, currentParts.size)
    for (i in 0 until maxLen) {
      val l = latestParts.getOrElse(i) { 0 }
      val c = currentParts.getOrElse(i) { 0 }
      if (l != c) return l > c
    }
    return false
  }

  private fun parseNumericVersionParts(raw: String): List<Int> {
    val clean = normalizeVersionString(raw)
      .substringBefore("-")
      .substringBefore("+")
      .trim()
    if (clean.isEmpty()) return emptyList()
    return clean.split(".").mapNotNull { segment ->
      segment.trim().toIntOrNull()
    }
  }
}
