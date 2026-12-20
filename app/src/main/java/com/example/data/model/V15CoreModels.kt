package com.example.data.model

import com.example.i18n.AppLanguage

/**
 * Distinct V14/V15 engine diagnostic error codes.
 * Retrying is disabled when retryable = false (e.g. missing native core or unsupported ABI).
 */
enum class EngineErrorCode(
    val titleTr: String,
    val titleEn: String,
    val explanationTr: String,
    val explanationEn: String,
    val retryable: Boolean
) {
    CORE_NOT_FOUND(
        titleTr = "VPN çekirdeği başlatılamadı.",
        titleEn = "VPN core could not be started.",
        explanationTr = "Bu protokol için gerekli bağlantı motoru kullanıma hazır değil.",
        explanationEn = "The required native tunnel engine for this protocol is not linked or bundled in this build.",
        retryable = false
    ),
    CORE_INITIALIZATION_FAILED(
        titleTr = "VPN çekirdeği başlatılamadı.",
        titleEn = "VPN core initialization failed.",
        explanationTr = "Bu protokol için gerekli bağlantı motoru kullanıma hazır değil.",
        explanationEn = "The selected tunnel engine failed to initialize.",
        retryable = false
    ),
    ABI_NOT_SUPPORTED(
        titleTr = "Cihaz mimarisi desteklenmiyor.",
        titleEn = "Device ABI is not supported.",
        explanationTr = "Bu cihazın işlemci mimarisi için uyumlu çekirdek kütüphanesi bulunamadı.",
        explanationEn = "No compatible native library was found for this device ABI.",
        retryable = false
    ),
    VPN_PERMISSION_DENIED(
        titleTr = "VPN izni verilmedi.",
        titleEn = "VPN permission denied.",
        explanationTr = "Tünel başlatmak için Android VPN izni onaylanmalıdır.",
        explanationEn = "Android VPN permission must be granted to establish a tunnel.",
        retryable = true
    ),
    TUN_INTERFACE_FAILED(
        titleTr = "TUN arayüzü oluşturulamadı.",
        titleEn = "TUN interface failed.",
        explanationTr = "Android sanal ağ arayüzü başlatılamadı.",
        explanationEn = "The Android virtual TUN interface could not be established.",
        retryable = true
    ),
    SOCKS_HANDSHAKE_FAILED(
        titleTr = "SOCKS el sıkışması başarısız.",
        titleEn = "SOCKS handshake failed.",
        explanationTr = "Seçili proxy sunucusu protokol el sıkışmasını tamamlamadı.",
        explanationEn = "The selected proxy endpoint did not complete the SOCKS handshake.",
        retryable = true
    ),
    SOCKS_VERSION_MISMATCH(
        titleTr = "SOCKS sürüm uyuşmazlığı.",
        titleEn = "SOCKS version mismatch.",
        explanationTr = "Sunucu yanıtı seçili SOCKS protokol sürümüyle eşleşmiyor.",
        explanationEn = "The server response does not match the selected SOCKS protocol version.",
        retryable = false
    ),
    UDP_UNSUPPORTED(
        titleTr = "UDP trafiği desteklenmiyor.",
        titleEn = "UDP traffic is unsupported.",
        explanationTr = "Bu protokol yalnızca TCP modunu destekler; UDP paketleri korumasız yönlendirilmez.",
        explanationEn = "This protocol operates in TCP-only mode; UDP traffic is not routed unprotected.",
        retryable = false
    ),
    DNS_ROUTE_FAILED(
        titleTr = "DNS yönlendirmesi başarısız.",
        titleEn = "DNS route failed.",
        explanationTr = "Tünel içi DNS yapılandırması doğrulanamadı.",
        explanationEn = "In-tunnel DNS routing could not be validated.",
        retryable = true
    ),
    EXIT_IP_VERIFICATION_FAILED(
        titleTr = "Çıkış IP doğrulanamadı.",
        titleEn = "Exit IP verification failed.",
        explanationTr = "Tünel üzerinden gerçek çıkış IP adresi alınamadı.",
        explanationEn = "Could not verify the public exit IP through the tunnel.",
        retryable = true
    ),
    TUNNEL_VERIFICATION_FAILED(
        titleTr = "Tünel doğrulaması başarısız.",
        titleEn = "Tunnel verification failed.",
        explanationTr = "Gerçek giden trafik yönlendirmesi doğrulanamadı.",
        explanationEn = "Actual outbound traffic forwarding could not be verified.",
        retryable = true
    );

    fun title(language: AppLanguage): String = if (language == AppLanguage.TR) titleTr else titleEn
    fun explanation(language: AppLanguage): String = if (language == AppLanguage.TR) explanationTr else explanationEn
}

