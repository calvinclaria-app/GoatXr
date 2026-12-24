package com.example.vpn

import android.os.Build
import com.example.data.model.ProtocolType

enum class NativeCoreStatus(val labelTr: String) {
    CORE_READY("CORE_READY"),
    CORE_LOADING("CORE_LOADING"),
    CORE_MISSING("CORE_MISSING"),
    CORE_UNSUPPORTED_ABI("CORE_UNSUPPORTED_ABI"),
    CORE_INTEGRITY_FAILED("CORE_INTEGRITY_FAILED"),
    CORE_LICENSE_BLOCKED("CORE_LICENSE_BLOCKED"),
    CORE_CONFIG_UNSUPPORTED("CORE_CONFIG_UNSUPPORTED"),
    CORE_INITIALIZATION_FAILED("CORE_INITIALIZATION_FAILED"),
    CORE_TEST_FAILED("CORE_TEST_FAILED"),
    CORE_RUNTIME_FAILED("CORE_RUNTIME_FAILED")
}

data class NativeCoreDescriptor(
    val id: String,
    val displayName: String,
    val version: String,
    val nativeLibraryPresent: Boolean,
    val supportedAbis: List<String>,
    val supportedProtocols: List<ProtocolType>,
    val tunCapable: Boolean,
    val tcpSupported: Boolean,
    val udpSupported: Boolean,
    val dnsSupported: Boolean,
    val status: NativeCoreStatus,
    val licenseName: String,
    val sourceOrigin: String,
    val detailTr: String,
    val integrityResult: String = "UNVERIFIED",
    val lastFailureCategory: String = ""
)

data class AutoEngineSelection(
    val protocol: ProtocolType,
    val selectedCore: NativeCoreDescriptor?,
    val isReadyForTunnel: Boolean,
    val isScopedProxyFallback: Boolean,
    val explanationTr: String
)

/**
 * V18 Centralized Native Core Manager & GOAT AUTO ENGINE selector.
 *
 * Security & honesty guarantees:
 * - Never downloads arbitrary runtime .so files from remote URLs or proxy providers.
 * - Reports CORE_READY only when the genuine library actually loads or is a built-in API 29+ system capability.
 * - Never picks WireGuard for HTTP/SOCKS proxies or OpenVPN for ordinary SOCKS endpoints.
 */
object NativeCoreManager {
    const val WIREGUARD_MAVEN_VERSION = "1.0.20230427"

    private val KNOWN_ABIS = setOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")

    private val isWireGuardTunnelClassPresent: Boolean by lazy {
        runCatching {
            Class.forName("com.wireguard.android.backend.GoBackend")
            true
        }.getOrDefault(false)
    }

    private fun checkNativeLibraryLoad(libName: String): Boolean =
        runCatching {
            System.loadLibrary(libName)
            true
        }.getOrDefault(false)

    fun isWireGuardCoreReady(
        nativeLoadedOverride: Boolean? = null
    ): Boolean = nativeLoadedOverride ?: (isWireGuardTunnelClassPresent && checkNativeLibraryLoad("wg-go"))

