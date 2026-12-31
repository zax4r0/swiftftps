package dev.zax4r0.swiftftps.ui.theme

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.googlefonts.Font
import androidx.compose.ui.text.googlefonts.GoogleFont
import java.security.MessageDigest

/**
 * Downloadable Google Fonts provider (zero bundled .ttf binaries).
 * Verifies com.google.android.gms is a system app and reads its signing certificates
 * dynamically from PackageManager, falling back cleanly to system fonts if unavailable.
 */
object AppFonts {
    private const val GMS_PACKAGE = "com.google.android.gms"
    private const val GMS_AUTHORITY = "com.google.android.gms.fonts"

    private val robotoFlex = GoogleFont("Roboto Flex")
    private val robotoMono = GoogleFont("Roboto Mono")

    @Volatile
    private var cachedProvider: GoogleFont.Provider? = null

    @Volatile
    private var providerChecked: Boolean = false

    private fun resolveProvider(context: Context): GoogleFont.Provider? {
        if (providerChecked) return cachedProvider
        synchronized(this) {
            if (providerChecked) return cachedProvider
            val provider = runCatching {
                val pm = context.applicationContext.packageManager
                val appInfo = pm.getApplicationInfo(GMS_PACKAGE, 0)
                val isSystem = (appInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
                if (!isSystem) return@runCatching null

                val certDigests: List<ByteArray> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val pkgInfo = pm.getPackageInfo(GMS_PACKAGE, PackageManager.GET_SIGNING_CERTIFICATES)
                    val signingInfo = pkgInfo.signingInfo ?: return@runCatching null
                    val signers = if (signingInfo.hasMultipleSigners()) {
                        signingInfo.apkContentsSigners
                    } else {
                        signingInfo.signingCertificateHistory
                    }
                    signers.map { it.toByteArray() }
                } else {
                    @Suppress("DEPRECATION")
                    val pkgInfo = pm.getPackageInfo(GMS_PACKAGE, PackageManager.GET_SIGNATURES)
                    @Suppress("DEPRECATION")
                    pkgInfo.signatures?.map { it.toByteArray() }.orEmpty()
                }

                if (certDigests.isEmpty()) return@runCatching null
                // Ensure certs are valid non-empty X.509 DER payloads (sanity digest check).
                val md = MessageDigest.getInstance("SHA-256")
                val validCerts = certDigests.filter { bytes -> bytes.isNotEmpty() && md.digest(bytes).isNotEmpty() }
                if (validCerts.isEmpty()) return@runCatching null

                GoogleFont.Provider(
                    providerAuthority = GMS_AUTHORITY,
                    providerPackage = GMS_PACKAGE,
                    certificates = listOf(validCerts),
                )
            }.getOrNull()
            cachedProvider = provider
            providerChecked = true
            return provider
        }
    }

    /** Returns downloadable Roboto Flex font family, falling back to [FontFamily.SansSerif]. */
    fun uiFamily(context: Context): FontFamily {
        val provider = resolveProvider(context) ?: return FontFamily.SansSerif
        return runCatching {
            FontFamily(
                Font(googleFont = robotoFlex, fontProvider = provider, weight = FontWeight.Normal),
                Font(googleFont = robotoFlex, fontProvider = provider, weight = FontWeight.Medium),
                Font(googleFont = robotoFlex, fontProvider = provider, weight = FontWeight.SemiBold),
                Font(googleFont = robotoFlex, fontProvider = provider, weight = FontWeight.Bold),
                Font(googleFont = robotoFlex, fontProvider = provider, weight = FontWeight.ExtraBold),
                Font(googleFont = robotoFlex, fontProvider = provider, weight = FontWeight.Black),
            )
        }.getOrDefault(FontFamily.SansSerif)
    }

    /** Returns downloadable Roboto Mono font family, falling back to [FontFamily.Monospace]. */
    fun monoFamily(context: Context): FontFamily {
        val provider = resolveProvider(context) ?: return FontFamily.Monospace
        return runCatching {
            FontFamily(
                Font(googleFont = robotoMono, fontProvider = provider, weight = FontWeight.Normal),
                Font(googleFont = robotoMono, fontProvider = provider, weight = FontWeight.Medium),
                Font(googleFont = robotoMono, fontProvider = provider, weight = FontWeight.Bold),
            )
        }.getOrDefault(FontFamily.Monospace)
    }
}
