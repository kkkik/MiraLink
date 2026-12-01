package com.example.ui

import android.app.Presentation
import android.content.Context
import android.os.Bundle
import android.view.Display
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.model.AppLanguage
import com.example.ui.components.GuideAndSettingsSheet
import com.example.ui.screens.DiscoverScreen
import com.example.ui.theme.MiraLinkTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MiraLinkApp(
  viewModel: MiraLinkViewModel = viewModel(),
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val statusEvent by viewModel.statusEvent.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }

  var presentationActive by remember { mutableStateOf(false) }
  var showGuideSheet by remember { mutableStateOf(false) }

  val activeLocale = remember(uiState.settings.language, context.resources.configuration) {
    resolveLocale(uiState.settings.language, context.resources)
  }
  val localizedResources = remember(activeLocale) {
    createLocalizedResources(context, activeLocale)
  }
  val layoutDirection = remember(activeLocale) {
    isRtlLocale(activeLocale)
  }

  val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
    onResult = { granted -> viewModel.onPermissionResult(granted) },
  )

  val requestNearbyPermission = {
    permissionLauncher.launch(viewModel.requiredScanPermission())
  }

  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    viewModel.refreshHardwareState()
  }

  LaunchedEffect(statusEvent, localizedResources) {
    val event = statusEvent ?: return@LaunchedEffect
    val msg = if (event.arg != null) {
      localizedResources.getString(event.resId, event.arg)
    } else {
      localizedResources.getString(event.resId)
    }
    snackbarHostState.showSnackbar(msg)
    viewModel.clearStatusEvent()
  }

  DisposableEffect(presentationActive, uiState.hardwareStatus.connectedDisplayId) {
    var activePresentation: MiraLinkTestPresentation? = null
    if (presentationActive) {
      val display = viewModel.getActivePresentationDisplay()
      if (display != null) {
        activePresentation = MiraLinkTestPresentation(context, display).apply {
          runCatching { show() }
        }
      }
    }
    onDispose {
      runCatching { activePresentation?.dismiss() }
    }
  }

  CompositionLocalProvider(
    LocalAppResources provides localizedResources,
    LocalLayoutDirection provides layoutDirection,
  ) {
    MiraLinkTheme(dynamicColor = false) {
      Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
          TopAppBar(
            title = {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Rounded.Cast,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text = appString(R.string.app_name),
                  style = MaterialTheme.typography.titleLarge,
                  fontWeight = FontWeight.Bold,
                )
              }
            },
            actions = {
              val nextLang = if (activeLocale.language.equals("ar", ignoreCase = true)) {
                AppLanguage.ENGLISH
              } else {
                AppLanguage.ARABIC
              }
              FilledTonalButton(
                onClick = { viewModel.setAppLanguage(nextLang) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("language_toggle_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Translate,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(appString(R.string.lang_toggle_label))
              }

              IconButton(
                onClick = { showGuideSheet = true },
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("guide_settings_button"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.HelpOutline,
                  contentDescription = appString(R.string.cd_help_guide),
                )
              }
            },
            colors = TopAppBarDefaults.topAppBarColors(
              containerColor = MaterialTheme.colorScheme.background,
            ),
          )
        },
      ) { innerPadding ->
        DiscoverScreen(
          uiState = uiState,
          onStartScan = {
            if (!uiState.hardwareStatus.hasScanPermission) {
              requestNearbyPermission()
            }
            viewModel.startScan()
          },
          onStopScan = viewModel::stopScan,
          onRequestPermission = requestNearbyPermission,
          onEnableWifi = { viewModel.openWifiPanel(context) },
          onOpenCastSettings = { viewModel.openSystemCastSettings(context) },
          onConnectDongle = viewModel::connectToDongle,
          onDisconnectDongle = viewModel::disconnectDongle,
          onTogglePin = viewModel::togglePinDongle,
          onSaveAlias = { dongle, alias ->
            viewModel.renameDongle(
              id = dongle.id,
              originalName = dongle.name,
              address = dongle.address,
              protocolName = dongle.protocol.name,
              newAlias = alias,
            )
          },
          onForgetSavedDongle = viewModel::forgetSavedDongle,
          onOpenPortal = { url -> viewModel.openDongleWebPortal(context, url) },
          onTestPresentation = { presentationActive = !presentationActive },
          modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding),
        )
      }

      if (showGuideSheet) {
        GuideAndSettingsSheet(
          uiState = uiState,
          onDismiss = { showGuideSheet = false },
          onOpenCastSettings = { viewModel.openSystemCastSettings(context) },
          onOpenWifiPanel = { viewModel.openWifiPanel(context) },
          onRequestPermission = requestNearbyPermission,
          onLanguageChange = viewModel::setAppLanguage,
          onToggleAutoScan = viewModel::setAutoScanOnOpen,
          onToggleShowAllPeers = viewModel::setShowAllWifiPeers,
        )
      }
    }
  }
}

private class MiraLinkTestPresentation(
  context: Context,
  display: Display,
) : Presentation(context, display) {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val layout = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      gravity = android.view.Gravity.CENTER
      setBackgroundColor(android.graphics.Color.parseColor("#0B152E"))
      setPadding(64, 64, 64, 64)
    }
    val title = TextView(context).apply {
      text = "MiraLink"
      textSize = 32f
      setTextColor(android.graphics.Color.parseColor("#5EEAD4"))
      gravity = android.view.Gravity.CENTER
    }
    val subtitle = TextView(context).apply {
      text = "${display.name} (${display.mode.physicalWidth}×${display.mode.physicalHeight})"
      textSize = 18f
      setTextColor(android.graphics.Color.WHITE)
      gravity = android.view.Gravity.CENTER
      setPadding(0, 24, 0, 0)
    }
    layout.addView(title)
    layout.addView(subtitle)
    setContentView(layout)
  }
}
