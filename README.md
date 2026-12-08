# SwiftFTPS

Android FTPS server and client with TLS 1.3, LAN discovery, and a SAF storage mount.

## GitHub release updates

Open **Settings → Check for updates** to compare the installed version with the latest stable GitHub release. Tap the APK download and open it in Android to install the update. On version 1.0.1, use the APK from [GitHub Releases](https://github.com/zax4r0/swiftftps/releases/latest) if the old updater stalls at the install permission screen.

To publish a new version, increment `versionCode` and `versionName` and push a matching `v<versionName>` tag. The tag workflow builds and publishes the APK using the repository's signing secrets. Android requires the same signing certificate for an upgrade.

## Build

```sh
./gradlew assembleDebug
```
