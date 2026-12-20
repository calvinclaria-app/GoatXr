package com.example.data.remote

import com.example.data.model.ConnectionReport
import com.example.data.model.IpLocationResult
import com.example.data.model.IpLocationSourceStatus
import com.example.data.model.NetworkPerformanceSample
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Real-measurement network performance sampler & ConnectionReport aggregator.
 * - Never generates random/decorative latency values.
 * - Uses controlled TCP connect timing (works even when ICMP ping is blocked).
 * - Reports missing/failed probes as packet loss (rttMs = null), never as 0 ms.
 */
object NetworkPerformanceMonitor {
    const val DEFAULT_MAX_SAMPLES = 28
    private const val PROBE_TIMEOUT_MS = 3500

    suspend fun measureTcpRtt(
        host: String,
        port: Int,
        timeoutMs: Int = PROBE_TIMEOUT_MS,
        nowMs: Long = System.currentTimeMillis()
    ): NetworkPerformanceSample = withContext(Dispatchers.IO) {
        if (host.isBlank() || port !in 1..65535) {
            return@withContext NetworkPerformanceSample(
                rttMs = null,
                timestampMs = nowMs,
                packetLost = true,
                method = "TCP"
            )
        }
        val start = System.currentTimeMillis()
        val socket = Socket()
        return@withContext try {
            socket.connect(InetSocketAddress(host, port), timeoutMs.coerceIn(500, 10_000))
            val rtt = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
            NetworkPerformanceSample(
                rttMs = rtt,
                timestampMs = System.currentTimeMillis(),
                packetLost = false,
                method = "TCP"
            )
        } catch (_: Exception) {
            NetworkPerformanceSample(
                rttMs = null,
                timestampMs = System.currentTimeMillis(),
                packetLost = true,
                method = "TCP"
            )
        } finally {
            runCatching { socket.close() }
        }
    }

    fun buildReport(
        connected: Boolean,
        protocolLabel: String,
        isTcpOnly: Boolean,
        samples: List<NetworkPerformanceSample>,
        ipLocation: IpLocationResult,
        nowMs: Long = System.currentTimeMillis()
    ): ConnectionReport {
        if (!connected) {
            return ConnectionReport(
                connected = false,
                protocolLabel = protocolLabel.ifBlank { "—" },
                isTcpOnly = isTcpOnly,
                currentRttMs = null,
                averageMs = null,
                minMs = null,
                maxMs = null,
                jitterMs = null,
                packetLossPercent = 0,
                stabilityLabelTr = "Bağlı değil",
                samples = emptyList(),
                ipLocation = IpLocationResult(sourceStatus = IpLocationSourceStatus.DISCONNECTED),
                lastUpdatedMs = nowMs
            )
        }

        val valid = samples.mapNotNull { it.rttMs }
        val lostCount = samples.count { it.packetLost || it.rttMs == null }
        val lossPct = if (samples.isNotEmpty()) ((lostCount * 100.0) / samples.size).roundToInt() else 0
        val avg = if (valid.isNotEmpty()) valid.average().roundToInt() else null
        val min = valid.minOrNull()
        val max = valid.maxOrNull()
        val jitter = if (valid.size >= 2) {
            val diffs = valid.zipWithNext { a, b -> abs(b - a) }
            diffs.average().roundToInt()
        } else null
        val current = samples.lastOrNull()?.rttMs
        val stability = when {
            samples.isEmpty() -> "Ölçüm bekleniyor"
            lossPct >= 40 -> "Kararsız (Yüksek Kayıp)"
            lossPct >= 15 || (jitter != null && jitter > 60) -> "Orta Stabilite"
            avg != null && avg <= 80 && lossPct == 0 -> "Yüksek Stabilite"
            avg != null && avg <= 150 -> "İyi Stabilite"
            else -> "Yüksek Gecikme"
        }

        return ConnectionReport(
            connected = true,
            protocolLabel = protocolLabel.ifBlank { "—" },
            isTcpOnly = isTcpOnly,
            currentRttMs = current,
            averageMs = avg,
            minMs = min,
            maxMs = max,
            jitterMs = jitter,
            packetLossPercent = lossPct,
            stabilityLabelTr = stability,
            samples = samples.takeLast(DEFAULT_MAX_SAMPLES),
            ipLocation = ipLocation,
            lastUpdatedMs = samples.lastOrNull()?.timestampMs ?: nowMs
        )
    }
}
