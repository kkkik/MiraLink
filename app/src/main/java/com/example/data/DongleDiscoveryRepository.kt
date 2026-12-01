package com.example.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.MediaRouter
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import android.provider.Settings
import android.view.Display
import androidx.core.content.ContextCompat
import com.example.R
import com.example.model.ConnectionState
import com.example.model.DiscoveredDongle
import com.example.model.DiscoveryProtocol
import com.example.model.DongleCategory
import com.example.model.HardwareStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

data class StatusEvent(
  val resId: Int,
  val arg: String? = null,
)

class DongleDiscoveryRepository(context: Context) {

  private val appContext = context.applicationContext
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private val wifiManager =
    appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
  private val wifiP2pManager =
    appContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
  private val nsdManager =
    appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
  private val displayManager =
    appContext.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
  private val mediaRouter =
    appContext.getSystemService(Context.MEDIA_ROUTER_SERVICE) as? MediaRouter

  private var p2pChannel: WifiP2pManager.Channel? = null
  private var multicastLock: WifiManager.MulticastLock? = null
  private var scanTimeoutJob: Job? = null
  private var receiversRegistered = false

  private val p2pPeers = ConcurrentHashMap<String, DiscoveredDongle>()
  private val mdnsDongles = ConcurrentHashMap<String, DiscoveredDongle>()
  private val displayDongles = ConcurrentHashMap<String, DiscoveredDongle>()
  private val activeDiscoveryListeners = mutableListOf<NsdManager.DiscoveryListener>()

  private val _isScanning = MutableStateFlow(false)
  val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

  private val _discoveredDongles = MutableStateFlow<List<DiscoveredDongle>>(emptyList())
  val discoveredDongles: StateFlow<List<DiscoveredDongle>> = _discoveredDongles.asStateFlow()

  private val _hardwareStatus = MutableStateFlow(buildInitialHardwareStatus())
  val hardwareStatus: StateFlow<HardwareStatus> = _hardwareStatus.asStateFlow()

  private val _statusEvent = MutableStateFlow<StatusEvent?>(null)
  val statusEvent: StateFlow<StatusEvent?> = _statusEvent.asStateFlow()

  private val _lastScanTimestamp = MutableStateFlow<Long?>(null)
  val lastScanTimestamp: StateFlow<Long?> = _lastScanTimestamp.asStateFlow()

