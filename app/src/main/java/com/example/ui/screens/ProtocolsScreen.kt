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
import com.example.i18n.LocalGoatStrings
import com.example.i18n.localized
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
    val strings = LocalGoatStrings.current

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
                    text = { Text(tab.localized(strings), modifier = Modifier.padding(horizontal = 4.dp)) }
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
    val strings = LocalGoatStrings.current
    val isTr = strings.languageCode == "tr"
    var editing by remember { mutableStateOf<VpnProfileEntity?>(null) }
    var showDialog by remember { mutableStateOf(false) }

    val engines = if (isTr) {
        listOf(
            ProtocolType.WIREGUARD to "Modern durumsuz UDP şifreli tünel (ChaCha20-Poly1305). .conf içe aktarma ve TCP/UDP uç nokta erişim yoklaması destekler.",
            ProtocolType.OPENVPN to "UDP veya TCP üzerinden .ovpn yapılandırmalarını destekleyen TLS tabanlı VPN.",
            ProtocolType.SHADOWSOCKS to "Outline / Shadowsocks AEAD şifreli proxy protokolü (ss://).",
            ProtocolType.V2RAY to "TCP, WS veya gRPC üzerinden çalışan V2Ray çekirdek ailesi (VLESS / VMess / Trojan)."
        )
    } else {
        listOf(
            ProtocolType.WIREGUARD to "Modern stateless UDP crypto tunnel (ChaCha20-Poly1305). Supports .conf import and TCP/UDP endpoint reachability probing.",
            ProtocolType.OPENVPN to "TLS-based VPN supporting .ovpn configs over UDP or TCP.",
            ProtocolType.SHADOWSOCKS to "Outline / Shadowsocks AEAD encrypted proxy protocol (ss://).",
            ProtocolType.V2RAY to "V2Ray core family (VLESS / VMess / Trojan) over TCP, WS, or gRPC."
        )
    }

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
                    Text(strings.protoHonestTitle, style = MaterialTheme.typography.titleSmall, color = AmberWarn)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = strings.protoHonestBody,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = strings.protoSavedTitle,
                    subtitle = String.format(strings.protoSavedSubtitleFormat, profiles.size),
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
                            Text(strings.protoAddConfig)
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
                    StatusBadge(text = strings.protoConfigProbeReady, color = VioletAura)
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
                            contentDescription = strings.locFilterFavorites,
                            tint = if (vpn.favorite) AmberWarn else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusBadge(
                        text = status.localized(strings),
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
                            Icon(Icons.Rounded.Edit, contentDescription = strings.edit)
                        }
                        IconButton(onClick = { onDelete(vpn.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = strings.delete, tint = CrimsonAlert)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onTest(vpn) }, enabled = !isTesting) {
                            if (isTesting) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            else Text(strings.protoProbePort)
                        }
                        Button(onClick = { onTryConnect(vpn) }) {
                            Text(strings.protoVerifyEngine)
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
    val strings = LocalGoatStrings.current
    val isTr = strings.languageCode == "tr"
    val specs = if (isTr) {
        listOf(
            Triple(
                "SOCKS5 (RFC 1928)",
                "TCP + İsteğe Bağlı UDP • Kullanıcı/Parola veya Kimliksiz",
                "GoatXr içinde entegredir. VpnService üzerinden yönlendirmeden önce gerçek el sıkışma, kimlik doğrulama ve CONNECT doğrulaması yapar."
            ),
            Triple(
                "HTTPS Proxy (TLS CONNECT)",
                "Yalnızca TCP • TLS Sertifika Doğrulamalı",
                "GoatXr içinde entegredir. Proxy kontrolünü ve tünel bağlantısını doğrulanmış TLS içinde sarmalar; Basic Proxy-Authorization destekler."
            ),
            Triple(
                "HTTP Proxy (CONNECT)",
                "Yalnızca TCP • Şifresiz Proxy Atlama",
                "GoatXr içinde entegredir. Yerel/geliştirme aktarımları veya TLS uçtan uca trafiği için uygundur."
            ),
            Triple(
                "SOCKS4 (RFC / Eski SOCKS)",
                "Yalnızca TCP • UDP Yok • Kullanıcı Kimliği",
                "Yalnızca TCP uyumluluğu için entegredir. UDP trafiği SOCKS4 üzerinden iletilemez."
            )
        )
    } else {
        listOf(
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
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = strings.protoIntegratedTitle,
                    subtitle = strings.protoIntegratedSubtitle,
                    trailing = {
                        Button(onClick = onNavigateToManualProxies) {
                            Text(strings.protoOpenProfiles)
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
    val strings = LocalGoatStrings.current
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
                    Text(strings.protoTcpTitle, style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = strings.protoTcpDesc,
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
                    Text(strings.protoUdpTitle, style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = strings.protoUdpDesc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item {
            val isTr = strings.languageCode == "tr"
            GoatGlassCard(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .testTag("protocols_nat_traversal_card"),
                highlightBorder = AmberWarn.copy(alpha = 0.45f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isTr) "NAT Traversal / UDP Ulaşılabilirlik" else "NAT Traversal / UDP Reachability",
                        style = MaterialTheme.typography.titleMedium
                    )
                    StatusBadge(text = "TURN: NOT CONFIGURED", color = AmberWarn)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (isTr) {
                        "• STUN: Dış UDP eşlemesini ve NAT davranışını keşfetmek için kullanılır (harici uç nokta gerekir).\n" +
                            "• UDP Hole-Punching: Kısıtlı/simetrik NAT arkasında her zaman başarılı olmaz.\n" +
                            "• TURN / Relay: Gerçek kimlik doğrulamalı aktarım sunucusu yapılandırılmadı (NOT CONFIGURED).\n" +
                            "• Not: GoatXR Melissa sahte \"Proxy NAT\" protokolü üretmez; yalnızca gerçek ağ yeteneklerini raporlar."
                    } else {
                        "• STUN: Discovers external UDP mapping and NAT behavior (requires external endpoint).\n" +
                            "• UDP Hole-Punching: Not guaranteed behind strict or symmetric NATs.\n" +
                            "• TURN / Relay: No authenticated relay server is configured (NOT CONFIGURED).\n" +
                            "• Note: GoatXR Melissa does not invent a fake \"Proxy NAT\" protocol and only reports real capabilities."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LegacyProtocolsTab() {
    val strings = LocalGoatStrings.current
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
                        Text(strings.protoPptpTitle, style = MaterialTheme.typography.titleMedium)
                    }
                    StatusBadge(text = strings.protoLegacyBadge, color = CrimsonAlert)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = strings.protoPptpDesc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = strings.protoPptpRec,
                    style = MaterialTheme.typography.labelMedium,
                    color = EmeraldSafe
                )
            }
        }
    }
}
