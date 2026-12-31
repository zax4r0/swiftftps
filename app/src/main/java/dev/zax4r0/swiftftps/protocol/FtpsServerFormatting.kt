package dev.zax4r0.swiftftps.protocol

import java.net.Inet4Address
import java.net.NetworkInterface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Formatting and network-interface helpers used by [FtpsServer].
 */
internal object FtpsServerFormatting {
    /** Formats a [RemoteFile] as an RFC 3659 `MLSD`/`MLST` entry line. */
    fun formatMlsdEntry(file: RemoteFile, readOnly: Boolean): String {
        val type = if (file.isDirectory) "dir" else "file"
        val perm = if (readOnly) {
            if (file.isDirectory) "el" else "r"
        } else {
            if (file.isDirectory) "elcmpdf" else "radfw"
        }
        val modify = formatMlsdTime(file.lastModifiedMillis)
        val sizePart = if (!file.isDirectory) "size=${file.size};" else ""
        val name = file.name.ifEmpty { "/" }
        return "type=$type;${sizePart}modify=$modify;perm=$perm; $name"
    }

    /** Formats a [RemoteFile] as a legacy Unix `LIST` line for compatibility clients. */
    fun formatUnixListEntry(file: RemoteFile): String {
        val perms = if (file.isDirectory) "drwxr-xr-x" else "-rw-r--r--"
        val size = if (!file.isDirectory) file.size else 0L
        val fmt = SimpleDateFormat("MMM dd HH:mm", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return "$perms 1 owner group $size ${fmt.format(Date(file.lastModifiedMillis))} ${file.name}"
    }

    /** Formats epoch milliseconds in RFC 3659 UTC timestamp form (`yyyyMMddHHmmss`). */
    fun formatMlsdTime(millis: Long): String {
        val fmt = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date(millis))
    }

    /** Returns non-loopback IPv4 addresses on active network interfaces for `PASV` fallback. */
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
        } catch (_: Exception) {
            // Interface enumeration can fail briefly during network transitions.
        }
        return result
    }
}
