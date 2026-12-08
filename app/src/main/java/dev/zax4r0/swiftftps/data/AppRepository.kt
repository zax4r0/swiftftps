package dev.zax4r0.swiftftps.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import dev.zax4r0.swiftftps.crypto.TlsCertManager
import dev.zax4r0.swiftftps.protocol.ClientProfile
import dev.zax4r0.swiftftps.protocol.FtpsClient
import dev.zax4r0.swiftftps.protocol.MountState
import dev.zax4r0.swiftftps.protocol.PairingRequest
import dev.zax4r0.swiftftps.protocol.ServerConfig
import dev.zax4r0.swiftftps.protocol.ServerState
import dev.zax4r0.swiftftps.saf.SwiftFtpsDocumentsProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * Single source of truth for persisted server/client configs, TOFU TLS certificate pins,
 * live server state, and the active mounted virtual storage client.
 */
class AppRepository private constructor(private val appContext: Context) {
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("swiftftps_prefs", Context.MODE_PRIVATE)

    private val _serverConfig = MutableStateFlow(loadServerConfig())
    val serverConfig: StateFlow<ServerConfig> = _serverConfig.asStateFlow()

    private val _clientProfile = MutableStateFlow(loadClientProfile())
    val clientProfile: StateFlow<ClientProfile> = _clientProfile.asStateFlow()

    private val _serverState = MutableStateFlow(
        ServerState(
            port = _serverConfig.value.port,
            certFingerprint = TlsCertManager.ensureServerKeyStore(appContext).second,
        )
    )
    val serverState: StateFlow<ServerState> = _serverState.asStateFlow()

    private val _mountState = MutableStateFlow(MountState())
    val mountState: StateFlow<MountState> = _mountState.asStateFlow()

    private val _pendingPairing = MutableStateFlow<PairingRequest?>(null)
    val pendingPairing: StateFlow<PairingRequest?> = _pendingPairing.asStateFlow()

    @Volatile
    private var pairingFuture: CompletableFuture<Boolean>? = null

    @Volatile
    var activeClient: FtpsClient? = null
        private set

    fun requestPairingApproval(deviceName: String, remoteIp: String): Boolean {
        val future = CompletableFuture<Boolean>()
        val req = PairingRequest(
            id = UUID.randomUUID().toString(),
            deviceName = deviceName,
            remoteIp = remoteIp,
        )
        pairingFuture?.complete(false)
        pairingFuture = future
        _pendingPairing.value = req
        return try {
            future.get(45, TimeUnit.SECONDS)
        } catch (_: Exception) {
            false
        } finally {
            if (_pendingPairing.value?.id == req.id) {
                _pendingPairing.value = null
            }
            if (pairingFuture === future) {
                pairingFuture = null
            }
        }
    }

    fun respondToPairing(approved: Boolean) {
        pairingFuture?.complete(approved)
        pairingFuture = null
        _pendingPairing.value = null
    }

    /**
     * 1-tap encrypted pairing over TLS 1.3 (`XPAIR`), followed immediately by TOFU pinning
     * and mounting the remote phone as Android virtual storage.
     */
    fun pairAndMount(host: String, port: Int, serviceName: String): Result<String> {
        unmount()
        _mountState.value = MountState(
            isMounted = false,
            statusMessage = "Waiting for 1-tap approval on $serviceName…",
        )
        return try {
            val (profile, fingerprint) = FtpsClient.pairOverTls(
                host = host,
                port = port,
                clientDeviceName = Build.MODEL,
                serverLabel = serviceName,
            )
            if (fingerprint.isNotEmpty()) {
                savePinnedFingerprint(profile.hostKey, fingerprint)
            }
            connectAndMount(profile)
        } catch (e: Exception) {
            _mountState.value = MountState(
                isMounted = false,
                statusMessage = "Pairing failed",
                error = e.message ?: "Pairing failed",
            )
            Result.failure(e)
        }
    }

    fun saveServerConfig(config: ServerConfig) {
        prefs.edit()
            .putInt("srv_port", config.port)
            .putString("srv_user", config.username)
            .putString("srv_pass", config.password)
            .putString("srv_root", config.rootPath)
            .putBoolean("srv_ro", config.readOnly)
            .apply()
        _serverConfig.value = config
    }

