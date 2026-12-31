package dev.zax4r0.swiftftps.protocol

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.Locale
import javax.net.ssl.SSLSocket

/**
 * Per-client mutable control-session state passed to authenticated command handlers.
 */
internal class FtpsServerSession(
    val storage: ServerStorage,
    val config: ServerConfig,
    val socket: () -> Socket,
    val send: (String) -> Unit,
    val openDataSocket: () -> SSLSocket?,
    val closePassive: () -> Unit,
    val setPassive: (ServerSocket) -> Unit,
    val transfer: (InputStream, OutputStream) -> Unit,
    val streamBufferSize: Int,
) {
    var currentDir: StoragePath = StoragePath.ROOT
    var restOffset: Long = 0L
    var renameFrom: StoragePath? = null
}

/**
 * Dispatches authenticated Explicit FTPS filesystem, metadata, passive-mode, and transfer commands.
 */
internal fun handleAuthenticatedFtpsCommand(
    session: FtpsServerSession,
    cmd: String,
    arg: String,
) {
    val storage = session.storage
    val send = session.send
    try {
        when (cmd) {
            "TYPE" -> send("200 Type set to $arg")
            "PWD", "XPWD" -> send("257 \"${session.currentDir.value}\" is current directory")
            "CWD", "XCWD", "CDUP", "XCUP" -> handleChangeDirectory(session, cmd, arg)
            "SIZE", "MDTM" -> handleStatCommand(session, cmd, arg)
            "XDSK" -> {
                val space = storage.storageSpace()
                if (space != null) send("213 ${space.first} ${space.second}")
                else send("550 Storage space unavailable")
            }
            "AVBL" -> {
                val space = storage.storageSpace()
                if (space != null) send("213 ${space.first}")
                else send("550 Storage space unavailable")
            }
            "REST" -> {
                val parsed = arg.toLongOrNull()
                if (parsed != null && parsed >= 0L) {
                    session.restOffset = parsed
                    send("350 Restarting at ${session.restOffset}")
                } else {
                    send("501 Invalid REST offset")
                }
            }
            "EPSV" -> handleEpsv(session)
            "PASV" -> handlePasv(session)
            "MLST" -> handleMlst(session, arg)
            "MLSD", "LIST" -> handleDirectoryListing(session, cmd, arg)
            "RETR", "STOR" -> handleTransferCommand(session, cmd, arg)
            "MKD", "XMKD", "DELE", "RMD", "XRMD", "RNFR", "RNTO" -> handleMutationCommand(session, cmd, arg)
            "ABOR" -> {
                session.closePassive()
                send("226 ABOR complete")
            }
            else -> send("502 Command $cmd not implemented")
        }
    } catch (_: Exception) {
        send("550 Shared file or folder unavailable")
    }
}

private fun handleChangeDirectory(session: FtpsServerSession, cmd: String, arg: String) {
    val target = if (cmd == "CDUP" || cmd == "XCUP") session.currentDir.parent else session.currentDir.resolve(arg)
    if (session.storage.stat(target)?.isDirectory == true) {
        session.currentDir = target
        session.restOffset = 0L
        session.send("250 Directory changed to ${session.currentDir.value}")
    } else {
        session.send("550 Directory not found")
    }
}

private fun handleStatCommand(session: FtpsServerSession, cmd: String, arg: String) {
    val file = session.storage.stat(session.currentDir.resolve(arg))
    when {
        file == null -> session.send("550 File not found")
        cmd == "MDTM" -> session.send("213 ${FtpsServerFormatting.formatMlsdTime(file.lastModifiedMillis)}")
        file.isDirectory -> session.send("550 Expected a file")
        else -> session.send("213 ${file.size}")
    }
}

private fun handleEpsv(session: FtpsServerSession) {
    session.closePassive()
    val ps = ServerSocket(0, 8, session.socket().localAddress)
    ps.reuseAddress = true
    session.setPassive(ps)
    session.send("229 Entering Extended Passive Mode (|||${ps.localPort}|)")
}

private fun handlePasv(session: FtpsServerSession) {
    session.closePassive()
    val localAddr = session.socket().localAddress
    val ps = ServerSocket(0, 8, localAddr)
    ps.reuseAddress = true
    session.setPassive(ps)
    val ipBytes = if (localAddr is Inet4Address) {
        localAddr.address
    } else {
        InetAddress.getByName(FtpsServerFormatting.getLocalIpv4Addresses().firstOrNull() ?: "127.0.0.1").address
    }
    val p1 = (ps.localPort shr 8) and 0xFF
    val p2 = ps.localPort and 0xFF
    val ipTuple = ipBytes.joinToString(",") { (it.toInt() and 0xFF).toString() }
    session.send("227 Entering Passive Mode ($ipTuple,$p1,$p2)")
}

