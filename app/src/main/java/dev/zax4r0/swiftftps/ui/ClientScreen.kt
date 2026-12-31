package dev.zax4r0.swiftftps.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Eject
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zax4r0.swiftftps.data.AppRepository
import dev.zax4r0.swiftftps.protocol.ClientProfile
import dev.zax4r0.swiftftps.protocol.DiscoveredServer
import dev.zax4r0.swiftftps.protocol.FtpsClient
import dev.zax4r0.swiftftps.protocol.NsdDiscoveryManager
import dev.zax4r0.swiftftps.protocol.RemoteFile
import dev.zax4r0.swiftftps.saf.SwiftFtpsDocumentsProvider
import dev.zax4r0.swiftftps.ui.theme.SwiftFtpsThemeTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ClientScreen(
    repo: AppRepository,
    tabs: List<String>,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    onOpenBrowser: () -> Unit,
    scrollState: ScrollState,
) {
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
        if (!mounted) showCertificate = false
    }

    val avail = mount.availableBytes
    val cap = mount.capacityBytes
    val heroMetric: Pair<String, String> = when {
        mounted && avail != null -> {
            val formatted = formatBytes(avail)
            val parts = formatted.split(" ")
            (parts.getOrNull(0) ?: formatted) to (parts.drop(1).joinToString(" ") + " free").trim()
        }
        mounted -> "SSD" to "mounted"
        else -> nearby.size.toString() to if (nearby.size == 1) "device" else "devices"
    }
    val heroDetail = when {
        mounted && cap != null -> "${profile.driveTitle} · ${formatBytes(cap)} total"
        mounted -> "${profile.driveTitle} · TLS 1.3 pinned"
        scanning -> "Listening for _ftps._tcp. on Wi-Fi…"
        scanned && nearby.isEmpty() -> "No devices found · try again"
        else -> "Mount a nearby phone as External SSD"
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
            heroVariant = HeroVariant.Devices,
            label = if (mounted) "External SSD mounted" else "Wi-Fi discovery",
            metric = heroMetric.first,
            unit = heroMetric.second,
            detail = heroDetail,
            detailMonospace = scanning,
            badgeIcon = if (mounted) Icons.Rounded.Storage else Icons.Rounded.Wifi,
            active = mounted || scanning,
            badgeShape = if (mounted) MaterialShapes.Cookie12Sided else MaterialShapes.SoftBurst,
            badgeAnimKey = mounted to nearby.size,
        )

        mount.error?.let { error ->
            val canResetPin = error.contains("fingerprint mismatch", ignoreCase = true) && mount.profile != null
            ErrorBanner(
                message = error,
                actionLabel = if (canResetPin) "Reset pinned certificate" else null,
                onAction = if (canResetPin) {
                    {
                        repo.clearPinnedFingerprint(profile.hostKey)
                        Toast.makeText(
                            context,
                            "Certificate pin cleared. Connect again to verify the device.",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                } else null,
            )
        }

        if (mounted) {
            val hasDetails = mount.certFingerprint.isNotBlank() || (avail != null && cap != null)
            val rowCount = if (hasDetails) 3 else 2
            ConnectedGroup("External SSD") {
                ConnectedRow(
                    icon = Icons.Rounded.OpenInNew,
                    title = "Open SSD in Files",
                    detail = "Use as external drive in Android Files",
                    shape = connectedItemShape(0, rowCount),
                    enabled = busy == null,
                    active = true,
                    onClick = { openInFiles(context) },
                )
                ConnectedRow(
                    icon = Icons.Rounded.Folder,
                    title = "Browse drive files",
                    detail = profile.driveTitle,
                    shape = connectedItemShape(1, rowCount),
                    enabled = busy == null,
                    onClick = onOpenBrowser,
                )
                if (hasDetails) {
                    ConnectedRow(
                        icon = Icons.Rounded.VerifiedUser,
                        title = "Drive & security details",
                        detail = "Capacity and pinned TLS 1.3 certificate",
                        shape = connectedItemShape(2, rowCount),
                        onClick = { showCertificate = true },
                    )
                }
            }
        } else {
            if (nearby.isNotEmpty()) {
                ConnectedGroup("Nearby devices") {
                    nearby.forEachIndexed { index, server ->
                        ConnectedRow(
                            icon = Icons.Rounded.Smartphone,
                            title = server.displayName,
                            detail = "${server.host}:${server.port} · tap to mount",
                            detailMonospace = true,
                            shape = connectedItemShape(index, nearby.size),
                            enabled = busy == null,
                            active = true,
                            onClick = { pairTarget = server },
                        )
                    }
                }
            } else if (scanned && !scanning) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "No devices found yet. Start sharing on the other phone and scan again.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            ConnectedGroup("Connection") {
                ConnectedRow(
                    icon = Icons.Rounded.Link,
                    title = "Connect manually",
                    detail = "Use a server address, port, and password",
                    shape = connectedItemShape(0, 1),
                    enabled = busy == null,
                    onClick = { showManual = true },
                )
            }
        }

        ExpressiveActionFooter(
            primaryLabel = when {
                mounted -> "Eject SSD"
                scanned -> "Scan again"
                else -> "Scan devices"
            },
            primaryIcon = if (mounted) Icons.Rounded.Eject else Icons.Rounded.Wifi,
            busyLabel = busy ?: if (scanning) "Scanning Wi-Fi…" else null,
            onPrimaryClick = {
                if (mounted) {
                    operation = "Ejecting SSD…"
                    scope.launch {
                        try { withContext(Dispatchers.IO) { repo.unmount() } }
                        finally { operation = null }
                    }
                } else {
                    scanning = true
                }
            },
            secondaryIcon = if (mounted) Icons.Rounded.OpenInNew else Icons.Rounded.Link,
            secondaryContentDescription = if (mounted) "Open SSD in Files" else "Connect manually",
            onSecondaryClick = {
                if (mounted) openInFiles(context) else showManual = true
            },
        )
    }

    pairTarget?.let { server ->
        AlertDialog(
            onDismissRequest = { pairTarget = null },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Mount ${server.displayName} as External SSD?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    "The other device will ask for approval before mounting its storage as an external SSD.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    shape = CircleShape,
                    onClick = {
                        pairTarget = null
                        scanning = false
                        operation = "Waiting for approval…"
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { repo.pairAndMount(server.host, server.port, server.serviceName) }
                            } finally { operation = null }
                        }
                    },
                ) { Text("Pair & mount") }
            },
            dismissButton = {
                TextButton(onClick = { pairTarget = null }, shape = CircleShape) {
                    Text("Cancel")
                }
            },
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
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(profile.driveTitle, style = MaterialTheme.typography.titleMedium)
                    Text("${profile.host}:${profile.port}", style = SwiftFtpsThemeTokens.text.mono)
                    if (avail != null && cap != null) {
                        Text(
                            "Storage: ${formatBytes(avail)} free of ${formatBytes(cap)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (mount.certFingerprint.isNotBlank()) {
                CopyDetail("Pinned TLS certificate (SHA-256)", mount.certFingerprint)
            }
            Button(
                onClick = { showCertificate = false },
                shape = CircleShape,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text("Done")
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
        OutlinedTextField(
            driveName,
            { driveName = it },
            Modifier.fillMaxWidth(),
            label = { Text("Drive name (optional)") },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
        )
        OutlinedTextField(
            host,
            { host = it },
            Modifier.fillMaxWidth(),
            label = { Text("Server IP or host") },
            textStyle = SwiftFtpsThemeTokens.text.mono,
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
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
            shape = RoundedCornerShape(18.dp),
        )
        OutlinedTextField(
            user,
            { user = it },
            Modifier.fillMaxWidth(),
            label = { Text("Username") },
            textStyle = SwiftFtpsThemeTokens.text.mono,
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
        )
        OutlinedTextField(
            password,
            { password = it },
            Modifier.fillMaxWidth(),
            label = { Text("Password") },
            textStyle = SwiftFtpsThemeTokens.text.mono,
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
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
internal fun RemoteBrowser(repo: AppRepository, onClose: () -> Unit) {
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
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        item {
            Text(
                text = "Remote folders",
                modifier = Modifier.padding(bottom = 10.dp).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
            )
        }
        item {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = up) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            if (path == "/") "Back to Devices" else "Parent folder",
                        )
                    }
                    Text(
                        path,
                        Modifier.weight(1f),
                        style = SwiftFtpsThemeTokens.text.mono,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(onClick = { upload.launch(arrayOf("*/*")) }, enabled = !loading && !uploading) {
                        Icon(Icons.Rounded.UploadFile, "Upload file")
                    }
                    IconButton(onClick = { reload++ }, enabled = !loading && !uploading) {
                        Icon(Icons.Rounded.Refresh, "Refresh folder")
                    }
                }
            }
        }
        when {
            uploading -> item { OperationProgress("Uploading file…") }
            loading -> item { OperationProgress("Reading folder…") }
            error != null -> item { ErrorBanner(error.orEmpty()) }
            files.isEmpty() -> item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "This folder is empty.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> itemsIndexed(files, key = { _, f -> f.path }) { index, file ->
                RemoteFileRow(file = file, shape = connectedItemShape(index, files.size)) {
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
private fun RemoteFileRow(file: RemoteFile, shape: RoundedCornerShape, onClick: () -> Unit) {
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
        else -> MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val contentColor = when {
        file.isDirectory -> MaterialTheme.colorScheme.onPrimaryContainer
        file.isVideo -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.primary
    }

    Surface(
        onClick = onClick,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(containerColor, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (file.isDirectory) "Folder" else formatBytes(file.size),
                    style = if (file.isDirectory) MaterialTheme.typography.bodySmall else SwiftFtpsThemeTokens.text.mono,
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

private fun resolveFileName(context: Context, uri: Uri): String? {
    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
            if (cursor.moveToFirst()) return cursor.getString(0)
        }
    return uri.lastPathSegment?.substringAfterLast('/')
}
