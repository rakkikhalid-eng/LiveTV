package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalAppStrings
import com.example.model.DailyRecordingRule
import com.example.model.EpgTimeZoneMode
import com.example.model.RecordingRetentionPolicy
import com.example.network.ChannelSourceOverride
import com.example.network.FranceTntSourcePriority
import com.example.player.FranceTntStreamResolver
import com.example.ui.theme.BroadcastAmber
import com.example.ui.theme.BroadcastBorder
import com.example.ui.theme.BroadcastCardFocused
import com.example.ui.theme.BroadcastCrimson
import com.example.ui.theme.BroadcastEmerald
import com.example.ui.theme.BroadcastOrange
import com.example.ui.theme.BroadcastSurface
import com.example.ui.theme.BroadcastSurfaceElevated
import com.example.ui.theme.BroadcastTextPrimary
import com.example.ui.theme.BroadcastTextSecondary
import com.example.util.AppUpdateInfo
import com.example.util.AppUpdateState

@Composable
internal fun FranceTntSourceSettingsBlock(
  selectedPriority: FranceTntSourcePriority,
  rememberWorkingLinks: Boolean,
  channelOverrides: Map<String, ChannelSourceOverride>,
  onUpdateFranceSourcePreferences: (FranceTntSourcePriority, Boolean) -> Unit,
  onSetChannelSourceOverride: (String, ChannelSourceOverride) -> Unit,
  onClearRememberedFranceLinks: () -> Unit,
  tagPrefix: String,
) {
  val strings = LocalAppStrings.current
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
      text = strings.franceSourceTitle,
      style = MaterialTheme.typography.titleMedium,
      color = BroadcastTextPrimary,
      fontWeight = FontWeight.Bold,
    )
    Text(
      text = strings.franceSourceDesc,
      style = MaterialTheme.typography.labelSmall,
      color = BroadcastTextSecondary,
    )

    val options =
      listOf(
        Triple(FranceTntSourcePriority.AUTO, strings.franceSourceAutoTitle, strings.franceSourceAutoDesc),
        Triple(FranceTntSourcePriority.VAVOO_FIRST, strings.franceSourceVavooTitle, strings.franceSourceVavooDesc),
        Triple(FranceTntSourcePriority.REDGE_FIRST, strings.franceSourceRedgeTitle, strings.franceSourceRedgeDesc),
        Triple(FranceTntSourcePriority.PARATV_FIRST, strings.franceSourceParaTvTitle, strings.franceSourceParaTvDesc),
        Triple(FranceTntSourcePriority.OFFICIAL_FIRST, strings.franceSourceOfficialTitle, strings.franceSourceOfficialDesc),
        Triple(FranceTntSourcePriority.OTHER_FIRST, strings.franceSourceOtherTitle, strings.franceSourceOtherDesc),
      )

    options.forEach { (priority, title, desc) ->
      val isSelected = selectedPriority == priority
      SettingsOptionRow(
        title = title,
        subtitle = desc,
        selected = isSelected,
        onClick = {
          val nextPriority = if (isSelected) FranceTntSourcePriority.NONE else priority
          onUpdateFranceSourcePreferences(nextPriority, rememberWorkingLinks)
        },
        testTag = "${tagPrefix}france_source_${priority.key}",
      )
    }

    if (selectedPriority == FranceTntSourcePriority.NONE) {
      Text(
        text = strings.franceSourceUncheckedHint,
        style = MaterialTheme.typography.labelSmall,
        color = BroadcastEmerald,
        modifier =
          Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(BroadcastEmerald.copy(alpha = 0.12f))
            .border(1.dp, BroadcastEmerald.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
      )
    }

    SettingsOptionRow(
      title = strings.rememberFranceLinksTitle,
      subtitle = strings.rememberFranceLinksDesc,
      selected = rememberWorkingLinks,
      onClick = { onUpdateFranceSourcePreferences(selectedPriority, !rememberWorkingLinks) },
      testTag = "${tagPrefix}remember_france_links_toggle",
    )

    SettingsTvActionButton(
      label = strings.clearRememberedFranceLinksButton,
      onClick = onClearRememberedFranceLinks,
      iconPainter = painterResource(R.drawable.ic_restart_alt),
      tone = SettingsButtonTone.SECONDARY,
      modifier = Modifier.testTag("${tagPrefix}clear_remembered_france_links_button"),
    )

    Spacer(modifier = Modifier.height(6.dp))

    Text(
      text = strings.franceChannelOverrideTitle,
      style = MaterialTheme.typography.titleMedium,
      color = BroadcastTextPrimary,
      fontWeight = FontWeight.Bold,
    )
    Text(
      text = strings.franceChannelOverrideDesc,
      style = MaterialTheme.typography.labelSmall,
      color = BroadcastTextSecondary,
    )

    ChannelGroupOverrideSection(
      groupId = "francetv",
      groupTitle = strings.franceTvGroupLabel,
      channelKeys = FranceTntStreamResolver.FRANCE_TV_GROUP_KEYS,
      channelOverrides = channelOverrides,
      onSetChannelSourceOverride = onSetChannelSourceOverride,
      tagPrefix = tagPrefix,
      defaultExpanded = true,
    )

    ChannelGroupOverrideSection(
      groupId = "tf1",
      groupTitle = strings.tf1GroupLabel,
      channelKeys = FranceTntStreamResolver.TF1_GROUP_KEYS,
      channelOverrides = channelOverrides,
      onSetChannelSourceOverride = onSetChannelSourceOverride,
      tagPrefix = tagPrefix,
      defaultExpanded = true,
    )

    ChannelGroupOverrideSection(
      groupId = "m6",
      groupTitle = strings.m6GroupLabel,
      channelKeys = FranceTntStreamResolver.M6_GROUP_KEYS,
      channelOverrides = channelOverrides,
      onSetChannelSourceOverride = onSetChannelSourceOverride,
      tagPrefix = tagPrefix,
      defaultExpanded = true,
    )

    ChannelGroupOverrideSection(
      groupId = "canalplus",
      groupTitle = strings.canalPlusGroupLabel,
      channelKeys = FranceTntStreamResolver.CANALPLUS_CINEMA_GROUP_KEYS,
      channelOverrides = channelOverrides,
      onSetChannelSourceOverride = onSetChannelSourceOverride,
      tagPrefix = tagPrefix,
      defaultExpanded = false,
    )

    ChannelGroupOverrideSection(
      groupId = "news",
      groupTitle = strings.franceNewsGroupLabel,
      channelKeys = FranceTntStreamResolver.NEWS_INFO_GROUP_KEYS,
      channelOverrides = channelOverrides,
      onSetChannelSourceOverride = onSetChannelSourceOverride,
      tagPrefix = tagPrefix,
      defaultExpanded = false,
    )

    ChannelGroupOverrideSection(
      groupId = "culture_sports",
      groupTitle = strings.franceCultureSportsGroupLabel,
      channelKeys = FranceTntStreamResolver.CULTURE_SPORTS_GROUP_KEYS,
      channelOverrides = channelOverrides,
      onSetChannelSourceOverride = onSetChannelSourceOverride,
      tagPrefix = tagPrefix,
      defaultExpanded = false,
    )
  }
}

