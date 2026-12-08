# SwiftFTPS

Android FTPS server and client with TLS 1.3, LAN discovery, and a SAF storage mount.

## GitHub release updates

The Updates tab checks the latest GitHub Release for an APK. Tag a version (for example `v1.0.1`) and push it to run the Android release workflow; it builds the release APK and attaches it to that GitHub Release.

Android only installs an update when its signing certificate matches the installed app. Configure a stable signing key in GitHub Actions before distributing signed upgrades. Keep the keystore private and use Actions secrets; never commit signing material. Without a configured release key, CI's APK is unsigned and Android cannot install it over a signed build.

## Build

```sh
./gradlew assembleDebug
```
