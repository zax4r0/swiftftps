package dev.zax4r0.swiftftps.ui.screens.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.zax4r0.swiftftps.ui.components.ConnectedGroup
import dev.zax4r0.swiftftps.ui.components.ConnectedRow
import dev.zax4r0.swiftftps.ui.components.ConnectedSwitchRow
import dev.zax4r0.swiftftps.ui.components.ExpressiveActionFooter
import dev.zax4r0.swiftftps.ui.components.HeroVariant
import dev.zax4r0.swiftftps.ui.components.HeroWithFloatingTabs
import dev.zax4r0.swiftftps.ui.components.StatusShapeIcon
import dev.zax4r0.swiftftps.ui.components.StatusState
import dev.zax4r0.swiftftps.ui.components.connectedItemShape
import dev.zax4r0.swiftftps.ui.theme.AppSpacing
import dev.zax4r0.swiftftps.ui.theme.isDynamicColorSupported
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

internal const val DEVELOPER_URL = "https://github.com/zax4r0"
internal const val REPOSITORY_URL = "$DEVELOPER_URL/swiftftps"
internal const val RELEASES_URL = "$REPOSITORY_URL/releases"
internal const val LICENSE_URL = "$REPOSITORY_URL/blob/main/LICENSE"
private const val RELEASES_API = "https://api.github.com/repos/zax4r0/swiftftps/releases/latest"
private val stableTag = Regex("""v?[0-9]+\.[0-9]+\.[0-9]+""")
private val apkName = Regex("""[a-zA-Z0-9_.-]+\.apk""", RegexOption.IGNORE_CASE)
internal val appearanceLabels = mapOf("system" to "Use device theme", "light" to "Light", "dark" to "Dark")

private data class ReleaseResult(val message: String, val tag: String? = null, val apk: String? = null)

/**
 * Settings tab screen covering appearance, Monet dynamic color, AMOLED mode, about/OSS credits,
 * and GitHub release checks.
 */
