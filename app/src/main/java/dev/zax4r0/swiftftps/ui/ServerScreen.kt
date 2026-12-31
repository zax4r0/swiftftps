package dev.zax4r0.swiftftps.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zax4r0.swiftftps.data.AppRepository
import dev.zax4r0.swiftftps.protocol.ServerConfig
import dev.zax4r0.swiftftps.protocol.ServerState
import dev.zax4r0.swiftftps.service.FtpsServerService
import dev.zax4r0.swiftftps.ui.theme.SwiftFtpsThemeTokens
import java.security.SecureRandom

private enum class SharingPanel { Access, Details }

@Composable
fun ServerScreen(
    repo: AppRepository,
    folderName: String?,
    chooseFolder: () -> Unit,
    tabs: List<String>,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    scrollState: ScrollState,
) {
    val context = LocalContext.current
    val config by repo.serverConfig.collectAsStateWithLifecycle()
    val state by repo.serverState.collectAsStateWithLifecycle()
    val pendingPairing by repo.pendingPairing.collectAsStateWithLifecycle()
    var panel by rememberSaveable { mutableStateOf<SharingPanel?>(null) }
    var starting by rememberSaveable { mutableStateOf(false) }
    val live = state.isRunning
    val hasFolder = !folderName.isNullOrBlank() && config.rootPath.startsWith("content://")
    val canEdit = !live && !starting
    val address = state.addresses.firstOrNull()

    LaunchedEffect(live, state.error) {
        if (live || state.error != null) starting = false
    }

    val heroMetric: Pair<String, String> = when {
        live && state.speedBytesPerSec > 0 -> {
            val formatted = FtpsServerService.formatSpeed(state.speedBytesPerSec)
            val parts = formatted.split(" ")
            (parts.getOrNull(0) ?: formatted) to parts.drop(1).joinToString(" ")
        }
        live -> state.activeClients.toString() to if (state.activeClients == 1) "client" else "clients"
        else -> "Offline" to ""
    }
    val heroDetail = when {
        live -> listOfNotNull(address?.let { "$it:${state.port}" } ?: "Port ${state.port}", "TLS 1.3").joinToString(" · ")
        hasFolder -> "Port ${config.port} · ${if (config.readOnly) "Read only" else "Read & write"}"
        else -> "Choose a folder to start sharing"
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
            heroVariant = HeroVariant.Share,
            label = if (live) "FTPS server online" else "FTPS server",
            metric = heroMetric.first,
            unit = heroMetric.second,
            detail = heroDetail,
            detailMonospace = live || hasFolder,
            badgeIcon = if (live) Icons.Rounded.WifiTethering else Icons.Rounded.FolderOpen,
            active = live,
            badgeShape = if (live) MaterialShapes.Sunny else MaterialShapes.Cookie12Sided,
            badgeAnimKey = live,
        )

        state.error?.let { ErrorBanner(it) }

        ConnectedGroup("Sharing settings") {
            ConnectedRow(
                icon = Icons.Rounded.Folder,
                title = "Shared folder",
                detail = folderName ?: "Choose a folder to share",
                shape = connectedItemShape(0, 3),
                enabled = canEdit,
                active = hasFolder,
                onClick = chooseFolder,
            )
            ConnectedRow(
                icon = Icons.Rounded.Shield,
                title = "Device access",
                detail = if (config.readOnly) "Read only (recommended)" else "Read and write",
                shape = connectedItemShape(1, 3),
                enabled = canEdit,
                active = !config.readOnly,
                onClick = { panel = SharingPanel.Access },
            )
            ConnectedRow(
                icon = Icons.Rounded.Settings,
                title = "Server details",
                detail = "Port ${config.port} · Credentials & TLS certificate",
                shape = connectedItemShape(2, 3),
                onClick = { panel = SharingPanel.Details },
            )
        }

        ExpressiveActionFooter(
            primaryLabel = when {
                live -> "Stop sharing"
                hasFolder -> "Start sharing"
                else -> "Choose folder"
            },
            primaryIcon = when {
                live -> Icons.Rounded.Stop
                hasFolder -> Icons.Rounded.PlayArrow
                else -> Icons.Rounded.FolderOpen
            },
            busyLabel = if (starting && !live) "Starting server…" else null,
            onPrimaryClick = {
                when {
                    live -> FtpsServerService.stop(context)
                    !hasFolder -> chooseFolder()
                    !starting -> {
                        starting = true
                        if (state.error != null) repo.updateServerState(state.copy(error = null))
                        runCatching { FtpsServerService.start(context) }.onFailure {
                            starting = false
                            repo.updateServerState(state.copy(error = it.localizedMessage ?: "Couldn’t start sharing"))
                        }
                    }
                }
            },
            secondaryIcon = if (live && address != null) Icons.Rounded.ContentCopy else Icons.Rounded.Tune,
            secondaryContentDescription = if (live && address != null) "Copy FTPS address" else "Open server details",
            onSecondaryClick = {
                if (live && address != null) {
                    copyText(context, "Server address", "ftps://${config.username}@$address:${state.port}")
                } else {
                    panel = SharingPanel.Details
                }
            },
        )
    }

    when (panel) {
        SharingPanel.Access -> SharingSheet("Device access", { panel = null }) {
            Text(
                "Choose what connected devices can do.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val options = listOf(true to "Read only", false to "Read and write")
                options.forEachIndexed { index, (readOnly, label) ->
                    val selected = config.readOnly == readOnly
                    Surface(
                        onClick = {
                            if (!repo.serverState.value.isRunning && !starting) {
                                repo.saveServerConfig(repo.serverConfig.value.copy(readOnly = readOnly))
                            }
                            panel = null
                        },
                        enabled = canEdit,
                        shape = connectedItemShape(index, options.size),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        }
        SharingPanel.Details -> ServerDetails(config, state, canEdit, onDismiss = { panel = null }) { port, user, pass ->
            if (!repo.serverState.value.isRunning && !starting) {
                repo.saveServerConfig(repo.serverConfig.value.copy(port = port, username = user, password = pass))
            }
            panel = null
        }
        null -> Unit
    }

    pendingPairing?.let { request ->
        AlertDialog(
            onDismissRequest = {},
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Allow this device to pair?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    "${request.deviceName} (${request.remoteIp}) wants to access your shared folder.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(onClick = { repo.respondToPairing(true) }, shape = CircleShape) {
                    Text("Approve")
                }
            },
            dismissButton = {
                TextButton(onClick = { repo.respondToPairing(false) }, shape = CircleShape) {
                    Text("Deny")
                }
            },
        )
    }
}

