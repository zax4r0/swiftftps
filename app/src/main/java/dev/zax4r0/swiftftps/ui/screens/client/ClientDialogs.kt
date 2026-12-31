package dev.zax4r0.swiftftps.ui.screens.client

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import dev.zax4r0.swiftftps.protocol.ClientProfile
import dev.zax4r0.swiftftps.protocol.DiscoveredServer
import dev.zax4r0.swiftftps.ui.components.CopyDetail
import dev.zax4r0.swiftftps.ui.components.SharingSheet
import dev.zax4r0.swiftftps.ui.components.formatBytes
import dev.zax4r0.swiftftps.ui.theme.AppSpacing
import dev.zax4r0.swiftftps.ui.theme.SwiftFtpsThemeTokens

/** Confirmation dialog before initiating 1-tap pairing with a discovered FTPS server. */
@Composable
internal fun PairConfirmDialog(
    server: DiscoveredServer,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                "Mount ${server.displayName} as External SSD?",
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
        },
        text = {
            Text(
                "The other device will ask for approval before mounting its storage as an external SSD.",
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            Button(shape = CircleShape, onClick = onConfirm) {
                Text("Pair & mount")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shape = CircleShape) {
                Text("Cancel")
            }
        },
    )
}

/** Bottom sheet displaying mounted drive capacity and pinned TLS 1.3 certificate fingerprint. */
@Composable
internal fun DriveDetailsSheet(
    profile: ClientProfile,
    availableBytes: Long?,
    capacityBytes: Long?,
    certFingerprint: String,
    onDismiss: () -> Unit,
) {
    SharingSheet("Drive & security details", onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                Modifier.padding(AppSpacing.CardPadding),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.LabelToValue),
            ) {
                Text(profile.driveTitle, style = MaterialTheme.typography.titleMediumEmphasized)
                Text("${profile.host}:${profile.port}", style = SwiftFtpsThemeTokens.text.mono)
                if (availableBytes != null && capacityBytes != null) {
                    Text(
                        "Storage: ${formatBytes(availableBytes)} free of ${formatBytes(capacityBytes)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (certFingerprint.isNotBlank()) {
            CopyDetail("Pinned TLS certificate (SHA-256)", certFingerprint)
        }
        Button(
            onClick = onDismiss,
            shape = CircleShape,
            modifier = Modifier.align(Alignment.End),
        ) {
            Text("Done")
        }
    }
}

/** Bottom sheet for manually entering FTPS host, port, username, password, and drive label. */
@Composable
internal fun ManualConnectionSheet(
    profile: ClientProfile,
    onDismiss: () -> Unit,
    connect: (ClientProfile) -> Unit,
) {
    var driveName by remember {
        mutableStateOf(if (profile.label.isNotBlank()) profile.driveTitle.removeSuffix(" SSD") else "External SSD")
    }
    var host by remember { mutableStateOf(profile.host) }
    var port by remember { mutableStateOf(profile.port.toString()) }
    var user by remember { mutableStateOf(profile.username) }
    var password by remember { mutableStateOf(profile.password) }
    var revealed by remember { mutableStateOf(false) }
    val parsedPort = port.toIntOrNull()
    val fieldShape = MaterialTheme.shapes.medium

    SharingSheet("Connect manually", onDismiss) {
        OutlinedTextField(
            driveName,
            { driveName = it },
            Modifier.fillMaxWidth(),
            label = { Text("Drive name (optional)") },
            singleLine = true,
            shape = fieldShape,
        )
        OutlinedTextField(
            host,
            { host = it },
            Modifier.fillMaxWidth(),
            label = { Text("Server IP or host") },
            textStyle = SwiftFtpsThemeTokens.text.mono,
            singleLine = true,
            shape = fieldShape,
        )
        OutlinedTextField(
            port,
            { port = it.filter(Char::isDigit).take(5) },
            Modifier.fillMaxWidth(),
            label = { Text("Port") },
            textStyle = SwiftFtpsThemeTokens.text.mono,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            isError = parsedPort == null || parsedPort !in 1..65535,
            shape = fieldShape,
        )
        OutlinedTextField(
            user,
            { user = it },
            Modifier.fillMaxWidth(),
            label = { Text("Username") },
            textStyle = SwiftFtpsThemeTokens.text.mono,
            singleLine = true,
            shape = fieldShape,
        )
        OutlinedTextField(
            password,
            { password = it },
            Modifier.fillMaxWidth(),
            label = { Text("Password") },
            textStyle = SwiftFtpsThemeTokens.text.mono,
            singleLine = true,
            shape = fieldShape,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { revealed = !revealed }) {
                    Icon(
                        if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        if (revealed) "Hide password" else "Show password",
                    )
                }
            },
        )
        Button(
            enabled = host.isNotBlank() && parsedPort != null && parsedPort in 1..65535,
            shape = CircleShape,
            modifier = Modifier.align(Alignment.End),
            onClick = {
                parsedPort?.let {
                    val trimmedHost = host.trim()
                    val cleanName = driveName.trim()
                    val label = when {
                        cleanName.isEmpty() -> "External SSD ($trimmedHost)"
                        cleanName.contains("SSD", ignoreCase = true) -> cleanName
                        else -> "$cleanName SSD"
                    }
                    connect(ClientProfile(trimmedHost, it, user.trim().ifBlank { "swift" }, password, label))
                }
            },
        ) { Text("Mount as External SSD") }
    }
}