  private val p2pReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
      when (intent.action) {
        WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
          val state = intent.getIntExtra(
            WifiP2pManager.EXTRA_WIFI_STATE,
            WifiP2pManager.WIFI_P2P_STATE_DISABLED,
          )
          _hardwareStatus.update {
            it.copy(isWifiP2pEnabled = state == WifiP2pManager.WIFI_P2P_STATE_ENABLED)
          }
        }
        WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> requestP2pPeers()
        WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
          requestP2pConnectionDetails()
          requestP2pPeers()
        }
        WifiManager.WIFI_STATE_CHANGED_ACTION -> {
          val wifiState = intent.getIntExtra(
            WifiManager.EXTRA_WIFI_STATE,
            WifiManager.WIFI_STATE_UNKNOWN,
          )
          _hardwareStatus.update {
            it.copy(isWifiEnabled = wifiState == WifiManager.WIFI_STATE_ENABLED)
          }
        }
      }
    }
  }

  private val displayListener = object : DisplayManager.DisplayListener {
    override fun onDisplayAdded(displayId: Int) = refreshPresentationDisplays()
    override fun onDisplayRemoved(displayId: Int) = refreshPresentationDisplays()
    override fun onDisplayChanged(displayId: Int) = refreshPresentationDisplays()
  }

  init {
    initializeHardware()
  }

  fun requiredScanPermission(): String {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      Manifest.permission.NEARBY_WIFI_DEVICES
    } else {
      Manifest.permission.ACCESS_FINE_LOCATION
    }
  }

  fun hasScanPermission(): Boolean {
    return ContextCompat.checkSelfPermission(appContext, requiredScanPermission()) ==
      PackageManager.PERMISSION_GRANTED
  }

  fun refreshPermissionAndWifiState() {
    val hasPerm = hasScanPermission()
    val wifiEnabled = runCatching { wifiManager?.isWifiEnabled == true }.getOrDefault(false)
    val p2pSupported = wifiP2pManager != null &&
      appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)
    _hardwareStatus.update {
      it.copy(
        hasScanPermission = hasPerm,
        isWifiEnabled = wifiEnabled,
        isWifiP2pSupported = p2pSupported,
      )
    }
    if (hasPerm && p2pChannel == null && wifiP2pManager != null) {
      p2pChannel = runCatching {
        wifiP2pManager?.initialize(appContext, Looper.getMainLooper(), null)
      }.getOrNull()
    }
    refreshPresentationDisplays()
    if (hasPerm) {
      requestP2pConnectionDetails()
      requestP2pPeers()
    }
  }

  private fun initializeHardware() {
    val hasP2pFeature = appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)
    if (wifiP2pManager != null && hasP2pFeature) {
      p2pChannel = runCatching {
        wifiP2pManager?.initialize(appContext, Looper.getMainLooper(), null)
      }.getOrNull()
    }
    registerReceivers()
    refreshPermissionAndWifiState()
  }

  private fun registerReceivers() {
    if (!receiversRegistered) {
      val filter = IntentFilter().apply {
        addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
      }
      runCatching {
        ContextCompat.registerReceiver(
          appContext,
          p2pReceiver,
          filter,
          ContextCompat.RECEIVER_EXPORTED,
        )
        receiversRegistered = true
      }
    }
    runCatching {
      displayManager?.registerDisplayListener(displayListener, null)
    }
  }

  fun startScan() {
    refreshPermissionAndWifiState()
    stopMdnsDiscovery()
    scanTimeoutJob?.cancel()

    _isScanning.value = true
    _lastScanTimestamp.value = System.currentTimeMillis()
    _statusEvent.value = null

    refreshPresentationDisplays()
    startMdnsDiscovery()

    val channel = p2pChannel
    if (wifiP2pManager != null && channel != null && hasScanPermission()) {
      try {
        wifiP2pManager?.discoverPeers(
          channel,
          object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
              requestP2pPeers()
            }

            override fun onFailure(reason: Int) {
              _statusEvent.value = StatusEvent(R.string.msg_connect_failed, reason.toString())
            }
          },
        )
      } catch (_: SecurityException) {
        _statusEvent.value = StatusEvent(R.string.msg_permission_required)
      }
    }

    scanTimeoutJob = scope.launch {
      delay(18_000L)
      stopScan()
    }
  }

  fun stopScan() {
    scanTimeoutJob?.cancel()
    scanTimeoutJob = null
    stopMdnsDiscovery()
    val channel = p2pChannel
    if (wifiP2pManager != null && channel != null && hasScanPermission()) {
      runCatching {
        wifiP2pManager?.stopPeerDiscovery(channel, null)
      }
    }
    _isScanning.value = false
  }

  @SuppressLint("MissingPermission")
  fun connectToDongle(dongle: DiscoveredDongle) {
    when (dongle.protocol) {
      DiscoveryProtocol.WIFI_P2P -> {
        val manager = wifiP2pManager
        val channel = p2pChannel
        if (manager == null || channel == null) {
          _statusEvent.value = StatusEvent(R.string.msg_p2p_unavailable)
          return
        }
        if (!hasScanPermission()) {
          _statusEvent.value = StatusEvent(R.string.msg_permission_required)
          return
        }
        p2pPeers[dongle.id] = dongle.copy(connectionState = ConnectionState.CONNECTING)
        emitCombinedDongles()

        val config = WifiP2pConfig().apply {
          deviceAddress = dongle.address
          wps.setup = WpsInfo.PBC
        }
        try {
          manager.connect(
            channel,
            config,
            object : WifiP2pManager.ActionListener {
              override fun onSuccess() {
                _statusEvent.value = StatusEvent(R.string.msg_pairing_sent, dongle.displayName)
                requestP2pConnectionDetails()
                requestP2pPeers()
              }

              override fun onFailure(reason: Int) {
                p2pPeers[dongle.id] = dongle.copy(connectionState = ConnectionState.FAILED)
                emitCombinedDongles()
                _statusEvent.value = StatusEvent(R.string.msg_connect_failed, reason.toString())
              }
            },
          )
        } catch (_: SecurityException) {
          _statusEvent.value = StatusEvent(R.string.msg_permission_required)
        }
      }
      DiscoveryProtocol.MDNS_CAST,
      DiscoveryProtocol.SYSTEM_DISPLAY -> {
        val updated = dongle.copy(connectionState = ConnectionState.CONNECTED)
        if (dongle.protocol == DiscoveryProtocol.MDNS_CAST) {
          mdnsDongles[dongle.id] = updated
        } else {
          displayDongles[dongle.id] = updated
        }
        emitCombinedDongles()
        _statusEvent.value = if (dongle.portalUrl != null) {
          StatusEvent(R.string.msg_selected_portal, dongle.displayName)
        } else {
          StatusEvent(R.string.msg_selected_cast, dongle.displayName)
        }
      }
    }
  }

  fun disconnectDongle(dongle: DiscoveredDongle? = null) {
    val manager = wifiP2pManager
    val channel = p2pChannel
    if (manager != null && channel != null && hasScanPermission()) {
      runCatching {
        manager.cancelConnect(channel, null)
        manager.removeGroup(
          channel,
          object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
              _statusEvent.value = StatusEvent(R.string.msg_disconnected)
              _hardwareStatus.update {
                it.copy(
                  activeGroupOwnerIp = null,
                  activeP2pGroupName = null,
                  isLocalDeviceGroupOwner = false,
                )
              }
              requestP2pPeers()
            }

            override fun onFailure(reason: Int) {
              requestP2pPeers()
            }
          },
        )
      }
    }

    if (dongle != null) {
      mdnsDongles[dongle.id]?.let {
        mdnsDongles[dongle.id] = it.copy(connectionState = ConnectionState.AVAILABLE)
      }
      displayDongles[dongle.id]?.let {
        displayDongles[dongle.id] = it.copy(connectionState = ConnectionState.AVAILABLE)
      }
    } else {
      mdnsDongles.entries.forEach { (key, value) ->
        if (value.connectionState == ConnectionState.CONNECTED) {
          mdnsDongles[key] = value.copy(connectionState = ConnectionState.AVAILABLE)
        }
      }
    }
    emitCombinedDongles()
  }

  fun clearStatusEvent() {
    _statusEvent.value = null
  }

  fun getActivePresentationDisplay(): Display? {
    val displays = runCatching {
      displayManager?.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
    }.getOrNull()
    return displays?.firstOrNull()
  }

  fun openSystemCastSettings(context: Context) {
    val wifiDisplayIntent = Intent("android.settings.WIFI_DISPLAY_SETTINGS").apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val castSettingsIntent = Intent(Settings.ACTION_CAST_SETTINGS).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
      context.startActivity(wifiDisplayIntent)
    }.onFailure {
      runCatching {
        context.startActivity(castSettingsIntent)
      }.onFailure {
        _statusEvent.value = StatusEvent(R.string.msg_open_quick_cast)
      }
    }
  }

  fun openWifiPanel(context: Context) {
    val panelIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      Intent(Settings.Panel.ACTION_WIFI)
    } else {
      Intent(Settings.ACTION_WIFI_SETTINGS)
    }.apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
      context.startActivity(panelIntent)
    }
  }

  fun openDongleWebPortal(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
      context.startActivity(intent)
    }
  }

  @SuppressLint("MissingPermission")
  private fun requestP2pPeers() {
    val manager = wifiP2pManager ?: return
    val channel = p2pChannel ?: return
    if (!hasScanPermission()) return

    try {
      manager.requestPeers(channel) { peerList ->
        val incomingIds = HashSet<String>()
        peerList.deviceList.forEach { device ->
          val mapped = mapP2pDevice(device)
          incomingIds.add(mapped.id)
          p2pPeers[mapped.id] = mapped
        }
        p2pPeers.keys.filterNot { incomingIds.contains(it) }.forEach { staleId ->
          p2pPeers.remove(staleId)
        }
        emitCombinedDongles()
      }
    } catch (_: SecurityException) {
      // Permission revoked
    }
  }

  @SuppressLint("MissingPermission")
  private fun requestP2pConnectionDetails() {
    val manager = wifiP2pManager ?: return
    val channel = p2pChannel ?: return
    if (!hasScanPermission()) return

    try {
      manager.requestConnectionInfo(channel) { info: WifiP2pInfo? ->
        val groupIp = info?.groupOwnerAddress?.hostAddress
        val formed = info?.groupFormed == true
        _hardwareStatus.update {
          it.copy(
            activeGroupOwnerIp = if (formed) groupIp else null,
            isLocalDeviceGroupOwner = formed && info?.isGroupOwner == true,
          )
        }
      }
      manager.requestGroupInfo(channel) { group: WifiP2pGroup? ->
        _hardwareStatus.update {
          it.copy(activeP2pGroupName = group?.networkName)
        }
      }
    } catch (_: SecurityException) {
      // Ignore
    }
  }

  private fun mapP2pDevice(device: WifiP2pDevice): DiscoveredDongle {
    val wfdEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      runCatching { device.wfdInfo?.isEnabled == true }.getOrDefault(false)
    } else {
      false
    }

    val primaryType = device.primaryDeviceType.orEmpty()
    val nameLower = device.deviceName.orEmpty().lowercase()
    val looksLikeDisplayType = primaryType.startsWith("7-") || primaryType.startsWith("10-")
    val looksLikeDongleName = listOf(
      "miracast", "anycast", "ezcast", "mirascreen", "display",
      "tv", "cast", "hdmi", "dongle", "screen", "roku", "fire",
    ).any { keyword -> nameLower.contains(keyword) }

    val isMiracastCapable = wfdEnabled || looksLikeDisplayType || looksLikeDongleName
    val category = when {
      nameLower.contains("tv") || primaryType.startsWith("10-") -> DongleCategory.SMART_TV
      isMiracastCapable -> DongleCategory.MIRACAST_DONGLE
      else -> DongleCategory.WIRELESS_DISPLAY
    }

    val state = when (device.status) {
      WifiP2pDevice.CONNECTED -> ConnectionState.CONNECTED
      WifiP2pDevice.INVITED -> ConnectionState.INVITED
      WifiP2pDevice.FAILED -> ConnectionState.FAILED
      else -> ConnectionState.AVAILABLE
    }

    return DiscoveredDongle(
      id = "p2p_${device.deviceAddress}",
      name = device.deviceName.orEmpty().ifBlank { "Wireless Peer" },
      address = device.deviceAddress.orEmpty(),
      protocol = DiscoveryProtocol.WIFI_P2P,
      category = category,
      connectionState = state,
      isWfdCapable = isMiracastCapable,
      deviceTypeLabel = "Miracast",
      hostAddress = if (state == ConnectionState.CONNECTED) {
        _hardwareStatus.value.activeGroupOwnerIp ?: "192.168.49.1"
      } else {
        null
      },
      isGroupOwner = device.isGroupOwner,
    )
  }

  private fun startMdnsDiscovery() {
    val manager = nsdManager ?: return
    runCatching {
      if (multicastLock == null) {
        multicastLock = wifiManager?.createMulticastLock("MiraLink_mDNS")?.apply {
          setReferenceCounted(false)
        }
      }
      multicastLock?.acquire()
    }

    val serviceTypes = listOf(
      "_display._tcp.",
      "_googlecast._tcp.",
      "_airplay._tcp.",
      "_http._tcp.",
    )

    serviceTypes.forEach { serviceType ->
      val listener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(regType: String) {}
        override fun onDiscoveryStopped(serviceType: String) {}
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}

        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
          if (serviceType == "_http._tcp." && !isLikelyDongleService(serviceInfo.serviceName)) {
            return
          }
          resolveMdnsService(serviceInfo)
        }

        override fun onServiceLost(serviceInfo: NsdServiceInfo) {
          val key = "nsd_${serviceInfo.serviceName}_${serviceInfo.serviceType}"
          mdnsDongles.remove(key)
          emitCombinedDongles()
        }
      }

      runCatching {
        manager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
        activeDiscoveryListeners.add(listener)
      }
    }
  }

  @Suppress("DEPRECATION")
  private fun resolveMdnsService(serviceInfo: NsdServiceInfo) {
    val manager = nsdManager ?: return
    runCatching {
      manager.resolveService(
        serviceInfo,
        object : NsdManager.ResolveListener {
          override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}

          override fun onServiceResolved(resolved: NsdServiceInfo) {
            val host = resolved.host?.hostAddress ?: return
            val key = "nsd_${resolved.serviceName}_${resolved.serviceType}"
            val typeStr = resolved.serviceType.orEmpty()
            val category = when {
              typeStr.contains("googlecast") -> DongleCategory.CAST_RECEIVER
              typeStr.contains("tv") -> DongleCategory.SMART_TV
              else -> DongleCategory.MIRACAST_DONGLE
            }

            val existing = mdnsDongles[key]
            mdnsDongles[key] = DiscoveredDongle(
              id = key,
              name = resolved.serviceName ?: "Network Dongle",
              address = "$host:${resolved.port}",
              protocol = DiscoveryProtocol.MDNS_CAST,
              category = category,
              connectionState = existing?.connectionState ?: ConnectionState.AVAILABLE,
              isWfdCapable = typeStr.contains("display"),
              deviceTypeLabel = "Cast",
              port = resolved.port,
              hostAddress = host,
            )
            emitCombinedDongles()
          }
        },
      )
    }
  }

  private fun stopMdnsDiscovery() {
    val manager = nsdManager
    activeDiscoveryListeners.forEach { listener ->
      runCatching { manager?.stopServiceDiscovery(listener) }
    }
    activeDiscoveryListeners.clear()
    runCatching {
      if (multicastLock?.isHeld == true) {
        multicastLock?.release()
      }
    }
  }

  private fun refreshPresentationDisplays() {
    val displays = runCatching {
      displayManager?.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
    }.getOrNull().orEmpty()

    displayDongles.clear()
    displays.forEach { display ->
      val mode = display.mode
      val resolution = "${mode.physicalWidth}×${mode.physicalHeight}"
      val id = "display_${display.displayId}"
      displayDongles[id] = DiscoveredDongle(
        id = id,
        name = display.name.ifBlank { "Wireless Display ${display.displayId}" },
        address = resolution,
        protocol = DiscoveryProtocol.SYSTEM_DISPLAY,
        category = DongleCategory.WIRELESS_DISPLAY,
        connectionState = ConnectionState.CONNECTED,
        isWfdCapable = true,
        deviceTypeLabel = "Display",
      )
    }

    val first = displays.firstOrNull()
    val firstRes = first?.mode?.let { "${it.physicalWidth}×${it.physicalHeight}" }
    _hardwareStatus.update {
      it.copy(
        connectedDisplayId = first?.displayId,
        connectedDisplayName = first?.name,
        connectedDisplayResolution = firstRes,
      )
    }

    runCatching {
      val selected = mediaRouter?.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_VIDEO)
      if (selected != null && selected != mediaRouter?.defaultRoute) {
        val routeId = "route_${selected.name}"
        if (!displayDongles.containsKey(routeId) && selected.presentationDisplay != null) {
          displayDongles[routeId] = DiscoveredDongle(
            id = routeId,
            name = selected.name.toString(),
            address = selected.description?.toString() ?: "Cast",
            protocol = DiscoveryProtocol.SYSTEM_DISPLAY,
            category = DongleCategory.WIRELESS_DISPLAY,
            connectionState = ConnectionState.CONNECTED,
            isWfdCapable = true,
            deviceTypeLabel = "Display",
          )
        }
      }
    }

    emitCombinedDongles()
  }

  private fun emitCombinedDongles() {
    val combined = buildList {
      addAll(displayDongles.values)
      addAll(p2pPeers.values)
      addAll(mdnsDongles.values)
    }.sortedWith(
      compareByDescending<DiscoveredDongle> { it.connectionState == ConnectionState.CONNECTED }
        .thenByDescending { it.connectionState == ConnectionState.CONNECTING }
        .thenByDescending { it.isWfdCapable }
        .thenBy { it.name.lowercase() }
    )
    _discoveredDongles.value = combined
  }

  private fun isLikelyDongleService(serviceName: String?): Boolean {
    val lower = serviceName.orEmpty().lowercase()
    return listOf(
      "anycast", "ezcast", "mirascreen", "miracast", "chromecast",
      "cast", "display", "hdmi", "tv", "roku", "fire", "dongle", "dlna",
    ).any { lower.contains(it) }
  }

  private fun buildInitialHardwareStatus(): HardwareStatus {
    return HardwareStatus(
      isWifiEnabled = runCatching { wifiManager?.isWifiEnabled == true }.getOrDefault(false),
      isWifiP2pSupported = wifiP2pManager != null &&
        appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT),
      isWifiP2pEnabled = false,
      hasScanPermission = hasScanPermission(),
    )
  }

  fun release() {
    stopScan()
    if (receiversRegistered) {
      runCatching { appContext.unregisterReceiver(p2pReceiver) }
      receiversRegistered = false
    }
    runCatching { displayManager?.unregisterDisplayListener(displayListener) }
    scope.cancel()
  }
}
