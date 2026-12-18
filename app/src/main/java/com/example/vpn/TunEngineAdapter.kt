package com.example.vpn

import com.example.data.model.ProtocolType
import com.example.i18n.AppLanguage

enum class TunnelEngineKind {
    SCOPED_HTTP_PROXY_PLUS_PROTECTED_DNS,
    NATIVE_TUN2SOCKS,
    WIREGUARD_NATIVE,
    OPENVPN_NATIVE,
    SINGBOX_OR_XRAY_CORE
}

data class TunnelEngineCapabilityReport(
    val protocol: ProtocolType,
    val engineKind: TunnelEngineKind,
    val isNativeEngineInstalled: Boolean,
    val supportsFullDeviceTcp: Boolean,
    val supportsFullDeviceUdp: Boolean,
    val supportsScopedHttpProxy: Boolean,
    val supportsProtectedDnsRelay: Boolean
) {
    fun honestStatusMessage(language: AppLanguage): String {
        return if (isNativeEngineInstalled) {
            if (language == AppLanguage.TR) {
                "${protocol.displayName} tam TCP/UDP TUN motoru aktif."
            } else {
                "${protocol.displayName} full TCP/UDP TUN engine active."
            }
        } else if (supportsScopedHttpProxy) {
            if (language == AppLanguage.TR) {
                "Android 10+ kapsamlı HTTP/HTTPS Proxy + Korumalı DNS/DoH/DoT rölesi kullanılabilir; tam paket düzeyinde TCP/UDP tun2socks çekirdeği bu derlemede yüklü değil."
            } else {
                "Android 10+ scoped HTTP/HTTPS Proxy + Protected DNS/DoH/DoT relay available; full packet-level TCP/UDP tun2socks core is not bundled in this build."
            }
        } else {
            if (language == AppLanguage.TR) {
                "Yapılandırma kaydedildi — çekirdek yüklü değil (${protocol.displayName} tam cihaz TUN motoru bağlı değil)."
            } else {
                "Configuration saved — engine not installed (${protocol.displayName} native TUN engine is not linked in this build)."
            }
        }
    }
}

/**
 * Honest native TUN engine adapter.
 * Probes for real native JNI engines (tun2socks, wireguard-go, libovpn, libxray/libsingbox)
 * without fabricating tunnel forwarding when native binaries are absent.
 */
object TunEngineAdapter {
    val isNativeTun2SocksLoaded: Boolean by lazy {
        runCatching {
            System.loadLibrary("tun2socks")
            true
        }.getOrDefault(false)
    }

    val isWireGuardNativeLoaded: Boolean by lazy {
        runCatching {
            System.loadLibrary("wg-go")
            true
        }.getOrDefault(false)
    }

    val isOpenVpnNativeLoaded: Boolean by lazy {
        runCatching {
            System.loadLibrary("ovpnexec")
            true
        }.getOrDefault(false)
    }

    val isV2RayCoreLoaded: Boolean by lazy {
        runCatching {
            System.loadLibrary("gojni")
            true
        }.getOrDefault(false)
    }

    fun inspectCapability(protocol: ProtocolType, sdkInt: Int): TunnelEngineCapabilityReport {
        val scopedHttp = VpnEngineCapabilities.supportsSystemTunRelay(protocol, sdkInt)
        return when (protocol) {
            ProtocolType.HTTP, ProtocolType.HTTPS -> TunnelEngineCapabilityReport(
                protocol = protocol,
                engineKind = if (isNativeTun2SocksLoaded) TunnelEngineKind.NATIVE_TUN2SOCKS else TunnelEngineKind.SCOPED_HTTP_PROXY_PLUS_PROTECTED_DNS,
                isNativeEngineInstalled = isNativeTun2SocksLoaded,
                supportsFullDeviceTcp = isNativeTun2SocksLoaded,
                supportsFullDeviceUdp = isNativeTun2SocksLoaded,
                supportsScopedHttpProxy = scopedHttp,
                supportsProtectedDnsRelay = true
            )
            ProtocolType.SOCKS5, ProtocolType.SOCKS4 -> TunnelEngineCapabilityReport(
                protocol = protocol,
                engineKind = TunnelEngineKind.NATIVE_TUN2SOCKS,
                isNativeEngineInstalled = isNativeTun2SocksLoaded,
                supportsFullDeviceTcp = isNativeTun2SocksLoaded,
                supportsFullDeviceUdp = protocol == ProtocolType.SOCKS5 && isNativeTun2SocksLoaded,
                supportsScopedHttpProxy = false,
                supportsProtectedDnsRelay = true
            )
            ProtocolType.WIREGUARD -> TunnelEngineCapabilityReport(
                protocol = protocol,
                engineKind = TunnelEngineKind.WIREGUARD_NATIVE,
                isNativeEngineInstalled = isWireGuardNativeLoaded,
                supportsFullDeviceTcp = isWireGuardNativeLoaded,
                supportsFullDeviceUdp = isWireGuardNativeLoaded,
                supportsScopedHttpProxy = false,
                supportsProtectedDnsRelay = false
            )
            ProtocolType.OPENVPN -> TunnelEngineCapabilityReport(
                protocol = protocol,
                engineKind = TunnelEngineKind.OPENVPN_NATIVE,
                isNativeEngineInstalled = isOpenVpnNativeLoaded,
                supportsFullDeviceTcp = isOpenVpnNativeLoaded,
                supportsFullDeviceUdp = isOpenVpnNativeLoaded,
                supportsScopedHttpProxy = false,
                supportsProtectedDnsRelay = false
            )
            ProtocolType.V2RAY, ProtocolType.SHADOWSOCKS -> TunnelEngineCapabilityReport(
                protocol = protocol,
                engineKind = TunnelEngineKind.SINGBOX_OR_XRAY_CORE,
                isNativeEngineInstalled = isV2RayCoreLoaded,
                supportsFullDeviceTcp = isV2RayCoreLoaded,
                supportsFullDeviceUdp = isV2RayCoreLoaded,
                supportsScopedHttpProxy = false,
                supportsProtectedDnsRelay = false
            )
            ProtocolType.MTPROTO, ProtocolType.PPTP -> TunnelEngineCapabilityReport(
                protocol = protocol,
                engineKind = TunnelEngineKind.SCOPED_HTTP_PROXY_PLUS_PROTECTED_DNS,
                isNativeEngineInstalled = false,
                supportsFullDeviceTcp = false,
                supportsFullDeviceUdp = false,
                supportsScopedHttpProxy = false,
                supportsProtectedDnsRelay = false
            )
        }
    }
}
