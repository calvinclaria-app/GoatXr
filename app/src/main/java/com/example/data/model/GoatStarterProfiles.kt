package com.example.data.model

import com.example.data.local.ProxyProfileEntity

/**
 * V18 Goat Quick Connect starter profiles supplied by the user.
 *
 * Security & honesty policy:
 * - Always seeded as UNVERIFIED public proxy candidates (never treated as trusted infrastructure).
 * - Editable, disableable, and removable by the user.
 * - Requires explicit acknowledgement of public-proxy risks before first use.
 */
object GoatStarterProfiles {
    const val STARTER_SOCKS5_ID = "goat_starter_socks5_192_155_82_124"
    const val STARTER_HTTP_ID = "goat_starter_http_192_155_82_124"

    const val STARTER_WARNING_TR =
        "Başlangıç sunucuları henüz doğrulanmadı. Bağlanmadan önce protokol ve erişilebilirlik testi yapılır."

    const val PUBLIC_PROXY_RISK_DISCLOSURE_TR =
        "Bu uç noktalar herkese açık proxy adaylarıdır. Herkese açık proxy'ler meta veri kaydedebilir, şifresiz trafiği değiştirebilir, erişilemez hale gelebilir, hızı kısıtlayabilir veya bağlantı bilgilerini açığa çıkarabilir. İlk kullanımdan önce bu riskleri kabul ettiğinizi onaylayın."

    fun buildDefaults(): List<ProxyProfileEntity> = listOf(
        ProxyProfileEntity(
            id = STARTER_SOCKS5_ID,
            name = "Goat Starter SOCKS5",
            host = "192.155.82.124",
            port = 5270,
            protocol = ProtocolType.SOCKS5.name,
            countryCode = "UN",
            countryName = "Unknown",
            sourceType = ServerSourceType.IMPORTED.name,
            providerName = "GoatXr Starter Pool",
            verificationStatus = VerificationStatus.UNCHECKED.name,
            networkStatus = NetworkStatus.UNKNOWN.name,
            healthStatus = ProxyHealthStatus.UNTESTED.name,
            notes = "Kullanıcı tanımlı başlangıç adayı (doğrulanmadı)."
        ),
        ProxyProfileEntity(
            id = STARTER_HTTP_ID,
            name = "Goat Starter HTTP",
            host = "192.155.82.124",
            port = 8081,
            protocol = ProtocolType.HTTP.name,
            countryCode = "UN",
            countryName = "Unknown",
            sourceType = ServerSourceType.IMPORTED.name,
            providerName = "GoatXr Starter Pool",
            verificationStatus = VerificationStatus.UNCHECKED.name,
            networkStatus = NetworkStatus.UNKNOWN.name,
            healthStatus = ProxyHealthStatus.UNTESTED.name,
            notes = "Kullanıcı tanımlı başlangıç HTTP adayı (doğrulanmadı)."
        )
    )

    fun isStarterProfile(profileId: String?): Boolean =
        profileId == STARTER_SOCKS5_ID || profileId == STARTER_HTTP_ID

    /**
     * Picks the best eligible candidate for one-tap GOAT AUTO CONNECT.
     * Prioritizes real verification and working engine support; skips quarantined and blocked-country endpoints.
     */
    fun selectBestAutoConnectCandidate(
        profiles: List<ProxyProfileEntity>,
        blockedCountries: Set<String> = setOf("DE")
    ): ProxyProfileEntity? {
        val blocked = blockedCountries.map { it.trim().uppercase() }.toSet()
        return profiles
            .asSequence()
            .filter { !it.isQuarantined }
            .filter { it.countryCode.trim().uppercase() !in blocked }
            .sortedByDescending { p ->
                val verificationScore = when (p.verificationStatus.uppercase()) {
                    VerificationStatus.TUNNEL_VERIFIED.name -> 1000
                    VerificationStatus.HANDSHAKE_OK.name, VerificationStatus.AUTH_OK.name -> 600
                    VerificationStatus.PORT_REACHABLE.name -> 250
                    else -> 0
                }
                // On unverified starter pools without native SOCKS TUN, prefer HTTP/HTTPS scoped support as tie-breaker
                val protocolReadyBonus = if (
                    p.protocol.equals(ProtocolType.HTTP.name, true) ||
                    p.protocol.equals(ProtocolType.HTTPS.name, true)
                ) 50 else 0
                val latencyPenalty = (p.endToEndResponseMs ?: p.latencyMs ?: 1500).coerceIn(0, 1500) / 10
                val failurePenalty = p.failureCount * 100
                verificationScore + protocolReadyBonus - latencyPenalty - failurePenalty
            }
            .firstOrNull()
    }
}
