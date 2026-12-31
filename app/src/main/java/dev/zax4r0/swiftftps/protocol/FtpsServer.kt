package dev.zax4r0.swiftftps.protocol

import android.util.Log
import dev.zax4r0.swiftftps.crypto.TlsCertManager
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.nio.charset.StandardCharsets
import java.util.Locale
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
 * Authenticated command dispatch lives in `FtpsServerCommands.kt` and entry formatting
 * helpers live in `FtpsServerFormatting.kt`.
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

    /** Binds the server socket and begins accepting TLS control connections. */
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

    /** Closes the listener and all active client sockets cleanly. */
    fun stop() {
        if (!running.compareAndSet(true, false)) return
        try { serverSocket?.close() } catch (_: Exception) {}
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
        onStatsChanged(activeClients.incrementAndGet(), totalBytes.get())

        var socket = initialSocket
        var reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
        var writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))

        var isTls = false
        var dataProtected = false
        var pendingUser: String? = null
        var authenticated = false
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
            val ps = passiveServer ?: run {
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
                    raw, raw.inetAddress.hostAddress, raw.port, true,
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

        val cmdSession = FtpsServerSession(
            storage = storage,
            config = config,
            socket = { socket },
            send = ::send,
            openDataSocket = ::openDataSocket,
            closePassive = ::closePassive,
            setPassive = { passiveServer = it },
            transfer = ::transfer,
            streamBufferSize = STREAM_BUF_SIZE,
        )

        try {
            send("220 SwiftFTPS TLS 1.3 Server Ready (AUTH TLS required)")

            while (running.get() && !socket.isClosed) {
                val trimmed = reader.readLine()?.trim() ?: break
                if (trimmed.isEmpty()) continue

                val spaceIdx = trimmed.indexOf(' ')
                val cmd = (if (spaceIdx >= 0) trimmed.substring(0, spaceIdx) else trimmed)
                    .uppercase(Locale.US)
                val arg = if (spaceIdx >= 0) trimmed.substring(spaceIdx + 1) else ""

                // Enforce strict TLS before any auth or file operation.
                if (!isTls && cmd !in PRE_TLS_COMMANDS) {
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
                                    socket, socket.inetAddress.hostAddress, socket.port, true,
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
                        FEATURES.forEach(::send)
                    }
                    "SYST" -> send("215 UNIX Type: L8")
                    "NOOP", "OPTS" -> send("200 OK")
                    "QUIT" -> {
                        send("221 Goodbye")
                        break
                    }
                    "PBSZ" -> if (arg == "0") send("200 PBSZ=0") else send("501 Only PBSZ 0 is supported")
                    "PROT" -> if (arg.equals("P", ignoreCase = true)) {
                        dataProtected = true
                        send("200 Protection level set to Private (TLS)")
                    } else {
                        dataProtected = false
                        send("534 Policy requires PROT P (encrypted data channel)")
                    }
                    "USER" -> {
                        pendingUser = arg
                        send("331 Password required for $arg")
                    }
                    "PASS" -> {
                        authenticated = pendingUser == config.username && arg == config.password && config.password.isNotEmpty()
                        send(if (authenticated) "230 Logged in over TLS" else "530 Authentication failed")
                    }
                    "XPAIR" -> handlePairing(arg, socket, ::send)
                    else -> {
                        if (!authenticated) {
                            send("530 Please login with USER and PASS")
                        } else {
                            handleAuthenticatedFtpsCommand(cmdSession, cmd, arg)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Client disconnected or timed out.
        } finally {
            closePassive()
            clientSockets.remove(socket)
            try { socket.close() } catch (_: Exception) {}
            onStatsChanged(activeClients.decrementAndGet().coerceAtLeast(0), totalBytes.get())
        }
    }

    private fun handlePairing(arg: String, socket: Socket, send: (String) -> Unit) {
        val handler = onPairingRequest ?: run {
            send("502 Pairing not enabled on server")
            return
        }
        val deviceName = arg.trim().ifBlank { "Android device" }.take(48)
        val remoteIp = socket.inetAddress.hostAddress ?: "unknown"
        val approved = try { handler(deviceName, remoteIp) } catch (_: Exception) { false }
        if (approved && config.password.isNotEmpty()) {
            send("235 ${config.username} ${config.password}")
        } else {
            send("530 Pairing denied or timed out")
        }
    }

    companion object {
        private const val TAG = "SwiftFtpsServer"
        private const val CONTROL_TIMEOUT_MS = 120_000
        private const val DATA_ACCEPT_TIMEOUT_MS = 15_000
        private const val DATA_IO_TIMEOUT_MS = 30_000
        private const val SOCKET_BUF_SIZE = 512 * 1024
        private const val STREAM_BUF_SIZE = 256 * 1024
        private val PRE_TLS_COMMANDS = setOf("AUTH", "FEAT", "OPTS", "NOOP", "QUIT", "SYST")
        private val FEATURES = listOf(
            "211-Features:", " AUTH TLS", " PBSZ", " PROT", " UTF8", " SIZE", " MDTM",
            " REST STREAM", " EPSV", " PASV", " MLST type*;size*;modify*;perm*;", " MLSD",
            " XPAIR", " XDSK", " AVBL", "211 End",
        )

        /** Returns active non-loopback IPv4 addresses for display and `PASV` fallback. */
        fun getLocalIpv4Addresses(): List<String> = FtpsServerFormatting.getLocalIpv4Addresses()
    }
}
