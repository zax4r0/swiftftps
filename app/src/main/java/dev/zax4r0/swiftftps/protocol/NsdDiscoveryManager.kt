package dev.zax4r0.swiftftps.protocol

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.util.concurrent.Executors

/**
 * Zero-config LAN discovery for SwiftFTPS servers using Android NsdManager (`_ftps._tcp.`).
 * Acquires a WifiManager MulticastLock while scanning so mDNS packets are never dropped.
 */
class NsdDiscoveryManager(context: Context) {
    private val appContext = context.applicationContext
    private val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val callbackExecutor = Executors.newSingleThreadExecutor()

    private var multicastLock: WifiManager.MulticastLock? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private val resolvedMap = LinkedHashMap<String, DiscoveredServer>()

    private val _discovered = MutableStateFlow<List<DiscoveredServer>>(emptyList())
    val discovered: StateFlow<List<DiscoveredServer>> = _discovered.asStateFlow()

    fun advertiseServer(port: Int, deviceName: String = Build.MODEL) {
        stopAdvertising()
        val info = NsdServiceInfo().apply {
            serviceName = "SwiftFTPS-$deviceName"
            serviceType = SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                Log.i(TAG, "Advertised NSD service: ${serviceInfo.serviceName}")
            }
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "NSD registration failed: $errorCode")
            }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        try {
            nsdManager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register NSD service", e)
        }
    }

    fun stopAdvertising() {
        registrationListener?.let {
            try {
                nsdManager.unregisterService(it)
            } catch (_: Exception) {}
        }
        registrationListener = null
    }

    fun startDiscovery() {
        stopDiscovery()
        try {
            multicastLock = wifiManager.createMulticastLock("SwiftFTPS::mDNS").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {}
        synchronized(resolvedMap) {
            resolvedMap.clear()
            _discovered.value = emptyList()
        }
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!serviceInfo.serviceType.contains("_ftps")) return
                resolveService(serviceInfo)
            }
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                synchronized(resolvedMap) {
                    resolvedMap.remove(serviceInfo.serviceName)
                    _discovered.value = resolvedMap.values.toList()
                }
            }
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "NSD discovery start failed: $errorCode")
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        discoveryListener = listener
        try {
            nsdManager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to start NSD discovery", e)
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveService(serviceInfo: NsdServiceInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                nsdManager.registerServiceInfoCallback(
                    serviceInfo,
                    callbackExecutor,
                    object : NsdManager.ServiceInfoCallback {
                        override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit
                        override fun onServiceUpdated(updated: NsdServiceInfo) {
                            val host = updated.hostAddresses
                                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                                ?.hostAddress
                                ?: updated.hostAddresses.firstOrNull()?.hostAddress
                                ?: return
                            publishResolved(updated.serviceName, host, updated.port)
                            try {
                                nsdManager.unregisterServiceInfoCallback(this)
                            } catch (_: Exception) {}
                        }
                        override fun onServiceLost() = Unit
                        override fun onServiceInfoCallbackUnregistered() = Unit
                    },
                )
            } catch (e: Exception) {
                Log.w(TAG, "NSD API 34 resolve failed", e)
            }
        } else {
            try {
                nsdManager.resolveService(
                    serviceInfo,
                    object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                        override fun onServiceResolved(resolved: NsdServiceInfo) {
                            val host = resolved.host?.hostAddress ?: return
                            publishResolved(resolved.serviceName, host, resolved.port)
                        }
                    },
                )
            } catch (e: Exception) {
                Log.w(TAG, "NSD legacy resolve failed", e)
            }
        }
    }

    private fun publishResolved(name: String, host: String, port: Int) {
        synchronized(resolvedMap) {
            resolvedMap[name] = DiscoveredServer(name, host, port)
            _discovered.value = resolvedMap.values.toList()
        }
    }

    fun stopDiscovery() {
        discoveryListener?.let {
            try {
                nsdManager.stopServiceDiscovery(it)
            } catch (_: Exception) {}
        }
        discoveryListener = null
        try {
            multicastLock?.takeIf { it.isHeld }?.release()
        } catch (_: Exception) {}
        multicastLock = null
    }

    companion object {
        private const val TAG = "SwiftFtpsNsd"
        private const val SERVICE_TYPE = "_ftps._tcp."
    }
}
