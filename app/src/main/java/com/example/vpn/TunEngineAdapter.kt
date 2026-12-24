package com.example.vpn

import android.os.Build
import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.CoreEngineStatus
import com.example.data.model.EngineErrorCode
import com.example.data.model.ProtocolCapabilities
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
    val supportsProtectedDnsRelay: Boolean,
    val coreStatus: CoreEngineStatus? = null,
    val protocolCapabilities: ProtocolCapabilities? = null
) {
    fun honestStatusMessage(language: AppLanguage): String {
        return if (isNativeEngineInstalled) {
            if (protocol == ProtocolType.SOCKS4) {
                if (language == AppLanguage.TR) {
                    "SOCKS4 çekirdeği aktif (yalnızca TCP modu — UDP desteklenmez)."
                } else {
                    "SOCKS4 core active (TCP-only mode — UDP unsupported)."
                }
            } else if (language == AppLanguage.TR) {
                "${protocol.displayName} tam TCP/UDP TUN motoru aktif."
            } else {
                "${protocol.displayName} full TCP/UDP TUN engine active."
            }
        } else if (supportsScopedHttpProxy) {
            if (language == AppLanguage.TR) {
                "Android 10+ kapsamlı HTTP/HTTPS Proxy + Korumalı DNS/DoH/DoT rölesi kullanılabilir; tam paket düzeyinde TCP/UDP TUN çekirdeği bu derlemede yüklü değil."
            } else {
                "Android 10+ scoped HTTP/HTTPS Proxy + Protected DNS/DoH/DoT relay available; full packet-level TCP/UDP TUN core is not bundled in this build."
            }
        } else {
            if (language == AppLanguage.TR) {
                EngineErrorCode.CORE_NOT_FOUND.explanationTr
            } else {
                EngineErrorCode.CORE_NOT_FOUND.explanationEn
            }
        }
    }
}

/**
 * Honest native TUN engine adapter.
 * Probes for real native JNI engines (libbox/sing-box, tun2socks, wireguard-go, libovpn, libxray)
 * and device ABIs without fabricating tunnel forwarding when native binaries are absent.
 */
object TunEngineAdapter {
    val VALID_NDK_ABIS = setOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
    private val KNOWN_SUPPORTED_ABIS = VALID_NDK_ABIS

    val isSingBoxNativeLoaded: Boolean by lazy {
        runCatching {
            System.loadLibrary("box")
            true
        }.getOrDefault(false)
    }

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

    val isAnySocksTunCoreLoaded: Boolean
        get() = isSingBoxNativeLoaded || isNativeTun2SocksLoaded

    fun filterValidNdkAbis(rawAbis: List<String>): List<String> =
        rawAbis.map { it.trim() }.filter { it in VALID_NDK_ABIS }.distinct()

    fun detectDeviceAbis(): List<String> = runCatching {
        filterValidNdkAbis(Build.SUPPORTED_ABIS?.toList().orEmpty())
    }.getOrDefault(emptyList())

    fun inspectCoreStatus(
        protocol: ProtocolType,
        supportedAbis: List<String> = detectDeviceAbis(),
        isNativeLoadedOverride: Boolean? = null
    ): CoreEngineStatus {
        val loaded = isNativeLoadedOverride ?: when (protocol) {
            ProtocolType.SOCKS4, ProtocolType.SOCKS5, ProtocolType.HTTP, ProtocolType.HTTPS -> isAnySocksTunCoreLoaded
            ProtocolType.WIREGUARD -> isWireGuardNativeLoaded || isSingBoxNativeLoaded
            ProtocolType.OPENVPN -> isOpenVpnNativeLoaded
            ProtocolType.V2RAY, ProtocolType.SHADOWSOCKS -> isV2RayCoreLoaded || isSingBoxNativeLoaded
            ProtocolType.MTPROTO, ProtocolType.PPTP -> false
        }
        val activeAbi = supportedAbis.firstOrNull { it in KNOWN_SUPPORTED_ABIS }
        val errorCode = when {
            supportedAbis.isNotEmpty() && activeAbi == null -> EngineErrorCode.ABI_NOT_SUPPORTED
            !loaded -> EngineErrorCode.CORE_NOT_FOUND
            else -> null
        }
        val engineName = when (protocol) {
            ProtocolType.SOCKS4, ProtocolType.SOCKS5 -> when {
                isSingBoxNativeLoaded -> "sing-box (libbox)"
                isNativeTun2SocksLoaded -> "tun2socks"
                else -> "none (unbundled)"
            }
            ProtocolType.WIREGUARD -> if (isWireGuardNativeLoaded) "wireguard-go" else if (isSingBoxNativeLoaded) "sing-box (libbox)" else "none (unbundled)"
            ProtocolType.OPENVPN -> if (isOpenVpnNativeLoaded) "ovpnexec" else "none (unbundled)"
            ProtocolType.V2RAY, ProtocolType.SHADOWSOCKS -> if (isSingBoxNativeLoaded) "sing-box (libbox)" else if (isV2RayCoreLoaded) "gojni" else "none (unbundled)"
            ProtocolType.HTTP, ProtocolType.HTTPS -> if (isSingBoxNativeLoaded) "sing-box (libbox)" else "Android Scoped Proxy"
            ProtocolType.MTPROTO, ProtocolType.PPTP -> "unsupported"
        }
        val detail = when (errorCode) {
            EngineErrorCode.ABI_NOT_SUPPORTED -> "No supported ABI among ${supportedAbis.joinToString()}"
            EngineErrorCode.CORE_NOT_FOUND -> "Native core ($engineName) is not bundled in jniLibs for ${activeAbi ?: "device"}"
            else -> "$engineName loaded (${activeAbi ?: "unknown ABI"})"
        }
        return CoreEngineStatus(
            engineName = engineName,
            isLoaded = loaded && errorCode == null,
            supportedAbis = supportedAbis,
            activeAbi = activeAbi,
            errorCode = errorCode,
            detail = detail
        )
    }

