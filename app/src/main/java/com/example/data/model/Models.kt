package com.example.data.model

enum class ProtocolCategory(val label: String) {
    VPN_ENGINE("VPN Engines"),
    PROXY("Proxy Types"),
    TELEGRAM("Telegram Proxy"),
    TRANSPORT("Transport"),
    LEGACY("Legacy")
}

enum class ProtocolType(
    val displayName: String,
    val category: ProtocolCategory,
    val supportsUdp: Boolean,
    val isEncryptedTunnel: Boolean,
    val engineIntegrated: Boolean,
    val isLegacyUnsafe: Boolean = false
) {
    SOCKS5("SOCKS5", ProtocolCategory.PROXY, supportsUdp = true, isEncryptedTunnel = false, engineIntegrated = true),
    HTTPS("HTTPS", ProtocolCategory.PROXY, supportsUdp = false, isEncryptedTunnel = true, engineIntegrated = true),
    HTTP("HTTP", ProtocolCategory.PROXY, supportsUdp = false, isEncryptedTunnel = false, engineIntegrated = true),
    SOCKS4("SOCKS4", ProtocolCategory.PROXY, supportsUdp = false, isEncryptedTunnel = false, engineIntegrated = true),
    WIREGUARD("WireGuard", ProtocolCategory.VPN_ENGINE, supportsUdp = true, isEncryptedTunnel = true, engineIntegrated = false),
    OPENVPN("OpenVPN", ProtocolCategory.VPN_ENGINE, supportsUdp = true, isEncryptedTunnel = true, engineIntegrated = false),
    SHADOWSOCKS("Outline / Shadowsocks", ProtocolCategory.VPN_ENGINE, supportsUdp = true, isEncryptedTunnel = true, engineIntegrated = false),
    V2RAY("V2Ray (VLESS/VMess/Trojan)", ProtocolCategory.VPN_ENGINE, supportsUdp = true, isEncryptedTunnel = true, engineIntegrated = false),
    MTPROTO("MTProto Proxy", ProtocolCategory.TELEGRAM, supportsUdp = false, isEncryptedTunnel = true, engineIntegrated = true),
    PPTP("PPTP", ProtocolCategory.LEGACY, supportsUdp = false, isEncryptedTunnel = false, engineIntegrated = false, isLegacyUnsafe = true)
}

enum class VerificationStatus(val label: String) {
    UNCHECKED("Unchecked"),
    PORT_REACHABLE("Port reachable"),
    HANDSHAKE_OK("Proxy handshake successful"),
    AUTH_OK("Authentication successful"),
    TUNNEL_VERIFIED("Tunnel tested successfully"),
    UNAVAILABLE("Unavailable")
}

/**
 * Distinct network reachability outcome (separate from active VPN tunnel state).
 * Never emits UDP_TESTED unless a real UDP probe actually ran.
 */
enum class NetworkStatus(val label: String) {
    UNKNOWN("UNKNOWN"),
    ONLINE("ONLINE"),
    TCP_REACHABLE("TCP REACHABLE"),
    UDP_TESTED("UDP TESTED"),
    CONNECTION_FAILED("CONNECTION FAILED"),
    TIMEOUT("TIMEOUT");

    companion object {
        fun fromStored(raw: String?): NetworkStatus {
            return entries.firstOrNull { it.name == raw } ?: UNKNOWN
        }
    }
}

enum class ProxyPingState(val label: String) {
    IDLE("IDLE"),
    PINGING("PINGING"),
    REACHABLE("REACHABLE"),
    TIMEOUT("TIMEOUT"),
    FAILED("FAILED");

    companion object {
        fun fromStored(raw: String?): ProxyPingState {
            return entries.firstOrNull { it.name == raw } ?: IDLE
        }
    }
}

enum class LatencyTier(val label: String) {
    EXCELLENT("Excellent"),
    GOOD("Good"),
    MODERATE("Moderate"),
    HIGH_LATENCY("High Latency")
}

enum class ServerLiveStatus(val label: String) {
    ONLINE("ONLINE"),
    HIGH_LATENCY("HIGH LATENCY"),
    TESTING("TESTING"),
    OFFLINE("OFFLINE"),
    UNKNOWN("UNKNOWN")
}

