# MiraLink

> **A clean, bilingual (English & Arabic RTL) Android utility to discover and connect to Miracast, Wi-Fi Direct, and local-network wireless display dongles.**

![Platform](https://img.shields.io/badge/Platform-Android%207.0%2B%20(API%2024%2B)-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
![Material 3](https://img.shields.io/badge/Design-Material%203-0B57D0)
![Languages](https://img.shields.io/badge/Languages-English%20%7C%20%D8%A7%D9%84%D8%B9%D8%B1%D8%A8%D9%8A%D8%A9%20(RTL)-2DD4BF)

---

## Features

- **Multi-Protocol Dongle Discovery**
  - **Miracast / Wi-Fi Direct (`WifiP2pManager`)**: Scans nearby Wi-Fi Direct receivers and WFD-capable sinks, initiates pairing (`WifiP2pConfig`), and manages active P2P group links.
  - **Local Network Cast (`NsdManager`)**: Discovers mDNS display receivers (`_display._tcp.`, `_googlecast._tcp.`, `_airplay._tcp.`, and dongle web setup portals on `_http._tcp.`).
  - **System Displays (`DisplayManager` & `MediaRouter`)**: Detects active wireless presentation displays and provides an interactive `Presentation` display test card.
- **Simple One-Screen UI**: Single-screen Material 3 layout with an animated radar hero card, inline permission/Wi-Fi readiness checks, and one-tap **Connect** / **Mirror Screen** / **Disconnect** controls.
- **Bilingual with Instant RTL Switching**: Full **English** and **Arabic (`العربية`)** localization with live layout mirroring (`LayoutDirection.Rtl`), persisted across launches.
- **Saved & Pinned Receivers**: Pin favorite dongles, assign custom nicknames (e.g., *"Living Room TV"*), and remember preferences locally with Jetpack DataStore.
- **Quick System Handoff**: One-tap shortcuts to Android's **System Cast / Wireless Display** settings, Wi-Fi panel, and dongle HTTP setup portals.

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| **UI** | Jetpack Compose + Material 3 + Edge-to-Edge |
| **Architecture** | MVVM (`AndroidViewModel`, `StateFlow`) + Repository Pattern |
| **Connectivity APIs** | `WifiP2pManager`, `NsdManager`, `DisplayManager`, `MediaRouter` |
| **Persistence** | Jetpack DataStore (`preferencesDataStore`) |
| **Typography** | Space Grotesk, Plus Jakarta Sans, JetBrains Mono (bundled `.ttf`) |
| **Build & CI** | Gradle 9.3.1 (Kotlin DSL), Java 21, GitHub Actions |

---

## Permissions

MiraLink requests only the minimum runtime permissions needed for nearby dongle discovery:

- **Android 13+ (API 33+)**: `NEARBY_WIFI_DEVICES` with `android:usesPermissionFlags="neverForLocation"`
- **Android 12 and below (API ≤ 32)**: `ACCESS_FINE_LOCATION` (`maxSdkVersion="32"`) as required by legacy Wi-Fi Direct APIs
- **Normal Permissions**: `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`, `ACCESS_NETWORK_STATE`, `CHANGE_NETWORK_STATE`, `CHANGE_WIFI_MULTICAST_STATE`, `INTERNET`

---

## Project Structure

```text
app/src/main/
├── java/com/example/
│   ├── MainActivity.kt
│   ├── data/
│   │   ├── DongleDiscoveryRepository.kt   # WifiP2pManager, NsdManager, DisplayManager & MediaRouter
│   │   └── DonglePreferencesRepository.kt # DataStore settings & saved dongles
│   ├── model/
│   │   └── DongleModels.kt                # State, protocol, and settings models
│   └── ui/
│       ├── LocalizedStrings.kt            # Runtime Arabic/English & RTL provider
│       ├── MiraLinkApp.kt                 # Root scaffold, top bar & guide sheet
│       ├── MiraLinkViewModel.kt           # Unified discovery & preferences StateFlow
│       ├── components/DongleComponents.kt # Hero card, device cards & modal sheets
│       ├── screens/DiscoverScreen.kt      # Main discovery & connection screen
│       └── theme/                         # Midnight Cobalt & Signal Cyan Material 3 theme
└── res/
    ├── values/strings.xml                 # English strings
    └── values-ar/strings.xml              # Arabic strings
```

---

## Building the APK

### Local Build

```bash
gradle assembleDebug
```

The debug APK will be generated at:
`app/build/outputs/apk/debug/app-debug.apk`

### Unit Tests

```bash
gradle :app:testDebugUnitTest --tests "com.example.DongleModelsTest"
```

### GitHub Actions CI

This repository includes `.github/workflows/build.yml`, which automatically runs on pushes/PRs to `main` or `master` (and manually via **Run workflow**):
1. Sets up **JDK 21** and **Gradle 9.3.1**.
2. Prepares `debug.keystore` from `debug.keystore.base64`.
3. Builds the debug APK (`assembleDebug`) and runs unit tests.
4. Uploads `MiraLink-debug-apk` as a downloadable build artifact.

---

## Note on Android Screen Mirroring

Android restricts system-wide Miracast RTSP screen encoding (`WifiDisplay`) to privileged system settings. MiraLink handles nearby discovery, Wi-Fi Direct pairing, dongle portal access, and external display detection, then gives you a one-tap **Mirror Screen / عرض الشاشة** button to jump straight into Android's Cast picker.
