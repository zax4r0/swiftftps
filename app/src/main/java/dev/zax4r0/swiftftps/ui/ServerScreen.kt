package dev.zax4r0.swiftftps.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import java.security.SecureRandom

private enum class SharingPanel { Access, Details }

@Composable
fun ServerScreen(repo: AppRepository, folderName: String?, chooseFolder: () -> Unit) {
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

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        DestinationTitle("File sharing")
        SharingHero(
            status = if (live) "Server online" else "Server offline",
            active = live,
            title = if (live) "Sharing files" else "Share this phone",
            description = if (live) listOfNotNull(address, "Port ${state.port}").joinToString(" · ")
                else "Let nearby devices browse your files over Wi-Fi.",
            artwork = Icons.Outlined.Folder,
            action = when {
                live -> "Stop sharing"
                hasFolder -> "Start sharing"
                else -> "Choose folder"
            },
            actionIcon = when {
                live -> Icons.Rounded.Stop
                hasFolder -> Icons.Rounded.PlayArrow
                else -> Icons.Outlined.Folder
            },
            busy = if (starting && !live) "Starting server…" else null,
        ) {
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
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        SettingsGroup("Sharing settings") {
            SettingsRow(Icons.Rounded.Folder, "Shared folder", folderName ?: "Choose folder", canEdit, chooseFolder)
            SettingsRow(Icons.Rounded.Shield, "Device access", if (config.readOnly) "Read only" else "Read and write", canEdit) {
                panel = SharingPanel.Access
            }
            SettingsRow(Icons.Rounded.Settings, "Server details", "Credentials and connection information") {
                panel = SharingPanel.Details
            }
        }
    }

    when (panel) {
        SharingPanel.Access -> SharingSheet("Device access", { panel = null }) {
            Text("Choose what connected devices can do.")
            listOf(true to "Read only", false to "Read and write").forEach { (readOnly, label) ->
                Surface(
                    onClick = {
                        if (!repo.serverState.value.isRunning && !starting) {
                            repo.saveServerConfig(repo.serverConfig.value.copy(readOnly = readOnly))
                        }
                        panel = null
                    },
                    enabled = canEdit, shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        RadioButton(selected = config.readOnly == readOnly, onClick = null)
                        Text(label)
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
            title = { Text("Allow this device to pair?") },
            text = { Text("${request.deviceName} (${request.remoteIp}) wants to access your shared folder.") },
            confirmButton = { Button(onClick = { repo.respondToPairing(true) }) { Text("Approve") } },
            dismissButton = { TextButton(onClick = { repo.respondToPairing(false) }) { Text("Deny") } },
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
            Text("${state.activeClients} connected · ${FtpsServerService.formatSpeed(state.speedBytesPerSec)} · ${formatBytes(state.bytesTransferred)} transferred")
        }
        OutlinedTextField(
            value = port, onValueChange = { port = it.filter(Char::isDigit).take(5) },
            label = { Text("Port") }, singleLine = true, readOnly = !canEdit,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            isError = parsedPort == null || parsedPort !in 1024..65535,
            supportingText = { Text("1024–65535") }, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username") },
            singleLine = true, readOnly = !canEdit, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            value = password, onValueChange = { password = it }, label = { Text("Password") },
            readOnly = !canEdit, singleLine = true, modifier = Modifier.fillMaxWidth(),
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = {
                IconButton(onClick = { showPassword = !showPassword }) {
                    Icon(if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        if (showPassword) "Hide password" else "Show password")
                }
            },
        )
        Row {
            TextButton(onClick = { copyText(context, "Password", password) }) { Text("Copy password") }
            if (canEdit) {
                TextButton(onClick = {
                    val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
                    val random = SecureRandom()
                    password = (1..10).map { chars[random.nextInt(chars.length)] }.joinToString("")
                }) { Text("Generate password") }
            }
        }
        if (state.certFingerprint.isNotBlank()) CopyDetail("TLS certificate (SHA-256)", state.certFingerprint)
        val power = context.getSystemService(PowerManager::class.java)
        if (power?.isIgnoringBatteryOptimizations(context.packageName) == false) {
            TextButton(onClick = {
                runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                    .onFailure { Toast.makeText(context, "Open battery settings for SwiftFTPS", Toast.LENGTH_LONG).show() }
            }) { Text("Background battery settings") }
        }
        if (canEdit) {
            Button(onClick = { parsedPort?.let { save(it, username.trim().ifBlank { "swift" }, password) } },
                enabled = parsedPort != null && parsedPort in 1024..65535 && password.isNotBlank()) { Text("Save") }
        } else {
            Button(onClick = onDismiss) { Text("Done") }
        }
    }
}

@Composable
private fun CopyDetail(label: String, value: String) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(value, style = MaterialTheme.typography.bodyMedium)
        }
        IconButton(onClick = { copyText(context, label, value) }) {
            Icon(Icons.Rounded.ContentCopy, "Copy $label")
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
