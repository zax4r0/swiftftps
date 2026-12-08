package dev.zax4r0.swiftftps.protocol

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes
import java.nio.channels.Channels

internal class StoragePath private constructor(val value: String) {
    val isRoot get() = value == "/"
    val name get() = value.substringAfterLast('/')
    val parent get() = StoragePath(value.substringBeforeLast('/').ifEmpty { "/" })

    fun resolve(argument: String): StoragePath {
        var path = if (argument.startsWith('/')) ROOT else this
        for (segment in argument.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> {
                    if (path.isRoot) throw IOException("Outside shared folder")
                    path = path.parent
                }
                else -> path = path.child(segment)
            }
        }
        return path
    }

    fun child(name: String): StoragePath {
        if (!validName(name)) throw IOException("Invalid file name")
        return StoragePath("${value.trimEnd('/')}/$name")
    }

    companion object {
        val ROOT = StoragePath("/")
        fun validName(name: String) = name.isNotEmpty() && name != "." && name != ".." &&
            name.none { it == '/' || it.isISOControl() }
    }
}

internal interface ServerStorage {
    fun stat(path: StoragePath): RemoteFile?
    fun list(path: StoragePath): List<RemoteFile>
    fun read(path: StoragePath, offset: Long): InputStream
    fun write(path: StoragePath, offset: Long): OutputStream
    fun mkdir(path: StoragePath): Boolean
    fun delete(path: StoragePath, directory: Boolean): Boolean
    fun rename(source: StoragePath, destination: StoragePath): Boolean
    fun storageSpace(): Pair<Long, Long>? = null
}

internal class LocalServerStorage(rootPath: String) : ServerStorage {
    private val root = File(rootPath).canonicalFile.also {
        require(rootPath.isNotBlank() && it.isDirectory) { "Select a shared folder" }
    }

    private fun file(path: StoragePath): File {
        val target = File(root, path.value.removePrefix("/")).canonicalFile
        if (!target.toPath().startsWith(root.toPath())) throw IOException("Outside shared folder")
        return target
    }

    override fun stat(path: StoragePath): RemoteFile? {
        val target = file(path)
        if (!target.exists()) return null
        return RemoteFile(path.name, path.value, target.isDirectory, target.length(), target.lastModified())
    }

    override fun list(path: StoragePath): List<RemoteFile> {
        val names = file(path).list() ?: throw IOException("Cannot list directory")
        return names.filter(StoragePath::validName).mapNotNull { name ->
            try { stat(path.child(name)) } catch (_: IOException) { null }
        }
    }

    override fun read(path: StoragePath, offset: Long): InputStream {
        val input = FileInputStream(file(path))
        try {
            input.channel.position(offset)
            return input
        } catch (e: Exception) {
            input.close()
            throw e
        }
    }

    override fun write(path: StoragePath, offset: Long): OutputStream {
        val target = file(path)
        if (target == root) throw IOException("Cannot write to root")
        target.parentFile?.mkdirs()
        if (offset == 0L) return FileOutputStream(target)
        val channel = Files.newByteChannel(target.toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
        try {
            return Channels.newOutputStream(channel.position(offset))
        } catch (e: Exception) {
            channel.close()
            throw e
        }
    }

    override fun mkdir(path: StoragePath): Boolean = file(path).let { it.isDirectory || it.mkdirs() }

    override fun delete(path: StoragePath, directory: Boolean): Boolean {
        val target = file(path)
        if (target == root || !target.exists() || target.isDirectory != directory) return false
        if (!directory) return target.delete()
        Files.walkFileTree(target.toPath(), object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                Files.delete(file)
                return FileVisitResult.CONTINUE
            }

            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                if (exc != null) throw exc
                Files.delete(dir)
                return FileVisitResult.CONTINUE
            }
        })
        return true
    }

    override fun rename(source: StoragePath, destination: StoragePath): Boolean {
        val from = file(source)
        val to = file(destination)
        return from != root && to != root && from.renameTo(to)
    }

    override fun storageSpace(): Pair<Long, Long>? =
        if (root.totalSpace > 0L) root.usableSpace to root.totalSpace else null
}