    fun registry(
        sdkInt: Int = Build.VERSION.SDK_INT,
        deviceAbis: List<String> = TunEngineAdapter.detectDeviceAbis(),
        wireGuardReadyOverride: Boolean? = null,
        singBoxReadyOverride: Boolean? = null,
        openVpnReadyOverride: Boolean? = null
    ): List<NativeCoreDescriptor> {
        val validAbis = TunEngineAdapter.filterValidNdkAbis(deviceAbis)
        val activeAbi = validAbis.firstOrNull { it in KNOWN_ABIS }
        val abiSupported = validAbis.isEmpty() || activeAbi != null

        val wgLoaded = wireGuardReadyOverride ?: isWireGuardCoreReady()
        val singBoxLoaded = singBoxReadyOverride ?: TunEngineAdapter.isSingBoxNativeLoaded
        val tun2SocksLoaded = TunEngineAdapter.isNativeTun2SocksLoaded
        val openVpnLoaded = openVpnReadyOverride ?: TunEngineAdapter.isOpenVpnNativeLoaded
        val scopedHttpReady = sdkInt >= Build.VERSION_CODES.Q

        return listOf(
            NativeCoreDescriptor(
                id = "wireguard_tunnel",
                displayName = "WireGuard Android Tunnel",
                version = WIREGUARD_MAVEN_VERSION,
                nativeLibraryPresent = wgLoaded || isWireGuardTunnelClassPresent,
                supportedAbis = if (wgLoaded || isWireGuardTunnelClassPresent) listOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64") else emptyList(),
                supportedProtocols = listOf(ProtocolType.WIREGUARD),
                tunCapable = wgLoaded,
                tcpSupported = wgLoaded,
                udpSupported = wgLoaded,
                dnsSupported = wgLoaded,
                status = when {
                    !abiSupported -> NativeCoreStatus.CORE_UNSUPPORTED_ABI
                    wgLoaded -> NativeCoreStatus.CORE_READY
                    isWireGuardTunnelClassPresent -> NativeCoreStatus.CORE_INITIALIZATION_FAILED
                    else -> NativeCoreStatus.CORE_MISSING
                },
                licenseName = "Apache-2.0",
                sourceOrigin = "Maven Central: com.wireguard.android:tunnel:$WIREGUARD_MAVEN_VERSION",
                detailTr = when {
                    wgLoaded -> "Resmi WireGuard yerel çekirdeği yüklü (geçerli WireGuard anahtar/uç nokta profili gerektirir)."
                    isWireGuardTunnelClassPresent -> "WireGuard AAR sınıfları paketli ancak libwg-go bu ortamda yüklenemedi."
                    else -> "WireGuard yerel çekirdeği bulunamadı."
                }
            ),
            NativeCoreDescriptor(
                id = "android_scoped_http",
                displayName = "Android Scoped HTTP/HTTPS + SOCKS4/5 Köprüsü",
                version = "Built-in API 29+",
                nativeLibraryPresent = scopedHttpReady,
                supportedAbis = deviceAbis.ifEmpty { listOf("all") },
                supportedProtocols = listOf(ProtocolType.HTTP, ProtocolType.HTTPS, ProtocolType.SOCKS4, ProtocolType.SOCKS5),
                tunCapable = false,
                tcpSupported = scopedHttpReady,
                udpSupported = false,
                dnsSupported = scopedHttpReady,
                status = if (scopedHttpReady) NativeCoreStatus.CORE_READY else NativeCoreStatus.CORE_UNSUPPORTED_ABI,
                licenseName = "Android Platform SDK",
                sourceOrigin = "Android VpnService.setHttpProxy + 127.0.0.1 korumalı SOCKS köprüsü",
                detailTr = if (scopedHttpReady) {
                    "HTTP/HTTPS ve SOCKS4/4a/5 (+auth) TCP trafiği ve korumalı DNS rölesi hazır. Ham UDP paket düzeyi TUN için libbox/tun2socks gerekir."
                } else {
                    "Android 10 (API 29+) gerektirir."
                }
            ),
            NativeCoreDescriptor(
                id = "sing_box_libbox",
                displayName = "sing-box (libbox)",
                version = if (singBoxLoaded) "Bundled" else "Unbundled",
                nativeLibraryPresent = singBoxLoaded,
                supportedAbis = if (singBoxLoaded) deviceAbis else emptyList(),
                supportedProtocols = listOf(
                    ProtocolType.SOCKS4, ProtocolType.SOCKS5, ProtocolType.HTTP,
                    ProtocolType.HTTPS, ProtocolType.SHADOWSOCKS, ProtocolType.V2RAY
                ),
                tunCapable = singBoxLoaded,
                tcpSupported = singBoxLoaded,
                udpSupported = singBoxLoaded,
                dnsSupported = singBoxLoaded,
                status = when {
                    !abiSupported -> NativeCoreStatus.CORE_UNSUPPORTED_ABI
                    singBoxLoaded -> NativeCoreStatus.CORE_READY
                    else -> NativeCoreStatus.CORE_MISSING
                },
                licenseName = "GPL-3.0",
                sourceOrigin = "Upstream: github.com/singbox-libbox/libbox-android (bu derlemede paketlenmedi)",
                detailTr = if (singBoxLoaded) {
                    "sing-box yerel TUN çekirdeği aktif."
                } else {
                    "Resmi halef repo (singbox-libbox/libbox-android) bu APK'da sabitlenmiş sürümle henüz paketlenmedi; eski singbox-android/libbox kullanımdan kaldırıldı."
                }
            ),
            NativeCoreDescriptor(
                id = "tun2socks_native",
                displayName = "tun2socks",
                version = if (tun2SocksLoaded) "Bundled" else "Unbundled",
                nativeLibraryPresent = tun2SocksLoaded,
                supportedAbis = if (tun2SocksLoaded) validAbis else emptyList(),
                supportedProtocols = listOf(ProtocolType.SOCKS4, ProtocolType.SOCKS5),
                tunCapable = tun2SocksLoaded,
                tcpSupported = tun2SocksLoaded,
                udpSupported = false,
                dnsSupported = false,
                status = if (tun2SocksLoaded) NativeCoreStatus.CORE_READY else NativeCoreStatus.CORE_MISSING,
                licenseName = "MIT / BSD",
                sourceOrigin = "Upstream: github.com/xjasonlyu/tun2socks (paketlenmedi)",
                detailTr = if (tun2SocksLoaded) "tun2socks FD modu yüklü." else "Bu derlemede libtun2socks.so mevcut değil; Play uyumluluğu gereği harici .so indirilmez."
            ),
            NativeCoreDescriptor(
                id = "openvpn3_core",
                displayName = "OpenVPN 3 Core",
                version = if (openVpnLoaded) "Bundled" else "Unbundled",
                nativeLibraryPresent = openVpnLoaded,
                supportedAbis = if (openVpnLoaded) validAbis else emptyList(),
                supportedProtocols = listOf(ProtocolType.OPENVPN),
                tunCapable = openVpnLoaded,
                tcpSupported = openVpnLoaded,
                udpSupported = openVpnLoaded,
                dnsSupported = openVpnLoaded,
                status = if (openVpnLoaded) NativeCoreStatus.CORE_READY else NativeCoreStatus.CORE_MISSING,
                licenseName = "AGPL-3.0",
                sourceOrigin = "Upstream: github.com/OpenVPN/openvpn3 (C++/NDK köprüsü paketlenmedi)",
                detailTr = if (openVpnLoaded) {
                    "OpenVPN 3 yerel çekirdeği aktif (.ovpn profili gerektirir)."
                } else {
                    "OpenVPN 3 C++/NDK köprüsü (libovpnexec.so) bu APK'da paketlenmedi."
                }
            )
        )
    }

