package com.example.ui.components

import android.annotation.SuppressLint
import android.net.http.SslError
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.config.AppConstants
import com.example.data.CatchupRepository
import com.example.i18n.LocalAppStrings
import com.example.ui.theme.BroadcastAmber
import com.example.ui.theme.BroadcastBackground
import com.example.ui.theme.BroadcastBorder
import com.example.ui.theme.BroadcastCrimson
import com.example.ui.theme.BroadcastEmerald
import com.example.ui.theme.BroadcastSurface
import com.example.ui.theme.BroadcastSurfaceElevated
import com.example.ui.theme.BroadcastTextSecondary
import org.json.JSONObject

private const val AJ360_LOGIN_URL = "https://www.aljazeera360.com/login"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AlJazeera360WebViewDialog(
  visible: Boolean,
  onSessionCaptured: (email: String, accessToken: String, cookies: String) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!visible) return

  val strings = LocalAppStrings.current
  var loadProgress by remember { mutableIntStateOf(0) }
  var currentUrl by remember { mutableStateOf(AJ360_LOGIN_URL) }
  var webViewError by remember { mutableStateOf<String?>(null) }
  var statusWarning by remember { mutableStateOf<String?>(null) }
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var sessionSubmitted by remember { mutableStateOf(false) }

  fun injectAuthInterceptor(webView: WebView?) {
    if (webView == null) return
    val hookJs =
      """
      (function() {
        try {
          if (window.__liveTvHooked) return;
          window.__liveTvHooked = true;
          window.__liveTvAjToken = window.__liveTvAjToken || '';
          window.__liveTvAjEmail = window.__liveTvAjEmail || '';
          function scanObj(obj) {
            if (!obj || typeof obj !== 'object') return;
            var t = obj.authorisationToken || obj.authorizationToken || obj.accessToken || obj.access_token || obj.token || obj.jwt || '';
            if (typeof t === 'string' && t.length > 16) window.__liveTvAjToken = t;
            var u = obj.email || (obj.user && obj.user.email) || '';
            if (typeof u === 'string' && u.indexOf('@') > 0) window.__liveTvAjEmail = u;
            if (obj.data && typeof obj.data === 'object') scanObj(obj.data);
          }
          if (window.fetch) {
            var origFetch = window.fetch;
            window.fetch = function() {
              var opts = arguments[1];
              if (opts && opts.headers) {
                var auth = opts.headers.Authorization || opts.headers.authorization || '';
                if (typeof auth === 'string' && auth.length > 16) {
                  window.__liveTvAjToken = auth.replace(/^Bearer\s+/i, '');
                }
              }
              return origFetch.apply(this, arguments).then(function(resp) {
                try {
                  resp.clone().json().then(scanObj).catch(function(){});
                } catch (e) {}
                return resp;
              });
            };
          }
          if (window.XMLHttpRequest) {
            var origSend = XMLHttpRequest.prototype.send;
            var origSetHeader = XMLHttpRequest.prototype.setRequestHeader;
            XMLHttpRequest.prototype.setRequestHeader = function(k, v) {
              if (String(k).toLowerCase() === 'authorization' && typeof v === 'string' && v.length > 16) {
                window.__liveTvAjToken = v.replace(/^Bearer\s+/i, '');
              }
              return origSetHeader.apply(this, arguments);
            };
            XMLHttpRequest.prototype.send = function() {
              this.addEventListener('load', function() {
                try {
                  if (this.responseText && this.responseText.indexOf('{') === 0) {
                    scanObj(JSON.parse(this.responseText));
                  }
                } catch (e) {}
              });
              return origSend.apply(this, arguments);
            };
          }
        } catch (e) {}
      })();
      """.trimIndent()
    webView.evaluateJavascript(hookJs, null)
  }

  fun extractAndSubmitSession(
    webView: WebView?,
    autoOnly: Boolean,
  ) {
    if (webView == null || (autoOnly && sessionSubmitted)) return
    val cookieManager = CookieManager.getInstance()
    cookieManager.flush()
    val rawCookies =
      listOfNotNull(
        cookieManager.getCookie("https://www.aljazeera360.com"),
        cookieManager.getCookie("https://aljazeera360.com"),
        cookieManager.getCookie("https://id.aljazeera.net"),
        cookieManager.getCookie(currentUrl),
      ).filter { it.isNotBlank() }.distinct().joinToString("; ")

    val js =
      """
      (function() {
        try {
          var token = window.__liveTvAjToken ||
            localStorage.getItem('dice:authToken') ||
            localStorage.getItem('authToken') ||
            localStorage.getItem('authorisationToken') ||
            localStorage.getItem('accessToken') ||
            localStorage.getItem('token') ||
            sessionStorage.getItem('dice:authToken') ||
            sessionStorage.getItem('authorisationToken') ||
            sessionStorage.getItem('accessToken') || '';
          var email = window.__liveTvAjEmail || '';
          function checkStorage(store) {
            if (!store) return;
            for (var i = 0; i < store.length; i++) {
              var k = store.key(i);
              var v = store.getItem(k) || '';
              if (!token && (/token|auth|jwt|session|dice|vesper/i.test(k) || /^eyJ[A-Za-z0-9_-]{10,}\./.test(v))) {
                if (/^eyJ[A-Za-z0-9_-]{10,}\./.test(v)) {
                  token = v;
                } else if (v.indexOf('{') === 0) {
                  try {
                    var o = JSON.parse(v);
                    var cand = o.authorisationToken || o.authorizationToken || o.accessToken || o.access_token || o.token || '';
                    if (typeof cand === 'string' && cand.length > 16) token = cand;
                    var u = o.email || (o.user && o.user.email) || '';
                    if (!email && typeof u === 'string' && u.indexOf('@') > 0) email = u;
                  } catch (e) {}
                }
              }
              if (!email && v.indexOf('@') > 0 && v.indexOf('{') === 0) {
                try {
                  var uo = JSON.parse(v);
                  var ue = uo.email || (uo.user && uo.user.email) || '';
                  if (typeof ue === 'string' && ue.indexOf('@') > 0) email = ue;
                } catch (e) {}
              }
            }
          }
          checkStorage(localStorage);
          checkStorage(sessionStorage);
          return JSON.stringify({ token: token, email: email });
        } catch (err) {
          return JSON.stringify({ token: '', email: '' });
        }
      })();
      """.trimIndent()

    webView.evaluateJavascript(js) { rawJson ->
      val parsed =
        runCatching {
          val unquoted =
            if (rawJson != null && rawJson.startsWith("\"") && rawJson.endsWith("\"")) {
              JSONObject("{\"v\":$rawJson}").optString("v", "")
            } else {
              rawJson.orEmpty()
            }
          JSONObject(unquoted)
        }.getOrNull()

      val token =
        parsed?.optString("token", "")?.trim()
          ?.takeUnless { it.equals("null", ignoreCase = true) || it.equals("undefined", ignoreCase = true) }
          .orEmpty()
      val email = parsed?.optString("email", "")?.trim().orEmpty()
      val hasAuthCookies = CatchupRepository.hasAuthenticatedCookie(rawCookies)

      if (token.isNotBlank() || hasAuthCookies) {
        statusWarning = null
        sessionSubmitted = true
        onSessionCaptured(email, token, rawCookies)
      } else if (!autoOnly) {
        statusWarning = strings.aj360WebViewNotSignedIn
      }
    }
  }

  BackHandler(enabled = visible) {
    val wv = webViewRef
    if (wv != null && wv.canGoBack()) {
      wv.goBack()
    } else {
      onDismiss()
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      runCatching {
        webViewRef?.stopLoading()
        webViewRef?.destroy()
      }
      webViewRef = null
    }
  }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(BroadcastBackground.copy(alpha = 0.96f))
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(14.dp)
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          onClick = {},
        )
        .testTag("aj360_webview_dialog"),
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .clip(RoundedCornerShape(18.dp))
          .background(BroadcastSurface)
          .border(1.5.dp, BroadcastBorder, RoundedCornerShape(18.dp)),
    ) {
      // Top Controls Bar
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .background(BroadcastSurfaceElevated)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = strings.aj360WebViewDialogTitle,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = webViewError ?: statusWarning ?: strings.aj360WebViewDialogHint,
            style = MaterialTheme.typography.labelSmall,
            color = if (webViewError != null || statusWarning != null) BroadcastAmber else BroadcastTextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Surface(
          onClick = {
            webViewError = null
            statusWarning = null
            val target = currentUrl.ifBlank { AJ360_LOGIN_URL }
            webViewRef?.loadUrl(target)
          },
          shape = RoundedCornerShape(10.dp),
          color = BroadcastSurface,
          border = BorderStroke(1.dp, BroadcastBorder),
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .testTag("aj360_webview_refresh_btn"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Refresh,
              contentDescription = strings.catchupRefreshButton,
              tint = Color.White,
              modifier = Modifier.size(18.dp),
            )
          }
        }

        Surface(
          onClick = { extractAndSubmitSession(webViewRef, autoOnly = false) },
          shape = RoundedCornerShape(10.dp),
          color = BroadcastEmerald,
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .testTag("aj360_webview_save_session_btn"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.CheckCircle,
              contentDescription = null,
              tint = Color.Black,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = strings.actionSave,
              style = MaterialTheme.typography.labelLarge,
              color = Color.Black,
              fontWeight = FontWeight.Bold,
            )
          }
        }

        Surface(
          onClick = onDismiss,
          shape = RoundedCornerShape(10.dp),
          color = BroadcastSurface,
          border = BorderStroke(1.dp, BroadcastBorder),
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .testTag("aj360_webview_close_btn"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = strings.actionClose,
              tint = Color.White,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = strings.actionClose,
              style = MaterialTheme.typography.labelMedium,
              color = Color.White,
            )
          }
        }
      }

      if (loadProgress in 1..99) {
        LinearProgressIndicator(
          progress = { loadProgress / 100f },
          color = BroadcastAmber,
          trackColor = BroadcastSurfaceElevated,
          modifier = Modifier.fillMaxWidth(),
        )
      }

      if (webViewError != null) {
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .background(BroadcastCrimson.copy(alpha = 0.2f))
              .padding(horizontal = 14.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = webViewError.orEmpty(),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            maxLines = 2,
          )
        }
      }

      AndroidView(
        factory = { ctx ->
          WebView(ctx).apply {
            val currentWebView = this
            layoutParams =
              ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
              )
            isFocusable = true
            isFocusableInTouchMode = true
            requestFocus()
            CookieManager.getInstance().apply {
              setAcceptCookie(true)
              setAcceptThirdPartyCookies(currentWebView, true)
            }
            settings.apply {
              javaScriptEnabled = true
              domStorageEnabled = true
              databaseEnabled = true
              loadWithOverviewMode = true
              useWideViewPort = true
              javaScriptCanOpenWindowsAutomatically = true
              setSupportMultipleWindows(false)
              mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
              val systemUa =
                runCatching { WebSettings.getDefaultUserAgent(ctx) }.getOrDefault("")
              val cleanUa =
                systemUa
                  .replace(Regex(""";\s*wv\b""", RegexOption.IGNORE_CASE), "")
                  .trim()
                  .ifBlank { AppConstants.STREAM_USER_AGENT }
              userAgentString = cleanUa
            }
            webChromeClient =
              object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                  loadProgress = newProgress
                }
              }
            webViewClient =
              object : WebViewClient() {
                override fun onPageStarted(
                  view: WebView?,
                  url: String?,
                  favicon: android.graphics.Bitmap?,
                ) {
                  webViewError = null
                  if (!url.isNullOrBlank()) currentUrl = url
                  injectAuthInterceptor(view)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                  if (!url.isNullOrBlank()) currentUrl = url
                  injectAuthInterceptor(view)
                  extractAndSubmitSession(view, autoOnly = true)
                }

                override fun onReceivedError(
                  view: WebView?,
                  request: WebResourceRequest?,
                  error: WebResourceError?,
                ) {
                  if (request?.isForMainFrame == true) {
                    webViewError = "WebView error (${error?.errorCode}): ${error?.description}"
                  }
                }

                override fun onReceivedSslError(
                  view: WebView?,
                  handler: SslErrorHandler?,
                  error: SslError?,
                ) {
                  webViewError = "SSL certificate error on Al Jazeera 360"
                  handler?.cancel()
                }
              }
            webViewRef = this
            loadUrl(AJ360_LOGIN_URL)
          }
        },
        modifier = Modifier.fillMaxSize().weight(1f),
      )
    }
  }
}
