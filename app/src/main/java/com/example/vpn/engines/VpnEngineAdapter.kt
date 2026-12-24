package com.example.vpn.engines

import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.DiagnosticRedactor
import com.example.data.model.ProtocolType
import com.example.vpn.NativeCoreStatus
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Immutable profile payload handed to a V32.1 engine adapter.
 * Credentials are strictly kept in memory and MUST be masked via [redactSummary].
 */
data class EngineProfileConfig(
    val profileId: String,
    val profileName: String,
    val protocol: ProtocolType,
    val host: String,
    val port: Int,
    val username: String = "",
    val password: String = "",
    val sock4UserId: String = "",
    val rawConfigText: String = "",
    val primaryDns: String = "1.1.1.1",
    val secondaryDns: String = "",
    val mtu: Int = 1400,
    val ipv6Enabled: Boolean = false,
    val verifiedUdpAssociate: Boolean = false,
    val tunFd: Int = -1
) {
    fun redactSummary(): String {
        val maskedHost = maskHost(host)
        val authFlag = if (username.isNotBlank() || password.isNotBlank() || sock4UserId.isNotBlank()) "auth=***" else "auth=none"
        return DiagnosticRedactor.redact("${protocol.name} $maskedHost:$port ($authFlag, mtu=$mtu)")
    }

    companion object {
        fun maskHost(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return "—"
            val ipv4 = trimmed.split(".")
            if (ipv4.size == 4 && ipv4.all { it.toIntOrNull() in 0..255 }) {
                return "${ipv4[0]}.${ipv4[1]}.***.***"
            }
            if (trimmed.length <= 6) return "***"
            return trimmed.take(3) + "***" + trimmed.takeLast(3)
        }
    }
}

data class EngineValidationResult(
    val valid: Boolean,
    val errorStatus: NativeCoreStatus? = null,
    val errorCategory: ConnectionErrorCategory? = null,
    val safeReason: String = ""
)

data class EngineSessionStats(
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val activeTunFd: Int = -1,
    val startedAtMs: Long = 0L,
    val measuredRttMs: Int? = null,
    val measuredLossPercent: Int? = null
)

data class EngineSelfTestResult(
    val passed: Boolean,
    val status: NativeCoreStatus,
    val activeAbi: String?,
    val safeDetail: String,
    val errorCategory: ConnectionErrorCategory? = null
)

/**
 * Clean V32.1 contract implemented by every tunnel/proxy engine adapter.
 * No adapter may report CORE_READY unless its library actually loads, matches ABI, and passes selfTest.
 */
interface VpnEngineAdapter {
    val engineId: String
    val displayName: String
    val version: String
    val upstreamOrigin: String
    val licenseName: String
    val supportedAbis: List<String>
    val supportedProtocols: Set<ProtocolType>
    val supportsTun: Boolean
    val supportsTcp: Boolean
    val supportsUdp: Boolean
    val supportsIpv4: Boolean
    val supportsIpv6: Boolean
    val supportsDns: Boolean

    fun currentStatus(deviceAbis: List<String>): NativeCoreStatus
    fun validateProfile(config: EngineProfileConfig): EngineValidationResult
    suspend fun initialize(deviceAbis: List<String>): EngineSelfTestResult
    suspend fun start(config: EngineProfileConfig): Result<Unit>
    suspend fun stop(): Result<Unit>
    fun currentStats(): EngineSessionStats
    suspend fun selfTest(deviceAbis: List<String>): EngineSelfTestResult
    fun redactDiagnostic(raw: String): String = DiagnosticRedactor.redact(raw)
}

/**
 * Enforces single-session, single-TUN-owner invariants across all engines.
 * Never silently substitutes an incompatible protocol engine.
 */
class EngineSessionController(
    private val adapters: List<VpnEngineAdapter>
) {
    private val mutex = Mutex()
    private var activeAdapter: VpnEngineAdapter? = null

    fun registeredAdapters(): List<VpnEngineAdapter> = adapters

    fun selectCompatibleAdapter(
        protocol: ProtocolType,
        deviceAbis: List<String>,
        requireFullTun: Boolean
    ): VpnEngineAdapter? {
        return adapters.firstOrNull { adapter ->
            protocol in adapter.supportedProtocols &&
                (!requireFullTun || adapter.supportsTun) &&
                adapter.currentStatus(deviceAbis) == NativeCoreStatus.CORE_READY
        }
    }

    suspend fun startSession(
        adapter: VpnEngineAdapter,
        config: EngineProfileConfig,
        deviceAbis: List<String>
    ): Result<Unit> = mutex.withLock {
        if (config.protocol !in adapter.supportedProtocols) {
            return Result.failure(
                IllegalArgumentException("CORE_CONFIG_UNSUPPORTED: ${adapter.engineId} does not support ${config.protocol.name}")
            )
        }
        val status = adapter.currentStatus(deviceAbis)
        if (status != NativeCoreStatus.CORE_READY) {
            return Result.failure(
                IllegalStateException("${status.name}: ${adapter.displayName} is not ready in this build.")
            )
        }
        val validation = adapter.validateProfile(config)
        if (!validation.valid) {
            return Result.failure(IllegalArgumentException(validation.safeReason.ifBlank { "Invalid profile configuration." }))
        }
        // Always stop any previous session owner cleanly before starting a new TUN session.
        activeAdapter?.let { previous ->
            runCatching { previous.stop() }
            activeAdapter = null
        }
        val started = adapter.start(config)
        if (started.isSuccess) {
            activeAdapter = adapter
        }
        return started
    }

    suspend fun stopActiveSession(): Result<Unit> = mutex.withLock {
        val current = activeAdapter ?: return Result.success(Unit)
        activeAdapter = null
        return current.stop()
    }

    fun activeEngineId(): String? = activeAdapter?.engineId
}
