package dev.zax4r0.swiftftps.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zax4r0.swiftftps.data.AppRepository
import dev.zax4r0.swiftftps.protocol.*
import dev.zax4r0.swiftftps.saf.SwiftFtpsDocumentsProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ClientScreen(repo: AppRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val savedProfile by repo.clientProfile.collectAsStateWithLifecycle()
    val mount by repo.mountState.collectAsStateWithLifecycle()
    val nsd = remember(context) { NsdDiscoveryManager(context) }
    val nearby by nsd.discovered.collectAsStateWithLifecycle()
    var scanning by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf(false) }
    var operation by remember { mutableStateOf<String?>(null) }
    var showManual by rememberSaveable { mutableStateOf(false) }
    var showBrowser by rememberSaveable { mutableStateOf(false) }
    var showCertificate by rememberSaveable { mutableStateOf(false) }
    var pairTarget by remember { mutableStateOf<DiscoveredServer?>(null) }
    val mounted = mount.isMounted
    val busy = operation ?: mount.statusMessage.takeIf {
        !mounted && (it.startsWith("Waiting for 1-tap approval") || it.startsWith("Negotiating TLS"))
    }
    val profile = mount.profile ?: savedProfile

    LaunchedEffect(scanning, mounted) {
        if (scanning && !mounted) {
            nsd.startDiscovery()
            try {
                // NSD listens continuously. Bound each user-requested scan and release the multicast lock.
                delay(12_000)
                scanned = true
            } finally {
                nsd.stopDiscovery()
                scanning = false
            }
        }
    }
    LaunchedEffect(mounted) {
        if (!mounted) {
            showBrowser = false
            showCertificate = false
        }
    }

    if (mounted && showBrowser) {
        RemoteBrowser(repo, onClose = { showBrowser = false })
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { DestinationTitle("Devices") }
        item {
            val avail = mount.availableBytes
            val cap = mount.capacityBytes
            SharingHero(
                status = if (mounted) "External SSD mounted" else "Wi-Fi discovery",
                active = mounted,
                title = if (mounted) profile.driveTitle else "Mount a device",
                description = when {
                    mounted && avail != null && cap != null ->
                        "${formatBytes(avail)} free of ${formatBytes(cap)} · Mounted as external SSD"
                    mounted -> "Mounted as external SSD storage in Android Files."
                    else -> "Mount another phone over Wi-Fi like an external SSD."
                },
                artwork = Icons.Rounded.Storage,
                action = when {
                    mounted -> "Eject SSD"
                    scanned -> "Scan again"
                    else -> "Scan devices"
                },
                actionIcon = if (mounted) Icons.Rounded.Eject else Icons.Rounded.Wifi,
                busy = busy ?: if (scanning) "Scanning Wi-Fi…" else null,
            ) {
                if (mounted) {
                    operation = "Ejecting SSD…"
                    scope.launch {
                        try { withContext(Dispatchers.IO) { repo.unmount() } }
                        finally { operation = null }
                    }
                } else {
                    scanning = true
                }
            }
        }
        mount.error?.let { error ->
            item {
                Column {
                    Text(error, color = MaterialTheme.colorScheme.error)
                    if (error.contains("fingerprint mismatch", ignoreCase = true) && mount.profile != null) {
                        TextButton(onClick = {
                            repo.clearPinnedFingerprint(profile.hostKey)
                            Toast.makeText(context, "Certificate pin cleared. Connect again to verify the device.", Toast.LENGTH_LONG).show()
                        }) { Text("Reset pinned certificate") }
                    }
                }
            }
        }
        if (mounted) {
            item {
                SettingsGroup("External SSD") {
                    SettingsRow(Icons.Rounded.Storage, "Open SSD in Files", "Use as external drive in Android Files", busy == null) {
                        openInFiles(context)
                    }
                    SettingsRow(Icons.Rounded.Folder, "Browse drive files", profile.driveTitle, busy == null) { showBrowser = true }
                    if (mount.certFingerprint.isNotBlank() || (mount.availableBytes != null && mount.capacityBytes != null)) {
                        SettingsRow(Icons.Rounded.VerifiedUser, "Drive & security details", "Capacity and pinned TLS 1.3 certificate") {
                            showCertificate = true
                        }
                    }
                }
            }
        } else {
            if (nearby.isNotEmpty()) {
                item {
                    SettingsGroup("Nearby") {
                        nearby.forEach { server ->
                            SettingsRow(Icons.Rounded.Smartphone, server.displayName, "Tap to mount as external SSD · ${server.host}:${server.port}", busy == null) {
                                pairTarget = server
                            }
                        }
                    }
                }
            } else if (scanned && !scanning) {
                item { Text("No devices found. Start sharing on the other phone and scan again.") }
            }
            item {
                SettingsGroup("Connection") {
                    SettingsRow(Icons.Rounded.Link, "Connect manually", "Use a server address and password", busy == null) {
                        showManual = true
                    }
                }
            }
        }
    }

    pairTarget?.let { server ->
        AlertDialog(
            onDismissRequest = { pairTarget = null },
            title = { Text("Mount ${server.displayName} as External SSD?") },
            text = { Text("The other device will ask for approval before mounting its storage as an external SSD.") },
            confirmButton = {
                Button(onClick = {
                    pairTarget = null
                    scanning = false
                    operation = "Waiting for approval…"
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { repo.pairAndMount(server.host, server.port, server.serviceName) }
                        } finally { operation = null }
                    }
                }) { Text("Pair & mount") }
            },
            dismissButton = { TextButton(onClick = { pairTarget = null }) { Text("Cancel") } },
        )
    }
    if (showManual && !mounted) {
        ManualConnection(savedProfile, onDismiss = { showManual = false }) { requested ->
            showManual = false
            scanning = false
            operation = "Negotiating TLS 1.3…"
            scope.launch {
                try { withContext(Dispatchers.IO) { repo.connectAndMount(requested) } }
                finally { operation = null }
            }
        }
    }
    if (mounted && showCertificate) {
        SharingSheet("Drive & security details", { showCertificate = false }) {
            Text(profile.driveTitle, style = MaterialTheme.typography.titleMedium)
            Text("${profile.host}:${profile.port}")
            val avail = mount.availableBytes
            val cap = mount.capacityBytes
            if (avail != null && cap != null) {
                Text("Storage: ${formatBytes(avail)} free of ${formatBytes(cap)}")
            }
            if (mount.certFingerprint.isNotBlank()) {
                Text("Pinned TLS certificate (SHA-256)", style = MaterialTheme.typography.titleMedium)
                Text(mount.certFingerprint)
                TextButton(onClick = { copyText(context, "TLS fingerprint", mount.certFingerprint) }) { Text("Copy fingerprint") }
            }
        }
    }
}

