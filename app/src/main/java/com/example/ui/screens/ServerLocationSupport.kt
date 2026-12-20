package com.example.ui.screens

import com.example.data.local.ProxyProfileEntity
import com.example.data.local.VpnProfileEntity
import com.example.data.model.LatencyTier
import com.example.data.model.LiveStatusClassifier
import com.example.data.model.NetworkStatus
import com.example.data.model.ProtocolType
import com.example.data.model.ServerLiveStatus
import com.example.data.model.ServerSourceType
import com.example.data.model.VerificationStatus
import com.example.data.remote.GeoAccessService
import com.example.data.remote.GeoPolicyConfig

enum class ServerSortMode(val label: String) {
    DEFAULT_ONLINE_PING("Online + Low Ping"),
    LOWEST_PING("Lowest Ping"),
    HIGHEST_PING("Highest Ping"),
    RECENTLY_ADDED("Recently Added")
}

enum class ServerAvailabilityFilter(val label: String) {
    ALL("All"),
    ONLINE_ONLY("Online"),
    OFFLINE_ONLY("Offline"),
    FAVORITES("Favorites")
}

data class ServerLocationEntry(
    val id: String,
    val isVpn: Boolean,
    val name: String,
    val host: String,
    val port: Int,
    val protocolRaw: String,
    val protocol: ProtocolType,
    val countryCode: String,
    val countryName: String,
    val city: String,
    val sourceType: String,
    val sourceLabel: String,
    val latencyMs: Int?,
    val latencyTier: LatencyTier?,
    val verificationStatus: VerificationStatus,
    val networkStatus: NetworkStatus,
    val liveStatus: ServerLiveStatus,
    val favorite: Boolean,
    val lastTestedAt: Long?,
    val createdAt: Long,
    val notes: String,
    val isPolicyBlocked: Boolean = false,
    val proxyEntity: ProxyProfileEntity? = null,
    val vpnEntity: VpnProfileEntity? = null
) {
    val isEngineConnectable: Boolean
        get() = protocol.engineIntegrated &&
            !protocol.isLegacyUnsafe &&
            !isPolicyBlocked &&
            host.isNotBlank() &&
            port in 1..65535
}

object ServerLocationCatalog {
    fun buildEntries(
        proxies: List<ProxyProfileEntity>,
        vpns: List<VpnProfileEntity>,
        testingIds: Set<String>,
        blockedExitCountries: List<String> = GeoPolicyConfig.DEFAULT_BLOCKED_EXIT
    ): List<ServerLocationEntry> {
        val proxyEntries = proxies.mapNotNull { p ->
            val isBlocked = GeoAccessService.isCountryBlocked(p.countryCode, blockedExitCountries)
            // Auto-scanned endpoints from blocked exit countries (e.g. DE) must NOT appear in selectable server list
            if (isBlocked && p.sourceType == "FREE_PROXY_API") return@mapNotNull null

            val proto = enumValues<ProtocolType>().firstOrNull { it.name == p.protocol } ?: ProtocolType.SOCKS5
            val verif = enumValues<VerificationStatus>().firstOrNull { it.name == p.verificationStatus }
                ?: VerificationStatus.UNCHECKED
            val netStatus = NetworkStatus.fromStored(p.networkStatus)
            val live = LiveStatusClassifier.resolveLiveStatus(
                isTesting = p.id in testingIds,
                networkStatus = netStatus,
                verificationStatus = verif,
                latencyMs = p.latencyMs
            )
            val measuredLatency = if (live == ServerLiveStatus.ONLINE || live == ServerLiveStatus.HIGH_LATENCY) {
                p.latencyMs
            } else null
            ServerLocationEntry(
                id = p.id,
                isVpn = false,
                name = p.name,
                host = p.host,
                port = p.port,
                protocolRaw = p.protocol,
                protocol = proto,
                countryCode = p.countryCode.uppercase().ifBlank { "UN" },
                countryName = p.countryName.ifBlank { "Unknown" },
                city = p.city.ifBlank { "Unknown" },
                sourceType = p.sourceType,
                sourceLabel = enumValues<ServerSourceType>().firstOrNull { it.name == p.sourceType }?.label ?: p.sourceType,
                latencyMs = measuredLatency,
                latencyTier = LiveStatusClassifier.classifyLatencyTier(measuredLatency),
                verificationStatus = verif,
                networkStatus = netStatus,
                liveStatus = live,
                favorite = p.favorite,
                lastTestedAt = p.lastTestedAt,
                createdAt = p.createdAt,
                notes = p.notes,
                isPolicyBlocked = isBlocked,
                proxyEntity = p
            )
        }

        val vpnEntries = vpns.mapNotNull { v ->
            val isBlocked = GeoAccessService.isCountryBlocked(v.countryCode, blockedExitCountries)
            if (isBlocked && v.sourceType == "FREE_PROXY_API") return@mapNotNull null

            val proto = enumValues<ProtocolType>().firstOrNull { it.name == v.protocol } ?: ProtocolType.V2RAY
            val verif = enumValues<VerificationStatus>().firstOrNull { it.name == v.verificationStatus }
                ?: VerificationStatus.UNCHECKED
            val netStatus = NetworkStatus.fromStored(v.networkStatus)
            val live = LiveStatusClassifier.resolveLiveStatus(
                isTesting = v.id in testingIds,
                networkStatus = netStatus,
                verificationStatus = verif,
                latencyMs = v.latencyMs
            )
            val measuredLatency = if (live == ServerLiveStatus.ONLINE || live == ServerLiveStatus.HIGH_LATENCY) {
                v.latencyMs
            } else null
            ServerLocationEntry(
                id = v.id,
                isVpn = true,
                name = v.name,
                host = v.host,
                port = v.port,
                protocolRaw = v.protocol,
                protocol = proto,
                countryCode = v.countryCode.uppercase().ifBlank { "UN" },
                countryName = v.countryName.ifBlank { "Unknown" },
                city = v.city.ifBlank { "Unknown" },
                sourceType = v.sourceType,
                sourceLabel = enumValues<ServerSourceType>().firstOrNull { it.name == v.sourceType }?.label ?: v.sourceType,
                latencyMs = measuredLatency,
                latencyTier = LiveStatusClassifier.classifyLatencyTier(measuredLatency),
                verificationStatus = verif,
                networkStatus = netStatus,
                liveStatus = live,
                favorite = v.favorite,
                lastTestedAt = v.lastTestedAt,
                createdAt = v.createdAt,
                notes = v.notes,
                isPolicyBlocked = isBlocked,
                vpnEntity = v
            )
        }

        return proxyEntries + vpnEntries
    }

