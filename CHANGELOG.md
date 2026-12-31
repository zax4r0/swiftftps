# Changelog

All notable changes to **SwiftFTPS** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

---

## [Unreleased]

### Added
- **Material 3 Expressive Redesign (`zax4r0/my-designs`)**: Layered landscape hero cards, overlapping `FloatingTabs` capsule (`Share`, `Devices`, `Settings`) with RTL-aware `fastSpatialSpec()` pill indicator and large-text fallback, connected preference rows (`24 dp` outer / `6 dp` inner corners, `3 dp` gaps) with morphing `42 dp` icon wells, full-row toggleable switches, and press-responsive `56 dp` expressive action footers.
- **Modern Monet (Material You) Dynamic Color & AMOLED Black**: Automatic wallpaper-derived light and dark color schemes on Android 12+ (`API 31+`) with `#1660A5` blue-seed fallback, fixed semantic status colors (`success`, `warning`, `error`), live palette preview, Dynamic Color toggle, and true-black **AMOLED black** dark mode override.
- **Expressive Status Shapes, Typography & Live Reduced Motion**: Semantic `StatusPill` combining fixed colors, `MaterialShapes` polygons (`Cookie12Sided`, `Triangle`, `Burst`), and `Icons.Rounded.*`; downloadable **Roboto Flex** and **Roboto Mono** fonts via Play Services (zero bundled `.ttf` binaries); live `ANIMATOR_DURATION_SCALE` reduced-motion observer; and wavy indeterminate progress indicators.
- **Cookie12 Adaptive Launcher Icon (`ic_launcher` & `ic_launcher_round`)**: `108 × 108 dp` three-layer adaptive icon following `my-designs §8.8` with `#D3E4FF` background, `61.8 dp` 12-petal scalloped badge, and single compound `evenOdd` monochrome layer for Android 13+ themed launchers.
- **Monet Splash Screen (Android 12+)**: Uses `@android:color/system_neutral1_*` and `@android:color/system_accent1_*` tokens with the Cookie12 dual-chevron brand mark.
- **In-App Open-Source Credits & License Sheet**: Accessible under **Settings → About & open-source credits**.
- **Open-Source Project Documentation**: Added `LICENSE` (MIT), `THIRD_PARTY_NOTICES.md`, `CONTRIBUTING.md`, `CODE_OF_CONDUCT.md`, `SECURITY.md`, `CHANGELOG.md`, GitHub issue/PR templates, and a comprehensive `README.md`.
- **CI Unit Test Execution**: GitHub Actions workflow now runs `./gradlew testDebugUnitTest` alongside `./gradlew assembleDebug`.

### Changed
- Standardized exclusively on `Icons.Rounded.*` and `Icons.AutoMirrored.Rounded.*` across all screens.
- Replaced all hardcoded hex colors in Compose UI components with reactive Material 3 tonal surface and accent roles plus fixed semantic status locals.
- Synchronized edge-to-edge status bar and navigation bar icon contrast dynamically with light/dark theme overrides.
- Preserved independent scroll state across tabs and upgraded dialogs/bottom sheets to `28 dp` `surfaceContainerHigh` surfaces with pill actions.
- Added `android:roundIcon="@mipmap/ic_launcher_round"` in `AndroidManifest.xml`.

---

## [1.1.0] - 2026-12-09

### Added
- Redesigned Material 3 Expressive UI with scalloped hero cards, grouped settings rows, and bottom sheets.
- Mounted FTPS client storage natively as an **External SSD** in Android's Storage Access Framework (SAF) with capacity reporting (`XDSK`), search, and eject support.
- Scoped folder sharing backed by Android `DocumentTreeStorage` (`ACTION_OPEN_DOCUMENT_TREE`).
- Signed release APKs via GitHub Actions for seamless OTA upgrades.

### Changed
- Kept the FTPS foreground service active after task dismissal from Recents (`stopWithTask="false"`).

---

## [1.0.1] - 2026-12-09

### Added
- Initial release of SwiftFTPS Android FTPS server & client.
- Mandatory Explicit FTPS over TLS 1.3 (`AUTH TLS`, `PBSZ 0`, `PROT P`) with ECDSA P-256 certificates and TOFU pinning.
- Zero-config LAN discovery via Android NSD (`_ftps._tcp.`) and 1-tap encrypted `XPAIR` pairing.
- Seekable random-access SAF streaming (`ProxyFileDescriptor`) tuned for high-bitrate video playback.
- In-app GitHub Releases update checker.
