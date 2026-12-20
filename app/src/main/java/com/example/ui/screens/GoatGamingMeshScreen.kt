package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mesh.GoatGamingMesh
import com.example.mesh.MeshRoutePreference
import com.example.mesh.MeshTransportType
import com.example.ui.components.CountryFlag
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.LocalGoatTokens
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.VioletAura
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoatGamingMeshScreen(
    onShowMessage: (String) -> Unit
) {
    val tokens = LocalGoatTokens.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val state by GoatGamingMesh.state.collectAsStateWithLifecycle()

    var roomNameInput by remember { mutableStateOf("Arkadaşlar Oyun Odası") }
    var peerNameInput by remember { mutableStateOf("") }
    var peerCodeInput by remember { mutableStateOf("") }
    var peerHostInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("goat_gaming_mesh_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Honest VpnService slot warning
        item {
            GoatGlassCard(
                modifier = Modifier.widthIn(max = 640.dp),
                highlightBorder = AmberWarn.copy(alpha = 0.45f)
            ) {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = AmberWarn, modifier = Modifier.size(18.dp))
                    Text(
                        text = state.vpnSlotNoteTr,
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.cardSecondaryContentColor
                    )
                }
            }
        }

        if (!state.active) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    SectionHeader(
                        title = "Goat Gaming Mesh",
                        subtitle = "Yetkili arkadaşlar için özel sanal oyun ağı.",
                        trailing = { Icon(Icons.Rounded.SportsEsports, contentDescription = null, tint = CyanElectric) }
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = roomNameInput,
                        onValueChange = { roomNameInput = it },
                        label = { Text("Oda Adı") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Oyun Profili", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        GoatGamingMesh.builtInGameProfiles.forEach { game ->
                            FilterChip(
                                selected = state.selectedGame.id == game.id,
                                onClick = { GoatGamingMesh.selectGameProfile(game) },
                                label = { Text("${game.name} (:${game.defaultPort})") }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(state.selectedGame.discoveryNoteTr, style = MaterialTheme.typography.labelSmall, color = tokens.cardSecondaryContentColor)
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            GoatGamingMesh.createRoom(roomNameInput, state.selectedGame)
                            onShowMessage("Özel oyun odası oluşturuldu.")
                        },
                        modifier = Modifier.testTag("mesh_create_room_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Oda Oluştur")
                    }
                }
            }
        } else {
            item {
                GoatGlassCard(
                    modifier = Modifier.widthIn(max = 640.dp),
                    highlightBorder = EmeraldSafe.copy(alpha = 0.5f)
                ) {
                    SectionHeader(
                        title = state.roomName,
                        subtitle = "Sanal IP: ${state.localVirtualIp} • ${state.selectedGame.name}",
                        trailing = { StatusBadge(text = "Özel Oda", color = EmeraldSafe) }
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("Davet Kodu: ${state.inviteCode}", style = MonoMetricStyle, color = CyanElectric)
                    Text(
                        "Doğrudan bağlantı adresi: ${state.localVirtualIp}:${state.selectedGame.defaultPort} (${state.selectedGame.protocolLabel})",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.cardSecondaryContentColor
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = {
                            clipboard.setText(AnnotatedString(state.inviteCode))
                            onShowMessage("Davet kodu kopyalandı.")
                        }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Kopyala")
                        }
                        OutlinedButton(onClick = { GoatGamingMesh.refreshInviteCode() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Kodu Yenile")
                        }
                        Button(
                            onClick = { GoatGamingMesh.disconnectRoom() },
                            colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert)
                        ) { Text("Odadan Ayrıl") }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Rota Tercihi", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        MeshRoutePreference.entries.forEach { pref ->
                            FilterChip(
                                selected = state.routePreference == pref,
                                onClick = { GoatGamingMesh.setRoutePreference(pref) },
                                label = { Text(pref.labelTr) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Yerel ağ cihazlarını izole et (Varsayılan açık)", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Switch(checked = state.lanIsolationEnabled, onCheckedChange = { GoatGamingMesh.setLanIsolation(it) })
                    }
                }
            }

            // Add peer (pairing check)
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text("Katılımcı Eşleştir", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = peerNameInput,
                        onValueChange = { peerNameInput = it },
                        label = { Text("Oyuncu Adı") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = peerCodeInput,
                        onValueChange = { peerCodeInput = it },
                        label = { Text("Davet Kodu") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = peerHostInput,
                        onValueChange = { peerHostInput = it },
                        label = { Text("Eş Uç Nokta Adresi (isteğe bağlı)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = {
                        val res = GoatGamingMesh.addPendingPeer(
                            displayName = peerNameInput,
                            inviteCodeProvided = peerCodeInput,
                            endpointHost = peerHostInput,
                            endpointPort = state.selectedGame.defaultPort
                        )
                        res.onSuccess {
                            peerNameInput = ""
                            peerCodeInput = ""
                            peerHostInput = ""
                            onShowMessage("${it.displayName} onay listesine eklendi.")
                        }.onFailure {
                            onShowMessage(it.message ?: "Eşleştirme başarısız.")
                        }
                    }) { Text("Eşleştirme İsteği Ekle") }
                }
            }

            items(state.peers, key = { it.peerId }) { peer ->
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CountryFlag(countryCode = peer.countryCode, size = 28.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(peer.displayName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${peer.virtualIp} • ${peer.transportType.labelTr}" +
                                    (peer.measuredRttMs?.let { " • $it ms (ağ)" } ?: " • ölçülmedi"),
                                style = MonoMetricStyle,
                                color = tokens.cardSecondaryContentColor
                            )
                        }
                        StatusBadge(
                            text = if (peer.approved) "Onaylı" else "Onay Bekliyor",
                            color = if (peer.approved) EmeraldSafe else AmberWarn
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!peer.approved) {
                            OutlinedButton(onClick = { GoatGamingMesh.approvePeer(peer.peerId) }) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Onayla")
                            }
                        }
                        OutlinedButton(onClick = {
                            scope.launch {
                                GoatGamingMesh.probePeerReachability(peer.peerId)
                            }
                        }) { Text("Erişim Testi") }
                        IconButton(onClick = { GoatGamingMesh.removeOrRevokePeer(peer.peerId) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Çıkar", tint = CrimsonAlert)
                        }
                    }
                }
            }
        }
    }
}
