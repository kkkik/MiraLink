package com.example.model

enum class AppLanguage(val tag: String) {
  SYSTEM("system"),
  ARABIC("ar"),
  ENGLISH("en");

  companion object {
    fun fromTag(tag: String?): AppLanguage =
      entries.firstOrNull { it.tag == tag } ?: SYSTEM
  }
}

enum class DiscoveryProtocol {
  WIFI_P2P,
  MDNS_CAST,
  SYSTEM_DISPLAY,
}

enum class ConnectionState {
  AVAILABLE,
  INVITED,
  CONNECTING,
  CONNECTED,
  FAILED,
}

enum class DongleCategory {
  MIRACAST_DONGLE,
  SMART_TV,
  CAST_RECEIVER,
  WIRELESS_DISPLAY,
  AUDIO_SPEAKER,
  PHONE,
  COMPUTER;

  val isDisplayOrDongle: Boolean
    get() = this == MIRACAST_DONGLE ||
      this == SMART_TV ||
      this == CAST_RECEIVER ||
      this == WIRELESS_DISPLAY
}

data class DiscoveredDongle(
  val id: String,
  val name: String,
  val customAlias: String? = null,
  val modelName: String? = null,
  val address: String,
  val protocol: DiscoveryProtocol,
  val category: DongleCategory,
  val connectionState: ConnectionState,
  val isWfdCapable: Boolean = false,
  val port: Int? = null,
  val hostAddress: String? = null,
  val p2pAddress: String? = null,
  val systemRouteId: String? = null,
  val hasWebPortal: Boolean = false,
  val isGroupOwner: Boolean = false,
  val isPinned: Boolean = false,
  val lastSeenTimestamp: Long = System.currentTimeMillis(),
) {
  val displayName: String
    get() = customAlias?.takeIf { it.isNotBlank() } ?: name

  val portalUrl: String?
    get() {
      if (!hasWebPortal) return null
      val host = hostAddress ?: return null
      val portSuffix = if (port != null && port != 80) ":$port" else ""
      return "http://$host$portSuffix"
    }
}

data class SavedDongleRecord(
  val id: String,
  val originalName: String,
  val alias: String = "",
  val address: String,
  val protocolName: String,
  val isPinned: Boolean = true,
  val lastConnectedAt: Long = System.currentTimeMillis(),
) {
  val displayName: String
    get() = alias.ifBlank { originalName }
}

data class HardwareStatus(
  val isWifiEnabled: Boolean = true,
  val isWifiP2pSupported: Boolean = true,
  val isWifiP2pEnabled: Boolean = false,
  val hasScanPermission: Boolean = false,
  val activeGroupOwnerIp: String? = null,
  val activeP2pGroupName: String? = null,
  val isLocalDeviceGroupOwner: Boolean = false,
  val connectedDisplayId: Int? = null,
  val connectedDisplayName: String? = null,
  val connectedDisplayResolution: String? = null,
)

data class AppSettings(
  val autoScanOnOpen: Boolean = true,
  val showAllWifiPeers: Boolean = false,
  val language: AppLanguage = AppLanguage.SYSTEM,
)

data class DongleUiState(
  val isScanning: Boolean = false,
  val discoveredDongles: List<DiscoveredDongle> = emptyList(),
  val savedDongles: List<SavedDongleRecord> = emptyList(),
  val hardwareStatus: HardwareStatus = HardwareStatus(),
  val settings: AppSettings = AppSettings(),
  val activeDongle: DiscoveredDongle? = null,
  val statusMessage: String? = null,
  val lastScanTimestamp: Long? = null,
) {
  val offlineSavedDongles: List<SavedDongleRecord>
    get() {
      val liveIds = discoveredDongles.map { it.id }.toSet()
      return savedDongles.filterNot { liveIds.contains(it.id) }
    }
}
