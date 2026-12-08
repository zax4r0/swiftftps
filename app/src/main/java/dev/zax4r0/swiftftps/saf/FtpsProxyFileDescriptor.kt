package dev.zax4r0.swiftftps.saf

import android.os.ProxyFileDescriptorCallback
import android.system.ErrnoException
import android.system.OsConstants
import android.util.Log
import dev.zax4r0.swiftftps.protocol.FtpsClient
import java.io.IOException
import kotlin.math.min

/**
 * High-performance kernel-level virtual file descriptor backed by FTPS TLS 1.3.
 *
 * Designed specifically for smooth 4K/HDR video streaming & instant seeking in VLC, MPV, MX Player,
 * Google Photos, and any Android SAF app:
 * - 16 MB in-memory LRU block cache (64 x 256 KB aligned blocks): MP4/MKV header & end-of-file moov
 *   probes hit memory in <0.1 ms.
 * - Persistent streaming TLS 1.3 `RETR` socket: sequential playback reads continuously at full
 *   5 GHz Wi-Fi wire speed without per-chunk handshakes.
 * - Instant seeking via `REST <alignedOffset>` + `RETR` on cache misses.
 */
class FtpsProxyFileDescriptorCallback(
    private val client: FtpsClient,
    private val remotePath: String,
    private val fileSize: Long,
) : ProxyFileDescriptorCallback() {

    private val blockCache = object : LinkedHashMap<Long, ByteArray>(MAX_CACHED_BLOCKS + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ByteArray>?): Boolean =
            size > MAX_CACHED_BLOCKS
    }

    private var activeStream: FtpsClient.FtpsReadStream? = null

    override fun onGetSize(): Long = fileSize

    @Synchronized
    override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
        if (offset < 0L || offset >= fileSize || size <= 0) return 0
        val toRead = min(size.toLong(), fileSize - offset).toInt()
        var copied = 0

        try {
            while (copied < toRead) {
                val pos = offset + copied
                val blockIdx = pos / BLOCK_SIZE
                val blockOffset = (pos % BLOCK_SIZE).toInt()
                val block = getOrFetchBlock(blockIdx)
                if (block.isEmpty()) break
                val available = block.size - blockOffset
                if (available <= 0) break
                val chunk = min(toRead - copied, available)
                System.arraycopy(block, blockOffset, data, copied, chunk)
                copied += chunk
            }
            return copied
        } catch (e: IOException) {
            Log.w(TAG, "onRead IO failure at offset=$offset path=$remotePath", e)
            closeStream()
            throw ErrnoException("onRead", OsConstants.EIO, e)
        } catch (e: Exception) {
            Log.w(TAG, "onRead unexpected failure at offset=$offset", e)
            closeStream()
            throw ErrnoException("onRead", OsConstants.EIO, e)
        }
    }

    private fun getOrFetchBlock(blockIdx: Long): ByteArray {
        blockCache[blockIdx]?.let { return it }

        val blockStart = blockIdx * BLOCK_SIZE
        val expectedLen = min(BLOCK_SIZE.toLong(), fileSize - blockStart).toInt()
        if (expectedLen <= 0) return ByteArray(0)

        var stream = activeStream
        // Reuse open TLS stream if positioned at blockStart or within small forward skip (<= 1 block)
        if (stream != null) {
            val delta = blockStart - stream.position
            if (delta < 0L || delta > MAX_FORWARD_SKIP) {
                closeStream()
                stream = null
            } else if (delta > 0L) {
                val curStream = stream
                var remainingSkip = delta
                val skipBuf = ByteArray(64 * 1024)
                while (remainingSkip > 0L) {
                    val n = curStream.read(skipBuf, 0, min(skipBuf.size.toLong(), remainingSkip).toInt())
                    if (n <= 0) {
                        closeStream()
                        stream = null
                        break
                    }
                    remainingSkip -= n
                }
            }
        }

        if (stream == null) {
            stream = client.openReadStream(remotePath, blockStart)
            activeStream = stream
        }

        val buffer = ByteArray(expectedLen)
        var filled = 0
        while (filled < expectedLen) {
            val n = stream.read(buffer, filled, expectedLen - filled)
            if (n <= 0) break
            filled += n
        }

        val result = if (filled == expectedLen) buffer else buffer.copyOf(filled)
        if (result.isNotEmpty()) {
            blockCache[blockIdx] = result
        }
        return result
    }

    @Synchronized
    override fun onRelease() {
        closeStream()
        blockCache.clear()
    }

    private fun closeStream() {
        try { activeStream?.close() } catch (_: Exception) {}
        activeStream = null
    }

    companion object {
        private const val TAG = "SwiftFtpsProxyFD"
        private const val BLOCK_SIZE = 256 * 1024 // 256 KB aligned streaming blocks
        private const val MAX_CACHED_BLOCKS = 64  // 16 MB LRU ring cache
        private const val MAX_FORWARD_SKIP = 512 * 1024L
    }
}
