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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.ServerProfileEntity
import com.example.data.local.TerminalCommandHistoryEntity
import com.example.i18n.LocalGoatStrings
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.viewmodel.PendingRiskCommand
import com.example.ui.viewmodel.ServerHubUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SshTerminalScreen(
    profiles: List<ServerProfileEntity>,
    selectedProfile: ServerProfileEntity?,
    uiState: ServerHubUiState,
    commandHistory: List<TerminalCommandHistoryEntity>,
    onSelectProfile: (ServerProfileEntity) -> Unit,
    onConnect: (ServerProfileEntity) -> Unit,
    onDisconnect: (ServerProfileEntity) -> Unit,
    onRunCommand: (ServerProfileEntity, String) -> Unit,
    onConfirmRiskCommand: (PendingRiskCommand) -> Unit,
    onDismissRiskCommand: () -> Unit,
    onInspectLinux: (ServerProfileEntity) -> Unit,
    onClearHistory: (String?) -> Unit,
    onAddProfile: () -> Unit
) {
    val strings = LocalGoatStrings.current
    var commandInput by remember { mutableStateOf("") }
    val quickPresets = listOf("uname -srm", "uptime -p", "free -h", "df -h", "ip -br a", "systemctl list-units --type=service --state=running")

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("ssh_terminal_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (profiles.isEmpty() || selectedProfile == null) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text(strings.srvEmptyTitle, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(strings.srvEmptyBody, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = onAddProfile) { Text(strings.srvAddProfile) }
                }
            }
            return@LazyColumn
        }

        item {
            val isConnected = selectedProfile.id in uiState.activeSshSessionIds
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = "${strings.hubTabTerminal} • ${selectedProfile.name}",
                    subtitle = "${selectedProfile.username}@${selectedProfile.host}:${selectedProfile.port}",
                    trailing = {
                        StatusBadge(
                            text = if (isConnected) "SSH LIVE" else "IDLE",
                            color = if (isConnected) EmeraldSafe else AmberWarn
                        )
                    }
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    profiles.forEach { p ->
                        val active = p.id in uiState.activeSshSessionIds
                        FilterChip(
                            selected = p.id == selectedProfile.id,
                            onClick = { onSelectProfile(p) },
                            label = { Text(if (active) "${p.name} ●" else p.name) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = strings.termSudoNotice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                if (uiState.isBusy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!isConnected) {
                        Button(onClick = { onConnect(selectedProfile) }, enabled = !uiState.isBusy) {
                            Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.btnConnect)
                        }
                    } else {
                        OutlinedButton(onClick = { onDisconnect(selectedProfile) }) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.termDisconnectBtn)
                        }
                    }
                    OutlinedButton(
                        onClick = { onInspectLinux(selectedProfile) },
                        enabled = !uiState.isBusy,
                        modifier = Modifier.testTag("linux_inspect_btn")
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.termLinuxInfoBtn)
                    }
                    OutlinedButton(onClick = { onClearHistory(selectedProfile.id) }) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.termClearHistory)
                    }
                }
            }
        }

        // Command Input & Presets
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                OutlinedTextField(
                    value = commandInput,
                    onValueChange = { commandInput = it },
                    label = { Text(strings.termCommandHint) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ssh_command_input"),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            if (commandInput.isNotBlank()) {
                                onRunCommand(selectedProfile, commandInput)
                                commandInput = ""
                            }
                        },
                        enabled = !uiState.isBusy && commandInput.isNotBlank(),
                        modifier = Modifier.testTag("ssh_run_command_btn")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.termRunBtn)
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    quickPresets.forEach { preset ->
                        FilterChip(
                            selected = false,
                            onClick = { commandInput = preset },
                            label = { Text(preset, style = MonoMetricStyle) }
                        )
                    }
                }
            }
        }

        // Linux System Inspector Card
        val sysInfo = uiState.linuxSystemInfo
        if (sysInfo != null) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp), highlightBorder = CyanElectric) {
                    Text(strings.termLinuxInfoBtn, style = MaterialTheme.typography.titleSmall, color = CyanElectric)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Kernel: ${sysInfo.kernel}\nUptime: ${sysInfo.uptime}\n\n" +
                            "OS:\n${sysInfo.osRelease}\n\n" +
                            "Memory:\n${sysInfo.memorySummary}\n\n" +
                            "Disk:\n${sysInfo.diskSummary}\n\n" +
                            "Interfaces:\n${sysInfo.networkInterfaces}\n\n" +
                            "Services:\n${sysInfo.runningServices}\n\n" +
                            "Top Processes:\n${sysInfo.topProcesses}",
                        style = MonoMetricStyle
                    )
                }
            }
        }

        // Terminal Output Buffer
        if (uiState.terminalLines.isNotEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    uiState.terminalLines.forEach { line ->
                        Text(
                            text = line.text,
                            style = MonoMetricStyle,
                            color = when {
                                line.isError -> CrimsonAlert
                                line.isMeta -> CyanElectric
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                        )
                        Spacer(Modifier.height(2.dp))
                    }
                }
            }
        }

        // Command History
        val recentForProfile = commandHistory.filter { it.profileId == selectedProfile.id }
        if (recentForProfile.isNotEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text("Redacted Command History", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    recentForProfile.take(10).forEach { h ->
                        Text(
                            text = "$ ${h.redactedCommand}  [exit=${h.exitCode ?: "?"}]",
                            style = MonoMetricStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    val pendingRisk = uiState.pendingRiskCommand
    if (pendingRisk != null) {
        AlertDialog(
            onDismissRequest = onDismissRiskCommand,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = AmberWarn)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.termConfirmDestructiveTitle)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(pendingRisk.risk.warningReason.orEmpty(), style = MaterialTheme.typography.bodySmall)
                    Text(pendingRisk.command, style = MonoMetricStyle, color = CrimsonAlert)
                }
            },
            confirmButton = {
                Button(
                    onClick = { onConfirmRiskCommand(pendingRisk) },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                    modifier = Modifier.testTag("confirm_risk_command_btn")
                ) { Text(strings.termRunBtn) }
            },
            dismissButton = {
                TextButton(onClick = onDismissRiskCommand) { Text(strings.cancel) }
            }
        )
    }
}
