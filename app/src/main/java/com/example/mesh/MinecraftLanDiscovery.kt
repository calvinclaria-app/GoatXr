package com.example.mesh

import java.net.Inet4Address
import java.net.NetworkInterface

enum class BedrockTransportEra(val labelTr: String, val noteTr: String) {
    RAKNET_LEGACY(
        "RakNet (Klasik)",
        "Klasik Bedrock LAN/BDS sürümleri genellikle UDP 19132 (ve IPv6 19133) kullanır. Host tarafında 'Multiplayer Game' ve 'Visible to LAN Players' açık olmalıdır."
    ),
    NETHERNET_26_60_PLUS(
        "NetherNet (BDS 26.60+)",
        "BDS 26.60+ ve Ekim 2026 sonrası NetherNet geçişinde keşif (ör. UDP 7551), TCP sinyalleşme ve dinamik UDP oyun portları ayrılmıştır. server.properties içindeki değerleri doğrulayın."
    )
}

data class BdsServerProperties(
    val serverPort: Int? = null,
    val serverPortV6: Int? = null,
    val udpRangeStart: Int? = null,
    val udpRangeEnd: Int? = null,
    val rawUdpPorts: String = ""
)

data class LocalSubnetInfo(
    val interfaceName: String,
    val ipv4Address: String,
    val prefixLength: Int
)

enum class DiagnosticStepStatus(val badge: String) {
    PASS("PASS"),
    WARN("WARN"),
    FAIL("FAIL"),
    PENDING("BEKLİYOR")
}

data class WorldLoadDiagnosticStep(
    val order: Int,
    val titleTr: String,
    val status: DiagnosticStepStatus,
    val detailTr: String
)

/**
 * V24/V25 Minecraft LAN / Bedrock version-aware helper & 10-step world-load diagnostics.
 *
 * Honesty invariants:
 * - Never fabricates a device ID as a routable IP or pretends a room token opens a port.
 * - Never declares a Minecraft world loaded based solely on a TCP SYN probe.
 * - Parses real BDS `server.properties` fields (`server-port`, `server-portv6`, `server-udp-ports`).
 * - Explains AP/client isolation and host-side LAN visibility requirements clearly.
 */
object MinecraftLanDiscovery {
    const val NETHERNET_DISCOVERY_UDP_PORT = 7551
    const val RAKNET_DEFAULT_UDP_PORT = 19132
    const val JAVA_DEFAULT_TCP_PORT = 25565

    const val AP_ISOLATION_WARNING_TR =
        "Aynı Wi-Fi'de cihazlar birbirini göremiyorsa yönlendiricide AP / Client Isolation (İstemci İzolasyonu) açık olabilir. " +
            "Ayrıca host cihazda Minecraft → Multiplayer Game ve Visible to LAN Players ayarları açık olmalıdır."

    val LOCAL_RFC1918_PREFIXES = listOf(
        "10.0.0.0/8",
        "172.16.0.0/12",
        "192.168.0.0/16",
        "169.254.0.0/16"
    )

    fun detectBedrockTransport(versionRaw: String): BedrockTransportEra {
        val cleaned = versionRaw.trim()
        val match = Regex("(\\d+)\\.(\\d+)").find(cleaned) ?: return BedrockTransportEra.RAKNET_LEGACY
        val major = match.groupValues[1].toIntOrNull() ?: return BedrockTransportEra.RAKNET_LEGACY
        val minor = match.groupValues[2].toIntOrNull() ?: return BedrockTransportEra.RAKNET_LEGACY
        return if (major > 26 || (major == 26 && minor >= 60)) {
            BedrockTransportEra.NETHERNET_26_60_PLUS
        } else {
            BedrockTransportEra.RAKNET_LEGACY
        }
    }