@Composable
private fun ChannelGroupOverrideSection(
  groupId: String,
  groupTitle: String,
  channelKeys: List<String>,
  channelOverrides: Map<String, ChannelSourceOverride>,
  onSetChannelSourceOverride: (String, ChannelSourceOverride) -> Unit,
  tagPrefix: String,
  defaultExpanded: Boolean,
) {
  val strings = LocalAppStrings.current
  var expanded by remember(groupId) { mutableStateOf(defaultExpanded) }
  var headerFocused by remember { mutableStateOf(false) }
  val activeOverrideCount =
    channelKeys.count { (channelOverrides[it] ?: ChannelSourceOverride.OFF) != ChannelSourceOverride.OFF }

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .background(BroadcastSurfaceElevated.copy(alpha = 0.55f))
        .border(1.dp, BroadcastBorder, RoundedCornerShape(12.dp))
        .padding(10.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Surface(
      onClick = { expanded = !expanded },
      shape = RoundedCornerShape(8.dp),
      color = if (headerFocused) BroadcastCardFocused else Color.Transparent,
      border = if (headerFocused) BorderStroke(1.dp, BroadcastOrange) else null,
      modifier =
        Modifier
          .fillMaxWidth()
          .minimumInteractiveComponentSize()
          .onFocusChanged { headerFocused = it.isFocused }
          .testTag("${tagPrefix}france_group_toggle_$groupId"),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = groupTitle,
          style = MaterialTheme.typography.labelLarge,
          color = BroadcastOrange,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.weight(1f),
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (activeOverrideCount > 0) {
            Text(
              text = "$activeOverrideCount/${channelKeys.size}",
              style = MaterialTheme.typography.labelSmall,
              color = BroadcastEmerald,
              fontWeight = FontWeight.Bold,
            )
          }
          Text(
            text = if (expanded) "▲" else "▼",
            style = MaterialTheme.typography.labelSmall,
            color = BroadcastTextSecondary,
          )
        }
      }
    }

    if (expanded) {
      channelKeys.forEach { chKey ->
        val currentMode = channelOverrides[chKey] ?: ChannelSourceOverride.OFF
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
          Text(
            text = franceChannelDisplayLabel(chKey),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
          )
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            ChannelSourceOverride.entries.forEach { mode ->
              val selected = currentMode == mode
              val modeLabel =
                when (mode) {
                  ChannelSourceOverride.OFF -> strings.channelSourceOff
                  ChannelSourceOverride.AUTO -> strings.channelSourceAuto
                  ChannelSourceOverride.PARATV -> strings.channelSourceParaTv
                  ChannelSourceOverride.REDGE -> strings.channelSourceRedge
                  ChannelSourceOverride.OFFICIAL -> strings.channelSourceOfficial
                  ChannelSourceOverride.VAVOO -> strings.channelSourceVavoo
                }
              var chipFocused by remember { mutableStateOf(false) }
              Surface(
                onClick = { onSetChannelSourceOverride(chKey, mode) },
                shape = RoundedCornerShape(10.dp),
                color =
                  when {
                    chipFocused -> Color(0xFF283246)
                    selected -> Color(0xFF1B2B26)
                    else -> BroadcastSurface
                  },
                border =
                  BorderStroke(
                    width = if (chipFocused || selected) 1.5.dp else 1.dp,
                    color =
                      when {
                        chipFocused -> Color.White
                        selected -> BroadcastEmerald
                        else -> BroadcastBorder
                      },
                  ),
                modifier =
                  Modifier
                    .minimumInteractiveComponentSize()
                    .onFocusChanged { chipFocused = it.isFocused }
                    .testTag("${tagPrefix}channel_override_${chKey}_${mode.key}"),
              ) {
                Text(
                  text = modeLabel,
                  style = MaterialTheme.typography.labelSmall,
                  color = if (chipFocused || selected) Color.White else BroadcastTextSecondary,
                  fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}

private fun franceChannelDisplayLabel(key: String): String =
  when (key) {
    FranceTntStreamResolver.KEY_FRANCE2 -> "France 2"
    FranceTntStreamResolver.KEY_FRANCE3 -> "France 3"
    FranceTntStreamResolver.KEY_FRANCE4 -> "France 4"
    FranceTntStreamResolver.KEY_FRANCE5 -> "France 5"
    FranceTntStreamResolver.KEY_FRANCEINFO -> "franceinfo:"
    FranceTntStreamResolver.KEY_TF1 -> "TF1"
    FranceTntStreamResolver.KEY_TMC -> "TMC"
    FranceTntStreamResolver.KEY_TFX -> "TFX"
    FranceTntStreamResolver.KEY_TF1_SERIES_FILMS -> "TF1 Séries Films"
    FranceTntStreamResolver.KEY_LCI -> "LCI"
    FranceTntStreamResolver.KEY_M6 -> "M6"
    FranceTntStreamResolver.KEY_W9 -> "W9"
    FranceTntStreamResolver.KEY_6TER -> "6ter"
    FranceTntStreamResolver.KEY_GULLI -> "Gulli"
    FranceTntStreamResolver.KEY_PARIS_PREMIERE -> "Paris Première"
    FranceTntStreamResolver.KEY_TEVA -> "Téva"
    FranceTntStreamResolver.KEY_CANALPLUS -> "Canal+"
    FranceTntStreamResolver.KEY_CANALPLUS_CINEMA -> "Canal+ Cinéma(s)"
    FranceTntStreamResolver.KEY_CANALPLUS_SERIES -> "Canal+ Séries"
    FranceTntStreamResolver.KEY_CANALPLUS_FAMILY -> "Canal+ Family"
    FranceTntStreamResolver.KEY_CANALPLUS_DOCS -> "Canal+ Docs"
    FranceTntStreamResolver.KEY_CANALPLUS_BOXOFFICE -> "Canal+ Box Office"
    FranceTntStreamResolver.KEY_CANALPLUS_GRAND_ECRAN -> "Canal+ Grand Écran"
    FranceTntStreamResolver.KEY_OCS -> "OCS"
    FranceTntStreamResolver.KEY_CANALPLUS_LIVE1 -> "Canal+ Live 1"
    FranceTntStreamResolver.KEY_CANALPLUS_LIVE2 -> "Canal+ Live 2"
    FranceTntStreamResolver.KEY_CANALPLUS_LIVE3 -> "Canal+ Live 3"
    FranceTntStreamResolver.KEY_CANALPLUS_LIVE4 -> "Canal+ Live 4"
    FranceTntStreamResolver.KEY_CANALPLUS_LIVE5 -> "Canal+ Live 5"
    FranceTntStreamResolver.KEY_CANALPLUS_LIVE6 -> "Canal+ Live 6"
    FranceTntStreamResolver.KEY_CANALPLUS_LIVE7 -> "Canal+ Live 7"
    FranceTntStreamResolver.KEY_CANALPLUS_LIVE8 -> "Canal+ Live 8"
    FranceTntStreamResolver.KEY_CANALPLUS_LIVE9 -> "Canal+ Live 9"
    FranceTntStreamResolver.KEY_CANALPLUS_LIVE10 -> "Canal+ Live 10"
    FranceTntStreamResolver.KEY_CANALPLUS_LIVE11 -> "Canal+ Live 11"
    FranceTntStreamResolver.KEY_CANALPLUS_LIVE12 -> "Canal+ Live 12"
    FranceTntStreamResolver.KEY_FRANCE24_FR -> "France 24 FR"
    FranceTntStreamResolver.KEY_BFMTV -> "BFMTV"
    FranceTntStreamResolver.KEY_CNEWS -> "CNEWS"
    FranceTntStreamResolver.KEY_BFM_BUSINESS -> "BFM Business"
    FranceTntStreamResolver.KEY_EURONEWS_FR -> "Euronews FR"
    FranceTntStreamResolver.KEY_ARTE_FR -> "ARTE"
    FranceTntStreamResolver.KEY_TV5_FBS -> "TV5Monde FBS"
    FranceTntStreamResolver.KEY_TV5_INFO -> "TV5Monde Info"
    FranceTntStreamResolver.KEY_LEQUIPE -> "L'Équipe"
    FranceTntStreamResolver.KEY_RMC_STORY -> "RMC Story"
    FranceTntStreamResolver.KEY_RMC_DECOUVERTE -> "RMC Découverte"
    FranceTntStreamResolver.KEY_CSTAR -> "CStar"
    FranceTntStreamResolver.KEY_INFOSPORT -> "Infosport+"
    FranceTntStreamResolver.KEY_CANALPLUS_SPORT -> "Canal+ Sport"
    FranceTntStreamResolver.KEY_CANALPLUS_FOOT -> "Canal+ Foot"
    FranceTntStreamResolver.KEY_CANALPLUS_SPORT360 -> "Canal+ Sport 360"
    FranceTntStreamResolver.KEY_EUROSPORT1 -> "Eurosport 1"
    FranceTntStreamResolver.KEY_EUROSPORT2 -> "Eurosport 2"
    FranceTntStreamResolver.KEY_BEIN_SPORTS1 -> "beIN Sports 1"
    FranceTntStreamResolver.KEY_BEIN_SPORTS2 -> "beIN Sports 2"
    FranceTntStreamResolver.KEY_BEIN_SPORTS3 -> "beIN Sports 3"
    FranceTntStreamResolver.KEY_RMC_SPORT1 -> "RMC Sport 1"
    FranceTntStreamResolver.KEY_RMC_SPORT2 -> "RMC Sport 2"
    FranceTntStreamResolver.KEY_AUTOMOTO -> "Automoto"
    FranceTntStreamResolver.KEY_EQUIDIA -> "Equidia"
    FranceTntStreamResolver.KEY_CHERIE25 -> "Chérie 25"
    FranceTntStreamResolver.KEY_RTL9 -> "RTL9"
    FranceTntStreamResolver.KEY_DISNEY_CHANNEL -> "Disney Channel"
    FranceTntStreamResolver.KEY_CARTOON_NETWORK -> "Cartoon Network"
    FranceTntStreamResolver.KEY_BOOMERANG -> "Boomerang"
    FranceTntStreamResolver.KEY_NICKELODEON -> "Nickelodeon"
    FranceTntStreamResolver.KEY_TIJI -> "TiJi"
    FranceTntStreamResolver.KEY_CANAL_J -> "Canal J"
    FranceTntStreamResolver.KEY_TELETOON_PLUS -> "TéléTOON+"
    FranceTntStreamResolver.KEY_PIWI_PLUS -> "Piwi+"
    FranceTntStreamResolver.KEY_MANGAS -> "Mangas"
    FranceTntStreamResolver.KEY_M6_MUSIC -> "M6 Music"
    FranceTntStreamResolver.KEY_MCM -> "MCM"
    FranceTntStreamResolver.KEY_NRJ_HITS -> "NRJ Hits"
    FranceTntStreamResolver.KEY_RFM_TV -> "RFM TV"
    FranceTntStreamResolver.KEY_TRACE_URBAN -> "Trace Urban"
    FranceTntStreamResolver.KEY_MTV_HITS -> "MTV Hits"
    FranceTntStreamResolver.KEY_MEZZO -> "Mezzo"
    FranceTntStreamResolver.KEY_MELODY -> "Melody"
    FranceTntStreamResolver.KEY_PLANETE_PLUS -> "Planète+"
    FranceTntStreamResolver.KEY_PLANETE_CRIME -> "Planète+ Crime"
    FranceTntStreamResolver.KEY_PLANETE_AVENTURE -> "Planète+ Aventure"
    FranceTntStreamResolver.KEY_NAT_GEO -> "National Geographic"
    FranceTntStreamResolver.KEY_NAT_GEO_WILD -> "Nat Geo Wild"
    FranceTntStreamResolver.KEY_DISCOVERY -> "Discovery Channel"
    FranceTntStreamResolver.KEY_DISCOVERY_SCIENCE -> "Discovery Science"
    FranceTntStreamResolver.KEY_USHUAIA_TV -> "Ushuaïa TV"
    FranceTntStreamResolver.KEY_HISTOIRE_TV -> "Histoire TV"
    FranceTntStreamResolver.KEY_TOUTE_LHISTOIRE -> "Toute l'Histoire"
    FranceTntStreamResolver.KEY_SEASONS -> "Seasons"
    FranceTntStreamResolver.KEY_ANIMAUX -> "Animaux"
    else -> key.uppercase()
  }

@Composable
internal fun DvrAndEpgSettingsBlock(
  epgTimeZoneMode: EpgTimeZoneMode,
  retentionPolicy: RecordingRetentionPolicy,
  dailyRules: List<DailyRecordingRule>,
  onUpdateEpgTimeZoneMode: (EpgTimeZoneMode) -> Unit,
  onSetRetentionPolicy: (RecordingRetentionPolicy) -> Unit,
  onToggleDailyRule: (String) -> Unit,
  onDeleteDailyRule: (String) -> Unit,
) {
  val strings = LocalAppStrings.current
  val language = LocalAppLanguage.current

  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(
      text = strings.dvrSettingsTitle,
      style = MaterialTheme.typography.titleMedium,
      color = BroadcastTextPrimary,
      fontWeight = FontWeight.Bold,
    )

    Text(
      text = strings.epgTimeZoneLabel,
      style = MaterialTheme.typography.labelLarge,
      color = BroadcastTextSecondary,
    )

    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).focusGroup(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      EpgTimeZoneMode.entries.forEach { mode ->
        val selected = epgTimeZoneMode == mode
        val label =
          when (mode) {
            EpgTimeZoneMode.MOROCCO -> strings.epgTimeZoneMorocco
            EpgTimeZoneMode.GMT -> strings.epgTimeZoneGmt
          }
        var focused by remember { mutableStateOf(false) }
        Surface(
          onClick = { onUpdateEpgTimeZoneMode(mode) },
          shape = RoundedCornerShape(10.dp),
          color =
            when {
              focused -> Color(0xFF283246)
              selected -> Color(0xFF1B2B26)
              else -> BroadcastSurfaceElevated
            },
          border =
            BorderStroke(
              width = if (focused || selected) 1.5.dp else 1.dp,
              color = if (focused) Color.White else if (selected) BroadcastEmerald else BroadcastBorder,
            ),
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .onFocusChanged { focused = it.isFocused }
              .testTag("settings_epg_tz_${mode.key}"),
        ) {
          Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (focused || selected) Color.White else BroadcastTextPrimary,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
          )
        }
      }
    }

    Text(
      text = strings.dvrRetentionTitle,
      style = MaterialTheme.typography.labelLarge,
      color = BroadcastTextSecondary,
    )

    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).focusGroup(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      RecordingRetentionPolicy.entries.forEach { policy ->
        val selected = retentionPolicy == policy
        val label =
          when (policy) {
            RecordingRetentionPolicy.OFF -> strings.dvrRetentionOff
            RecordingRetentionPolicy.HOURS_24 -> strings.dvrRetention24h
            RecordingRetentionPolicy.DAYS_3 -> strings.dvrRetention3d
            RecordingRetentionPolicy.DAYS_7 -> strings.dvrRetention7d
            RecordingRetentionPolicy.DAYS_14 -> strings.dvrRetention14d
            RecordingRetentionPolicy.DAYS_30 -> strings.dvrRetention30d
          }
        var focused by remember { mutableStateOf(false) }
        Surface(
          onClick = { onSetRetentionPolicy(policy) },
          shape = RoundedCornerShape(10.dp),
          color =
            when {
              focused -> Color(0xFF283246)
              selected -> Color(0xFF1B2B26)
              else -> BroadcastSurfaceElevated
            },
          border =
            BorderStroke(
              width = if (focused || selected) 1.5.dp else 1.dp,
              color = if (focused) Color.White else if (selected) BroadcastEmerald else BroadcastBorder,
            ),
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .onFocusChanged { focused = it.isFocused }
              .testTag("dvr_retention_${policy.key}"),
        ) {
          Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (focused || selected) Color.White else BroadcastTextPrimary,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
          )
        }
      }
    }

    Text(
      text = strings.dvrFolderHint,
      style = MaterialTheme.typography.labelSmall,
      color = BroadcastTextSecondary,
    )

    Text(
      text = strings.dvrDailyRulesTitle,
      style = MaterialTheme.typography.labelLarge,
      color = BroadcastTextPrimary,
      fontWeight = FontWeight.SemiBold,
    )

    if (dailyRules.isEmpty()) {
      Text(
        text = strings.dvrNoDailyRules,
        style = MaterialTheme.typography.labelSmall,
        color = BroadcastTextSecondary,
      )
    } else {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        dailyRules.forEach { rule ->
          val chName =
            if (language == com.example.i18n.AppLanguage.ARABIC) {
              rule.channelNameAr.ifBlank { rule.channelNameEn }
            } else {
              rule.channelNameEn.ifBlank { rule.channelNameAr }
            }
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(BroadcastSurfaceElevated.copy(alpha = 0.72f))
                .border(1.dp, BroadcastBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "$chName • ${rule.programTitleQuery}",
                style = MaterialTheme.typography.bodyMedium,
                color = BroadcastTextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "${rule.startTimeHhMm} (${rule.durationMinutes}m)",
                style = MaterialTheme.typography.labelSmall,
                color = BroadcastTextSecondary,
              )
            }

            var toggleFocused by remember { mutableStateOf(false) }
            Surface(
              onClick = { onToggleDailyRule(rule.id) },
              shape = RoundedCornerShape(10.dp),
              color =
                when {
                  toggleFocused -> BroadcastCardFocused
                  rule.enabled -> BroadcastEmerald.copy(alpha = 0.22f)
                  else -> BroadcastSurface
                },
              border =
                BorderStroke(
                  width = 1.dp,
                  color =
                    when {
                      toggleFocused -> BroadcastOrange
                      rule.enabled -> BroadcastEmerald
                      else -> BroadcastBorder
                    },
                ),
              modifier =
                Modifier
                  .minimumInteractiveComponentSize()
                  .onFocusChanged { toggleFocused = it.isFocused }
                  .testTag("daily_rule_toggle_${rule.id}"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                if (rule.enabled) {
                  Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = BroadcastEmerald,
                    modifier = Modifier.size(16.dp),
                  )
                }
                Text(
                  text = if (rule.enabled) strings.epgDailyBadge else strings.channelSourceOff,
                  style = MaterialTheme.typography.labelSmall,
                  color = Color.White,
                  fontWeight = FontWeight.Bold,
                )
              }
            }

            var deleteFocused by remember { mutableStateOf(false) }
            Surface(
              onClick = { onDeleteDailyRule(rule.id) },
              shape = RoundedCornerShape(10.dp),
              color = if (deleteFocused) BroadcastCardFocused else BroadcastSurface,
              border = BorderStroke(1.dp, if (deleteFocused) BroadcastOrange else BroadcastBorder),
              modifier =
                Modifier
                  .minimumInteractiveComponentSize()
                  .size(48.dp)
                  .onFocusChanged { deleteFocused = it.isFocused }
                  .testTag("daily_rule_delete_${rule.id}"),
            ) {
              Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                  Icons.Rounded.Delete,
                  contentDescription = strings.actionDelete,
                  tint = BroadcastCrimson,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
internal fun InAppUpdateCard(
  updateState: AppUpdateState,
  onCheckForUpdates: () -> Unit,
  onDownloadAndInstall: (AppUpdateInfo) -> Unit,
  onRetryInstallPendingApk: () -> Unit,
  onUninstallCurrentApp: () -> Unit = {},
  onOpenUpdateUrl: (String) -> Unit,
  onNavigateToSidebar: (() -> Unit)? = null,
) {
  val strings = LocalAppStrings.current
  val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val checkRequester = remember { FocusRequester() }
  val downloadRequester = remember { FocusRequester() }
  val openUrlRequester = remember { FocusRequester() }
  val installRequester = remember { FocusRequester() }
  val uninstallRequester = remember { FocusRequester() }
  val releasesRequester = remember { FocusRequester() }

  var previousStateClass by remember { mutableStateOf(updateState::class) }
  LaunchedEffect(updateState::class) {
    val prev = previousStateClass
    previousStateClass = updateState::class
    if (prev != updateState::class) {
      kotlinx.coroutines.delay(24L)
      runCatching {
        when (updateState) {
          is AppUpdateState.Downloading -> checkRequester.requestFocus()
          is AppUpdateState.ReadyToInstall -> installRequester.requestFocus()
          is AppUpdateState.Error ->
            if (updateState.isSignatureMismatch) uninstallRequester.requestFocus()
            else checkRequester.requestFocus()
          is AppUpdateState.Available ->
            if (updateState.info.isDirectApk) downloadRequester.requestFocus()
            else openUrlRequester.requestFocus()
          is AppUpdateState.UpToDate -> checkRequester.requestFocus()
          else -> Unit
        }
      }
    }
  }

  val orderedRowRequesters =
    buildList {
      add(checkRequester)
      when (updateState) {
        is AppUpdateState.UpToDate -> {
          if (updateState.noReleasesPublished) add(releasesRequester)
        }
        is AppUpdateState.Available -> {
          if (updateState.info.isDirectApk) add(downloadRequester)
          add(openUrlRequester)
        }
        is AppUpdateState.ReadyToInstall -> add(installRequester)
        is AppUpdateState.Error -> {
          if (updateState.isSignatureMismatch) add(uninstallRequester)
          add(releasesRequester)
        }
        else -> Unit
      }
    }

  fun Modifier.horizontalRowKeyNav(current: FocusRequester): Modifier =
    onPreviewKeyEvent { event ->
      if (event.type == KeyEventType.KeyDown) {
        val idx = orderedRowRequesters.indexOf(current)
        if (idx < 0) return@onPreviewKeyEvent false
        val step =
          when (event.key) {
            Key.DirectionLeft -> if (isRtl) +1 else -1
            Key.DirectionRight -> if (isRtl) -1 else +1
            else -> 0
          }
        if (step != 0) {
          val targetIdx = idx + step
          if (targetIdx in orderedRowRequesters.indices) {
            runCatching { orderedRowRequesters[targetIdx].requestFocus() }
            true
          } else if (targetIdx < 0 && onNavigateToSidebar != null) {
            onNavigateToSidebar()
            true
          } else {
            false
          }
        } else {
          false
        }
      } else {
        false
      }
    }

  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(
      text = strings.updateSectionTitle,
      style = MaterialTheme.typography.titleMedium,
      color = BroadcastTextPrimary,
      fontWeight = FontWeight.Bold,
    )
    Text(
      text = strings.versionLabel(BuildConfig.VERSION_NAME),
      style = MaterialTheme.typography.bodyMedium,
      color = BroadcastOrange,
      fontWeight = FontWeight.SemiBold,
    )

    val statusText: String? =
      when (updateState) {
        AppUpdateState.Idle -> null
        AppUpdateState.Checking -> strings.updateChecking
        is AppUpdateState.UpToDate ->
          if (updateState.noReleasesPublished) strings.updateNoReleasesPublished
          else strings.updateUpToDate(updateState.currentVersion)
        is AppUpdateState.Available -> strings.updateAvailable(updateState.info.latestVersion)
        is AppUpdateState.Downloading ->
          strings.updateDownloadingProgress(
            updateState.progressPercent,
            updateState.downloadedMb,
            updateState.totalMb,
          )
        is AppUpdateState.ReadyToInstall ->
          strings.updateAvailable(updateState.info.latestVersion)
        is AppUpdateState.Error ->
          if (updateState.isSignatureMismatch) strings.updateSignatureMismatchHint
          else updateState.message.ifBlank { strings.updateCheckFailed }
      }

    if (statusText != null) {
      Text(
        text = statusText,
        style = MaterialTheme.typography.bodySmall,
        color =
          when (updateState) {
            is AppUpdateState.Available,
            is AppUpdateState.Downloading,
            is AppUpdateState.ReadyToInstall -> BroadcastEmerald
            is AppUpdateState.UpToDate ->
              if (updateState.noReleasesPublished) BroadcastAmber else BroadcastTextSecondary
            is AppUpdateState.Error -> if (updateState.isSignatureMismatch) BroadcastAmber else BroadcastCrimson
            else -> BroadcastTextSecondary
          },
        modifier = Modifier.testTag("update_status_text"),
      )
    }

    if (updateState is AppUpdateState.Downloading) {
      if (updateState.progressPercent > 0) {
        LinearProgressIndicator(
          progress = { (updateState.progressPercent / 100f).coerceIn(0f, 1f) },
          modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
          color = BroadcastEmerald,
          trackColor = BroadcastBorder,
        )
      } else {
        LinearProgressIndicator(
          modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
          color = BroadcastEmerald,
          trackColor = BroadcastBorder,
        )
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      SettingsTvActionButton(
        label = strings.updateCheckButton,
        onClick = onCheckForUpdates,
        iconVector = Icons.Rounded.Refresh,
        tone = SettingsButtonTone.SECONDARY,
        focusRequester = checkRequester,
        modifier = Modifier.horizontalRowKeyNav(checkRequester).testTag("check_updates_button"),
      )

      when (updateState) {
        is AppUpdateState.UpToDate -> {
          if (updateState.noReleasesPublished) {
            SettingsTvActionButton(
              label = strings.updateDownloadButton,
              onClick = { onOpenUpdateUrl(com.example.util.AppUpdateChecker.GITHUB_RELEASES_PAGE_URL) },
              tone = SettingsButtonTone.AMBER,
              focusRequester = releasesRequester,
              modifier = Modifier.horizontalRowKeyNav(releasesRequester).testTag("open_releases_page_button"),
            )
          }
        }

        is AppUpdateState.Available -> {
          val info = updateState.info
          if (info.isDirectApk) {
            SettingsTvActionButton(
              label = strings.updateDownloadApkButton,
              onClick = { onDownloadAndInstall(info) },
              tone = SettingsButtonTone.EMERALD,
              focusRequester = downloadRequester,
              modifier = Modifier.horizontalRowKeyNav(downloadRequester).testTag("download_update_button"),
            )
          }
          SettingsTvActionButton(
            label = strings.updateDownloadButton,
            onClick = { onOpenUpdateUrl(info.downloadUrl) },
            tone = SettingsButtonTone.SECONDARY,
            focusRequester = openUrlRequester,
            modifier = Modifier.horizontalRowKeyNav(openUrlRequester).testTag("open_update_page_button"),
          )
        }

        is AppUpdateState.ReadyToInstall -> {
          SettingsTvActionButton(
            label =
              if (updateState.needsInstallPermission) strings.updateAllowUnknownSourcesButton
              else strings.updateInstallNowButton,
            onClick = onRetryInstallPendingApk,
            tone = SettingsButtonTone.EMERALD,
            focusRequester = installRequester,
            modifier = Modifier.horizontalRowKeyNav(installRequester).testTag("install_pending_apk_button"),
          )
        }

        is AppUpdateState.Error -> {
          if (updateState.isSignatureMismatch) {
            SettingsTvActionButton(
              label = strings.updateUninstallOldButton,
              onClick = onUninstallCurrentApp,
              iconVector = Icons.Rounded.Delete,
              tone = SettingsButtonTone.AMBER,
              focusRequester = uninstallRequester,
              modifier = Modifier.horizontalRowKeyNav(uninstallRequester).testTag("uninstall_old_app_button"),
            )
          }
          SettingsTvActionButton(
            label = strings.updateDownloadButton,
            onClick = { onOpenUpdateUrl(com.example.util.AppUpdateChecker.GITHUB_RELEASES_PAGE_URL) },
            tone = SettingsButtonTone.SECONDARY,
            focusRequester = releasesRequester,
            modifier = Modifier.horizontalRowKeyNav(releasesRequester).testTag("open_releases_page_button"),
          )
        }

        else -> Unit
      }
    }

    when (updateState) {
      is AppUpdateState.Available -> {
        if (!updateState.info.isDirectApk) {
          Text(
            text = strings.updateNoApkAsset,
            style = MaterialTheme.typography.labelSmall,
            color = BroadcastAmber,
          )
        } else {
          Text(
            text = strings.updateInstallFailedHint,
            style = MaterialTheme.typography.labelSmall,
            color = BroadcastTextSecondary,
          )
        }
      }
      is AppUpdateState.ReadyToInstall -> {
        Text(
          text = strings.updateInstallFailedHint,
          style = MaterialTheme.typography.labelSmall,
          color = BroadcastTextSecondary,
        )
      }
      else -> Unit
    }
  }
}

internal enum class SettingsButtonTone {
  PRIMARY,
  SECONDARY,
  EMERALD,
  AMBER,
  DANGER,
}

@Composable
internal fun SettingsTvActionButton(
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  iconPainter: Painter? = null,
  iconVector: ImageVector? = null,
  tone: SettingsButtonTone = SettingsButtonTone.SECONDARY,
  enabled: Boolean = true,
  focusRequester: FocusRequester? = null,
) {
  var isFocused by remember { mutableStateOf(false) }

  val containerColor =
    when {
      !enabled -> BroadcastSurface.copy(alpha = 0.55f)
      isFocused ->
        when (tone) {
          SettingsButtonTone.PRIMARY -> Color(0xFF2B3448)
          SettingsButtonTone.SECONDARY -> BroadcastCardFocused
          SettingsButtonTone.EMERALD -> Color(0xFF173D30)
          SettingsButtonTone.AMBER -> Color(0xFF3E2D12)
          SettingsButtonTone.DANGER -> Color(0xFF3E191E)
        }
      else ->
        when (tone) {
          SettingsButtonTone.PRIMARY -> Color(0xFF1F2737)
          SettingsButtonTone.SECONDARY -> BroadcastSurfaceElevated
          SettingsButtonTone.EMERALD -> Color(0xFF102A22)
          SettingsButtonTone.AMBER -> Color(0xFF2A1F0D)
          SettingsButtonTone.DANGER -> Color(0xFF2A1216)
        }
    }

  val borderColor =
    when {
      !enabled -> BroadcastBorder.copy(alpha = 0.45f)
      isFocused -> Color.White
      else ->
        when (tone) {
          SettingsButtonTone.PRIMARY -> Color(0xFFD1D5DB)
          SettingsButtonTone.SECONDARY -> BroadcastBorder
          SettingsButtonTone.EMERALD -> BroadcastEmerald
          SettingsButtonTone.AMBER -> BroadcastAmber
          SettingsButtonTone.DANGER -> Color(0xFFE53935)
        }
    }

  val iconTint =
    when {
      !enabled -> BroadcastTextSecondary.copy(alpha = 0.5f)
      else ->
        when (tone) {
          SettingsButtonTone.PRIMARY -> Color.White
          SettingsButtonTone.SECONDARY -> Color.White
          SettingsButtonTone.EMERALD -> BroadcastEmerald
          SettingsButtonTone.AMBER -> BroadcastAmber
          SettingsButtonTone.DANGER -> Color(0xFFFF6B6B)
        }
    }

  val textColor =
    if (enabled) Color.White else BroadcastTextSecondary.copy(alpha = 0.55f)

  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = RoundedCornerShape(12.dp),
    color = containerColor,
    border =
      BorderStroke(
        width = if (isFocused) 2.dp else 1.5.dp,
        color = borderColor,
      ),
    modifier =
      modifier
        .minimumInteractiveComponentSize()
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .onFocusChanged { isFocused = it.isFocused },
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
    ) {
      val resolvedPainter = iconPainter ?: iconVector?.let { rememberVectorPainter(it) }
      if (resolvedPainter != null) {
        Icon(
          painter = resolvedPainter,
          contentDescription = null,
          tint = iconTint,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.size(8.dp))
      }
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = textColor,
        fontWeight = if (tone == SettingsButtonTone.PRIMARY || isFocused) FontWeight.Bold else FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
internal fun SettingsOptionRow(
  title: String,
  subtitle: String? = null,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String,
) {
  var isFocused by remember { mutableStateOf(false) }

  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(14.dp),
    color =
      when {
        isFocused -> Color(0xFF283246)
        selected -> Color(0xFF1D2636)
        else -> BroadcastSurfaceElevated.copy(alpha = 0.72f)
      },
    border =
      BorderStroke(
        width = if (isFocused || selected) 1.5.dp else 1.dp,
        color = if (isFocused) Color.White else if (selected) Color(0xFFD1D5DB) else BroadcastBorder,
      ),
    modifier =
      Modifier
        .fillMaxWidth()
        .minimumInteractiveComponentSize()
        .onFocusChanged { isFocused = it.isFocused }
        .testTag(testTag),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.bodyLarge,
          color = Color.White,
          fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
        if (!subtitle.isNullOrBlank()) {
          Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = BroadcastTextSecondary,
          )
        }
      }
      if (selected) {
        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = BroadcastEmerald, modifier = Modifier.size(20.dp))
      }
    }
  }
}
