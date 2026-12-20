package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.host.GoatHostBootReceiver
import com.example.host.GoatHostEngine
import com.example.host.GoatHostMode
import com.example.host.GoatHostService
import com.example.host.GoatHostStatus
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoatHostScreen(
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val tokens = LocalGoatTokens.current
    val config by GoatHostEngine.config.collectAsStateWithLifecycle()
    val snap by GoatHostEngine.snapshot.collectAsStateWithLifecycle()

    var showConsentDialog by remember { mutableStateOf(false) }
    var inviteLabel by remember { mutableStateOf("Arkadaş Cihazı") }
    var relayUrlInput by remember(config.remoteRelayUrl) { mutableStateOf(config.remoteRelayUrl) }

    val running = snap.status == GoatHostStatus.RUNNING_LOCAL
    val statusColor = when (snap.status) {
        GoatHostStatus.RUNNING_LOCAL -> EmeraldSafe
        GoatHostStatus.STARTING -> CyanElectric
        GoatHostStatus.RELAY_UNCONFIGURED -> AmberWarn
        GoatHostStatus.ERROR -> CrimsonAlert
        GoatHostStatus.STOPPED -> tokens.cardSecondaryContentColor
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("goat_host_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(
                modifier = Modifier.widthIn(max = 640.dp),
                highlightBorder = statusColor.copy(alpha = 0.55f)
            ) {
                SectionHeader(
                    title = "Goat Host Mode",
                    subtitle = "Cihazınızı yetkilendirilmiş özel proxy/röle sunucusu yapın.",
                    trailing = { StatusBadge(text = snap.status.labelTr, color = statusColor) }
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Yerel Uç Nokta: ${snap.endpointLabel}",
                    style = MonoMetricStyle,
                    color = CyanElectric
                )
                Text(
                    text = "Röle: ${snap.relayStatusTr}",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.cardSecondaryContentColor
                )
                Text(
                    text = snap.publicAccessNoteTr,
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberWarn
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!running) {
                        Button(
                            onClick = {
                                if (!config.consentAccepted) {
                                    showConsentDialog = true
                                } else {
                                    GoatHostService.start(context)
                                    onShowMessage("Goat Host başlatılıyor...")
                                }
                            },
                            modifier = Modifier.testTag("host_start_button")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Başlat")
                        }
                    } else {
                        Button(
                            onClick = {
                                GoatHostService.stop(context)
                                onShowMessage("Goat Host durduruldu.")
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                            modifier = Modifier.testTag("host_stop_button")
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Durdur")
                        }
                        OutlinedButton(onClick = {
                            val res = GoatHostEngine.restart()
                            onShowMessage(if (res.isSuccess) "Sunucu yeniden başlatıldı." else res.exceptionOrNull()?.message ?: "Hata")
                        }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Yeniden Başlat")
                        }
                    }
                    OutlinedButton(onClick = {
                        val json = GoatHostEngine.exportRedactedDiagnosticsJson()
                        clipboard.setText(AnnotatedString(json))
                        onShowMessage("Maskelenmiş tanılama JSON kopyalandı.")
                    }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Tanılamayı Dışa Aktar")
                    }
                }
                if (snap.lastError != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(snap.lastError.orEmpty(), style = MaterialTheme.typography.bodySmall, color = CrimsonAlert)
                }
            }
        }

        // Stats card
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HostStat("Aktif Oturum", "${snap.activeSessions}/${config.maxConcurrentClients}", CyanElectric)
                    HostStat("Toplam Bağlantı", "${snap.totalConnections}", EmeraldSafe)
                    HostStat("Reddedilen", "${snap.rejectedConnections}", if (snap.rejectedConnections > 0) AmberWarn else tokens.cardSecondaryContentColor)
                    HostStat("Yükleme", formatHostBytes(snap.bytesUploaded), VioletAura)
                    HostStat("İndirme", formatHostBytes(snap.bytesDownloaded), CyanElectric)
                }
            }
        }

        // Mode & safety settings
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Text("Çalışma Modu", style = MaterialTheme.typography.titleSmall, color = tokens.cardContentColor)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GoatHostMode.entries.forEach { mode ->
                        FilterChip(
                            selected = config.mode == mode,
                            onClick = { GoatHostEngine.updateConfig { it.copy(mode = mode) } },
                            label = { Text(mode.labelTr) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(config.mode.descTr, style = MaterialTheme.typography.bodySmall, color = tokens.cardSecondaryContentColor)
                if (config.mode == GoatHostMode.SECURE_REMOTE_RELAY) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = relayUrlInput,
                        onValueChange = {
                            relayUrlInput = it
                            GoatHostEngine.updateConfig { c -> c.copy(remoteRelayUrl = it.trim()) }
                        },
                        label = { Text("Uzak Röle URL (HTTPS/WSS)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Telefon yeniden başlatıldığında sunucuyu başlat.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = config.autoStartOnBoot,
                        onCheckedChange = { enabled ->
                            GoatHostEngine.updateConfig { it.copy(autoStartOnBoot = enabled) }
                            GoatHostBootReceiver.persistOptIn(context, enabled, config.consentAccepted)
                        }
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "İzin verilen hedef portlar: ${config.allowedDestinationPorts.sorted().joinToString(", ")} • Limit: ${config.bandwidthLimitKbps} kbps",
                    style = MonoMetricStyle,
                    color = tokens.cardSecondaryContentColor
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = CyanElectric, modifier = Modifier.size(16.dp))
                    Text(
                        text = snap.compatibilityNoteTr,
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.cardSecondaryContentColor
                    )
                }
            }
        }

        // Invitation generator
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = "Yetkili İstemci Davetiyesi",
                    subtitle = "Tek kullanımlık süreli eşleştirme kodu (anonim açık proxy yasaktır)."
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = inviteLabel,
                        onValueChange = { inviteLabel = it },
                        label = { Text("İstemci Etiketi") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val grant = GoatHostEngine.generateOneTimeInvitation(inviteLabel)
                            clipboard.setText(AnnotatedString(grant.pairingCode))
                            onShowMessage("Eşleştirme kodu oluşturuldu ve kopyalandı: ${grant.peerId}")
                        },
                        modifier = Modifier.testTag("host_create_invite_button")
                    ) {
                        Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Oluştur")
                    }
                }
            }
        }

        items(snap.clients, key = { it.peerId }) { client ->
            val valid = client.isValidAt(System.currentTimeMillis())
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    androidx.compose.foundation.layout.Column(modifier = Modifier.weight(1f)) {
                        Text("${client.label} (${client.peerId})", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Kod: ${client.pairingCode} • ${formatHostBytes(client.bytesTransferred)}",
                            style = MonoMetricStyle,
                            color = if (valid) CyanElectric else CrimsonAlert
                        )
                    }
                    StatusBadge(
                        text = when {
                            client.revoked -> "İptal Edildi"
                            valid -> "Aktif"
                            else -> "Süresi Doldu"
                        },
                        color = if (valid) EmeraldSafe else CrimsonAlert
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        clipboard.setText(AnnotatedString(client.pairingCode))
                        onShowMessage("Kod kopyalandı.")
                    }) { Text("Kodu Kopyala") }
                    if (!client.revoked) {
                        OutlinedButton(onClick = { GoatHostEngine.revokeClient(client.peerId) }) {
                            Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("İptal Et")
                        }
                    }
                    IconButton(onClick = { GoatHostEngine.removeClient(client.peerId) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Sil", tint = CrimsonAlert)
                    }
                }
            }
        }

        if (snap.logs.isNotEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text("Sunucu Kayıtları (Maskelenmiş)", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    snap.logs.takeLast(12).reversed().forEach { log ->
                        Text(
                            text = "[${log.level}] ${log.message}",
                            style = MonoMetricStyle,
                            color = when (log.level) {
                                "ERROR" -> CrimsonAlert
                                "WARN" -> AmberWarn
                                else -> tokens.cardSecondaryContentColor
                            }
                        )
                    }
                }
            }
        }
    }

    if (showConsentDialog) {
        AlertDialog(
            onDismissRequest = { showConsentDialog = false },
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = AmberWarn) },
            title = { Text("Ağ Paylaşımı ve Güvenlik Onayı") },
            text = {
                Text(
                    "• İnternet bağlantınız yalnızca onayladığınız istemcilerle paylaşılır.\n" +
                        "• Uzak istemciler mobil/Wi-Fi kotanızı tüketebilir.\n" +
                        "• Dış hedefler cihazınızın çıkış IP adresini görebilir.\n" +
                        "• Açık anonim proxy asla başlatılmaz; kimlik doğrulama ve port kısıtları etkindir.\n" +
                        "• Ağınızın ve yetkilendirdiğiniz kullanıcıların sorumluluğu size aittir."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showConsentDialog = false
                    GoatHostEngine.updateConfig { it.copy(consentAccepted = true) }
                    GoatHostBootReceiver.persistOptIn(context, config.autoStartOnBoot, true)
                    GoatHostService.start(context)
                }) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Kabul Et ve Başlat")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConsentDialog = false }) { Text("İptal") }
            }
        )
    }
}

@Composable
private fun HostStat(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.layout.Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = LocalGoatTokens.current.cardSecondaryContentColor)
        Text(value, style = MonoMetricStyle.copy(fontWeight = FontWeight.Bold), color = color)
    }
}

private fun formatHostBytes(bytes: Long): String = when {
    bytes >= 1_048_576L -> String.format("%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024L -> String.format("%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}
