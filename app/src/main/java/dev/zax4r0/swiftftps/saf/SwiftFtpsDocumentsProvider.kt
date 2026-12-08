package dev.zax4r0.swiftftps.saf

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.util.Log
import dev.zax4r0.swiftftps.data.AppRepository
import dev.zax4r0.swiftftps.protocol.FtpsClient
import dev.zax4r0.swiftftps.protocol.RemoteFile
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Storage Access Framework (SAF) provider that mounts an active FTPS TLS 1.3 connection as
 * virtual Android storage.
 *
 * Appears natively in Android Files, VLC, MPV, MX Player, Solid Explorer, and any document picker.
 * Read opens use [StorageManager.openProxyFileDescriptor] for true random-access video seeking.
 */
class SwiftFtpsDocumentsProvider : DocumentsProvider() {
    private val ioExecutor = Executors.newCachedThreadPool()
    private val proxyThreads = Array(4) { idx ->
        HandlerThread("SwiftFTPS-ProxyFD-$idx").apply { start() }
    }
    private val proxyHandlers by lazy { proxyThreads.map { Handler(it.looper) } }
    private var nextHandlerIdx = 0

    // Short-lived metadata cache so media players and file pickers feel instantaneous
    private val fileCache = ConcurrentHashMap<String, RemoteFile>()

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_ROOT_PROJECTION)
        val ctx = context ?: return result
        val repo = AppRepository.get(ctx)
        val mount = repo.mountState.value
        val profile = mount.profile
        if (!mount.isMounted || profile == null) {
            return result
        }

        val title = profile.label.ifBlank { "SwiftFTPS" }
        val summary = "TLS 1.3 • ${profile.host}:${profile.port}"
        result.newRow().apply {
            add(Root.COLUMN_ROOT_ID, ROOT_ID)
            add(Root.COLUMN_DOCUMENT_ID, ROOT_DOC_ID)
            add(Root.COLUMN_TITLE, title)
            add(Root.COLUMN_SUMMARY, summary)
            add(
                Root.COLUMN_FLAGS,
                Root.FLAG_SUPPORTS_CREATE or Root.FLAG_SUPPORTS_IS_CHILD
            )
            add(Root.COLUMN_ICON, android.R.drawable.ic_menu_share)
            add(Root.COLUMN_MIME_TYPES, "*/*")
        }
        return result
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
        val path = docIdToPath(documentId)
        val file = resolveRemoteFile(path)
            ?: throw FileNotFoundException("Remote file not found: $path")
        includeFile(result, file)
        return result
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
        val client = activeClientOrThrow()
        val parentPath = docIdToPath(parentDocumentId)
        val children = try {
            client.listDirectory(parentPath)
        } catch (e: Exception) {
            Log.w(TAG, "queryChildDocuments failed for $parentPath", e)
            throw FileNotFoundException("Failed to list $parentPath: ${e.message}")
        }
        for (child in children) {
            fileCache[child.path] = child
            includeFile(result, child)
        }
        return result
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        val parent = docIdToPath(parentDocumentId)
        val child = docIdToPath(documentId)
        if (parent == "/") return child.startsWith("/")
        return child == parent || child.startsWith("$parent/")
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?,
    ): ParcelFileDescriptor {
        val ctx = context ?: throw FileNotFoundException("No context")
        val client = activeClientOrThrow()
        val path = docIdToPath(documentId)

        if (mode.contains("w")) {
            val pipe = ParcelFileDescriptor.createReliablePipe()
            val readEnd = pipe[0]
            val writeEnd = pipe[1]
            ioExecutor.execute {
                try {
                    ParcelFileDescriptor.AutoCloseInputStream(readEnd).use { input ->
                        client.uploadStream(path, input)
                    }
                    fileCache.remove(path)
                } catch (e: Exception) {
                    Log.w(TAG, "Write pipe failed for $path", e)
                    try { readEnd.closeWithError(e.message ?: "Upload failed") } catch (_: Exception) {}
                }
            }
            return writeEnd
        }

        val remoteFile = resolveRemoteFile(path)
            ?: throw FileNotFoundException("Remote file not found: $path")
        if (remoteFile.isDirectory) {
            throw FileNotFoundException("Cannot open directory as stream: $path")
        }

        val storageManager = ctx.getSystemService(Context.STORAGE_SERVICE) as StorageManager
        val handler = synchronized(this) {
            val h = proxyHandlers[nextHandlerIdx % proxyHandlers.size]
            nextHandlerIdx++
            h
        }
        val callback = FtpsProxyFileDescriptorCallback(
            client = client,
            remotePath = remoteFile.path,
            fileSize = remoteFile.size,
        )
        return storageManager.openProxyFileDescriptor(
            ParcelFileDescriptor.MODE_READ_ONLY,
            callback,
            handler,
        )
    }

    override fun createDocument(
        parentDocumentId: String,
        mimeType: String,
        displayName: String,
    ): String {
        val client = activeClientOrThrow()
        val parentPath = docIdToPath(parentDocumentId)
        val childPath = if (parentPath == "/") "/$displayName" else "$parentPath/$displayName"
        if (mimeType == Document.MIME_TYPE_DIR) {
            client.createDirectory(childPath)
            fileCache[childPath] = RemoteFile(displayName, childPath, true, 0L, System.currentTimeMillis())
        } else {
            // Create empty placeholder file so SAF clients can immediately openDocument("w")
            client.uploadStream(childPath, ByteArray(0).inputStream())
            fileCache[childPath] = RemoteFile(displayName, childPath, false, 0L, System.currentTimeMillis())
        }
        return pathToDocId(childPath)
    }

    override fun deleteDocument(documentId: String) {
        val client = activeClientOrThrow()
        val path = docIdToPath(documentId)
        val file = resolveRemoteFile(path)
        client.delete(path, file?.isDirectory == true)
        fileCache.remove(path)
    }

    override fun renameDocument(documentId: String, displayName: String): String {
        val client = activeClientOrThrow()
        val oldPath = docIdToPath(documentId)
        val parent = FtpsClient.parentDirOf(oldPath)
        val newPath = if (parent == "/") "/$displayName" else "$parent/$displayName"
        client.rename(oldPath, newPath)
        fileCache.remove(oldPath)
        return pathToDocId(newPath)
    }

    private fun resolveRemoteFile(path: String): RemoteFile? {
        if (path == "/") {
            return RemoteFile("/", "/", true, 0L, System.currentTimeMillis())
        }
        fileCache[path]?.let { return it }
        val client = activeClientOrThrow()
        val stat = try { client.stat(path) } catch (_: Exception) { null }
        if (stat != null) {
            fileCache[path] = stat
            return stat
        }
        // Fallback: list parent directory
        val parent = FtpsClient.parentDirOf(path)
        val items = try { client.listDirectory(parent) } catch (_: Exception) { emptyList() }
        for (item in items) fileCache[item.path] = item
        return fileCache[path]
    }

    private fun includeFile(cursor: MatrixCursor, file: RemoteFile) {
        val flags = if (file.isDirectory) {
            Document.FLAG_DIR_SUPPORTS_CREATE or Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME
        } else {
            Document.FLAG_SUPPORTS_WRITE or Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME
        }
        cursor.newRow().apply {
            add(Document.COLUMN_DOCUMENT_ID, pathToDocId(file.path))
            add(Document.COLUMN_DISPLAY_NAME, if (file.path == "/") "SwiftFTPS Root" else file.name)
            add(Document.COLUMN_MIME_TYPE, file.mimeType)
            add(Document.COLUMN_SIZE, if (file.isDirectory) null else file.size)
            add(Document.COLUMN_LAST_MODIFIED, file.lastModifiedMillis)
            add(Document.COLUMN_FLAGS, flags)
        }
    }

    private fun activeClientOrThrow(): FtpsClient {
        val ctx = context ?: throw FileNotFoundException("Provider has no context")
        return AppRepository.get(ctx).activeClient
            ?: throw FileNotFoundException("SwiftFTPS is not currently mounted")
    }

    companion object {
        const val AUTHORITY = "dev.zax4r0.swiftftps.documents"
        private const val ROOT_ID = "swiftftps_root"
        private const val ROOT_DOC_ID = "ftps:/"
        private const val TAG = "SwiftFtpsDocProvider"

        private val DEFAULT_ROOT_PROJECTION = arrayOf(
            Root.COLUMN_ROOT_ID,
            Root.COLUMN_DOCUMENT_ID,
            Root.COLUMN_TITLE,
            Root.COLUMN_SUMMARY,
            Root.COLUMN_FLAGS,
            Root.COLUMN_ICON,
            Root.COLUMN_MIME_TYPES,
        )

        private val DEFAULT_DOCUMENT_PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_FLAGS,
        )

        fun pathToDocId(path: String): String = "ftps:${FtpsClient.normalizeRemotePath(path)}"

        fun docIdToPath(docId: String): String =
            FtpsClient.normalizeRemotePath(docId.removePrefix("ftps:"))

        fun buildDocumentUri(remotePath: String): Uri =
            DocumentsContract.buildDocumentUri(AUTHORITY, pathToDocId(remotePath))

        fun buildTreeUri(): Uri =
            DocumentsContract.buildRootUri(AUTHORITY, ROOT_ID)

        fun notifyRootsChanged(context: Context) {
            context.contentResolver.notifyChange(
                DocumentsContract.buildRootsUri(AUTHORITY),
                null,
            )
        }
    }
}
