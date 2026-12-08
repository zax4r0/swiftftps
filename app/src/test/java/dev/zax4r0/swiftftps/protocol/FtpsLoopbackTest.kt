package dev.zax4r0.swiftftps.protocol

import dev.zax4r0.swiftftps.crypto.TlsCertManager
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.math.BigInteger
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.util.Date
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

class FtpsLoopbackTest {

    private fun createTestSslContext(): Pair<SSLContext, String> {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), SecureRandom())
        val kp = kpg.generateKeyPair()
        val subject = X500Name("CN=SwiftFTPSTest")
        val cert = JcaX509CertificateConverter().getCertificate(
            JcaX509v3CertificateBuilder(
                subject,
                BigInteger(64, SecureRandom()),
                Date(System.currentTimeMillis() - 60_000L),
                Date(System.currentTimeMillis() + 86_400_000L),
                subject,
                kp.public,
            ).build(JcaContentSignerBuilder("SHA256withECDSA").build(kp.private))
        )
        val pass = "test".toCharArray()
        val ks = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry("k", kp.private, pass, arrayOf(cert))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(ks, pass)
        }
        val ctx = SSLContext.getInstance("TLS").apply { init(kmf.keyManagers, null, SecureRandom()) }
        return ctx to TlsCertManager.sha256Fingerprint(cert)
    }

    @Test
    fun strictTlsRejectsPlaintextAndSupportsSeekableStreaming() {
        val rootDir = Files.createTempDirectory("swiftftps-test").toFile()
        val payload = ByteArray(1024 * 1024) { (it * 31 % 251).toByte() } // 1 MB test video-like binary
        File(rootDir, "sample.mp4").writeBytes(payload)

        val freePort = ServerSocket(0).use { it.localPort }
        val (sslContext, serverFp) = createTestSslContext()
        val server = FtpsServer(
            config = ServerConfig(
                port = freePort,
                username = "tester",
                password = "secret-password",
                rootPath = rootDir.absolutePath,
            ),
            sslContext = sslContext,
            onPairingRequest = { device, _ -> device == "Pixel 10 Pro XL" },
        )
        server.start()
        try {
            // 0. 1-Tap Pairing over TLS 1.3 (denied vs approved)
            try {
                FtpsClient.pairOverTls("127.0.0.1", freePort, "Unknown Phone")
                fail("Denied pairing must throw")
            } catch (_: Exception) {
                // expected
            }
            val (pairedProfile, pairedFp) = FtpsClient.pairOverTls("127.0.0.1", freePort, "Pixel 10 Pro XL")
            assertEquals("tester", pairedProfile.username)
            assertEquals("secret-password", pairedProfile.password)
            assertEquals(serverFp, pairedFp)
            assertTrue(pairedProfile.driveTitle.contains("SSD"))

            // 1. Plaintext USER must be rejected with 534
            Socket("127.0.0.1", freePort).use { raw ->
                val r = BufferedReader(InputStreamReader(raw.getInputStream()))
                val w = BufferedWriter(OutputStreamWriter(raw.getOutputStream()))
                assertTrue(r.readLine().startsWith("220"))
                w.write("USER tester\r\n")
                w.flush()
                val resp = r.readLine()
                assertTrue("Expected 534 TLS required, got: $resp", resp.startsWith("534"))
            }

            // 2. Wrong TOFU fingerprint must fail handshake
            val badClient = FtpsClient(
                profile = ClientProfile("127.0.0.1", freePort, "tester", "secret-password"),
                expectedFingerprint = "00:11:22:33:44:55",
            )
            try {
                badClient.connectAndVerify()
                fail("Should have rejected mismatched TLS certificate fingerprint")
            } catch (_: Exception) {
                // expected
            }

            // 3. Valid TLS 1.3 client: list, stat, seekable REST+RETR, and upload
            val client = FtpsClient(
                profile = ClientProfile("127.0.0.1", freePort, "tester", "secret-password"),
                expectedFingerprint = serverFp,
            )
            assertEquals(serverFp, client.connectAndVerify())

            val entries = client.listDirectory("/")
            assertEquals(1, entries.size)
            assertEquals("sample.mp4", entries[0].name)
            assertEquals(payload.size.toLong(), entries[0].size)

            val space = client.queryStorageSpace()
            assertTrue("Expected positive storage capacity from XDSK", space != null && space.second > 0L && space.first >= 0L)

            // Random-access seek to middle of 1 MB file
            val seekOffset = 600_000L
            val readSlice = ByteArray(65_536)
            client.openReadStream("/sample.mp4", seekOffset).use { stream ->
                var total = 0
                while (total < readSlice.size) {
                    val n = stream.read(readSlice, total, readSlice.size - total)
                    if (n <= 0) break
                    total += n
                }
                assertEquals(readSlice.size, total)
            }
            val expectedSlice = payload.copyOfRange(seekOffset.toInt(), seekOffset.toInt() + readSlice.size)
            assertArrayEquals(expectedSlice, readSlice)

            // Upload new file over TLS
            val uploadData = "hello-swiftftps-tls13".toByteArray()
            client.uploadStream("/uploaded.txt", uploadData.inputStream())
            assertArrayEquals(uploadData, File(rootDir, "uploaded.txt").readBytes())
            client.close()
        } finally {
            server.stop()
            rootDir.deleteRecursively()
        }
    }
}
