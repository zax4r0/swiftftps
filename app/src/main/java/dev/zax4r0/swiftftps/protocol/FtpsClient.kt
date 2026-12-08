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
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket

/**
 * Strict Explicit FTPS (TLS 1.3 / TLS 1.2) client with TOFU certificate pinning.
 * Refuses plaintext connections: always negotiates `AUTH TLS`, `PBSZ 0`, and `PROT P`.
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

    private var controlLock = Any()
    private var controlSession: ControlSession? = null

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
        raw.soTimeout = CONTROL_TIMEOUT_MS
        raw.connect(InetSocketAddress(profile.host.trim(), profile.port), CONNECT_TIMEOUT_MS)

        var reader = BufferedReader(InputStreamReader(raw.getInputStream(), StandardCharsets.UTF_8))
        var writer = BufferedWriter(OutputStreamWriter(raw.getOutputStream(), StandardCharsets.UTF_8))

        val greeting = readReply(reader)
        if (greeting.code != 220) {
            raw.close()
            throw IOException("Unexpected FTPS greeting: ${greeting.message}")
        }

        // Mandatory Explicit TLS upgrade (refuse insecure FTP)
        sendLine(writer, "AUTH TLS")
        val authReply = readReply(reader)
        if (authReply.code != 234) {
            raw.close()
            throw IOException("Server refused AUTH TLS (${authReply.code}): plaintext FTP is blocked")
        }

        val sslSocket = ctx.socketFactory.createSocket(
            raw,
            profile.host.trim(),
            profile.port,
            true,
        ) as SSLSocket
        sslSocket.useClientMode = true
        TlsCertManager.configureModernTls(sslSocket)
        sslSocket.tcpNoDelay = true
        sslSocket.soTimeout = CONTROL_TIMEOUT_MS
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
            // Best-effort UTF8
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
        parseMlsd(rawListing, normPath)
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
        val result = mutableListOf<RemoteFile>()
        val regex = Regex("""^([dl-])\S+\s+\d+\s+\S+\s+\S+\s+(\d+)\s+\w+\s+\d+\s+[\d:]+\s+(.+)$""")
        for (line in lines) {
            val m = regex.find(line) ?: continue
            val isDir = m.groupValues[1] == "d"
            val size = m.groupValues[2].toLongOrNull() ?: 0L
            val name = m.groupValues[3]
            if (name == "." || name == "..") continue
            val childPath = if (normPath == "/") "/$name" else "$normPath/$name"
            result.add(RemoteFile(name, childPath, isDir, size, System.currentTimeMillis()))
        }
        return result.sortedWith(compareByDescending<RemoteFile> { it.isDirectory }.thenBy { it.name.lowercase(Locale.US) })
    }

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
                    val parsed = parseMlsdLine(entryLine, parentDirOf(normPath), forcedName = nameOf(normPath))
                    if (parsed != null) return@withControlSession parsed
                }
            }
            // Fallback via SIZE
            val sizeReply = session.sendRaw("SIZE $normPath")
            if (sizeReply.code == 213) {
                val size = sizeReply.message.substringAfter(' ').trim().toLongOrNull() ?: 0L
                RemoteFile(nameOf(normPath), normPath, isDirectory = false, size = size, lastModifiedMillis = 0L)
            } else {
                null
            }
        }
    }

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
            if (offset > 0L) {
                session.command("REST $offset", 350)
            }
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

    fun uploadStream(path: String, input: InputStream) {
        val normPath = normalizeRemotePath(path)
        openSession().use { session ->
            val dataPort = session.enterPassive()
            val pre = session.sendRaw("STOR $normPath")
            if (pre.code !in 100..199) {
                throw IOException("STOR failed (${pre.code}): ${pre.message}")
            }
            val dataSock = session.connectData(dataPort)
            dataSock.use { ds ->
                val out = BufferedOutputStream(ds.outputStream, STREAM_BUF_SIZE)
                val buf = ByteArray(STREAM_BUF_SIZE)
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
        if (isDirectory) {
            session.command("RMD $norm", 250)
        } else {
            session.command("DELE $norm", 250)
        }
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

        fun sendRawOnly(cmd: String) {
            sendLine(writer, cmd)
        }

        fun sendRaw(cmd: String): FtpReply {
            sendLine(writer, cmd)
            return readReply(reader)
        }

        fun readReply(): FtpReply = readReply(reader)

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
            val p1 = match.groupValues[5].toInt()
            val p2 = match.groupValues[6].toInt()
            return (p1 shl 8) or p2
        }

        fun connectData(port: Int): SSLSocket {
            val raw = Socket()
            raw.tcpNoDelay = true
            raw.receiveBufferSize = SOCKET_BUF_SIZE
            raw.sendBufferSize = SOCKET_BUF_SIZE
            raw.soTimeout = DATA_TIMEOUT_MS
            raw.connect(InetSocketAddress(profile.host.trim(), port), CONNECT_TIMEOUT_MS)

            val sslData = ctx.socketFactory.createSocket(raw, profile.host.trim(), port, true) as SSLSocket
            sslData.useClientMode = true
            TlsCertManager.configureModernTls(sslData)
            sslData.tcpNoDelay = true
            sslData.soTimeout = DATA_TIMEOUT_MS
            sslData.startHandshake()
            return sslData
        }

        override fun close() {
            try { sendLine(writer, "QUIT") } catch (_: Exception) {}
            try { socket.close() } catch (_: Exception) {}
        }
    }

    class FtpsReadStream(
        private val session: ControlSession,
        private val dataSocket: SSLSocket,
        startOffset: Long,
    ) : Closeable {
        val input: BufferedInputStream = BufferedInputStream(dataSocket.inputStream, STREAM_BUF_SIZE)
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

    private fun parseMlsd(lines: List<String>, parentPath: String): List<RemoteFile> {
        val list = ArrayList<RemoteFile>(lines.size)
        for (line in lines) {
            val item = parseMlsdLine(line, parentPath) ?: continue
            if (item.name == "." || item.name == "..") continue
            list.add(item)
        }
        return list.sortedWith(compareByDescending<RemoteFile> { it.isDirectory }.thenBy { it.name.lowercase(Locale.US) })
    }

    private fun parseMlsdLine(line: String, parentPath: String, forcedName: String? = null): RemoteFile? {
        val spaceIdx = line.indexOf(' ')
        if (spaceIdx <= 0) return null
        val factsPart = line.substring(0, spaceIdx)
        val rawName = forcedName ?: line.substring(spaceIdx + 1)
        val name = rawName.trimEnd('/').substringAfterLast('/')
        if (name.isEmpty()) return null

        var isDir = false
        var size = 0L
        var modified = 0L

        for (fact in factsPart.split(';')) {
            val eq = fact.indexOf('=')
            if (eq <= 0) continue
            val k = fact.substring(0, eq).lowercase(Locale.US)
            val v = fact.substring(eq + 1)
            when (k) {
                "type" -> isDir = v.equals("dir", true) || v.equals("cdir", true) || v.equals("pdir", true)
                "size" -> size = v.toLongOrNull() ?: 0L
                "modify" -> modified = parseMlsdTime(v)
            }
        }
        val childPath = if (parentPath == "/") "/$name" else "$parentPath/$name"
        return RemoteFile(name, childPath, isDir, size, modified)
    }

    private fun parseMlsdTime(value: String): Long {
        if (value.length < 14) return 0L
        return try {
            val fmt = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            fmt.parse(value.substring(0, 14))?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val CONTROL_TIMEOUT_MS = 15_000
        private const val PAIR_TIMEOUT_MS = 50_000
        private const val DATA_TIMEOUT_MS = 30_000
        private const val SOCKET_BUF_SIZE = 512 * 1024
        private const val STREAM_BUF_SIZE = 256 * 1024

        /**
         * Performs 1-tap encrypted pairing over TLS 1.3 (`AUTH TLS` -> `XPAIR <deviceName>`).
         * Returns the paired [ClientProfile] and the server's observed SHA-256 TLS fingerprint.
         */
        fun pairOverTls(
            host: String,
            port: Int,
            clientDeviceName: String,
            serverLabel: String = "",
        ): Pair<ClientProfile, String> {
            var observedFp = ""
            val ctx = TlsCertManager.createTofuClientSslContext(
                expectedSha256 = null,
                onFingerprintObserved = { fp -> observedFp = fp },
            )
            val raw = Socket()
            raw.tcpNoDelay = true
            raw.soTimeout = CONTROL_TIMEOUT_MS
            raw.connect(InetSocketAddress(host.trim(), port), CONNECT_TIMEOUT_MS)

            var reader = BufferedReader(InputStreamReader(raw.getInputStream(), StandardCharsets.UTF_8))
            var writer = BufferedWriter(OutputStreamWriter(raw.getOutputStream(), StandardCharsets.UTF_8))

            try {
                val greeting = readReply(reader)
                if (greeting.code != 220) {
                    throw IOException("Unexpected FTPS greeting: ${greeting.message}")
                }
                sendLine(writer, "AUTH TLS")
                val auth = readReply(reader)
                if (auth.code != 234) {
                    throw IOException("Server refused AUTH TLS (${auth.code})")
                }
                val sslSock = ctx.socketFactory.createSocket(raw, host.trim(), port, true) as SSLSocket
                sslSock.useClientMode = true
                TlsCertManager.configureModernTls(sslSock)
                sslSock.tcpNoDelay = true
                sslSock.soTimeout = PAIR_TIMEOUT_MS
                sslSock.startHandshake()

                sslSock.use { sock ->
                    reader = BufferedReader(InputStreamReader(sock.inputStream, StandardCharsets.UTF_8))
                    writer = BufferedWriter(OutputStreamWriter(sock.outputStream, StandardCharsets.UTF_8))
                    val safeName = clientDeviceName.replace(Regex("[\\r\\n]"), " ").trim().ifBlank { "Android" }
                    sendLine(writer, "XPAIR $safeName")
                    val pairReply = readReply(reader)
                    if (pairReply.code != 235) {
                        throw IOException("Pairing declined (${pairReply.code}): ${pairReply.message}")
                    }
                    val body = pairReply.message.removePrefix("235 ").trim()
                    val splitIdx = body.indexOf(' ')
                    if (splitIdx <= 0 || splitIdx >= body.length - 1) {
                        throw IOException("Invalid pairing response from server")
                    }
                    val user = body.substring(0, splitIdx)
                    val pass = body.substring(splitIdx + 1)
                    try { sendLine(writer, "QUIT") } catch (_: Exception) {}
                    val cleanLabel = serverLabel.removePrefix("SwiftFTPS-").removePrefix("SwiftFTPS").trim()
                    val driveLabel = when {
                        cleanLabel.isEmpty() -> "External SSD (${host.trim()})"
                        cleanLabel.contains("SSD", ignoreCase = true) -> cleanLabel
                        else -> "$cleanLabel SSD"
                    }
                    val profile = ClientProfile(
                        host = host.trim(),
                        port = port,
                        username = user,
                        password = pass,
                        label = driveLabel,
                    )
                    return profile to observedFp
                }
            } catch (e: Exception) {
                try { raw.close() } catch (_: Exception) {}
                throw e
            }
        }

        private fun sendLine(writer: BufferedWriter, line: String) {
            writer.write(line)
            writer.write("\r\n")
            writer.flush()
        }

        private fun readReply(reader: BufferedReader): FtpReply {
            val first = reader.readLine() ?: throw IOException("FTPS connection closed by server")
            if (first.length < 3) throw IOException("Malformed FTPS reply: $first")
            val code = first.substring(0, 3).toIntOrNull()
                ?: throw IOException("Invalid FTPS reply code: $first")
            val lines = mutableListOf(first)
            if (first.length >= 4 && first[3] == '-') {
                val endPrefix = "$code "
                while (true) {
                    val next = reader.readLine() ?: break
                    lines.add(next)
                    if (next.startsWith(endPrefix)) break
                }
            }
            return FtpReply(code, lines.last(), lines)
        }

        fun normalizeRemotePath(path: String): String {
            val clean = path.trim().replace(Regex("/+"), "/")
            if (clean.isEmpty() || clean == "/") return "/"
            val withLeading = if (clean.startsWith("/")) clean else "/$clean"
            return withLeading.trimEnd('/')
        }

        fun parentDirOf(path: String): String {
            val norm = normalizeRemotePath(path)
            if (norm == "/") return "/"
            val idx = norm.lastIndexOf('/')
            return if (idx <= 0) "/" else norm.substring(0, idx)
        }

        fun nameOf(path: String): String {
            val norm = normalizeRemotePath(path)
            return if (norm == "/") "/" else norm.substringAfterLast('/')
        }
    }
}
