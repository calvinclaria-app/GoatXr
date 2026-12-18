package com.example.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.UploadFile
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.data.local.FileTransferHistoryEntity
import com.example.data.local.ServerProfileEntity
import com.example.data.remote.RemoteFileEntry
import com.example.data.remote.RemotePathUtils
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
import com.example.ui.viewmodel.ServerHubUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FileManagerScreen(
    profiles: List<ServerProfileEntity>,
    selectedProfile: ServerProfileEntity?,
    uiState: ServerHubUiState,
    transferHistory: List<FileTransferHistoryEntity>,
    onSelectProfile: (ServerProfileEntity) -> Unit,
    onBrowse: (ServerProfileEntity, String) -> Unit,
    onCreateFolder: (ServerProfileEntity, String, String) -> Unit,
    onCreateFile: (ServerProfileEntity, String, String) -> Unit,
    onRename: (ServerProfileEntity, RemoteFileEntry, String) -> Unit,
    onCopy: (ServerProfileEntity, RemoteFileEntry, String) -> Unit,
    onDelete: (ServerProfileEntity, RemoteFileEntry) -> Unit,
    onChmod: (ServerProfileEntity, RemoteFileEntry, String) -> Unit,
    onUploadUri: (Context, ServerProfileEntity, String, Uri, String) -> Unit,
    onDownloadUri: (Context, ServerProfileEntity, RemoteFileEntry, Uri) -> Unit,
    onCancelTransfer: () -> Unit,
    onAddProfile: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalGoatStrings.current

    var showCreateFolder by remember { mutableStateOf(false) }
    var showCreateFile by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<RemoteFileEntry?>(null) }
    var copyTarget by remember { mutableStateOf<RemoteFileEntry?>(null) }
    var chmodTarget by remember { mutableStateOf<RemoteFileEntry?>(null) }
    var deleteTarget by remember { mutableStateOf<RemoteFileEntry?>(null) }
    var pendingDownloadEntry by remember { mutableStateOf<RemoteFileEntry?>(null) }

    val uploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val profile = selectedProfile
        if (uri != null && profile != null) {
            val fileName = resolveUriDisplayName(context, uri)
            onUploadUri(context, profile, uiState.currentRemotePath, uri, fileName)
        }
    }

    val downloadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val profile = selectedProfile
        val entry = pendingDownloadEntry
        if (uri != null && profile != null && entry != null) {
            onDownloadUri(context, profile, entry, uri)
        }
        pendingDownloadEntry = null
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("file_manager_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (profiles.isEmpty() || selectedProfile == null) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text(strings.srvEmptyTitle, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(strings.srvSftpPreferred, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = onAddProfile) { Text(strings.srvAddProfile) }
                }
            }
            return@LazyColumn
        }

        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = "${strings.hubTabFiles} • ${selectedProfile.name}",
                    subtitle = uiState.currentRemotePath,
                    trailing = {
                        StatusBadge(
                            text = selectedProfile.protocol,
                            color = if (selectedProfile.protocol.equals("FTP", true)) AmberWarn else EmeraldSafe
                        )
                    }
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    profiles.forEach { p ->
                        FilterChip(
                            selected = p.id == selectedProfile.id,
                            onClick = { onSelectProfile(p) },
                            label = { Text("${p.name} (${p.protocol})") }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(onClick = { onBrowse(selectedProfile, uiState.currentRemotePath) }, enabled = !uiState.isBusy) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.filesRefreshBtn)
                    }
                    OutlinedButton(
                        onClick = { onBrowse(selectedProfile, RemotePathUtils.parentDirectory(uiState.currentRemotePath)) },
                        enabled = !uiState.isBusy && uiState.currentRemotePath != "/"
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("..")
                    }
                    OutlinedButton(onClick = { uploadLauncher.launch(arrayOf("*/*")) }, enabled = !uiState.isBusy) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.filesUploadBtn)
                    }
                    OutlinedButton(onClick = { showCreateFolder = true }, enabled = !uiState.isBusy) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.filesNewFolderBtn)
                    }
                    OutlinedButton(onClick = { showCreateFile = true }, enabled = !uiState.isBusy) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.filesNewFileBtn)
                    }
                }

                if (uiState.transferLabel != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "${uiState.transferLabel} (${uiState.transferBytes} bytes)",
                        style = MonoMetricStyle,
                        color = CyanElectric
                    )
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = onCancelTransfer) { Text(strings.filesCancelTransfer) }
                } else if (uiState.isBusy) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }

        items(uiState.remoteFiles, key = { it.path }) { entry ->
            GoatGlassCard(
                modifier = Modifier.widthIn(max = 640.dp),
                onClick = if (entry.isDirectory) {
                    { onBrowse(selectedProfile, entry.path) }
                } else null
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (entry.isDirectory) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile,
                        contentDescription = null,
                        tint = if (entry.isDirectory) AmberWarn else CyanElectric
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${entry.permissions} • ${entry.sizeBytes} B",
                            style = MonoMetricStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!entry.isDirectory) {
                        IconButton(onClick = {
                            pendingDownloadEntry = entry
                            downloadLauncher.launch(entry.name)
                        }) {
                            Icon(Icons.Rounded.Download, contentDescription = "Download")
                        }
                        IconButton(onClick = { copyTarget = entry }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy")
                        }
                    }
                    IconButton(onClick = { renameTarget = entry }) {
                        Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = "Rename")
                    }
                    if (selectedProfile.protocol.uppercase() in setOf("SFTP", "SSH")) {
                        IconButton(onClick = { chmodTarget = entry }) {
                            Icon(Icons.Rounded.Lock, contentDescription = "Permissions")
                        }
                    }
                    IconButton(onClick = { deleteTarget = entry }) {
                        Icon(Icons.Rounded.Delete, contentDescription = strings.delete, tint = CrimsonAlert)
                    }
                }
            }
        }

        if (transferHistory.isNotEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text(strings.filesTransferHistory, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    transferHistory.take(8).forEach { h ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${h.direction}: ${h.remotePath}",
                                style = MonoMetricStyle,
                                modifier = Modifier.weight(1f)
                            )
                            StatusBadge(
                                text = h.status,
                                color = if (h.status == "SUCCESS") EmeraldSafe else CrimsonAlert
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }
    }

    if (showCreateFolder && selectedProfile != null) {
        SingleNamePromptDialog(
            title = strings.filesNewFolderBtn,
            initial = "",
            onDismiss = { showCreateFolder = false },
            onConfirm = { name ->
                onCreateFolder(selectedProfile, uiState.currentRemotePath, name)
                showCreateFolder = false
            }
        )
    }

    if (showCreateFile && selectedProfile != null) {
        SingleNamePromptDialog(
            title = strings.filesNewFileBtn,
            initial = "",
            onDismiss = { showCreateFile = false },
            onConfirm = { name ->
                onCreateFile(selectedProfile, uiState.currentRemotePath, name)
                showCreateFile = false
            }
        )
    }

    renameTarget?.let { entry ->
        if (selectedProfile != null) {
            SingleNamePromptDialog(
                title = "Rename ${entry.name}",
                initial = entry.name,
                onDismiss = { renameTarget = null },
                onConfirm = { newName ->
                    onRename(selectedProfile, entry, newName)
                    renameTarget = null
                }
            )
        }
    }

    copyTarget?.let { entry ->
        if (selectedProfile != null) {
            SingleNamePromptDialog(
                title = "Copy ${entry.name}",
                initial = "${entry.name}.copy",
                onDismiss = { copyTarget = null },
                onConfirm = { copyName ->
                    onCopy(selectedProfile, entry, copyName)
                    copyTarget = null
                }
            )
        }
    }

    chmodTarget?.let { entry ->
        if (selectedProfile != null) {
            SingleNamePromptDialog(
                title = "chmod ${entry.name} (octal)",
                initial = "644",
                onDismiss = { chmodTarget = null },
                onConfirm = { mode ->
                    onChmod(selectedProfile, entry, mode)
                    chmodTarget = null
                }
            )
        }
    }

    deleteTarget?.let { entry ->
        if (selectedProfile != null) {
            AlertDialog(
                onDismissRequest = { deleteTarget = null },
                title = { Text("${strings.delete}: ${entry.name}") },
                text = { Text(entry.path, style = MonoMetricStyle) },
                confirmButton = {
                    Button(
                        onClick = {
                            onDelete(selectedProfile, entry)
                            deleteTarget = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert)
                    ) { Text(strings.delete) }
                },
                dismissButton = {
                    TextButton(onClick = { deleteTarget = null }) { Text(strings.cancel) }
                }
            )
        }
    }
}

@Composable
private fun SingleNamePromptDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val strings = LocalGoatStrings.current
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true)
        },
        confirmButton = {
            Button(onClick = { if (text.isNotBlank()) onConfirm(text.trim()) }) {
                Text(strings.save)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.cancel) } }
    )
}

private fun resolveUriDisplayName(context: Context, uri: Uri): String {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) {
                val value = cursor.getString(idx)
                if (!value.isNullOrBlank()) return value
            }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "upload.bin" } ?: "upload.bin"
}
