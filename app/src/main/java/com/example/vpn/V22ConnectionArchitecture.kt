package com.example.vpn

import android.os.Build
import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.ConnectionState
import com.example.data.model.DiagnosticRedactor
import com.example.data.model.ProtocolType
import java.net.URI

/**
 * Unified V22.1/V22.2 connection lifecycle state machine shared across VPN & Proxy adapters.
 */
enum class V22ConnectionStage(val labelTr: String, val isTerminalFailure: Boolean = false) {
    IDLE("Hazır"),
    CONFIGURATION_READY("Yapılandırma Hazır"),
    ENGINE_INITIALIZING("Motor Başlatılıyor"),
    TUN_STARTING("TUN Başlatılıyor"),
    AUTHENTICATING("Kimlik Doğrulanıyor"),
    HANDSHAKING("El Sıkışma Yapılıyor"),
    ROUTE_INSTALLING("Rota Kuruluyor"),
    VERIFYING_CONNECTION("Çıkış IP Doğrulanıyor"),
    CONNECTED("Bağlı"),
    RECONNECTING("Yeniden Bağlanıyor"),
    DISCONNECTING("Bağlantı Kesiliyor"),
    FAILED("Başarısız", isTerminalFailure = true);

    companion object {
        fun fromConnectionState(state: ConnectionState): V22ConnectionStage = when (state) {
            ConnectionState.DISCONNECTED, ConnectionState.SCANNING -> IDLE
            ConnectionState.SERVER_SELECTED -> CONFIGURATION_READY
            ConnectionState.CONNECTING -> TUN_STARTING
            ConnectionState.AUTHENTICATING -> AUTHENTICATING
            ConnectionState.HANDSHAKE_VERIFICATION -> HANDSHAKING
            ConnectionState.CONNECTED -> CONNECTED
            ConnectionState.RECONNECTING -> RECONNECTING
            ConnectionState.DISCONNECTING -> DISCONNECTING
            ConnectionState.CONNECTION_FAILED,
            ConnectionState.CONNECTION_ERROR,
            ConnectionState.REGION_RESTRICTED,
            ConnectionState.PROFILE_BLOCKED -> FAILED
        }
    }
}

/**
 * Distinct, non-overlapping V22.1/V22.2 diagnostic error codes.
 */
