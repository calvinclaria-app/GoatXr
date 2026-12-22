package com.example.vpn

import android.net.IpPrefix
import android.net.VpnService
import android.os.Build
import com.example.mesh.MinecraftLanDiscovery
import java.net.InetAddress

/**
 * Android 13+ (API 33+) safe LAN exclusion helper for full-TUN VPN builders.
 *
 * Security & honesty rules:
 * - Never calls `allowBypass()`.
 * - Excludes RFC1918 / link-local IPv4 ranges and `fe80::/10` IPv6 link-local only when a
 *   catch-all route (e.g., `0.0.0.0/0` or `::/0`) is configured on the builder so same-Wi-Fi
 *   Minecraft LAN discovery keeps functioning without disrupting host-level VPN security.
 */
object VpnLanRouteHelper {
    const val IPV6_LINK_LOCAL_PREFIX = "fe80::/10"

    val EXCLUDED_LAN_PREFIXES_IPV4: List<String> = MinecraftLanDiscovery.LOCAL_RFC1918_PREFIXES

    fun parseCidrPair(cidr: String): Pair<String, Int>? {
        val parts = cidr.trim().split("/")
        if (parts.size != 2) return null
        val address = parts[0].trim()
        val prefixLen = parts[1].trim().toIntOrNull() ?: return null
        if (address.isBlank() || prefixLen < 0 || prefixLen > 128) return null
        if (!address.contains(":") && prefixLen > 32) return null
        return address to prefixLen
    }

    /**
     * Attempts to exclude RFC1918/link-local LAN subnets on API 33+ when catch-all routes are active.
     * Returns the list of CIDR strings that were successfully applied.
     */
    fun applyLanExclusionsIfSupported(
        builder: VpnService.Builder,
        sdkInt: Int = Build.VERSION.SDK_INT,
        hasCatchAllIpv4Route: Boolean,
        hasCatchAllIpv6Route: Boolean
    ): List<String> {
        if (sdkInt < Build.VERSION_CODES.TIRAMISU) return emptyList()
        val applied = mutableListOf<String>()

        if (hasCatchAllIpv4Route) {
            EXCLUDED_LAN_PREFIXES_IPV4.forEach { cidr ->
                val pair = parseCidrPair(cidr) ?: return@forEach
                val ok = runCatching {
                    val prefix = IpPrefix(InetAddress.getByName(pair.first), pair.second)
                    builder.excludeRoute(prefix)
                    true
                }.getOrDefault(false)
                if (ok) applied.add(cidr)
            }
        }

        if (hasCatchAllIpv6Route) {
            parseCidrPair(IPV6_LINK_LOCAL_PREFIX)?.let { pair ->
                val ok = runCatching {
                    val prefix = IpPrefix(InetAddress.getByName(pair.first), pair.second)
                    builder.excludeRoute(prefix)
                    true
                }.getOrDefault(false)
                if (ok) applied.add(IPV6_LINK_LOCAL_PREFIX)
            }
        }

        return applied
    }
}
