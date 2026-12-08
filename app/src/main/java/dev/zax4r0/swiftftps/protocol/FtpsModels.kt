package dev.zax4r0.swiftftps.protocol

data class ServerConfig(
    val port: Int = 2121,
    val username: String = "swift",
    val password: String = "",
    val rootPath: String = "",
    val readOnly: Boolean = false,
)

data class ClientProfile(
    val host: String = "",
    val port: Int = 2121,
    val username: String = "swift",
    val password: String = "",
    val label: String = "",
) {
    val hostKey: String get() = "${host.trim()}:$port"
    val driveTitle: String
        get() {
            val clean = label.removePrefix("SwiftFTPS-").removePrefix("SwiftFTPS").trim()
            return when {
                clean.isNotEmpty() && clean.contains("SSD", ignoreCase = true) -> clean
                clean.isNotEmpty() -> "$clean SSD"
                host.isNotBlank() -> "External SSD (${host.trim()})"
                else -> "External SSD"
            }
        }
}

data class RemoteFile(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModifiedMillis: Long,
) {
    val mimeType: String
        get() {
            if (isDirectory) return "vnd.android.document/directory"
            val ext = name.substringAfterLast('.', "").lowercase()
            return when (ext) {
                "mp4", "m4v" -> "video/mp4"
                "mkv" -> "video/x-matroska"
                "webm" -> "video/webm"
                "avi" -> "video/x-msvideo"
                "mov" -> "video/quicktime"
                "ts", "m2ts" -> "video/mp2t"
                "mp3" -> "audio/mpeg"
                "flac" -> "audio/flac"
                "m4a", "aac" -> "audio/mp4"
                "ogg", "opus" -> "audio/ogg"
                "wav" -> "audio/wav"
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "webp" -> "image/webp"
                "gif" -> "image/gif"
                "pdf" -> "application/pdf"
                "txt", "md", "log", "json", "xml" -> "text/plain"
                "zip" -> "application/zip"
                "apk" -> "application/vnd.android.package-archive"
                else -> "application/octet-stream"
            }
        }

    val isVideo: Boolean get() = mimeType.startsWith("video/")
    val isAudio: Boolean get() = mimeType.startsWith("audio/")
    val isImage: Boolean get() = mimeType.startsWith("image/")
}

data class ServerState(
    val isRunning: Boolean = false,
    val addresses: List<String> = emptyList(),
    val port: Int = 2121,
    val certFingerprint: String = "",
    val activeClients: Int = 0,
    val bytesTransferred: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val error: String? = null,
)

data class DiscoveredServer(
    val serviceName: String,
    val host: String,
    val port: Int,
) {
    val displayName: String get() = serviceName.removePrefix("SwiftFTPS-").trim().ifBlank { serviceName }
}

data class PairingRequest(
    val id: String,
    val deviceName: String,
    val remoteIp: String,
    val createdAt: Long = System.currentTimeMillis(),
)

data class MountState(
    val isMounted: Boolean = false,
    val profile: ClientProfile? = null,
    val certFingerprint: String = "",
    val availableBytes: Long? = null,
    val capacityBytes: Long? = null,
    val statusMessage: String = "Disconnected",
    val error: String? = null,
)
