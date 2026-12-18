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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.DatabaseProfileEntity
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
import com.example.ui.theme.VioletAura
import com.example.ui.viewmodel.DatabaseCenterViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DatabaseCenterScreen(
    dbViewModel: DatabaseCenterViewModel,
    sshProfiles: List<ServerProfileEntity>,
    onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
) {
    val strings = LocalGoatStrings.current
    val profiles by dbViewModel.dbProfiles.collectAsStateWithLifecycle()
    val history by dbViewModel.connectionHistory.collectAsStateWithLifecycle()
    val uiState by dbViewModel.uiState.collectAsStateWithLifecycle()

    val selectedProfile = remember(profiles, uiState.selectedProfileId) {
        profiles.firstOrNull { it.id == uiState.selectedProfileId } ?: profiles.firstOrNull()
    }
    val selectedSshTunnel = remember(selectedProfile, sshProfiles) {
        val tunnelId = selectedProfile?.sshTunnelProfileId ?: return@remember null
        sshProfiles.firstOrNull { it.id == tunnelId }
    }

    var showProfileDialog by remember { mutableStateOf(false) }
    var sqlQueryText by remember { mutableStateOf("SELECT * FROM ") }
    var showInsertSqlDialog by remember { mutableStateOf(false) }
    var pendingDeleteRow by remember { mutableStateOf<Pair<String, String>?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("database_center_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = strings.dbTitle,
                    subtitle = strings.dbSubtitle,
                    trailing = {
                        Button(onClick = { showProfileDialog = true }, modifier = Modifier.testTag("add_db_profile_btn")) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.dbAddProfile)
                        }
                    }
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusBadge(text = strings.dbTlsEnforcedBadge, color = EmeraldSafe)
                    StatusBadge(
                        text = if (uiState.readOnlyUnlocked) strings.dbWriteUnlockedBadge else strings.dbReadOnlyBadge,
                        color = if (uiState.readOnlyUnlocked) AmberWarn else CyanElectric
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.dbUnlockWriteToggle, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(
                        checked = uiState.readOnlyUnlocked,
                        onCheckedChange = dbViewModel::setReadOnlyUnlocked,
                        modifier = Modifier.testTag("db_write_unlock_switch")
                    )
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
                        TextButton(onClick = dbViewModel::clearBanner) { Text(strings.cancel) }
                    }
                }
            }
        } else if (uiState.statusMessage != null) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp), highlightBorder = EmeraldSafe) {
                    Text(uiState.statusMessage.orEmpty(), style = MaterialTheme.typography.bodySmall, color = EmeraldSafe)
                }
            }
        }

        if (profiles.isEmpty() || selectedProfile == null) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text("No saved database profiles yet.", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(strings.dbSubtitle, style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        profiles.forEach { p ->
                            FilterChip(
                                selected = p.id == selectedProfile.id,
                                onClick = { dbViewModel.selectProfile(p.id) },
                                label = { Text("${p.name} (${p.engine})") }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "${selectedProfile.engine} • ${selectedProfile.host.ifBlank { "URI" }}:${selectedProfile.port} • DB: ${selectedProfile.databaseName.ifBlank { "default" }}" +
                            if (selectedSshTunnel != null) " • SSH Tunnel: ${selectedSshTunnel.name}" else "",
                        style = MonoMetricStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { dbViewModel.connectAndInspectObjects(selectedProfile, selectedSshTunnel, onUnknownHostKey) },
                            enabled = !uiState.isBusy,
                            modifier = Modifier.testTag("db_connect_btn")
                        ) {
                            Icon(Icons.Rounded.Storage, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.btnConnect)
                        }
                        IconButton(onClick = { dbViewModel.deleteDatabaseProfile(selectedProfile.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = strings.delete, tint = CrimsonAlert)
                        }
                    }
                    if (uiState.isBusy) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            if (selectedProfile.engine.equals("MONGODB", true)) {
                item {
                    MongoManagerScreen(
                        profile = selectedProfile,
                        sshTunnel = selectedSshTunnel,
                        uiState = uiState,
                        onSelectCollection = { col ->
                            dbViewModel.loadMongoPage(selectedProfile, selectedSshTunnel, col, 0, uiState.mongoFilterJson, onUnknownHostKey)
                        },
                        onFilterChange = dbViewModel::updateMongoFilter,
                        onRunFilter = { col ->
                            dbViewModel.loadMongoPage(selectedProfile, selectedSshTunnel, col, 0, uiState.mongoFilterJson, onUnknownHostKey)
                        },
                        onChangePage = { col, page ->
                            dbViewModel.loadMongoPage(selectedProfile, selectedSshTunnel, col, page, uiState.mongoFilterJson, onUnknownHostKey)
                        },
                        onInsertDoc = { col, json ->
                            dbViewModel.insertMongoDocument(selectedProfile, selectedSshTunnel, col, json, onUnknownHostKey)
                        },
                        onUpdateDoc = { col, id, json ->
                            dbViewModel.replaceMongoDocument(selectedProfile, selectedSshTunnel, col, id, json, onUnknownHostKey)
                        },
                        onRequestDeleteDoc = dbViewModel::requestDeleteMongoDoc,
                        onConfirmDeleteDoc = { col, id ->
                            dbViewModel.confirmDeleteMongoDoc(selectedProfile, selectedSshTunnel, col, id, onUnknownHostKey)
                        },
                        onDismissDeleteDoc = dbViewModel::dismissDeleteMongoDoc
                    )
                }
            } else {
                // SQL Schema / Table Browser + Bounded Row Viewer + Query Editor
                if (uiState.sqlTables.isNotEmpty()) {
                    item {
                        GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                            Text(strings.dbTablesLabel, style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(6.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                uiState.sqlTables.forEach { tbl ->
                                    FilterChip(
                                        selected = tbl.name == uiState.selectedTableName,
                                        onClick = {
                                            sqlQueryText = "SELECT * FROM ${tbl.name} LIMIT 25"
                                            dbViewModel.loadSqlTablePage(selectedProfile, selectedSshTunnel, tbl.name, 0, onUnknownHostKey)
                                        },
                                        label = { Text(tbl.name) }
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                        Text(strings.dbQueryEditorLabel, style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = sqlQueryText,
                            onValueChange = { sqlQueryText = it },
                            label = { Text("SQL") },
                            maxLines = 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sql_query_input")
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { dbViewModel.runSqlQuery(selectedProfile, selectedSshTunnel, sqlQueryText, false, onUnknownHostKey) },
                                enabled = !uiState.isBusy && sqlQueryText.isNotBlank(),
                                modifier = Modifier.testTag("run_sql_query_btn")
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(strings.dbRunQueryBtn)
                            }
                            if (uiState.selectedTableName != null && uiState.readOnlyUnlocked) {
                                OutlinedButton(onClick = { showInsertSqlDialog = true }) {
                                    Text(strings.dbInsertDocBtn)
                                }
                            }
                        }
                    }
                }

                uiState.sqlResult?.let { res ->
                    item {
                        GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = String.format(strings.dbPageInfoFormat, uiState.sqlPage + 1, 25),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (uiState.selectedTableName != null && uiState.sqlPage > 0) {
                                        OutlinedButton(onClick = {
                                            dbViewModel.loadSqlTablePage(selectedProfile, selectedSshTunnel, uiState.selectedTableName!!, uiState.sqlPage - 1, onUnknownHostKey)
                                        }) { Text("Prev") }
                                    }
                                    if (uiState.selectedTableName != null && res.rows.size >= 25) {
                                        OutlinedButton(onClick = {
                                            dbViewModel.loadSqlTablePage(selectedProfile, selectedSshTunnel, uiState.selectedTableName!!, uiState.sqlPage + 1, onUnknownHostKey)
                                        }) { Text("Next") }
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            if (res.columns.isNotEmpty()) {
                                Text(res.columns.joinToString(" | "), style = MaterialTheme.typography.labelMedium, color = CyanElectric)
                                Spacer(Modifier.height(4.dp))
                                res.rows.forEachIndexed { idx, row ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${idx + 1}: ${row.joinToString(" | ")}",
                                            style = MonoMetricStyle,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (uiState.readOnlyUnlocked && uiState.selectedTableName != null && res.columns.isNotEmpty() && row.isNotEmpty()) {
                                            IconButton(onClick = { pendingDeleteRow = res.columns[0] to row[0] }) {
                                                Icon(Icons.Rounded.Delete, contentDescription = strings.delete, tint = CrimsonAlert)
                                            }
                                        }
                                    }
                                }
                            } else {
                                Text(res.message, style = MonoMetricStyle, color = EmeraldSafe)
                            }
                        }
                    }
                }
            }
        }

        if (history.isNotEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text("Database Connection History", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    history.take(6).forEach { h ->
                        Text(
                            text = "${h.engine} (${h.profileName}): ${h.status} — ${h.detail}",
                            style = MonoMetricStyle,
                            color = if (h.status == "SUCCESS") EmeraldSafe else CrimsonAlert
                        )
                    }
                }
            }
        }
    }

    // Destructive SQL confirmation dialog
    val pendingSql = uiState.pendingDestructiveSql
    if (pendingSql != null && selectedProfile != null) {
        AlertDialog(
            onDismissRequest = dbViewModel::dismissDestructiveSqlPrompt,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = CrimsonAlert)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.dbConfirmDestructiveTitle)
                }
            },
            text = { Text(pendingSql, style = MonoMetricStyle) },
            confirmButton = {
                Button(
                    onClick = { dbViewModel.runSqlQuery(selectedProfile, selectedSshTunnel, pendingSql, confirmedDestructive = true, onUnknownHostKey) },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                    modifier = Modifier.testTag("confirm_destructive_sql_btn")
                ) { Text(strings.dbRunQueryBtn) }
            },
            dismissButton = {
                TextButton(onClick = dbViewModel::dismissDestructiveSqlPrompt) { Text(strings.cancel) }
            }
        )
    }

    pendingDeleteRow?.let { (keyCol, keyVal) ->
        if (selectedProfile != null && uiState.selectedTableName != null) {
            AlertDialog(
                onDismissRequest = { pendingDeleteRow = null },
                title = { Text(strings.dbConfirmDestructiveTitle) },
                text = { Text("DELETE FROM ${uiState.selectedTableName} WHERE $keyCol = $keyVal", style = MonoMetricStyle) },
                confirmButton = {
                    Button(
                        onClick = {
                            dbViewModel.deleteSqlRow(selectedProfile, selectedSshTunnel, uiState.selectedTableName!!, keyCol, keyVal, onUnknownHostKey)
                            pendingDeleteRow = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert)
                    ) { Text(strings.delete) }
                },
                dismissButton = { TextButton(onClick = { pendingDeleteRow = null }) { Text(strings.cancel) } }
            )
        }
    }

    if (showInsertSqlDialog && selectedProfile != null && uiState.selectedTableName != null) {
        var colInput by remember { mutableStateOf(uiState.sqlResult?.columns?.drop(1)?.joinToString(",") ?: "") }
        var valInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showInsertSqlDialog = false },
            title = { Text("${strings.dbInsertDocBtn} (${uiState.selectedTableName})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = colInput, onValueChange = { colInput = it }, label = { Text("Columns (comma-separated)") }, singleLine = true)
                    OutlinedTextField(value = valInput, onValueChange = { valInput = it }, label = { Text("Values (comma-separated)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val cols = colInput.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    val vals = valInput.split(",").map { it.trim() }
                    if (cols.isNotEmpty() && cols.size == vals.size) {
                        val map = linkedMapOf<String, String>()
                        cols.indices.forEach { i -> map[cols[i]] = vals[i] }
                        dbViewModel.insertSqlRow(selectedProfile, selectedSshTunnel, uiState.selectedTableName!!, map, onUnknownHostKey)
                        showInsertSqlDialog = false
                    }
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showInsertSqlDialog = false }) { Text(strings.cancel) } }
        )
    }

    if (showProfileDialog) {
        DatabaseProfileDialog(
            sshProfiles = sshProfiles.filter { it.protocol.uppercase() in setOf("SSH", "SFTP") },
            onDismiss = { showProfileDialog = false },
            onSave = { name, engine, host, port, dbName, user, pass, uri, sshId, notes ->
                dbViewModel.saveDatabaseProfile(null, name, engine, host, port, dbName, user, pass, uri, sshId, notes)
                showProfileDialog = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DatabaseProfileDialog(
    sshProfiles: List<ServerProfileEntity>,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        engine: String,
        host: String,
        port: Int,
        dbName: String,
        user: String,
        pass: String,
        uri: String,
        sshId: String?,
        notes: String
    ) -> Unit
) {
    val strings = LocalGoatStrings.current
    val engines = listOf("MYSQL", "MARIADB", "POSTGRESQL", "MONGODB")
    var engine by remember { mutableStateOf("MYSQL") }
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var portText by remember { mutableStateOf("3306") }
    var dbName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var mongoUri by remember { mutableStateOf("") }
    var sshTunnelId by remember { mutableStateOf<String?>(null) }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.dbAddProfile) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        engines.forEach { eng ->
                            FilterChip(
                                selected = engine == eng,
                                onClick = {
                                    engine = eng
                                    portText = when (eng) {
                                        "MYSQL", "MARIADB" -> "3306"
                                        "POSTGRESQL" -> "5432"
                                        "MONGODB" -> "27017"
                                        else -> portText
                                    }
                                },
                                label = { Text(eng) }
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
                item { OutlinedTextField(value = dbName, onValueChange = { dbName = it }, label = { Text("Database Name") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text(strings.manualUsernameOpt) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text(strings.manualPasswordOpt) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                if (engine == "MONGODB") {
                    item { OutlinedTextField(value = mongoUri, onValueChange = { mongoUri = it }, label = { Text("mongodb:// or mongodb+srv:// URI (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                }
                if (sshProfiles.isNotEmpty()) {
                    item {
                        Text(strings.dbSshTunnelLabel, style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(selected = sshTunnelId == null, onClick = { sshTunnelId = null }, label = { Text("Direct TLS") })
                            sshProfiles.forEach { s ->
                                FilterChip(selected = sshTunnelId == s.id, onClick = { sshTunnelId = s.id }, label = { Text(s.name) })
                            }
                        }
                    }
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = EmeraldSafe, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.dbTlsEnforcedBadge, style = MaterialTheme.typography.labelSmall, color = EmeraldSafe)
                    }
                }
                item { OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text(strings.manualNotesLabel) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
            }
        },
        confirmButton = {
            Button(onClick = {
                val port = portText.toIntOrNull() ?: 3306
                onSave(name, engine, host, port, dbName, username, password, mongoUri, sshTunnelId, notes)
            }) { Text(strings.save) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.cancel) } }
    )
}
