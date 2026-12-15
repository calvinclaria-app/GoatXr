package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.VpnProfileEntity
import com.example.data.model.ProtocolType
import com.example.data.model.VerificationStatus
import com.example.security.KeystoreCryptoManager
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.TurquoiseVivid
import com.example.ui.theme.VioletAura

enum class ProtocolCenterTab(val title: String) {
    VPN_ENGINES("VPN Engines"),
    PROXY_TYPES("Proxy Types"),
    TRANSPORT("Transport"),
    LEGACY("Legacy")
}

@Composable
fun ProtocolsScreen(
    vpnProfiles: List<VpnProfileEntity>,
    testingIds: Set<String>,
    onSaveVpnProfile: (String?, String, ProtocolType, String, Int, String, String, String) -> Unit,
    onDeleteVpnProfile: (String) -> Unit,
    onToggleVpnFavorite: (VpnProfileEntity) -> Unit,
    onTestVpnEndpoint: (VpnProfileEntity) -> Unit,
    onTryConnectVpn: (VpnProfileEntity) -> Unit,
    onNavigateToManualProxies: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = ProtocolCenterTab.entries

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            edgePadding = 12.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            tabs.forEachIndexed { index, tab ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = { Text(tab.title, modifier = Modifier.padding(horizontal = 4.dp)) }
                )
            }
        }

        when (tabs[selectedTab]) {
            ProtocolCenterTab.VPN_ENGINES -> VpnEnginesTab(
                profiles = vpnProfiles,
                testingIds = testingIds,
                onSave = onSaveVpnProfile,
                onDelete = onDeleteVpnProfile,
                onToggleFav = onToggleVpnFavorite,
                onTest = onTestVpnEndpoint,
                onTryConnect = onTryConnectVpn
            )
            ProtocolCenterTab.PROXY_TYPES -> ProxyTypesTab(onNavigateToManualProxies)
            ProtocolCenterTab.TRANSPORT -> TransportComparisonTab()
            ProtocolCenterTab.LEGACY -> LegacyProtocolsTab()
        }
    }
}