    fun parseBdsServerProperties(raw: String): BdsServerProperties {
        var port: Int? = null
        var portV6: Int? = null
        var rawUdp = ""
        var udpStart: Int? = null
        var udpEnd: Int? = null

        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
            val eq = trimmed.indexOf('=')
            if (eq <= 0) return@forEach
            val key = trimmed.substring(0, eq).trim().lowercase()
            val value = trimmed.substring(eq + 1).trim()
            when (key) {
                "server-port" -> port = value.toIntOrNull()?.takeIf { it in 1..65535 }
                "server-portv6" -> portV6 = value.toIntOrNull()?.takeIf { it in 1..65535 }
                "server-udp-ports" -> {
                    rawUdp = value
                    val rangeMatch = Regex("^(\\d{1,5})\\s*[-:]\\s*(\\d{1,5})$").find(value)
                    if (rangeMatch != null) {
                        val a = rangeMatch.groupValues[1].toIntOrNull()?.takeIf { it in 1..65535 }
                        val b = rangeMatch.groupValues[2].toIntOrNull()?.takeIf { it in 1..65535 }
                        if (a != null && b != null && b >= a) {
                            udpStart = a
                            udpEnd = b
                        }
                    } else {
                        val single = value.toIntOrNull()?.takeIf { it in 1..65535 }
                        if (single != null) {
                            udpStart = single
                            udpEnd = single
                        }
                    }
                }
            }
        }
        return BdsServerProperties(
            serverPort = port,
            serverPortV6 = portV6,
            udpRangeStart = udpStart,
            udpRangeEnd = udpEnd,
            rawUdpPorts = rawUdp
        )
    }

    fun detectLocalSubnetInfo(): LocalSubnetInfo? = runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
        for (nif in interfaces.toList()) {
            if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
            for (ifAddr in nif.interfaceAddresses) {
                val addr = ifAddr.address
                if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                    val ip = addr.hostAddress.orEmpty()
                    if (ip.isNotBlank()) {
                        return@runCatching LocalSubnetInfo(
                            interfaceName = nif.name,
                            ipv4Address = ip,
                            prefixLength = ifAddr.networkPrefixLength.toInt().coerceIn(1, 32)
                        )
                    }
                }
            }
        }
        null
    }.getOrNull()

    fun buildWorldLoadChecklist(
        config: LanHostSessionConfig,
        subnet: LocalSubnetInfo? = detectLocalSubnetInfo(),
        discoveryRepliesObserved: Int = 0,
        udpGameplayVerified: Boolean = false
    ): List<WorldLoadDiagnosticStep> {
        val isBedrock = config.selectedGame.edition == SupportedGameEdition.MINECRAFT_BEDROCK
        val era = if (isBedrock) detectBedrockTransport(config.serverVersion) else null
        val hasLocalIp = subnet != null && subnet.ipv4Address.isNotBlank()
        val relayConfigured = config.relayBackendUrl.isNotBlank()
        val needsRelay = config.connectionMode == LanBridgeConnectionMode.GOATXR_RELAY

        return listOf(
            WorldLoadDiagnosticStep(
                1,
                "Host dünyası açık & LAN görünürlüğü",
                DiagnosticStepStatus.PENDING,
                "Host cihazda Minecraft → Multiplayer Game ve Visible to LAN Players ayarını doğrulayın."
            ),
            WorldLoadDiagnosticStep(
                2,
                "Aynı Wi-Fi / alt ağ kontrolü",
                if (hasLocalIp) DiagnosticStepStatus.PASS else DiagnosticStepStatus.WARN,
                if (hasLocalIp) "Arayüz: ${subnet!!.interfaceName} (${subnet.ipv4Address}/${subnet.prefixLength})."
                else "Aktif yerel Wi-Fi IPv4 alt ağı tespit edilemedi."
            ),
            WorldLoadDiagnosticStep(
                3,
                "Host adres & arayüz doğrulaması",
                if (config.detectedLanIp.isNotBlank() || hasLocalIp) DiagnosticStepStatus.PASS else DiagnosticStepStatus.WARN,
                "Algılanan adres: ${config.detectedLanIp.ifBlank { subnet?.ipv4Address ?: "yok" }} (cihaz ID'si IP yerine geçmez)."
            ),
            WorldLoadDiagnosticStep(
                4,
                "Oyun sürümü & aktarım uyumu",
                DiagnosticStepStatus.PASS,
                if (isBedrock && era != null) "${era.labelTr}: ${era.noteTr}"
                else "Java Edition dinamik LAN portu kullanabilir; sabit 25565 varsayılmaz."
            ),
            WorldLoadDiagnosticStep(
                5,
                "LAN keşif istek/yanıt gözlemi",
                if (discoveryRepliesObserved > 0) DiagnosticStepStatus.PASS else DiagnosticStepStatus.PENDING,
                if (discoveryRepliesObserved > 0) "$discoveryRepliesObserved gerçek LAN yanıtı alındı."
                else "Henüz doğrulanmış LAN keşif yanıtı gözlenmedi (UDP ${if (era == BedrockTransportEra.NETHERNET_26_60_PLUS) NETHERNET_DISCOVERY_UDP_PORT else RAKNET_DEFAULT_UDP_PORT})."
            ),
            WorldLoadDiagnosticStep(
                6,
                "TCP sinyalleşme dinleyicisi",
                when {
                    config.listenerVerified -> DiagnosticStepStatus.PASS
                    config.tcpSignalingPort > 0 -> DiagnosticStepStatus.PENDING
                    else -> DiagnosticStepStatus.WARN
                },
                if (config.listenerVerified) "TCP doğrulandı (${config.measuredPingMs ?: 0} ms). Tek başına dünya yükleme kanıtı değildir!"
                else "Port ${config.tcpSignalingPort} için canlı TCP probu henüz başarılı olmadı."
            ),
            WorldLoadDiagnosticStep(
                7,
                "Çift yönlü UDP oyun yolu",
                if (udpGameplayVerified) DiagnosticStepStatus.PASS else DiagnosticStepStatus.WARN,
                if (udpGameplayVerified) "Çift yönlü UDP oyun paketi akışı doğrulandı."
                else if (needsRelay && !relayConfigured) "RELAY NOT CONFIGURED — canlı UDP röle sunucusu yok."
                else "UDP oyun akışı doğrulanmadı (TCP erişilebilirliği UDP dünya yüklemeyi garanti etmez)."
            ),
            WorldLoadDiagnosticStep(
                8,
                "Dönüş paketleri & yerel rota koruması",
                if (hasLocalIp) DiagnosticStepStatus.PASS else DiagnosticStepStatus.WARN,
                "Local LAN modunda RFC1918 özel alt ağlar tünel dışına bırakılır; allowBypass() kullanılmaz."
            ),
            WorldLoadDiagnosticStep(
                9,
                "RTT / Jitter / Paket kaybı & MTU",
                if (config.measuredPingMs != null) DiagnosticStepStatus.PASS else DiagnosticStepStatus.PENDING,
                config.measuredPingMs?.let { "Ölçülen TCP RTT: $it ms (UDP jitter/loss oyun oturumunda ölçülür)." }
                    ?: "Henüz gecikme ölçümü yapılmadı."
            ),
            WorldLoadDiagnosticStep(
                10,
                "Genel Dünya Yükleme Kararı",
                when {
                    udpGameplayVerified -> DiagnosticStepStatus.PASS
                    needsRelay && !relayConfigured -> DiagnosticStepStatus.FAIL
                    else -> DiagnosticStepStatus.WARN
                },
                when {
                    udpGameplayVerified -> "Yerel LAN ve UDP oyun yolu hazır."
                    needsRelay && !relayConfigured -> "NOT CONFIGURED: GoatXR Relay sunucusu yapılandırılmadan internet odası aktif sayılmaz."
                    else -> "Kısmi kontrol tamamlandı; gerçek dünya yüklemesi iki cihaz üzerinde UDP trafiğiyle doğrulanmalıdır."
                }
            )
        )
    }
}
