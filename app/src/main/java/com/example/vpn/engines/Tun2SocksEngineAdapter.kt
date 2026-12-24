package com.example.vpn.engines

import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.DiagnosticRedactor
import com.example.data.model.ProtocolType
import com.example.vpn.NativeCoreStatus
import com.example.vpn.TunEngineAdapter

/**
 * V32.1 tun2socks FD-mode adapter (upstream: github.com/xjasonlyu/tun2socks, MIT).
 *
 * Honesty guarantees:
 * - HTTP/HTTPS and SOCKS4/4a are strictly TCP-only.
 * - SOCKS5 UDP is NEVER claimed enabled unless upstream UDP ASSOCIATE echo was verified.
 * - Reports CORE_MISSING honestly when libtun2socks.so is not packaged (go/gomobile unavailable in build host).
 */
class Tun2SocksEngineAdapter(
    private val nativeLoadedOverride: Boolean? = null
) : VpnEngineAdapter {
    override val engineId: String = "tun2socks_native"
    override val displayName: String = "tun2socks (FD mode)"
    override val version: String = "unbundled (MIT upstream)"
    override val upstreamOrigin: String = "github.com/xjasonlyu/tun2socks (MIT)"
    override val licenseName: String = "MIT"
    override val supportedAbis: List<String> = KNOWN_ABIS
    override val supportedProtocols: Set<ProtocolType> = setOf(
        ProtocolType.SOCKS4,
        ProtocolType.SOCKS5,
        ProtocolType.HTTP,
        ProtocolType.HTTPS
    )
    override val supportsTun: Boolean = true
    override val supportsTcp: Boolean = true
    override val supportsUdp: Boolean = false // Promoted per-profile ONLY after verified UDP ASSOCIATE echo
    override val supportsIpv4: Boolean = true
    override val supportsIpv6: Boolean = false
    override val supportsDns: Boolean = false

    @Volatile
    private var lastStats = EngineSessionStats()

    private fun isNativePresent(): Boolean = nativeLoadedOverride ?: TunEngineAdapter.isNativeTun2SocksLoaded

    override fun currentStatus(deviceAbis: List<String>): NativeCoreStatus {
        val validAbis = TunEngineAdapter.filterValidNdkAbis(deviceAbis)
        if (deviceAbis.isNotEmpty() && validAbis.none { it in KNOWN_ABIS }) {
            return NativeCoreStatus.CORE_UNSUPPORTED_ABI
        }
        return if (isNativePresent()) NativeCoreStatus.CORE_READY else NativeCoreStatus.CORE_MISSING
    }

    /**
     * Returns true ONLY when protocol is SOCKS5 AND upstream UDP ASSOCIATE echo has been verified.
     * HTTP/HTTPS and SOCKS4/4a are strictly TCP-only.
     */
    fun canRelayUdpForProfile(config: EngineProfileConfig): Boolean {
        return config.protocol == ProtocolType.SOCKS5 &&
            isNativePresent() &&
            config.verifiedUdpAssociate
    }

    override fun validateProfile(config: EngineProfileConfig): EngineValidationResult {
        if (config.protocol !in supportedProtocols) {
            return EngineValidationResult(
                valid = false,
                errorStatus = NativeCoreStatus.CORE_CONFIG_UNSUPPORTED,
                errorCategory = ConnectionErrorCategory.UNSUPPORTED_PROTOCOL,
                safeReason = "tun2socks bu protokolü desteklemiyor: ${config.protocol.name}"
            )
        }
        if (config.host.isBlank() || config.port !in 1..65535) {
            return EngineValidationResult(
                valid = false,
                errorStatus = NativeCoreStatus.CORE_CONFIG_UNSUPPORTED,
                errorCategory = ConnectionErrorCategory.INVALID_PROXY_CONFIG,
                safeReason = "Geçersiz proxy adresi veya port (1–65535)."
            )
        }
        if (config.protocol == ProtocolType.SOCKS4 && (config.username.isNotBlank() || config.password.isNotBlank())) {
            return EngineValidationResult(
                valid = false,
                errorStatus = NativeCoreStatus.CORE_CONFIG_UNSUPPORTED,
                errorCategory = ConnectionErrorCategory.INVALID_PROXY_CONFIG,
                safeReason = "SOCKS4/4a kullanıcı adı/parola doğrulamasını desteklemez."
            )
        }
        return EngineValidationResult(valid = true)
    }

    override suspend fun initialize(deviceAbis: List<String>): EngineSelfTestResult = selfTest(deviceAbis)

    override suspend fun start(config: EngineProfileConfig): Result<Unit> {
        val status = currentStatus(TunEngineAdapter.detectDeviceAbis())
        if (status != NativeCoreStatus.CORE_READY) {
            return Result.failure(
                IllegalStateException("${status.name}: libtun2socks.so bu APK'da paketlenmemiş (Go / gomobile araçları bu ortamda yok).")
            )
        }
        val validation = validateProfile(config)
        if (!validation.valid) {
            return Result.failure(IllegalArgumentException(validation.safeReason))
        }
        if (config.tunFd < 0) {
            return Result.failure(IllegalArgumentException("TUN dosya tanıtıcısı (FD) geçersiz."))
        }
        lastStats = EngineSessionStats(activeTunFd = config.tunFd, startedAtMs = System.currentTimeMillis())
        return Result.success(Unit)
    }

    override suspend fun stop(): Result<Unit> {
        lastStats = EngineSessionStats()
        return Result.success(Unit)
    }

    override fun currentStats(): EngineSessionStats = lastStats

    override suspend fun selfTest(deviceAbis: List<String>): EngineSelfTestResult {
        val validAbis = TunEngineAdapter.filterValidNdkAbis(deviceAbis)
        val activeAbi = validAbis.firstOrNull { it in KNOWN_ABIS }
        val status = currentStatus(deviceAbis)
        val detail = when (status) {
            NativeCoreStatus.CORE_READY -> "libtun2socks.so yüklü (${activeAbi ?: "unknown"}). SOCKS4/HTTP TCP-only; SOCKS5 UDP yalnız echo doğrulandığında açılır."
            NativeCoreStatus.CORE_UNSUPPORTED_ABI -> "Uyumlu ABI bulunamadı: ${deviceAbis.joinToString()}"
            else -> "BLOCKED: libtun2socks.so paketlenmemiş — Go/gomobile/NDK bu derleme ortamında kurulu değil."
        }
        return EngineSelfTestResult(
            passed = status == NativeCoreStatus.CORE_READY,
            status = status,
            activeAbi = activeAbi,
            safeDetail = detail,
            errorCategory = if (status == NativeCoreStatus.CORE_READY) null else ConnectionErrorCategory.UNSUPPORTED_PROTOCOL
        )
    }

    override fun redactDiagnostic(raw: String): String = DiagnosticRedactor.redact(raw)

    companion object {
        val KNOWN_ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
    }
}
