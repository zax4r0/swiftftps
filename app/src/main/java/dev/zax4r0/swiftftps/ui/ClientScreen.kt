package dev.zax4r0.swiftftps.ui

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zax4r0.swiftftps.data.AppRepository
import dev.zax4r0.swiftftps.protocol.ClientProfile
import dev.zax4r0.swiftftps.protocol.FtpsClient
import dev.zax4r0.swiftftps.protocol.NsdDiscoveryManager
import dev.zax4r0.swiftftps.protocol.RemoteFile
import dev.zax4r0.swiftftps.saf.SwiftFtpsDocumentsProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ClientScreen(repo: AppRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val savedProfile by repo.clientProfile.collectAsStateWithLifecycle()
    val mountState by repo.mountState.collectAsStateWithLifecycle()

    var host by remember(savedProfile.host) { mutableStateOf(savedProfile.host) }
    var portText by remember(savedProfile.port) { mutableStateOf(savedProfile.port.toString()) }
    var username by remember(savedProfile.username) { mutableStateOf(savedProfile.username) }
    var password by remember(savedProfile.password) { mutableStateOf(savedProfile.password) }
    var showPassword by remember { mutableStateOf(false) }
    var isConnecting by remember { mutableStateOf(false) }
    var pairingServiceName by remember { mutableStateOf<String?>(null) }

    var currentPath by remember { mutableStateOf("/") }
    var files by remember { mutableStateOf<List<RemoteFile>>(emptyList()) }
    var isLoadingDir by remember { mutableStateOf(false) }
    var dirError by remember { mutableStateOf<String?>(null) }

    val nsdManager = remember { NsdDiscoveryManager(context) }
    val discovered by nsdManager.discovered.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        nsdManager.startDiscovery()
        onDispose { nsdManager.stopDiscovery() }
    }

    fun loadDirectory(path: String) {
        val client = repo.activeClient ?: return
        scope.launch {
            isLoadingDir = true
            dirError = null
            val res = withContext(Dispatchers.IO) {
                runCatching { client.listDirectory(path) }
            }
            isLoadingDir = false
            res.onSuccess { list ->
                currentPath = FtpsClient.normalizeRemotePath(path)
                files = list
            }.onFailure { err ->
                dirError = err.message ?: "Failed to list directory"
            }
        }
    }

    LaunchedEffect(mountState.isMounted) {
        if (mountState.isMounted) {
            loadDirectory("/")
        } else {
            files = emptyList()
            currentPath = "/"
        }
    }

    val uploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val client = repo.activeClient ?: return@rememberLauncherForActivityResult
        scope.launch {
            val fileName = resolveFileName(context, uri) ?: "upload_${System.currentTimeMillis()}"
            val remoteTarget = if (currentPath == "/") "/$fileName" else "$currentPath/$fileName"
            Toast.makeText(context, "Uploading $fileName…", Toast.LENGTH_SHORT).show()
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        client.uploadStream(remoteTarget, input)
                    } ?: error("Cannot read selected file")
                }
            }
            result.onSuccess {
                Toast.makeText(context, "Uploaded $fileName", Toast.LENGTH_SHORT).show()
                loadDirectory(currentPath)
            }.onFailure { err ->
                Toast.makeText(context, "Upload failed: ${err.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val heroBg by animateColorAsState(
        targetValue = if (mountState.isMounted) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        label = "ClientHeroBg",
    )
    val heroFg by animateColorAsState(
        targetValue = if (mountState.isMounted) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        label = "ClientHeroFg",
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Virtual Storage Mount Hero Card
        item {
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = heroBg, contentColor = heroFg),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (mountState.isMounted) "Virtual Storage Mounted" else "Remote Storage Client",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            Text(
                                text = if (mountState.isMounted) {
                                    "Accessible in Files, VLC, MPV & all SAF apps"
                                } else {
                                    "Connect over TLS 1.3 to mount & stream videos"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = heroFg.copy(alpha = 0.8f),
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = if (mountState.isMounted) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                        ) {
                            Icon(
                                imageVector = if (mountState.isMounted) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(12.dp)
                                    .size(26.dp),
                                tint = if (mountState.isMounted) {
                                    MaterialTheme.colorScheme.onSecondary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }

                    if (mountState.isMounted && mountState.certFingerprint.isNotEmpty()) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.VerifiedUser,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "Pinned TLS: ${mountState.certFingerprint.take(29)}…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    try {
                                        val intent = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(
                                                SwiftFtpsDocumentsProvider.buildTreeUri(),
                                                DocumentsContract.Root.MIME_TYPE_ITEM,
                                            )
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(intent)
                                    } catch (_: Exception) {
                                        Toast.makeText(
                                            context,
                                            "Open Android Files app → SwiftFTPS in sidebar",
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    }
                                },
                                shape = RoundedCornerShape(100.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open in Files")
                            }

                            Button(
                                onClick = { repo.unmount() },
                                shape = RoundedCornerShape(100.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.LinkOff, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Unmount")
                            }
                        }
                    }

                    if (mountState.error != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = mountState.error ?: "",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                            if (mountState.error?.contains("fingerprint mismatch", ignoreCase = true) == true) {
                                OutlinedButton(
                                    onClick = {
                                        val p = portText.toIntOrNull() ?: 2121
                                        repo.clearPinnedFingerprint("${host.trim()}:$p")
                                        Toast.makeText(context, "Old TLS pin cleared — tap Connect again", Toast.LENGTH_SHORT).show()
                                    },
                                    shape = RoundedCornerShape(100.dp),
                                ) {
                                    Text("Reset Pinned Certificate")
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Auto-discovered LAN Servers (mDNS + 1-Tap Pairing) & Connect Form (shown when not mounted)
        if (!mountState.isMounted) {
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.Radar,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Nearby Servers (mDNS)", style = MaterialTheme.typography.titleMedium)
                            }
                            IconButton(onClick = { nsdManager.startDiscovery() }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Rescan mDNS")
                            }
                        }

                        if (discovered.isEmpty()) {
                            Text(
                                text = "Scanning Wi-Fi for SwiftFTPS servers… Start the server on your other phone to see 1-Tap Pair here.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            discovered.forEach { srv ->
                                val isPairingThis = pairingServiceName == srv.serviceName
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = srv.serviceName,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "${srv.host}:${srv.port}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Button(
                                            enabled = !isConnecting && pairingServiceName == null,
                                            onClick = {
                                                host = srv.host
                                                portText = srv.port.toString()
                                                scope.launch {
                                                    pairingServiceName = srv.serviceName
                                                    withContext(Dispatchers.IO) {
                                                        repo.pairAndMount(srv.host, srv.port, srv.serviceName)
                                                    }
                                                    pairingServiceName = null
                                                }
                                            },
                                            shape = RoundedCornerShape(100.dp),
                                        ) {
                                            if (isPairingThis) {
                                                LoadingIndicator(modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Approve on Server…")
                                            } else {
                                                Text("1-Tap Pair")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("Connect to FTPS Server", style = MaterialTheme.typography.titleLarge)

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = host,
                                onValueChange = { host = it },
                                label = { Text("Server IP / Host") },
                                placeholder = { Text("192.168.1.108") },
                                singleLine = true,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.weight(0.65f),
                            )
                            OutlinedTextField(
                                value = portText,
                                onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                                label = { Text("Port") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.weight(0.35f),
                            )
                        }

                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("Username") },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password") },
                            singleLine = true,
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
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Button(
                            enabled = !isConnecting && host.isNotBlank(),
                            onClick = {
                                val profile = ClientProfile(
                                    host = host.trim(),
                                    port = portText.toIntOrNull()?.coerceIn(1, 65535) ?: 2121,
                                    username = username.trim().ifBlank { "swift" },
                                    password = password,
                                    label = "SwiftFTPS (${host.trim()})",
                                )
                                scope.launch {
                                    isConnecting = true
                                    withContext(Dispatchers.IO) {
                                        repo.connectAndMount(profile)
                                    }
                                    isConnecting = false
                                }
                            },
                            shape = RoundedCornerShape(100.dp),
                            contentPadding = PaddingValues(vertical = 16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (isConnecting) {
                                LoadingIndicator(modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(10.dp))
                                Text("Negotiating TLS 1.3…", style = MaterialTheme.typography.titleMedium)
                            } else {
                                Icon(Icons.Rounded.Link, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Connect & Mount Virtual Storage", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
            }
        }

        // 3. Mounted Remote Browser + 1-Tap Seekable Video Streaming
        if (mountState.isMounted) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (currentPath != "/") {
                            FilledTonalIconButton(
                                onClick = { loadDirectory(FtpsClient.parentDirOf(currentPath)) },
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Up")
                            }
                        }
                        Text(
                            text = currentPath,
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalIconButton(onClick = { uploadLauncher.launch(arrayOf("*/*")) }) {
                            Icon(Icons.Rounded.UploadFile, contentDescription = "Upload")
                        }
                        FilledTonalIconButton(onClick = { loadDirectory(currentPath) }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
                        }
                    }
                }
            }

            if (isLoadingDir) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        LoadingIndicator()
                    }
                }
            } else if (dirError != null) {
                item {
                    Text(
                        text = dirError ?: "",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            } else {
                items(files, key = { it.path }) { item ->
                    RemoteFileRow(
                        file = item,
                        onClick = {
                            if (item.isDirectory) {
                                loadDirectory(item.path)
                            } else {
                                val docUri = SwiftFtpsDocumentsProvider.buildDocumentUri(item.path)
                                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(docUri, item.mimeType)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                try {
                                    context.startActivity(Intent.createChooser(viewIntent, "Stream ${item.name}"))
                                } catch (_: Exception) {
                                    Toast.makeText(context, "No app found to open ${item.mimeType}", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                    )
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun RemoteFileRow(file: RemoteFile, onClick: () -> Unit) {
    val icon = when {
        file.isDirectory -> Icons.Rounded.Folder
        file.isVideo -> Icons.Rounded.VideoFile
        file.isAudio -> Icons.Rounded.AudioFile
        file.isImage -> Icons.Rounded.Image
        else -> Icons.AutoMirrored.Rounded.InsertDriveFile
    }
    val containerColor = when {
        file.isDirectory -> MaterialTheme.colorScheme.primaryContainer
        file.isVideo -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val contentColor = when {
        file.isDirectory -> MaterialTheme.colorScheme.onPrimaryContainer
        file.isVideo -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = containerColor,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier
                        .padding(10.dp)
                        .size(22.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (file.isDirectory) "Folder" else formatBytes(file.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (file.isVideo || file.isAudio) {
                Icon(
                    imageVector = Icons.Rounded.PlayCircle,
                    contentDescription = "Stream",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

private fun resolveFileName(context: android.content.Context, uri: Uri): String? {
    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
            if (cursor.moveToFirst()) return cursor.getString(0)
        }
    return uri.lastPathSegment?.substringAfterLast('/')
}
