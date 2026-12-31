package dev.zax4r0.swiftftps.protocol

import dev.zax4r0.swiftftps.crypto.TlsCertManager
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket

/**
 * Strict Explicit FTPS (TLS 1.3 / TLS 1.2) client with TOFU certificate pinning.
 * Refuses plaintext connections: always negotiates `AUTH TLS`, `PBSZ 0`, and `PROT P`.
 *
 * Wire parsing, pairing, and path normalization live in `FtpsClientProtocol.kt`.
 */
class FtpsClient(
    private val profile: ClientProfile,
    private val expectedFingerprint: String?,
    private val onFingerprintObserved: (String) -> Unit = {},
) {
    private val sslContext: SSLContext = TlsCertManager.createTofuClientSslContext(
        expectedSha256 = expectedFingerprint,
        onFingerprintObserved = onFingerprintObserved,
    )

    private val controlLock = Any()
    private var controlSession: ControlSession? = null

    /** Opens a short-lived TLS session, verifies `PWD`, and returns the observed cert fingerprint. */
    fun connectAndVerify(): String {
        var observed = expectedFingerprint.orEmpty()
        val verifyCtx = TlsCertManager.createTofuClientSslContext(
            expectedSha256 = expectedFingerprint,
            onFingerprintObserved = { fp ->
                observed = fp
                onFingerprintObserved(fp)
            },
        )
        openSession(verifyCtx).use { session ->
            session.command("PWD", 257)
        }
        return observed
    }

    private fun openSession(ctx: SSLContext = sslContext): ControlSession {
        val raw = Socket()
        raw.tcpNoDelay = true
        raw.soTimeout = FtpsClientProtocol.CONTROL_TIMEOUT_MS
        raw.connect(InetSocketAddress(profile.host.trim(), profile.port), FtpsClientProtocol.CONNECT_TIMEOUT_MS)

        var reader = BufferedReader(InputStreamReader(raw.getInputStream(), StandardCharsets.UTF_8))
        var writer = BufferedWriter(OutputStreamWriter(raw.getOutputStream(), StandardCharsets.UTF_8))

        val greeting = FtpsClientProtocol.readReply(reader)
        if (greeting.code != 220) {
            raw.close()
            throw IOException("Unexpected FTPS greeting: ${greeting.message}")
        }

        // Mandatory Explicit TLS upgrade (refuse insecure plaintext FTP).
        FtpsClientProtocol.sendLine(writer, "AUTH TLS")
        val authReply = FtpsClientProtocol.readReply(reader)
        if (authReply.code != 234) {
            raw.close()
            throw IOException("Server refused AUTH TLS (${authReply.code}): plaintext FTP is blocked")
        }

        val sslSocket = ctx.socketFactory.createSocket(
            raw, profile.host.trim(), profile.port, true,
        ) as SSLSocket
        sslSocket.useClientMode = true
        TlsCertManager.configureModernTls(sslSocket)
        sslSocket.tcpNoDelay = true
        sslSocket.soTimeout = FtpsClientProtocol.CONTROL_TIMEOUT_MS
        sslSocket.startHandshake()

        reader = BufferedReader(InputStreamReader(sslSocket.getInputStream(), StandardCharsets.UTF_8))
        writer = BufferedWriter(OutputStreamWriter(sslSocket.getOutputStream(), StandardCharsets.UTF_8))

        val session = ControlSession(sslSocket, reader, writer, ctx)
        try {
            session.command("PBSZ 0", 200)
            session.command("PROT P", 200)
            session.command("USER ${profile.username}", 331, 230)
            if (profile.password.isNotEmpty()) {
                session.command("PASS ${profile.password}", 230)
            }
            session.command("TYPE I", 200)
            // Best-effort UTF-8 negotiation; not all servers advertise OPTS UTF8.
            try { session.sendRaw("OPTS UTF8 ON") } catch (_: Exception) {}
            return session
        } catch (e: Exception) {
            session.close()
            throw e
        }
    }

    private fun <T> withControlSession(block: (ControlSession) -> T): T = synchronized(controlLock) {
        val existing = controlSession
        if (existing != null && !existing.isClosed) {
            try {
                return block(existing)
            } catch (_: IOException) {
                existing.close()
                controlSession = null
            }
        }
        val fresh = openSession()
        controlSession = fresh
        try {
            block(fresh)
        } catch (e: Exception) {
            fresh.close()
            controlSession = null
            throw e
        }
    }

    /** Lists [path] using `MLSD`, falling back to Unix `LIST` if unsupported. */
    fun listDirectory(path: String): List<RemoteFile> = withControlSession { session ->
        val normPath = normalizeRemotePath(path)
        val dataPort = session.enterPassive()
        val pre = session.sendRaw("MLSD $normPath")
        if (pre.code !in 100..199) {
            return@withControlSession listDirectoryUnixFallback(session, normPath)
        }
        val dataSock = session.connectData(dataPort)
        val rawListing = try {
            val lines = dataSock.use { ds ->
                BufferedReader(InputStreamReader(ds.inputStream, StandardCharsets.UTF_8)).readLines()
            }
            session.readReply() // 226
            lines
        } catch (e: Exception) {
            try { dataSock.close() } catch (_: Exception) {}
            throw e
        }
        FtpsClientProtocol.parseMlsd(rawListing, normPath)
    }

    private fun listDirectoryUnixFallback(session: ControlSession, normPath: String): List<RemoteFile> {
        val dataPort = session.enterPassive()
        val pre = session.sendRaw("LIST $normPath")
        if (pre.code !in 100..199) {
            throw IOException("LIST failed: ${pre.message}")
        }
        val dataSock = session.connectData(dataPort)
        val lines = dataSock.use { ds ->
            BufferedReader(InputStreamReader(ds.inputStream, StandardCharsets.UTF_8)).readLines()
        }
        session.readReply()
        return FtpsClientProtocol.parseUnixList(lines, normPath)
    }

    /** Stats [path] via `MLST`, falling back to `SIZE` when needed. */
    fun stat(path: String): RemoteFile? {
        val normPath = normalizeRemotePath(path)
        if (normPath == "/") {
            return RemoteFile("/", "/", isDirectory = true, size = 0L, lastModifiedMillis = System.currentTimeMillis())
        }
        return withControlSession { session ->
            val reply = session.sendRaw("MLST $normPath")
            if (reply.code == 250) {
                val entryLine = reply.lines.drop(1).dropLast(1).firstOrNull()?.trim()
                if (entryLine != null) {
                    val parsed = FtpsClientProtocol.parseMlsdLine(
                        entryLine, parentDirOf(normPath), forcedName = nameOf(normPath),
                    )
                    if (parsed != null) return@withControlSession parsed
                }
            }
            val sizeReply = session.sendRaw("SIZE $normPath")
            if (sizeReply.code == 213) {
                val size = sizeReply.message.substringAfter(' ').trim().toLongOrNull() ?: 0L
                RemoteFile(nameOf(normPath), normPath, isDirectory = false, size = size, lastModifiedMillis = 0L)
            } else {
                null
            }
        }
    }

    /** Queries available and total bytes using `XDSK`, falling back to `AVBL`. */
    fun queryStorageSpace(): Pair<Long, Long>? = runCatching {
        withControlSession { session ->
            val reply = session.sendRaw("XDSK")
            if (reply.code == 213) {
                val parts = reply.message.removePrefix("213").trim().split(Regex("\\s+"))
                val avail = parts.getOrNull(0)?.toLongOrNull()
                val total = parts.getOrNull(1)?.toLongOrNull()
                if (avail != null && total != null && total > 0L) return@withControlSession avail to total
            }
            val avbl = session.sendRaw("AVBL")
            if (avbl.code == 213) {
                val avail = avbl.message.removePrefix("213").trim().toLongOrNull()
                if (avail != null && avail > 0L) return@withControlSession avail to avail
            }
            null
        }
    }.getOrNull()

    /**
     * Opens a dedicated TLS 1.3 streaming connection positioned at [offset] bytes.
     * Each stream owns its own control + data socket so parallel video seeks / thumbnail reads
     * never serialize behind directory browsing.
     */
    fun openReadStream(path: String, offset: Long): FtpsReadStream {
        val normPath = normalizeRemotePath(path)
        val session = openSession()
        try {
            if (offset > 0L) session.command("REST $offset", 350)
            val dataPort = session.enterPassive()
            val pre = session.sendRaw("RETR $normPath")
            if (pre.code !in 100..199) {
                session.close()
                throw IOException("RETR failed (${pre.code}): ${pre.message}")
            }
            val dataSock = session.connectData(dataPort)
            return FtpsReadStream(session, dataSock, offset)
        } catch (e: Exception) {
            session.close()
            throw e
        }
    }

    /** Uploads [input] to [path] over a dedicated TLS data connection. */
    fun uploadStream(path: String, input: InputStream) {
        val normPath = normalizeRemotePath(path)
        openSession().use { session ->
            val dataPort = session.enterPassive()
            val pre = session.sendRaw("STOR $normPath")
            if (pre.code !in 100..199) {
                throw IOException("STOR failed (${pre.code}): ${pre.message}")
            }
            session.connectData(dataPort).use { ds ->
                val out = BufferedOutputStream(ds.outputStream, FtpsClientProtocol.STREAM_BUF_SIZE)
                val buf = ByteArray(FtpsClientProtocol.STREAM_BUF_SIZE)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                }
                out.flush()
            }
            val done = session.readReply()
            if (done.code !in 200..299) {
                throw IOException("STOR completion failed: ${done.message}")
            }
        }
    }

    fun createDirectory(path: String) = withControlSession { session ->
        session.command("MKD ${normalizeRemotePath(path)}", 257, 250)
    }

    fun delete(path: String, isDirectory: Boolean) = withControlSession { session ->
        val norm = normalizeRemotePath(path)
        if (isDirectory) session.command("RMD $norm", 250) else session.command("DELE $norm", 250)
    }

    fun rename(fromPath: String, toPath: String) = withControlSession { session ->
        session.command("RNFR ${normalizeRemotePath(fromPath)}", 350)
        session.command("RNTO ${normalizeRemotePath(toPath)}", 250)
    }

    fun close() = synchronized(controlLock) {
        controlSession?.close()
        controlSession = null
    }

    inner class ControlSession(
        private val socket: SSLSocket,
        private val reader: BufferedReader,
        private val writer: BufferedWriter,
        private val ctx: SSLContext,
    ) : Closeable {
        val isClosed: Boolean get() = socket.isClosed || !socket.isConnected

        fun sendRawOnly(cmd: String) = FtpsClientProtocol.sendLine(writer, cmd)

        fun sendRaw(cmd: String): FtpReply {
            FtpsClientProtocol.sendLine(writer, cmd)
            return FtpsClientProtocol.readReply(reader)
        }

        fun readReply(): FtpReply = FtpsClientProtocol.readReply(reader)

        fun command(cmd: String, vararg expectedCodes: Int): FtpReply {
            val reply = sendRaw(cmd)
            if (reply.code !in expectedCodes) {
                throw IOException("FTPS '$cmd' failed (${reply.code}): ${reply.message}")
            }
            return reply
        }

        fun enterPassive(): Int {
            val epsv = sendRaw("EPSV")
            if (epsv.code == 229) {
                val match = Regex("""\(\|\|\|(\d+)\|\)""").find(epsv.message)
                if (match != null) return match.groupValues[1].toInt()
            }
            val pasv = command("PASV", 227)
            val match = Regex("""\((\d+),(\d+),(\d+),(\d+),(\d+),(\d+)\)""").find(pasv.message)
                ?: throw IOException("Could not parse PASV port: ${pasv.message}")
            return (match.groupValues[5].toInt() shl 8) or match.groupValues[6].toInt()
        }

        fun connectData(port: Int): SSLSocket {
            val raw = Socket()
            raw.tcpNoDelay = true
            raw.receiveBufferSize = FtpsClientProtocol.SOCKET_BUF_SIZE
            raw.sendBufferSize = FtpsClientProtocol.SOCKET_BUF_SIZE
            raw.soTimeout = FtpsClientProtocol.DATA_TIMEOUT_MS
            raw.connect(InetSocketAddress(profile.host.trim(), port), FtpsClientProtocol.CONNECT_TIMEOUT_MS)

            val sslData = ctx.socketFactory.createSocket(raw, profile.host.trim(), port, true) as SSLSocket
            sslData.useClientMode = true
            TlsCertManager.configureModernTls(sslData)
            sslData.tcpNoDelay = true
            sslData.soTimeout = FtpsClientProtocol.DATA_TIMEOUT_MS
            sslData.startHandshake()
            return sslData
        }

        override fun close() {
            try { FtpsClientProtocol.sendLine(writer, "QUIT") } catch (_: Exception) {}
            try { socket.close() } catch (_: Exception) {}
        }
    }

    class FtpsReadStream(
        private val session: ControlSession,
        private val dataSocket: SSLSocket,
        startOffset: Long,
    ) : Closeable {
        val input: BufferedInputStream = BufferedInputStream(dataSocket.inputStream, FtpsClientProtocol.STREAM_BUF_SIZE)
        var position: Long = startOffset

        fun read(dest: ByteArray, off: Int, len: Int): Int {
            val n = input.read(dest, off, len)
            if (n > 0) position += n
            return n
        }

        override fun close() {
            try { dataSocket.close() } catch (_: Exception) {}
            try { session.close() } catch (_: Exception) {}
        }
    }

    data class FtpReply(val code: Int, val message: String, val lines: List<String>)

    companion object {
        fun pairOverTls(
            host: String,
            port: Int,
            clientDeviceName: String,
            serverLabel: String = "",
        ): Pair<ClientProfile, String> = FtpsClientProtocol.pairOverTls(host, port, clientDeviceName, serverLabel)

        fun normalizeRemotePath(path: String): String = FtpsClientProtocol.normalizeRemotePath(path)
        fun parentDirOf(path: String): String = FtpsClientProtocol.parentDirOf(path)
        fun nameOf(path: String): String = FtpsClientProtocol.nameOf(path)
    }
}