private fun handleMlst(session: FtpsServerSession, arg: String) {
    val file = session.storage.stat(session.currentDir.resolve(arg))
    if (file != null) {
        session.send("250-Listing ${file.path}")
        session.send(" ${FtpsServerFormatting.formatMlsdEntry(file, session.config.readOnly)}")
        session.send("250 End")
    } else {
        session.send("550 Not found")
    }
}

private fun handleDirectoryListing(session: FtpsServerSession, cmd: String, arg: String) {
    val cleanArg = if (cmd == "LIST" && arg.startsWith("-")) arg.substringAfter(' ', "") else arg
    val path = session.currentDir.resolve(cleanArg)
    val file = session.storage.stat(path)
    if (file == null || (cmd == "MLSD" && !file.isDirectory)) {
        session.send("550 Not found")
        return
    }
    val entries = when {
        !file.isDirectory -> listOf(file)
        cmd == "MLSD" -> session.storage.list(path).sortedWith(
            compareByDescending<RemoteFile> { it.isDirectory }.thenBy { it.name.lowercase(Locale.US) }
        )
        else -> session.storage.list(path).sortedBy { it.name.lowercase(Locale.US) }
    }
    session.send("150 Opening TLS data connection for $cmd")
    val data = session.openDataSocket() ?: return
    try {
        data.use { ds ->
            val out = BufferedWriter(OutputStreamWriter(ds.outputStream, StandardCharsets.UTF_8))
            for (entry in entries) {
                out.write(
                    if (cmd == "MLSD") FtpsServerFormatting.formatMlsdEntry(entry, session.config.readOnly)
                    else FtpsServerFormatting.formatUnixListEntry(entry)
                )
                out.write("\r\n")
            }
            out.flush()
        }
        session.send("226 Transfer complete")
    } catch (_: IOException) {
        session.send("426 Transfer aborted")
    }
}

private fun handleTransferCommand(session: FtpsServerSession, cmd: String, arg: String) {
    val offset = session.restOffset
    session.restOffset = 0L
    if (cmd == "STOR" && session.config.readOnly) {
        session.send("550 Server is in read-only mode")
        return
    }
    val path = session.currentDir.resolve(arg)
    val file = session.storage.stat(path)
    if (arg.isEmpty() || path.isRoot || file?.isDirectory == true || (file == null && cmd == "RETR")) {
        session.send("550 File unavailable")
        return
    }
    session.send("150 Opening TLS data connection for $cmd")
    val data = session.openDataSocket() ?: return
    try {
        data.use { ds ->
            if (cmd == "RETR") {
                session.storage.read(path, offset).use { input ->
                    session.transfer(input, BufferedOutputStream(ds.outputStream, session.streamBufferSize))
                }
            } else {
                session.storage.write(path, offset).use { output ->
                    session.transfer(BufferedInputStream(ds.inputStream, session.streamBufferSize), output)
                }
            }
        }
        session.send("226 Transfer complete")
    } catch (_: Exception) {
        session.send("426 Transfer aborted")
    }
}

private fun handleMutationCommand(session: FtpsServerSession, cmd: String, arg: String) {
    val from = session.renameFrom
    session.renameFrom = null
    if (session.config.readOnly) {
        session.send("550 Server is in read-only mode")
        return
    }
    val path = session.currentDir.resolve(arg)
    if (arg.isEmpty() || path.isRoot) {
        session.send("550 Invalid path")
        return
    }
    when (cmd) {
        "MKD", "XMKD" -> if (session.storage.mkdir(path)) {
            session.send("257 \"${path.value}\" directory created")
        } else session.send("550 Failed to create directory")
        "RNFR" -> if (session.storage.stat(path) != null) {
            session.renameFrom = path
            session.send("350 Ready for RNTO")
        } else session.send("550 Source not found")
        "RNTO" -> if (from != null && session.storage.rename(from, path)) {
            session.send("250 Renamed successfully")
        } else session.send("550 Rename failed")
        else -> if (session.storage.delete(path, directory = cmd != "DELE")) {
            session.send("250 Deleted")
        } else session.send("550 Failed to delete")
    }
}
