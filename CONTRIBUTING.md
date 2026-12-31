# Contributing to SwiftFTPS

Thank you for your interest in contributing to **SwiftFTPS**! Bug reports, feature ideas, protocol hardening, UI polish, documentation improvements, and pull requests are all welcome.

Please note that this project follows a [Code of Conduct](CODE_OF_CONDUCT.md). By participating, you agree to uphold it.

---

## Getting Started

### Prerequisites

- **JDK 17** (Temurin / OpenJDK 17)
- **Android SDK** with Platform API 37 (compileSdk 37, targetSdk 36, minSdk 26)
- **Android Studio** (or command-line Gradle via `./gradlew`)

### Clone & Build

```bash
git clone https://github.com/zax4r0/swiftftps.git
cd swiftftps
./gradlew testDebugUnitTest assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

---

## Project Layout

```text
app/src/main/java/dev/zax4r0/swiftftps/
├── crypto/     # ECDSA P-256 cert generation, TLS 1.3 config, TOFU trust manager
├── data/       # AppRepository (persisted config, TOFU pins, mount/server state)
├── protocol/   # Explicit FTPS server/client, SAF DocumentTreeStorage, NSD discovery
├── saf/        # Android DocumentsProvider + seekable ProxyFileDescriptor
├── service/    # Foreground FTPS server service (WakeLock, WifiLock, notifications)
└── ui/         # Jetpack Compose Material 3 Expressive + Monet screens & theme
```

---

## Making Changes

1. **Fork** the repository and create a branch from `main` (e.g., `fix/saf-seek-edge-case` or `feat/monet-polish`).
2. **Keep changes focused**: avoid unrelated refactoring or reformatting in the same PR.
3. **Preserve security invariants**:
   - Never allow plaintext FTP authentication (`USER`/`PASS` without `AUTH TLS`) or unencrypted data channels (`PROT C`).
   - Keep TOFU certificate pinning enforced on the client.
   - Keep scoped SAF permissions — do not request broad `MANAGE_EXTERNAL_STORAGE`.
4. **Respect Monet & Material 3**:
   - Avoid hardcoded hex colors in Compose UI components; derive colors from `MaterialTheme.colorScheme` so Android 12+ wallpaper dynamic colors work seamlessly in both light and dark modes.
5. **Run checks locally** before opening a PR:
   ```bash
   ./gradlew testDebugUnitTest assembleDebug
   ```

---

## Submitting a Pull Request

- Use the provided PR template and describe **what** changed, **why**, and **how you tested it**.
- Include screenshots (light & dark / Monet) for any UI changes.
- Reference related issues (e.g., `Closes #12`).

---

## Reporting Issues

- For bugs, use the **Bug Report** issue template and include your Android version, device model, and steps to reproduce.
- For security vulnerabilities, **do not** open a public issue — see [SECURITY.md](SECURITY.md) instead.
