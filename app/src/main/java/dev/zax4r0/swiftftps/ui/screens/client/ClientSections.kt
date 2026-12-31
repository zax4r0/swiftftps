package dev.zax4r0.swiftftps.ui.screens.client

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.zax4r0.swiftftps.data.AppRepository
import dev.zax4r0.swiftftps.protocol.FtpsClient
import dev.zax4r0.swiftftps.protocol.RemoteFile
import dev.zax4r0.swiftftps.saf.SwiftFtpsDocumentsProvider
import dev.zax4r0.swiftftps.ui.components.ErrorBanner
import dev.zax4r0.swiftftps.ui.components.OperationProgress
import dev.zax4r0.swiftftps.ui.components.connectedItemShape
import dev.zax4r0.swiftftps.ui.components.formatBytes
import dev.zax4r0.swiftftps.ui.theme.AppSpacing
import dev.zax4r0.swiftftps.ui.theme.SwiftFtpsThemeTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Launches Android Files focused on the mounted SwiftFTPS External SSD root. */
internal fun openInFiles(context: Context) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(SwiftFtpsDocumentsProvider.buildTreeUri(), DocumentsContract.Root.MIME_TYPE_ITEM)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        Toast.makeText(context, "Open Android Files and choose the External SSD in the sidebar.", Toast.LENGTH_LONG).show()
    }
}

/**
 * In-app remote directory browser for the currently mounted FTPS drive.
 * Safe-drawing insets are already applied once by the root Scaffold in MainScreen.
 */
@Composable
fun RemoteBrowser(repo: AppRepository, onClose: () -> Unit) {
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
        contentPadding = PaddingValues(
            start = AppSpacing.ScreenHorizontal,
            end = AppSpacing.ScreenHorizontal,
            top = AppSpacing.ScreenTop,
            bottom = AppSpacing.ScreenBottom,
        ),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.ConnectedGap),
    ) {
        item(key = "header", contentType = "header") {
            Text(
                text = "Remote folders",
                modifier = Modifier
                    .padding(bottom = AppSpacing.SectionHeaderPaddingBottom)
                    .semantics { heading() },
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
        }
        item(key = "pathBar", contentType = "pathBar") {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = AppSpacing.ItemGap),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = AppSpacing.LabelToValue, vertical = AppSpacing.LabelToValue),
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
            uploading -> item(key = "uploading", contentType = "progress") { OperationProgress("Uploading file…") }
            loading -> item(key = "loading", contentType = "progress") { OperationProgress("Reading folder…") }
            error != null -> item(key = "error", contentType = "error") { ErrorBanner(error.orEmpty()) }
            files.isEmpty() -> item(key = "empty", contentType = "empty") {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "This folder is empty.",
                        modifier = Modifier.padding(AppSpacing.CardPadding),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> itemsIndexed(
                items = files,
                key = { _, f -> f.path },
                contentType = { _, _ -> "remoteFile" },
            ) { index, file ->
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
    val colors = MaterialTheme.colorScheme
    val icon = when {
        file.isDirectory -> Icons.Rounded.Folder
        file.isVideo -> Icons.Rounded.VideoFile
        file.isAudio -> Icons.Rounded.AudioFile
        file.isImage -> Icons.Rounded.Image
        else -> Icons.AutoMirrored.Rounded.InsertDriveFile
    }
    val containerColor = when {
        file.isDirectory -> colors.primaryContainer
        file.isVideo -> colors.tertiaryContainer
        else -> colors.surfaceContainerHighest
    }
    val contentColor = when {
        file.isDirectory -> colors.onPrimaryContainer
        file.isVideo -> colors.onTertiaryContainer
        else -> colors.onSurfaceVariant
    }

    Surface(
        onClick = onClick,
        shape = shape,
        color = colors.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = AppSpacing.RowPaddingHorizontal,
                vertical = AppSpacing.RowPaddingVertical,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.IconWellCornerInactive),
        ) {
            Box(
                modifier = Modifier
                    .size(AppSpacing.IconWellSize)
                    .background(containerColor, RoundedCornerShape(AppSpacing.IconWellCornerInactive)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(AppSpacing.IconWellGlyph),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.bodyLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (file.isDirectory) "Folder" else formatBytes(file.size),
                    style = if (file.isDirectory) MaterialTheme.typography.bodySmall else SwiftFtpsThemeTokens.text.mono,
                    color = colors.onSurfaceVariant,
                )
            }
            if (file.isVideo || file.isAudio) {
                Icon(
                    imageVector = Icons.Rounded.PlayCircle,
                    contentDescription = "Stream",
                    tint = colors.primary,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

private fun resolveFileName(context: Context, uri: Uri): String? {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
            if (cursor.moveToFirst()) return cursor.getString(0)
        }
    return uri.lastPathSegment?.substringAfterLast('/')
}
