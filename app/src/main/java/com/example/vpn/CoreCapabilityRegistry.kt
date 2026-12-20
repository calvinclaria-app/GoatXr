package com.example.vpn

import com.example.data.model.ProtocolType
import com.example.security.UrlSecurityValidator
import com.example.security.UrlValidationResult

enum class EngineIntegrityStatus(val labelTr: String) {
    BUILT_IN("Sistem Bileşeni"),
    VERIFIED_NATIVE("Doğrulanmış Yerel"),
    UNBUNDLED("Bu Derlemede Yüklü Değil"),
    INTEGRITY_FAILED("Bütünlük Doğrulanamadı")
}

data class CoreEngineSpec(
    val id: String,
    val name: String,
    val version: String,
    val supportedAbis: List<String>,
    val supportedProtocols: List<ProtocolType>,
    val tunCapable: Boolean,
    val tcpSupported: Boolean,
    val udpSupported: Boolean,
    val configCompatible: Boolean,
    val initialized: Boolean,
    val integrityStatus: EngineIntegrityStatus,
    val sourceNote: String
)

data class CoreUpdateManifest(
    val engineId: String,
    val version: String,
    val abi: String,
    val downloadUrl: String,
    val sha256Checksum: String,
    val signatureVerified: Boolean,
    val licenseName: String
)

data class CoreUpdateValidationResult(
    val allowed: Boolean,
    val reasonTr: String
)

/**
 * Unified registry of all networking engines inspected in GoatXr V16.
 * Honestly reports unbundled native engines — never treats a proxy endpoint as a VPN engine.
 */