    fun filterAndSort(
        entries: List<ServerLocationEntry>,
        searchQuery: String,
        availabilityFilter: ServerAvailabilityFilter,
        selectedProtocol: String,
        selectedCountry: String,
        selectedSource: String,
        sortMode: ServerSortMode
    ): List<ServerLocationEntry> {
        val q = searchQuery.trim().lowercase()
        val filtered = entries.filter { item ->
            val matchesQuery = q.isEmpty() ||
                item.countryName.lowercase().contains(q) ||
                item.countryCode.lowercase().contains(q) ||
                item.city.lowercase().contains(q) ||
                item.name.lowercase().contains(q) ||
                item.host.lowercase().contains(q) ||
                item.protocolRaw.lowercase().contains(q)
            val matchesAvailability = when (availabilityFilter) {
                ServerAvailabilityFilter.ALL -> true
                ServerAvailabilityFilter.ONLINE_ONLY ->
                    item.liveStatus == ServerLiveStatus.ONLINE || item.liveStatus == ServerLiveStatus.HIGH_LATENCY
                ServerAvailabilityFilter.OFFLINE_ONLY -> item.liveStatus == ServerLiveStatus.OFFLINE
                ServerAvailabilityFilter.FAVORITES -> item.favorite
            }
            val matchesProto = selectedProtocol == "ALL" || item.protocolRaw.equals(selectedProtocol, ignoreCase = true)
            val matchesCountry = selectedCountry == "ALL" || item.countryCode.equals(selectedCountry, ignoreCase = true)
            val matchesSource = selectedSource == "ALL" || item.sourceType == selectedSource
            matchesQuery && matchesAvailability && matchesProto && matchesCountry && matchesSource
        }

        return when (sortMode) {
            ServerSortMode.DEFAULT_ONLINE_PING -> filtered.sortedWith(
                compareBy<ServerLocationEntry>(
                    { statusRank(it.liveStatus) },
                    { it.latencyMs ?: Int.MAX_VALUE },
                    { -it.createdAt }
                )
            )
            ServerSortMode.LOWEST_PING -> filtered.sortedWith(
                compareBy<ServerLocationEntry>(
                    { if (it.latencyMs != null) 0 else 1 },
                    { it.latencyMs ?: Int.MAX_VALUE },
                    { statusRank(it.liveStatus) }
                )
            )
            ServerSortMode.HIGHEST_PING -> filtered.sortedWith(
                compareBy<ServerLocationEntry>(
                    { if (it.latencyMs != null) 0 else 1 },
                    { -(it.latencyMs ?: -1) },
                    { statusRank(it.liveStatus) }
                )
            )
            ServerSortMode.RECENTLY_ADDED -> filtered.sortedByDescending { it.createdAt }
        }
    }

    private fun statusRank(status: ServerLiveStatus): Int = when (status) {
        ServerLiveStatus.ONLINE -> 0
        ServerLiveStatus.HIGH_LATENCY -> 1
        ServerLiveStatus.TESTING -> 2
        ServerLiveStatus.UNKNOWN -> 3
        ServerLiveStatus.OFFLINE -> 4
    }

    fun formatCompactEndpoint(host: String, port: Int): String {
        val cleanHost = host.trim()
        val displayHost = if (cleanHost.length > 21) {
            "${cleanHost.take(11)}…${cleanHost.takeLast(7)}"
        } else {
            cleanHost
        }
        return "$displayHost:$port"
    }
}