enum class V22ErrorCode(
    val titleTr: String,
    val detailTr: String,
    val retryable: Boolean
) {
    CORE_NOT_FOUND(
        "Çekirdek Bulunamadı",
        "Bu protokol için gerekli yerel TUN çekirdeği bu APK derlemesinde paketlenmemiş.",
        retryable = false
    ),
    TUN_ENGINE_START_FAILED(
        "TUN Motoru Başlatılamadı",
        "Android VpnService veya köprü motoru başlatma sırasında hata verdi.",
        retryable = true
    ),
    DNS_RESOLUTION_FAILED(
        "DNS Çözümlemesi Başarısız",
        "Sunucu alan adı çözümlenemedi veya DNS yönlendirmesi kurulamadı.",
        retryable = true
    ),
    PROXY_AUTH_FAILED(
        "Proxy Kimlik Doğrulama Hatası",
        "Kullanıcı adı veya parola proxy sunucusu tarafından reddedildi.",
        retryable = false
    ),
    PROXY_HANDSHAKE_FAILED(
        "Proxy El Sıkışması Başarısız",
        "Uzak uç nokta seçilen protokol el sıkışmasını tamamlamadı.",
        retryable = true
    ),
    ENDPOINT_UNREACHABLE(
        "Sunucuya Ulaşılamıyor",
        "Belirtilen IP/port zaman aşımına uğradı veya bağlantıyı reddetti.",
        retryable = true
    ),
    TLS_CERTIFICATE_INVALID(
        "TLS Sertifikası Geçersiz",
        "STRICT TLS doğrulaması başarısız oldu; güvenli olmayan bağlantı engellendi.",
        retryable = false
    ),
    ROUTE_INSTALL_FAILED(
        "Rota Kurulumu Başarısız",
        "IPv4/IPv6 veya uygulama yönlendirme kuralları uygulanamadı.",
        retryable = true
    ),
    EXIT_IP_VERIFICATION_FAILED(
        "Çıkış IP Doğrulanamadı",
        "Tünel üzerinden gerçek dış IP adresi doğrulanamadı.",
        retryable = true
    );

    companion object {
        fun fromCategory(category: ConnectionErrorCategory?, detail: String = ""): V22ErrorCode {
            val d = detail.lowercase()
            return when (category) {
                ConnectionErrorCategory.DNS_RESOLUTION_FAILURE -> DNS_RESOLUTION_FAILED
                ConnectionErrorCategory.AUTHENTICATION_FAILURE -> PROXY_AUTH_FAILED
                ConnectionErrorCategory.SOCKS_HANDSHAKE_FAILURE,
                ConnectionErrorCategory.HTTP_CONNECT_FAILURE,
                ConnectionErrorCategory.REMOTE_SERVER_REJECTION -> PROXY_HANDSHAKE_FAILED
                ConnectionErrorCategory.TLS_CERTIFICATE_FAILURE -> TLS_CERTIFICATE_INVALID
                ConnectionErrorCategory.IPV4_IPV6_ROUTING_FAILURE -> ROUTE_INSTALL_FAILED
                ConnectionErrorCategory.UNSUPPORTED_PROTOCOL -> CORE_NOT_FOUND
                ConnectionErrorCategory.TUN_INTERFACE_FAILURE,
                ConnectionErrorCategory.VPN_SERVICE_STARTUP_FAILURE,
                ConnectionErrorCategory.SOCKET_PROTECTION_FAILURE -> TUN_ENGINE_START_FAILED
                ConnectionErrorCategory.CONNECTION_TIMEOUT,
                ConnectionErrorCategory.CONNECTION_REFUSED,
                ConnectionErrorCategory.HOST_UNREACHABLE,
                ConnectionErrorCategory.PROXY_UNAVAILABLE,
                ConnectionErrorCategory.NETWORK_CHANGED_OR_DISCONNECTED,
                ConnectionErrorCategory.NETWORK_UNAVAILABLE -> ENDPOINT_UNREACHABLE
                else -> when {
                    d.contains("core_not_found") || d.contains("çekirdek yüklü değil") -> CORE_NOT_FOUND
                    d.contains("tls") || d.contains("cert") -> TLS_CERTIFICATE_INVALID
                    d.contains("auth") || d.contains("password") || d.contains("parola") -> PROXY_AUTH_FAILED
                    d.contains("dns") -> DNS_RESOLUTION_FAILED
                    d.contains("exit ip") -> EXIT_IP_VERIFICATION_FAILED
                    d.contains("route") -> ROUTE_INSTALL_FAILED
                    else -> TUN_ENGINE_START_FAILED
                }
            }
        }
    }
}

enum class V22TransportScope(val labelTr: String) {
    FULL_DEVICE_TUN("Tam Cihaz TCP/UDP TUN"),
    SCOPED_HTTP_TCP_BRIDGE("Kapsamlı HTTP/HTTPS TCP Köprüsü + DoH/DoT (UDP YOK)"),
    UNBUNDLED_NATIVE_REQUIRED("Yerel Çekirdek Gerektirir (CORE_NOT_FOUND)")
}

data class V22AdapterDescriptor(
    val id: String,
    val displayName: String,
    val protocolScheme: String,
    val transportScope: V22TransportScope,
    val isAvailableInBuild: Boolean,
    val supportsTcp: Boolean,
    val supportsUdp: Boolean,
    val requiresNativeCoreName: String? = null,
    val detailTr: String
)

/**
 * Modular adapter registry describing genuine runtime capabilities without fabricating engines.
 */
