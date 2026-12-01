package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Monitor
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.SettingsInputHdmi
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AppLanguage
import com.example.model.ConnectionState
import com.example.model.DiscoveredDongle
import com.example.model.DongleCategory
import com.example.model.DongleUiState
import com.example.model.HardwareStatus
import com.example.model.SavedDongleRecord
import com.example.ui.appString
import com.example.ui.theme.HeroBackdropEnd
import com.example.ui.theme.HeroBackdropStart
import com.example.ui.theme.StatusConnected
import com.example.ui.theme.StatusConnecting
import com.example.ui.theme.StatusError

@Composable
fun SimpleHeroCard(
  isScanning: Boolean,
  activeDongle: DiscoveredDongle?,
  discoveredCount: Int,
  hardwareStatus: HardwareStatus,
  onStartScan: () -> Unit,
  onStopScan: () -> Unit,
  onOpenCastSettings: () -> Unit,
  onDisconnect: (DiscoveredDongle) -> Unit,
  onOpenPortal: (String) -> Unit,
  onTestPresentation: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Card(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = HeroBackdropStart),
    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .background(Brush.linearGradient(colors = listOf(HeroBackdropStart, HeroBackdropEnd))),
    ) {
      when {
        activeDongle != null -> {
          ActiveHeroContent(
            dongle = activeDongle,
            hasPresentationDisplay = hardwareStatus.connectedDisplayId != null,
            onOpenCastSettings = onOpenCastSettings,
            onDisconnect = { onDisconnect(activeDongle) },
            onOpenPortal = onOpenPortal,
            onTestPresentation = onTestPresentation,
          )
        }
        isScanning -> {
          ScanningHeroContent(
            discoveredCount = discoveredCount,
            onStopScan = onStopScan,
          )
        }
        else -> {
          IdleHeroContent(
            onStartScan = onStartScan,
            onOpenCastSettings = onOpenCastSettings,
          )
        }
      }
    }
  }
}

@Composable
private fun IdleHeroContent(
  onStartScan: () -> Unit,
  onOpenCastSettings: () -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(124.dp),
    ) {
      Image(
        painter = painterResource(id = R.drawable.img_dongle_hero),
        contentDescription = appString(R.string.cd_dongle_hero),
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(
            Brush.verticalGradient(
              colors = listOf(
                Color.Transparent,
                HeroBackdropStart.copy(alpha = 0.72f),
                HeroBackdropStart,
              )
            )
          ),
      )
    }

    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 18.dp, end = 18.dp, bottom = 18.dp, top = 4.dp),
    ) {
      Text(
        text = appString(R.string.hero_title_idle),
        style = MaterialTheme.typography.titleLarge,
        color = Color.White,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = appString(R.string.hero_subtitle_idle),
        style = MaterialTheme.typography.bodyMedium,
        color = Color(0xFFCBD5E1),
      )
      Spacer(modifier = Modifier.height(14.dp))
      Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Button(
          onClick = onStartScan,
          colors = ButtonDefaults.buttonColors(
            containerColor = Color(0xFF2DD4BF),
            contentColor = Color(0xFF042F2E),
          ),
          shape = MaterialTheme.shapes.medium,
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
          modifier = Modifier
            .weight(1f)
            .minimumInteractiveComponentSize()
            .testTag("scan_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Radar,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = appString(R.string.action_search),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
          )
        }

        OutlinedButton(
          onClick = onOpenCastSettings,
          border = BorderStroke(1.dp, Color(0xFF475569)),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
          shape = MaterialTheme.shapes.medium,
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("system_cast_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.SettingsInputHdmi,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = appString(R.string.action_system_cast),
            maxLines = 1,
          )
        }
      }
    }
  }
}

