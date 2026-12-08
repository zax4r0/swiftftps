package dev.zax4r0.swiftftps.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedFilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zax4r0.swiftftps.data.AppRepository
import dev.zax4r0.swiftftps.protocol.FtpsServer
import dev.zax4r0.swiftftps.protocol.ServerConfig
import dev.zax4r0.swiftftps.service.FtpsServerService
import java.security.SecureRandom

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ServerScreen(repo: AppRepository) {
    val context = LocalContext.current
    val config by repo.serverConfig.collectAsStateWithLifecycle()
    val state by repo.serverState.collectAsStateWithLifecycle()
    val pendingPairing by repo.pendingPairing.collectAsStateWithLifecycle()

    var portText by remember(config.port) { mutableStateOf(config.port.toString()) }
    var username by remember(config.username) { mutableStateOf(config.username) }
    var password by remember(config.password) { mutableStateOf(config.password) }
    var rootPath by remember(config.rootPath) { mutableStateOf(config.rootPath) }
    var readOnly by remember(config.readOnly) { mutableStateOf(config.readOnly) }
    var showPassword by remember { mutableStateOf(false) }

    val hasStoragePermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else true

    val pm = remember { context.getSystemService(Context.POWER_SERVICE) as PowerManager }
    val batteryUnrestricted = pm.isIgnoringBatteryOptimizations(context.packageName)

    val heroBg by animateColorAsState(
        targetValue = if (state.isRunning) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        label = "ServerHeroBg",
    )
    val heroFg by animateColorAsState(
        targetValue = if (state.isRunning) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        label = "ServerHeroFg",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 0. Incoming 1-Tap Pairing Request Card
        pendingPairing?.let { req ->
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "1-Tap Pairing Request",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = "${req.deviceName} (${req.remoteIp}) wants to pair over TLS 1.3 and mount this phone's storage.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Button(
                            onClick = { repo.respondToPairing(true) },
                            shape = RoundedCornerShape(100.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Approve")
                        }
                        FilledTonalButton(
                            onClick = { repo.respondToPairing(false) },
                            shape = RoundedCornerShape(100.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Deny")
                        }
                    }
                }
            }
        }

        // 1. Expressive Hero Card
        Card(
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = heroBg, contentColor = heroFg),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (state.isRunning) "FTPS Server Live" else "FTPS Server Idle",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            text = if (state.isRunning) {
                                "Strict TLS 1.3 • Plaintext FTP blocked"
                            } else {
                                "Share this phone's storage securely over LAN"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = heroFg.copy(alpha = 0.8f),
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(100.dp),
                        color = if (state.isRunning) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            modifier = Modifier
                                .padding(12.dp)
                                .size(26.dp),
                            tint = if (state.isRunning) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }

                if (state.isRunning) {
                    val primaryIp = state.addresses.firstOrNull()
                        ?: FtpsServer.getLocalIpv4Addresses().firstOrNull()
                        ?: "No Wi-Fi IP"
                    val url = "ftps://${config.username}@$primaryIp:${state.port}"

                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = url,
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { copyText(context, "FTPS URL", url) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy URL")
                            }
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MetricPill("Clients", "${state.activeClients}")
                        MetricPill("Speed", FtpsServerService.formatSpeed(state.speedBytesPerSec))
                        MetricPill("Streamed", formatBytes(state.bytesTransferred))
                    }
                }

                if (state.error != null) {
                    Text(
                        text = state.error ?: "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Button(
                    onClick = {
                        if (state.isRunning) {
                            FtpsServerService.stop(context)
                        } else {
                            val parsedPort = portText.toIntOrNull()?.coerceIn(1024, 65535) ?: 2121
                            if (password.isBlank()) {
                                Toast.makeText(context, "Password cannot be empty", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            repo.saveServerConfig(
                                ServerConfig(
                                    port = parsedPort,
                                    username = username.trim().ifBlank { "swift" },
                                    password = password,
                                    rootPath = rootPath.trim().ifBlank { "/storage/emulated/0" },
                                    readOnly = readOnly,
                                )
                            )
                            FtpsServerService.start(context)
                        }
                    },
                    shape = RoundedCornerShape(100.dp),
                    contentPadding = PaddingValues(vertical = 16.dp),
                    colors = if (state.isRunning) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        )
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = if (state.isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (state.isRunning) "Stop FTPS Server" else "Start Secure FTPS Server",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }

        // 2. Permissions & Background Readiness (prevents Doze/network throttling!)
        if (!hasStoragePermission || !batteryUnrestricted) {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Recommended for Full-Speed Background Streaming",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (!hasStoragePermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            FilledTonalButton(
                                onClick = {
                                    val i = Intent(
                                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                        Uri.parse("package:${context.packageName}"),
                                    )
                                    context.startActivity(i)
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Folder, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("All Files Access")
                            }
                        }
                        if (!batteryUnrestricted) {
                            FilledTonalButton(
                                onClick = {
                                    val i = Intent(
                                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                        Uri.parse("package:${context.packageName}"),
                                    )
                                    context.startActivity(i)
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.BatteryChargingFull, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Unrestricted")
                            }
                        }
                    }
                }
            }
        }

        // 3. TLS Certificate Fingerprint Card
        if (state.certFingerprint.isNotEmpty()) {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Security,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "TLS ECDSA-P256 Fingerprint (SHA-256)",
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        IconButton(
                            onClick = { copyText(context, "TLS Fingerprint", state.certFingerprint) }
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy fingerprint")
                        }
                    }
                    Text(
                        text = state.certFingerprint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 4. Server Configuration Card
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Server Settings",
                    style = MaterialTheme.typography.titleLarge,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                        label = { Text("Port") },
                        singleLine = true,
                        enabled = !state.isRunning,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.weight(0.38f),
                    )
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Username") },
                        singleLine = true,
                        enabled = !state.isRunning,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.weight(0.62f),
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password (required)") },
                        singleLine = true,
                        enabled = !state.isRunning,
                        visualTransformation = if (showPassword) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Toggle password",
                                )
                            }
                        },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalIconButton(
                        enabled = !state.isRunning,
                        onClick = {
                            val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
                            val rnd = SecureRandom()
                            password = (1..10).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
                        },
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Regenerate password")
                    }
                    FilledTonalIconButton(
                        onClick = { copyText(context, "FTPS Password", password) },
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy password")
                    }
                }

                OutlinedTextField(
                    value = rootPath,
                    onValueChange = { rootPath = it },
                    label = { Text("Shared Root Directory") },
                    singleLine = true,
                    enabled = !state.isRunning,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(
                        "Internal Storage" to "/storage/emulated/0",
                        "Download" to "/storage/emulated/0/Download",
                        "Movies" to "/storage/emulated/0/Movies",
                        "DCIM" to "/storage/emulated/0/DCIM",
                    ).forEach { (label, path) ->
                        ElevatedFilterChip(
                            selected = rootPath == path,
                            enabled = !state.isRunning,
                            onClick = { rootPath = path },
                            label = { Text(label) },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Read-Only Mode", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Allow streaming & downloads only; block deletes/uploads",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = readOnly,
                        enabled = !state.isRunning,
                        onCheckedChange = { readOnly = it },
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun MetricPill(label: String, value: String) {
    Surface(
        shape = RoundedCornerShape(100.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
            )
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