    fun saveClientProfile(profile: ClientProfile) {
        prefs.edit()
            .putString("cli_host", profile.host)
            .putInt("cli_port", profile.port)
            .putString("cli_user", profile.username)
            .putString("cli_pass", profile.password)
            .putString("cli_label", profile.label)
            .apply()
        _clientProfile.value = profile
    }

    fun updateServerState(state: ServerState) {
        _serverState.value = state
    }

    fun getPinnedFingerprint(hostKey: String): String? =
        prefs.getString("pin_$hostKey", null)

    fun savePinnedFingerprint(hostKey: String, fingerprint: String) {
        prefs.edit().putString("pin_$hostKey", fingerprint).apply()
    }

    fun clearPinnedFingerprint(hostKey: String) {
        prefs.edit().remove("pin_$hostKey").apply()
    }

    /**
     * Connects over strict TLS 1.3 FTPS, verifies/pins the server certificate (TOFU),
     * and mounts the remote storage as a native Android SAF DocumentsProvider root.
     */
    fun connectAndMount(profile: ClientProfile): Result<String> {
        saveClientProfile(profile)
        unmount()
        _mountState.value = MountState(
            isMounted = false,
            profile = profile,
            statusMessage = "Negotiating TLS 1.3…",
        )
        return try {
            val pinned = getPinnedFingerprint(profile.hostKey)
            var observedFingerprint = pinned.orEmpty()
            val client = FtpsClient(
                profile = profile,
                expectedFingerprint = pinned,
                onFingerprintObserved = { fp -> observedFingerprint = fp },
            )
            observedFingerprint = client.connectAndVerify()
            if (pinned == null && observedFingerprint.isNotEmpty()) {
                savePinnedFingerprint(profile.hostKey, observedFingerprint)
            }
            val space = client.queryStorageSpace()
            activeClient = client
            _mountState.value = MountState(
                isMounted = true,
                profile = profile,
                certFingerprint = observedFingerprint,
                availableBytes = space?.first,
                capacityBytes = space?.second,
                statusMessage = "External SSD mounted",
                error = null,
            )
            SwiftFtpsDocumentsProvider.notifyRootsChanged(appContext)
            Result.success(observedFingerprint)
        } catch (e: Exception) {
            activeClient?.close()
            activeClient = null
            _mountState.value = MountState(
                isMounted = false,
                profile = profile,
                statusMessage = "Connection failed",
                error = e.message ?: "Unable to connect",
            )
            Result.failure(e)
        }
    }

    fun unmount() {
        activeClient?.close()
        activeClient = null
        _mountState.value = MountState(
            isMounted = false,
            profile = _clientProfile.value,
            statusMessage = "Disconnected",
            error = null,
        )
        SwiftFtpsDocumentsProvider.notifyRootsChanged(appContext)
    }

    private fun loadServerConfig(): ServerConfig {
        val savedPass = prefs.getString("srv_pass", null) ?: generatePassword().also {
            prefs.edit().putString("srv_pass", it).apply()
        }
        return ServerConfig(
            port = prefs.getInt("srv_port", 2121),
            username = prefs.getString("srv_user", "swift") ?: "swift",
            password = savedPass,
            rootPath = prefs.getString("srv_root", null).orEmpty().takeIf { it.startsWith("content://") }.orEmpty(),
            readOnly = prefs.getBoolean("srv_ro", true),
        )
    }

    private fun loadClientProfile(): ClientProfile = ClientProfile(
        host = prefs.getString("cli_host", "") ?: "",
        port = prefs.getInt("cli_port", 2121),
        username = prefs.getString("cli_user", "swift") ?: "swift",
        password = prefs.getString("cli_pass", "") ?: "",
        label = prefs.getString("cli_label", "") ?: "",
    )

    private fun generatePassword(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
        val rnd = SecureRandom()
        return (1..10).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
    }

    companion object {
        @Volatile
        private var instance: AppRepository? = null

        fun get(context: Context): AppRepository =
            instance ?: synchronized(this) {
                instance ?: AppRepository(context.applicationContext).also { instance = it }
            }
    }
}