@Composable
private fun ScanningHeroContent(
  discoveredCount: Int,
  onStopScan: () -> Unit,
) {
  val infiniteTransition = rememberInfiniteTransition(label = "radar_pulse")
  val pulse by infiniteTransition.animateFloat(
    initialValue = 0f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 1700, easing = LinearEasing),
      repeatMode = RepeatMode.Restart,
    ),
    label = "pulse",
  )

  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier
      .fillMaxWidth()
      .padding(18.dp),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.size(64.dp),
    ) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val maxR = size.minDimension / 2f
        drawCircle(
          color = Color(0xFF2DD4BF).copy(alpha = (1f - pulse) * 0.7f),
          radius = maxR * (0.38f + 0.62f * pulse),
          center = center,
          style = Stroke(width = 3.dp.toPx()),
        )
        drawCircle(
          color = Color(0xFF1E3A8A),
          radius = maxR * 0.42f,
          center = center,
        )
      }
      Icon(
        imageVector = Icons.Rounded.Cast,
        contentDescription = appString(R.string.cd_scanning_radar),
        tint = Color(0xFF5EEAD4),
        modifier = Modifier.size(22.dp),
      )
    }

    Spacer(modifier = Modifier.width(14.dp))

    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = appString(R.string.hero_title_scanning),
        style = MaterialTheme.typography.titleMedium,
        color = Color.White,
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = if (discoveredCount == 0) {
          appString(R.string.hero_subtitle_scanning_none)
        } else {
          appString(R.string.hero_subtitle_scanning_count, discoveredCount)
        },
        style = MaterialTheme.typography.bodySmall,
        color = Color(0xFFCBD5E1),
      )
    }

    OutlinedButton(
      onClick = onStopScan,
      border = BorderStroke(1.dp, Color(0xFF5EEAD4).copy(alpha = 0.6f)),
      colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF5EEAD4)),
      shape = MaterialTheme.shapes.small,
      modifier = Modifier
        .minimumInteractiveComponentSize()
        .testTag("stop_scan_button"),
    ) {
      Icon(
        imageVector = Icons.Rounded.Close,
        contentDescription = null,
        modifier = Modifier.size(16.dp),
      )
      Spacer(modifier = Modifier.width(4.dp))
      Text(appString(R.string.action_stop))
    }
  }
}

@Composable
private fun ActiveHeroContent(
  dongle: DiscoveredDongle,
  hasPresentationDisplay: Boolean,
  onOpenCastSettings: () -> Unit,
  onDisconnect: () -> Unit,
  onOpenPortal: (String) -> Unit,
  onTestPresentation: () -> Unit,
) {
  val isConnecting = dongle.connectionState == ConnectionState.CONNECTING
  val badgeColor = if (isConnecting) StatusConnecting else StatusConnected

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(18.dp),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Surface(
        color = badgeColor.copy(alpha = 0.18f),
        shape = CircleShape,
        modifier = Modifier.size(46.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          if (isConnecting) {
            CircularProgressIndicator(
              color = badgeColor,
              strokeWidth = 3.dp,
              modifier = Modifier.size(24.dp),
            )
          } else {
            Icon(
              imageVector = Icons.Rounded.CastConnected,
              contentDescription = appString(R.string.cd_connected_dongle),
              tint = badgeColor,
              modifier = Modifier.size(24.dp),
            )
          }
        }
      }

      Spacer(modifier = Modifier.width(12.dp))

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = if (isConnecting) appString(R.string.status_pairing) else appString(R.string.status_linked),
          style = MaterialTheme.typography.labelSmall,
          color = badgeColor,
        )
        Text(
          text = dongle.displayName,
          style = MaterialTheme.typography.titleLarge,
          color = Color.White,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      IconButton(
        onClick = onDisconnect,
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("disconnect_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.LinkOff,
          contentDescription = appString(R.string.action_disconnect),
          tint = Color(0xFFFCA5A5),
        )
      }
    }

    Spacer(modifier = Modifier.height(14.dp))

    Row(
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Button(
        onClick = onOpenCastSettings,
        colors = ButtonDefaults.buttonColors(
          containerColor = Color(0xFF2DD4BF),
          contentColor = Color(0xFF042F2E),
        ),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
          .weight(1f)
          .minimumInteractiveComponentSize()
          .testTag("start_mirror_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.PlayArrow,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(appString(R.string.action_mirror_screen), maxLines = 1)
      }

      if (hasPresentationDisplay) {
        FilledTonalButton(
          onClick = onTestPresentation,
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
          Icon(
            imageVector = Icons.Rounded.Monitor,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(appString(R.string.action_test_screen), maxLines = 1)
        }
      } else {
        dongle.portalUrl?.let { url ->
          OutlinedButton(
            onClick = { onOpenPortal(url) },
            border = BorderStroke(1.dp, Color(0xFF475569)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(appString(R.string.action_open_setup), maxLines = 1)
          }
        }
      }
    }
  }
}

@Composable
fun SimpleReadinessBanner(
  hasPermission: Boolean,
  isWifiEnabled: Boolean,
  onRequestPermission: () -> Unit,
  onEnableWifi: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(visible = !hasPermission || !isWifiEnabled) {
    Surface(
      modifier = modifier.fillMaxWidth(),
      shape = MaterialTheme.shapes.medium,
      color = MaterialTheme.colorScheme.tertiaryContainer,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.25f)),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(14.dp),
      ) {
        Icon(
          imageVector = if (!isWifiEnabled) Icons.Rounded.WifiOff else Icons.Rounded.Wifi,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onTertiaryContainer,
          modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = if (!isWifiEnabled) appString(R.string.wifi_off_title) else appString(R.string.permission_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
          )
          Text(
            text = if (!isWifiEnabled) appString(R.string.wifi_off_body) else appString(R.string.permission_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.9f),
          )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Button(
          onClick = if (!isWifiEnabled) onEnableWifi else onRequestPermission,
          shape = MaterialTheme.shapes.small,
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(if (!isWifiEnabled) "enable_wifi_button" else "grant_permission_button"),
        ) {
          Text(
            text = if (!isWifiEnabled) appString(R.string.action_enable_wifi) else appString(R.string.action_allow_scan),
            maxLines = 1,
          )
        }
      }
    }
  }
}

