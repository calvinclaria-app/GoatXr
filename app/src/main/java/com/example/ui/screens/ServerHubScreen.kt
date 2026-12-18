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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Monitor
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.ServerProfileEntity
import com.example.data.local.SshHostFingerprintEntity
import com.example.data.remote.RdpEngineAdapter
import com.example.i18n.LocalGoatStrings
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.VioletAura
import com.example.ui.viewmodel.ServerHubViewModel

enum class ServerHubTab(val icon: ImageVector) {
    PROFILES(Icons.Rounded.Dns),
    TERMINAL(Icons.Rounded.Terminal),
    FILES(Icons.Rounded.Folder),
    RDP(Icons.Rounded.Monitor),
    DATABASE(Icons.Rounded.Storage),
    HOSTING(Icons.Rounded.Language)
}

@Composable
fun ServerHubScreen(
    hubViewModel: ServerHubViewModel,
    initialTab: ServerHubTab = ServerHubTab.PROFILES,
    databaseTabContent: @Composable (List<ServerProfileEntity>) -> Unit,
    hostingTabContent: @Composable (List<ServerProfileEntity>) -> Unit
) {
    val strings = LocalGoatStrings.current
    val uiState by hubViewModel.uiState.collectAsStateWithLifecycle()
    val profiles by hubViewModel.serverProfiles.collectAsStateWithLifecycle()
    val trustedKeys by hubViewModel.trustedHostKeys.collectAsStateWithLifecycle()
    val commandHistory by hubViewModel.commandHistory.collectAsStateWithLifecycle()
    val transferHistory by hubViewModel.transferHistory.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableStateOf(initialTab) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<ServerProfileEntity?>(null) }

    val selectedProfile = remember(profiles, uiState.selectedProfileId) {
        profiles.firstOrNull { it.id == uiState.selectedProfileId } ?: profiles.firstOrNull()
    }

    fun tabTitle(tab: ServerHubTab): String = when (tab) {
        ServerHubTab.PROFILES -> strings.hubTabProfiles
        ServerHubTab.TERMINAL -> strings.hubTabTerminal
        ServerHubTab.FILES -> strings.hubTabFiles
        ServerHubTab.RDP -> strings.hubTabRdp
        ServerHubTab.DATABASE -> strings.hubTabDatabase
        ServerHubTab.HOSTING -> strings.hubTabHosting
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("server_hub_screen")
    ) {
        ScrollableTabRow(
            selectedTabIndex = selectedTab.ordinal,
            edgePadding = 12.dp
        ) {
            ServerHubTab.entries.forEach { tab ->
                val label = tabTitle(tab)
                Tab(
                    selected = selectedTab == tab,
                    onClick = { selectedTab = tab },
                    text = { Text(label, maxLines = 1) },
                    icon = { Icon(tab.icon, contentDescription = label, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("server_tab_${tab.name.lowercase()}")
                )
            }
        }

        if (uiState.errorBanner != null) {
            GoatGlassCard(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .fillMaxWidth(),
                highlightBorder = CrimsonAlert
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = uiState.errorBanner.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = CrimsonAlert,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { hubViewModel.clearBanner() }) {
                        Text(strings.cancel)
                    }
                }
            }
        } else if (uiState.statusMessage != null) {
            GoatGlassCard(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .fillMaxWidth(),
                highlightBorder = EmeraldSafe
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = uiState.statusMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = EmeraldSafe,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { hubViewModel.clearBanner() }) {
                        Text("OK")
                    }
                }
            }
        }

        when (selectedTab) {
            ServerHubTab.PROFILES -> ServerProfilesListTab(
                profiles = profiles,
                selectedProfileId = selectedProfile?.id,
                activeSshIds = uiState.activeSshSessionIds,
                trustedKeys = trustedKeys,
                onAdd = { editingProfile = null; showProfileDialog = true },
                onEdit = { editingProfile = it; showProfileDialog = true },
                onDelete = { hubViewModel.deleteServerProfile(it.id) },
                onSelect = { hubViewModel.selectProfile(it.id) },
                onOpenTerminal = {
                    hubViewModel.selectProfile(it.id)
                    selectedTab = ServerHubTab.TERMINAL
                },
                onOpenFiles = {
                    hubViewModel.selectProfile(it.id)
                    selectedTab = ServerHubTab.FILES
                },
                onRemoveTrustedKey = hubViewModel::removeTrustedHostKey
            )

            ServerHubTab.TERMINAL -> SshTerminalScreen(
                profiles = profiles.filter { it.protocol.uppercase() in setOf("SSH", "SFTP") },
                selectedProfile = selectedProfile?.takeIf { it.protocol.uppercase() in setOf("SSH", "SFTP") }
                    ?: profiles.firstOrNull { it.protocol.uppercase() in setOf("SSH", "SFTP") },
                uiState = uiState,
                commandHistory = commandHistory,
                onSelectProfile = { hubViewModel.selectProfile(it.id) },
                onConnect = { hubViewModel.connectSshSession(it) },
                onDisconnect = { hubViewModel.disconnectSshSession(it.id) },
                onRunCommand = { p, cmd -> hubViewModel.submitTerminalCommand(p, cmd, confirmedRisk = false) },
                onConfirmRiskCommand = { pending ->
                    hubViewModel.submitTerminalCommand(pending.profile, pending.command, confirmedRisk = true)
                },
                onDismissRiskCommand = { hubViewModel.dismissPendingRiskCommand() },
                onInspectLinux = { hubViewModel.inspectLinuxSystem(it) },
                onClearHistory = { id -> hubViewModel.clearTerminalOutput(id) },
                onAddProfile = { editingProfile = null; showProfileDialog = true }
            )

            ServerHubTab.FILES -> FileManagerScreen(
                profiles = profiles.filter { it.protocol.uppercase() in setOf("SFTP", "SSH", "FTPS", "FTP") },
                selectedProfile = selectedProfile?.takeIf { it.protocol.uppercase() in setOf("SFTP", "SSH", "FTPS", "FTP") }
                    ?: profiles.firstOrNull { it.protocol.uppercase() in setOf("SFTP", "SSH", "FTPS", "FTP") },
                uiState = uiState,
                transferHistory = transferHistory,
                onSelectProfile = { hubViewModel.selectProfile(it.id) },
                onBrowse = { p, dir -> hubViewModel.browseDirectory(p, dir) },
                onCreateFolder = hubViewModel::createRemoteFolder,
                onCreateFile = hubViewModel::createRemoteFile,
                onRename = hubViewModel::renameRemoteEntry,
                onCopy = hubViewModel::copyRemoteEntry,
                onDelete = hubViewModel::deleteRemoteEntry,
                onChmod = hubViewModel::chmodRemoteEntry,
                onUploadUri = hubViewModel::uploadFromUri,
                onDownloadUri = hubViewModel::downloadToUri,
                onCancelTransfer = hubViewModel::cancelActiveTransfer,
                onAddProfile = { editingProfile = null; showProfileDialog = true }
            )

            ServerHubTab.RDP -> RdpScreen(
                profiles = profiles.filter { it.protocol.equals("RDP", ignoreCase = true) },
                uiState = uiState,
                onAddRdpProfile = {
                    editingProfile = ServerProfileEntity(name = "", protocol = "RDP", host = "", port = 3389)
                    showProfileDialog = true
                },
                onProbeRdp = hubViewModel::probeRdp,
                onDeleteProfile = { hubViewModel.deleteServerProfile(it.id) }
            )

            ServerHubTab.DATABASE -> databaseTabContent(profiles)
            ServerHubTab.HOSTING -> hostingTabContent(profiles)
        }
    }

    // TOFU Unknown Host Key Verification Prompt
    val challenge = uiState.pendingHostKeyChallenge
    if (challenge != null) {
        AlertDialog(
            onDismissRequest = { hubViewModel.resolveHostKeyChallenge(false) },
            title = { Text(strings.srvTofuPromptTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${challenge.hostPort} (${challenge.algorithm})", style = MaterialTheme.typography.labelLarge)
                    Text(challenge.sha256Fingerprint, style = MonoMetricStyle, color = CyanElectric)
                    Text(
                        text = strings.labGuideBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { hubViewModel.resolveHostKeyChallenge(true) },
                    modifier = Modifier.testTag("tofu_trust_button")
                ) {
                    Text(strings.srvTrustFingerprint)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { hubViewModel.resolveHostKeyChallenge(false) },
                    modifier = Modifier.testTag("tofu_reject_button")
                ) {
                    Text(strings.srvRejectHostKey)
                }
            }
        )
    }

    // Host Key Changed Strict Security Block Alert
    val mismatch = uiState.hostKeyMismatchAlert
    if (mismatch != null) {
        AlertDialog(
            onDismissRequest = { hubViewModel.dismissHostKeyMismatchAlert() },
            title = { Text(strings.srvTofuChangedBlockedTitle, color = CrimsonAlert) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(strings.srvTofuChangedBlockedBody, style = MaterialTheme.typography.bodySmall)
                    Text("Host: ${mismatch.hostPort}", style = MonoMetricStyle)
                    Text("Expected: ${mismatch.expectedFingerprint}", style = MonoMetricStyle, color = EmeraldSafe)
                    Text("Received: ${mismatch.actualFingerprint}", style = MonoMetricStyle, color = CrimsonAlert)
                }
            },
            confirmButton = {
                Button(
                    onClick = { hubViewModel.dismissHostKeyMismatchAlert() },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert)
                ) { Text("OK") }
            }
        )
    }

    if (showProfileDialog) {
        ServerProfileEditorDialog(
            initial = editingProfile,
            onDismiss = { showProfileDialog = false },
            onSave = { name, proto, host, port, user, pass, key, passphrase, useKey, allowPlainFtp, rdpRes, notes ->
                hubViewModel.saveServerProfile(
                    existing = editingProfile?.takeIf { it.host.isNotBlank() || it.name.isNotBlank() },
                    name = name,
                    protocol = proto,
                    host = host,
                    port = port,
                    username = user,
                    plainPassword = pass,
                    plainPrivateKey = key,
                    plainPassphrase = passphrase,
                    usePrivateKey = useKey,
                    allowInsecurePlainFtp = allowPlainFtp,
                    rdpResolution = rdpRes,
                    notes = notes
                )
                showProfileDialog = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServerProfilesListTab(
    profiles: List<ServerProfileEntity>,
    selectedProfileId: String?,
    activeSshIds: Set<String>,
    trustedKeys: List<SshHostFingerprintEntity>,
    onAdd: () -> Unit,
    onEdit: (ServerProfileEntity) -> Unit,
    onDelete: (ServerProfileEntity) -> Unit,
    onSelect: (ServerProfileEntity) -> Unit,
    onOpenTerminal: (ServerProfileEntity) -> Unit,
    onOpenFiles: (ServerProfileEntity) -> Unit,
    onRemoveTrustedKey: (String) -> Unit
) {
    val strings = LocalGoatStrings.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = strings.hubTitle,
                    subtitle = strings.hubSubtitle,
                    trailing = {
                        Button(onClick = onAdd, modifier = Modifier.testTag("add_server_profile_btn")) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.srvAddProfile)
                        }
                    }
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = strings.secondarySlogan,
                    style = MaterialTheme.typography.labelMedium,
                    color = CyanElectric
                )
            }
        }

        if (profiles.isEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text(strings.srvEmptyTitle, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = strings.srvEmptyBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(profiles, key = { it.id }) { profile ->
                val isSelected = profile.id == selectedProfileId
                val isSshConnected = profile.id in activeSshIds
                GoatGlassCard(
                    modifier = Modifier.widthIn(max = 640.dp),
                    highlightBorder = when {
                        isSshConnected -> EmeraldSafe
                        isSelected -> CyanElectric
                        else -> null
                    },
                    onClick = { onSelect(profile) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(profile.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${profile.username.ifBlank { "user" }}@${profile.host}:${profile.port}",
                                style = MonoMetricStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusBadge(text = profile.protocol, color = VioletAura)
                            if (isSshConnected) {
                                StatusBadge(text = "SSH LIVE", color = EmeraldSafe)
                            }
                        }
                    }
                    if (profile.protocol.equals("FTP", true)) {
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Warning, contentDescription = null, tint = AmberWarn, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.srvPlainFtpWarning, style = MaterialTheme.typography.bodySmall, color = AmberWarn)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (profile.protocol.uppercase() in setOf("SSH", "SFTP")) {
                            OutlinedButton(onClick = { onOpenTerminal(profile) }) {
                                Text(strings.hubTabTerminal)
                            }
                        }
                        if (profile.protocol.uppercase() in setOf("SSH", "SFTP", "FTPS", "FTP")) {
                            OutlinedButton(onClick = { onOpenFiles(profile) }) {
                                Text(strings.hubTabFiles)
                            }
                        }
                        IconButton(onClick = { onEdit(profile) }) {
                            Icon(Icons.Rounded.Edit, contentDescription = strings.edit)
                        }
                        IconButton(onClick = { onDelete(profile) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = strings.delete, tint = CrimsonAlert)
                        }
                    }
                }
            }
        }

        if (trustedKeys.isNotEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = EmeraldSafe)
                        Spacer(Modifier.width(8.dp))
                        Text("Trusted SSH Host Fingerprints (TOFU)", style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(6.dp))
                    trustedKeys.forEach { fp ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(fp.hostPort, style = MaterialTheme.typography.labelMedium)
                                Text(fp.sha256Fingerprint, style = MonoMetricStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { onRemoveTrustedKey(fp.hostPort) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = strings.delete, tint = CrimsonAlert)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServerProfileEditorDialog(
    initial: ServerProfileEntity?,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        protocol: String,
        host: String,
        port: Int,
        username: String,
        plainPassword: String,
        plainPrivateKey: String,
        plainPassphrase: String,
        usePrivateKey: Boolean,
        allowInsecurePlainFtp: Boolean,
        rdpResolution: String,
        notes: String
    ) -> Unit
) {
    val strings = LocalGoatStrings.current
    val protocols = listOf("SSH", "SFTP", "FTPS", "FTP", "RDP")
    var protocol by remember { mutableStateOf(initial?.protocol?.ifBlank { "SSH" } ?: "SSH") }
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var host by remember { mutableStateOf(initial?.host.orEmpty()) }
    var portText by remember { mutableStateOf((initial?.port ?: 22).toString()) }
    var username by remember { mutableStateOf(initial?.username ?: "ubuntu") }
    var password by remember { mutableStateOf("") }
    var usePrivateKey by remember { mutableStateOf(initial?.usePrivateKey ?: false) }
    var privateKey by remember { mutableStateOf("") }
    var passphrase by remember { mutableStateOf("") }
    var allowPlainFtp by remember { mutableStateOf(initial?.allowInsecurePlainFtp ?: false) }
    var rdpRes by remember { mutableStateOf(initial?.rdpResolution ?: "1280x720") }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null || initial.host.isBlank()) strings.srvAddProfile else "${strings.edit}: ${initial.name}") },
        text = {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        protocols.forEach { proto ->
                            FilterChip(
                                selected = protocol == proto,
                                onClick = {
                                    protocol = proto
                                    portText = when (proto) {
                                        "SSH", "SFTP" -> "22"
                                        "FTPS", "FTP" -> "21"
                                        "RDP" -> "3389"
                                        else -> portText
                                    }
                                },
                                label = { Text(proto) }
                            )
                        }
                    }
                }
                item { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(strings.manualProfileName) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text(strings.manualHostIp) }, singleLine = true, modifier = Modifier.weight(2f))
                        OutlinedTextField(value = portText, onValueChange = { portText = it.filter { c -> c.isDigit() } }, label = { Text(strings.manualPort) }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                item { OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text(strings.manualUsernameOpt) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text(strings.manualPasswordOpt) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                if (protocol in setOf("SSH", "SFTP")) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("SSH Private Key (PEM/OpenSSH)", style = MaterialTheme.typography.bodySmall)
                            Switch(checked = usePrivateKey, onCheckedChange = { usePrivateKey = it })
                        }
                    }
                    if (usePrivateKey) {
                        item { OutlinedTextField(value = privateKey, onValueChange = { privateKey = it }, label = { Text("Private Key PEM") }, maxLines = 4, modifier = Modifier.fillMaxWidth()) }
                        item { OutlinedTextField(value = passphrase, onValueChange = { passphrase = it }, label = { Text("Key Passphrase (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                    }
                }
                if (protocol == "FTP") {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = allowPlainFtp, onCheckedChange = { allowPlainFtp = it })
                            Text(strings.srvPlainFtpWarning, style = MaterialTheme.typography.bodySmall, color = AmberWarn)
                        }
                    }
                }
                if (protocol == "RDP") {
                    item {
                        Text(strings.rdpResolutionLabel, style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            RdpEngineAdapter.RESOLUTION_PRESETS.forEach { res ->
                                FilterChip(selected = rdpRes == res, onClick = { rdpRes = res }, label = { Text(res) })
                            }
                        }
                    }
                }
                item { OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text(strings.manualNotesLabel) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val port = portText.toIntOrNull() ?: 22
                    if (host.isNotBlank()) {
                        onSave(name, protocol, host, port, username, password, privateKey, passphrase, usePrivateKey, allowPlainFtp, rdpRes, notes)
                    }
                },
                modifier = Modifier.testTag("save_server_profile_btn")
            ) {
                Text(strings.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}