object V22AdapterRegistry {
    fun listAdapters(
        sdkInt: Int = Build.VERSION.SDK_INT,
        wireGuardReadyOverride: Boolean? = null
    ): List<V22AdapterDescriptor> {
        val api29 = sdkInt >= Build.VERSION_CODES.Q
        val wgReady = wireGuardReadyOverride ?: NativeCoreManager.isWireGuardCoreReady()
        val singBoxReady = TunEngineAdapter.isSingBoxNativeLoaded
        val openVpnReady = TunEngineAdapter.isOpenVpnNativeLoaded

        return listOf(
            V22AdapterDescriptor(
                id = "adapter_wireguard",
                displayName = "WireGuard (GoBackend)",
                protocolScheme = "wireguard",
                transportScope = if (wgReady) V22TransportScope.FULL_DEVICE_TUN else V22TransportScope.UNBUNDLED_NATIVE_REQUIRED,
                isAvailableInBuild = wgReady,
                supportsTcp = wgReady,
                supportsUdp = wgReady,
                requiresNativeCoreName = if (wgReady) null else "libwg-go.so",
                detailTr = if (wgReady) {
                    "Resmi com.wireguard.android:tunnel çekirdeği paketli; geçerli .conf profili gerektirir."
                } else {
                    "WireGuard yerel kütüphanesi bu ortamda yüklenemedi."
                }
            ),
            V22AdapterDescriptor(
                id = "adapter_socks_bridge",
                displayName = "SOCKS4 / SOCKS4a / SOCKS5 Yerel Köprü",
                protocolScheme = "socks5",
                transportScope = when {
                    singBoxReady -> V22TransportScope.FULL_DEVICE_TUN
                    api29 -> V22TransportScope.SCOPED_HTTP_TCP_BRIDGE
                    else -> V22TransportScope.UNBUNDLED_NATIVE_REQUIRED
                },
                isAvailableInBuild = singBoxReady || api29,
                supportsTcp = singBoxReady || api29,
                supportsUdp = singBoxReady,
                requiresNativeCoreName = if (singBoxReady) null else "libbox.aar / libtun2socks.so (yalnızca ham UDP/TUN için)",
                detailTr = when {
                    singBoxReady -> "sing-box yerel TUN ile tam TCP/UDP desteği aktif."
                    api29 -> "127.0.0.1 korumalı HTTP-CONNECT -> SOCKS4/4a/5 (+RFC 1929 auth) köprüsü aktif. HTTP/HTTPS TCP trafiği gerçek SOCKS sunucusundan akar; ham UDP paketleri için libbox/tun2socks gerekir."
                    else -> "Android 10 (API 29+) veya yerel tun2socks gerektirir."
                }
            ),
            V22AdapterDescriptor(
                id = "adapter_http_https",
                displayName = "HTTP / HTTPS CONNECT",
                protocolScheme = "https",
                transportScope = when {
                    singBoxReady -> V22TransportScope.FULL_DEVICE_TUN
                    api29 -> V22TransportScope.SCOPED_HTTP_TCP_BRIDGE
                    else -> V22TransportScope.UNBUNDLED_NATIVE_REQUIRED
                },
                isAvailableInBuild = singBoxReady || api29,
                supportsTcp = singBoxReady || api29,
                supportsUdp = singBoxReady,
                detailTr = if (api29) {
                    "Android VpnService.setHttpProxy + korumalı DoH/DoT DNS rölesi aktif."
                } else {
                    "Android 10 (API 29+) gerektirir."
                }
            ),
            V22AdapterDescriptor(
                id = "adapter_openvpn",
                displayName = "OpenVPN 3 (.ovpn)",
                protocolScheme = "openvpn",
                transportScope = if (openVpnReady) V22TransportScope.FULL_DEVICE_TUN else V22TransportScope.UNBUNDLED_NATIVE_REQUIRED,
                isAvailableInBuild = openVpnReady,
                supportsTcp = openVpnReady,
                supportsUdp = openVpnReady,
                requiresNativeCoreName = if (openVpnReady) null else "libovpnexec.so",
                detailTr = if (openVpnReady) "OpenVPN 3 NDK çekirdeği aktif." else "CORE_NOT_FOUND — OpenVPN 3 NDK AAR Maven Central'da bulunmadığından paketlenmedi."
            ),
            V22AdapterDescriptor(
                id = "adapter_singbox_modern",
                displayName = "Shadowsocks / VLESS / VMess / Trojan / Hysteria2 / TUIC",
                protocolScheme = "vless",
                transportScope = if (singBoxReady) V22TransportScope.FULL_DEVICE_TUN else V22TransportScope.UNBUNDLED_NATIVE_REQUIRED,
                isAvailableInBuild = singBoxReady,
                supportsTcp = singBoxReady,
                supportsUdp = singBoxReady,
                requiresNativeCoreName = if (singBoxReady) null else "libbox.aar (sing-box)",
                detailTr = if (singBoxReady) "sing-box yerel çekirdeği aktif." else "CORE_NOT_FOUND — Yapılandırma URI içe aktarma desteklenir ancak çalıştırmak için resmi libbox.aar gerekir."
            )
        )
    }

    fun resolveForProtocol(
        protocol: ProtocolType,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): V22AdapterDescriptor {
        val list = listAdapters(sdkInt)
        return when (protocol) {
            ProtocolType.WIREGUARD -> list.first { it.id == "adapter_wireguard" }
            ProtocolType.SOCKS4, ProtocolType.SOCKS5 -> list.first { it.id == "adapter_socks_bridge" }
            ProtocolType.HTTP, ProtocolType.HTTPS -> list.first { it.id == "adapter_http_https" }
            ProtocolType.OPENVPN -> list.first { it.id == "adapter_openvpn" }
            ProtocolType.SHADOWSOCKS, ProtocolType.V2RAY -> list.first { it.id == "adapter_singbox_modern" }
            ProtocolType.MTPROTO, ProtocolType.PPTP -> V22AdapterDescriptor(
                id = "adapter_unsupported",
                displayName = protocol.displayName,
                protocolScheme = protocol.name.lowercase(),
                transportScope = V22TransportScope.UNBUNDLED_NATIVE_REQUIRED,
                isAvailableInBuild = false,
                supportsTcp = false,
                supportsUdp = false,
                detailTr = "Bu protokol Android cihaz geneli VPN tünelinde desteklenmez."
            )
        }
    }
}

