package dev.zax4r0.swiftftps.protocol

import dev.zax4r0.swiftftps.crypto.TlsCertManager
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.SSLSocket

/**
 * Low-level FTPS wire helpers, directory parsers, path normalization, and TLS pairing logic
 * shared by [FtpsClient].
 */
internal object FtpsClientProtocol {
    const val CONNECT_TIMEOUT_MS = 8_000
    const val CONTROL_TIMEOUT_MS = 15_000
    const val PAIR_TIMEOUT_MS = 50_000
    const val DATA_TIMEOUT_MS = 30_000
    const val SOCKET_BUF_SIZE = 512 * 1024
    const val STREAM_BUF_SIZE = 256 * 1024

    private val unixListRegex = Regex("""^([dl-])\S+\s+\d+\s+\S+\s+\S+\s+(\d+)\s+\w+\s+\d+\s+[\d:]+\s+(.+)$""")

    fun sendLine(writer: BufferedWriter, line: String) {
        writer.write(line)
        writer.write("\r\n")
        writer.flush()
    }

    fun readReply(reader: BufferedReader): FtpsClient.FtpReply {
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
        return FtpsClient.FtpReply(code, lines.last(), lines)
    }

    fun parseMlsd(lines: List<String>, parentPath: String): List<RemoteFile> {
        val list = ArrayList<RemoteFile>(lines.size)
        for (line in lines) {
            val item = parseMlsdLine(line, parentPath) ?: continue
            if (item.name == "." || item.name == "..") continue
            list.add(item)
        }
        return list.sortedWith(
            compareByDescending<RemoteFile> { it.isDirectory }.thenBy { it.name.lowercase(Locale.US) }
        )
    }

    fun parseMlsdLine(line: String, parentPath: String, forcedName: String? = null): RemoteFile? {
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

    fun parseUnixList(lines: List<String>, normPath: String): List<RemoteFile> {
        val result = mutableListOf<RemoteFile>()
        for (line in lines) {
            val m = unixListRegex.find(line) ?: continue
            val isDir = m.groupValues[1] == "d"
            val size = m.groupValues[2].toLongOrNull() ?: 0L
            val name = m.groupValues[3]
            if (name == "." || name == "..") continue
            val childPath = if (normPath == "/") "/$name" else "$normPath/$name"
            result.add(RemoteFile(name, childPath, isDir, size, System.currentTimeMillis()))
        }
        return result.sortedWith(
            compareByDescending<RemoteFile> { it.isDirectory }.thenBy { it.name.lowercase(Locale.US) }
        )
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
