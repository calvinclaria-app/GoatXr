package com.example.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class NetworkValidationState(val labelTr: String, val labelEn: String) {
    VALIDATED("Doğrulandı", "Validated"),
    LIMITED("Kısıtlı", "Limited"),
    NO_INTERNET("İnternet Yok", "No Internet")
}

data class NetworkPathSnapshot(
    val transportType: String = "Offline",
    val validation: NetworkValidationState = NetworkValidationState.NO_INTERNET,
    val hasIpv4: Boolean = false,
    val hasIpv6: Boolean = false,
    val isMetered: Boolean = false,
    val observedAtMs: Long = 0L
)

/**
 * Pure debounce controller for network change callbacks.
 * Tested directly on JVM without needing an Android device/emulator.
 */
class NetworkChangeDebouncer(
    private val debounceMs: Long = 800L,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private var lastTransportSignature: String? = null
    private var lastDispatchedAtMs: Long = 0L

    fun shouldDispatch(signature: String, forceOnLost: Boolean = false): Boolean {
        val now = clockMs()
        if (forceOnLost) {
            lastTransportSignature = signature
            lastDispatchedAtMs = now
            return true
        }
        val unchanged = lastTransportSignature == signature
        if (unchanged && (now - lastDispatchedAtMs) < debounceMs) {
            return false
        }
        if (!unchanged && lastDispatchedAtMs > 0L && (now - lastDispatchedAtMs) < (debounceMs / 4L)) {
            // Very fast churn (e.g., dual radio callbacks) is still collapsed by coroutine delay.
        }
        lastTransportSignature = signature
        lastDispatchedAtMs = now
        return true
    }

    fun reset() {
        lastTransportSignature = null
        lastDispatchedAtMs = 0L
    }
}

/**
 * Permission-minimal network observer using only ConnectivityManager + NetworkCapabilities.
 * Never requests location permissions, never reads SSID/BSSID.
 */
class NetworkChangeObserver(
    private val context: Context,
    private val scope: CoroutineScope,
    private val debounceMs: Long = 900L,
    private val onPathChanged: suspend (NetworkPathSnapshot) -> Unit,
    private val onPathLost: suspend () -> Unit
) {
    private val debouncer = NetworkChangeDebouncer(debounceMs = debounceMs)
    private var callback: ConnectivityManager.NetworkCallback? = null
    private var pendingJob: Job? = null
    private var initialEmissionSeen = false

    fun start() {
        stop()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (!initialEmissionSeen) {
                    initialEmissionSeen = true
                    return
                }
                scheduleEmit(cm, network)
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                if (!initialEmissionSeen) return
                scheduleEmit(cm, network)
            }

            override fun onLost(network: Network) {
                pendingJob?.cancel()
                pendingJob = scope.launch {
                    delay(debounceMs / 2L)
                    if (debouncer.shouldDispatch("LOST", forceOnLost = true)) {
                        onPathLost()
                    }
                }
            }
        }
        callback = cb
        runCatching { cm.registerNetworkCallback(request, cb) }
    }

    private fun scheduleEmit(cm: ConnectivityManager, network: Network) {
        val snapshot = readSnapshot(cm, network)
        val signature = "${snapshot.transportType}|${snapshot.validation.name}|${snapshot.hasIpv4}|${snapshot.hasIpv6}|${snapshot.isMetered}"
        if (!debouncer.shouldDispatch(signature)) return
        pendingJob?.cancel()
        pendingJob = scope.launch {
            delay(debounceMs)
            onPathChanged(readSnapshot(cm, network))
        }
    }

    fun stop() {
        pendingJob?.cancel()
        pendingJob = null
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        callback?.let { runCatching { cm?.unregisterNetworkCallback(it) } }
        callback = null
        initialEmissionSeen = false
        debouncer.reset()
    }

    companion object {
        fun readCurrentSnapshot(context: Context): NetworkPathSnapshot {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return NetworkPathSnapshot()
            val network = cm.activeNetwork ?: return NetworkPathSnapshot()
            return readSnapshot(cm, network)
        }

        private fun readSnapshot(cm: ConnectivityManager, network: Network): NetworkPathSnapshot {
            val caps = cm.getNetworkCapabilities(network) ?: return NetworkPathSnapshot()
            val transport = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                else -> "Other"
            }
            val validation = when {
                !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> NetworkValidationState.NO_INTERNET
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) -> NetworkValidationState.VALIDATED
                else -> NetworkValidationState.LIMITED
            }
            val linkProps = runCatching { cm.getLinkProperties(network) }.getOrNull()
            val addresses = linkProps?.linkAddresses?.map { it.address }.orEmpty()
            val hasV4 = addresses.any { it is java.net.Inet4Address && !it.isLoopbackAddress }
            val hasV6 = addresses.any { it is java.net.Inet6Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }
            val metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            return NetworkPathSnapshot(
                transportType = transport,
                validation = validation,
                hasIpv4 = hasV4,
                hasIpv6 = hasV6,
                isMetered = metered,
                observedAtMs = System.currentTimeMillis()
            )
        }
    }
}