@Composable
private fun VpnEnginesTab(
    profiles: List<VpnProfileEntity>,
    testingIds: Set<String>,
    onSave: (String?, String, ProtocolType, String, Int, String, String, String) -> Unit,
    onDelete: (String) -> Unit,
    onToggleFav: (VpnProfileEntity) -> Unit,
    onTest: (VpnProfileEntity) -> Unit,
    onTryConnect: (VpnProfileEntity) -> Unit
) {
    var editing by remember { mutableStateOf<VpnProfileEntity?>(null) }
    var showDialog by remember { mutableStateOf(false) }

    val engines = listOf(
        ProtocolType.WIREGUARD to "Modern stateless UDP crypto tunnel (ChaCha20-Poly1305). Supports .conf import and TCP/UDP endpoint reachability probing.",
        ProtocolType.OPENVPN to "TLS-based VPN supporting .ovpn configs over UDP or TCP.",
        ProtocolType.SHADOWSOCKS to "Outline / Shadowsocks AEAD encrypted proxy protocol (ss://).",
        ProtocolType.V2RAY to "V2Ray core family (VLESS / VMess / Trojan) over TCP, WS, or gRPC."
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(
                modifier = Modifier.widthIn(max = 640.dp),
                highlightBorder = AmberWarn.copy(alpha = 0.45f)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = AmberWarn)
                    Spacer(Modifier.width(8.dp))
                    Text("Honest Engine Execution Status", style = MaterialTheme.typography.titleSmall, color = AmberWarn)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "GoatXr parses, encrypts, stores, and probes endpoints for WireGuard, OpenVPN, Outline/Shadowsocks, and V2Ray. Full in-app tunnel execution requires linking each native JNI core; GoatXr will never pretend a non-integrated VPN engine is connected.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = "Saved VPN Engine Configs",
                    subtitle = "${profiles.size} stored configs (Keystore-encrypted blobs)",
                    trailing = {
                        Button(
                            onClick = {
                                editing = null
                                showDialog = true
                            },
                            modifier = Modifier.testTag("add_vpn_profile_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Config")
                        }
                    }
                )
            }
        }

        items(engines, key = { it.first.name }) { (proto, desc) ->
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(proto.displayName, style = MaterialTheme.typography.titleSmall)
                    StatusBadge(text = "CONFIG + PROBE READY", color = VioletAura)
                }
                Spacer(Modifier.height(4.dp))
                Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        items(profiles, key = { it.id }) { vpn ->
            val status = enumValues<VerificationStatus>()
                .firstOrNull { it.name == vpn.verificationStatus } ?: VerificationStatus.UNCHECKED
            val isTesting = vpn.id in testingIds
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(vpn.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${vpn.protocol} • ${vpn.host}:${vpn.port} (${vpn.transport})",
                            style = MonoMetricStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { onToggleFav(vpn) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            if (vpn.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Favorite VPN config",
                            tint = if (vpn.favorite) AmberWarn else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusBadge(
                        text = status.label,
                        color = if (status == VerificationStatus.PORT_REACHABLE) EmeraldSafe else AmberWarn
                    )
                    if (vpn.latencyMs != null) {
                        StatusBadge(text = "${vpn.latencyMs} ms", color = CyanElectric)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row {
                        IconButton(onClick = {
                            editing = vpn
                            showDialog = true
                        }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit VPN config")
                        }
                        IconButton(onClick = { onDelete(vpn.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete VPN config", tint = CrimsonAlert)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onTest(vpn) }, enabled = !isTesting) {
                            if (isTesting) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            else Text("Probe Port")
                        }
                        Button(onClick = { onTryConnect(vpn) }) {
                            Text("Verify Engine")
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        ModernVpnConfigEditorDialog(
            initial = editing,
            onDismiss = { showDialog = false },
            onSave = { name, proto, host, port, transport, blob, notes ->
                onSave(editing?.id, name, proto, host, port, transport, blob, notes)
                showDialog = false
            }
        )
    }
}

@Composable
private fun ProxyTypesTab(onNavigateToManualProxies: () -> Unit) {
    val specs = listOf(
        Triple(
            "SOCKS5 (RFC 1928)",
            "TCP + Optional UDP • User/Pass or No Auth",
            "Integrated in GoatXr. Performs real greeting, authentication negotiation, and CONNECT verification before routing via VpnService."
        ),
        Triple(
            "HTTPS Proxy (TLS CONNECT)",
            "TCP Only • TLS Certificate Verified",
            "Integrated in GoatXr. Wraps proxy control and tunnel negotiation inside verified TLS with optional Basic Proxy-Authorization."
        ),
        Triple(
            "HTTP Proxy (CONNECT)",
            "TCP Only • Unencrypted Proxy Hop",
            "Integrated in GoatXr. Useful for local/development relays or TLS-to-origin traffic where proxy hop encryption is not required."
        ),
        Triple(
            "SOCKS4 (RFC / Legacy SOCKS)",
            "TCP Only • No UDP • User ID Auth",
            "Integrated in GoatXr for TCP-only compatibility. UDP traffic cannot traverse SOCKS4 and is explicitly marked unsupported."
        )
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = "Integrated Proxy Protocols",
                    subtitle = "All 4 proxy types have dedicated parsers, Keystore encryption, and live handshake probes",
                    trailing = {
                        Button(onClick = onNavigateToManualProxies) {
                            Text("Open Profiles")
                        }
                    }
                )
            }
        }
        items(specs, key = { it.first }) { (title, badges, detail) ->
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = CyanElectric)
                    Spacer(Modifier.width(8.dp))
                    Text(title, style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.height(6.dp))
                StatusBadge(text = badges, color = TurquoiseVivid)
                Spacer(Modifier.height(6.dp))
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun TransportComparisonTab() {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.SwapVert, contentDescription = null, tint = CyanElectric)
                    Spacer(Modifier.width(8.dp))
                    Text("TCP Transport", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Reliable, ordered stream delivery. Used by HTTP/HTTPS proxies, SOCKS4, SOCKS5 CONNECT, Telegram MTProto, and OpenVPN TCP fallback. Works reliably across restrictive firewalls on ports 443 and 80.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = TurquoiseVivid)
                    Spacer(Modifier.width(8.dp))
                    Text("UDP Transport", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Low-overhead datagram transport avoiding TCP-over-TCP meltdown. Preferred for WireGuard, OpenVPN UDP, QUIC/DNS queries, and SOCKS5 UDP Associate relays. Unavailable on SOCKS4 and HTTP/HTTPS CONNECT proxies.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LegacyProtocolsTab() {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(
                modifier = Modifier.widthIn(max = 640.dp),
                highlightBorder = CrimsonAlert.copy(alpha = 0.55f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = CrimsonAlert)
                        Spacer(Modifier.width(8.dp))
                        Text("PPTP (Point-to-Point Tunneling)", style = MaterialTheme.typography.titleMedium)
                    }
                    StatusBadge(text = "LEGACY / UNSAFE", color = CrimsonAlert)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Disabled in GoatXr. PPTP relies on MS-CHAPv2 and MPPE RC4, which are cryptographically broken and vulnerable to offline key recovery in minutes. Android 12+ has also removed native PPTP support.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Recommendation: Migrate legacy endpoints to WireGuard, OpenVPN, V2Ray, or an authenticated SOCKS5/HTTPS relay.",
                    style = MaterialTheme.typography.labelMedium,
                    color = EmeraldSafe
                )
            }
        }
    }
}