object LiveStatusClassifier {
    const val HIGH_LATENCY_THRESHOLD_MS = 400

    fun classifyLatencyTier(latencyMs: Int?): LatencyTier? {
        val ms = latencyMs ?: return null
        if (ms < 0) return null
        return when {
            ms <= 100 -> LatencyTier.EXCELLENT
            ms <= 200 -> LatencyTier.GOOD
            ms <= HIGH_LATENCY_THRESHOLD_MS -> LatencyTier.MODERATE
            else -> LatencyTier.HIGH_LATENCY
        }
    }

    fun resolveLiveStatus(
        isTesting: Boolean,
        networkStatus: NetworkStatus,
        verificationStatus: VerificationStatus,
        latencyMs: Int?
    ): ServerLiveStatus {
        if (isTesting) return ServerLiveStatus.TESTING
        if (networkStatus == NetworkStatus.CONNECTION_FAILED ||
            networkStatus == NetworkStatus.TIMEOUT ||
            verificationStatus == VerificationStatus.UNAVAILABLE
        ) {
            return ServerLiveStatus.OFFLINE
        }
        val reachable = networkStatus == NetworkStatus.ONLINE ||
            networkStatus == NetworkStatus.TCP_REACHABLE ||
            networkStatus == NetworkStatus.UDP_TESTED ||
            verificationStatus == VerificationStatus.PORT_REACHABLE ||
            verificationStatus == VerificationStatus.HANDSHAKE_OK ||
            verificationStatus == VerificationStatus.AUTH_OK ||
            verificationStatus == VerificationStatus.TUNNEL_VERIFIED
        if (!reachable) return ServerLiveStatus.UNKNOWN
        return if (latencyMs != null && latencyMs > HIGH_LATENCY_THRESHOLD_MS) {
            ServerLiveStatus.HIGH_LATENCY
        } else {
            ServerLiveStatus.ONLINE
        }
    }
}

enum class ConnectionState(val label: String) {
    DISCONNECTED("Disconnected"),
    SCANNING("Scanning"),
    SERVER_SELECTED("Server Selected"),
    CONNECTING("Connecting"),
    AUTHENTICATING("Authenticating"),
    HANDSHAKE_VERIFICATION("Handshake Verification"),
    CONNECTED("Connected"),
    RECONNECTING("Reconnecting"),
    DISCONNECTING("Disconnecting"),
    CONNECTION_FAILED("Connection Failed"),
    CONNECTION_ERROR("Connection Error"),
    REGION_RESTRICTED("Region Restricted"),
    PROFILE_BLOCKED("Profile Blocked");

    val isFailure: Boolean
        get() = this == CONNECTION_FAILED ||
            this == CONNECTION_ERROR ||
            this == REGION_RESTRICTED ||
            this == PROFILE_BLOCKED

    val isInProgress: Boolean
        get() = this == CONNECTING ||
            this == AUTHENTICATING ||
            this == HANDSHAKE_VERIFICATION ||
            this == RECONNECTING
}

enum class ServerSourceType(val label: String) {
    OFFICIAL_GOATXR("Official GoatXr"),
    USER_OWNED("User-Owned"),
    COMMUNITY("Community"),
    FREE_PROXY_API("Free Proxy API"),
    WEBSHARE("Webshare Provider"),
    IMPORTED("Imported")
}

enum class AppRoutingMode(val label: String, val description: String) {
    BYPASS_SELECTED("Bypass Selected Apps", "All apps use tunnel except selected apps"),
    INCLUDE_SELECTED("Only Selected Apps", "Only selected apps route through tunnel")
}

enum class AppCategoryGroup(val label: String) {
    STREAMING("Streaming"),
    SOCIAL_MEDIA("Social Media"),
    MESSAGING("Messaging"),
    GAMING("Gaming"),
    BROWSER("Browser"),
    CUSTOM("Custom Applications")
}