    /**
     * GOAT AUTO ENGINE selector — chooses strictly compatible backend for the declared protocol.
     * Never substitutes WireGuard for HTTP/SOCKS or OpenVPN for ordinary proxy endpoints.
     */
    fun selectBestEngine(
        protocol: ProtocolType,
        cores: List<NativeCoreDescriptor> = registry()
    ): AutoEngineSelection {
        val fullTunCore = cores.firstOrNull {
            it.status == NativeCoreStatus.CORE_READY &&
                it.tunCapable &&
                protocol in it.supportedProtocols
        }
        if (fullTunCore != null) {
            return AutoEngineSelection(
                protocol = protocol,
                selectedCore = fullTunCore,
                isReadyForTunnel = true,
                isScopedProxyFallback = false,
                explanationTr = "GOAT AUTO ENGINE: ${fullTunCore.displayName} (${fullTunCore.version}) seçildi."
            )
        }

        val scopedFallback = cores.firstOrNull {
            it.status == NativeCoreStatus.CORE_READY &&
                !it.tunCapable &&
                protocol in it.supportedProtocols
        }
        if (scopedFallback != null) {
            return AutoEngineSelection(
                protocol = protocol,
                selectedCore = scopedFallback,
                isReadyForTunnel = true,
                isScopedProxyFallback = true,
                explanationTr = "GOAT AUTO ENGINE: ${scopedFallback.displayName} seçildi (kapsamlı HTTP/HTTPS TCP proxy; tam UDP TUN değildir)."
            )
        }

        val missingCore = cores.firstOrNull { protocol in it.supportedProtocols }
        return AutoEngineSelection(
            protocol = protocol,
            selectedCore = missingCore,
            isReadyForTunnel = false,
            isScopedProxyFallback = false,
            explanationTr = missingCore?.detailTr
                ?: "${protocol.displayName} için uyumlu yerel ağ çekirdeği bu derlemede bulunmuyor."
        )
    }

    /**
     * V32.1 factory returning the single-TUN-owner EngineSessionController backed by real modular adapters.
     */
    fun defaultEngineController(
        rootLicenseGplCompatible: Boolean = false
    ): com.example.vpn.engines.EngineSessionController =
        com.example.vpn.engines.EngineSessionController(
            adapters = listOf(
                com.example.vpn.engines.LibboxEngineAdapter(rootLicenseGplCompatible = rootLicenseGplCompatible),
                com.example.vpn.engines.Tun2SocksEngineAdapter(),
                com.example.vpn.engines.OpenVpn3EngineAdapter()
            )
        )
}
