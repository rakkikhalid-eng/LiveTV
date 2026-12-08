package com.example.ui.components

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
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
import com.example.i18n.LocalAppStrings
import com.example.ui.theme.BroadcastAmber
import com.example.ui.theme.BroadcastBackground
import com.example.ui.theme.BroadcastBorder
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
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var sessionSubmitted by remember { mutableStateOf(false) }

  fun extractAndSubmitSession(
    webView: WebView?,
    autoOnly: Boolean,
  ) {
    if (webView == null || (autoOnly && sessionSubmitted)) return
    val cookieManager = CookieManager.getInstance()
    val rawCookies =
      listOfNotNull(
        cookieManager.getCookie("https://www.aljazeera360.com"),
        cookieManager.getCookie("https://aljazeera360.com"),
        cookieManager.getCookie(currentUrl),
      ).filter { it.isNotBlank() }.distinct().joinToString("; ")

    val js =
      """
      (function() {
        try {
          var token = localStorage.getItem('dice:authToken') ||
            localStorage.getItem('authToken') ||
            localStorage.getItem('authorisationToken') ||
            localStorage.getItem('accessToken') ||
            localStorage.getItem('token') || '';
          var userRaw = localStorage.getItem('dice:user') || localStorage.getItem('user') || '';
          var email = '';
          if (userRaw) {
            try {
              var u = JSON.parse(userRaw);
              email = u.email || u.username || u.name || '';
            } catch (e) {}
          }
          if (!email) {
            var emailEl = document.querySelector('input[type="email"]');
            if (emailEl && emailEl.value) email = emailEl.value;
          }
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

      val hasAuthCookies =
        rawCookies.contains("session", ignoreCase = true) ||
          rawCookies.contains("token", ignoreCase = true) ||
          rawCookies.contains("auth", ignoreCase = true)

      if (token.isNotBlank() || (!autoOnly && (hasAuthCookies || rawCookies.isNotBlank()))) {
        sessionSubmitted = true
        onSessionCaptured(email, token, rawCookies)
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
        horizontalArrangement = Arrangement.spacedBy(10.dp),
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
            text = strings.aj360WebViewDialogHint,
            style = MaterialTheme.typography.labelSmall,
            color = BroadcastTextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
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

      AndroidView(
        factory = { ctx ->
          WebView(ctx).apply {
            val currentWebView = this
            layoutParams =
              ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
              )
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
              mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            }
            webChromeClient =
              object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                  loadProgress = newProgress
                }
              }
            webViewClient =
              object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                  if (!url.isNullOrBlank()) currentUrl = url
                  extractAndSubmitSession(view, autoOnly = true)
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
