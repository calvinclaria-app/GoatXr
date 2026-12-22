package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mesh.DiagnosticStepStatus
import com.example.mesh.LanBridgeConnectionMode
import com.example.mesh.LanPortServerManager
import com.example.mesh.LanRoomVisibility
import com.example.mesh.LanTransportMode
import com.example.mesh.MinecraftLanDiscovery
import com.example.mesh.SupportedGameEdition
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.MonoMetricStyle
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LanPortServerScreen(
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hostState by LanPortServerManager.hostState.collectAsStateWithLifecycle()
    val joinState by LanPortServerManager.joinState.collectAsStateWithLifecycle()

    var modeTab by remember { mutableStateOf(0) } // 0 = Sunucu Oluştur, 1 = Sunucuya Katıl
    var nickname by remember { mutableStateOf(hostState.hostNickname) }
    var serverVersion by remember { mutableStateOf(hostState.serverVersion) }
    var tcpPortText by remember(hostState.selectedGame) { mutableStateOf(hostState.tcpSignalingPort.toString()) }
    var udpPortText by remember(hostState.selectedGame) { mutableStateOf(hostState.udpGameplayPort.toString()) }
    var udpEndText by remember(hostState.selectedGame) { mutableStateOf(hostState.udpRangeEnd.toString()) }
    var maxPlayersText by remember { mutableStateOf(hostState.maxPlayers.toString()) }
    var relayUrl by remember { mutableStateOf(hostState.relayBackendUrl) }
    var selectedTransport by remember(hostState.selectedGame) { mutableStateOf(hostState.transport) }
    var isProbingPort by remember { mutableStateOf(false) }

    var joinCode by remember { mutableStateOf("") }
    var joinHost by remember { mutableStateOf(LanPortServerManager.detectLocalLanIp().ifBlank { "10.77.0.1" }) }
    var joinPort by remember { mutableStateOf("19132") }
    var bdsPropsText by remember { mutableStateOf("") }
    val localSubnet = remember { MinecraftLanDiscovery.detectLocalSubnetInfo() }
    val worldChecklist = remember(hostState, localSubnet) {
        MinecraftLanDiscovery.buildWorldLoadChecklist(config = hostState, subnet = localSubnet)
    }

    fun copyText(label: String, value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, value))
        onShowMessage("$label kopyalandı.")
    }

    fun shareInvite(shareText: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            context.startActivity(Intent.createChooser(intent, "Oda Bilgisini Paylaş"))
        }.onFailure {
            copyText("Oda Bilgisi", shareText)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lan, contentDescription = null, tint = CyanElectric)
                    Spacer(Modifier.width(8.dp))
                    Text("GOATXR GAME BRIDGE", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    StatusBadge(
                        text = when {
                            hostState.connectionMode == LanBridgeConnectionMode.GOATXR_RELAY && hostState.relayBackendUrl.isBlank() -> "NOT CONFIGURED"
                            hostState.active && hostState.listenerVerified -> "TCP DOĞRULANDI"
                            hostState.active -> "HAZIR • UDP TEST BEKLİYOR"
                            else -> "KAPALI"
                        },
                        color = when {
                            hostState.connectionMode == LanBridgeConnectionMode.GOATXR_RELAY && hostState.relayBackendUrl.isBlank() -> AmberWarn
                            hostState.active && hostState.listenerVerified -> EmeraldSafe
                            hostState.active -> CyanElectric
                            else -> AmberWarn
                        }
                    )
                }
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = modeTab == 0,
                        onClick = { modeTab = 0 },
                        label = { Text("Sunucu Oluştur") },
                        modifier = Modifier.testTag("lan_mode_host_chip")
                    )
                    FilterChip(
                        selected = modeTab == 1,
                        onClick = { modeTab = 1 },
                        label = { Text("Sunucuya Katıl") },
                        modifier = Modifier.testTag("lan_mode_join_chip")
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = LanPortServerManager.SANDBOX_AND_VPN_NOTE_TR,
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberWarn
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = LanPortServerManager.CGNAT_AND_RELAY_DISCLOSURE_TR,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (modeTab == 0) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.SportsEsports, contentDescription = null, tint = CyanElectric)
                        Spacer(Modifier.width(8.dp))
                        Text("Oyun & Bağlantı Modu", style = MaterialTheme.typography.titleSmall)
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
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = hostState.selectedGame.limitationNoteTr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LanBridgeConnectionMode.entries.forEach { mode ->
                            FilterChip(
                                selected = hostState.connectionMode == mode,
                                onClick = { LanPortServerManager.selectConnectionMode(mode) },
                                label = { Text(mode.labelTr) }
                            )
                        }
                    }
                    Text(
                        text = hostState.connectionMode.subtitleTr,
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanElectric
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = nickname,
                            onValueChange = { nickname = it },
                            label = { Text("Host Rumuzu") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = maxPlayersText,
                            onValueChange = { maxPlayersText = it.filter(Char::isDigit).take(2) },
                            label = { Text("Maks. Oyuncu") },
                            singleLine = true,
                            modifier = Modifier.weight(0.7f)
                        )
                    }
                    if (hostState.selectedGame.edition == SupportedGameEdition.MINECRAFT_BEDROCK) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = serverVersion,
                            onValueChange = { serverVersion = it },
                            label = { Text("Minecraft Bedrock Sürümü") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LanTransportMode.entries.forEach { mode ->
                            FilterChip(
                                selected = selectedTransport == mode,
                                onClick = { selectedTransport = mode },
                                label = { Text(mode.labelTr) }
                            )
                        }
                        LanRoomVisibility.entries.forEach { vis ->
                            FilterChip(
                                selected = hostState.visibility == vis,
                                onClick = { LanPortServerManager.selectVisibility(vis) },
                                label = { Text(vis.labelTr) }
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
                    OutlinedTextField(
                        value = relayUrl,
                        onValueChange = { relayUrl = it },
                        label = { Text("GoatXR Relay HTTPS/WSS Adresi (opsiyonel)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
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
                                        maxPlayers = maxPlayersText.toIntOrNull() ?: 8,
                                        serverVersion = serverVersion,
                                        relayUrl = relayUrl
                                    ).onSuccess {
                                        onShowMessage("GOATXR oda oluşturuldu (${it.sessionId}).")
                                    }.onFailure { err ->
                                        onShowMessage(err.message ?: "Oturum başlatılamadı.")
                                    }
                                },
                                modifier = Modifier.testTag("lan_start_host_button")
                            ) { Text("Sunucuyu Başlat") }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    val portToTest = hostState.tcpSignalingPort.takeIf { it > 0 } ?: hostState.udpGameplayPort
                                    isProbingPort = true
                                    scope.launch {
                                        val res = LanPortServerManager.probeLocalPortListening(
                                            host = hostState.detectedLanIp.ifBlank { "127.0.0.1" },
                                            port = portToTest
                                        )
                                        LanPortServerManager.updateProbeResult(res)
                                        isProbingPort = false
                                        onShowMessage(res.detailTr)
                                    }
                                },
                                enabled = !isProbingPort,
                                modifier = Modifier.testTag("lan_probe_port_button")
                            ) {
                                if (isProbingPort) {
                                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(Modifier.width(4.dp))
                                Text("Portu Doğrula")
                            }
                            OutlinedButton(
                                onClick = {
                                    LanPortServerManager.stopHostSession()
                                    onShowMessage("Sunucu kapatıldı ve oturum tokenı temizlendi.")
                                },
                                modifier = Modifier.testTag("lan_stop_host_button")
                            ) { Text("Sunucuyu Kapat") }
                        }
                    }

                    if (hostState.active) {
                        Spacer(Modifier.height(10.dp))
                        val shareAddr = LanPortServerManager.formatShareAddress(hostState)
                        val sharePayload = "GOATXR ROOM ${hostState.sessionId}\nHost: ${hostState.hostNickname}\nOyun: ${hostState.selectedGame.displayName}\nAdres: $shareAddr\nDavet: ${hostState.inviteCode}"
                        Text(
                            text = "Room ID: ${hostState.sessionId} • ${hostState.selectedGame.displayName}\n" +
                                "Adres: $shareAddr\n" +
                                "Davet Kodu: ${hostState.inviteCode}\n" +
                                "Gerçek Ping: ${hostState.measuredPingMs?.let { "$it ms" } ?: "Ölçülmedi"} • Maks.: ${hostState.maxPlayers}",
                            style = MonoMetricStyle,
                            color = if (hostState.listenerVerified) EmeraldSafe else CyanElectric
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { copyText("Oyun Adresi", shareAddr) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Adresi Kopyala")
                            }
                            OutlinedButton(onClick = { shareInvite(sharePayload) }) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Bağlantıyı Paylaş")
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
                    Text("Sunucuya Katıl (Join Room)", style = MaterialTheme.typography.titleSmall)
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
                            label = { Text("Host IP / Adres") },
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
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Text("Aynı Wi-Fi LAN & Bedrock (BDS server.properties)", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (localSubnet != null) {
                        "Aktif alt ağ: ${localSubnet.interfaceName} • ${localSubnet.ipv4Address}/${localSubnet.prefixLength} (Davet kodu gerekmez)."
                    } else {
                        "Aktif Wi-Fi alt ağı tespit edilemedi."
                    },
                    style = MonoMetricStyle,
                    color = CyanElectric
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = MinecraftLanDiscovery.AP_ISOLATION_WARNING_TR,
                    style = MaterialTheme.typography.bodySmall,
                    color = AmberWarn
                )
                if (hostState.selectedGame.edition == SupportedGameEdition.MINECRAFT_BEDROCK) {
                    Spacer(Modifier.height(8.dp))
                    val era = MinecraftLanDiscovery.detectBedrockTransport(serverVersion)
                    Text(
                        text = "Aktarım Sürümü: ${era.labelTr} — ${era.noteTr}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = bdsPropsText,
                        onValueChange = { bdsPropsText = it },
                        label = { Text("BDS server.properties yapıştır (server-port / server-udp-ports)") },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth().testTag("bds_properties_input")
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            val parsed = MinecraftLanDiscovery.parseBdsServerProperties(bdsPropsText)
                            if (parsed.serverPort == null && parsed.udpRangeStart == null) {
                                onShowMessage("Geçerli server-port veya server-udp-ports bulunamadı.")
                            } else {
                                LanPortServerManager.applyBdsProperties(parsed)
                                parsed.serverPort?.let { tcpPortText = it.toString() }
                                parsed.udpRangeStart?.let { udpPortText = it.toString() }
                                parsed.udpRangeEnd?.let { udpEndText = it.toString() }
                                onShowMessage("BDS port ayarları güncellendi.")
                            }
                        },
                        modifier = Modifier.testTag("bds_apply_properties_button")
                    ) { Text("Portları Uygula") }
                }
            }
        }

        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Text("10 Adımlı Dünya Yükleme Tanı Akışı", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                worldChecklist.forEach { step ->
                    val color = when (step.status) {
                        DiagnosticStepStatus.PASS -> EmeraldSafe
                        DiagnosticStepStatus.WARN -> AmberWarn
                        DiagnosticStepStatus.FAIL -> AmberWarn
                        DiagnosticStepStatus.PENDING -> CyanElectric
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${step.order}. ${step.titleTr}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = step.detailTr,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        StatusBadge(text = step.status.badge, color = color)
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}