@Composable
private fun ManualConnection(profile: ClientProfile, onDismiss: () -> Unit, connect: (ClientProfile) -> Unit) {
    var driveName by remember { mutableStateOf(if (profile.label.isNotBlank()) profile.driveTitle.removeSuffix(" SSD") else "External SSD") }
    var host by remember { mutableStateOf(profile.host) }
    var port by remember { mutableStateOf(profile.port.toString()) }
    var user by remember { mutableStateOf(profile.username) }
    var password by remember { mutableStateOf(profile.password) }
    var revealed by remember { mutableStateOf(false) }
    val parsedPort = port.toIntOrNull()
    SharingSheet("Connect manually", onDismiss) {
        OutlinedTextField(driveName, { driveName = it }, Modifier.fillMaxWidth(), label = { Text("Drive name (optional)") }, singleLine = true)
        OutlinedTextField(host, { host = it }, Modifier.fillMaxWidth(), label = { Text("Server IP or host") }, singleLine = true)
        OutlinedTextField(port, { port = it.filter(Char::isDigit).take(5) }, Modifier.fillMaxWidth(),
            label = { Text("Port") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true, isError = parsedPort == null || parsedPort !in 1..65535)
        OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth(), label = { Text("Username") }, singleLine = true)
        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Password") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { revealed = !revealed }) {
                    Icon(if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        if (revealed) "Hide password" else "Show password")
                }
            })
        Button(enabled = host.isNotBlank() && parsedPort != null && parsedPort in 1..65535,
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
            }) { Text("Mount as External SSD") }
    }
}

private fun openInFiles(context: Context) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(SwiftFtpsDocumentsProvider.buildTreeUri(), DocumentsContract.Root.MIME_TYPE_ITEM)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        Toast.makeText(context, "Open Android Files and choose the External SSD in the sidebar.", Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun RemoteBrowser(repo: AppRepository, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var path by rememberSaveable { mutableStateOf("/") }
    var reload by remember { mutableIntStateOf(0) }
    var files by remember { mutableStateOf<List<RemoteFile>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var uploading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(path, reload) {
        val client = repo.activeClient ?: return@LaunchedEffect
        loading = true
        error = null
        val result = withContext(Dispatchers.IO) { runCatching { client.listDirectory(path) } }
        files = result.getOrDefault(emptyList())
        error = result.exceptionOrNull()?.let { it.message ?: "Couldn’t read folder" }
        loading = false
    }
    val upload = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val client = repo.activeClient
        if (uri != null && client != null) {
            val destination = path
            uploading = true
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val name = resolveFileName(context, uri) ?: "upload_${System.currentTimeMillis()}"
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            client.uploadStream("${destination.trimEnd('/')}/$name", input)
                        } ?: error("Cannot read selected file")
                        name
                    }
                }
                uploading = false
                result.onSuccess {
                    Toast.makeText(context, "Uploaded $it", Toast.LENGTH_SHORT).show()
                    reload++
                }.onFailure {
                    Toast.makeText(context, "Upload failed: ${it.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    val up = {
        if (path == "/") onClose() else path = FtpsClient.parentDirOf(path)
    }
    BackHandler { up() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { DestinationTitle("Remote folders") }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = up) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, if (path == "/") "Back to Devices" else "Parent folder") }
                Text(path, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = { upload.launch(arrayOf("*/*")) }, enabled = !loading && !uploading) {
                    Icon(Icons.Rounded.UploadFile, "Upload file")
                }
                IconButton(onClick = { reload++ }, enabled = !loading && !uploading) {
                    Icon(Icons.Rounded.Refresh, "Refresh folder")
                }
            }
        }
        when {
            uploading -> item { OperationProgress("Uploading file…") }
            loading -> item { OperationProgress("Reading folder…") }
            error != null -> item { Text(error.orEmpty(), color = MaterialTheme.colorScheme.error) }
            files.isEmpty() -> item { Text("This folder is empty.") }
            else -> items(files, key = { it.path }) { file ->
                RemoteFileRow(file) {
                    if (file.isDirectory) {
                        path = FtpsClient.normalizeRemotePath(file.path)
                    } else {
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(SwiftFtpsDocumentsProvider.buildDocumentUri(file.path), file.mimeType)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        runCatching { context.startActivity(Intent.createChooser(intent, "Open ${file.name}")) }
                            .onFailure { Toast.makeText(context, "No app could open ${file.name}", Toast.LENGTH_SHORT).show() }
                    }
                }
            }
        }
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
