package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mesh.LanPortServerManager
import com.example.mesh.LanTransportMode
import com.example.mesh.SupportedGameEdition
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.MonoMetricStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LanPortServerScreen(
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val hostState by LanPortServerManager.hostState.collectAsStateWithLifecycle()
    val joinState by LanPortServerManager.joinState.collectAsStateWithLifecycle()

    var modeTab by remember { mutableStateOf(0) } // 0 = Host, 1 = Join
    var nickname by remember { mutableStateOf(hostState.hostNickname) }
    var serverVersion by remember { mutableStateOf(hostState.serverVersion) }
    var tcpPortText by remember(hostState.selectedGame) { mutableStateOf(hostState.tcpSignalingPort.toString()) }
    var udpPortText by remember(hostState.selectedGame) { mutableStateOf(hostState.udpGameplayPort.toString()) }
    var udpEndText by remember(hostState.selectedGame) { mutableStateOf(hostState.udpRangeEnd.toString()) }
    var maxPlayersText by remember { mutableStateOf(hostState.maxPlayers.toString()) }
    var relayUrl by remember { mutableStateOf(hostState.relayBackendUrl) }
    var selectedTransport by remember(hostState.selectedGame) { mutableStateOf(hostState.transport) }

    var joinCode by remember { mutableStateOf("") }
    var joinHost by remember { mutableStateOf("10.77.0.1") }
    var joinPort by remember { mutableStateOf("19132") }

    fun copyText(label: String, value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, value))
        onShowMessage("$label kopyalandı.")
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lan, contentDescription = null, tint = CyanElectric)
                    Spacer(Modifier.width(8.dp))
                    Text("GOAT LAN Port Server", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    StatusBadge(
                        text = if (hostState.active) "HOST HAZIR" else "KAPALI",
                        color = if (hostState.active) EmeraldSafe else AmberWarn
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = LanPortServerManager.CGNAT_AND_RELAY_DISCLOSURE_TR,
                    style = MaterialTheme.typography.bodySmall,
                    color = AmberWarn
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = LanPortServerManager.ANDROID_VPN_SLOT_NOTE_TR,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = modeTab == 0,
                        onClick = { modeTab = 0 },
                        label = { Text("Host Modu (Oturum Aç)") },
                        modifier = Modifier.testTag("lan_mode_host_chip")
                    )
                    FilterChip(
                        selected = modeTab == 1,
                        onClick = { modeTab = 1 },
                        label = { Text("Katıl (Join Server)") },
                        modifier = Modifier.testTag("lan_mode_join_chip")
                    )
                }
            }
        }

        if (modeTab == 0) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.SportsEsports, contentDescription = null, tint = CyanElectric)
                        Spacer(Modifier.width(8.dp))
                        Text("Desteklenen Oyun Kataloğu", style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LanPortServerManager.curatedCatalogue.forEach { game ->
                            FilterChip(
                                selected = hostState.selectedGame.edition == game.edition,
                                onClick = { LanPortServerManager.selectGame(game) },
                                label = { Text(game.displayName) },
                                modifier = Modifier.testTag("lan_game_${game.edition.id}")
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = hostState.selectedGame.limitationNoteTr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = nickname,
                        onValueChange = { nickname = it },
                        label = { Text("Host Rumuzu") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    if (hostState.selectedGame.edition == SupportedGameEdition.MINECRAFT_BEDROCK) {
                        OutlinedTextField(
                            value = serverVersion,
                            onValueChange = { serverVersion = it },
                            label = { Text("Minecraft Bedrock Sürümü") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LanTransportMode.entries.forEach { mode ->
                            FilterChip(
                                selected = selectedTransport == mode,
                                onClick = { selectedTransport = mode },
                                label = { Text(mode.labelTr) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = tcpPortText,
                            onValueChange = { tcpPortText = it.filter(Char::isDigit).take(5) },
                            label = { Text("TCP Port") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = udpPortText,
                            onValueChange = { udpPortText = it.filter(Char::isDigit).take(5) },
                            label = { Text("UDP Port") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = udpEndText,
                            onValueChange = { udpEndText = it.filter(Char::isDigit).take(5) },
                            label = { Text("UDP Son") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = maxPlayersText,
                            onValueChange = { maxPlayersText = it.filter(Char::isDigit).take(2) },
                            label = { Text("Maks. Oyuncu") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = relayUrl,
                            onValueChange = { relayUrl = it },
                            label = { Text("Röle HTTPS/WSS (ops.)") },
                            singleLine = true,
                            modifier = Modifier.weight(2f)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!hostState.active) {
                            Button(
                                onClick = {
                                    LanPortServerManager.startHostSession(
                                        hostNickname = nickname,
                                        transport = selectedTransport,
                                        tcpPort = tcpPortText.toIntOrNull() ?: 0,
                                        udpPort = udpPortText.toIntOrNull() ?: 0,
                                        udpRangeEnd = udpEndText.toIntOrNull() ?: 0,
                                        maxPlayers = maxPlayersText.toIntOrNull() ?: 4,
                                        serverVersion = serverVersion,
                                        relayUrl = relayUrl
                                    ).onSuccess {
                                        onShowMessage("Özel LAN Port Server oturumu oluşturuldu.")
                                    }.onFailure { err ->
                                        onShowMessage(err.message ?: "Oturum başlatılamadı.")
                                    }
                                },
                                modifier = Modifier.testTag("lan_start_host_button")
                            ) { Text("Host Oturumunu Başlat") }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    LanPortServerManager.stopHostSession()
                                    onShowMessage("Host oturumu durduruldu.")
                                },
                                modifier = Modifier.testTag("lan_stop_host_button")
                            ) { Text("Host Oturumunu Durdur") }
                        }
                    }

                    if (hostState.active) {
                        Spacer(Modifier.height(10.dp))
                        val shareAddr = LanPortServerManager.formatShareAddress(hostState)
                        Text("Oyun: ${hostState.selectedGame.displayName}", style = MaterialTheme.typography.bodySmall)
                        Text("Özel Adres: $shareAddr", style = MonoMetricStyle, color = EmeraldSafe)
                        Text("Davet Kodu: ${hostState.inviteCode}", style = MonoMetricStyle, color = CyanElectric)
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { copyText("Davet Kodu", hostState.inviteCode) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Davet Kodunu Kopyala")
                            }
                            OutlinedButton(onClick = { copyText("Oyun Adresi", shareAddr) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Adresi Kopyala")
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = hostState.statusNoteTr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text("Özel Oyun Ağına Katıl", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = joinCode,
                        onValueChange = { joinCode = it },
                        label = { Text("Davet Kodu (ör. GL-XXXX-XXXX)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("lan_join_code_input")
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = joinHost,
                            onValueChange = { joinHost = it },
                            label = { Text("Eş Sanal IP / Adres") },
                            singleLine = true,
                            modifier = Modifier.weight(2f)
                        )
                        OutlinedTextField(
                            value = joinPort,
                            onValueChange = { joinPort = it.filter(Char::isDigit).take(5) },
                            label = { Text("Port") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            LanPortServerManager.submitJoinRequest(
                                inviteCode = joinCode,
                                peerHost = joinHost,
                                peerPort = joinPort.toIntOrNull() ?: 0
                            ).onSuccess {
                                onShowMessage(it.statusNoteTr)
                            }.onFailure { err ->
                                onShowMessage(err.message ?: "Katılım bilgisi doğrulanamadı.")
                            }
                        },
                        modifier = Modifier.testTag("lan_join_submit_button")
                    ) { Text("Eş Kimliğini Doğrula & Katıl") }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Bağlantı Türü: ${joinState.connectionTypeTr}\n" +
                            "Host: ${joinState.hostNickname.ifBlank { "—" }} • Oyun: ${joinState.gameName.ifBlank { "—" }}\n" +
                            "Adres: ${joinState.virtualIp.ifBlank { "—" }}:${joinState.portLabel.ifBlank { "—" }} (${joinState.transport.labelTr})",
                        style = MonoMetricStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = joinState.statusNoteTr,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (joinState.peerIdentityVerified) EmeraldSafe else AmberWarn
                    )
                }
            }
        }
    }
}
