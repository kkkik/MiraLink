package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.DiscoveredDongle
import com.example.model.DongleUiState
import com.example.ui.appString
import com.example.ui.components.OfflineSavedDongleRow
import com.example.ui.components.SimpleDongleCard
import com.example.ui.components.SimpleDongleSheet
import com.example.ui.components.SimpleHeroCard
import com.example.ui.components.SimpleReadinessBanner

@Composable
fun DiscoverScreen(
  uiState: DongleUiState,
  onMirrorNow: () -> Unit,
  onStartScan: () -> Unit,
  onStopScan: () -> Unit,
  onRequestPermission: () -> Unit,
  onEnableWifi: () -> Unit,
  onMirrorDongle: (DiscoveredDongle) -> Unit,
  onDirectPairDongle: (DiscoveredDongle) -> Unit,
  onDisconnectDongle: (DiscoveredDongle) -> Unit,
  onTogglePin: (DiscoveredDongle) -> Unit,
  onSaveAlias: (DiscoveredDongle, String) -> Unit,
  onForgetSavedDongle: (String) -> Unit,
  onOpenPortal: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var inspectedDongle by remember { mutableStateOf<DiscoveredDongle?>(null) }
  val currentInspected = inspectedDongle?.let { selected ->
    uiState.discoveredDongles.firstOrNull { it.id == selected.id } ?: selected
  }

  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = modifier.fillMaxSize(),
  ) {
    LazyColumn(
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
      modifier = Modifier
        .widthIn(max = 640.dp)
        .fillMaxSize(),
    ) {
      item(key = "hero") {
        SimpleHeroCard(
          isScanning = uiState.isScanning,
          activeDongle = uiState.activeDongle,
          discoveredCount = uiState.discoveredDongles.size,
          hardwareStatus = uiState.hardwareStatus,
          onMirrorNow = onMirrorNow,
          onStartScan = onStartScan,
          onStopScan = onStopScan,
          onDisconnect = onDisconnectDongle,
          onOpenPortal = onOpenPortal,
        )
      }

      item(key = "readiness") {
        SimpleReadinessBanner(
          hasPermission = uiState.hardwareStatus.hasScanPermission,
          isWifiEnabled = uiState.hardwareStatus.isWifiEnabled,
          onRequestPermission = onRequestPermission,
          onEnableWifi = onEnableWifi,
        )
      }

      item(key = "section_header") {
        Row(
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = appString(R.string.section_nearby, uiState.discoveredDongles.size),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
          )
          if (!uiState.isScanning) {
            IconButton(
              onClick = onStartScan,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("refresh_scan_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = appString(R.string.action_search),
                tint = MaterialTheme.colorScheme.primary,
              )
            }
          }
        }
      }

      if (uiState.discoveredDongles.isEmpty()) {
        item(key = "empty_state") {
          SimpleEmptyCard(
            isScanning = uiState.isScanning,
            onMirrorNow = onMirrorNow,
          )
        }
      } else {
        items(
          items = uiState.discoveredDongles,
          key = { it.id },
        ) { dongle ->
          SimpleDongleCard(
            dongle = dongle,
            onMirrorClick = { onMirrorDongle(dongle) },
            onDisconnectClick = { onDisconnectDongle(dongle) },
            onCardClick = { inspectedDongle = dongle },
          )
        }
      }

      if (uiState.offlineSavedDongles.isNotEmpty()) {
        item(key = "saved_header") {
          Text(
            text = appString(R.string.section_saved),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
          )
        }
        items(
          items = uiState.offlineSavedDongles,
          key = { "saved_${it.id}" },
        ) { record ->
          OfflineSavedDongleRow(
            record = record,
            onForget = { onForgetSavedDongle(record.id) },
          )
        }
      }
    }
  }

  if (currentInspected != null) {
    SimpleDongleSheet(
      dongle = currentInspected,
      onDismiss = { inspectedDongle = null },
      onMirror = {
        onMirrorDongle(currentInspected)
        inspectedDongle = null
      },
      onDirectPair = {
        onDirectPairDongle(currentInspected)
        inspectedDongle = null
      },
      onDisconnect = {
        onDisconnectDongle(currentInspected)
        inspectedDongle = null
      },
      onTogglePin = { onTogglePin(currentInspected) },
      onSaveAlias = { alias -> onSaveAlias(currentInspected, alias) },
      onOpenPortal = onOpenPortal,
    )
  }
}

@Composable
private fun SimpleEmptyCard(
  isScanning: Boolean,
  onMirrorNow: () -> Unit,
) {
  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier.padding(24.dp),
    ) {
      Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
        modifier = Modifier.size(52.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Cast,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.padding(13.dp),
        )
      }
      Spacer(modifier = Modifier.height(12.dp))
      Text(
        text = if (isScanning) appString(R.string.empty_scanning) else appString(R.string.empty_title),
        style = MaterialTheme.typography.titleMedium,
        textAlign = TextAlign.Center,
      )
      if (!isScanning) {
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = appString(R.string.empty_body),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(14.dp))
        Button(
          onClick = onMirrorNow,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("empty_mirror_now_button"),
        ) {
          Text(appString(R.string.action_mirror_now))
        }
      }
    }
  }
}
