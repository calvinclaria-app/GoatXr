package com.example.data.model

import com.example.i18n.AppLanguage
import com.example.i18n.GoatStringsRegistry
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertPathValidatorException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException

class SocketProtectionException(
    message: String = "VpnService.protect() returned false for VPN upstream socket",
    val protectContext: ProtectFailureContext? = null
) : IllegalStateException(message)

data class ProtectFailureContext(
    val stage: String,
    val apiLevel: Int,
    val serviceLifecycleState: String,
    val preparePending: Boolean,
    val tunEstablished: Boolean,
    val fdAllocated: Boolean,
    val socketConnectedBeforeProtect: Boolean,
    val socketClosed: Boolean
) {
    fun toRedactedSummary(): String {
        return "stage=$stage, api=$apiLevel, lifecycle=$serviceLifecycleState, " +
            "preparePending=$preparePending, tunEstablished=$tunEstablished, " +
            "fdAllocated=$fdAllocated, connectedBeforeProtect=$socketConnectedBeforeProtect, closed=$socketClosed"
    }
}

enum class DiagnosticRecoveryAction {
    RETRY_CONNECTION,
    OPEN_LOCATIONS,
    OPEN_PROXY_SETTINGS,
    OPEN_DNS_SETTINGS,
    OPEN_PROTOCOLS,
    OPEN_CONNECTION_LAB,
    REQUEST_VPN_PERMISSION,
    CHECK_NETWORK,
    NONE
}

/**
 * Comprehensive structured connection diagnostic categories for GoatXr V8.1.
 * Covers VPN, TUN, Socket Protection, DNS, TLS, Routing, MTU, and Proxy error layers.
 */
