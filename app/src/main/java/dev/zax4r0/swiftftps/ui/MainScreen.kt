package dev.zax4r0.swiftftps.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zax4r0.swiftftps.data.AppRepository
import dev.zax4r0.swiftftps.ui.theme.SwiftFtpsTheme
import dev.zax4r0.swiftftps.ui.theme.isDynamicColorSupported
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun folderLabel(context: Context, uri: Uri): String? {
    if (!DocumentsContract.isTreeUri(uri)) return null
    val root = DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
    val doc = DocumentsContract.Document.COLUMN_DISPLAY_NAME
    val type = DocumentsContract.Document.COLUMN_MIME_TYPE
    return context.contentResolver.query(root, arrayOf(doc, type), null, null, null)?.use {
        if (it.moveToFirst() && it.getString(1) == DocumentsContract.Document.MIME_TYPE_DIR)
            it.getString(0) ?: "Selected folder" else null
    }
}

@Composable
fun MainScreen(repo: AppRepository) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("interface", Context.MODE_PRIVATE) }
    var appearance by remember { mutableStateOf(prefs.getString("appearance", "system") ?: "system") }
    var dynamicColor by remember {
        mutableStateOf(prefs.getBoolean("dynamic_color", isDynamicColorSupported()))
    }
    var amoledBlack by remember {
        mutableStateOf(prefs.getBoolean("amoled_black", false))
    }
    var welcome by rememberSaveable { mutableStateOf(!prefs.getBoolean("completedFolderSetup", false)) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showBrowser by rememberSaveable { mutableStateOf(false) }

    val config by repo.serverConfig.collectAsStateWithLifecycle()
    val state by repo.serverState.collectAsStateWithLifecycle()
    val mount by repo.mountState.collectAsStateWithLifecycle()
    var resumeCount by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeCount++ }
    val folderName by produceState<String?>(null, config.rootPath, resumeCount) {
        value = withContext(Dispatchers.IO) {
            val uri = Uri.parse(config.rootPath)
            runCatching {
                if (context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission })
                    folderLabel(context, uri) else null
            }.getOrNull()
        }
    }
    LaunchedEffect(mount.isMounted) {
        if (!mount.isMounted) showBrowser = false
    }

    fun message(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    fun completeSetup() {
        prefs.edit().putBoolean("completedFolderSetup", true).apply()
        welcome = false
    }
    val resolver = context.contentResolver
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        val uri = data?.data
        if (result.resultCode != Activity.RESULT_OK || data == null || uri == null) return@rememberLauncherForActivityResult
        val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        if (!DocumentsContract.isTreeUri(uri) || uri.authority == "${context.packageName}.documents" ||
            flags and Intent.FLAG_GRANT_READ_URI_PERMISSION == 0
        ) {
            message("Choose a readable folder outside the SwiftFTPS mount.")
            return@rememberLauncherForActivityResult
        }
        if (repo.serverState.value.isRunning) {
            message("Stop sharing before changing the shared folder.")
            return@rememberLauncherForActivityResult
        }
        try {
            resolver.takePersistableUriPermission(uri, flags)
            val previous = repo.serverConfig.value
            repo.saveServerConfig(
                previous.copy(
                    rootPath = uri.toString(),
                    readOnly = previous.readOnly || flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION == 0,
                ),
            )
            if (previous.rootPath != uri.toString()) {
                resolver.persistedUriPermissions.firstOrNull { it.uri.toString() == previous.rootPath }?.let {
                    val held = (if (it.isReadPermission) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
                        (if (it.isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
                    runCatching { resolver.releasePersistableUriPermission(it.uri, held) }
                }
            }
            completeSetup()
            tab = 0
        } catch (_: SecurityException) {
            message("This provider could not keep access to the folder. Choose another folder.")
        }
    }
    val chooseFolder: () -> Unit = {
        if (state.isRunning) message("Stop sharing before changing the shared folder.")
        else {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            val previous = Uri.parse(config.rootPath)
            if (DocumentsContract.isTreeUri(previous)) {
                val document = DocumentsContract.buildDocumentUriUsingTree(previous, DocumentsContract.getTreeDocumentId(previous))
                intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, document)
            }
            try {
                picker.launch(intent)
            } catch (_: ActivityNotFoundException) {
                message("No system folder picker is available.")
            }
        }
    }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(state.isRunning) {
        if (state.isRunning && Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("askedNotifications", false) &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            prefs.edit().putBoolean("askedNotifications", true).apply()
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val isDark = when (appearance) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }

    SwiftFtpsTheme(
        darkTheme = isDark,
        dynamicColor = dynamicColor,
        amoledBlack = amoledBlack,
    ) {
        val tabs = remember { listOf("Share", "Devices", "Settings") }
        val inBrowser = tab == 1 && mount.isMounted && showBrowser
        val headerStatus: Pair<StatusState, String> = when {
            state.error != null || mount.error != null -> StatusState.Error to "Attention"
            state.isRunning && mount.isMounted -> StatusState.Success to "Live · SSD"
            state.isRunning -> StatusState.Success to "Online"
            mount.isMounted -> StatusState.Success to "Mounted"
            else -> StatusState.Idle to "TLS 1.3"
        }

        // Preserve scroll positions across tab switches (my-designs/android.md §8.4)
        val shareScroll = rememberScrollState()
        val devicesScroll = rememberScrollState()
        val settingsScroll = rememberScrollState()

        BackHandler(enabled = welcome || (tab != 0 && !inBrowser)) {
            if (welcome) completeSetup() else tab = 0
        }

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.TopCenter,
            ) {
                if (welcome) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 680.dp)
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 24.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        SwiftFtpsMark(Modifier.size(64.dp))
                        Spacer(Modifier.height(20.dp))
                        Text(
                            text = "Share a folder",
                            style = MaterialTheme.typography.headlineMedium,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Choose the folder you want nearby devices to browse over encrypted Explicit FTPS (TLS 1.3).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(24.dp))
                        ExpressiveLandscapeHero(
                            variant = HeroVariant.Share,
                            label = "Security standard",
                            metric = "TLS 1.3",
                            detail = "Mandatory AUTH TLS · PROT P · TOFU pinning",
                            badgeIcon = Icons.Rounded.Lock,
                            active = true,
                            badgeShape = MaterialShapes.Cookie12Sided,
                        )
                        Spacer(Modifier.height(28.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = chooseFolder,
                                shape = CircleShape,
                                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                            ) {
                                Text("Choose folder", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            FilledTonalButton(
                                onClick = { completeSetup() },
                                shape = CircleShape,
                                modifier = Modifier.heightIn(min = 52.dp),
                            ) {
                                Text("Skip")
                            }
                        }
                    }
                } else if (inBrowser) {
                    Column(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                        RemoteBrowser(repo = repo, onClose = { showBrowser = false })
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 680.dp)
                            .fillMaxSize(),
                    ) {
                        // Compact header matching my-designs/examples/design.css
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 18.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                SwiftFtpsMark(Modifier.size(34.dp))
                                Text(
                                    text = "SwiftFTPS",
                                    style = MaterialTheme.typography.titleLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            StatusPill(
                                state = headerStatus.first,
                                label = headerStatus.second,
                            )
                        }

                        when (tab) {
                            0 -> ServerScreen(
                                repo = repo,
                                folderName = folderName,
                                chooseFolder = chooseFolder,
                                tabs = tabs,
                                selectedTab = tab,
                                onSelectTab = { tab = it },
                                scrollState = shareScroll,
                            )
                            1 -> ClientScreen(
                                repo = repo,
                                tabs = tabs,
                                selectedTab = tab,
                                onSelectTab = { tab = it },
                                onOpenBrowser = { showBrowser = true },
                                scrollState = devicesScroll,
                            )
                            else -> SettingsScreen(
                                appearance = appearance,
                                dynamicColor = dynamicColor,
                                amoledBlack = amoledBlack,
                                isDarkTheme = isDark,
                                onAppearance = { selected ->
                                    appearance = selected
                                    prefs.edit().putString("appearance", selected).apply()
                                },
                                onDynamicColor = { enabled ->
                                    dynamicColor = enabled
                                    prefs.edit().putBoolean("dynamic_color", enabled).apply()
                                },
                                onAmoledBlack = { enabled ->
                                    amoledBlack = enabled
                                    prefs.edit().putBoolean("amoled_black", enabled).apply()
                                },
                                onReplay = { welcome = true },
                                tabs = tabs,
                                selectedTab = tab,
                                onSelectTab = { tab = it },
                                scrollState = settingsScroll,
                            )
                        }
                    }
                }
            }
        }
    }
}
