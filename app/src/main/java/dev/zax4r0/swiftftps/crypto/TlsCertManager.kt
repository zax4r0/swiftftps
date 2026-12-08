package dev.zax4r0.swiftftps.crypto

import android.content.Context
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/**
 * Generates and persists an ECDSA P-256 X.509 certificate for the FTPS server, and provides
 * strict TLS 1.3 / TLS 1.2 SSLContexts with TOFU (Trust-On-First-Use) certificate pinning.
 */
object TlsCertManager {
    private const val KEYSTORE_FILE = "swiftftps_server_ec.p12"
    private const val KEY_ALIAS = "swiftftps"
    private val STORE_PASS = "SwiftFTPS#Internal".toCharArray()

    @Synchronized
    fun ensureServerKeyStore(context: Context): Pair<KeyStore, String> {
        val file = File(context.filesDir, KEYSTORE_FILE)
        val ks = KeyStore.getInstance("PKCS12")
        if (file.exists()) {
            try {
                file.inputStream().use { ks.load(it, STORE_PASS) }
                val cert = ks.getCertificate(KEY_ALIAS) as? X509Certificate
                if (cert != null) {
                    return ks to sha256Fingerprint(cert)
                }
            } catch (_: Exception) {
                file.delete()
            }
        }

        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), SecureRandom())
        val keyPair = kpg.generateKeyPair()

        val now = System.currentTimeMillis()
        val notBefore = Date(now - 86_400_000L)
        val notAfter = Date(now + 10L * 365 * 86_400_000L)
        val serial = BigInteger(128, SecureRandom())
        val subject = X500Name("CN=SwiftFTPS, O=SwiftFTPS Local")

        val builder = JcaX509v3CertificateBuilder(
            subject,
            serial,
            notBefore,
            notAfter,
            subject,
            keyPair.public,
        )
        val signer = JcaContentSignerBuilder("SHA256withECDSA").build(keyPair.private)
        val cert = JcaX509CertificateConverter().getCertificate(builder.build(signer))

        ks.load(null, null)
        ks.setKeyEntry(KEY_ALIAS, keyPair.private, STORE_PASS, arrayOf(cert))
        file.outputStream().use { ks.store(it, STORE_PASS) }

        return ks to sha256Fingerprint(cert)
    }

    fun createServerSslContext(context: Context): Pair<SSLContext, String> {
        val (ks, fingerprint) = ensureServerKeyStore(context)
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(ks, STORE_PASS)
        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(kmf.keyManagers, null, SecureRandom())
        return sslContext to fingerprint
    }

    /**
     * Creates a client SSLContext enforcing TOFU pinning:
     * - If [expectedSha256] is non-null, the server certificate MUST match it exactly.
     * - If [expectedSha256] is null, the server's SHA-256 fingerprint is reported via [onFingerprintObserved].
     */
    fun createTofuClientSslContext(
        expectedSha256: String?,
        onFingerprintObserved: (String) -> Unit,
    ): SSLContext {
        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                val leaf = chain?.firstOrNull()
                    ?: throw CertificateException("Server presented no TLS certificate")
                val actual = sha256Fingerprint(leaf)
                if (expectedSha256 != null && !expectedSha256.equals(actual, ignoreCase = true)) {
                    throw CertificateException(
                        "TLS certificate fingerprint mismatch! Expected $expectedSha256, got $actual"
                    )
                }
                onFingerprintObserved(actual)
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(null, arrayOf(trustManager), SecureRandom())
        return sslContext
    }

    fun configureModernTls(socket: SSLSocket) {
        val preferred = listOf("TLSv1.3", "TLSv1.2").filter { it in socket.supportedProtocols }
        if (preferred.isNotEmpty()) {
            socket.enabledProtocols = preferred.toTypedArray()
        }
    }

    fun sha256Fingerprint(cert: X509Certificate): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        return digest.joinToString(":") { "%02X".format(it) }
    }
}
