package dev.zax4r0.swiftftps.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Feedback
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.zax4r0.swiftftps.ui.theme.SwiftFtpsThemeTokens
import dev.zax4r0.swiftftps.ui.theme.isDynamicColorSupported
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val DEVELOPER = "https://github.com/zax4r0"
private const val REPOSITORY = "$DEVELOPER/swiftftps"
private const val RELEASES = "$REPOSITORY/releases"
private const val LICENSE_URL = "$REPOSITORY/blob/main/LICENSE"
private const val RELEASES_API = "https://api.github.com/repos/zax4r0/swiftftps/releases/latest"
private val stableTag = Regex("""v?[0-9]+\.[0-9]+\.[0-9]+""")
private val apkName = Regex("""[a-zA-Z0-9_.-]+\.apk""", RegexOption.IGNORE_CASE)
private val appearances = mapOf("system" to "Use device theme", "light" to "Light", "dark" to "Dark")

private data class OssCredit(val name: String, val license: String, val role: String)

private val ossCredits = listOf(
    OssCredit("Jetpack Compose & Material 3", "Apache 2.0", "Expressive UI, Monet dynamic color & motion system"),
    OssCredit("AndroidX Graphics Shapes", "Apache 2.0", "MaterialShapes polygons & smooth morphing"),
    OssCredit("Google Fonts (Roboto Flex & Mono)", "OFL 1.1", "Downloadable expressive & monospace typography"),
    OssCredit("Bouncy Castle (bcpkix / bcprov)", "MIT License", "ECDSA P-256 X.509 certificate generation"),
    OssCredit("Kotlin & kotlinx.coroutines", "Apache 2.0", "Language runtime and structured async I/O"),
    OssCredit("AndroidX Core, Activity & Lifecycle", "Apache 2.0", "Edge-to-edge UI, SAF integration & lifecycle state"),
    OssCredit("JUnit 4", "EPL 1.0", "Loopback TLS 1.3 FTPS verification tests"),
)

private data class ReleaseResult(val message: String, val tag: String? = null, val apk: String? = null)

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
    @Suppress("DEPRECATION")
    val version = remember(context) {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var releaseResult by remember { mutableStateOf<ReleaseResult?>(null) }

    val appearanceSummary = buildString {
        append(appearances[appearance] ?: appearances.getValue("system"))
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
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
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

        releaseResult?.let { latest ->
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = if (latest.apk != null) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainer,
                contentColor = if (latest.apk != null) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    StatusShapeIcon(
                        state = when {
                            latest.apk != null -> StatusState.Success
                            latest.tag != null -> StatusState.Success
                            else -> StatusState.Warning
                        },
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
                openLink(context, if (tag == null) RELEASES else "$RELEASES/tag/$tag")
            },
        )
    }

    when (sheet) {
        "appearance" -> SharingSheet("Appearance", onDismiss = { sheet = null }) {
            var choice by rememberSaveable(appearance) { mutableStateOf(appearance) }
            MonetPalettePreview()
            Text("Theme mode", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val entries = appearances.entries.toList()
                entries.forEachIndexed { index, (value, label) ->
                    val selected = choice == value
                    val itemShape = connectedItemShape(index, entries.size)
                    Surface(
                        shape = itemShape,
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(itemShape)
                            .selectable(selected, role = Role.RadioButton) { choice = value },
                    ) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { sheet = null }, shape = CircleShape) { Text("Cancel") }
                Button(
                    onClick = {
                        onAppearance(choice)
                        sheet = null
                    },
                    shape = CircleShape,
                ) { Text("Save") }
            }
        }

        "about" -> SharingSheet("About SwiftFTPS", onDismiss = { sheet = null }) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SwiftFtpsMark(Modifier.size(48.dp))
                Column {
                    Text("SwiftFTPS", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "v$version · MIT License",
                        style = SwiftFtpsThemeTokens.text.mono,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                "Open-source Android FTPS server and client with mandatory TLS 1.3, 1-tap pairing, native External SSD mounting, and Material 3 Expressive design.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                ConnectedRow(Icons.Rounded.Code, "Source code", "zax4r0/swiftftps on GitHub", connectedItemShape(0, 5)) {
                    openLink(context, REPOSITORY)
                }
                ConnectedRow(Icons.Rounded.Person, "Developer", "@zax4r0", connectedItemShape(1, 5)) {
                    openLink(context, DEVELOPER)
                }
                ConnectedRow(Icons.Rounded.Gavel, "License", "MIT License (Copyright © 2026 zax4r0)", connectedItemShape(2, 5)) {
                    openLink(context, LICENSE_URL)
                }
                ConnectedRow(Icons.Rounded.Description, "Open-source credits", "Third-party libraries and design guide", connectedItemShape(3, 5)) {
                    sheet = "credits"
                }
                ConnectedRow(Icons.Rounded.Feedback, "Feedback and issues", "Report a bug or suggest a feature", connectedItemShape(4, 5)) {
                    openLink(context, "$REPOSITORY/issues")
                }
            }
            TextButton(onClick = { sheet = null }, shape = CircleShape, modifier = Modifier.align(Alignment.End)) {
                Text("Done")
            }
        }

        "credits" -> SharingSheet("Open-source credits", onDismiss = { sheet = "about" }) {
            Text(
                "SwiftFTPS is built with open-source libraries and the zax4r0/my-designs Material 3 Expressive specification.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                ossCredits.forEachIndexed { index, credit ->
                    Surface(
                        shape = connectedItemShape(index, ossCredits.size),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(credit.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                Text(
                                    credit.license,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Text(
                                credit.role,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = { openLink(context, "$REPOSITORY/blob/main/THIRD_PARTY_NOTICES.md") },
                    shape = CircleShape,
                ) {
                    Text("Full notices")
                }
                Button(onClick = { sheet = "about" }, shape = CircleShape) { Text("Back") }
            }
        }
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
        val expectedUrl = "$RELEASES/download/$tag/$name"
        if (apkName.matches(name) && asset.optString("state") == "uploaded" && asset.optLong("size") > 0 &&
            asset.optString("browser_download_url") == expectedUrl
        ) {
            return ReleaseResult("Version $version is available on GitHub.", tag, expectedUrl)
        }
    }
    return ReleaseResult("Version $version is available. This release has no verified APK download.", tag)
}

private fun openLink(context: Context, url: String, browser: Boolean = false) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
    try {
        if (browser) {
            // Resolve a browser even when the GitHub app handles links to github.com.
            intent.selector = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER)
            try {
                context.startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
                intent.selector = null
            }
        }
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No app could open this link.", Toast.LENGTH_LONG).show()
    }
}
