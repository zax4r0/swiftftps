package dev.zax4r0.swiftftps.protocol

import android.util.Log
import dev.zax4r0.swiftftps.crypto.TlsCertManager
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket

/**
 * Strict, high-performance Explicit FTPS (RFC 4217) server over TLS 1.3 / TLS 1.2.
 *
 * Security guarantees:
 * - Plaintext USER/PASS is rejected (`534 Policy requires AUTH TLS`).
 * - Unencrypted data transfers are rejected (`522 Policy requires PROT P`).
 * - All paths are canonicalized and strictly jailed inside [config.rootPath].
 *
 * Performance tuning for 4K video streaming:
 * - 512 KB TCP send/receive buffers + `TCP_NODELAY`.
 * - 256 KB streaming chunk transfers via `RandomAccessFile` with instant `REST <offset>` seeking.
 * - Full `EPSV` + `PASV`, `MLSD`, `MLST`, `SIZE`, `MDTM`, `RETR`, `STOR`, `MKD`, `DELE`, `RMD`, `RNFR`/`RNTO`.
 */
class FtpsServer(
    private val config: ServerConfig,
    private val sslContext: SSLContext,
    private val onStatsChanged: (activeClients: Int, totalBytes: Long) -> Unit = { _, _ -> },
    private val onPairingRequest: ((deviceName: String, remoteIp: String) -> Boolean)? = null,
) {
    private val running = AtomicBoolean(false)
    private val activeClients = AtomicInteger(0)
    private val totalBytes = AtomicLong(0L)
    private val clientSockets = CopyOnWriteArraySet<Socket>()

    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var executor: ExecutorService? = null

    private val rootCanonical: File = File(config.rootPath).canonicalFile

    fun start() {
        if (!running.compareAndSet(false, true)) return
        val ss = ServerSocket(config.port, 32, InetAddress.getByName("0.0.0.0"))
        ss.reuseAddress = true
        serverSocket = ss
        executor = Executors.newCachedThreadPool()

        acceptThread = Thread({
            while (running.get()) {
                try {
                    val client = ss.accept()
                    client.tcpNoDelay = true
                    client.soTimeout = CONTROL_TIMEOUT_MS
                    clientSockets.add(client)
                    executor?.execute { handleClient(client) }
                } catch (_: SocketException) {
                    if (!running.get()) break
                } catch (e: Exception) {
                    if (running.get()) Log.w(TAG, "Accept error", e)
                }
            }
        }, "SwiftFTPS-Accept").apply { start() }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        try {
            serverSocket?.close()
        } catch (_: Exception) {}
        serverSocket = null
        clientSockets.forEach {
            try { it.close() } catch (_: Exception) {}
        }
        clientSockets.clear()
        executor?.shutdownNow()
        executor = null
        acceptThread?.interrupt()
        acceptThread = null
        activeClients.set(0)
        onStatsChanged(0, totalBytes.get())
    }

    private fun handleClient(initialSocket: Socket) {
        val count = activeClients.incrementAndGet()
        onStatsChanged(count, totalBytes.get())

        var socket = initialSocket
        var reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
        var writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))

        var isTls = false
        var dataProtected = false
        var pendingUser: String? = null
        var authenticated = false
        var currentDir = rootCanonical
        var restOffset = 0L
        var renameFrom: File? = null
        var passiveServer: ServerSocket? = null

        fun send(line: String) {
            writer.write(line)
            writer.write("\r\n")
            writer.flush()
        }

        fun closePassive() {
            try { passiveServer?.close() } catch (_: Exception) {}
            passiveServer = null
        }

        fun openDataSocket(): SSLSocket? {
            if (!isTls || !dataProtected) {
                send("522 Data connection requires TLS (send PBSZ 0 and PROT P)")
                return null
            }
            val ps = passiveServer
            if (ps == null) {
                send("425 Use EPSV or PASV first")
                return null
            }
            return try {
                ps.soTimeout = DATA_ACCEPT_TIMEOUT_MS
                val raw = ps.accept()
                closePassive()
                raw.tcpNoDelay = true
                raw.sendBufferSize = SOCKET_BUF_SIZE
                raw.receiveBufferSize = SOCKET_BUF_SIZE
                val sslData = sslContext.socketFactory.createSocket(
                    raw,
                    raw.inetAddress.hostAddress,
                    raw.port,
                    true,
                ) as SSLSocket
                sslData.useClientMode = false
                TlsCertManager.configureModernTls(sslData)
                sslData.soTimeout = DATA_IO_TIMEOUT_MS
                sslData.startHandshake()
                sslData
            } catch (e: Exception) {
                closePassive()
                Log.w(TAG, "Data socket open failed", e)
                send("425 Can't open TLS data connection")
                null
            }
        }

        fun resolvePath(arg: String?): File? {
            if (arg.isNullOrBlank()) return currentDir
            val raw = if (arg.startsWith("/")) {
                File(rootCanonical, arg.removePrefix("/"))
            } else {
                File(currentDir, arg)
            }
            val canonical = try { raw.canonicalFile } catch (_: Exception) { return null }
            val rootPath = rootCanonical.path
            val targetPath = canonical.path
            return if (targetPath == rootPath || targetPath.startsWith("$rootPath/")) {
                canonical
            } else {
                null
            }
        }

        fun virtualPath(file: File): String {
            val rootPath = rootCanonical.path
            val targetPath = file.canonicalPath
            if (targetPath == rootPath) return "/"
            return targetPath.removePrefix(rootPath).ifEmpty { "/" }
        }

        try {
            send("220 SwiftFTPS TLS 1.3 Server Ready (AUTH TLS required)")

            while (running.get() && !socket.isClosed) {
                val rawLine = reader.readLine() ?: break
                val trimmed = rawLine.trim()
                if (trimmed.isEmpty()) continue

                val spaceIdx = trimmed.indexOf(' ')
                val cmd = (if (spaceIdx >= 0) trimmed.substring(0, spaceIdx) else trimmed)
                    .uppercase(Locale.US)
                val arg = if (spaceIdx >= 0) trimmed.substring(spaceIdx + 1) else ""

                // Enforce strict TLS before any auth or file operation
                if (!isTls && cmd !in setOf("AUTH", "FEAT", "OPTS", "NOOP", "QUIT", "SYST")) {
                    send("534 Policy requires AUTH TLS before $cmd")
                    continue
                }

                when (cmd) {
                    "AUTH" -> {
                        if (arg.equals("TLS", ignoreCase = true) || arg.equals("SSL", ignoreCase = true)) {
                            if (isTls) {
                                send("234 Already using TLS")
                            } else {
                                send("234 Proceed with TLS negotiation")
                                val sslSock = sslContext.socketFactory.createSocket(
                                    socket,
                                    socket.inetAddress.hostAddress,
                                    socket.port,
                                    true,
                                ) as SSLSocket
                                sslSock.useClientMode = false
                                TlsCertManager.configureModernTls(sslSock)
                                sslSock.tcpNoDelay = true
                                sslSock.soTimeout = CONTROL_TIMEOUT_MS
                                sslSock.startHandshake()
                                clientSockets.remove(socket)
                                socket = sslSock
                                clientSockets.add(socket)
                                reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
                                writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))
                                isTls = true
                            }
                        } else {
                            send("504 Unsupported AUTH mechanism; use AUTH TLS")
                        }
                    }

                    "FEAT" -> {
                        send("211-Features:")
                        send(" AUTH TLS")
                        send(" PBSZ")
                        send(" PROT")
                        send(" UTF8")
                        send(" SIZE")
                        send(" MDTM")
                        send(" REST STREAM")
                        send(" EPSV")
                        send(" PASV")
                        send(" MLST type*;size*;modify*;perm*;")
                        send(" MLSD")
                        send(" XPAIR")
                        send("211 End")
                    }

                    "SYST" -> send("215 UNIX Type: L8")
                    "NOOP" -> send("200 OK")
                    "OPTS" -> send("200 OK")
                    "QUIT" -> {
                        send("221 Goodbye")
                        break
                    }

                    "PBSZ" -> {
                        if (arg == "0") send("200 PBSZ=0") else send("501 Only PBSZ 0 is supported")
                    }

                    "PROT" -> {
                        when (arg.uppercase(Locale.US)) {
                            "P" -> {
                                dataProtected = true
                                send("200 Protection level set to Private (TLS)")
                            }
                            else -> {
                                dataProtected = false
                                send("534 Policy requires PROT P (encrypted data channel)")
                            }
                        }
                    }

                    "USER" -> {
                        pendingUser = arg
                        send("331 Password required for $arg")
                    }

                    "PASS" -> {
                        if (pendingUser == config.username && arg == config.password && config.password.isNotEmpty()) {
                            authenticated = true
                            send("230 Logged in over TLS")
                        } else {
                            authenticated = false
                            send("530 Authentication failed")
                        }
                    }

                    "XPAIR" -> {
                        val handler = onPairingRequest
                        if (handler == null) {
                            send("502 Pairing not enabled on server")
                        } else {
                            val deviceName = arg.trim().ifBlank { "Android device" }.take(48)
                            val remoteIp = socket.inetAddress.hostAddress ?: "unknown"
                            val approved = try {
                                handler(deviceName, remoteIp)
                            } catch (_: Exception) {
                                false
                            }
                            if (approved && config.password.isNotEmpty()) {
                                send("235 ${config.username} ${config.password}")
                            } else {
                                send("530 Pairing denied or timed out")
                            }
                        }
                    }

                    else -> {
                        if (!authenticated) {
                            send("530 Please login with USER and PASS")
                            continue
                        }
                        when (cmd) {
                            "TYPE" -> send("200 Type set to $arg")
                            "PWD", "XPWD" -> send("257 \"${virtualPath(currentDir)}\" is current directory")
                            "CWD", "XCWD" -> {
                                val target = resolvePath(arg)
                                if (target != null && target.exists() && target.isDirectory) {
                                    currentDir = target
                                    restOffset = 0L
                                    send("250 Directory changed to ${virtualPath(currentDir)}")
                                } else {
                                    send("550 Directory not found")
                                }
                            }
                            "CDUP", "XCUP" -> {
                                val parent = currentDir.parentFile
                                if (parent != null && resolvePath(virtualPath(parent)) != null) {
                                    currentDir = parent.canonicalFile
                                } else {
                                    currentDir = rootCanonical
                                }
                                send("250 Directory changed to ${virtualPath(currentDir)}")
                            }
                            "SIZE" -> {
                                val target = resolvePath(arg)
                                if (target != null && target.exists() && target.isFile) {
                                    send("213 ${target.length()}")
                                } else {
                                    send("550 File not found")
                                }
                            }
                            "MDTM" -> {
                                val target = resolvePath(arg)
                                if (target != null && target.exists()) {
                                    send("213 ${formatMlsdTime(target.lastModified())}")
                                } else {
                                    send("550 File not found")
                                }
                            }
                            "REST" -> {
                                val parsed = arg.toLongOrNull()
                                if (parsed != null && parsed >= 0L) {
                                    restOffset = parsed
                                    send("350 Restarting at $restOffset")
                                } else {
                                    send("501 Invalid REST offset")
                                }
                            }
                            "EPSV" -> {
                                closePassive()
                                val ps = ServerSocket(0, 8, socket.localAddress)
                                ps.reuseAddress = true
                                passiveServer = ps
                                send("229 Entering Extended Passive Mode (|||${ps.localPort}|)")
                            }
                            "PASV" -> {
                                closePassive()
                                val localAddr = socket.localAddress
                                val ps = ServerSocket(0, 8, localAddr)
                                ps.reuseAddress = true
                                passiveServer = ps
                                val ipBytes = if (localAddr is Inet4Address) {
                                    localAddr.address
                                } else {
                                    InetAddress.getByName(getLocalIpv4Addresses().firstOrNull() ?: "127.0.0.1").address
                                }
                                val p1 = (ps.localPort shr 8) and 0xFF
                                val p2 = ps.localPort and 0xFF
                                val ipTuple = ipBytes.joinToString(",") { (it.toInt() and 0xFF).toString() }
                                send("227 Entering Passive Mode ($ipTuple,$p1,$p2)")
                            }
                            "MLST" -> {
                                val target = resolvePath(arg.ifBlank { null })
                                if (target != null && target.exists()) {
                                    send("250-Listing ${virtualPath(target)}")
                                    send(" ${formatMlsdEntry(target, useFullName = false)}")
                                    send("250 End")
                                } else {
                                    send("550 Not found")
                                }
                            }
                            "MLSD" -> {
                                val dir = resolvePath(arg.ifBlank { null })
                                if (dir == null || !dir.exists() || !dir.isDirectory) {
                                    send("550 Directory not found")
                                } else {
                                    send("150 Opening TLS data connection for MLSD")
                                    val dataSock = openDataSocket()
                                    if (dataSock != null) {
                                        try {
                                            dataSock.use { ds ->
                                                val out = BufferedWriter(OutputStreamWriter(ds.outputStream, StandardCharsets.UTF_8))
                                                val entries = dir.listFiles()?.sortedWith(
                                                    compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase(Locale.US) }
                                                ).orEmpty()
                                                for (entry in entries) {
                                                    out.write(formatMlsdEntry(entry, useFullName = false))
                                                    out.write("\r\n")
                                                }
                                                out.flush()
                                            }
                                            send("226 Transfer complete")
                                        } catch (e: Exception) {
                                            Log.w(TAG, "MLSD error", e)
                                            send("426 Transfer aborted")
                                        }
                                    }
                                }
                            }
                            "LIST" -> {
                                val cleanArg = arg.trim().let { if (it.startsWith("-")) it.substringAfter(' ', "") else it }
                                val dir = resolvePath(cleanArg.ifBlank { null })
                                if (dir == null || !dir.exists()) {
                                    send("550 Not found")
                                } else {
                                    send("150 Opening TLS data connection for LIST")
                                    val dataSock = openDataSocket()
                                    if (dataSock != null) {
                                        try {
                                            dataSock.use { ds ->
                                                val out = BufferedWriter(OutputStreamWriter(ds.outputStream, StandardCharsets.UTF_8))
                                                val entries = if (dir.isDirectory) {
                                                    dir.listFiles()?.sortedBy { it.name.lowercase(Locale.US) }.orEmpty()
                                                } else {
                                                    listOf(dir)
                                                }
                                                for (entry in entries) {
                                                    out.write(formatUnixListEntry(entry))
                                                    out.write("\r\n")
                                                }
                                                out.flush()
                                            }
                                            send("226 Transfer complete")
                                        } catch (e: Exception) {
                                            send("426 Transfer aborted")
                                        }
                                    }
                                }
                            }
                            "RETR" -> {
                                val file = resolvePath(arg)
                                val startOffset = restOffset
                                restOffset = 0L
                                if (file == null || !file.exists() || !file.isFile) {
                                    send("550 File not found")
                                } else {
                                    send("150 Opening TLS data connection for ${file.name} (${file.length()} bytes)")
                                    val dataSock = openDataSocket()
                                    if (dataSock != null) {
                                        try {
                                            dataSock.use { ds ->
                                                val out = BufferedOutputStream(ds.outputStream, STREAM_BUF_SIZE)
                                                RandomAccessFile(file, "r").use { raf ->
                                                    if (startOffset > 0L && startOffset < raf.length()) {
                                                        raf.seek(startOffset)
                                                    } else if (startOffset >= raf.length()) {
                                                        raf.seek(raf.length())
                                                    }
                                                    val buf = ByteArray(STREAM_BUF_SIZE)
                                                    while (running.get()) {
                                                        val n = raf.read(buf)
                                                        if (n <= 0) break
                                                        out.write(buf, 0, n)
                                                        val updated = totalBytes.addAndGet(n.toLong())
                                                        onStatsChanged(activeClients.get(), updated)
                                                    }
                                                    out.flush()
                                                }
                                            }
                                            send("226 Transfer complete")
                                        } catch (_: SocketException) {
                                            // Normal when video player seeks and closes previous stream
                                            send("426 Connection closed; transfer aborted")
                                        } catch (e: Exception) {
                                            Log.w(TAG, "RETR error", e)
                                            send("426 Transfer aborted")
                                        }
                                    }
                                }
                            }
                            "STOR" -> {
                                if (config.readOnly) {
                                    send("550 Server is in read-only mode")
                                    continue
                                }
                                val file = resolvePath(arg)
                                val startOffset = restOffset
                                restOffset = 0L
                                if (file == null) {
                                    send("550 Invalid path")
                                } else {
                                    file.parentFile?.mkdirs()
                                    send("150 Opening TLS data connection for STOR ${file.name}")
                                    val dataSock = openDataSocket()
                                    if (dataSock != null) {
                                        try {
                                            dataSock.use { ds ->
                                                val input = BufferedInputStream(ds.inputStream, STREAM_BUF_SIZE)
                                                val buf = ByteArray(STREAM_BUF_SIZE)
                                                if (startOffset > 0L) {
                                                    RandomAccessFile(file, "rw").use { raf ->
                                                        raf.seek(startOffset)
                                                        while (running.get()) {
                                                            val n = input.read(buf)
                                                            if (n <= 0) break
                                                            raf.write(buf, 0, n)
                                                            onStatsChanged(activeClients.get(), totalBytes.addAndGet(n.toLong()))
                                                        }
                                                    }
                                                } else {
                                                    FileOutputStream(file).use { fos ->
                                                        while (running.get()) {
                                                            val n = input.read(buf)
                                                            if (n <= 0) break
                                                            fos.write(buf, 0, n)
                                                            onStatsChanged(activeClients.get(), totalBytes.addAndGet(n.toLong()))
                                                        }
                                                    }
                                                }
                                            }
                                            send("226 Transfer complete")
                                        } catch (e: Exception) {
                                            Log.w(TAG, "STOR error", e)
                                            send("426 Transfer aborted")
                                        }
                                    }
                                }
                            }
                            "MKD", "XMKD" -> {
                                if (config.readOnly) {
                                    send("550 Server is in read-only mode")
                                } else {
                                    val dir = resolvePath(arg)
                                    if (dir != null && (dir.exists() || dir.mkdirs())) {
                                        send("257 \"${virtualPath(dir)}\" directory created")
                                    } else {
                                        send("550 Failed to create directory")
                                    }
                                }
                            }
                            "DELE" -> {
                                if (config.readOnly) {
                                    send("550 Server is in read-only mode")
                                } else {
                                    val target = resolvePath(arg)
                                    if (target != null && target.isFile && target.delete()) {
                                        send("250 File deleted")
                                    } else {
                                        send("550 Failed to delete file")
                                    }
                                }
                            }
                            "RMD", "XRMD" -> {
                                if (config.readOnly) {
                                    send("550 Server is in read-only mode")
                                } else {
                                    val target = resolvePath(arg)
                                    if (target != null && target != rootCanonical && target.isDirectory && target.deleteRecursively()) {
                                        send("250 Directory removed")
                                    } else {
                                        send("550 Failed to remove directory")
                                    }
                                }
                            }
                            "RNFR" -> {
                                if (config.readOnly) {
                                    send("550 Server is in read-only mode")
                                } else {
                                    val target = resolvePath(arg)
                                    if (target != null && target.exists() && target != rootCanonical) {
                                        renameFrom = target
                                        send("350 Ready for RNTO")
                                    } else {
                                        send("550 Source not found")
                                    }
                                }
                            }
                            "RNTO" -> {
                                val from = renameFrom
                                renameFrom = null
                                val to = resolvePath(arg)
                                if (from != null && to != null && from.renameTo(to)) {
                                    send("250 Renamed successfully")
                                } else {
                                    send("550 Rename failed")
                                }
                            }
                            "ABOR" -> {
                                closePassive()
                                send("226 ABOR complete")
                            }
                            else -> send("502 Command $cmd not implemented")
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Client disconnected or timed out
        } finally {
            closePassive()
            clientSockets.remove(socket)
            try { socket.close() } catch (_: Exception) {}
            val remaining = activeClients.decrementAndGet().coerceAtLeast(0)
            onStatsChanged(remaining, totalBytes.get())
        }
    }

    private fun formatMlsdEntry(file: File, useFullName: Boolean): String {
        val type = if (file.isDirectory) "dir" else "file"
        val perm = if (config.readOnly) {
            if (file.isDirectory) "el" else "r"
        } else {
            if (file.isDirectory) "elcmpdf" else "radfw"
        }
        val modify = formatMlsdTime(file.lastModified())
        val sizePart = if (file.isFile) "size=${file.length()};" else ""
        val name = if (useFullName) file.path else file.name
        return "type=$type;${sizePart}modify=$modify;perm=$perm; $name"
    }

    private fun formatUnixListEntry(file: File): String {
        val perms = if (file.isDirectory) "drwxr-xr-x" else "-rw-r--r--"
        val size = if (file.isFile) file.length() else 0L
        val fmt = SimpleDateFormat("MMM dd HH:mm", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return "$perms 1 owner group $size ${fmt.format(Date(file.lastModified()))} ${file.name}"
    }

    private fun formatMlsdTime(millis: Long): String {
        val fmt = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date(millis))
    }

    companion object {
        private const val TAG = "SwiftFtpsServer"
        private const val CONTROL_TIMEOUT_MS = 120_000
        private const val DATA_ACCEPT_TIMEOUT_MS = 15_000
        private const val DATA_IO_TIMEOUT_MS = 30_000
        private const val SOCKET_BUF_SIZE = 512 * 1024
        private const val STREAM_BUF_SIZE = 256 * 1024

        fun getLocalIpv4Addresses(): List<String> {
            val result = mutableListOf<String>()
            try {
                val ifaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
                while (ifaces.hasMoreElements()) {
                    val iface = ifaces.nextElement()
                    if (!iface.isUp || iface.isLoopback) continue
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            addr.hostAddress?.let { result.add(it) }
                        }
                    }
                }
            } catch (_: Exception) {}
            return result
        }
    }
}