@Composable
private fun ServerDetails(
    config: ServerConfig,
    state: ServerState,
    canEdit: Boolean,
    onDismiss: () -> Unit,
    save: (Int, String, String) -> Unit,
) {
    val context = LocalContext.current
    var port by remember(config.port) { mutableStateOf(config.port.toString()) }
    var username by remember(config.username) { mutableStateOf(config.username) }
    var password by remember(config.password) { mutableStateOf(config.password) }
    var showPassword by remember { mutableStateOf(false) }
    val parsedPort = port.toIntOrNull()
    SharingSheet("Server details", onDismiss) {
        if (state.isRunning) {
            state.addresses.firstOrNull()?.let { address ->
                val url = "ftps://${config.username}@$address:${state.port}"
                CopyDetail("Server address", url)
            }
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "${state.activeClients} connected · ${FtpsServerService.formatSpeed(state.speedBytesPerSec)} · ${formatBytes(state.bytesTransferred)} transferred",
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    style = SwiftFtpsThemeTokens.text.mono,
                )
            }
        }
        OutlinedTextField(
            value = port,
            onValueChange = { port = it.filter(Char::isDigit).take(5) },
            label = { Text("Port") },
            singleLine = true,
            readOnly = !canEdit,
            textStyle = SwiftFtpsThemeTokens.text.mono,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            isError = parsedPort == null || parsedPort !in 1024..65535,
            supportingText = { Text("1024–65535") },
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("Username") },
            singleLine = true,
            readOnly = !canEdit,
            textStyle = SwiftFtpsThemeTokens.text.mono,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password") },
            readOnly = !canEdit,
            singleLine = true,
            textStyle = SwiftFtpsThemeTokens.text.mono,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = {
                IconButton(onClick = { showPassword = !showPassword }) {
                    Icon(
                        if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        if (showPassword) "Hide password" else "Show password",
                    )
                }
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = { copyText(context, "Password", password) },
                shape = CircleShape,
            ) { Text("Copy password") }
            if (canEdit) {
                TextButton(
                    onClick = {
                        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
                        val random = SecureRandom()
                        password = (1..10).map { chars[random.nextInt(chars.length)] }.joinToString("")
                    },
                    shape = CircleShape,
                ) { Text("Generate") }
            }
        }
        if (state.certFingerprint.isNotBlank()) CopyDetail("TLS certificate (SHA-256)", state.certFingerprint)
        val power = context.getSystemService(PowerManager::class.java)
        if (power?.isIgnoringBatteryOptimizations(context.packageName) == false) {
            TextButton(
                onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                        .onFailure { Toast.makeText(context, "Open battery settings for SwiftFTPS", Toast.LENGTH_LONG).show() }
                },
                shape = CircleShape,
            ) { Text("Background battery settings") }
        }
        if (canEdit) {
            Button(
                onClick = { parsedPort?.let { save(it, username.trim().ifBlank { "swift" }, password) } },
                enabled = parsedPort != null && parsedPort in 1024..65535 && password.isNotBlank(),
                shape = CircleShape,
                modifier = Modifier.align(Alignment.End),
            ) { Text("Save") }
        } else {
            Button(
                onClick = onDismiss,
                shape = CircleShape,
                modifier = Modifier.align(Alignment.End),
            ) { Text("Done") }
        }
    }
}

@Composable
internal fun CopyDetail(label: String, value: String) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text(value, style = SwiftFtpsThemeTokens.text.packageId, color = MaterialTheme.colorScheme.onSurface)
            }
            IconButton(onClick = { copyText(context, label, value) }) {
                Icon(Icons.Rounded.ContentCopy, "Copy $label")
            }
        }
    }
}

internal fun copyText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}

internal fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024))
    bytes >= 1024L -> String.format("%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
