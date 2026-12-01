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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetSocketAddress
import java.net.Socket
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
  private var connectTimeoutJob: Job? = null
  private var receiversRegistered = false
  private var mediaRouterRegistered = false

  private val p2pPeers = ConcurrentHashMap<String, DiscoveredDongle>()
  private val mdnsServicesByHost = ConcurrentHashMap<String, DiscoveredDongle>()
  private val systemRoutesByKey = ConcurrentHashMap<String, DiscoveredDongle>()
  private val liveMediaRoutes = ConcurrentHashMap<String, MediaRouter.RouteInfo>()
  private val activeDiscoveryListeners = mutableListOf<NsdManager.DiscoveryListener>()

  private val resolveQueue = Channel<NsdServiceInfo>(Channel.UNLIMITED)
  private var resolveWorkerJob: Job? = null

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
    override fun onDisplayAdded(displayId: Int) = refreshSystemRoutesAndDisplays()
    override fun onDisplayRemoved(displayId: Int) = refreshSystemRoutesAndDisplays()
    override fun onDisplayChanged(displayId: Int) = refreshSystemRoutesAndDisplays()
  }

  private val mediaRouterCallback = object : MediaRouter.SimpleCallback() {
    override fun onRouteAdded(router: MediaRouter, info: MediaRouter.RouteInfo) {
      refreshSystemRoutesAndDisplays()
    }

    override fun onRouteRemoved(router: MediaRouter, info: MediaRouter.RouteInfo) {
      refreshSystemRoutesAndDisplays()
    }

    override fun onRouteChanged(router: MediaRouter, info: MediaRouter.RouteInfo) {
      refreshSystemRoutesAndDisplays()
    }

    override fun onRouteSelected(router: MediaRouter, type: Int, info: MediaRouter.RouteInfo) {
      refreshSystemRoutesAndDisplays()
    }

    override fun onRouteUnselected(router: MediaRouter, type: Int, info: MediaRouter.RouteInfo) {
      refreshSystemRoutesAndDisplays()
    }
  }

  init {
    initializeHardware()
    startResolveWorker()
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
    refreshSystemRoutesAndDisplays()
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

  private fun startResolveWorker() {
    resolveWorkerJob = scope.launch {
      for (serviceInfo in resolveQueue) {
        resolveSingleNsdService(serviceInfo)
      }
    }
  }

  fun startScan() {
    refreshPermissionAndWifiState()
    stopMdnsDiscovery()
    scanTimeoutJob?.cancel()

    _isScanning.value = true
    _lastScanTimestamp.value = System.currentTimeMillis()
    _statusEvent.value = null

    // Trigger system MediaRouter live-video active discovery (system Miracast & Cast routes)
    runCatching {
      if (mediaRouterRegistered) {
        mediaRouter?.removeCallback(mediaRouterCallback)
      }
      mediaRouter?.addCallback(
        MediaRouter.ROUTE_TYPE_LIVE_VIDEO,
        mediaRouterCallback,
        MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN,
      )
      mediaRouterRegistered = true
    }

    refreshSystemRoutesAndDisplays()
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
              if (reason == WifiP2pManager.BUSY) {
                wifiP2pManager?.stopPeerDiscovery(channel, null)
              }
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
    if (mediaRouterRegistered) {
      runCatching { mediaRouter?.removeCallback(mediaRouterCallback) }
      mediaRouterRegistered = false
    }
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
    connectTimeoutJob?.cancel()

    // 1. If this device has a real live MediaRouter route (OS Wireless Display / Cast route), select it directly!
    val routeKey = dongle.systemRouteId ?: findMatchingMediaRouteKey(dongle.name)
    val routeInfo = routeKey?.let { liveMediaRoutes[it] }
    val router = mediaRouter
    if (routeInfo != null && router != null) {
      val selected = runCatching {
        router.selectRoute(MediaRouter.ROUTE_TYPE_LIVE_VIDEO, routeInfo)
        true
      }.getOrDefault(false)
      if (selected) {
        _statusEvent.value = StatusEvent(R.string.msg_pairing_sent, dongle.displayName)
        refreshSystemRoutesAndDisplays()
        if (dongle.protocol != DiscoveryProtocol.WIFI_P2P) {
          return
        }
      }
    }

    when (dongle.protocol) {
      DiscoveryProtocol.WIFI_P2P -> {
        val mac = dongle.p2pAddress ?: dongle.address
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

        val normMac = mac.trim().uppercase()
        p2pPeers[normMac]?.let {
          p2pPeers[normMac] = it.copy(connectionState = ConnectionState.CONNECTING)
          emitCombinedDongles()
        }

        val config = WifiP2pConfig().apply {
          deviceAddress = mac
          wps.setup = WpsInfo.PBC
          groupOwnerIntent = 0
        }

        attemptWifiP2pConnect(manager, channel, config, normMac, dongle.displayName, allowRetryOnBusy = true)
      }

      DiscoveryProtocol.MDNS_CAST -> {
        val host = dongle.hostAddress
        val port = dongle.port
        if (host.isNullOrBlank() || port == null) {
          _statusEvent.value = StatusEvent(R.string.msg_connect_failed, dongle.displayName)
          return
        }

        mdnsServicesByHost[host]?.let {
          mdnsServicesByHost[host] = it.copy(connectionState = ConnectionState.CONNECTING)
          emitCombinedDongles()
        }

        scope.launch {
          val reachable = withContext(Dispatchers.IO) {
            isTcpReachable(host, port, timeoutMs = 3_500)
          }
          if (!reachable) {
            mdnsServicesByHost[host]?.let {
              mdnsServicesByHost[host] = it.copy(connectionState = ConnectionState.FAILED)
              emitCombinedDongles()
            }
            _statusEvent.value = StatusEvent(R.string.msg_unreachable, dongle.displayName)
            return@launch
          }

          val webPortalUp = withContext(Dispatchers.IO) {
            when (port) {
              80, 8080, 443 -> true
              else -> isTcpReachable(host, 80, timeoutMs = 1_200)
            }
          }

          mdnsServicesByHost[host]?.let {
            mdnsServicesByHost[host] = it.copy(
              connectionState = ConnectionState.CONNECTED,
              hasWebPortal = webPortalUp,
            )
            emitCombinedDongles()
          }
          _statusEvent.value = StatusEvent(R.string.msg_connected_real, dongle.displayName)
        }
      }

      DiscoveryProtocol.SYSTEM_DISPLAY -> {
        // Already handled via MediaRouter route selection above, or open OS Cast settings if needed
        if (routeInfo == null) {
          openSystemCastSettings(appContext)
        }
      }
    }
  }

  @SuppressLint("MissingPermission")
  private fun attemptWifiP2pConnect(
    manager: WifiP2pManager,
    channel: WifiP2pManager.Channel,
    config: WifiP2pConfig,
    normMac: String,
    displayName: String,
    allowRetryOnBusy: Boolean,
  ) {
    try {
      manager.connect(
        channel,
        config,
        object : WifiP2pManager.ActionListener {
          override fun onSuccess() {
            _statusEvent.value = StatusEvent(R.string.msg_pairing_sent, displayName)
            connectTimeoutJob?.cancel()
            connectTimeoutJob = scope.launch {
              delay(25_000L)
              val current = p2pPeers[normMac]
              if (current != null && current.connectionState == ConnectionState.CONNECTING) {
                runCatching { manager.cancelConnect(channel, null) }
                p2pPeers[normMac] = current.copy(connectionState = ConnectionState.FAILED)
                emitCombinedDongles()
                _statusEvent.value = StatusEvent(R.string.msg_connect_timeout, displayName)
              }
            }
            requestP2pConnectionDetails()
            requestP2pPeers()
          }

          override fun onFailure(reason: Int) {
            if (reason == WifiP2pManager.BUSY && allowRetryOnBusy) {
              manager.cancelConnect(
                channel,
                object : WifiP2pManager.ActionListener {
                  override fun onSuccess() {
                    attemptWifiP2pConnect(manager, channel, config, normMac, displayName, allowRetryOnBusy = false)
                  }

                  override fun onFailure(cancelReason: Int) {
                    markP2pFailed(normMac, displayName)
                  }
                },
              )
            } else {
              markP2pFailed(normMac, displayName)
            }
          }
        },
      )
    } catch (_: SecurityException) {
      _statusEvent.value = StatusEvent(R.string.msg_permission_required)
    }
  }

  private fun markP2pFailed(normMac: String, displayName: String) {
    p2pPeers[normMac]?.let {
      p2pPeers[normMac] = it.copy(connectionState = ConnectionState.FAILED)
      emitCombinedDongles()
    }
    _statusEvent.value = StatusEvent(R.string.msg_connect_failed, displayName)
  }

  fun disconnectDongle(dongle: DiscoveredDongle? = null) {
    connectTimeoutJob?.cancel()

    // Reset MediaRouter to phone's default route if currently routing to a wireless display
    runCatching {
      mediaRouter?.let { router ->
        val selected = router.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_VIDEO)
        if (selected != null && selected != router.defaultRoute) {
          router.selectRoute(MediaRouter.ROUTE_TYPE_LIVE_VIDEO, router.defaultRoute)
        }
      }
    }

    val manager = wifiP2pManager
    val channel = p2pChannel
    if (manager != null && channel != null && hasScanPermission()) {
      runCatching {
        manager.cancelConnect(channel, null)
        manager.removeGroup(
          channel,
          object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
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

    if (dongle?.hostAddress != null) {
      mdnsServicesByHost[dongle.hostAddress]?.let {
        mdnsServicesByHost[dongle.hostAddress] = it.copy(connectionState = ConnectionState.AVAILABLE)
      }
    } else {
      mdnsServicesByHost.entries.forEach { (host, value) ->
        if (value.connectionState == ConnectionState.CONNECTED || value.connectionState == ConnectionState.CONNECTING) {
          mdnsServicesByHost[host] = value.copy(connectionState = ConnectionState.AVAILABLE)
        }
      }
    }

    _statusEvent.value = StatusEvent(R.string.msg_disconnected)
    refreshSystemRoutesAndDisplays()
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
        val incomingMacs = HashSet<String>()
        peerList.deviceList.forEach { device ->
          val normMac = device.deviceAddress.orEmpty().trim().uppercase()
          if (normMac.isNotEmpty()) {
            val mapped = mapP2pDevice(device, normMac)
            incomingMacs.add(normMac)
            p2pPeers[normMac] = mapped
          }
        }
        p2pPeers.keys.filterNot { incomingMacs.contains(it) }.forEach { stale ->
          p2pPeers.remove(stale)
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
        if (formed && !groupIp.isNullOrBlank()) {
          connectTimeoutJob?.cancel()
          // Check if Group Owner exposes a Miracast/Dongle web portal (common on AnyCast/EZCast)
          scope.launch {
            val portalAvailable = withContext(Dispatchers.IO) {
              isTcpReachable(groupIp, 80, timeoutMs = 1_200)
            }
            p2pPeers.entries.forEach { (mac, peer) ->
              if (peer.connectionState == ConnectionState.CONNECTED) {
                p2pPeers[mac] = peer.copy(
                  hostAddress = groupIp,
                  hasWebPortal = portalAvailable,
                )
              }
            }
            emitCombinedDongles()
          }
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

  private fun mapP2pDevice(device: WifiP2pDevice, normMac: String): DiscoveredDongle {
    val wfdEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      runCatching { device.wfdInfo?.isEnabled == true }.getOrDefault(false)
    } else {
      false
    }

    val primaryType = device.primaryDeviceType.orEmpty().trim()
    val rawName = cleanDeviceName(device.deviceName.orEmpty())
    val nameLower = rawName.lowercase()

    // Official WFA WPS Device Category codes:
    // 1 = Computer, 3 = Printer, 7 = Displays (TV/Projector/Monitor), 8 = Multimedia/Dongle, 10 = Telephone
    val wpsCategory = primaryType.substringBefore("-").toIntOrNull()
    val wpsSubCategory = primaryType.substringAfterLast("-").toIntOrNull()

    val isPhoneOrPc = wpsCategory == 10 || wpsCategory == 1 || wpsCategory == 3 || wpsCategory == 6
    val looksLikeTvName = listOf("tv", "bravia", "webos", "tizen", "hisense", "tcl", "lg ", "samsung")
      .any { nameLower.contains(it) }
    val looksLikeDongleName = listOf(
      "miracast", "anycast", "ezcast", "mirascreen", "screenbeam",
      "dongle", "mira", "hdmi", "projector", "display", "cast", "roku", "fire",
    ).any { nameLower.contains(it) }

    val category = when {
      wpsCategory == 10 -> DongleCategory.PHONE
      wpsCategory == 1 -> DongleCategory.COMPUTER
      wpsCategory == 7 && wpsSubCategory == 1 -> DongleCategory.SMART_TV
      wpsCategory == 7 -> DongleCategory.WIRELESS_DISPLAY
      wpsCategory == 8 -> DongleCategory.MIRACAST_DONGLE
      wfdEnabled && looksLikeTvName -> DongleCategory.SMART_TV
      wfdEnabled -> DongleCategory.MIRACAST_DONGLE
      !isPhoneOrPc && looksLikeTvName -> DongleCategory.SMART_TV
      !isPhoneOrPc && looksLikeDongleName -> DongleCategory.MIRACAST_DONGLE
      else -> DongleCategory.PHONE
    }

    val isMiracastDisplay = wfdEnabled || wpsCategory == 7 || wpsCategory == 8 ||
      (!isPhoneOrPc && (looksLikeTvName || looksLikeDongleName))

    val state = when (device.status) {
      WifiP2pDevice.CONNECTED -> ConnectionState.CONNECTED
      WifiP2pDevice.INVITED -> ConnectionState.CONNECTING
      WifiP2pDevice.FAILED -> ConnectionState.FAILED
      else -> ConnectionState.AVAILABLE
    }

    val displayLabel = rawName.ifBlank {
      "Miracast (${normMac.takeLast(5)})"
    }

    return DiscoveredDongle(
      id = "p2p_$normMac",
      name = displayLabel,
      address = normMac,
      p2pAddress = normMac,
      protocol = DiscoveryProtocol.WIFI_P2P,
      category = category,
      connectionState = state,
      isWfdCapable = isMiracastDisplay,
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

    // Only real display & cast discovery protocols (no noisy _http._tcp.)
    val serviceTypes = listOf(
      "_googlecast._tcp.",
      "_airplay._tcp.",
      "_display._tcp.",
    )

    serviceTypes.forEach { serviceType ->
      val listener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(regType: String) {}
        override fun onDiscoveryStopped(serviceType: String) {}
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}

        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
          resolveQueue.trySend(serviceInfo)
        }

        override fun onServiceLost(serviceInfo: NsdServiceInfo) {
          val lostName = normalizeNameKey(serviceInfo.serviceName.orEmpty())
          val keysToRemove = mdnsServicesByHost.entries
            .filter { normalizeNameKey(it.value.name) == lostName }
            .map { it.key }
          if (keysToRemove.isNotEmpty()) {
            keysToRemove.forEach { mdnsServicesByHost.remove(it) }
            emitCombinedDongles()
          }
        }
      }

      runCatching {
        manager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
        activeDiscoveryListeners.add(listener)
      }
    }
  }

  @Suppress("DEPRECATION")
  private suspend fun resolveSingleNsdService(serviceInfo: NsdServiceInfo) {
    val manager = nsdManager ?: return
    val deferred = CompletableDeferred<NsdServiceInfo?>()

    runCatching {
      manager.resolveService(
        serviceInfo,
        object : NsdManager.ResolveListener {
          override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
            if (!deferred.isCompleted) deferred.complete(null)
          }

          override fun onServiceResolved(resolved: NsdServiceInfo) {
            if (!deferred.isCompleted) deferred.complete(resolved)
          }
        },
      )
    }.onFailure {
      if (!deferred.isCompleted) deferred.complete(null)
    }

    val resolved = withTimeoutOrNull(3_500L) { deferred.await() } ?: return
    val host = resolved.host?.hostAddress ?: return
    val typeStr = resolved.serviceType.orEmpty().lowercase()

    val attrs = resolved.attributes
    val fnAttr = attrs["fn"]?.let { String(it, Charsets.UTF_8).trim() }?.takeIf { it.isNotBlank() }
    val mdAttr = attrs["md"]?.let { String(it, Charsets.UTF_8).trim() }?.takeIf { it.isNotBlank() }
    val modelAttr = attrs["model"]?.let { String(it, Charsets.UTF_8).trim() }?.takeIf { it.isNotBlank() }
    val caAttr = attrs["ca"]?.let { String(it, Charsets.UTF_8).trim().toIntOrNull() }

    val cleanedServiceName = cleanDeviceName(resolved.serviceName.orEmpty())
    val friendlyName = fnAttr ?: cleanedServiceName.ifBlank { "Cast ($host)" }
    val modelName = mdAttr ?: modelAttr

    val isAudioOnlyCast = typeStr.contains("googlecast") && run {
      val noVideoBit = caAttr != null && (caAttr and 0x01) == 0
      val modelLower = modelName.orEmpty().lowercase()
      noVideoBit || modelLower.contains("mini") || modelLower.contains("nest audio") || modelLower.contains("google home")
    }

    val category = when {
      isAudioOnlyCast -> DongleCategory.AUDIO_SPEAKER
      typeStr.contains("googlecast") -> DongleCategory.CAST_RECEIVER
      friendlyName.lowercase().contains("tv") -> DongleCategory.SMART_TV
      typeStr.contains("display") -> DongleCategory.MIRACAST_DONGLE
      else -> DongleCategory.CAST_RECEIVER
    }

    val existing = mdnsServicesByHost[host]
    // Merge by host IP: prefer Google Cast friendly name/port over generic AirPlay if both exist on same IP
    val preferIncomingName = existing == null || fnAttr != null || typeStr.contains("googlecast")
    val resolvedName = if (preferIncomingName) friendlyName else existing!!.name
    val resolvedModel = modelName ?: existing?.modelName
    val resolvedCategory = if (existing == null || typeStr.contains("googlecast")) category else existing.category
    val resolvedPort = if (existing == null || typeStr.contains("googlecast")) resolved.port else (existing.port ?: resolved.port)

    mdnsServicesByHost[host] = DiscoveredDongle(
      id = "host_$host",
      name = resolvedName,
      modelName = resolvedModel,
      address = "$host:$resolvedPort",
      protocol = DiscoveryProtocol.MDNS_CAST,
      category = resolvedCategory,
      connectionState = existing?.connectionState ?: ConnectionState.AVAILABLE,
      isWfdCapable = typeStr.contains("display") || (existing?.isWfdCapable == true),
      port = resolvedPort,
      hostAddress = host,
      hasWebPortal = resolvedPort == 80 || resolvedPort == 8080,
    )
    emitCombinedDongles()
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

  private fun refreshSystemRoutesAndDisplays() {
    systemRoutesByKey.clear()
    liveMediaRoutes.clear()

    val displays = runCatching {
      displayManager?.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
    }.getOrNull().orEmpty()

    displays.forEach { display ->
      val mode = display.mode
      val resolution = "${mode.physicalWidth}×${mode.physicalHeight}"
      val name = cleanDeviceName(display.name).ifBlank { "Wireless Display ${display.displayId}" }
      val key = normalizeNameKey(name)
      systemRoutesByKey[key] = DiscoveredDongle(
        id = "display_${display.displayId}",
        name = name,
        modelName = resolution,
        address = resolution,
        protocol = DiscoveryProtocol.SYSTEM_DISPLAY,
        category = DongleCategory.WIRELESS_DISPLAY,
        connectionState = ConnectionState.CONNECTED,
        isWfdCapable = true,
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

    // Enumerate system MediaRouter live video routes (Miracast / Wireless Displays)
    runCatching {
      val router = mediaRouter ?: return@runCatching
      val selectedRoute = router.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_VIDEO)
      val count = router.routeCount
      for (i in 0 until count) {
        val route = router.getRouteAt(i)
        if (route == router.defaultRoute) continue
        if ((route.supportedTypes and MediaRouter.ROUTE_TYPE_LIVE_VIDEO) == 0) continue

        val routeName = cleanDeviceName(route.getName(appContext)?.toString().orEmpty())
        if (routeName.isBlank()) continue
        val key = normalizeNameKey(routeName)
        liveMediaRoutes[key] = route

        val isSelected = route == selectedRoute || route.presentationDisplay != null
        val state = when {
          isSelected -> ConnectionState.CONNECTED
          route.isConnecting -> ConnectionState.CONNECTING
          route.isEnabled -> ConnectionState.AVAILABLE
          else -> continue
        }

        val existing = systemRoutesByKey[key]
        systemRoutesByKey[key] = DiscoveredDongle(
          id = existing?.id ?: "route_$key",
          name = routeName,
          modelName = route.description?.toString()?.takeIf { it.isNotBlank() } ?: existing?.modelName,
          address = existing?.address ?: "Wireless Display",
          protocol = DiscoveryProtocol.SYSTEM_DISPLAY,
          category = if (routeName.lowercase().contains("tv")) DongleCategory.SMART_TV else DongleCategory.WIRELESS_DISPLAY,
          connectionState = if (existing?.connectionState == ConnectionState.CONNECTED) ConnectionState.CONNECTED else state,
          isWfdCapable = true,
          systemRouteId = key,
        )
      }
    }

    emitCombinedDongles()
  }

  private fun findMatchingMediaRouteKey(name: String): String? {
    val key = normalizeNameKey(name)
    return if (liveMediaRoutes.containsKey(key)) key else null
  }

  private fun emitCombinedDongles() {
    // Merge across System Routes, Wi-Fi Direct, and mDNS by normalized device name to prevent duplicates
    val mergedByName = LinkedHashMap<String, DiscoveredDongle>()

    fun insertOrMerge(incoming: DiscoveredDongle) {
      val nameKey = normalizeNameKey(incoming.name)
      val existing = mergedByName[nameKey]
      if (existing == null) {
        mergedByName[nameKey] = incoming
      } else {
        // Merge capabilities & keep the richest state/info without duplicating the card!
        val bestState = when {
          existing.connectionState == ConnectionState.CONNECTED || incoming.connectionState == ConnectionState.CONNECTED -> ConnectionState.CONNECTED
          existing.connectionState == ConnectionState.CONNECTING || incoming.connectionState == ConnectionState.CONNECTING -> ConnectionState.CONNECTING
          else -> existing.connectionState
        }
        val bestCategory = if (existing.category.isDisplayOrDongle) existing.category else incoming.category
        mergedByName[nameKey] = existing.copy(
          modelName = existing.modelName ?: incoming.modelName,
          category = bestCategory,
          connectionState = bestState,
          isWfdCapable = existing.isWfdCapable || incoming.isWfdCapable,
          hostAddress = existing.hostAddress ?: incoming.hostAddress,
          port = existing.port ?: incoming.port,
          p2pAddress = existing.p2pAddress ?: incoming.p2pAddress,
          systemRouteId = existing.systemRouteId ?: incoming.systemRouteId,
          hasWebPortal = existing.hasWebPortal || incoming.hasWebPortal,
        )
      }
    }

    systemRoutesByKey.values.forEach(::insertOrMerge)
    p2pPeers.values.forEach(::insertOrMerge)
    mdnsServicesByHost.values.forEach(::insertOrMerge)

    val combined = mergedByName.values.sortedWith(
      compareByDescending<DiscoveredDongle> { it.connectionState == ConnectionState.CONNECTED }
        .thenByDescending { it.connectionState == ConnectionState.CONNECTING }
        .thenByDescending { it.category.isDisplayOrDongle }
        .thenByDescending { it.isWfdCapable }
        .thenBy { it.name.lowercase() }
    )
    _discoveredDongles.value = combined
  }

  private fun cleanDeviceName(raw: String): String {
    var s = raw.trim()
    // Strip AirPlay MAC prefix like "A1B2C3D4E5F6@Living Room TV"
    s = s.replace(Regex("^[0-9A-Fa-f]{12}@"), "")
    // Strip Wi-Fi Direct auto-generated prefix like "DIRECT-xy-"
    s = s.replace(Regex("^DIRECT-[A-Za-z0-9]{2}-"), "")
    return s.trim()
  }

  private fun normalizeNameKey(raw: String): String {
    return cleanDeviceName(raw)
      .lowercase()
      .replace(Regex("\\[tv\\]"), "")
      .replace(Regex("[^a-z0-9\\u0600-\\u06FF]+"), "")
  }

  private fun isTcpReachable(host: String, port: Int, timeoutMs: Int): Boolean {
    return runCatching {
      Socket().use { socket ->
        socket.connect(InetSocketAddress(host, port), timeoutMs)
        true
      }
    }.getOrDefault(false)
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
    connectTimeoutJob?.cancel()
    resolveWorkerJob?.cancel()
    resolveQueue.close()
    if (receiversRegistered) {
      runCatching { appContext.unregisterReceiver(p2pReceiver) }
      receiversRegistered = false
    }
    runCatching { displayManager?.unregisterDisplayListener(displayListener) }
    scope.cancel()
  }
}