@Composable
fun SimpleDongleCard(
  dongle: DiscoveredDongle,
  onConnectClick: () -> Unit,
  onDisconnectClick: () -> Unit,
  onCardClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isConnected = dongle.connectionState == ConnectionState.CONNECTED
  val isConnecting = dongle.connectionState == ConnectionState.CONNECTING

  val categoryIcon = when (dongle.category) {
    DongleCategory.MIRACAST_DONGLE -> Icons.Rounded.SettingsInputHdmi
    DongleCategory.SMART_TV -> Icons.Rounded.Tv
    DongleCategory.CAST_RECEIVER -> Icons.Rounded.Cast
    DongleCategory.WIRELESS_DISPLAY -> Icons.Rounded.Monitor
    DongleCategory.AUDIO_SPEAKER -> Icons.Rounded.Speaker
    DongleCategory.PHONE -> Icons.Rounded.Smartphone
    DongleCategory.COMPUTER -> Icons.Rounded.Computer
  }

  val categoryLabel = when (dongle.category) {
    DongleCategory.MIRACAST_DONGLE -> appString(R.string.cat_miracast_dongle)
    DongleCategory.SMART_TV -> appString(R.string.cat_smart_tv)
    DongleCategory.CAST_RECEIVER -> appString(R.string.cat_cast_receiver)
    DongleCategory.WIRELESS_DISPLAY -> appString(R.string.cat_wireless_display)
    DongleCategory.AUDIO_SPEAKER -> appString(R.string.cat_audio_speaker)
    DongleCategory.PHONE -> appString(R.string.cat_phone)
    DongleCategory.COMPUTER -> appString(R.string.cat_computer)
  }

  val subtitle = buildString {
    append(categoryLabel)
    dongle.modelName?.takeIf { it.isNotBlank() && !it.equals(dongle.displayName, ignoreCase = true) }?.let {
      append(" • $it")
    }
  }

  Surface(
    modifier = modifier
      .fillMaxWidth()
      .clip(MaterialTheme.shapes.medium)
      .clickable(onClick = onCardClick)
      .testTag("dongle_card_${dongle.id}"),
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = if (isConnected) 3.dp else 1.dp,
    border = BorderStroke(
      width = if (isConnected) 1.5.dp else 1.dp,
      color = if (isConnected) StatusConnected else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
    ),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isConnected) {
          StatusConnected.copy(alpha = 0.14f)
        } else {
          MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        },
        modifier = Modifier.size(44.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = categoryIcon,
            contentDescription = categoryLabel,
            tint = if (isConnected) StatusConnected else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
          )
        }
      }

      Spacer(modifier = Modifier.width(12.dp))

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = dongle.displayName,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Spacer(modifier = Modifier.width(8.dp))

      when {
        isConnected -> {
          FilledTonalButton(
            onClick = onDisconnectClick,
            colors = ButtonDefaults.filledTonalButtonColors(
              containerColor = StatusConnected.copy(alpha = 0.16f),
              contentColor = StatusConnected,
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("connected_badge_${dongle.id}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.CheckCircle,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(appString(R.string.action_connected), fontWeight = FontWeight.SemiBold)
          }
        }
        isConnecting -> {
          FilledTonalButton(
            onClick = onDisconnectClick,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
          }
        }
        else -> {
          Button(
            onClick = onConnectClick,
            shape = MaterialTheme.shapes.small,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("connect_button_${dongle.id}"),
          ) {
            Text(appString(R.string.action_connect))
          }
        }
      }
    }
  }
}

