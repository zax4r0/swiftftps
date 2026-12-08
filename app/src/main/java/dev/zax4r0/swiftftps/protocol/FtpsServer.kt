package dev.zax4r0.swiftftps.protocol

import android.util.Log
import dev.zax4r0.swiftftps.crypto.TlsCertManager
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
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
 * - Paths are resolved within the configured storage root.
 *
 * Performance tuning for 4K video streaming:
 * - 512 KB TCP send/receive buffers + `TCP_NODELAY`.
 * - 256 KB streaming chunks with `REST <offset>` seeking.
 * - Full `EPSV` + `PASV`, `MLSD`, `MLST`, `SIZE`, `MDTM`, `RETR`, `STOR`, `MKD`, `DELE`, `RMD`, `RNFR`/`RNTO`.
 */
class FtpsServer internal constructor(
    private val storage: ServerStorage,
    private val config: ServerConfig,
    private val sslContext: SSLContext,
    private val onStatsChanged: (activeClients: Int, totalBytes: Long) -> Unit = { _, _ -> },
    private val onPairingRequest: ((deviceName: String, remoteIp: String) -> Boolean)? = null,
) {
    constructor(
        config: ServerConfig,
        sslContext: SSLContext,
        onStatsChanged: (activeClients: Int, totalBytes: Long) -> Unit = { _, _ -> },
        onPairingRequest: ((deviceName: String, remoteIp: String) -> Boolean)? = null,
    ) : this(LocalServerStorage(config.rootPath), config, sslContext, onStatsChanged, onPairingRequest)

    private val running = AtomicBoolean(false)
    private val activeClients = AtomicInteger(0)
    private val totalBytes = AtomicLong(0L)
    private val clientSockets = CopyOnWriteArraySet<Socket>()

    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var executor: ExecutorService? = null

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
        var currentDir = StoragePath.ROOT
        var restOffset = 0L
        var renameFrom: StoragePath? = null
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

        fun transfer(input: InputStream, output: OutputStream) {
            val buffer = ByteArray(STREAM_BUF_SIZE)
            while (running.get()) {
                val count = input.read(buffer)
                if (count <= 0) break
                output.write(buffer, 0, count)
                onStatsChanged(activeClients.get(), totalBytes.addAndGet(count.toLong()))
            }
            output.flush()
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
                        send(" XDSK")
                        send(" AVBL")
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
                        try {
                            when (cmd) {
                                "TYPE" -> send("200 Type set to $arg")
                                "PWD", "XPWD" -> send("257 \"${currentDir.value}\" is current directory")
                                "CWD", "XCWD", "CDUP", "XCUP" -> {
                                    val target = if (cmd == "CDUP" || cmd == "XCUP") currentDir.parent else currentDir.resolve(arg)
                                    if (storage.stat(target)?.isDirectory == true) {
                                        currentDir = target
                                        restOffset = 0L
                                        send("250 Directory changed to ${currentDir.value}")
                                    } else {
                                        send("550 Directory not found")
                                    }
                                }
                                "SIZE", "MDTM" -> {
                                    val file = storage.stat(currentDir.resolve(arg))
                                    when {
                                        file == null -> send("550 File not found")
                                        cmd == "MDTM" -> send("213 ${formatMlsdTime(file.lastModifiedMillis)}")
                                        file.isDirectory -> send("550 Expected a file")
                                        else -> send("213 ${file.size}")
                                    }
                                }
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
                                    val file = storage.stat(currentDir.resolve(arg))
                                    if (file != null) {
                                        send("250-Listing ${file.path}")
                                        send(" ${formatMlsdEntry(file)}")
                                        send("250 End")
                                    } else {
                                        send("550 Not found")
                                    }
                                }
                                "MLSD", "LIST" -> {
                                    val cleanArg = if (cmd == "LIST" && arg.startsWith("-")) arg.substringAfter(' ', "") else arg
                                    val path = currentDir.resolve(cleanArg)
                                    val file = storage.stat(path)
                                    if (file == null || (cmd == "MLSD" && !file.isDirectory)) {
                                        send("550 Not found")
                                        continue
                                    }
                                    val entries = when {
                                        !file.isDirectory -> listOf(file)
                                        cmd == "MLSD" -> storage.list(path).sortedWith(
                                            compareByDescending<RemoteFile> { it.isDirectory }.thenBy { it.name.lowercase(Locale.US) }
                                        )
                                        else -> storage.list(path).sortedBy { it.name.lowercase(Locale.US) }
                                    }
                                    send("150 Opening TLS data connection for $cmd")
                                    val data = openDataSocket() ?: continue
                                    try {
                                        data.use { ds ->
                                            val out = BufferedWriter(OutputStreamWriter(ds.outputStream, StandardCharsets.UTF_8))
                                            for (entry in entries) {
                                                out.write(if (cmd == "MLSD") formatMlsdEntry(entry) else formatUnixListEntry(entry))
                                                out.write("\r\n")
                                            }
                                            out.flush()
                                        }
                                        send("226 Transfer complete")
                                    } catch (_: IOException) {
                                        send("426 Transfer aborted")
                                    }
                                }
                                "RETR", "STOR" -> {
                                    val offset = restOffset
                                    restOffset = 0L
                                    if (cmd == "STOR" && config.readOnly) {
                                        send("550 Server is in read-only mode")
                                        continue
                                    }
                                    val path = currentDir.resolve(arg)
                                    val file = storage.stat(path)
                                    if (arg.isEmpty() || path.isRoot || file?.isDirectory == true || (file == null && cmd == "RETR")) {
                                        send("550 File unavailable")
                                        continue
                                    }
                                    send("150 Opening TLS data connection for $cmd")
                                    val data = openDataSocket() ?: continue
                                    try {
                                        data.use { ds ->
                                            if (cmd == "RETR") {
                                                storage.read(path, offset).use { input ->
                                                    transfer(input, BufferedOutputStream(ds.outputStream, STREAM_BUF_SIZE))
                                                }
                                            } else {
                                                storage.write(path, offset).use { output ->
                                                    transfer(BufferedInputStream(ds.inputStream, STREAM_BUF_SIZE), output)
                                                }
                                            }
                                        }
                                        send("226 Transfer complete")
                                    } catch (_: Exception) {
                                        send("426 Transfer aborted")
                                    }
                                }
                                "MKD", "XMKD", "DELE", "RMD", "XRMD", "RNFR", "RNTO" -> {
                                    val from = renameFrom
                                    renameFrom = null
                                    if (config.readOnly) {
                                        send("550 Server is in read-only mode")
                                        continue
                                    }
                                    val path = currentDir.resolve(arg)
                                    if (arg.isEmpty() || path.isRoot) {
                                        send("550 Invalid path")
                                        continue
                                    }
                                    when (cmd) {
                                        "MKD", "XMKD" -> if (storage.mkdir(path)) {
                                            send("257 \"${path.value}\" directory created")
                                        } else send("550 Failed to create directory")
                                        "RNFR" -> if (storage.stat(path) != null) {
                                            renameFrom = path
                                            send("350 Ready for RNTO")
                                        } else send("550 Source not found")
                                        "RNTO" -> if (from != null && storage.rename(from, path)) {
                                            send("250 Renamed successfully")
                                        } else send("550 Rename failed")
                                        else -> if (storage.delete(path, directory = cmd != "DELE")) {
                                            send("250 Deleted")
                                        } else send("550 Failed to delete")
                                    }
                                }
                                "ABOR" -> {
                                    closePassive()
                                    send("226 ABOR complete")
                                }
                                else -> send("502 Command $cmd not implemented")
                            }
                        } catch (_: Exception) {
                            send("550 Shared file or folder unavailable")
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

    private fun formatMlsdEntry(file: RemoteFile): String {
        val type = if (file.isDirectory) "dir" else "file"
        val perm = if (config.readOnly) {
            if (file.isDirectory) "el" else "r"
        } else {
            if (file.isDirectory) "elcmpdf" else "radfw"
        }
        val modify = formatMlsdTime(file.lastModifiedMillis)
        val sizePart = if (!file.isDirectory) "size=${file.size};" else ""
        val name = file.name.ifEmpty { "/" }
        return "type=$type;${sizePart}modify=$modify;perm=$perm; $name"
    }

    private fun formatUnixListEntry(file: RemoteFile): String {
        val perms = if (file.isDirectory) "drwxr-xr-x" else "-rw-r--r--"
        val size = if (!file.isDirectory) file.size else 0L
        val fmt = SimpleDateFormat("MMM dd HH:mm", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return "$perms 1 owner group $size ${fmt.format(Date(file.lastModifiedMillis))} ${file.name}"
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
