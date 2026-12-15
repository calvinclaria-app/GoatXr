package com.example.data.remote

import com.example.data.local.ProxyProfileEntity
import com.example.data.local.VpnProfileEntity
import java.util.Collections

/**
 * Pure policy, batching, interval clamping, and single-flight concurrency coordinator
 * for GoatXr's Live Connection Test engine.
 */
object LiveServerMonitorPolicy {
    const val MIN_INTERVAL_SECONDS = 30
    const val MAX_INTERVAL_SECONDS = 60
    const val DEFAULT_INTERVAL_SECONDS = 45
    const val MAX_CONCURRENT_PROBES = 4
    const val DEFAULT_BATCH_SIZE = 24
    const val MANUAL_REFRESH_COOLDOWN_MS = 5000L

    fun clampIntervalSeconds(seconds: Int): Int =
        seconds.coerceIn(MIN_INTERVAL_SECONDS, MAX_INTERVAL_SECONDS)

    /**
     * Selects up to [maxBatchSize] proxy & VPN IDs due for testing.
     * Prioritizes untested endpoints first, then favorites, then stalest tested endpoints,
     * while skipping any IDs currently being tested.
     */
    fun selectDueProxyIds(
        proxies: List<ProxyProfileEntity>,
        nowMs: Long,
        intervalMs: Long,
        activeTestingIds: Set<String>,
        forceAll: Boolean = false,
        maxBatchSize: Int = DEFAULT_BATCH_SIZE
    ): List<ProxyProfileEntity> {
        return proxies
            .asSequence()
            .filter { it.id !in activeTestingIds }
            .filter { it.host.isNotBlank() && it.port in 1..65535 }
            .filter { p ->
                forceAll || p.lastTestedAt == null || (nowMs - p.lastTestedAt) >= intervalMs
            }
            .sortedWith(
                compareBy<ProxyProfileEntity>(
                    { if (it.lastTestedAt == null) 0 else 1 },
                    { if (it.favorite) 0 else 1 },
                    { it.lastTestedAt ?: 0L }
                )
            )
            .take(maxBatchSize)
            .toList()
    }

    fun selectDueVpnIds(
        vpns: List<VpnProfileEntity>,
        nowMs: Long,
        intervalMs: Long,
        activeTestingIds: Set<String>,
        forceAll: Boolean = false,
        maxBatchSize: Int = 8
    ): List<VpnProfileEntity> {
        return vpns
            .asSequence()
            .filter { it.id !in activeTestingIds }
            .filter { it.host.isNotBlank() && it.port in 1..65535 }
            .filter { v ->
                forceAll || v.lastTestedAt == null || (nowMs - v.lastTestedAt) >= intervalMs
            }
            .sortedWith(
                compareBy<VpnProfileEntity>(
                    { if (it.lastTestedAt == null) 0 else 1 },
                    { if (it.favorite) 0 else 1 },
                    { v -> v.lastTestedAt ?: 0L }
                )
            )
            .take(maxBatchSize)
            .toList()
    }
}

/**
 * Thread-safe single-flight registry preventing duplicate concurrent probes for the same server ID.
 */
class SingleFlightProbeRegistry {
    private val inFlight: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

    fun tryAcquire(serverId: String): Boolean = inFlight.add(serverId)

    fun release(serverId: String) {
        inFlight.remove(serverId)
    }

    fun snapshot(): Set<String> = synchronized(inFlight) { inFlight.toSet() }
}
