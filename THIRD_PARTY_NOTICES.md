# Third-Party Notices & Open-Source Credits

SwiftFTPS is made possible by the following open-source projects, libraries, and standards. We are grateful to all their authors and maintainers.

---

## Runtime & Build Dependencies

### Jetpack Compose & AndroidX
- **Components**:
  - `androidx.compose:compose-bom`
  - `androidx.compose.ui:ui`, `ui-graphics`, `ui-tooling-preview`, `ui-text-google-fonts`
  - `androidx.compose.animation:animation`
  - `androidx.compose.material3:material3` (Material 3 Expressive & Material You / Monet dynamic color)
  - `androidx.compose.material:material-icons-extended`
  - `androidx.graphics:graphics-shapes` (`MaterialShapes` rounded polygons & morphing)
  - `androidx.core:core-ktx`
  - `androidx.activity:activity-compose`
  - `androidx.lifecycle:lifecycle-runtime-ktx`, `lifecycle-runtime-compose`
- **Copyright**: Copyright © The Android Open Source Project
- **License**: [Apache License, Version 2.0](https://www.apache.org/licenses/LICENSE-2.0)
- **Project**: https://developer.android.com/jetpack/compose

### The Legion of the Bouncy Castle
- **Components**:
  - `org.bouncycastle:bcpkix-jdk18on`
  - `org.bouncycastle:bcprov-jdk18on`
- **Usage**: On-device ECDSA P-256 (`secp256r1`) X.509 certificate generation for the FTPS server.
- **Copyright**: Copyright © 2000–2026 The Legion of the Bouncy Castle Inc.
- **License**: [Bouncy Castle License (MIT-style)](https://www.bouncycastle.org/about/license/)
- **Project**: https://www.bouncycastle.org/

### Kotlin & Kotlinx Coroutines
- **Components**:
  - Kotlin Standard Library & Compose Compiler Plugin (`org.jetbrains.kotlin.plugin.compose`)
  - `org.jetbrains.kotlinx:kotlinx-coroutines-android`
- **Copyright**: Copyright © 2010–2026 JetBrains s.r.o. and Kotlin Programming Language contributors
- **License**: [Apache License, Version 2.0](https://www.apache.org/licenses/LICENSE-2.0)
- **Project**: https://kotlinlang.org/

### JUnit 4 (Test Dependency)
- **Component**: `junit:junit`
- **Usage**: Automated loopback TLS 1.3 FTPS protocol and pairing tests.
- **Copyright**: Copyright © JUnit Contributors
- **License**: [Eclipse Public License 1.0](https://www.eclipse.org/legal/epl-v10.html)
- **Project**: https://junit.org/junit4/

### Gradle & Android Gradle Plugin (Build Tooling)
- **Components**: Gradle Wrapper & `com.android.application`
- **License**: [Apache License, Version 2.0](https://www.apache.org/licenses/LICENSE-2.0)
- **Projects**: https://gradle.org/ and https://developer.android.com/build

---

### Google Fonts (Roboto Flex & Roboto Mono)
- **Usage**: Downloadable expressive UI (`Roboto Flex`) and monospace (`Roboto Mono`) fonts requested via Google Play Services (`com.google.android.gms.fonts`), with zero bundled `.ttf` binaries.
- **License**: [SIL Open Font License 1.1](https://scripts.sil.org/OFL)
- **Project**: https://fonts.google.com/

## Standards & Design Systems

- **[`zax4r0/my-designs`](https://github.com/zax4r0/my-designs)** — Personal Android Material 3 Expressive design system specification (`android.md`), floating tabs treatment, and `cookie12-template` adaptive icon geometry.
- **Material Design 3 (Material You / Monet & Expressive)** — Google Material Design guidelines and Compose Material 3 dynamic color system.
- **RFC 4217** — Securing FTP with TLS (Explicit FTPS: `AUTH TLS`, `PBSZ 0`, `PROT P`).
- **RFC 3659** — Extensions to FTP (`MLSD`, `MLST`, `SIZE`, `MDTM`, `REST`).
- **RFC 2428** — FTP Extensions for IPv6 and NATs (`EPSV`).
- **Android Storage Access Framework (SAF)** & **Network Service Discovery (NSD / mDNS)** — Android Open Source Project platform APIs.
