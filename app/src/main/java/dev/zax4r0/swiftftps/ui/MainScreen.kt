package dev.zax4r0.swiftftps.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zax4r0.swiftftps.R
import dev.zax4r0.swiftftps.data.AppRepository
import dev.zax4r0.swiftftps.ui.theme.SwiftFtpsTheme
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
    var welcome by rememberSaveable { mutableStateOf(!prefs.getBoolean("completedFolderSetup", false)) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val config by repo.serverConfig.collectAsStateWithLifecycle()
    val state by repo.serverState.collectAsStateWithLifecycle()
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
            flags and Intent.FLAG_GRANT_READ_URI_PERMISSION == 0) {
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
            repo.saveServerConfig(previous.copy(rootPath = uri.toString(),
                readOnly = previous.readOnly || flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION == 0))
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
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            prefs.edit().putBoolean("askedNotifications", true).apply()
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    SwiftFtpsTheme(darkTheme = when (appearance) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }) {
        val sections = listOf("Share", "Devices", "Settings")
        val icons = listOf(Icons.Rounded.FolderOpen, Icons.Rounded.Devices, Icons.Rounded.Settings)
        BackHandler(enabled = welcome || tab != 0) {
            if (welcome) completeSetup() else tab = 0
        }
        Scaffold(
            topBar = {
                if (!welcome) Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Image(painterResource(R.drawable.brand_mark), null, Modifier.size(32.dp))
                    Text("SwiftFTPS", style = MaterialTheme.typography.titleLarge)
                }
            },
            bottomBar = {
                if (!welcome) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    sections.forEachIndexed { index, label ->
                        NavigationBarItem(selected = tab == index, onClick = { tab = index },
                            icon = { Icon(icons[index], null) }, label = { Text(label) })
                    }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                if (welcome) {
                    Column(Modifier.widthIn(max = 600.dp).fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(24.dp), verticalArrangement = Arrangement.Center) {
                        Image(painterResource(R.drawable.brand_mark), null, Modifier.size(56.dp))
                        Spacer(Modifier.height(16.dp))
                        Text("Share a folder", style = MaterialTheme.typography.displaySmall)
                        Text("Choose the folder you want nearby devices to see.", Modifier.padding(vertical = 12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = chooseFolder) { Text("Choose folder") }
                            TextButton(onClick = { completeSetup() }) { Text("Skip for now") }
                        }
                    }
                } else Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                    when (tab) {
                        0 -> ServerScreen(repo, folderName, chooseFolder)
                        1 -> ClientScreen(repo)
                        else -> SettingsScreen(appearance, { selected ->
                            appearance = selected
                            prefs.edit().putString("appearance", selected).apply()
                        }, { welcome = true })
                    }
                }
            }
        }
    }
}
