package com.example.vpn.engines

import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.DiagnosticRedactor
import com.example.data.model.ProtocolType
import com.example.vpn.NativeCoreStatus
import com.example.vpn.TunEngineAdapter

data class ParsedOvpnSummary(
    val valid: Boolean,
    val remoteHost: String = "",
    val remotePort: Int = 0,
    val transportProto: String = "",
    val hasCaBlock: Boolean = false,
    val hasClientCert: Boolean = false,
    val hasPrivateKey: Boolean = false,
    val requiresAuthUserPass: Boolean = false,
    val errorReason: String = ""
)

/**
 * V32.1 OpenVPN 3 Core adapter (upstream: github.com/OpenVPN/openvpn3, dual-licensed AGPL-3.0 OR MPL-2.0).
 *
 * Honesty & security guarantees:
 * - Strictly redacts private keys, certificates, tls-crypt/tls-auth blocks, and credentials.
 * - Reports CORE_MISSING honestly because CMake/Ninja/Android NDK are absent in this build host.
 */
class OpenVpn3EngineAdapter(
    private val nativeLoadedOverride: Boolean? = null
) : VpnEngineAdapter {
    override val engineId: String = "openvpn3_core"
    override val displayName: String = "OpenVPN 3 Core"
    override val version: String = "unbundled (AGPL-3.0 / MPL-2.0)"
    override val upstreamOrigin: String = "github.com/OpenVPN/openvpn3"
    override val licenseName: String = "AGPL-3.0 OR MPL-2.0"
    override val supportedAbis: List<String> = KNOWN_ABIS
    override val supportedProtocols: Set<ProtocolType> = setOf(ProtocolType.OPENVPN)
    override val supportsTun: Boolean = true
    override val supportsTcp: Boolean = true
    override val supportsUdp: Boolean = true
    override val supportsIpv4: Boolean = true
    override val supportsIpv6: Boolean = true
    override val supportsDns: Boolean = true

    @Volatile
    private var lastStats = EngineSessionStats()

    private fun isNativePresent(): Boolean = nativeLoadedOverride ?: TunEngineAdapter.isOpenVpnNativeLoaded

    override fun currentStatus(deviceAbis: List<String>): NativeCoreStatus {
        val validAbis = TunEngineAdapter.filterValidNdkAbis(deviceAbis)
        if (deviceAbis.isNotEmpty() && validAbis.none { it in KNOWN_ABIS }) {
            return NativeCoreStatus.CORE_UNSUPPORTED_ABI
        }
        return if (isNativePresent()) NativeCoreStatus.CORE_READY else NativeCoreStatus.CORE_MISSING
    }

    fun parseOvpnConfig(rawConfig: String): ParsedOvpnSummary {
        val text = rawConfig.trim()
        if (text.isEmpty()) {
            return ParsedOvpnSummary(valid = false, errorReason = ".ovpn profili boş.")
        }
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith(";") }
        val remoteLine = lines.firstOrNull { it.startsWith("remote ", ignoreCase = true) }
            ?: return ParsedOvpnSummary(valid = false, errorReason = ".ovpn dosyasında 'remote <host> <port>' satırı eksik.")

        val parts = remoteLine.split(Regex("\\s+"))
        val host = parts.getOrNull(1).orEmpty()
        val port = parts.getOrNull(2)?.toIntOrNull() ?: 1194
        if (host.isBlank() || port !in 1..65535) {
            return ParsedOvpnSummary(valid = false, errorReason = "Geçersiz OpenVPN remote host veya port.")
        }

        val protoLine = lines.firstOrNull { it.startsWith("proto ", ignoreCase = true) }
            ?.substringAfter(' ')
            ?.trim()
            ?.lowercase()
            .orEmpty()
        val proto = when {
            protoLine.startsWith("tcp") -> "tcp"
            protoLine.startsWith("udp") -> "udp"
            parts.getOrNull(3)?.lowercase()?.startsWith("tcp") == true -> "tcp"
            else -> "udp"
        }

        val lower = text.lowercase()
        val hasCa = lower.contains("<ca>") && lower.contains("</ca>")
        val hasCert = lower.contains("<cert>") && lower.contains("</cert>")
        val hasKey = lower.contains("<key>") && lower.contains("</key>")
        val needsAuth = lines.any { it.startsWith("auth-user-pass", ignoreCase = true) }

        return ParsedOvpnSummary(
            valid = hasCa || hasCert,
            remoteHost = host,
            remotePort = port,
            transportProto = proto,
            hasCaBlock = hasCa,
            hasClientCert = hasCert,
            hasPrivateKey = hasKey,
            requiresAuthUserPass = needsAuth,
            errorReason = if (hasCa || hasCert) "" else ".ovpn dosyasında <ca> veya <cert> bloğu eksik."
        )
    }

    override fun validateProfile(config: EngineProfileConfig): EngineValidationResult {
        if (config.protocol != ProtocolType.OPENVPN) {
            return EngineValidationResult(
                valid = false,
                errorStatus = NativeCoreStatus.CORE_CONFIG_UNSUPPORTED,
                errorCategory = ConnectionErrorCategory.UNSUPPORTED_PROTOCOL,
                safeReason = "OpenVPN 3 yalnızca OPENVPN protokolünü destekler."
            )
        }
        if (config.rawConfigText.isNotBlank()) {
            val parsed = parseOvpnConfig(config.rawConfigText)
            if (!parsed.valid) {
                return EngineValidationResult(
                    valid = false,
                    errorStatus = NativeCoreStatus.CORE_CONFIG_UNSUPPORTED,
                    errorCategory = ConnectionErrorCategory.INVALID_PROXY_CONFIG,
                    safeReason = parsed.errorReason
                )
            }
            return EngineValidationResult(valid = true)
        }
        if (config.host.isBlank() || config.port !in 1..65535) {
            return EngineValidationResult(
                valid = false,
                errorStatus = NativeCoreStatus.CORE_CONFIG_UNSUPPORTED,
                errorCategory = ConnectionErrorCategory.INVALID_PROXY_CONFIG,
                safeReason = "Geçerli OpenVPN sunucu adresi/portu veya .ovpn dosyası gerekli."
            )
        }
        return EngineValidationResult(valid = true)
    }

    override suspend fun initialize(deviceAbis: List<String>): EngineSelfTestResult = selfTest(deviceAbis)

    override suspend fun start(config: EngineProfileConfig): Result<Unit> {
        val status = currentStatus(TunEngineAdapter.detectDeviceAbis())
        if (status != NativeCoreStatus.CORE_READY) {
            return Result.failure(
                IllegalStateException("${status.name}: libovpnexec.so paketlenmemiş (CMake/Ninja/NDK bu ortamda kurulu değil).")
            )
        }
        val validation = validateProfile(config)
        if (!validation.valid) {
            return Result.failure(IllegalArgumentException(validation.safeReason))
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
            NativeCoreStatus.CORE_READY -> "libovpnexec.so yüklü (${activeAbi ?: "unknown"})."
            NativeCoreStatus.CORE_UNSUPPORTED_ABI -> "Uyumlu ABI bulunamadı: ${deviceAbis.joinToString()}"
            else -> "BLOCKED: libovpnexec.so paketlenmemiş — OpenVPN 3 C++/CMake/NDK araçları bu ortamda yok (AGPL-3.0 / MPL-2.0)."
        }
        return EngineSelfTestResult(
            passed = status == NativeCoreStatus.CORE_READY,
            status = status,
            activeAbi = activeAbi,
            safeDetail = detail,
            errorCategory = if (status == NativeCoreStatus.CORE_READY) null else ConnectionErrorCategory.UNSUPPORTED_PROTOCOL
        )
    }

    override fun redactDiagnostic(raw: String): String {
        val strippedPem = raw
            .replace(Regex("(?s)<key>.*?</key>"), "<key>***REDACTED***</key>")
            .replace(Regex("(?s)<cert>.*?</cert>"), "<cert>***REDACTED***</cert>")
            .replace(Regex("(?s)<tls-crypt>.*?</tls-crypt>"), "<tls-crypt>***REDACTED***</tls-crypt>")
            .replace(Regex("(?s)<tls-auth>.*?</tls-auth>"), "<tls-auth>***REDACTED***</tls-auth>")
            .replace(Regex("(?s)-----BEGIN [A-Z0-9 ]+-----.*?-----END [A-Z0-9 ]+-----"), "***PEM_REDACTED***")
        return DiagnosticRedactor.redact(strippedPem)
    }

    companion object {
        val KNOWN_ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
    }
}
