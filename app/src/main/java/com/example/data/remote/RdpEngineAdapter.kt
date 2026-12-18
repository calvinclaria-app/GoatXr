package com.example.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

data class RdpCapabilityState(
    val isNativeEngineInstalled: Boolean,
    val supportedResolutions: List<String>,
    val statusDetail: String
)

data class RdpProbeResult(
    val reachable: Boolean,
    val latencyMs: Int?,
    val detail: String
)

/**
 * Honest RDP capability & TCP reachability adapter.
 * Manages Windows / Linux xrdp profiles without simulating fake desktop screenshots
 * when no maintained Android FreeRDP JNI binary is linked.
 */
object RdpEngineAdapter {
    val RESOLUTION_PRESETS = listOf("1280x720", "1600x900", "1920x1080", "2560x1440")

    val isNativeEngineInstalled: Boolean by lazy {
        listOf("freerdp-android", "freerdp3", "freerdp2", "rdp_jni").any { lib ->
            try {
                System.loadLibrary(lib)
                true
            } catch (_: UnsatisfiedLinkError) {
                false
            }
        }
    }

    fun inspectCapability(): RdpCapabilityState {
        return if (isNativeEngineInstalled) {
            RdpCapabilityState(
                isNativeEngineInstalled = true,
                supportedResolutions = RESOLUTION_PRESETS,
                statusDetail = "FreeRDP native library detected."
            )
        } else {
            RdpCapabilityState(
                isNativeEngineInstalled = false,
                supportedResolutions = RESOLUTION_PRESETS,
                statusDetail = "No maintained Android FreeRDP native engine is bundled in this build."
            )
        }
    }

    suspend fun probeRdpEndpoint(host: String, port: Int, timeoutMs: Int = 5000): RdpProbeResult =
        withContext(Dispatchers.IO) {
            val cleanHost = host.trim()
            if (cleanHost.isBlank() || port !in 1..65535) {
                return@withContext RdpProbeResult(false, null, "Invalid RDP host or port")
            }
            val start = System.currentTimeMillis()
            val socket = Socket()
            try {
                socket.connect(InetSocketAddress(cleanHost, port), timeoutMs.coerceIn(1500, 15000))
                val elapsed = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
                RdpProbeResult(true, elapsed, "TCP/RDP port $port reachable in ${elapsed}ms")
            } catch (e: Exception) {
                RdpProbeResult(false, null, e.localizedMessage ?: "RDP endpoint unreachable")
            } finally {
                runCatching { socket.close() }
            }
        }
}
