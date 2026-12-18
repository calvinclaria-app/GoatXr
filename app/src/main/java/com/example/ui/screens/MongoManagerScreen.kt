package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.example.data.local.DatabaseProfileEntity
import com.example.data.local.ServerProfileEntity
import com.example.data.remote.MongoCollectionInfo
import com.example.data.remote.MongoDocumentItem
import com.example.i18n.LocalGoatStrings
import com.example.ui.components.GoatGlassCard
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.viewmodel.DatabaseCenterUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MongoManagerScreen(
    profile: DatabaseProfileEntity,
    sshTunnel: ServerProfileEntity?,
    uiState: DatabaseCenterUiState,
    onSelectCollection: (MongoCollectionInfo) -> Unit,
    onFilterChange: (String) -> Unit,
    onRunFilter: (MongoCollectionInfo) -> Unit,
    onChangePage: (MongoCollectionInfo, Int) -> Unit,
    onInsertDoc: (MongoCollectionInfo, String) -> Unit,
    onUpdateDoc: (MongoCollectionInfo, String, String) -> Unit,
    onRequestDeleteDoc: (String) -> Unit,
    onConfirmDeleteDoc: (MongoCollectionInfo, String) -> Unit,
    onDismissDeleteDoc: () -> Unit
) {
    val strings = LocalGoatStrings.current
    val selectedCol = uiState.selectedMongoCollection
    var showInsertDialog by remember { mutableStateOf(false) }
    var editingDoc by remember { mutableStateOf<MongoDocumentItem?>(null) }

    Column(
        modifier = Modifier
            .widthIn(max = 640.dp)
            .fillMaxWidth()
            .testTag("mongo_manager_section"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (uiState.mongoCollections.isNotEmpty()) {
            GoatGlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(strings.dbCollectionsLabel, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    uiState.mongoCollections.forEach { col ->
                        FilterChip(
                            selected = col == selectedCol,
                            onClick = { onSelectCollection(col) },
                            label = { Text("${col.database}.${col.collection}") }
                        )
                    }
                }
            }
        }

        if (selectedCol != null) {
            GoatGlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("${strings.dbDocumentsLabel}: ${selectedCol.database}.${selectedCol.collection}", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = uiState.mongoFilterJson,
                    onValueChange = onFilterChange,
                    label = { Text("JSON Filter (e.g. {\"status\":\"active\"})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onRunFilter(selectedCol) }, enabled = !uiState.isBusy) {
                        Text(strings.dbRunQueryBtn)
                    }
                    if (uiState.readOnlyUnlocked) {
                        OutlinedButton(onClick = { showInsertDialog = true }) {
                            Text(strings.dbInsertDocBtn)
                        }
                    }
                }
            }
        }

        uiState.mongoPageResult?.let { pageRes ->
            GoatGlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = String.format(strings.dbPageInfoFormat, pageRes.page + 1, pageRes.pageSize) +
                            if (pageRes.totalEstimated >= 0) " • ~${pageRes.totalEstimated}" else "",
                        style = MaterialTheme.typography.titleSmall
                    )
                    if (selectedCol != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (pageRes.page > 0) {
                                OutlinedButton(onClick = { onChangePage(selectedCol, pageRes.page - 1) }) { Text("Prev") }
                            }
                            if (pageRes.documents.size >= pageRes.pageSize) {
                                OutlinedButton(onClick = { onChangePage(selectedCol, pageRes.page + 1) }) { Text("Next") }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                pageRes.documents.forEach { doc ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("_id: ${doc.idString}", style = MaterialTheme.typography.labelSmall, color = CyanElectric)
                            Text(doc.prettyJson, style = MonoMetricStyle)
                        }
                        if (uiState.readOnlyUnlocked && selectedCol != null) {
                            Row {
                                IconButton(onClick = { editingDoc = doc }) {
                                    Icon(Icons.Rounded.Edit, contentDescription = strings.edit)
                                }
                                IconButton(onClick = { onRequestDeleteDoc(doc.idString) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = strings.delete, tint = CrimsonAlert)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }

    if (showInsertDialog && selectedCol != null) {
        var jsonText by remember { mutableStateOf("{\n  \"name\": \"example\"\n}") }
        AlertDialog(
            onDismissRequest = { showInsertDialog = false },
            title = { Text(strings.dbInsertDocBtn) },
            text = {
                OutlinedTextField(
                    value = jsonText,
                    onValueChange = { jsonText = it },
                    label = { Text("JSON Document") },
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onInsertDoc(selectedCol, jsonText)
                    showInsertDialog = false
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showInsertDialog = false }) { Text(strings.cancel) } }
        )
    }

    editingDoc?.let { doc ->
        if (selectedCol != null) {
            var jsonText by remember { mutableStateOf(doc.prettyJson) }
            AlertDialog(
                onDismissRequest = { editingDoc = null },
                title = { Text("${strings.edit}: ${doc.idString}") },
                text = {
                    OutlinedTextField(
                        value = jsonText,
                        onValueChange = { jsonText = it },
                        maxLines = 10,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        onUpdateDoc(selectedCol, doc.idString, jsonText)
                        editingDoc = null
                    }) { Text(strings.save) }
                },
                dismissButton = { TextButton(onClick = { editingDoc = null }) { Text(strings.cancel) } }
            )
        }
    }

    val deleteId = uiState.pendingDeleteDocId
    if (deleteId != null && selectedCol != null) {
        AlertDialog(
            onDismissRequest = onDismissDeleteDoc,
            title = { Text(strings.dbConfirmDestructiveTitle) },
            text = { Text("Delete document _id=$deleteId from ${selectedCol.collection}?", style = MonoMetricStyle) },
            confirmButton = {
                Button(
                    onClick = { onConfirmDeleteDoc(selectedCol, deleteId) },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert)
                ) { Text(strings.delete) }
            },
            dismissButton = { TextButton(onClick = onDismissDeleteDoc) { Text(strings.cancel) } }
        )
    }
}
