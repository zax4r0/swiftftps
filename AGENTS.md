# AGENTS.md

## UI Design & Code Quality Contract

This project strictly follows the shared specification in `my-designs`:
- Design System: `../my-designs/android.md`
- Code Quality & Architecture: `../my-designs/code-quality.md`

### Mandatory Rules (Do Not Violate)
0. **Guidance, Not Rigid Mockups:** The HTML studies and Hero/FloatingTabs examples in `my-designs` are **directional guidance**, not final screens to copy verbatim. Always design around each screen's real task with cleaner hierarchy — use Hero/FloatingTabs *only* where they genuinely help.
1. **Material 3 Expressive Native:** Use `MaterialExpressiveTheme`, `MotionScheme.expressive()`, `MaterialShapes`, `Icons.Rounded.*` / `Icons.AutoMirrored.Rounded.*`, downloadable `Roboto Flex` + `Roboto Mono`.
2. **Tonal Separation — Zero Boxy Borders:** Never add `1.dp` `outlineVariant` borders to `ConnectedGroup` rows, Hero cards, or normal status pills. Use `surfaceContainerLow` + `3.dp` gaps + `24.dp` outer / `6.dp` inner corners.
3. **Exact Spacing Tokens:** Use `AppSpacing` (`16.dp` screen gutter, `24.dp` section gap, `20.dp` below hero/tabs, `16×14.dp` row padding, `40.dp` icon well, `48.dp` min touch target, `56.dp` primary action). No arbitrary dp literals.
4. **TopAppBar & Hero Discipline:** Max 1 borderless status pill in TopAppBar. Hero detail pill must stay 1 short line (`48.dp` bottom reserve above floating tabs). Derive hero badge color from theme (`tertiaryContainer` / `status.warningContainer`), never hardcoded `#FFE096`. Floating tab capsule uses `surfaceContainerHigh` + `4.dp` shadow in dark mode.
5. **Restrained Status Badges:** Do not put green `SAFE` pills on every normal toggle row. Show compact badges only for `Caution`, `High Risk`, or non-default states.
6. **File-Size Limit:** Target `120–260` lines/file. Soft ceiling `350` lines. **Hard max `400` lines** — split screens into `ui/screens/<feature>/{Screen,Sections,Dialogs,State,ViewModel}.kt` and services into engine/receiver/notification helpers.
7. **Canonical `ui/theme/` & `ui/components/`:** Keep `Color.kt`, `Fonts.kt`, `Motion.kt`, `Shapes.kt`, `Spacing.kt`, `Type.kt`, `Theme.kt` separate and identical in structure across all apps.
8. **Compose & Comments:** Use `@Immutable` state, `collectAsStateWithLifecycle()`, `key` + `contentType` in lazy lists, `LocalReducedMotion`, and `WindowInsets.safeDrawing` once at root `Scaffold`. Add concise KDoc on public components/states/workarounds; inline comments explain *why*, never *what*.
9. **Adaptive Icons:** Always ship 3-layer `VectorDrawable` icons (`background`, `foreground`, API 33+ `evenOdd` `monochrome`) — never raster PNG mipmaps.
10. **Verify Before Done:** Run `./gradlew testDebugUnitTest assembleDebug` and visually check Light, Dark, AMOLED, `200%` font scale, RTL, and bottom-scroll clearance.

### Architecture Boundaries
- Keep FTP/FTPS protocol (`protocol/`), SAF provider (`saf/`), and foreground service (`service/`) behavior unchanged during UI/design refactors.

## `zax4r0-suite` & Hand-in-Hand Integration
- **Shared library:** `dev.zax4r0.suite:suite-ipc:1.0.0` (MIT repo [`zax4r0/zax4r0-suite`](https://github.com/zax4r0/zax4r0-suite), published to `mavenLocal()` and JitPack `v1.0.0`). Also available for future adoption: `suite-ui`, `suite-updater`.
- **Security model:** Explicit package-targeted broadcasts gated by `dev.zax4r0.suite.permission.IPC` (`protectionLevel="signature"`), sharing the global debug+release key (`~/.gradle/init.d/zax4r0-release-signing.gradle`).
- **This app's role (Producer + SAF Backup Target):**
  - `FtpsServerService.kt` acquires `HoldFlags.ACTIVE_STREAM` (`holdId = "ftps-server"`) after `ftps.start()` succeeds, renews its TTL while `activeClients > 0 || delta > 0L`, and releases it idempotently in `stopServer()` / `onDestroy()`.
  - `SwiftFtpsDocumentsProvider` (`authority = "dev.zax4r0.swiftftps.documents"`, system-protected `MANAGE_DOCUMENTS`) mounts remote FTPS as a native SAF External SSD tree so sibling apps like `ShizuCallRecorder` can pick it as a persisted recording folder.
  - *Future hook:* `ShizuCallRecorder` already emits `SuiteContract.Actions.RECORDING_FINISHED` with the saved recording URI (even when post-call notifications are disabled) — add a receiver here if auto-upload backup is desired.
- **Toolchain & device notes:** Baseline: Gradle `9.9.3`, AGP `9.1.0`, Kotlin `2.3.0` (built-in), `compileSdk 37`, `compose-bom 2026.12.00`, `material3 1.5.0`. Always install on `--user 0` (never Private Space `user 10`).