enum class ConnectionErrorCategory(
    val defaultRecoveryAction: DiagnosticRecoveryAction,
    val retryable: Boolean,
    val v8DiagnosticCode: String
) {
    COUNTRY_ACCESS_RESTRICTION(DiagnosticRecoveryAction.OPEN_LOCATIONS, retryable = false, v8DiagnosticCode = "COUNTRY_ACCESS_RESTRICTION"),
    PROXY_UNAVAILABLE(DiagnosticRecoveryAction.OPEN_LOCATIONS, retryable = true, v8DiagnosticCode = "UPSTREAM_UNREACHABLE"),
    CONNECTION_TIMEOUT(DiagnosticRecoveryAction.RETRY_CONNECTION, retryable = true, v8DiagnosticCode = "UPSTREAM_UNREACHABLE"),
    CONNECTION_REFUSED(DiagnosticRecoveryAction.OPEN_LOCATIONS, retryable = true, v8DiagnosticCode = "UPSTREAM_UNREACHABLE"),
    HOST_UNREACHABLE(DiagnosticRecoveryAction.CHECK_NETWORK, retryable = true, v8DiagnosticCode = "UPSTREAM_UNREACHABLE"),
    AUTHENTICATION_FAILURE(DiagnosticRecoveryAction.OPEN_PROXY_SETTINGS, retryable = false, v8DiagnosticCode = "PROXY_AUTH_FAILED"),
    SOCKS_HANDSHAKE_FAILURE(DiagnosticRecoveryAction.OPEN_PROXY_SETTINGS, retryable = true, v8DiagnosticCode = "PROXY_HANDSHAKE_FAILED"),
    HTTP_CONNECT_FAILURE(DiagnosticRecoveryAction.OPEN_PROXY_SETTINGS, retryable = true, v8DiagnosticCode = "PROXY_HANDSHAKE_FAILED"),
    UNSUPPORTED_PROTOCOL(DiagnosticRecoveryAction.OPEN_PROTOCOLS, retryable = false, v8DiagnosticCode = "TUN_ENGINE_START_FAILED"),
    UDP_NOT_SUPPORTED(DiagnosticRecoveryAction.OPEN_PROTOCOLS, retryable = false, v8DiagnosticCode = "TUN_FORWARDING_FAILED"),
    INVALID_PROXY_CONFIG(DiagnosticRecoveryAction.OPEN_PROXY_SETTINGS, retryable = false, v8DiagnosticCode = "INVALID_PROXY_CONFIG"),
    DNS_RESOLUTION_FAILURE(DiagnosticRecoveryAction.OPEN_DNS_SETTINGS, retryable = true, v8DiagnosticCode = "DNS_FORWARDING_FAILED"),
    TLS_CERTIFICATE_FAILURE(DiagnosticRecoveryAction.OPEN_PROXY_SETTINGS, retryable = false, v8DiagnosticCode = "PROXY_HANDSHAKE_FAILED"),
    VPN_PERMISSION_DENIED(DiagnosticRecoveryAction.REQUEST_VPN_PERMISSION, retryable = true, v8DiagnosticCode = "VPN_PERMISSION_REQUIRED"),
    VPN_PERMISSION_REVOKED(DiagnosticRecoveryAction.REQUEST_VPN_PERMISSION, retryable = true, v8DiagnosticCode = "VPN_CONFLICT_OR_REVOKED"),
    VPN_SERVICE_STARTUP_FAILURE(DiagnosticRecoveryAction.OPEN_CONNECTION_LAB, retryable = true, v8DiagnosticCode = "VPN_SERVICE_NOT_READY"),
    TUN_INTERFACE_FAILURE(DiagnosticRecoveryAction.OPEN_CONNECTION_LAB, retryable = true, v8DiagnosticCode = "TUN_ENGINE_START_FAILED"),
    SOCKET_PROTECTION_FAILURE(DiagnosticRecoveryAction.OPEN_CONNECTION_LAB, retryable = true, v8DiagnosticCode = "SOCKET_PROTECT_FAILED"),
    IPV4_IPV6_ROUTING_FAILURE(DiagnosticRecoveryAction.OPEN_CONNECTION_LAB, retryable = true, v8DiagnosticCode = "IPV4_IPV6_ROUTE_FAILED"),
    MTU_PACKET_SIZE_ISSUE(DiagnosticRecoveryAction.OPEN_CONNECTION_LAB, retryable = true, v8DiagnosticCode = "TUN_FORWARDING_FAILED"),
    NETWORK_CHANGED_OR_DISCONNECTED(DiagnosticRecoveryAction.RETRY_CONNECTION, retryable = true, v8DiagnosticCode = "NETWORK_LOST"),
    NETWORK_UNAVAILABLE(DiagnosticRecoveryAction.CHECK_NETWORK, retryable = true, v8DiagnosticCode = "NETWORK_LOST"),
    REMOTE_SERVER_REJECTION(DiagnosticRecoveryAction.OPEN_LOCATIONS, retryable = true, v8DiagnosticCode = "PROXY_HANDSHAKE_FAILED"),
    UNKNOWN(DiagnosticRecoveryAction.RETRY_CONNECTION, retryable = true, v8DiagnosticCode = "UNKNOWN_VPN_ERROR");

    fun localizedTitle(language: AppLanguage): String {
        val (tr, en) = when (this) {
            COUNTRY_ACCESS_RESTRICTION -> "Ülke Erişim Kısıtlaması" to "Country access restriction"
            PROXY_UNAVAILABLE -> "Uzak Sunucu Kullanılamıyor" to "Remote server unavailable"
            CONNECTION_TIMEOUT -> "Soket Zaman Aşımı" to "Socket timeout"
            CONNECTION_REFUSED -> "Bağlantı Reddedildi" to "Connection refused"
            HOST_UNREACHABLE -> "Ana Bilgisayara Ulaşılamıyor" to "Host unreachable"
            AUTHENTICATION_FAILURE -> "Geçersiz Proxy Kimlik Doğrulaması" to "Invalid proxy authentication"
            SOCKS_HANDSHAKE_FAILURE -> "SOCKS4/SOCKS5 El Sıkışma Hatası" to "SOCKS4/SOCKS5 handshake failure"
            HTTP_CONNECT_FAILURE -> "HTTP CONNECT Hatası" to "HTTP CONNECT failure"
            UNSUPPORTED_PROTOCOL -> "Desteklenmeyen Protokol veya Aktarım" to "Unsupported protocol or transport"
            UDP_NOT_SUPPORTED -> "Seçili Proxy UDP Desteklemiyor" to "UDP not supported by proxy"
            INVALID_PROXY_CONFIG -> "Geçersiz Proxy / DNS Yapılandırması" to "Invalid proxy or DNS configuration"
            DNS_RESOLUTION_FAILURE -> "DNS Çözümleme Hatası" to "DNS resolution failure"
            TLS_CERTIFICATE_FAILURE -> "TLS Sertifika Hatası" to "TLS certificate error"
            VPN_PERMISSION_DENIED -> "VPN İzni Verilmedi" to "VPN permission not granted"
            VPN_PERMISSION_REVOKED -> "VPN İzni İptal Edildi" to "VPN permission revoked"
            VPN_SERVICE_STARTUP_FAILURE -> "VPN Servisi Başlatma Hatası" to "VPN service startup failure"
            TUN_INTERFACE_FAILURE -> "TUN Arayüzü Oluşturma Hatası" to "TUN interface creation failure"
            SOCKET_PROTECTION_FAILURE -> "Soket Koruma Hatası" to "Socket protection failure"
            IPV4_IPV6_ROUTING_FAILURE -> "IPv4/IPv6 Yönlendirme Sorunu" to "IPv4/IPv6 routing problem"
            MTU_PACKET_SIZE_ISSUE -> "MTU veya Paket Boyutu Sorunu" to "MTU or packet-size issue"
            NETWORK_CHANGED_OR_DISCONNECTED -> "Ağ Değişti veya Kesildi" to "Network changed or disconnected"
            NETWORK_UNAVAILABLE -> "Ağ Kullanılamıyor" to "Network unavailable"
            REMOTE_SERVER_REJECTION -> "Uzak Sunucu Reddi" to "Remote server rejection"
            UNKNOWN -> "Bilinmeyen Bağlantı Hatası" to "Unknown connection failure"
        }
        return when (language) {
            AppLanguage.TR -> tr
            AppLanguage.EN -> en
            else -> GoatStringsRegistry.fallbackText(null, en, tr)
        }
    }

    fun localizedLayer(language: AppLanguage): String {
        val (tr, en) = when (this) {
            COUNTRY_ACCESS_RESTRICTION -> "Politika / Coğrafi Erişim" to "Policy / Geo Access"
            VPN_PERMISSION_DENIED, VPN_PERMISSION_REVOKED -> "Android VPN İzni" to "Android VPN Permission"
            VPN_SERVICE_STARTUP_FAILURE -> "Android Ön Plan Servisi" to "Android Foreground Service"
            TUN_INTERFACE_FAILURE, MTU_PACKET_SIZE_ISSUE -> "TUN Sanal Arayüzü" to "TUN Virtual Interface"
            SOCKET_PROTECTION_FAILURE -> "VpnService.protect() Döngü Koruması" to "VpnService.protect() Loop Guard"
            IPV4_IPV6_ROUTING_FAILURE -> "IPv4 / IPv6 Yönlendirme" to "IPv4 / IPv6 Routing"
            DNS_RESOLUTION_FAILURE -> "DNS Çözümleme (UDP/53 • DoT • DoH)" to "DNS Resolution (UDP/53 • DoT • DoH)"
            TLS_CERTIFICATE_FAILURE -> "TLS / Sertifika Doğrulama" to "TLS / Certificate Verification"
            AUTHENTICATION_FAILURE, SOCKS_HANDSHAKE_FAILURE, HTTP_CONNECT_FAILURE,
            UNSUPPORTED_PROTOCOL, UDP_NOT_SUPPORTED, REMOTE_SERVER_REJECTION -> "Proxy / Tünel Protokolü" to "Proxy / Tunnel Protocol"
            CONNECTION_TIMEOUT, CONNECTION_REFUSED, HOST_UNREACHABLE, PROXY_UNAVAILABLE -> "TCP / Soket Aktarımı" to "TCP / Socket Transport"
            NETWORK_CHANGED_OR_DISCONNECTED, NETWORK_UNAVAILABLE -> "Fiziksel Ağ (Wi-Fi / Mobil)" to "Physical Network (Wi-Fi / Mobile)"
            INVALID_PROXY_CONFIG -> "Profil Yapılandırması" to "Profile Configuration"
            UNKNOWN -> "Genel Bağlantı Katmanı" to "General Connection Layer"
        }
        return when (language) {
            AppLanguage.TR -> tr
            AppLanguage.EN -> en
            else -> GoatStringsRegistry.fallbackText(null, en, tr)
        }
    }

    fun localizedExplanation(language: AppLanguage, detail: String = "", isExitRestriction: Boolean = false): String {
        val (tr, en) = when (this) {
            COUNTRY_ACCESS_RESTRICTION -> if (isExitRestriction) {
                com.example.data.remote.GoatXrPolicyConstants.BLOCKED_EXIT_PROFILE_MESSAGE_TR to
                    "This server's exit country is unavailable due to the current connection policy."
            } else {
                com.example.data.remote.GoatXrPolicyConstants.RESTRICTED_REGION_BANNER_TR to
                    "Your current region is restricted by IP access policy. Connection services are unavailable in this region."
            }
            PROXY_UNAVAILABLE ->
                "Uzak proxy sunucusuna şu anda ulaşılamıyor. Başka bir sunucu seçin veya sağlayıcı listesini yenileyin." to
                    "The remote proxy server is currently unavailable. Choose another server or refresh providers."
            CONNECTION_TIMEOUT ->
                "Soket bağlantısı veya okuma işlemi zaman aşımına uğradı. Bu bir ülke engeli değildir; Bağlantı Laboratuvarı'ndan zaman aşımını artırabilir veya başka uç nokta deneyebilirsiniz." to
                    "Socket connect or read timed out. This is a network timeout, not a country block; increase timeouts in Connection Lab or try another endpoint."
            CONNECTION_REFUSED ->
                "Hedef sunucu TCP bağlantısını aktif olarak reddetti (port kapalı veya servis çalışmıyor)." to
                    "The target server actively refused the TCP connection (port closed or service offline)."
            HOST_UNREACHABLE ->
                "Uzak ana bilgisayara ağ rotası bulunamadı. Yerel ağı, ISP erişimini veya sunucu IP adresini kontrol edin." to
                    "No network route to host. Check your Wi-Fi/mobile connectivity or server IP address."
            AUTHENTICATION_FAILURE ->
                "Proxy kullanıcı adı, parola veya kimlik doğrulama yöntemi reddedildi (HTTP 407 / SOCKS5 RFC 1929)." to
                    "Proxy username, password, or authentication method was rejected (HTTP 407 / SOCKS5 RFC 1929)."
            SOCKS_HANDSHAKE_FAILURE ->
                "SOCKS4/SOCKS5 el sıkışması veya CONNECT yanıtı başarısız oldu." to
                    "SOCKS4/SOCKS5 handshake or CONNECT reply failed."
            HTTP_CONNECT_FAILURE ->
                "HTTP/HTTPS CONNECT tünel isteği 200 OK dışında bir durum kodu ile başarısız oldu." to
                    "HTTP/HTTPS CONNECT tunnel request failed with a non-200 response."
            UNSUPPORTED_PROTOCOL ->
                "Yapılandırma kaydedildi — çekirdek yüklü değil. Tam cihaz TCP/UDP TUN motoru (WireGuard/OpenVPN/V2Ray/tun2socks) bu derlemede bağlı değil." to
                    "Configuration saved — engine not installed. Full-device TCP/UDP TUN engine (WireGuard/OpenVPN/V2Ray/tun2socks) is not linked in this build."
            UDP_NOT_SUPPORTED ->
                "Seçili proxy protokolü yalnızca TCP/HTTP destekliyor; genel UDP aktarımı bu modda kullanılamaz." to
                    "The selected proxy protocol supports TCP/HTTP only; general UDP forwarding is unsupported in this mode."
            INVALID_PROXY_CONFIG ->
                "Sunucu adresi, port (1-65535) veya özel DNS IP adresi geçersiz." to
                    "Host address, port (1-65535), or custom DNS IP literal is invalid."
            DNS_RESOLUTION_FAILURE ->
                "Alan adı çözümlenemedi. Bağlantı Laboratuvarı'ndan DoH/DoT veya yedek DNS zincirini etkinleştirmeyi deneyin." to
                    "Hostname resolution failed across DNS resolvers. Try enabling DoH/DoT or the DNS fallback chain in Connection Lab."
            TLS_CERTIFICATE_FAILURE ->
                "TLS el sıkışması veya sertifika ana bilgisayar adı doğrulaması başarısız oldu. Güvenlik gereği TLS doğrulaması devre dışı bırakılmaz." to
                    "TLS handshake or certificate hostname verification failed. TLS validation is strictly enforced for security."
            VPN_PERMISSION_DENIED ->
                "Android VPN izni verilmedi. Tüneli başlatmak için sistem VPN onayını vermeniz gerekir." to
                    "Android VPN permission was not granted. Approve the system VPN dialog to start the tunnel."
            VPN_PERMISSION_REVOKED ->
                "Android VPN izni sistem veya başka bir VPN uygulaması tarafından iptal edildi." to
                    "Android VPN permission was revoked by the system or another VPN app."
            VPN_SERVICE_STARTUP_FAILURE ->
                "Android VPN ön plan servisi başlatılamadı. Bildirim iznini ve pil optimizasyonunu kontrol edin." to
                    "Android VPN foreground service failed to start. Check notification permission and battery restrictions."
            TUN_INTERFACE_FAILURE ->
                "VpnService.Builder.establish() TUN sanal arayüzünü oluşturamadı." to
                    "VpnService.Builder.establish() failed to create the virtual TUN interface."
            SOCKET_PROTECTION_FAILURE ->
                "VpnService.protect() VPN çıkış soketini koruyamadı; yönlendirme döngüsünü önlemek için bağlantı güvenlik gereği durduruldu (korumasız soketle yeniden denenmez)." to
                    "VpnService.protect() failed on the VPN upstream socket; connection aborted safely to prevent routing loops (never retries unprotected)."
            IPV4_IPV6_ROUTING_FAILURE ->
                "Seçili IPv4/IPv6 yönlendirme tercihiyle uyumlu geçerli adres/rota oluşturulamadı." to
                    "Could not configure valid routes matching the selected IPv4/IPv6 routing preference."
            MTU_PACKET_SIZE_ISSUE ->
                "Seçilen MTU boyutu geçersiz veya tünel paket parçalanmasına neden oldu (desteklenen önayarlar: 1280-1500)." to
                    "Selected MTU size is invalid or caused packet fragmentation (supported presets: 1280-1500)."
            NETWORK_CHANGED_OR_DISCONNECTED ->
                "Aktif Wi-Fi/mobil ağ değişti veya koptu; otomatik yeniden bağlanma kapalı veya başarısız oldu." to
                    "Active Wi-Fi/mobile network changed or disconnected; auto-reconnect is disabled or failed."
            NETWORK_UNAVAILABLE ->
                "Etkin internet veya fiziksel ağ bağlantısı algılanamadı." to
                    "No active internet or physical network connectivity detected."
            REMOTE_SERVER_REJECTION ->
                "Uzak sunucu iletme isteğini reddetti." to
                    "The remote server rejected the forwarding request."
            UNKNOWN ->
                "Beklenmeyen bir bağlantı hatası oluştu." to
                    "An unexpected connection error occurred."
        }
        val base = when (language) {
            AppLanguage.TR -> tr
            AppLanguage.EN -> en
            else -> GoatStringsRegistry.fallbackText(null, en, tr)
        }
        val safeDetail = DiagnosticRedactor.redact(detail)
        return if (safeDetail.isBlank()) base else "$base ($safeDetail)"
    }

    fun localizedRecommendedAction(language: AppLanguage): String {
        val (tr, en) = when (this) {
            COUNTRY_ACCESS_RESTRICTION -> "İzin verilen başka bir ülke veya sunucu seçin." to "Select a different allowed country or server."
            PROXY_UNAVAILABLE -> "Sağlayıcıları yenileyin veya başka bir çevrimiçi proxy seçin." to "Refresh providers or choose another online proxy."
            CONNECTION_TIMEOUT -> "Bağlantı Laboratuvarı'nda zaman aşımını artırın veya daha hızlı bir düğüm deneyin." to "Increase connect/read timeouts in Connection Lab or test another node."
            CONNECTION_REFUSED -> "Sunucu portunun açık ve dinlemede olduğunu doğrulayın veya başka sunucu seçin." to "Verify the server port is listening or pick another server."
            HOST_UNREACHABLE -> "Wi-Fi/mobil ağı ve sunucu IP/alan adını kontrol edin." to "Check Wi-Fi/mobile connectivity and server host/IP."
            AUTHENTICATION_FAILURE -> "Proxy kullanıcı adı ve parolasını güncelleyin." to "Update the proxy username and password."
            SOCKS_HANDSHAKE_FAILURE -> "Sunucunun SOCKS4/SOCKS5 desteklediğini ve portun doğru olduğunu doğrulayın." to "Verify the endpoint supports SOCKS4/SOCKS5 on that port."
            HTTP_CONNECT_FAILURE -> "Proxy'nin HTTPS/CONNECT tünellemeyi kabul ettiğini doğrulayın." to "Confirm the proxy permits HTTP/HTTPS CONNECT tunneling."
            UNSUPPORTED_PROTOCOL -> "Android 10+ üzerinde HTTP/HTTPS proxy + Korumalı DNS (DoH/DoT) kullanın." to "Use HTTP/HTTPS proxy + Protected DNS (DoH/DoT) on Android 10+."
            UDP_NOT_SUPPORTED -> "UDP gerektirmeyen TCP/HTTPS profili veya DNS modu seçin." to "Choose a TCP/HTTPS profile or DoH/DoT DNS mode."
            INVALID_PROXY_CONFIG -> "Profildeki sunucu adı, port (1-65535) ve DNS IP alanlarını düzeltin." to "Fix host, port (1-65535), and DNS IP fields in the profile."
            DNS_RESOLUTION_FAILURE -> "DNS ayarlarından DoH (Cloudflare/Google/Quad9) ve yedek DNS zincirini açın." to "Enable DoH (Cloudflare/Google/Quad9) and fallback DNS chain in DNS settings."
            TLS_CERTIFICATE_FAILURE -> "Geçerli güvenilir CA sertifikalı bir sunucu kullanın; sertifika doğrulaması kapatılamaz." to "Use a server with a valid trusted CA certificate; validation stays enforced."
            VPN_PERMISSION_DENIED -> "Bağlan'a dokunup Android VPN izin penceresini onaylayın." to "Tap Connect and approve the Android VPN permission prompt."
            VPN_PERMISSION_REVOKED -> "Diğer VPN uygulamalarını kapatıp GoatXr VPN iznini yeniden verin." to "Close competing VPN apps and re-grant GoatXr VPN permission."
            VPN_SERVICE_STARTUP_FAILURE -> "Uygulama bildirim iznini verin ve pil kısıtlamasını kaldırın." to "Grant notification permission and disable aggressive battery restriction."
            TUN_INTERFACE_FAILURE -> "MTU'yu 1360/1280 yapıp IPv4-only ile Bağlantı Laboratuvarı'ndan yeniden deneyin." to "Set MTU to 1360/1280 or IPv4-only in Connection Lab and retry."
            SOCKET_PROTECTION_FAILURE -> "Aktif başka bir VPN/güvenlik duvarını kapatın ve Bağlantı Laboratuvarı'ndan izinleri yeniden kontrol edin." to "Disable any other active VPN/firewall and recheck permissions in Connection Lab."
            IPV4_IPV6_ROUTING_FAILURE -> "Bağlantı Laboratuvarı'nda IPv4/IPv6 tercihini 'Otomatik' veya 'Yalnızca IPv4' yapın." to "Switch IPv4/IPv6 preference to Auto or IPv4-Only in Connection Lab."
            MTU_PACKET_SIZE_ISSUE -> "MTU önayarını 1280 veya 1360 olarak ayarlayıp yeniden test edin." to "Lower MTU preset to 1280 or 1360 and retest."
            NETWORK_CHANGED_OR_DISCONNECTED -> "Ağ kararlı olduğunda Bağlan'a basın veya Otomatik Yeniden Bağlan'ı açın." to "Reconnect once network stabilizes or enable Auto-Reconnect."
            NETWORK_UNAVAILABLE -> "Wi-Fi veya mobil veriyi açıp ağ durumunu yenileyin." to "Enable Wi-Fi or mobile data and refresh network status."
            REMOTE_SERVER_REJECTION -> "Hedef kısıtlaması olmayan başka bir sunucu seçin." to "Choose another server without CONNECT target restrictions."
            UNKNOWN -> "Bağlantı Laboratuvarı'ndan test çalıştırıp maskelenmiş tanı raporunu inceleyin." to "Run Connection Lab tests and inspect the redacted diagnostic report."
        }
        return when (language) {
            AppLanguage.TR -> tr
            AppLanguage.EN -> en
            else -> GoatStringsRegistry.fallbackText(null, en, tr)
        }
    }

    fun localizedRecoveryLabel(language: AppLanguage): String {
        val (tr, en) = when (defaultRecoveryAction) {
            DiagnosticRecoveryAction.RETRY_CONNECTION -> "Tekrar Dene" to "Retry Connection"
            DiagnosticRecoveryAction.OPEN_LOCATIONS -> "Sunucu Değiştir" to "Change Server"
            DiagnosticRecoveryAction.OPEN_PROXY_SETTINGS -> "Proxy Ayarlarını Aç" to "Open Proxy Settings"
            DiagnosticRecoveryAction.OPEN_DNS_SETTINGS -> "DNS Ayarlarını Aç" to "Open DNS Settings"
            DiagnosticRecoveryAction.OPEN_PROTOCOLS -> "Protokolleri İncele" to "Inspect Protocols"
            DiagnosticRecoveryAction.OPEN_CONNECTION_LAB -> "Bağlantı Laboratuvarı" to "Connection Lab"
            DiagnosticRecoveryAction.REQUEST_VPN_PERMISSION -> "VPN İzni Ver" to "Grant VPN Permission"
            DiagnosticRecoveryAction.CHECK_NETWORK -> "Ağı Yenile" to "Refresh Network"
            DiagnosticRecoveryAction.NONE -> "Tamam" to "OK"
        }
        return when (language) {
            AppLanguage.TR -> tr
            AppLanguage.EN -> en
            else -> GoatStringsRegistry.fallbackText(null, en, tr)
        }
    }
}