data class CoreEngineStatus(
    val engineName: String,
    val isLoaded: Boolean,
    val supportedAbis: List<String>,
    val activeAbi: String?,
    val errorCode: EngineErrorCode?,
    val detail: String
)

data class ProtocolCapabilities(
    val protocol: ProtocolType,
    val isSocks4a: Boolean = false,
    val engineAvailable: Boolean,
    val tcpSupported: Boolean,
    val udpSupported: Boolean,
    val domainNameSupported: Boolean,
    val authenticationSupported: Boolean,
    val ipv4Supported: Boolean = true,
    val ipv6Supported: Boolean = false,
    val tcpOnlyMode: Boolean,
    val modeBadge: String,
    val unavailableReason: String? = null
) {
    companion object {
        fun resolve(
            protocol: ProtocolType,
            engineAvailable: Boolean,
            isSocks4a: Boolean = false,
            verifiedUdpAssociate: Boolean = false
        ): ProtocolCapabilities = when (protocol) {
            ProtocolType.SOCKS4 -> ProtocolCapabilities(
                protocol = protocol,
                isSocks4a = isSocks4a,
                engineAvailable = engineAvailable,
                tcpSupported = engineAvailable,
                udpSupported = false, // SOCKS4/4a NEVER supports UDP
                domainNameSupported = isSocks4a,
                authenticationSupported = false, // SOCKS4/4a does not provide username/password auth
                ipv4Supported = true,
                ipv6Supported = false,
                tcpOnlyMode = true,
                modeBadge = if (isSocks4a) "SOCKS4a • TCP-only" else "SOCKS4 • TCP-only",
                unavailableReason = if (!engineAvailable) EngineErrorCode.CORE_NOT_FOUND.explanationTr else null
            )
            ProtocolType.SOCKS5 -> {
                val udpOk = engineAvailable && verifiedUdpAssociate
                ProtocolCapabilities(
                    protocol = protocol,
                    engineAvailable = engineAvailable,
                    tcpSupported = engineAvailable,
                    udpSupported = udpOk,
                    domainNameSupported = true,
                    authenticationSupported = true,
                    ipv4Supported = true,
                    ipv6Supported = engineAvailable,
                    tcpOnlyMode = !udpOk,
                    modeBadge = if (udpOk) "SOCKS5 • TCP+UDP" else "SOCKS5 • TCP-only",
                    unavailableReason = if (!engineAvailable) EngineErrorCode.CORE_NOT_FOUND.explanationTr else null
                )
            }
            ProtocolType.HTTP, ProtocolType.HTTPS -> ProtocolCapabilities(
                protocol = protocol,
                engineAvailable = engineAvailable,
                tcpSupported = true,
                udpSupported = false,
                domainNameSupported = true,
                authenticationSupported = true,
                ipv4Supported = true,
                ipv6Supported = false,
                tcpOnlyMode = true,
                modeBadge = "${protocol.displayName} • TCP-only"
            )
            ProtocolType.WIREGUARD, ProtocolType.OPENVPN, ProtocolType.V2RAY, ProtocolType.SHADOWSOCKS -> ProtocolCapabilities(
                protocol = protocol,
                engineAvailable = engineAvailable,
                tcpSupported = engineAvailable,
                udpSupported = engineAvailable,
                domainNameSupported = engineAvailable,
                authenticationSupported = engineAvailable,
                ipv4Supported = engineAvailable,
                ipv6Supported = engineAvailable,
                tcpOnlyMode = false,
                modeBadge = if (engineAvailable) "${protocol.displayName} • TCP+UDP" else "${protocol.displayName} • Motor Yok",
                unavailableReason = if (!engineAvailable) EngineErrorCode.CORE_NOT_FOUND.explanationTr else null
            )
            ProtocolType.MTPROTO, ProtocolType.PPTP -> ProtocolCapabilities(
                protocol = protocol,
                engineAvailable = false,
                tcpSupported = false,
                udpSupported = false,
                domainNameSupported = false,
                authenticationSupported = false,
                ipv4Supported = false,
                ipv6Supported = false,
                tcpOnlyMode = true,
                modeBadge = "${protocol.displayName} • Desteklenmiyor",
                unavailableReason = "Bu protokol yerel cihaz TUN tünelinde desteklenmiyor."
            )
        }
    }
}

