package dev.zax4r0.swiftftps.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Feedback
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
private const val RELEASES_API = "https://api.github.com/repos/zax4r0/swiftftps/releases/latest"
private val stableTag = Regex("""v?[0-9]+\.[0-9]+\.[0-9]+""")
private val apkName = Regex("""[a-zA-Z0-9_.-]+\.apk""", RegexOption.IGNORE_CASE)
private val appearances = mapOf("system" to "Use device theme", "light" to "Light", "dark" to "Dark")

@Composable
fun SettingsScreen(appearance: String, onAppearance: (String) -> Unit, onReplay: () -> Unit) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val version = remember(context) {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 660.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            DestinationTitle("Settings")
            ReleaseCard(version)
            SettingsGroup("Preferences") {
                SettingsRow(Icons.Rounded.Tune, "Appearance", appearances[appearance] ?: appearances.getValue("system")) {
                    sheet = "appearance"
                }
            }
            SettingsGroup("SwiftFTPS") {
                SettingsRow(Icons.Rounded.Info, "About the app", "Project, developer and feedback") { sheet = "about" }
                SettingsRow(Icons.Rounded.PlayArrow, "First-run setup", "Choose which folder to share", onClick = onReplay)
            }
        }
    }

    when (sheet) {
        "appearance" -> SharingSheet("Appearance", onDismiss = { sheet = null }) {
            var choice by rememberSaveable(appearance) { mutableStateOf(appearance) }
            Text("Color theme", style = MaterialTheme.typography.titleMedium)
            Column(Modifier.selectableGroup()) {
                appearances.forEach { (value, label) ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(choice == value, role = Role.RadioButton) { choice = value },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(selected = choice == value, onClick = null)
                        Text(label)
                    }
                }
            }
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { sheet = null }) { Text("Cancel") }
                Button(onClick = {
                    onAppearance(choice)
                    sheet = null
                }) { Text("Save") }
            }
        }
        "about" -> SharingSheet("About SwiftFTPS", onDismiss = { sheet = null }) {
            Text("Share folders over encrypted FTPS on Wi-Fi, or browse another phone’s storage in Android Files.")
            Text("Version $version", style = MaterialTheme.typography.bodyMedium)
            Column(Modifier.clip(RoundedCornerShape(22.dp)), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SettingsRow(Icons.Rounded.Code, "Source code", "zax4r0/swiftftps") { openLink(context, REPOSITORY) }
                SettingsRow(Icons.Rounded.Person, "Developer", "@zax4r0 on GitHub") { openLink(context, DEVELOPER) }
                SettingsRow(Icons.Rounded.Feedback, "Feedback and issues", "Report a bug or suggest a feature") {
                    openLink(context, "$REPOSITORY/issues")
                }
            }
            TextButton(onClick = { sheet = null }, modifier = Modifier.align(Alignment.End)) { Text("Done") }
        }
    }
}

private data class ReleaseResult(val message: String, val tag: String? = null, val apk: String? = null)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReleaseCard(version: String) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<ReleaseResult?>(null) }
    val latest = result
    Surface(shape = RoundedCornerShape(28.dp), color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = RoundedCornerShape(50, 38, 50, 38), color = colors.primary) {
                    Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Update, null) }
                }
                Column {
                    Text("App updates", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    Text("Version $version · Stable channel", style = MaterialTheme.typography.bodyMedium)
                }
            }
            latest?.let {
                Text(it.message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyLarge)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                when {
                    checking -> Box(Modifier.width(160.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                        OperationProgress("Checking GitHub")
                    }
                    latest?.apk != null -> Button(onClick = { openLink(context, latest.apk, browser = true) }) {
                        Text("Download APK")
                        Icon(Icons.Rounded.ArrowOutward, null, Modifier.padding(start = 6.dp).size(18.dp))
                    }
                    else -> Button(onClick = {
                        if (!checking) {
                            checking = true
                            result = null
                            scope.launch {
                                try {
                                    result = withContext(Dispatchers.IO) { checkRelease(version) }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    result = ReleaseResult("Couldn’t check GitHub. Try again or open release history.")
                                } finally {
                                    checking = false
                                }
                            }
                        }
                    }) {
                        Icon(Icons.Rounded.Update, null, Modifier.size(18.dp))
                        Text(if (latest != null && latest.tag == null) "Try again" else "Check for updates", Modifier.padding(start = 8.dp))
                    }
                }
                val tag = latest?.tag
                TextButton(onClick = { openLink(context, if (tag == null) RELEASES else "$RELEASES/tag/$tag") }) {
                    Text(if (tag == null) "Release history" else "View release", color = colors.onPrimaryContainer)
                    Icon(Icons.Rounded.ArrowOutward, null, Modifier.padding(start = 4.dp).size(16.dp), tint = colors.onPrimaryContainer)
                }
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
            asset.optString("browser_download_url") == expectedUrl) {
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