data class ConnectionDiagnostic(
    val category: ConnectionErrorCategory,
    val detail: String = "",
    val isExitCountryRestriction: Boolean = false
)

object DiagnosticRedactor {
    private val keyBlockRegex = Regex("-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----[\\s\\S]*?-----END [A-Z0-9 ]*PRIVATE KEY-----")
    private val kvSecretRegex = Regex("(?i)(password|passwd|passphrase|secret|token|apikey|api_key|authorization|cookie|privatekey|private_key)\\s*[:=]\\s*[^\\s,;\"'\\]}]+")
    private val bearerRegex = Regex("(?i)(Bearer|Basic)\\s+[A-Za-z0-9._\\-+/=]{6,}")
    private val uriCredsRegex = Regex("([a-zA-Z0-9+.-]+://)([^:@/\\s]+):([^@/\\s]+)@")

    fun redact(raw: String): String {
        if (raw.isBlank()) return ""
        var clean = keyBlockRegex.replace(raw, "[REDACTED_PRIVATE_KEY]")
        clean = uriCredsRegex.replace(clean) { m -> "${m.groupValues[1]}${m.groupValues[2]}:[REDACTED]@" }
        clean = bearerRegex.replace(clean) { m -> "${m.groupValues[1]} [REDACTED_TOKEN]" }
        clean = kvSecretRegex.replace(clean) { m -> "${m.groupValues[1]}=[REDACTED]" }
        return clean
    }

