package dev.zax4r0.swiftftps.ui.screens.server

import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import dev.zax4r0.swiftftps.protocol.ServerConfig
import dev.zax4r0.swiftftps.protocol.ServerState
import dev.zax4r0.swiftftps.service.FtpsServerService
import dev.zax4r0.swiftftps.ui.components.CopyDetail
import dev.zax4r0.swiftftps.ui.components.SharingSheet
import dev.zax4r0.swiftftps.ui.components.connectedItemShape
import dev.zax4r0.swiftftps.ui.components.copyText
import dev.zax4r0.swiftftps.ui.components.formatBytes
import dev.zax4r0.swiftftps.ui.theme.AppSpacing
import dev.zax4r0.swiftftps.ui.theme.SwiftFtpsThemeTokens
import java.security.SecureRandom

/** Bottom sheet selecting read-only vs read-and-write client access for the shared folder. */
@Composable
internal fun AccessModeSheet(
    readOnly: Boolean,
    canEdit: Boolean,
    onDismiss: () -> Unit,
    onSelect: (Boolean) -> Unit,
) {
    SharingSheet("Device access", onDismiss) {
        Text(
            "Choose what connected devices can do.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.ConnectedGap)) {
            val options = listOf(true to "Read only", false to "Read and write")
            options.forEachIndexed { index, (optionReadOnly, label) ->
                val selected = readOnly == optionReadOnly
                Surface(
                    onClick = { onSelect(optionReadOnly) },
                    enabled = canEdit,
                    shape = connectedItemShape(index, options.size),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(AppSpacing.RowPaddingVertical),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.ItemGap),
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Text(label, style = MaterialTheme.typography.bodyLargeEmphasized)
                    }
                }
            }
        }
    }
}

/** Bottom sheet displaying/editing FTPS server port, credentials, and TLS certificate fingerprint. */
@Composable
internal fun ServerDetailsSheet(
    config: ServerConfig,
    state: ServerState,
    canEdit: Boolean,
    onDismiss: () -> Unit,
    onSave: (Int, String, String) -> Unit,
) {
    val context = LocalContext.current
    var port by remember(config.port) { mutableStateOf(config.port.toString()) }
    var username by remember(config.username) { mutableStateOf(config.username) }
    var password by remember(config.password) { mutableStateOf(config.password) }
    var showPassword by remember { mutableStateOf(false) }
    val parsedPort = port.toIntOrNull()
    val fieldShape = MaterialTheme.shapes.medium

    SharingSheet("Server details", onDismiss) {
        if (state.isRunning) {
            state.addresses.firstOrNull()?.let { address ->
                CopyDetail("Server address", "ftps://${config.username}@$address:${state.port}")
            }
            Surface(
                shape = fieldShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "${state.activeClients} connected · ${FtpsServerService.formatSpeed(state.speedBytesPerSec)} · ${formatBytes(state.bytesTransferred)} transferred",
                    modifier = Modifier.padding(horizontal = AppSpacing.RowPaddingHorizontal, vertical = AppSpacing.ItemGap),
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
            shape = fieldShape,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("Username") },
            singleLine = true,
            readOnly = !canEdit,
            textStyle = SwiftFtpsThemeTokens.text.mono,
            shape = fieldShape,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password") },
            readOnly = !canEdit,
            singleLine = true,
            textStyle = SwiftFtpsThemeTokens.text.mono,
            shape = fieldShape,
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
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.InlineGap)) {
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
                onClick = { parsedPort?.let { onSave(it, username.trim().ifBlank { "swift" }, password) } },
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

/** Blocking approval dialog displayed when a nearby device requests 1-tap pairing. */
@Composable
internal fun PairingRequestDialog(
    deviceName: String,
    remoteIp: String,
    onApprove: () -> Unit,
    onDeny: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = {},
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text("Allow this device to pair?", style = MaterialTheme.typography.titleLargeEmphasized)
        },
        text = {
            Text(
                "$deviceName ($remoteIp) wants to access your shared folder.",
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            Button(onClick = onApprove, shape = CircleShape) {
                Text("Approve")
            }
        },
        dismissButton = {
            TextButton(onClick = onDeny, shape = CircleShape) {
                Text("Deny")
            }
        },
    )
}