enum class IpLocationSourceStatus(val labelTr: String, val labelEn: String) {
    BACKEND_VERIFIED("Doğrulandı", "Verified"),
    CACHED("Önbellek", "Cached"),
    UNAVAILABLE("Doğrulanamadı", "Unavailable"),
    UNCONFIGURED("Yapılandırılmadı", "Unconfigured"),
    DISCONNECTED("Bağlı Değil", "Disconnected")
}

/**
 * Smart IP Recognition result model (neutral presentation; never displays third-party provider ads).
 */
data class IpLocationResult(
    val ipAddress: String = "",
    val continentCode: String = "",
    val continentName: String = "",
    val countryCode: String = "UN",
    val countryName: String = "Unknown",
    val nativeCountryName: String = "",
    val regionCode: String = "",
    val regionName: String = "",
    val city: String = "",
    val flag: String = "",
    val verified: Boolean = false,
    val timestamp: Long = 0L,
    val sourceStatus: IpLocationSourceStatus = IpLocationSourceStatus.DISCONNECTED
) {
    val isUnknownCountry: Boolean
        get() {
            val cc = countryCode.trim().uppercase()
            return cc.length != 2 || cc == "UN" || cc == "XX" || cc == "ZZ"
        }

    fun formattedRegionOrUnknown(): String {
        val parts = listOf(city, regionName, countryName)
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals("Unknown", ignoreCase = true) }
            .distinct()
        return if (parts.isEmpty()) "Bilinmiyor" else parts.joinToString(", ")
    }
}

data class NetworkPerformanceSample(
    val rttMs: Int?,
    val timestampMs: Long,
    val packetLost: Boolean = rttMs == null,
    val method: String = "TCP"
)

data class LatencyColorThresholds(
    val greenMaxMs: Int = 80,
    val amberMaxMs: Int = 150
) {
    init {
        require(greenMaxMs >= 0 && amberMaxMs >= greenMaxMs)
    }
}

enum class LatencyBand {
    INACTIVE,
    GREEN,
    AMBER,
    RED,
    LOSS
}

fun classifyLatencyBand(
    sample: NetworkPerformanceSample?,
    connected: Boolean,
    thresholds: LatencyColorThresholds = LatencyColorThresholds()
): LatencyBand {
    if (!connected || sample == null) return LatencyBand.INACTIVE
    if (sample.packetLost || sample.rttMs == null) return LatencyBand.LOSS
    return when {
        sample.rttMs <= thresholds.greenMaxMs -> LatencyBand.GREEN
        sample.rttMs <= thresholds.amberMaxMs -> LatencyBand.AMBER
        else -> LatencyBand.RED
    }
}

data class ConnectionReport(
    val connected: Boolean = false,
    val protocolLabel: String = "—",
    val isTcpOnly: Boolean = false,
    val currentRttMs: Int? = null,
    val averageMs: Int? = null,
    val minMs: Int? = null,
    val maxMs: Int? = null,
    val jitterMs: Int? = null,
    val packetLossPercent: Int = 0,
    val stabilityLabelTr: String = "Bağlı değil",
    val samples: List<NetworkPerformanceSample> = emptyList(),
    val ipLocation: IpLocationResult = IpLocationResult(),
    val lastUpdatedMs: Long = 0L
)

data class ProxyValidationResult(
    val profileId: String,
    val healthStatus: ProxyHealthStatus,
    val tcpLatencyMs: Int?,
    val handshakeDurationMs: Int?,
    val tunnelEstablishMs: Int?,
    val endToEndResponseMs: Int?,
    val exitIp: String?,
    val countryCode: String,
    val countryVerified: Boolean,
    val udpVerified: Boolean,
    val errorCode: EngineErrorCode? = null,
    val detail: String = ""
)