@Composable
fun SettingsScreen(
    appearance: String,
    dynamicColor: Boolean,
    amoledBlack: Boolean,
    isDarkTheme: Boolean,
    onAppearance: (String) -> Unit,
    onDynamicColor: (Boolean) -> Unit,
    onAmoledBlack: (Boolean) -> Unit,
    onReplay: () -> Unit,
    tabs: List<String>,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    scrollState: ScrollState,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val supportsMonet = remember { isDynamicColorSupported() }
    @Suppress("DEPRECATION") // Needed for minSdk 26 compatibility across PackageInfo reads.
    val version = remember(context) {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var releaseResult by remember { mutableStateOf<ReleaseResult?>(null) }

    val appearanceSummary = buildString {
        append(appearanceLabels[appearance] ?: appearanceLabels.getValue("system"))
        if (isDarkTheme && amoledBlack) append(" · AMOLED")
    }
    val heroDetail = releaseResult?.message
        ?: buildString {
            append("Stable · MIT")
            if (supportsMonet && dynamicColor) append(" · Monet on")
        }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(
                start = AppSpacing.ScreenHorizontal,
                end = AppSpacing.ScreenHorizontal,
                top = AppSpacing.ScreenTop,
                bottom = AppSpacing.ScreenBottom,
            ),
    ) {
        HeroWithFloatingTabs(
            tabs = tabs,
            selectedTab = selectedTab,
            onSelectTab = onSelectTab,
            heroVariant = HeroVariant.Settings,
            label = "Installed release",
            metric = "v$version",
            detail = heroDetail,
            detailMonospace = releaseResult == null,
            badgeIcon = Icons.Rounded.Palette,
            active = supportsMonet && dynamicColor,
            badgeShape = MaterialShapes.Cookie12Sided,
            badgeAnimKey = (supportsMonet && dynamicColor) to isDarkTheme,
        )
        Spacer(Modifier.height(AppSpacing.HeroToContent))

        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.SectionGap)) {
            releaseResult?.let { latest ->
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = if (latest.apk != null) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = if (latest.apk != null) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = AppSpacing.RowPaddingHorizontal,
                            vertical = AppSpacing.RowPaddingVertical,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.ItemGap),
                    ) {
                        StatusShapeIcon(
                            state = if (latest.apk != null || latest.tag != null) StatusState.Success else StatusState.Warning,
                            modifier = Modifier.size(24.dp),
                        )
                        Text(
                            text = latest.message,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            ConnectedGroup("Appearance") {
                ConnectedRow(
                    icon = Icons.Rounded.Tune,
                    title = "Theme mode",
                    detail = appearanceSummary,
                    shape = connectedItemShape(0, 3),
                    onClick = { sheet = "appearance" },
                )
                ConnectedSwitchRow(
                    icon = Icons.Rounded.Palette,
                    title = "Dynamic color (Monet)",
                    detail = if (supportsMonet) "Match your wallpaper colors" else "Requires Android 12 or newer",
                    checked = supportsMonet && dynamicColor,
                    enabled = supportsMonet,
                    shape = connectedItemShape(1, 3),
                    onCheckedChange = onDynamicColor,
                )
                ConnectedSwitchRow(
                    icon = Icons.Rounded.Contrast,
                    title = "AMOLED black",
                    detail = if (isDarkTheme) "True black surfaces in dark mode" else "Applies when dark theme is active",
                    checked = amoledBlack,
                    enabled = true,
                    shape = connectedItemShape(2, 3),
                    onCheckedChange = onAmoledBlack,
                )
            }

            ConnectedGroup("SwiftFTPS") {
                ConnectedRow(
                    icon = Icons.Rounded.Info,
                    title = "About & open-source credits",
                    detail = "Version $version · MIT License · @zax4r0",
                    shape = connectedItemShape(0, 2),
                    onClick = { sheet = "about" },
                )
                ConnectedRow(
                    icon = Icons.Rounded.PlayArrow,
                    title = "First-run setup",
                    detail = "Choose which folder to share",
                    shape = connectedItemShape(1, 2),
                    onClick = onReplay,
                )
            }

            val latest = releaseResult
            val tag = latest?.tag
            ExpressiveActionFooter(
                primaryLabel = when {
                    latest?.apk != null -> "Download APK"
                    latest != null && tag == null -> "Try again"
                    else -> "Check for updates"
                },
                primaryIcon = if (latest?.apk != null) Icons.Rounded.ArrowOutward else Icons.Rounded.Update,
                busyLabel = if (checking) "Checking GitHub…" else null,
                onPrimaryClick = {
                    if (latest?.apk != null) {
                        openLink(context, latest.apk, browser = true)
                    } else if (!checking) {
                        checking = true
                        releaseResult = null
                        scope.launch {
                            try {
                                releaseResult = withContext(Dispatchers.IO) { checkRelease(version) }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                releaseResult = ReleaseResult("Couldn’t check GitHub. Try again or open release history.")
                            } finally {
                                checking = false
                            }
                        }
                    }
                },
                secondaryIcon = Icons.Rounded.ArrowOutward,
                secondaryContentDescription = if (tag == null) "Open release history" else "View release",
                onSecondaryClick = {
                    openLink(context, if (tag == null) RELEASES_URL else "$RELEASES_URL/tag/$tag")
                },
            )
        }
    }

    when (sheet) {
        "appearance" -> AppearanceSheet(
            appearance = appearance,
            onDismiss = { sheet = null },
            onSave = { selected ->
                onAppearance(selected)
                sheet = null
            },
        )
        "about" -> AboutSheet(
            version = version,
            onDismiss = { sheet = null },
            onOpenCredits = { sheet = "credits" },
        )
        "credits" -> CreditsSheet(onBack = { sheet = "about" })
    }
}

private fun checkRelease(installed: String): ReleaseResult {
    val connection = URL(RELEASES_API).openConnection() as HttpURLConnection
    val release = try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        check(connection.responseCode == HttpURLConnection.HTTP_OK)
        JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
    } finally {
        connection.disconnect()
    }

    val tag = release.getString("tag_name")
    check(!release.getBoolean("draft") && !release.getBoolean("prerelease") && stableTag.matches(tag))
    val version = tag.removePrefix("v")
    check(stableTag.matches(installed))
    val available = version.split('.').map { it.toBigInteger() }
    val current = installed.removePrefix("v").split('.').map { it.toBigInteger() }
    val difference = available.zip(current).firstOrNull { (a, b) -> a != b }
    if (difference == null || difference.first < difference.second) {
        return ReleaseResult("You have the latest stable version.", tag)
    }

    val assets = release.getJSONArray("assets")
    for (index in 0 until assets.length()) {
        val asset = assets.getJSONObject(index)
        val name = asset.optString("name")
        val expectedUrl = "$RELEASES_URL/download/$tag/$name"
        if (apkName.matches(name) && asset.optString("state") == "uploaded" && asset.optLong("size") > 0 &&
            asset.optString("browser_download_url") == expectedUrl
        ) {
            return ReleaseResult("Version $version is available on GitHub.", tag, expectedUrl)
        }
    }
    return ReleaseResult("Version $version is available. This release has no verified APK download.", tag)
}
