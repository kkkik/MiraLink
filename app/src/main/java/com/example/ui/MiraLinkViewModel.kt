package com.example.ui

import android.app.Application
import android.content.Context
import android.view.Display
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DongleDiscoveryRepository
import com.example.data.DonglePreferencesRepository
import com.example.data.StatusEvent
import com.example.model.AppLanguage
import com.example.model.AppSettings
import com.example.model.ConnectionState
import com.example.model.DiscoveredDongle
import com.example.model.DongleUiState
import com.example.model.HardwareStatus
import com.example.model.SavedDongleRecord
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MiraLinkViewModel(application: Application) : AndroidViewModel(application) {

  private val discoveryRepo = DongleDiscoveryRepository(application)
  private val prefsRepo = DonglePreferencesRepository(application)

  val statusEvent: StateFlow<StatusEvent?> = discoveryRepo.statusEvent

  val uiState: StateFlow<DongleUiState> = combine(
    discoveryRepo.isScanning,
    discoveryRepo.discoveredDongles,
    discoveryRepo.hardwareStatus,
    discoveryRepo.lastScanTimestamp,
    prefsRepo.savedDonglesFlow,
    prefsRepo.settingsFlow,
  ) { values ->
    val isScanning = values[0] as Boolean
    @Suppress("UNCHECKED_CAST")
    val rawDongles = values[1] as List<DiscoveredDongle>
    val hwStatus = values[2] as HardwareStatus
    val lastScan = values[3] as Long?
    @Suppress("UNCHECKED_CAST")
    val saved = values[4] as List<SavedDongleRecord>
    val settings = values[5] as AppSettings

    val savedById = saved.associateBy { it.id }
    val enrichedDongles = rawDongles
      .filter { dongle ->
        settings.showAllWifiPeers ||
          dongle.category.isDisplayOrDongle ||
          dongle.connectionState == ConnectionState.CONNECTED ||
          dongle.connectionState == ConnectionState.CONNECTING
      }
      .map { dongle ->
        val savedRec = savedById[dongle.id]
        dongle.copy(
          customAlias = savedRec?.alias?.takeIf { it.isNotBlank() },
          isPinned = savedRec?.isPinned == true,
        )
      }
      .sortedWith(
        compareByDescending<DiscoveredDongle> { it.connectionState == ConnectionState.CONNECTED }
          .thenByDescending { it.connectionState == ConnectionState.CONNECTING }
          .thenByDescending { it.isPinned }
          .thenByDescending { it.category.isDisplayOrDongle }
          .thenBy { it.displayName.lowercase() }
      )

    val activeDongle = enrichedDongles.firstOrNull {
      it.connectionState == ConnectionState.CONNECTED ||
        it.connectionState == ConnectionState.CONNECTING
    }

    DongleUiState(
      isScanning = isScanning,
      discoveredDongles = enrichedDongles,
      savedDongles = saved,
      hardwareStatus = hwStatus,
      settings = settings,
      activeDongle = activeDongle,
      lastScanTimestamp = lastScan,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5_000),
    initialValue = DongleUiState(),
  )

  init {
    viewModelScope.launch {
      val settings = prefsRepo.settingsFlow.first()
      if (settings.autoScanOnOpen && discoveryRepo.hasScanPermission()) {
        discoveryRepo.startScan()
      }
    }
  }

  fun requiredScanPermission(): String = discoveryRepo.requiredScanPermission()

  fun onPermissionResult(granted: Boolean) {
    discoveryRepo.refreshPermissionAndWifiState()
    if (granted) {
      discoveryRepo.startScan()
    }
  }

  fun refreshHardwareState() {
    discoveryRepo.refreshPermissionAndWifiState()
  }

  fun startScan() {
    discoveryRepo.startScan()
  }

  fun stopScan() {
    discoveryRepo.stopScan()
  }

  fun mirrorToDongle(context: Context, dongle: DiscoveredDongle) {
    discoveryRepo.mirrorToDongle(context, dongle)
    viewModelScope.launch {
      val existing = uiState.value.savedDongles.firstOrNull { it.id == dongle.id }
      prefsRepo.upsertSavedDongle(
        SavedDongleRecord(
          id = dongle.id,
          originalName = dongle.name,
          alias = existing?.alias.orEmpty(),
          address = dongle.address,
          protocolName = dongle.protocol.name,
          isPinned = existing?.isPinned ?: false,
          lastConnectedAt = System.currentTimeMillis(),
        )
      )
    }
  }

  fun directLinkDongle(dongle: DiscoveredDongle) {
    discoveryRepo.directLinkWifiP2p(dongle)
  }

  fun disconnectDongle(dongle: DiscoveredDongle? = null) {
    discoveryRepo.disconnectDongle(dongle)
  }

  fun togglePinDongle(dongle: DiscoveredDongle) {
    viewModelScope.launch {
      val existing = uiState.value.savedDongles.firstOrNull { it.id == dongle.id }
      val nextPinned = !(existing?.isPinned ?: false)
      if (!nextPinned && existing.alias.isBlank()) {
        prefsRepo.removeSavedDongle(dongle.id)
      } else {
        prefsRepo.upsertSavedDongle(
          SavedDongleRecord(
            id = dongle.id,
            originalName = dongle.name,
            alias = existing?.alias.orEmpty(),
            address = dongle.address,
            protocolName = dongle.protocol.name,
            isPinned = nextPinned,
            lastConnectedAt = existing?.lastConnectedAt ?: System.currentTimeMillis(),
          )
        )
      }
    }
  }

  fun renameDongle(id: String, originalName: String, address: String, protocolName: String, newAlias: String) {
    viewModelScope.launch {
      val existing = uiState.value.savedDongles.firstOrNull { it.id == id }
      prefsRepo.upsertSavedDongle(
        SavedDongleRecord(
          id = id,
          originalName = originalName,
          alias = newAlias.trim(),
          address = address,
          protocolName = protocolName,
          isPinned = existing?.isPinned ?: true,
          lastConnectedAt = existing?.lastConnectedAt ?: System.currentTimeMillis(),
        )
      )
    }
  }

  fun forgetSavedDongle(id: String) {
    viewModelScope.launch {
      prefsRepo.removeSavedDongle(id)
    }
  }

  fun setAutoScanOnOpen(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setAutoScanOnOpen(enabled) }
  }

  fun setShowAllWifiPeers(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setShowAllWifiPeers(enabled) }
  }

  fun setAppLanguage(language: AppLanguage) {
    viewModelScope.launch { prefsRepo.setAppLanguage(language) }
  }

  fun clearStatusEvent() {
    discoveryRepo.clearStatusEvent()
  }

  fun getActivePresentationDisplay(): Display? = discoveryRepo.getActivePresentationDisplay()

  fun openSystemCastSettings(context: Context) = discoveryRepo.openSystemCastSettings(context)

  fun openWifiPanel(context: Context) = discoveryRepo.openWifiPanel(context)

  fun openDongleWebPortal(context: Context, url: String) = discoveryRepo.openDongleWebPortal(context, url)

  override fun onCleared() {
    discoveryRepo.release()
    super.onCleared()
  }
}