    fun buildTechnicalReport(
        state: String,
        errorCategory: ConnectionErrorCategory?,
        serverHost: String,
        serverPort: Int,
        protocol: String,
        countryCode: String,
        exitVerified: Boolean,
        detail: String
    ): String {
        val safeCountry = countryCode.takeIf { it.isNotBlank() } ?: "UN"
        val safeDetail = redact(detail).ifBlank { "none" }
        val code = errorCategory?.v8DiagnosticCode ?: "NONE"
        val endpoint = if (serverHost.isNotBlank()) "$serverHost:$serverPort" else "none"
        return buildString {
            appendLine("state=$state")
            appendLine("error_code=$code")
            appendLine("protocol=${protocol.ifBlank { "UNKNOWN" }}")
            appendLine("endpoint=$endpoint")
            appendLine("country=$safeCountry (verified=$exitVerified)")
            appendLine("detail=$safeDetail")
            appendLine("tls_verification=STRICT_ENABLED")
        }.trimEnd()
    }
}

object ConnectionErrorClassifier {
    fun classify(
        throwable: Throwable? = null,
        httpStatusCode: Int? = null,
        detail: String = "",
        isGeoBlocked: Boolean = false,
        isExitCountryBlocked: Boolean = false,
        isUnsupportedProtocol: Boolean = false,
        isUdpUnsupported: Boolean = false,
        isInvalidConfig: Boolean = false,
        isVpnPermissionDenied: Boolean = false,
        isVpnPermissionRevoked: Boolean = false,
        isVpnStartupFailure: Boolean = false,
        isTunFailure: Boolean = false,
        isSocketProtectionFailure: Boolean = false,
        isIpRoutingIssue: Boolean = false,
        isMtuIssue: Boolean = false,
        isNetworkChanged: Boolean = false,
        isNetworkUnavailable: Boolean = false,
        isSocksFailure: Boolean = false,
        isHttpConnectFailure: Boolean = false
    ): ConnectionDiagnostic {
        val safeDetail = DiagnosticRedactor.redact(detail)
        if (isGeoBlocked || isExitCountryBlocked) {
            return ConnectionDiagnostic(
                category = ConnectionErrorCategory.COUNTRY_ACCESS_RESTRICTION,
                detail = safeDetail,
                isExitCountryRestriction = isExitCountryBlocked
            )
        }
        if (isVpnPermissionRevoked) return ConnectionDiagnostic(ConnectionErrorCategory.VPN_PERMISSION_REVOKED, safeDetail)
        if (isVpnPermissionDenied) return ConnectionDiagnostic(ConnectionErrorCategory.VPN_PERMISSION_DENIED, safeDetail)
        if (isVpnStartupFailure) return ConnectionDiagnostic(ConnectionErrorCategory.VPN_SERVICE_STARTUP_FAILURE, safeDetail)
        if (isSocketProtectionFailure) return ConnectionDiagnostic(ConnectionErrorCategory.SOCKET_PROTECTION_FAILURE, safeDetail)
        if (isTunFailure) return ConnectionDiagnostic(ConnectionErrorCategory.TUN_INTERFACE_FAILURE, safeDetail)
        if (isIpRoutingIssue) return ConnectionDiagnostic(ConnectionErrorCategory.IPV4_IPV6_ROUTING_FAILURE, safeDetail)
        if (isMtuIssue) return ConnectionDiagnostic(ConnectionErrorCategory.MTU_PACKET_SIZE_ISSUE, safeDetail)
        if (isUdpUnsupported) return ConnectionDiagnostic(ConnectionErrorCategory.UDP_NOT_SUPPORTED, safeDetail)
        if (isUnsupportedProtocol) return ConnectionDiagnostic(ConnectionErrorCategory.UNSUPPORTED_PROTOCOL, safeDetail)
        if (isInvalidConfig) return ConnectionDiagnostic(ConnectionErrorCategory.INVALID_PROXY_CONFIG, safeDetail)
        if (isNetworkChanged) return ConnectionDiagnostic(ConnectionErrorCategory.NETWORK_CHANGED_OR_DISCONNECTED, safeDetail)
        if (isNetworkUnavailable) return ConnectionDiagnostic(ConnectionErrorCategory.NETWORK_UNAVAILABLE, safeDetail)
        if (isSocksFailure) return ConnectionDiagnostic(ConnectionErrorCategory.SOCKS_HANDSHAKE_FAILURE, safeDetail)
        if (isHttpConnectFailure) return ConnectionDiagnostic(ConnectionErrorCategory.HTTP_CONNECT_FAILURE, safeDetail)

        if (throwable != null) {
            val causes = generateSequence(throwable) { it.cause }.toList()
            val msg = safeDetail.ifBlank { DiagnosticRedactor.redact(throwable.localizedMessage.orEmpty()) }
            when {
                causes.any { it is SocketProtectionException } ->
                    return ConnectionDiagnostic(ConnectionErrorCategory.SOCKET_PROTECTION_FAILURE, msg)
                causes.any { it is UnknownHostException } ->
                    return ConnectionDiagnostic(ConnectionErrorCategory.DNS_RESOLUTION_FAILURE, msg)
                causes.any { it is SSLHandshakeException || it is CertPathValidatorException || it is SSLException } ->
                    return ConnectionDiagnostic(ConnectionErrorCategory.TLS_CERTIFICATE_FAILURE, msg)
                causes.any { it is SocketTimeoutException } ->
                    return ConnectionDiagnostic(ConnectionErrorCategory.CONNECTION_TIMEOUT, msg)
                causes.any { it is NoRouteToHostException } ->
                    return ConnectionDiagnostic(ConnectionErrorCategory.HOST_UNREACHABLE, msg)
                causes.any { it is ConnectException } -> {
                    val lowerMsg = msg.lowercase()
                    return if (lowerMsg.contains("refused")) {
                        ConnectionDiagnostic(ConnectionErrorCategory.CONNECTION_REFUSED, msg)
                    } else {
                        ConnectionDiagnostic(ConnectionErrorCategory.PROXY_UNAVAILABLE, msg)
                    }
                }
            }
        }

        val lower = safeDetail.lowercase()
        return when {
            lower.contains("protect()") || lower.contains("socket protection") ->
                ConnectionDiagnostic(ConnectionErrorCategory.SOCKET_PROTECTION_FAILURE, safeDetail)

            lower.contains("revoked") ->
                ConnectionDiagnostic(ConnectionErrorCategory.VPN_PERMISSION_REVOKED, safeDetail)

            lower.contains("permission denied") || lower.contains("vpn permission") ->
                ConnectionDiagnostic(ConnectionErrorCategory.VPN_PERMISSION_DENIED, safeDetail)

            httpStatusCode == 407 || lower.contains("407") ||
                lower.contains("authentication failed") || lower.contains("requires username") ||
                lower.contains("rejected auth") || lower.contains("unauthorized") ->
                ConnectionDiagnostic(ConnectionErrorCategory.AUTHENTICATION_FAILURE, safeDetail)

            lower.contains("socks4") || lower.contains("socks5") || lower.contains("socks") ->
                ConnectionDiagnostic(ConnectionErrorCategory.SOCKS_HANDSHAKE_FAILURE, safeDetail)

            lower.contains("http connect") || lower.contains("connect 200") ->
                ConnectionDiagnostic(ConnectionErrorCategory.HTTP_CONNECT_FAILURE, safeDetail)

            httpStatusCode in listOf(403, 502, 503) ||
                lower.contains("refused") && lower.contains("connect") ->
                ConnectionDiagnostic(ConnectionErrorCategory.CONNECTION_REFUSED, safeDetail)

            lower.contains("rejected") ->
                ConnectionDiagnostic(ConnectionErrorCategory.REMOTE_SERVER_REJECTION, safeDetail)

            lower.contains("timed out") || lower.contains("timeout") ->
                ConnectionDiagnostic(ConnectionErrorCategory.CONNECTION_TIMEOUT, safeDetail)

            lower.contains("unknownhost") || lower.contains("unable to resolve host") ||
                lower.contains("dns") ->
                ConnectionDiagnostic(ConnectionErrorCategory.DNS_RESOLUTION_FAILURE, safeDetail)

            lower.contains("tls") || lower.contains("ssl") || lower.contains("certificate") ||
                lower.contains("hostname mismatch") ->
                ConnectionDiagnostic(ConnectionErrorCategory.TLS_CERTIFICATE_FAILURE, safeDetail)

            lower.contains("mtu") ->
                ConnectionDiagnostic(ConnectionErrorCategory.MTU_PACKET_SIZE_ISSUE, safeDetail)

            lower.contains("ipv6") || lower.contains("routing") ->
                ConnectionDiagnostic(ConnectionErrorCategory.IPV4_IPV6_ROUTING_FAILURE, safeDetail)

            lower.contains("udp") && lower.contains("not supported") ->
                ConnectionDiagnostic(ConnectionErrorCategory.UDP_NOT_SUPPORTED, safeDetail)

            lower.contains("invalid host") || lower.contains("invalid port") ||
                lower.contains("invalid dns") || lower.contains("credentials too long") ->
                ConnectionDiagnostic(ConnectionErrorCategory.INVALID_PROXY_CONFIG, safeDetail)

            lower.contains("tun") ->
                ConnectionDiagnostic(ConnectionErrorCategory.TUN_INTERFACE_FAILURE, safeDetail)

            lower.contains("network changed") || lower.contains("disconnected") ->
                ConnectionDiagnostic(ConnectionErrorCategory.NETWORK_CHANGED_OR_DISCONNECTED, safeDetail)

            lower.contains("network is unreachable") || lower.contains("no internet") ||
                lower.contains("offline") ->
                ConnectionDiagnostic(ConnectionErrorCategory.NETWORK_UNAVAILABLE, safeDetail)

            lower.contains("no route to host") || lower.contains("host unreachable") ->
                ConnectionDiagnostic(ConnectionErrorCategory.HOST_UNREACHABLE, safeDetail)

            lower.contains("unreachable") || lower.contains("connection reset") ||
                lower.contains("broken pipe") || lower.contains("failed") ->
                ConnectionDiagnostic(ConnectionErrorCategory.PROXY_UNAVAILABLE, safeDetail)

            else -> ConnectionDiagnostic(ConnectionErrorCategory.UNKNOWN, safeDetail)
        }
    }
}
