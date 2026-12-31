package dev.zax4r0.swiftftps.ui.screens.client

import android.widget.Toast
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Eject
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zax4r0.swiftftps.data.AppRepository
import dev.zax4r0.swiftftps.protocol.DiscoveredServer
import dev.zax4r0.swiftftps.protocol.NsdDiscoveryManager
import dev.zax4r0.swiftftps.ui.components.ConnectedGroup
import dev.zax4r0.swiftftps.ui.components.ConnectedRow
import dev.zax4r0.swiftftps.ui.components.ErrorBanner
import dev.zax4r0.swiftftps.ui.components.ExpressiveActionFooter
import dev.zax4r0.swiftftps.ui.components.HeroVariant
import dev.zax4r0.swiftftps.ui.components.HeroWithFloatingTabs
import dev.zax4r0.swiftftps.ui.components.connectedItemShape
import dev.zax4r0.swiftftps.ui.components.formatBytes
import dev.zax4r0.swiftftps.ui.theme.AppSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Devices tab screen for discovering nearby FTPS servers over Wi-Fi, pairing with 1-tap approval,
 * and mounting them as an Android External SSD via SAF.
 */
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
        scanning -> "Listening for _ftps._tcp.…"
        scanned && nearby.isEmpty() -> "No devices found · try again"
        else -> "Mount a nearby phone as SSD"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(
                start = AppSpacing.ScreenHorizontal,
                end = AppSpacing.ScreenHorizontal,
                top = AppSpacing.ScreenTop,
                bottom = AppSpacing.ScreenBottom,
            ),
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
        Spacer(Modifier.height(AppSpacing.HeroToContent))

        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.SectionGap)) {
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
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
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
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "No devices found yet. Start sharing on the other phone and scan again.",
                            modifier = Modifier.padding(AppSpacing.CardPadding),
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
                secondaryIcon = if (mounted) Icons.AutoMirrored.Rounded.OpenInNew else Icons.Rounded.Link,
                secondaryContentDescription = if (mounted) "Open SSD in Files" else "Connect manually",
                onSecondaryClick = {
                    if (mounted) openInFiles(context) else showManual = true
                },
            )
        }
    }

    pairTarget?.let { server ->
        PairConfirmDialog(
            server = server,
            onDismiss = { pairTarget = null },
            onConfirm = {
                pairTarget = null
                scanning = false
                operation = "Waiting for approval…"
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { repo.pairAndMount(server.host, server.port, server.serviceName) }
                    } finally { operation = null }
                }
            },
        )
    }

    if (showManual && !mounted) {
        ManualConnectionSheet(savedProfile, onDismiss = { showManual = false }) { requested ->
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
        DriveDetailsSheet(
            profile = profile,
            availableBytes = avail,
            capacityBytes = cap,
            certFingerprint = mount.certFingerprint,
            onDismiss = { showCertificate = false },
        )
    }
}