    fun resolveEngineErrorCode(
        category: ConnectionErrorCategory?,
        detail: String = "",
        isNativeLoaded: Boolean = false
    ): EngineErrorCode? {
        val d = detail.lowercase()
        return when (category) {
            ConnectionErrorCategory.VPN_PERMISSION_DENIED,
            ConnectionErrorCategory.VPN_PERMISSION_REVOKED -> EngineErrorCode.VPN_PERMISSION_DENIED
            ConnectionErrorCategory.TUN_INTERFACE_FAILURE -> EngineErrorCode.TUN_INTERFACE_FAILED
            ConnectionErrorCategory.UDP_NOT_SUPPORTED -> EngineErrorCode.UDP_UNSUPPORTED
            ConnectionErrorCategory.DNS_RESOLUTION_FAILURE -> EngineErrorCode.DNS_ROUTE_FAILED
            ConnectionErrorCategory.SOCKS_HANDSHAKE_FAILURE -> {
                if (d.contains("version") || d.contains("mismatch") || d.contains("non-socks")) {
                    EngineErrorCode.SOCKS_VERSION_MISMATCH
                } else {
                    EngineErrorCode.SOCKS_HANDSHAKE_FAILED
                }
            }
            ConnectionErrorCategory.UNSUPPORTED_PROTOCOL -> {
                if (!isNativeLoaded) EngineErrorCode.CORE_NOT_FOUND else EngineErrorCode.CORE_INITIALIZATION_FAILED
            }
            // Specific network/proxy/auth/config failures must NEVER be masked as generic "VPN core initialization failed."
            ConnectionErrorCategory.CONNECTION_TIMEOUT,
            ConnectionErrorCategory.CONNECTION_REFUSED,
            ConnectionErrorCategory.HOST_UNREACHABLE,
            ConnectionErrorCategory.PROXY_UNAVAILABLE,
            ConnectionErrorCategory.AUTHENTICATION_FAILURE,
            ConnectionErrorCategory.HTTP_CONNECT_FAILURE,
            ConnectionErrorCategory.TLS_CERTIFICATE_FAILURE,
            ConnectionErrorCategory.INVALID_PROXY_CONFIG,
            ConnectionErrorCategory.REMOTE_SERVER_REJECTION,
            ConnectionErrorCategory.NETWORK_UNAVAILABLE,
            ConnectionErrorCategory.NETWORK_CHANGED_OR_DISCONNECTED,
            ConnectionErrorCategory.SOCKET_PROTECTION_FAILURE,
            ConnectionErrorCategory.VPN_SERVICE_STARTUP_FAILURE,
            ConnectionErrorCategory.IPV4_IPV6_ROUTING_FAILURE,
            ConnectionErrorCategory.MTU_PACKET_SIZE_ISSUE,
            ConnectionErrorCategory.COUNTRY_ACCESS_RESTRICTION -> null
            else -> when {
                d.contains("abi_not_supported") || d.contains("core_unsupported_abi") -> EngineErrorCode.ABI_NOT_SUPPORTED
                d.contains("core_not_found") || d.contains("core_missing") || d.contains("not bundled") || d.contains("not linked") -> EngineErrorCode.CORE_NOT_FOUND
                d.contains("exit ip") -> EngineErrorCode.EXIT_IP_VERIFICATION_FAILED
                d.contains("tunnel") && d.contains("verif") -> EngineErrorCode.TUNNEL_VERIFICATION_FAILED
                d.contains("core_init") || d.contains("engine") -> EngineErrorCode.CORE_INITIALIZATION_FAILED
                else -> null
            }
        }
    }

