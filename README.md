<div align="center">

# SwiftFTPS

**Fast, strictly encrypted Android FTPS server & native External SSD storage mount — built with Material You (Monet) and Jetpack Compose.**

[![Android Build](https://github.com/zax4r0/swiftftps/actions/workflows/android.yml/badge.svg)](https://github.com/zax4r0/swiftftps/actions/workflows/android.yml)
[![Latest Release](https://img.shields.io/github/v/release/zax4r0/swiftftps?sort=semver&style=flat)](https://github.com/zax4r0/swiftftps/releases/latest)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![Android API](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3DDC84?logo=android&logoColor=white)](app/build.gradle.kts)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.3%20%2B%20Compose-7F52FF?logo=kotlin&logoColor=white)](build.gradle.kts)
[![Material You](https://img.shields.io/badge/Design-Material%203%20%2B%20Monet-6750A4?logo=materialdesign&logoColor=white)](app/src/main/java/dev/zax4r0/swiftftps/ui/theme/Theme.kt)

[Features](#features) · [Architecture](#architecture) · [Security](#security-model) · [Installation](#installation) · [Quick Start](#quick-start) · [Building](#building-from-source) · [Credits](#open-source-credits--dependencies)

</div>

---

**SwiftFTPS** turns any Android device into a strict **Explicit FTPS (TLS 1.3)** file server over Wi-Fi, and lets another Android phone mount that server natively as an **External SSD** inside Android Files, VLC, MPV, MX Player, Solid Explorer, and any Storage Access Framework (SAF) document picker — with true random-access seeking for high-bitrate 4K video playback.

No cloud accounts, no plaintext FTP fallback, no invasive `MANAGE_EXTERNAL_STORAGE` permissions.

---

## Features

- **Strict Explicit FTPS (RFC 4217)** — Enforces `AUTH TLS`, `PBSZ 0`, and `PROT P` over **TLS 1.3** (with TLS 1.2 fallback). Plaintext authentication and unencrypted data channels are rejected outright.
- **Native External SSD Mount (Android SAF)** — Registers an Android `DocumentsProvider` backed by `StorageManager.openProxyFileDescriptor` with `REST <offset>` seeking, capacity reporting (`XDSK`), search, and one-tap eject.
- **Zero-Config LAN Discovery & 1-Tap Pairing** — Advertises and discovers nearby devices automatically over mDNS (`_ftps._tcp.`) via Android `NsdManager`, and pairs inside the TLS tunnel using an interactive `XPAIR` approval prompt.
- **TOFU TLS Certificate Pinning** — Generates a persistent on-device **ECDSA P-256** X.509 certificate and pins server SHA-256 fingerprints on first trust, blocking MITM certificate changes.
- **Tuned for 4K Media Streaming** — 512 KB TCP buffers, `TCP_NODELAY`, 256 KB streaming chunks, and a sticky foreground service with `WakeLock` + `WifiLock` that stays alive even after dismissing the app from Recents.
- **Modern Material 3 Expressive & Monet UI** — Follows the [`zax4r0/my-designs`](https://github.com/zax4r0/my-designs) design system with Android 12+ wallpaper dynamic color (`dynamicLightColorScheme` / `dynamicDarkColorScheme`), optional **AMOLED black** dark mode, expressive layered landscape hero cards, overlapping floating tab capsule, connected `24 dp` / `6 dp` preference rows with morphing icon wells, fixed semantic status polygons (`Cookie12Sided`, `Triangle`, `Burst`), downloadable **Roboto Flex** & **Roboto Mono** fonts, live reduced-motion accessibility, Android 13+ themed `evenOdd` monochrome Cookie12 adaptive icon, and Monet splash screen.
- **Scoped Folder Sharing** — Shares only the specific folder you select via Android's system document tree picker, defaulting to **Read-only** mode with optional **Read and write** access.
- **Built-in GitHub Release Updater** — Checks stable GitHub Releases directly from **Settings → App updates** with verified APK downloads.

---

## Architecture

```mermaid
flowchart LR
    subgraph Server["Server Phone (FTPS Host)"]
        SAF_SRC["Scoped Folder<br/>(DocumentTreeStorage)"]
        FTPS_SRV["FtpsServer<br/>(TLS 1.3 · RFC 4217)"]
        NSD_ADV["NSD Advertiser<br/>(_ftps._tcp.)"]
        SVC["Foreground Service<br/>(WakeLock + WifiLock)"]
        SAF_SRC <--> FTPS_SRV
        SVC --- FTPS_SRV
        SVC --- NSD_ADV
    end

    subgraph Client["Client Phone (External SSD Mount)"]
        NSD_SCAN["NSD Discovery"]
        FTPS_CLI["FtpsClient<br/>(TOFU Pin + XPAIR)"]
        PROXY["FtpsProxyFileDescriptor<br/>(Seekable REST + RETR)"]
        DOC["SwiftFtpsDocumentsProvider<br/>(Android SAF Root)"]
        APPS["Android Files · VLC · MPV<br/>Document Pickers"]

        NSD_SCAN -.->|"Discover host:port"| FTPS_CLI
        FTPS_CLI <--> PROXY
        PROXY <--> DOC
        DOC <--> APPS
    end

    NSD_ADV -.->|"mDNS"| NSD_SCAN
    FTPS_SRV <==>|"Encrypted Control + Data<br/>(TLS 1.3 · AUTH TLS · PROT P)"| FTPS_CLI
```

---

## Security Model

| Layer | Implementation |
| --- | --- |
| **Control Channel** | Mandatory Explicit TLS (`AUTH TLS`). Plaintext `USER` / `PASS` rejected with `534 Policy requires AUTH TLS`. |
| **Data Channel** | Mandatory encrypted passive transfers (`PBSZ 0`, `PROT P`, `EPSV` / `PASV`). Clear data rejected with `522 Policy requires PROT P`. |
| **Server Identity** | On-device **ECDSA P-256** (`secp256r1`) X.509 certificate generated via Bouncy Castle and stored in app-private PKCS#12 storage. |
| **Client Verification** | **Trust-On-First-Use (TOFU)** SHA-256 fingerprint pinning per host. Certificate mismatches abort the connection until explicitly reset. |
| **Nearby Pairing** | Encrypted `XPAIR` handshake requiring explicit Approve/Deny confirmation on the host phone (in-app dialog or notification action). |
| **Storage Isolation** | Scoped Android SAF tree URI (`ACTION_OPEN_DOCUMENT_TREE`), path traversal confinement, and read-only default. |

For vulnerability disclosures, please see [SECURITY.md](SECURITY.md).

---

## Installation

### Requirements
- **Android 8.0 Oreo (API 26)** or newer
- **Android 12+ (API 31+)** for Monet dynamic wallpaper colors
- **Android 13+ (API 33+)** for Monet themed home screen icon

### Download APK
1. Download the latest signed APK from [**GitHub Releases**](https://github.com/zax4r0/swiftftps/releases/latest).
2. Install the APK on your Android device(s).
3. Future updates can be checked inside the app under **Settings → Check for updates**.

> [!NOTE]
> Upgrading from `1.0.1`? Install the latest APK directly from [GitHub Releases](https://github.com/zax4r0/swiftftps/releases/latest) if the legacy updater stalls on the install permission screen.

---

## Quick Start

### 1. Share a folder from Phone A
1. Open **SwiftFTPS** and pick a folder during first-run setup (or under **Share → Shared folder**).
2. Optionally adjust **Device access** (**Read only** by default, or **Read and write**) and review credentials under **Server details**.
3. Tap **Start sharing**. SwiftFTPS launches a persistent foreground notification and begins advertising on Wi-Fi.

### 2. Mount Phone A as an External SSD on Phone B
1. On Phone B, open the **Devices** tab and tap **Scan devices**.
2. Tap Phone A when it appears under **Nearby**, then tap **Pair & mount**.
3. Tap **Approve** on Phone A to complete 1-tap encrypted pairing.
4. Tap **Open SSD in Files** — Phone A's shared folder is now mounted as a native External SSD across Android Files, VLC, MPV, and other apps.

### 3. Connect from a Desktop FTPS Client (Optional)
Any standard **Explicit FTPS (FTPES)** client works seamlessly:

- **FileZilla / Cyberduck / WinSCP**: Choose **FTP over explicit TLS (`FTPES`)**, enter the IP, port (`2121` by default), username (`swift`), and password from **Share → Server details**, and verify the SHA-256 certificate fingerprint.
- **`lftp` (Linux / macOS)**:
  ```bash
  lftp -u swift,<password> -e "set ftp:ssl-force true; set ftp:ssl-protect-data true; set ssl:verify-certificate no; ls" ftps://<phone-ip>:2121
  ```

---

## Monet & Material 3 Expressive Design

SwiftFTPS implements the [**`zax4r0/my-designs` Android Material 3 Expressive specification**](https://github.com/zax4r0/my-designs/blob/main/android.md) natively with Jetpack Compose:

- **Dynamic Color (API 31+) & AMOLED Black**: Automatically derives light and dark tonal palettes from your device wallpaper (`#1660A5` blue-seed fallback on API 26–30 or when disabled), with a live palette preview, Dynamic Color toggle, and true-black **AMOLED black** override in Settings.
- **Floating Tab Capsule & Landscape Hero**: Lush tonal landscape hero cards paired with an overlapping `FloatingTabs` capsule (`fastSpatialSpec()` pill indicator, RTL-aware offset, large-text `PrimaryScrollableTabRow` fallback, and independent per-tab scroll preservation).
- **Connected Surfaces & Morphing Icons**: Grouped preference rows (`24 dp` outer / `6 dp` inner corners, `3 dp` gaps), full-row `toggleable` switches whose `42 dp` icon wells smoothly round into circles, and press-responsive `56 dp` action footers.
- **Status Is Shape, Color & Icon**: Fixed semantic status colors (`success`, `warning`, `error`) paired with distinct `MaterialShapes` polygons (`Cookie12Sided`, `Triangle`, `Burst`) and rounded icons (`Icons.Rounded.*`) — never color alone.
- **Typography & Live Reduced Motion**: Downloadable **Roboto Flex** and **Roboto Mono** via Google Play Services (with zero bundled `.ttf` binaries and safe system-font fallbacks) plus a live `ANIMATOR_DURATION_SCALE` observer that flattens wavy progress bars and snaps morphs automatically.
- **Adaptive Cookie12 App Icon**: `108 × 108 dp` three-layer adaptive launcher icon (`ic_launcher` & `ic_launcher_round`) with a pastel `#D3E4FF` background, `61.8 dp` 12-petal scalloped badge inside the `66 dp` safe zone, and a single compound `evenOdd` monochrome layer for Android 13+ themed launchers.

---

## Building from Source

### Prerequisites
- **JDK 17**
- **Android SDK** (`compileSdk = 37`, `targetSdk = 36`, `minSdk = 26`)

### Commands

```bash
# Run loopback TLS 1.3 FTPS unit tests
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug
```

Debug APKs are output to `app/build/outputs/apk/debug/app-debug.apk`.

### Signed Releases
Release builds are signed via environment variables (`SIGNING_KEYSTORE_PATH`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`). Pushing a matching `v<versionName>` tag triggers the [Android CI/Release workflow](.github/workflows/android.yml) to build and attach the signed APK to a GitHub Release.

---

## Project Structure

```text
swiftftps/
├── app/src/main/java/dev/zax4r0/swiftftps/
│   ├── crypto/
│   │   └── TlsCertManager.kt           # ECDSA P-256 cert gen, TLS 1.3 config, TOFU pinning
│   ├── data/
│   │   └── AppRepository.kt            # Persisted configs, TOFU pins, server & mount state
│   ├── protocol/
│   │   ├── DocumentTreeStorage.kt      # Scoped Android SAF tree storage backend
│   │   ├── FtpsClient.kt               # Strict Explicit FTPS client + XPAIR + REST seeking
│   │   ├── FtpsModels.kt               # Server/client config, mount state, remote file models
│   │   ├── FtpsServer.kt               # High-throughput Explicit FTPS server (RFC 4217/3659)
│   │   ├── NsdDiscoveryManager.kt      # Zero-config mDNS (_ftps._tcp.) advertising & scanning
│   │   └── ServerStorage.kt            # Storage abstraction & local filesystem adapter
│   ├── saf/
│   │   ├── FtpsProxyFileDescriptor.kt  # Random-access seekable SAF file descriptor
│   │   └── SwiftFtpsDocumentsProvider.kt # Native Android External SSD DocumentsProvider
│   ├── service/
│   │   └── FtpsServerService.kt        # Sticky foreground service with WakeLock & WifiLock
│   └── ui/
│       ├── theme/Theme.kt              # Material 3 Expressive + Monet Dynamic Color engine
│       ├── MainScreen.kt               # Top-level navigation, setup flow & Monet wiring
│       ├── ServerScreen.kt             # File sharing controls, credentials & pairing dialog
│       ├── ClientScreen.kt             # Nearby discovery, manual mount & remote file browser
│       ├── SharingComponents.kt        # Monet-reactive hero, brand mark, banners & groups
│       └── UpdateScreen.kt             # Settings, Monet appearance, updater & OSS credits
└── app/src/test/java/dev/zax4r0/swiftftps/protocol/
    └── FtpsLoopbackTest.kt             # End-to-end TLS 1.3, XPAIR, TOFU & seek streaming tests
```

---

## Open-Source Credits & Dependencies

SwiftFTPS stands on the shoulders of awesome open-source software. Full notices and license attributions are available in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and inside the app under **Settings → About & open-source credits**.

| Project | Purpose | License |
| --- | --- | --- |
| [**Jetpack Compose & Material 3**](https://developer.android.com/jetpack/compose) | Declarative Android UI, Material You (Monet) dynamic color, Expressive motion, `WavyProgressIndicator` & Material Icons | Apache 2.0 |
| [**AndroidX Graphics Shapes**](https://developer.android.com/jetpack/androidx/releases/graphics) | `MaterialShapes` rounded polygons and smooth shape morphing | Apache 2.0 |
| [**Google Fonts (Roboto Flex & Mono)**](https://fonts.google.com/) | Downloadable expressive UI and monospace typography via Play Services | OFL 1.1 |
| [**AndroidX Core, Activity & Lifecycle**](https://developer.android.com/jetpack/androidx) | Edge-to-edge display, Activity Result APIs, lifecycle-aware state collection | Apache 2.0 |
| [**Kotlin & kotlinx.coroutines**](https://kotlinlang.org/) | Kotlin language runtime, Compose compiler plugin & structured concurrency | Apache 2.0 |
| [**Bouncy Castle (`bcpkix` / `bcprov`)**](https://www.bouncycastle.org/) | On-device ECDSA P-256 (`secp256r1`) X.509 certificate generation | MIT-style (Bouncy Castle) |
| [**JUnit 4**](https://junit.org/junit4/) | Automated loopback TLS 1.3 FTPS protocol & seekable streaming tests | EPL 1.0 |
| [**`zax4r0/my-designs`**](https://github.com/zax4r0/my-designs) | Material 3 Expressive Android design specification, floating tabs & Cookie12 adaptive icon template | Design Spec |

---

## Contributing & Community

- **Contributing**: See [CONTRIBUTING.md](CONTRIBUTING.md) for development guidelines and pull request expectations.
- **Code of Conduct**: Participation is governed by [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md).
- **Changelog**: See [CHANGELOG.md](CHANGELOG.md) for release history.
- **Security**: Report vulnerabilities privately per [SECURITY.md](SECURITY.md).

---

## License

SwiftFTPS is free and open-source software licensed under the **MIT License** — see [LICENSE](LICENSE) for full details.

Copyright © 2026 [zax4r0](https://github.com/zax4r0).
