package dev.zax4r0.swiftftps.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import dev.zax4r0.suite.ipc.SuiteBroadcaster
import dev.zax4r0.suite.ipc.SuiteContract
import dev.zax4r0.swiftftps.MainActivity
import dev.zax4r0.swiftftps.crypto.TlsCertManager
import dev.zax4r0.swiftftps.data.AppRepository
import dev.zax4r0.swiftftps.protocol.DocumentTreeStorage
import dev.zax4r0.swiftftps.protocol.FtpsServer
import dev.zax4r0.swiftftps.protocol.NsdDiscoveryManager
import dev.zax4r0.swiftftps.protocol.ServerState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Sticky foreground service running the strict TLS 1.3 FTPS server with WakeLock + WifiLock
 * so screen-off and background Doze never throttle video streaming between phones.
 */
class FtpsServerService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: FtpsServer? = null
    private var nsd: NsdDiscoveryManager? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var speedJob: Job? = null
    private var startJob: Job? = null

    private var lastBytes = 0L
    private var lastHoldRenewMs: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    /** The server belongs to its foreground service, not the launcher task. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep serving after the user dismisses the app from Recents. The ongoing
        // notification remains the explicit way to stop the server.
        super.onTaskRemoved(rootIntent)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopServer()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAIR_APPROVE -> {
                AppRepository.get(applicationContext).respondToPairing(true)
                cancelPairingNotification()
                return START_STICKY
            }
            ACTION_PAIR_DENY -> {
                AppRepository.get(applicationContext).respondToPairing(false)
                cancelPairingNotification()
                return START_STICKY
            }
            else -> startServer()
        }
        return START_STICKY
    }

    private fun startServer() {
        if (server != null || startJob?.isActive == true) return
        ensureNotificationChannel()
        val notification = buildNotification("Starting FTPS server", "Opening shared folder")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIF_ID, notification)
        }

        val repo = AppRepository.get(applicationContext)
        val config = repo.serverConfig.value
        startJob = serviceScope.launch(Dispatchers.Main.immediate) {
            try {
                val storage = withContext(Dispatchers.IO) {
                    DocumentTreeStorage(contentResolver, config)
                }
                val (sslContext, fingerprint) = withContext(Dispatchers.IO) {
                    TlsCertManager.createServerSslContext(applicationContext)
                }
                val addresses = FtpsServer.getLocalIpv4Addresses()
                val primaryIp = addresses.firstOrNull() ?: "0.0.0.0"
                acquireLocks()
                val ftps = FtpsServer(
                    storage = storage,
                    config = config,
                    sslContext = sslContext,
                    onStatsChanged = { clients, bytes ->
                        val current = repo.serverState.value
                        repo.updateServerState(
                            current.copy(
                                activeClients = clients,
                                bytesTransferred = bytes,
                            )
                        )
                    },
                    onPairingRequest = { deviceName, remoteIp ->
                        showPairingNotification(deviceName, remoteIp)
                        try {
                            repo.requestPairingApproval(deviceName, remoteIp)
                        } finally {
                            cancelPairingNotification()
                        }
                    },
                )
                ftps.start()
                server = ftps
                SuiteBroadcaster.acquireHold(
                    this@FtpsServerService,
                    SUITE_HOLD_ID,
                    SuiteContract.HoldFlags.ACTIVE_STREAM,
                    "FTPS server active",
                )
                lastHoldRenewMs = SystemClock.elapsedRealtime()

                nsd = NsdDiscoveryManager(applicationContext).also {
                    it.advertiseServer(config.port)
                }

                repo.updateServerState(
                    ServerState(
                        isRunning = true,
                        addresses = addresses,
                        port = config.port,
                        certFingerprint = fingerprint,
                        activeClients = 0,
                        bytesTransferred = 0L,
                        speedBytesPerSec = 0L,
                        error = null,
                    )
                )

                lastBytes = 0L
                speedJob = serviceScope.launch {
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    while (isActive) {
                        delay(1000L)
                        val st = repo.serverState.value
                        val delta = (st.bytesTransferred - lastBytes).coerceAtLeast(0L)
                        lastBytes = st.bytesTransferred
                        val nowMs = SystemClock.elapsedRealtime()
                        if ((st.activeClients > 0 || delta > 0L) &&
                            nowMs - lastHoldRenewMs >= SuiteContract.RECOMMENDED_RENEW_INTERVAL_MS
                        ) {
                            SuiteBroadcaster.acquireHold(
                                this@FtpsServerService,
                                SUITE_HOLD_ID,
                                SuiteContract.HoldFlags.ACTIVE_STREAM,
                                "FTPS server active",
                            )
                            lastHoldRenewMs = nowMs
                        }
                        val refreshedAddrs = FtpsServer.getLocalIpv4Addresses()
                        repo.updateServerState(
                            st.copy(
                                addresses = refreshedAddrs.ifEmpty { st.addresses },
                                speedBytesPerSec = delta,
                            )
                        )
                        val ip = refreshedAddrs.firstOrNull() ?: primaryIp
                        val speedText = if (delta > 0L) {
                            "${formatSpeed(delta)} • ${st.activeClients} connected"
                        } else {
                            "TLS 1.3 active • ${st.activeClients} connected"
                        }
                        nm.notify(NOTIF_ID, buildNotification("ftps://${config.username}@$ip:${config.port}", speedText))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                repo.updateServerState(
                    ServerState(
                        isRunning = false,
                        error = e.message ?: "Failed to start FTPS server",
                    )
                )
                stopServer()
                stopSelf()
            }
        }
    }

    private fun stopServer() {
        startJob?.cancel()
        startJob = null
        speedJob?.cancel()
        speedJob = null
        nsd?.stopAdvertising()
        nsd = null
        server?.stop()
        server = null
        releaseLocks()
        SuiteBroadcaster.releaseHold(this, SUITE_HOLD_ID)
        lastHoldRenewMs = 0L
        val repo = AppRepository.get(applicationContext)
        repo.updateServerState(
            repo.serverState.value.copy(
                isRunning = false,
                activeClients = 0,
                speedBytesPerSec = 0L,
            )
        )
    }

    override fun onDestroy() {
        stopServer()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun acquireLocks() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SwiftFTPS::ServerWakeLock").apply {
                setReferenceCounted(false)
                acquire(6 * 60 * 60 * 1000L)
            }
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                @Suppress("DEPRECATION")
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wm.createWifiLock(mode, "SwiftFTPS::WifiLock").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {}
    }

    private fun releaseLocks() {
        try { wakeLock?.takeIf { it.isHeld }?.release() } catch (_: Exception) {}
        try { wifiLock?.takeIf { it.isHeld }?.release() } catch (_: Exception) {}
        wakeLock = null
        wifiLock = null
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "FTPS Server",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Active TLS 1.3 FTPS server status"
        }
        nm.createNotificationChannel(channel)

        val pairChannel = NotificationChannel(
            PAIR_CHANNEL_ID,
            "1-Tap Pairing Requests",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Approve or deny nearby device pairing requests"
        }
        nm.createNotificationChannel(pairChannel)
    }

    private fun showPairingNotification(deviceName: String, remoteIp: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val approveIntent = PendingIntent.getService(
            this,
            10,
            Intent(this, FtpsServerService::class.java).setAction(ACTION_PAIR_APPROVE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val denyIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, FtpsServerService::class.java).setAction(ACTION_PAIR_DENY),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val openIntent = PendingIntent.getActivity(
            this,
            12,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(this, PAIR_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle("Pair with $deviceName?")
            .setContentText("$remoteIp wants 1-tap TLS access to your FTPS server")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_send, "Approve", approveIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Deny", denyIntent)
            .build()
        nm.notify(PAIR_NOTIF_ID, notif)
    }

    private fun cancelPairingNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(PAIR_NOTIF_ID)
    }

    private fun buildNotification(title: String, subtitle: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FtpsServerService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent)
            .build()
    }

    companion object {
        const val ACTION_START = "dev.zax4r0.swiftftps.START_SERVER"
        const val ACTION_STOP = "dev.zax4r0.swiftftps.STOP_SERVER"
        const val ACTION_PAIR_APPROVE = "dev.zax4r0.swiftftps.PAIR_APPROVE"
        const val ACTION_PAIR_DENY = "dev.zax4r0.swiftftps.PAIR_DENY"
        private const val CHANNEL_ID = "swiftftps_server"
        private const val PAIR_CHANNEL_ID = "swiftftps_pairing"
        private const val NOTIF_ID = 1001
        private const val PAIR_NOTIF_ID = 1002
        private const val SUITE_HOLD_ID = "ftps-server"

        fun start(context: Context) {
            val intent = Intent(context, FtpsServerService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FtpsServerService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }

        fun formatSpeed(bytesPerSec: Long): String = when {
            bytesPerSec >= 1024 * 1024 -> String.format("%.1f MB/s", bytesPerSec / (1024.0 * 1024.0))
            bytesPerSec >= 1024 -> String.format("%.0f KB/s", bytesPerSec / 1024.0)
            else -> "$bytesPerSec B/s"
        }
    }
}