    fun inspectCapability(protocol: ProtocolType, sdkInt: Int): TunnelEngineCapabilityReport {
        val scopedHttp = VpnEngineCapabilities.supportsSystemTunRelay(protocol, sdkInt)
        val coreStatus = inspectCoreStatus(protocol)
        val protoCaps = ProtocolCapabilities.resolve(
            protocol = protocol,
            engineAvailable = coreStatus.isLoaded,
            isSocks4a = protocol == ProtocolType.SOCKS4,
            verifiedUdpAssociate = false
        )
        return when (protocol) {
            ProtocolType.HTTP, ProtocolType.HTTPS -> TunnelEngineCapabilityReport(
                protocol = protocol,
                engineKind = when {
                    isSingBoxNativeLoaded -> TunnelEngineKind.SINGBOX_OR_XRAY_CORE
                    isNativeTun2SocksLoaded -> TunnelEngineKind.NATIVE_TUN2SOCKS
                    else -> TunnelEngineKind.SCOPED_HTTP_PROXY_PLUS_PROTECTED_DNS
                },
                isNativeEngineInstalled = isAnySocksTunCoreLoaded,
                supportsFullDeviceTcp = isAnySocksTunCoreLoaded,
                supportsFullDeviceUdp = false,
                supportsScopedHttpProxy = scopedHttp,
                supportsProtectedDnsRelay = true,
                coreStatus = coreStatus,
                protocolCapabilities = protoCaps
            )
            ProtocolType.SOCKS5, ProtocolType.SOCKS4 -> TunnelEngineCapabilityReport(
                protocol = protocol,
                engineKind = if (isSingBoxNativeLoaded) TunnelEngineKind.SINGBOX_OR_XRAY_CORE else TunnelEngineKind.NATIVE_TUN2SOCKS,
                isNativeEngineInstalled = isAnySocksTunCoreLoaded,
                supportsFullDeviceTcp = isAnySocksTunCoreLoaded,
                supportsFullDeviceUdp = false, // Promoted to true only after verified UDP ASSOCIATE
                supportsScopedHttpProxy = false,
                supportsProtectedDnsRelay = true,
                coreStatus = coreStatus,
                protocolCapabilities = protoCaps
            )
            ProtocolType.WIREGUARD -> TunnelEngineCapabilityReport(
                protocol = protocol,
                engineKind = if (isSingBoxNativeLoaded) TunnelEngineKind.SINGBOX_OR_XRAY_CORE else TunnelEngineKind.WIREGUARD_NATIVE,
                isNativeEngineInstalled = isWireGuardNativeLoaded || isSingBoxNativeLoaded,
                supportsFullDeviceTcp = isWireGuardNativeLoaded || isSingBoxNativeLoaded,
                supportsFullDeviceUdp = isWireGuardNativeLoaded || isSingBoxNativeLoaded,
                supportsScopedHttpProxy = false,
                supportsProtectedDnsRelay = false,
                coreStatus = coreStatus,
                protocolCapabilities = protoCaps
            )
            ProtocolType.OPENVPN -> TunnelEngineCapabilityReport(
                protocol = protocol,
                engineKind = TunnelEngineKind.OPENVPN_NATIVE,
                isNativeEngineInstalled = isOpenVpnNativeLoaded,
                supportsFullDeviceTcp = isOpenVpnNativeLoaded,
                supportsFullDeviceUdp = isOpenVpnNativeLoaded,
                supportsScopedHttpProxy = false,
                supportsProtectedDnsRelay = false,
                coreStatus = coreStatus,
                protocolCapabilities = protoCaps
            )
            ProtocolType.V2RAY, ProtocolType.SHADOWSOCKS -> TunnelEngineCapabilityReport(
                protocol = protocol,
                engineKind = TunnelEngineKind.SINGBOX_OR_XRAY_CORE,
                isNativeEngineInstalled = isV2RayCoreLoaded || isSingBoxNativeLoaded,
                supportsFullDeviceTcp = isV2RayCoreLoaded || isSingBoxNativeLoaded,
                supportsFullDeviceUdp = isV2RayCoreLoaded || isSingBoxNativeLoaded,
                supportsScopedHttpProxy = false,
                supportsProtectedDnsRelay = false,
                coreStatus = coreStatus,
                protocolCapabilities = protoCaps
            )
            ProtocolType.MTPROTO, ProtocolType.PPTP -> TunnelEngineCapabilityReport(
                protocol = protocol,
                engineKind = TunnelEngineKind.SCOPED_HTTP_PROXY_PLUS_PROTECTED_DNS,
                isNativeEngineInstalled = false,
                supportsFullDeviceTcp = false,
                supportsFullDeviceUdp = false,
                supportsScopedHttpProxy = false,
                supportsProtectedDnsRelay = false,
                coreStatus = coreStatus,
                protocolCapabilities = protoCaps
            )
        }
    }
}
