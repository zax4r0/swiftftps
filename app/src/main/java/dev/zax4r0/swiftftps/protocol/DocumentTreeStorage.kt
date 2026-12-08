package dev.zax4r0.swiftftps.protocol

import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.webkit.MimeTypeMap
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale

internal class DocumentTreeStorage(
    private val resolver: ContentResolver,
    config: ServerConfig,
) : ServerStorage {
    private val tree = Uri.parse(config.rootPath)
    private val rootId: String

    init {
        require(tree.scheme == ContentResolver.SCHEME_CONTENT && DocumentsContract.isTreeUri(tree)) {
            "Choose a shared folder before starting the server"
        }
        require(resolver.persistedUriPermissions.any {
            it.uri == tree && it.isReadPermission && (config.readOnly || it.isWritePermission)
        }) { "Choose the shared folder again to grant access" }
        rootId = DocumentsContract.getTreeDocumentId(tree)
        require(stat(StoragePath.ROOT)?.isDirectory == true) { "The shared folder is unavailable" }
    }

    private data class Entry(val id: String, val file: RemoteFile)

    private fun uri(id: String): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    private fun query(uri: Uri, read: (Cursor) -> Entry?): List<Entry> {
        val cursor = resolver.query(uri, COLUMNS, null, null, null)
            ?: throw IOException("Shared folder unavailable")
        return cursor.use {
            if (it.extras.getBoolean(DocumentsContract.EXTRA_LOADING) ||
                it.extras.getString(DocumentsContract.EXTRA_ERROR) != null
            ) throw IOException("Shared folder unavailable")
            buildList {
                while (it.moveToNext()) read(it)?.let { entry -> add(entry) }
            }
        }
    }

    private fun Cursor.entry(path: StoragePath) = Entry(
        getString(0),
        RemoteFile(path.name, path.value, getString(2) == Document.MIME_TYPE_DIR, getLong(3), getLong(4)),
    )

    private fun children(parentId: String, parent: StoragePath): List<Entry> =
        query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)) { cursor ->
            val name = cursor.getString(1)
            if (name != null && StoragePath.validName(name) && cursor.getString(0) != rootId) {
                cursor.entry(parent.child(name))
            } else null
        }

    private fun child(parent: Entry, path: StoragePath, name: String): Entry? {
        if (!parent.file.isDirectory) throw IOException("Expected a folder")
        val matches = children(parent.id, path).filter { it.file.name == name }
        if (matches.size > 1) throw IOException("Ambiguous file name")
        return matches.firstOrNull()
    }

    private fun find(path: StoragePath, createDirectories: Boolean = false): Entry? {
        var parent = StoragePath.ROOT
        var entry = query(uri(rootId)) { it.entry(parent) }.singleOrNull() ?: return null
        for (name in path.value.split('/').filter { it.isNotEmpty() }) {
            val next = child(entry, parent, name) ?: if (createDirectories) {
                create(entry, parent.child(name), Document.MIME_TYPE_DIR)
            } else return null
            parent = parent.child(name)
            entry = next
        }
        return entry
    }

    private fun create(parent: Entry, path: StoragePath, mime: String): Entry {
        val created = DocumentsContract.createDocument(resolver, uri(parent.id), mime, path.name)
            ?: throw IOException("Cannot create document")
        val id = DocumentsContract.getDocumentId(created)
        if (id == rootId) throw IOException("Invalid document")
        val entry = query(uri(id)) {
            if (it.getString(1) == path.name) it.entry(path) else null
        }.singleOrNull()
        if (entry == null) {
            // Providers may add a suffix on a name collision. FTP requires the exact name.
            DocumentsContract.deleteDocument(resolver, uri(id))
            throw IOException("Provider could not create the requested name")
        }
        return entry
    }

    override fun stat(path: StoragePath): RemoteFile? = find(path)?.file

    override fun list(path: StoragePath): List<RemoteFile> {
        val entry = find(path) ?: throw IOException("Folder unavailable")
        return children(entry.id, path).map { it.file }
    }

    override fun read(path: StoragePath, offset: Long): InputStream {
        val entry = find(path) ?: throw IOException("File unavailable")
        val fd = resolver.openFileDescriptor(uri(entry.id), "r") ?: throw IOException("Cannot read file")
        val input = ParcelFileDescriptor.AutoCloseInputStream(fd)
        try {
            if (offset > 0) {
                try {
                    Os.lseek(fd.fileDescriptor, offset, OsConstants.SEEK_SET)
                } catch (e: ErrnoException) {
                    if (e.errno != OsConstants.ESPIPE) throw e
                    // Cloud providers may stream through a pipe.
                    var remaining = offset
                    val buffer = ByteArray(65536)
                    while (remaining > 0L) {
                        val count = input.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
                        if (count <= 0) break
                        remaining -= count
                    }
                }
            }
            return input
        } catch (e: Exception) {
            input.close()
            throw e
        }
    }

    @Synchronized
    override fun write(path: StoragePath, offset: Long): OutputStream {
        if (path.isRoot) throw IOException("Cannot write to root")
        val parent = find(path.parent, createDirectories = true) ?: throw IOException("Folder unavailable")
        val entry = child(parent, path.parent, path.name) ?: run {
            val ext = path.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
            create(parent, path, mime)
        }
        if (entry.file.isDirectory) throw IOException("Expected a file")
        val mode = if (offset == 0L) "wt" else "rw"
        val fd = resolver.openFileDescriptor(uri(entry.id), mode) ?: throw IOException("Cannot write file")
        try {
            if (offset > 0L) Os.lseek(fd.fileDescriptor, offset, OsConstants.SEEK_SET)
            return ParcelFileDescriptor.AutoCloseOutputStream(fd)
        } catch (e: Exception) {
            fd.close()
            throw e
        }
    }

    @Synchronized
    override fun mkdir(path: StoragePath) = find(path, createDirectories = true)?.file?.isDirectory == true

    @Synchronized
    override fun delete(path: StoragePath, directory: Boolean): Boolean {
        val entry = find(path) ?: return false
        return entry.id != rootId && entry.file.isDirectory == directory &&
            DocumentsContract.deleteDocument(resolver, uri(entry.id))
    }

    @Synchronized
    override fun rename(source: StoragePath, destination: StoragePath): Boolean {
        if (source.isRoot || destination.isRoot || destination.value.startsWith("${source.value}/")) return false
        val entry = find(source) ?: return false
        if (entry.id == rootId) return false
        if (source.value == destination.value) return true
        if (find(destination) != null) return false
        if (source.parent.value == destination.parent.value) {
            return DocumentsContract.renameDocument(resolver, uri(entry.id), destination.name) != null
        }
        // SAF exposes a move and a rename as separate mutations. Only perform atomic requests.
        if (source.name != destination.name) return false
        val oldParent = find(source.parent) ?: return false
        val newParent = find(destination.parent) ?: return false
        return newParent.file.isDirectory && DocumentsContract.moveDocument(
            resolver, uri(entry.id), uri(oldParent.id), uri(newParent.id),
        ) != null
    }

    override fun storageSpace(): Pair<Long, Long>? = runCatching {
        val volume = rootId.substringBefore(':', "")
        val path = if (volume.isNotEmpty() && !volume.equals("primary", ignoreCase = true)) {
            File("/storage/$volume").takeIf { it.exists() } ?: Environment.getExternalStorageDirectory()
        } else {
            Environment.getExternalStorageDirectory()
        }
        val stat = StatFs(path.absolutePath)
        val avail = stat.availableBytes
        val total = stat.totalBytes
        if (total > 0L) avail to total else null
    }.getOrNull()

    private companion object {
        val COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED,
        )
    }
}
