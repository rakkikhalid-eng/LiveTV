package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.data.LogoCacheManager
import com.example.i18n.LocalAppStrings
import com.example.ui.theme.BroadcastBorder
import com.example.ui.theme.BroadcastSurfaceElevated

@Composable
fun ChannelLogoBadge(
  logoUrl: String,
  channelName: String,
  size: Dp = 48.dp,
  isCircular: Boolean = false,
  isHighlighted: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val strings = LocalAppStrings.current
  val context = LocalContext.current
  val density = LocalDensity.current
  val sizePx = remember(size, density) { with(density) { size.roundToPx().coerceAtLeast(48) } }
  val shape = if (isCircular) CircleShape else RoundedCornerShape(14.dp)
  val borderColor = if (isHighlighted) Color.White else BroadcastBorder
  val cacheEnabled by LogoCacheManager.enabledFlow.collectAsStateWithLifecycle()
  val cacheRevision by LogoCacheManager.cacheRevision.collectAsStateWithLifecycle()
  val resolvedModel =
    remember(logoUrl, cacheEnabled, cacheRevision, context) {
      LogoCacheManager.resolveModel(context, logoUrl)
    }
  var loadFailed by remember(resolvedModel) { mutableStateOf(false) }

  val imageRequest =
    remember(resolvedModel, context, sizePx) {
      ImageRequest.Builder(context)
        .data(resolvedModel)
        .size(sizePx)
        .precision(Precision.INEXACT)
        .crossfade(false)
        .build()
    }

  Box(
    modifier =
      modifier
        .size(size)
        .clip(shape)
        .background(Color.White)
        .border(if (isHighlighted) 2.dp else 1.dp, borderColor, shape)
        .padding(4.dp),
    contentAlignment = Alignment.Center,
  ) {
    if (logoUrl.isNotBlank() && !loadFailed) {
      AsyncImage(
        model = imageRequest,
        contentDescription = "${strings.appName} - $channelName",
        contentScale = ContentScale.Fit,
        onError = { loadFailed = true },
        modifier = Modifier.fillMaxSize().clip(shape),
      )
    } else {
      val shortLabel = channelName.trim().take(2).uppercase()
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(8.dp))
            .background(BroadcastSurfaceElevated),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = shortLabel.ifEmpty { "TV" },
          style = MaterialTheme.typography.labelMedium,
          color = Color.White,
          fontWeight = FontWeight.Bold,
          textAlign = TextAlign.Center,
        )
      }
    }
  }
}