enum class ApiResponseFormat(val label: String) {
    AUTO("Auto Detect"),
    PLAIN_TEXT("Plain Text (IP:PORT)"),
    JSON_ARRAY("JSON Array"),
    JSON_OBJECT("JSON Object"),
    CUSTOM_MAPPING("Custom JSON Mapping")
}

enum class LauncherIconOption(
    val id: String,
    val label: String,
    val aliasClassName: String,
    val description: String
) {
    ORIGINAL("original", "Original GoatXr", "com.example.LauncherOriginal", "Cyan-Violet signature horns on deep navy"),
    MINIMAL("minimal", "Minimal Goat", "com.example.LauncherMinimal", "Clean monochrome horn linework"),
    NEON("neon", "Neon Goat", "com.example.LauncherNeon", "High-voltage cyber neon dual stroke"),
    DARK_PREMIUM("dark", "Dark Premium", "com.example.LauncherDark", "Stealth obsidian & turquoise emblem"),
    VIP_EDITION("vip", "VIP Edition", "com.example.LauncherVip", "Gold & obsidian supporter emblem")
}

enum class CityBackgroundMode(val label: String) {
    CAPITAL_CITY("Capital City Background"),
    SERVER_CITY("Server City Background")
}

enum class DnsMode(val label: String) {
    STANDARD_DNS("Standard DNS (UDP/53)"),
    DOH_CONFIGURED("DNS over HTTPS (DoH)"),
    DOT_CONFIGURED("DNS over TLS (DoT)")
}

data class ConnectionTelemetry(
    val state: ConnectionState = ConnectionState.DISCONNECTED,
    val activeProfileId: String? = null,
    val activeProfileName: String = "No Server Selected",
    val protocol: ProtocolType? = null,
    val sourceType: ServerSourceType? = null,
    val serverHost: String = "",
    val serverPort: Int = 0,
    val publicIp: String = "",
    val exitIpVerified: Boolean = false,
    val countryCode: String = "",
    val countryName: String = "",
    val cityName: String = "",
    val downloadBytesPerSec: Long = 0L,
    val uploadBytesPerSec: Long = 0L,
    val totalDownBytes: Long = 0L,
    val totalUpBytes: Long = 0L,
    val connectedSinceEpochMs: Long = 0L,
    val dnsSummary: String = "System Default",
    val encryptionSummary: String = "Not Connected",
    val statusDetail: String = "Select a verified profile or configure your own server.",
    val tunnelVerificationStage: String = "",
    val selectedServerBlocked: Boolean = false,
    val errorCategory: ConnectionErrorCategory? = null,
    val isExitCountryRestriction: Boolean = false,
    val isPartialRelay: Boolean = false,
    val relayScopeSummary: String = "",
    val activeEngineLabel: String = "",
    val exitIpv6: String = "",
    val exitIpStatus: String = "UNVERIFIED",
    val providerAgreementLabel: String = "—",
    val exitIpCheckedAtMs: Long = 0L,
    val dnsLeakStatusLabel: String = "NOT_TESTED"
)

data class InstalledAppInfo(
    val packageName: String,
    val appName: String,
    val categoryGroup: AppCategoryGroup,
    val isSelected: Boolean
)

data class ImportCandidate(
    val id: String,
    val name: String,
    val protocol: ProtocolType?,
    val rawScheme: String,
    val host: String,
    val port: Int,
    val username: String = "",
    val password: String = "",
    val secret: String = "",
    val rawConfig: String = "",
    val sourceLabel: String,
    val isValid: Boolean,
    val isDuplicate: Boolean,
    val isUnsupported: Boolean,
    val validationNote: String,
    val selectedForImport: Boolean = isValid && !isDuplicate && !isUnsupported
)

data class ImportPreviewResult(
    val sourceLabel: String,
    val candidates: List<ImportCandidate>,
    val totalEntries: Int,
    val validEntries: Int,
    val invalidEntries: Int,
    val duplicateEntries: Int,
    val unsupportedEntries: Int,
    val warningMessage: String? = null
)

data class CityVisualAsset(
    val countryCode: String,
    val countryName: String,
    val capitalCity: String,
    val capitalImageUrl: String,
    val serverCityImageUrl: String? = null
)