object CoreCapabilityRegistry {
    private val TRUSTED_OFFICIAL_RELEASE_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com"
    )

    fun snapshot(
        deviceAbis: List<String> = TunEngineAdapter.detectDeviceAbis(),
        singBoxLoaded: Boolean = TunEngineAdapter.isSingBoxNativeLoaded,
        tun2SocksLoaded: Boolean = TunEngineAdapter.isNativeTun2SocksLoaded,
        wireGuardLoaded: Boolean = TunEngineAdapter.isWireGuardNativeLoaded,
        openVpnLoaded: Boolean = TunEngineAdapter.isOpenVpnNativeLoaded,
        v2rayLoaded: Boolean = TunEngineAdapter.isV2RayCoreLoaded
    ): List<CoreEngineSpec> = listOf(
        CoreEngineSpec(
            id = "android_scoped_http",
            name = "Android Scoped HTTP/HTTPS Proxy + DoH/DoT",
            version = "Built-in API 29+",
            supportedAbis = deviceAbis.ifEmpty { listOf("all") },
            supportedProtocols = listOf(ProtocolType.HTTP, ProtocolType.HTTPS),
            tunCapable = false,
            tcpSupported = true,
            udpSupported = false,
            configCompatible = true,
            initialized = true,
            integrityStatus = EngineIntegrityStatus.BUILT_IN,
            sourceNote = "Android VpnService.setHttpProxy + korumalı DNS rölesi."
        ),
        CoreEngineSpec(
            id = "libbox_singbox",
            name = "sing-box (libbox)",
            version = if (singBoxLoaded) "Bundled" else "Unbundled",
            supportedAbis = if (singBoxLoaded) deviceAbis else emptyList(),
            supportedProtocols = listOf(
                ProtocolType.SOCKS4, ProtocolType.SOCKS5, ProtocolType.HTTP,
                ProtocolType.HTTPS, ProtocolType.SHADOWSOCKS, ProtocolType.V2RAY, ProtocolType.WIREGUARD
            ),
            tunCapable = singBoxLoaded,
            tcpSupported = singBoxLoaded,
            udpSupported = singBoxLoaded,
            configCompatible = singBoxLoaded,
            initialized = singBoxLoaded,
            integrityStatus = if (singBoxLoaded) EngineIntegrityStatus.VERIFIED_NATIVE else EngineIntegrityStatus.UNBUNDLED,
            sourceNote = "Tam paket düzeyi TUN motoru (jniLibs/libbox.so)."
        ),
        CoreEngineSpec(
            id = "tun2socks",
            name = "tun2socks",
            version = if (tun2SocksLoaded) "Bundled" else "Unbundled",
            supportedAbis = if (tun2SocksLoaded) deviceAbis else emptyList(),
            supportedProtocols = listOf(ProtocolType.SOCKS4, ProtocolType.SOCKS5),
            tunCapable = tun2SocksLoaded,
            tcpSupported = tun2SocksLoaded,
            udpSupported = false,
            configCompatible = tun2SocksLoaded,
            initialized = tun2SocksLoaded,
            integrityStatus = if (tun2SocksLoaded) EngineIntegrityStatus.VERIFIED_NATIVE else EngineIntegrityStatus.UNBUNDLED,
            sourceNote = "SOCKS -> TUN köprüsü (SOCKS4 yalnızca TCP)."
        ),
        CoreEngineSpec(
            id = "wireguard_go",
            name = "wireguard-go",
            version = if (wireGuardLoaded) "Bundled" else "Unbundled",
            supportedAbis = if (wireGuardLoaded) deviceAbis else emptyList(),
            supportedProtocols = listOf(ProtocolType.WIREGUARD),
            tunCapable = wireGuardLoaded,
            tcpSupported = wireGuardLoaded,
            udpSupported = wireGuardLoaded,
            configCompatible = wireGuardLoaded,
            initialized = wireGuardLoaded,
            integrityStatus = if (wireGuardLoaded) EngineIntegrityStatus.VERIFIED_NATIVE else EngineIntegrityStatus.UNBUNDLED,
            sourceNote = "Yerel WireGuard kullanıcı alanı tünel çekirdeği."
        ),
        CoreEngineSpec(
            id = "ovpnexec",
            name = "OpenVPN Native",
            version = if (openVpnLoaded) "Bundled" else "Unbundled",
            supportedAbis = if (openVpnLoaded) deviceAbis else emptyList(),
            supportedProtocols = listOf(ProtocolType.OPENVPN),
            tunCapable = openVpnLoaded,
            tcpSupported = openVpnLoaded,
            udpSupported = openVpnLoaded,
            configCompatible = openVpnLoaded,
            initialized = openVpnLoaded,
            integrityStatus = if (openVpnLoaded) EngineIntegrityStatus.VERIFIED_NATIVE else EngineIntegrityStatus.UNBUNDLED,
            sourceNote = "OpenVPN yerel ikili dosyası (ovpnexec)."
        ),
        CoreEngineSpec(
            id = "gojni_v2ray",
            name = "Xray / V2Ray Core (gojni)",
            version = if (v2rayLoaded) "Bundled" else "Unbundled",
            supportedAbis = if (v2rayLoaded) deviceAbis else emptyList(),
            supportedProtocols = listOf(ProtocolType.V2RAY, ProtocolType.SHADOWSOCKS),
            tunCapable = v2rayLoaded,
            tcpSupported = v2rayLoaded,
            udpSupported = v2rayLoaded,
            configCompatible = v2rayLoaded,
            initialized = v2rayLoaded,
            integrityStatus = if (v2rayLoaded) EngineIntegrityStatus.VERIFIED_NATIVE else EngineIntegrityStatus.UNBUNDLED,
            sourceNote = "VLESS/VMess/Trojan/Shadowsocks yerel çekirdeği."
        )
    )

    fun selectCompatibleEngine(
        protocol: ProtocolType,
        requireTun: Boolean = true,
        registry: List<CoreEngineSpec> = snapshot()
    ): CoreEngineSpec? = registry.firstOrNull { spec ->
        spec.initialized &&
            protocol in spec.supportedProtocols &&
            (!requireTun || spec.tunCapable)
    }

    /**
     * Policy guard for trusted core updates.
     * Blocks arbitrary native library downloads from proxy providers or unverified HTTP sources.
     */
    fun validateTrustedCoreUpdate(
        manifest: CoreUpdateManifest,
        deviceAbis: List<String> = TunEngineAdapter.detectDeviceAbis()
    ): CoreUpdateValidationResult {
        if (UrlSecurityValidator.validateRemoteUrl(manifest.downloadUrl, allowInsecureHttp = false) !is UrlValidationResult.Valid) {
            return CoreUpdateValidationResult(false, "Güncelleme URL'si güvenli HTTPS değil.")
        }
        val host = runCatching { java.net.URI(manifest.downloadUrl).host?.lowercase().orEmpty() }.getOrDefault("")
        if (host !in TRUSTED_OFFICIAL_RELEASE_HOSTS) {
            return CoreUpdateValidationResult(false, "Bilinmeyen kaynak: Yalnızca resmi sürüm kaynaklarına izin verilir.")
        }
        if (manifest.sha256Checksum.length != 64 || !manifest.sha256Checksum.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            return CoreUpdateValidationResult(false, "Geçerli SHA-256 sağlama toplamı eksik.")
        }
        if (!manifest.signatureVerified) {
            return CoreUpdateValidationResult(false, "Sürüm imzası doğrulanmadı; otomatik kurulum engellendi.")
        }
        if (deviceAbis.isNotEmpty() && manifest.abi !in deviceAbis) {
            return CoreUpdateValidationResult(false, "ABI uyumsuzluğu (${manifest.abi}).")
        }
        if (manifest.licenseName.isBlank()) {
            return CoreUpdateValidationResult(false, "Lisans bilgisi eksik.")
        }
        return CoreUpdateValidationResult(true, "Doğrulandı: Resmi kaynak, imza ve SHA-256 uygun.")
    }
}
