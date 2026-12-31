package dev.zax4r0.swiftftps.ui.screens.server

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zax4r0.swiftftps.data.AppRepository
import dev.zax4r0.swiftftps.service.FtpsServerService
import dev.zax4r0.swiftftps.ui.components.ConnectedGroup
import dev.zax4r0.swiftftps.ui.components.ConnectedRow
import dev.zax4r0.swiftftps.ui.components.ErrorBanner
import dev.zax4r0.swiftftps.ui.components.ExpressiveActionFooter
import dev.zax4r0.swiftftps.ui.components.HeroVariant
import dev.zax4r0.swiftftps.ui.components.HeroWithFloatingTabs
import dev.zax4r0.swiftftps.ui.components.connectedItemShape
import dev.zax4r0.swiftftps.ui.components.copyText
import dev.zax4r0.swiftftps.ui.theme.AppSpacing

private enum class SharingPanel { Access, Details }

/**
 * Share tab screen managing the foreground FTPS server, folder selection, access policy,
 * credentials sheet, and incoming 1-tap pairing prompts.
 */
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
        else -> "Choose a folder to start"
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
        Spacer(Modifier.height(AppSpacing.HeroToContent))

        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.SectionGap)) {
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
    }

    when (panel) {
        SharingPanel.Access -> AccessModeSheet(
            readOnly = config.readOnly,
            canEdit = canEdit,
            onDismiss = { panel = null },
            onSelect = { selectedReadOnly ->
                if (!repo.serverState.value.isRunning && !starting) {
                    repo.saveServerConfig(repo.serverConfig.value.copy(readOnly = selectedReadOnly))
                }
                panel = null
            },
        )
        SharingPanel.Details -> ServerDetailsSheet(
            config = config,
            state = state,
            canEdit = canEdit,
            onDismiss = { panel = null },
            onSave = { port, user, pass ->
                if (!repo.serverState.value.isRunning && !starting) {
                    repo.saveServerConfig(repo.serverConfig.value.copy(port = port, username = user, password = pass))
                }
                panel = null
            },
        )
        null -> Unit
    }

    pendingPairing?.let { request ->
        PairingRequestDialog(
            deviceName = request.deviceName,
            remoteIp = request.remoteIp,
            onApprove = { repo.respondToPairing(true) },
            onDeny = { repo.respondToPairing(false) },
        )
    }
}