/**
 * Result of safely parsing any proxy/VPN URI or config file WITHOUT logging secrets.
 */
data class ParsedConfigSummary(
    val scheme: String,
    val protocolLabel: String,
    val host: String,
    val port: Int,
    val hasAuth: Boolean,
    val isSupportedByLocalBridge: Boolean,
    val requiresUnbundledCore: String? = null,
    val sanitizedSummary: String
)

object ProxyUriParserV22 {
    private val supportedSchemes = setOf(
        "socks4", "socks4a", "socks5", "http", "https",
        "ss", "vless", "vmess", "trojan", "hysteria2", "hy2", "tuic"
    )

    fun parseUri(raw: String): Result<ParsedConfigSummary> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Boş URI girişi."))
        }
        val schemeEnd = trimmed.indexOf("://")
        if (schemeEnd <= 0) {
            return Result.failure(IllegalArgumentException("Geçersiz URI şeması."))
        }
        val scheme = trimmed.substring(0, schemeEnd).lowercase()
        if (scheme !in supportedSchemes) {
            return Result.failure(IllegalArgumentException("Desteklenmeyen şema: $scheme"))
        }

        // VMess uses base64 JSON payload — validate safely without exposing credentials
        if (scheme == "vmess") {
            val payload = trimmed.substring(schemeEnd + 3)
            if (payload.length < 8) {
                return Result.failure(IllegalArgumentException("VMess URI içeriği eksik."))
            }
            return Result.success(
                ParsedConfigSummary(
                    scheme = "vmess",
                    protocolLabel = "VMess",
                    host = "imported-vmess",
                    port = 443,
                    hasAuth = true,
                    isSupportedByLocalBridge = false,
                    requiresUnbundledCore = "libbox.aar (sing-box)",
                    sanitizedSummary = "VMess URI algılandı (gizli alanlar maskelendi; çalıştırma için libbox gerekir)"
                )
            )
        }

        val parsed = runCatching { URI(trimmed) }.getOrNull()
            ?: return Result.failure(IllegalArgumentException("URI ayrıştırılamadı."))
        val host = parsed.host?.trim().orEmpty()
        val port = parsed.port
        if (host.isBlank() || port !in 1..65535) {
            return Result.failure(IllegalArgumentException("Geçerli sunucu adresi ve port (1–65535) gerekli."))
        }
        val hasAuth = !parsed.rawUserInfo.isNullOrBlank()
        val isLocalBridgeOk = scheme in setOf("socks4", "socks4a", "socks5", "http", "https")
        val label = when (scheme) {
            "socks4" -> "SOCKS4"
            "socks4a" -> "SOCKS4a"
            "socks5" -> "SOCKS5"
            "http" -> "HTTP"
            "https" -> "HTTPS CONNECT"
            "ss" -> "Shadowsocks"
            "vless" -> "VLESS"
            "trojan" -> "Trojan"
            "hysteria2", "hy2" -> "Hysteria2"
            "tuic" -> "TUIC"
            else -> scheme.uppercase()
        }
        val redacted = DiagnosticRedactor.redact("$label • $host:$port" + if (hasAuth) " [auth=***]" else "")
        return Result.success(
            ParsedConfigSummary(
                scheme = scheme,
                protocolLabel = label,
                host = host,
                port = port,
                hasAuth = hasAuth,
                isSupportedByLocalBridge = isLocalBridgeOk,
                requiresUnbundledCore = if (isLocalBridgeOk) null else "libbox.aar (sing-box)",
                sanitizedSummary = redacted
            )
        )
    }

    fun isWireGuardConf(raw: String): Boolean {
        val lower = raw.lowercase()
        return lower.contains("[interface]") && lower.contains("[peer]") && lower.contains("privatekey")
    }

    fun isOpenVpnProfile(raw: String): Boolean {
        val lower = raw.lowercase()
        return lower.contains("remote ") && (lower.contains("<ca>") || lower.contains("proto ") || lower.contains("client"))
    }
}