@Composable
fun OfflineSavedDongleRow(
  record: SavedDongleRecord,
  onForget: () -> Unit,
) {
  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.Bookmark,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(20.dp),
      )
      Spacer(modifier = Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = record.displayName,
          style = MaterialTheme.typography.titleSmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = appString(R.string.sheet_offline),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      IconButton(
        onClick = onForget,
        modifier = Modifier.minimumInteractiveComponentSize(),
      ) {
        Icon(
          imageVector = Icons.Outlined.DeleteOutline,
          contentDescription = appString(R.string.action_remove),
          tint = StatusError,
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SimpleDongleSheet(
  dongle: DiscoveredDongle,
  onDismiss: () -> Unit,
  onConnect: () -> Unit,
  onDisconnect: () -> Unit,
  onTogglePin: () -> Unit,
  onSaveAlias: (String) -> Unit,
  onOpenCastSettings: () -> Unit,
  onOpenPortal: (String) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var aliasDraft by remember(dongle.id) { mutableStateOf(dongle.customAlias.orEmpty()) }
  val isConnected = dongle.connectionState == ConnectionState.CONNECTED

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = dongle.displayName,
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.weight(1f),
        )
        FilledTonalButton(
          onClick = onTogglePin,
          modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
          Icon(
            imageVector = if (dongle.isPinned) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(if (dongle.isPinned) appString(R.string.sheet_pinned) else appString(R.string.sheet_pin))
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      OutlinedTextField(
        value = aliasDraft,
        onValueChange = { aliasDraft = it },
        label = { Text(appString(R.string.sheet_nickname_label)) },
        placeholder = { Text(appString(R.string.sheet_nickname_hint)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )

      Row(
        horizontalArrangement = Arrangement.End,
        modifier = Modifier
          .fillMaxWidth()
          .padding(top = 6.dp),
      ) {
        TextButton(
          onClick = { onSaveAlias(aliasDraft) },
          modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
          Text(appString(R.string.action_save))
        }
      }

      HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

      Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        if (isConnected) {
          OutlinedButton(
            onClick = onDisconnect,
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize(),
          ) {
            Text(appString(R.string.action_disconnect))
          }
          Button(
            onClick = onOpenCastSettings,
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize(),
          ) {
            Text(appString(R.string.action_mirror_screen))
          }
        } else {
          Button(
            onClick = onConnect,
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize(),
          ) {
            Text(appString(R.string.action_connect))
          }
          dongle.portalUrl?.let { url ->
            OutlinedButton(
              onClick = { onOpenPortal(url) },
              modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize(),
            ) {
              Text(appString(R.string.action_open_setup))
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(10.dp))
      Text(
        text = appString(R.string.sheet_mirror_tip),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuideAndSettingsSheet(
  uiState: DongleUiState,
  onDismiss: () -> Unit,
  onOpenCastSettings: () -> Unit,
  onOpenWifiPanel: () -> Unit,
  onRequestPermission: () -> Unit,
  onLanguageChange: (AppLanguage) -> Unit,
  onToggleAutoScan: (Boolean) -> Unit,
  onToggleShowAllPeers: (Boolean) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val hw = uiState.hardwareStatus

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
  ) {
    Column(
      verticalArrangement = Arrangement.spacedBy(14.dp),
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
    ) {
      Text(
        text = appString(R.string.guide_title),
        style = MaterialTheme.typography.titleLarge,
      )

      Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          verticalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.padding(14.dp),
        ) {
          SimpleStep(appString(R.string.guide_step_1_title), appString(R.string.guide_step_1_body))
          SimpleStep(appString(R.string.guide_step_2_title), appString(R.string.guide_step_2_body))
          SimpleStep(appString(R.string.guide_step_3_title), appString(R.string.guide_step_3_body))
        }
      }

      Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        StatusPill(
          label = appString(R.string.status_wifi),
          value = if (hw.isWifiEnabled) appString(R.string.status_ready) else appString(R.string.status_off),
          ready = hw.isWifiEnabled,
          onClick = onOpenWifiPanel,
          modifier = Modifier.weight(1f),
        )
        StatusPill(
          label = appString(R.string.status_permission),
          value = if (hw.hasScanPermission) appString(R.string.status_ready) else appString(R.string.status_needed),
          ready = hw.hasScanPermission,
          onClick = onRequestPermission,
          modifier = Modifier.weight(1f),
        )
      }

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          text = appString(R.string.pref_language),
          style = MaterialTheme.typography.titleSmall,
        )
        val options = listOf(
          AppLanguage.SYSTEM to appString(R.string.pref_lang_system),
          AppLanguage.ARABIC to appString(R.string.pref_lang_ar),
          AppLanguage.ENGLISH to appString(R.string.pref_lang_en),
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          options.forEachIndexed { index, (lang, label) ->
            SegmentedButton(
              selected = uiState.settings.language == lang,
              onClick = { onLanguageChange(lang) },
              shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
              modifier = Modifier.testTag("lang_option_${lang.tag}"),
            ) {
              Text(label, maxLines = 1)
            }
          }
        }
      }

      SimpleSwitchRow(
        title = appString(R.string.pref_auto_scan),
        checked = uiState.settings.autoScanOnOpen,
        onCheckedChange = onToggleAutoScan,
      )
      SimpleSwitchRow(
        title = appString(R.string.pref_show_all_peers),
        checked = uiState.settings.showAllWifiPeers,
        onCheckedChange = onToggleShowAllPeers,
      )

      Button(
        onClick = {
          onDismiss()
          onOpenCastSettings()
        },
        modifier = Modifier
          .fillMaxWidth()
          .minimumInteractiveComponentSize(),
      ) {
        Icon(
          imageVector = Icons.Rounded.SettingsInputHdmi,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(appString(R.string.action_system_cast))
      }
    }
  }
}

@Composable
private fun SimpleStep(title: String, body: String) {
  Column {
    Text(text = title, style = MaterialTheme.typography.titleSmall)
    Text(
      text = body,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun StatusPill(
  label: String,
  value: String,
  ready: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    modifier = modifier
      .clip(MaterialTheme.shapes.small)
      .clickable(onClick = onClick),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
      Icon(
        imageVector = if (ready) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
        contentDescription = null,
        tint = if (ready) StatusConnected else StatusConnecting,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Column {
        Text(text = label, style = MaterialTheme.typography.labelSmall)
        Text(
          text = value,
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.SemiBold,
        )
      }
    }
  }
}

@Composable
private fun SimpleSwitchRow(
  title: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.bodyMedium,
      modifier = Modifier.weight(1f),
    )
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
    )
  }
}
