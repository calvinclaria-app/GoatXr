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
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.FileUploadMetadataEntity
import com.example.data.local.LocalFileMetadataEntity
import com.example.data.repository.FileConfigInspectionResult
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

private enum class FileCenterFilter { ALL, CONFIG, DOCUMENT, ARCHIVE }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FileCenterScreen(
    files: List<LocalFileMetadataEntity>,
    uploadMetadata: List<FileUploadMetadataEntity>,
    cloudAttachmentEnabled: Boolean,
    pendingConfigInspection: FileConfigInspectionResult?,
    onToggleCloudAttachment: (Boolean) -> Unit,
    onPickConfigFile: () -> Unit,
    onPickAttachmentFile: () -> Unit,
    onConfirmSaveConfig: (FileConfigInspectionResult) -> Unit,
    onDismissConfigInspection: () -> Unit,
    onRenameFile: (String, String) -> Unit,
    onDeleteFile: (String) -> Unit,
    onExportFile: (LocalFileMetadataEntity) -> Unit
) {
    val strings = LocalGoatStrings.current
    var filter by remember { mutableStateOf(FileCenterFilter.ALL) }
    var renamingTarget by remember { mutableStateOf<LocalFileMetadataEntity?>(null) }
    var previewTarget by remember { mutableStateOf<LocalFileMetadataEntity?>(null) }

    val uploadByFile = remember(uploadMetadata) { uploadMetadata.associateBy { it.localFileId } }
    val filtered = remember(files, filter) {
        when (filter) {
            FileCenterFilter.ALL -> files
            FileCenterFilter.CONFIG -> files.filter { it.category == "CONFIG" }
            FileCenterFilter.DOCUMENT -> files.filter { it.category == "DOCUMENT" || it.category == "IMAGE" }
            FileCenterFilter.ARCHIVE -> files.filter { it.category == "ARCHIVE" }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("file_center_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = strings.v81.fileCenterTitle,
                    subtitle = strings.v81.fileCenterSubtitle
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onPickConfigFile,
                        modifier = Modifier.testTag("file_center_pick_config_btn")
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.v81.filePickConfigBtn)
                    }
                    OutlinedButton(
                        onClick = onPickAttachmentFile,
                        modifier = Modifier.testTag("file_center_pick_attachment_btn")
                    ) {
                        Icon(Icons.Rounded.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.v81.filePickAttachmentBtn)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.v81.fileCloudToggleTitle, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = strings.v81.fileCloudToggleSub,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = cloudAttachmentEnabled,
                        onCheckedChange = onToggleCloudAttachment,
                        modifier = Modifier.testTag("file_center_cloud_switch")
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = strings.v81.fileCloudBlazeNotice,
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberWarn
                )
            }
        }

        item {
            FlowRow(
                modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = filter == FileCenterFilter.ALL,
                    onClick = { filter = FileCenterFilter.ALL },
                    label = { Text("${strings.v81.fileFilterAll} (${files.size})") }
                )
                FilterChip(
                    selected = filter == FileCenterFilter.CONFIG,
                    onClick = { filter = FileCenterFilter.CONFIG },
                    label = { Text(strings.v81.fileFilterConfigs) }
                )
                FilterChip(
                    selected = filter == FileCenterFilter.DOCUMENT,
                    onClick = { filter = FileCenterFilter.DOCUMENT },
                    label = { Text(strings.v81.fileFilterAttachments) }
                )
                FilterChip(
                    selected = filter == FileCenterFilter.ARCHIVE,
                    onClick = { filter = FileCenterFilter.ARCHIVE },
                    label = { Text(strings.v81.fileFilterArchives) }
                )
            }
        }

        if (filtered.isEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = CyanElectric)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.v81.fileEmptyTitle, style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = strings.v81.fileEmptyBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { item ->
                val upload = uploadByFile[item.id]
                val icon = when (item.category) {
                    "ARCHIVE" -> Icons.Rounded.Archive
                    "IMAGE" -> Icons.Rounded.Image
                    else -> Icons.Rounded.Description
                }
                GoatGlassCard(
                    modifier = Modifier.widthIn(max = 640.dp),
                    onClick = { previewTarget = item }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(icon, contentDescription = item.category, tint = CyanElectric, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(item.displayName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${item.extension.uppercase()} • ${formatFileSize(item.sizeBytes)} • SHA-256 ${item.sha256.take(10)}…",
                                    style = MonoMetricStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        StatusBadge(
                            text = if (upload?.uploadStatus == "PENDING_BLAZE_BILLING") "BLAZE REQUIRED" else "LOCAL",
                            color = if (upload?.uploadStatus == "PENDING_BLAZE_BILLING") AmberWarn else EmeraldSafe
                        )
                    }
                    if (item.redactedSummary.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = item.redactedSummary.take(180),
                            style = MonoMetricStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onExportFile(item) }) {
                            Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.v81.fileExportSafBtn)
                        }
                        IconButton(onClick = { renamingTarget = item }) {
                            Icon(Icons.Rounded.Edit, contentDescription = strings.edit, tint = VioletAura)
                        }
                        IconButton(onClick = { onDeleteFile(item.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = strings.delete, tint = CrimsonAlert)
                        }
                    }
                }
            }
        }
    }

    if (pendingConfigInspection != null) {
        AlertDialog(
            onDismissRequest = onDismissConfigInspection,
            title = { Text("${strings.v81.fileConfigInspectTitle}: ${pendingConfigInspection.fileName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = strings.v81.fileConfigImportNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = AmberWarn
                    )
                    Text(
                        text = String.format(
                            strings.importPreviewCountsFormat,
                            pendingConfigInspection.importPreview.totalEntries,
                            pendingConfigInspection.importPreview.validEntries,
                            pendingConfigInspection.importPreview.duplicateEntries,
                            pendingConfigInspection.importPreview.invalidEntries,
                            pendingConfigInspection.importPreview.unsupportedEntries
                        ),
                        style = MonoMetricStyle
                    )
                    if (pendingConfigInspection.isDuplicateFile) {
                        StatusBadge(text = "SHA-256 DUPLICATE", color = AmberWarn)
                    }
                    Text(
                        text = pendingConfigInspection.maskedPreview.take(500),
                        style = MonoMetricStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = { onConfirmSaveConfig(pendingConfigInspection) }) {
                    Text(strings.v81.fileSaveConfigBtn)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissConfigInspection) { Text(strings.cancel) }
            }
        )
    }

    if (renamingTarget != null) {
        var newName by remember(renamingTarget) { mutableStateOf(renamingTarget?.displayName.orEmpty()) }
        AlertDialog(
            onDismissRequest = { renamingTarget = null },
            title = { Text(strings.v81.fileRenameLabel) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text(strings.v81.fileRenameLabel) }
                )
            },
            confirmButton = {
                Button(onClick = {
                    val target = renamingTarget
                    if (target != null && newName.isNotBlank()) {
                        onRenameFile(target.id, newName)
                    }
                    renamingTarget = null
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { renamingTarget = null }) { Text(strings.cancel) } }
        )
    }

    if (previewTarget != null) {
        val item = previewTarget!!
        AlertDialog(
            onDismissRequest = { previewTarget = null },
            title = { Text(if (item.category == "ARCHIVE") strings.v81.fileZipContentsTitle else item.displayName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("SHA-256: ${item.sha256}", style = MonoMetricStyle)
                    Text("MIME: ${item.mimeType} • ${formatFileSize(item.sizeBytes)}", style = MonoMetricStyle)
                    if (item.redactedSummary.isNotBlank()) {
                        Text(item.redactedSummary, style = MonoMetricStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { previewTarget = null }) { Text("OK") }
            }
        )
    }
}

private fun formatFileSize(bytes: Long): String {
    return when {
        bytes >= 1024 * 1024 -> String.format("%.2f MB", bytes / (1024f * 1024f))
        bytes >= 1024 -> String.format("%.1f KB", bytes / 1024f)
        else -> "$bytes B"
    }
}
