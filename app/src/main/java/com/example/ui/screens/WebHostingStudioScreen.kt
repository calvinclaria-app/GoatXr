package com.example.ui.screens

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.ServerProfileEntity
import com.example.data.remote.SshHostKeyChallenge
import com.example.i18n.LocalGoatStrings
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.viewmodel.WebHostingViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebHostingStudioScreen(
    hostingViewModel: WebHostingViewModel,
    sshProfiles: List<ServerProfileEntity>,
    onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
) {
    val strings = LocalGoatStrings.current
    val uiState by hostingViewModel.uiState.collectAsStateWithLifecycle()
    val deployments by hostingViewModel.deployments.collectAsStateWithLifecycle()

    val validSsh = remember(sshProfiles) {
        sshProfiles.filter { it.protocol.uppercase() in setOf("SSH", "SFTP") }
    }
    val selectedSsh = remember(validSsh, uiState.selectedSshProfileId) {
        validSsh.firstOrNull { it.id == uiState.selectedSshProfileId } ?: validSsh.firstOrNull()
    }

    var vhostDomain by remember { mutableStateOf("") }
    var vhostDocRoot by remember { mutableStateOf("/var/www/html") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("web_hosting_studio_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(title = strings.hostTitle, subtitle = strings.hostSubtitle)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = CyanElectric, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.hostRemoteNotice, style = MaterialTheme.typography.bodySmall, color = CyanElectric)
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = EmeraldSafe, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.hostBackupNotice, style = MaterialTheme.typography.bodySmall, color = EmeraldSafe)
                }
            }
        }

        if (uiState.errorBanner != null) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp), highlightBorder = CrimsonAlert) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(uiState.errorBanner.orEmpty(), style = MaterialTheme.typography.bodySmall, color = CrimsonAlert, modifier = Modifier.weight(1f))
                        TextButton(onClick = hostingViewModel::clearBanner) { Text(strings.cancel) }
                    }
                }
            }
        } else if (uiState.statusMessage != null) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp), highlightBorder = EmeraldSafe) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(uiState.statusMessage.orEmpty(), style = MaterialTheme.typography.bodySmall, color = EmeraldSafe, modifier = Modifier.weight(1f))
                        TextButton(onClick = hostingViewModel::clearBanner) { Text("OK") }
                    }
                }
            }
        }

        if (selectedSsh == null) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text(strings.srvEmptyTitle, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(strings.hostRemoteNotice, style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        validSsh.forEach { p ->
                            FilterChip(
                                selected = p.id == selectedSsh.id,
                                onClick = { hostingViewModel.selectSshProfile(p.id) },
                                label = { Text("${p.name} (${p.host})") }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { hostingViewModel.inspectServerStack(selectedSsh, onUnknownHostKey) },
                            enabled = !uiState.isBusy,
                            modifier = Modifier.testTag("inspect_web_stack_btn")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.hostInspectServerBtn)
                        }
                        OutlinedButton(
                            onClick = { hostingViewModel.proposeInstallPlan() },
                            enabled = !uiState.isBusy,
                            modifier = Modifier.testTag("propose_lamp_plan_btn")
                        ) {
                            Text(strings.hostProposePlanBtn)
                        }
                    }
                    if (uiState.isBusy) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            uiState.inspection?.let { info ->
                item {
                    GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                        Text("${info.osPrettyName} (${info.packageFamily.name})", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusBadge(
                                text = "Apache: ${if (info.apacheRunning) "RUNNING" else if (info.apacheInstalled) "STOPPED" else "MISSING"}",
                                color = if (info.apacheRunning) EmeraldSafe else AmberWarn
                            )
                            StatusBadge(
                                text = "PHP: ${if (info.phpInstalled) info.phpVersion.take(22) else "MISSING"}",
                                color = if (info.phpInstalled) EmeraldSafe else AmberWarn
                            )
                            StatusBadge(
                                text = "MariaDB: ${if (info.mariadbRunning) "RUNNING" else if (info.mariadbInstalled) "STOPPED" else "MISSING"}",
                                color = if (info.mariadbRunning) EmeraldSafe else AmberWarn
                            )
                            StatusBadge(
                                text = if (info.hasPasswordlessSudo) "sudo -n ready" else "sudo prompt/locked",
                                color = if (info.hasPasswordlessSudo) CyanElectric else AmberWarn
                            )
                        }
                        if (info.phpExtensions.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text("PHP Modules: ${info.phpExtensions.joinToString(", ")}", style = MonoMetricStyle)
                        }
                        if (info.vhosts.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text("Enabled VHosts: ${info.vhosts.joinToString(", ")}", style = MonoMetricStyle, color = CyanElectric)
                        }
                    }
                }
            }

            uiState.proposedPlan?.let { plan ->
                item {
                    GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp), highlightBorder = AmberWarn) {
                        Text("Proposed Plan (${plan.distroSummary})", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        plan.steps.forEachIndexed { i, step ->
                            Text("${i + 1}. ${step.title}${if (step.requiresSudo) " [sudo]" else ""}", style = MaterialTheme.typography.labelMedium)
                            Text(step.command, style = MonoMetricStyle, color = CyanElectric)
                            Text(step.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(6.dp))
                        }
                        Button(
                            onClick = hostingViewModel::requestPlanExecutionConfirmation,
                            enabled = !uiState.isBusy,
                            modifier = Modifier.testTag("execute_approved_lamp_btn")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.hostExecuteApprovedBtn)
                        }
                    }
                }
            }

            // Service Control (Apache / MariaDB / PHP-FPM)
            item {
                val apacheSvc = uiState.inspection?.apacheServiceName ?: "apache2"
                val dbSvc = uiState.inspection?.mariadbServiceName ?: "mariadb"
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text(strings.hostServicesTitle, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { hostingViewModel.controlService(selectedSsh, apacheSvc, "start", onUnknownHostKey) }) { Text("Start $apacheSvc") }
                        OutlinedButton(onClick = { hostingViewModel.controlService(selectedSsh, apacheSvc, "restart", onUnknownHostKey) }) { Text("Restart $apacheSvc") }
                        OutlinedButton(onClick = { hostingViewModel.controlService(selectedSsh, apacheSvc, "stop", onUnknownHostKey) }) { Text("Stop $apacheSvc") }
                        OutlinedButton(onClick = { hostingViewModel.controlService(selectedSsh, dbSvc, "restart", onUnknownHostKey) }) { Text("Restart $dbSvc") }
                        OutlinedButton(onClick = { hostingViewModel.controlService(selectedSsh, apacheSvc, "status", onUnknownHostKey) }) { Text("Status") }
                    }
                }
            }

            // VirtualHost / Domain Manager
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Language, contentDescription = null, tint = CyanElectric, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.hostVhostsTitle, style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = vhostDomain,
                        onValueChange = { vhostDomain = it },
                        label = { Text("Domain (e.g. app.example.com)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("vhost_domain_input")
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = vhostDocRoot,
                        onValueChange = { vhostDocRoot = it },
                        label = { Text("DocumentRoot (e.g. /var/www/app)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("vhost_docroot_input")
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { hostingViewModel.saveVhost(selectedSsh, vhostDomain, vhostDocRoot, onUnknownHostKey) },
                        enabled = !uiState.isBusy && vhostDomain.isNotBlank(),
                        modifier = Modifier.testTag("save_vhost_btn")
                    ) {
                        Icon(Icons.Rounded.Dns, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.save)
                    }
                }
            }

            // Error Log Viewer
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.hostLogsTitle, style = MaterialTheme.typography.titleSmall)
                        OutlinedButton(
                            onClick = { hostingViewModel.fetchErrorLogs(selectedSsh, onUnknownHostKey) },
                            enabled = !uiState.isBusy
                        ) {
                            Text(strings.filesRefreshBtn)
                        }
                    }
                    if (uiState.errorLogOutput.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(uiState.errorLogOutput.takeLast(2500), style = MonoMetricStyle)
                    }
                }
            }

            // Remote Code Editor + Backup + Sandboxed HTML Preview
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Code, contentDescription = null, tint = EmeraldSafe, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.hostEditorTitle, style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(strings.hostLocalPreviewNotice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = uiState.remoteFilePath,
                        onValueChange = hostingViewModel::updateRemoteFilePath,
                        label = { Text("Remote File Path (.html, .css, .js, .php, .json, .conf)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("remote_code_path_input")
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { hostingViewModel.loadRemoteCodeFile(selectedSsh, onUnknownHostKey) }, enabled = !uiState.isBusy) {
                            Text("Load Remote File")
                        }
                        OutlinedButton(
                            onClick = { hostingViewModel.setHtmlPreviewVisible(true) },
                            enabled = uiState.editedFileContent.isNotBlank(),
                            modifier = Modifier.testTag("sandbox_html_preview_btn")
                        ) {
                            Icon(Icons.Rounded.Preview, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.hostPreviewHtmlBtn)
                        }
                        Button(
                            onClick = hostingViewModel::requestCodeSaveWithDiffPreview,
                            enabled = !uiState.isBusy && uiState.editedFileContent != uiState.originalFileContent,
                            modifier = Modifier.testTag("save_remote_code_btn")
                        ) {
                            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.save)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = uiState.editedFileContent,
                        onValueChange = hostingViewModel::updateEditedCode,
                        label = { Text("Source Code") },
                        minLines = 6,
                        maxLines = 14,
                        textStyle = MonoMetricStyle,
                        modifier = Modifier.fillMaxWidth().testTag("remote_code_editor_input")
                    )
                }
            }
        }

        if (deployments.isNotEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text("Web Hosting Audit Log", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    deployments.take(6).forEach { dep ->
                        Text(
                            text = "${dep.lastAction} • ${dep.domain} (${dep.status})",
                            style = MonoMetricStyle,
                            color = if (dep.status == "SUCCESS") EmeraldSafe else CrimsonAlert
                        )
                    }
                }
            }
        }
    }

    if (uiState.showPlanConfirmDialog && uiState.proposedPlan != null && selectedSsh != null) {
        val plan = uiState.proposedPlan!!
        AlertDialog(
            onDismissRequest = hostingViewModel::dismissPlanConfirmDialog,
            title = { Text(strings.hostExecuteApprovedBtn) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Target server: ${selectedSsh.host}", style = MaterialTheme.typography.labelMedium)
                    plan.steps.forEach { s ->
                        Text("• ${s.command}", style = MonoMetricStyle, color = CyanElectric)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { hostingViewModel.executeApprovedPlan(selectedSsh, onUnknownHostKey) },
                    modifier = Modifier.testTag("confirm_lamp_install_btn")
                ) { Text(strings.hostExecuteApprovedBtn) }
            },
            dismissButton = {
                TextButton(onClick = hostingViewModel::dismissPlanConfirmDialog) { Text(strings.cancel) }
            }
        )
    }

    uiState.pendingDiffPreview?.let { diff ->
        if (selectedSsh != null) {
            AlertDialog(
                onDismissRequest = hostingViewModel::dismissCodeDiffPreview,
                title = { Text("${strings.hostEditorTitle} (+${diff.addedLines} / -${diff.removedLines})") },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(strings.hostBackupNotice, style = MaterialTheme.typography.bodySmall, color = EmeraldSafe)
                        Spacer(Modifier.height(4.dp))
                        diff.previewLines.forEach { line ->
                            Text(
                                text = line,
                                style = MonoMetricStyle,
                                color = if (line.startsWith("+")) EmeraldSafe else CrimsonAlert
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = { hostingViewModel.confirmSaveRemoteCode(selectedSsh, onUnknownHostKey) }) {
                        Text(strings.save)
                    }
                },
                dismissButton = {
                    TextButton(onClick = hostingViewModel::dismissCodeDiffPreview) { Text(strings.cancel) }
                }
            )
        }
    }

    if (uiState.showHtmlPreviewModal) {
        SandboxedHtmlPreviewDialog(
            htmlContent = uiState.editedFileContent,
            filePath = uiState.remoteFilePath,
            notice = strings.hostLocalPreviewNotice,
            onDismiss = { hostingViewModel.setHtmlPreviewVisible(false) }
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SandboxedHtmlPreviewDialog(
    htmlContent: String,
    filePath: String,
    notice: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Preview: ${filePath.substringAfterLast('/')}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(notice, style = MaterialTheme.typography.bodySmall, color = AmberWarn)
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = false // Static safe HTML/CSS preview; no remote navigation or file access
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.cacheMode = WebSettings.LOAD_NO_CACHE
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
                            }
                            loadDataWithBaseURL(null, htmlContent, "text/html", "UTF-8", null)
                        }
                    },
                    update = { webView ->
                        webView.loadDataWithBaseURL(null, htmlContent, "text/html", "UTF-8", null)
                    }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("OK") }
        }
    )
}
