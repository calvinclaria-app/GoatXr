package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.local.ImportHistoryEntity
import com.example.data.local.MTProtoProfileEntity
import com.example.data.local.ProxyProfileEntity
import com.example.data.model.ImportPreviewResult
import com.example.data.model.VerificationStatus
import com.example.security.KeystoreCryptoManager
import com.example.security.UrlSecurityValidator
import com.example.ui.components.CircularFlagBadge
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.example.data.remote.V2RayConfigHelper
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.LocalGoatTokens
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.TurquoiseVivid
import com.example.ui.theme.VioletAura
import com.example.util.DevicePackageHelper
import org.json.JSONArray
import org.json.JSONObject

@Composable
fun TelegramMTProtoTab(
    profiles: List<MTProtoProfileEntity>,
    testingIds: Set<String>,
    onSave: (String?, String, String, Int, String, String, String, String, String) -> Unit,
    onDelete: (String) -> Unit,
    onToggleFavorite: (MTProtoProfileEntity) -> Unit,
    onTest: (MTProtoProfileEntity) -> Unit,
    onParseImport: (String, String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showEditor by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<MTProtoProfileEntity?>(null) }
    var tgUriInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = "Telegram MTProto",
                    subtitle = "Dedicated Telegram proxy center — does not route other Android apps",
                    trailing = {
                        Button(onClick = {
                            editingItem = null
                            showEditor = true
                        }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add")
                        }
                    }
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Secrets are encrypted at rest via Android Keystore. Selecting Open in Telegram launches Telegram's official tg://proxy confirmation prompt.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = tgUriInput,
                        onValueChange = { tgUriInput = it },
                        modifier = Modifier.weight(1f),
                        label = { Text("Paste tg://proxy?server=... URI") },
                        singleLine = true
                    )
                    OutlinedButton(onClick = {
                        if (tgUriInput.isNotBlank()) {
                            onParseImport(tgUriInput.trim(), "Telegram URI")
                            tgUriInput = ""
                            onShowMessage("Parsed URI — review in Import & Export tab or save directly.")
                        }
                    }) {
                        Text("Parse")
                    }
                }
            }
        }

        if (profiles.isEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text("No MTProto Proxies Saved", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Tap Add to create a Telegram MTProto configuration or import a tg://proxy link.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(profiles, key = { it.id }) { item ->
                val secretPlain = remember(item.encryptedSecret) {
                    KeystoreCryptoManager.decrypt(item.encryptedSecret)
                }
                val isTesting = item.id in testingIds
                val testEnum = enumValues<VerificationStatus>()
                    .firstOrNull { it.name == item.lastTestStatus } ?: VerificationStatus.UNCHECKED

                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularFlagBadge(countryCode = item.countryCode, size = 36.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${item.server}:${item.port} • ${item.city}, ${item.countryName}",
                                style = MonoMetricStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onToggleFavorite(item) }) {
                            Icon(
                                if (item.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = "Favorite MTProto",
                                tint = if (item.favorite) AmberWarn else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusBadge(
                            text = if (secretPlain.isNotBlank()) "Secret Encrypted" else "Missing Secret",
                            color = if (secretPlain.isNotBlank()) TurquoiseVivid else CrimsonAlert
                        )
                        StatusBadge(
                            text = testEnum.label,
                            color = if (testEnum == VerificationStatus.PORT_REACHABLE) CyanElectric else AmberWarn
                        )
                        if (item.latencyMs != null) {
                            StatusBadge(text = "${item.latencyMs} ms", color = EmeraldSafe)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row {
                            IconButton(onClick = {
                                editingItem = item
                                showEditor = true
                            }) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit MTProto")
                            }
                            IconButton(onClick = {
                                val uri = DevicePackageHelper.buildTelegramProxyUri(item.server, item.port, secretPlain)
                                clipboard.setText(AnnotatedString(uri))
                                onShowMessage("Copied tg://proxy URI")
                            }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy MTProto URI")
                            }
                            IconButton(onClick = { onDelete(item.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete MTProto", tint = CrimsonAlert)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onTest(item) }, enabled = !isTesting) {
                                if (isTesting) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                else Text("Test")
                            }
                            Button(onClick = {
                                if (!DevicePackageHelper.isTelegramInstalled(context)) {
                                    onShowMessage("Telegram app not detected on this device.")
                                } else {
                                    DevicePackageHelper.openTelegramProxy(context, item.server, item.port, secretPlain)
                                        .onFailure { onShowMessage("Unable to launch Telegram: ${it.localizedMessage}") }
                                }
                            }) {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Open in Telegram")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        MTProtoEditorDialog(
            initial = editingItem,
            onDismiss = { showEditor = false },
            onSave = { name, server, port, secret, cc, cn, city, desc ->
                onSave(editingItem?.id, name, server, port, secret, cc, cn, city, desc)
                showEditor = false
            }
        )
    }
}

@Composable
fun ImportExportTab(
    proxies: List<ProxyProfileEntity>,
    mtprotos: List<MTProtoProfileEntity>,
    importPreview: ImportPreviewResult?,
    importHistory: List<ImportHistoryEntity>,
    isBusy: Boolean,
    onParseRawText: (String, String) -> Unit,
    onFetchUrl: (String, Boolean) -> Unit,
    onToggleCandidate: (String) -> Unit,
    onSelectAllValid: (Boolean) -> Unit,
    onRemoveDuplicates: () -> Unit,
    onCommitImport: (String) -> Unit,
    onClearPreview: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val tokens = LocalGoatTokens.current
    var remoteUrl by remember { mutableStateOf("") }
    var allowInsecureHttp by remember { mutableStateOf(false) }
    var pastedConfig by remember { mutableStateOf("") }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (text.length > 2 * 1024 * 1024) {
                    onShowMessage("Selected file exceeds 2 MB safety limit.")
                } else {
                    onParseRawText(text, uri.lastPathSegment ?: "Local File")
                }
            }.onFailure {
                onShowMessage("Failed to read file: ${it.localizedMessage}")
            }
        }
    }

    val exportFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val json = JSONObject().apply {
                    put("app", "GoatXr")
                    put("profiles", JSONArray().apply {
                        proxies.filter { it.sourceType != "FREE_PROXY_API" }.forEach { p ->
                            put(JSONObject().apply {
                                put("name", p.name)
                                put("protocol", p.protocol)
                                put("host", p.host)
                                put("port", p.port)
                            })
                        }
                    })
                    put("mtproto_count", mtprotos.size)
                }.toString(2)
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(json) }
                onShowMessage("Exported non-secret profile catalog successfully.")
            }.onFailure {
                onShowMessage("Export failed: ${it.localizedMessage}")
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = "Import & Export Center",
                    subtitle = "V2Ray JSON, VLESS, VMess, Trojan, Shadowsocks/Outline, WireGuard, OpenVPN, SOCKS4/5, HTTP/HTTPS, TXT"
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("V2Ray JSON", "VLESS", "VMess", "Trojan", "Outline/SS", "WireGuard", "OpenVPN", "SOCKS4/5", "HTTP/S", "TXT")
                        .forEach { fmt ->
                            StatusBadge(text = fmt, color = CyanElectric)
                        }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            filePicker.launch(arrayOf("text/*", "application/json", "application/octet-stream", "*/*"))
                        },
                        modifier = Modifier.testTag("pick_local_import_file")
                    ) {
                        Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import File")
                    }
                    OutlinedButton(onClick = { exportFileLauncher.launch("goatxr_profiles_export.json") }) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export JSON")
                    }
                }
            }
        }

        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Text("Import from URL (HTTPS Verified)", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = remoteUrl,
                    onValueChange = { remoteUrl = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_url_input"),
                    label = { Text("https://raw.githubusercontent.com/...") },
                    leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                    singleLine = true
                )
                val rawSuggestion = remember(remoteUrl) { UrlSecurityValidator.detectGitHubHtmlUrl(remoteUrl) }
                if (rawSuggestion != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "GitHub HTML blob URL detected. A direct raw-file URL is required.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AmberWarn
                    )
                    TextButton(onClick = { remoteUrl = rawSuggestion }) {
                        Text("Convert to raw.githubusercontent.com URL")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = allowInsecureHttp, onCheckedChange = { allowInsecureHttp = it })
                    Text("Allow insecure http:// source (explicit consent)", style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    onClick = { onFetchUrl(remoteUrl.trim(), allowInsecureHttp) },
                    enabled = !isBusy && remoteUrl.isNotBlank(),
                    modifier = Modifier.testTag("import_fetch_url_button")
                ) {
                    if (isBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import URL & Preview")
                }
            }
        }

        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Text("Paste Config Text or URIs", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val clip = clipboard.getText()?.text.orEmpty()
                            if (clip.isBlank()) {
                                onShowMessage("Clipboard is empty.")
                            } else {
                                pastedConfig = clip
                            }
                        },
                        modifier = Modifier.testTag("import_paste_clipboard_button")
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Paste")
                    }
                    OutlinedButton(
                        onClick = {
                            V2RayConfigHelper.formatJsonIfValid(pastedConfig)
                                .onSuccess { pastedConfig = it }
                                .onFailure { onShowMessage(it.message ?: "Not JSON") }
                        },
                        enabled = pastedConfig.isNotBlank(),
                        modifier = Modifier.testTag("import_format_json_button")
                    ) {
                        Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Format JSON")
                    }
                    TextButton(
                        onClick = { pastedConfig = "" },
                        enabled = pastedConfig.isNotBlank()
                    ) {
                        Icon(Icons.Rounded.Clear, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clear")
                    }
                }
                Spacer(Modifier.height(6.dp))
                val boxBg = if (tokens.effectiveDark) Color(0xFF050B16) else Color(0xFFF8FAFC)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 230.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(boxBg)
                        .border(1.dp, CyanElectric.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    if (pastedConfig.isEmpty()) {
                        Text(
                            text = "V2Ray JSON, vless://, vmess://, trojan://, ss://, WireGuard [Interface], OpenVPN .ovpn, socks5://, http://",
                            style = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = tokens.cardSecondaryContentColor.copy(alpha = 0.65f)
                            )
                        )
                    }
                    BasicTextField(
                        value = pastedConfig,
                        onValueChange = { pastedConfig = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 96.dp)
                            .testTag("import_paste_text_field"),
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = tokens.cardContentColor
                        ),
                        cursorBrush = SolidColor(CyanElectric),
                        visualTransformation = remember(tokens.effectiveDark) {
                            JsonSyntaxHighlightTransformation(tokens.effectiveDark)
                        }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { onParseRawText(pastedConfig, "Pasted Text") },
                    enabled = pastedConfig.isNotBlank(),
                    modifier = Modifier.testTag("import_validate_paste_button")
                ) {
                    Text("Validate & Preview Paste")
                }
            }
        }

        // Import Review & Preview Interface
        if (importPreview != null) {
            item {
                GoatGlassCard(
                    modifier = Modifier.widthIn(max = 640.dp),
                    highlightBorder = CyanElectric
                ) {
                    SectionHeader(
                        title = "Import Review & Preview",
                        subtitle = importPreview.sourceLabel
                    )
                    if (importPreview.warningMessage != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(importPreview.warningMessage, style = MaterialTheme.typography.bodySmall, color = AmberWarn)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Total: ${importPreview.totalEntries} • Valid: ${importPreview.validEntries} • Duplicates: ${importPreview.duplicateEntries} • Invalid: ${importPreview.invalidEntries} • Unsupported: ${importPreview.unsupportedEntries}",
                        style = MonoMetricStyle,
                        color = TurquoiseVivid
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onSelectAllValid(true) }) { Text("Select Valid") }
                        OutlinedButton(onClick = onRemoveDuplicates) { Text("Drop Duplicates") }
                        TextButton(onClick = onClearPreview) { Text("Clear") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { onCommitImport("MANUAL_PREVIEW") },
                        enabled = importPreview.candidates.any { it.selectedForImport && it.isValid },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save Selected (${importPreview.candidates.count { it.selectedForImport && it.isValid }}) to Library")
                    }
                }
            }

            items(importPreview.candidates, key = { it.id }) { cand ->
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp), contentPadding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = cand.selectedForImport,
                            onCheckedChange = { onToggleCandidate(cand.id) },
                            enabled = cand.isValid && !cand.isUnsupported
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(cand.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = if (cand.host.isNotBlank()) "${cand.rawScheme} • ${cand.host}:${cand.port}" else cand.rawScheme,
                                style = MonoMetricStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = cand.validationNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = when {
                                    cand.isUnsupported -> VioletAura
                                    cand.isDuplicate -> AmberWarn
                                    !cand.isValid -> CrimsonAlert
                                    else -> EmeraldSafe
                                }
                            )
                        }
                    }
                }
            }
        }

        if (importHistory.isNotEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text("Recent Import History", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    importHistory.take(5).forEach { h ->
                        Text(
                            text = "${h.sourceLabel}: imported ${h.importedEntries}/${h.totalEntries} (dup ${h.duplicateEntries}, invalid ${h.invalidEntries})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MTProtoEditorDialog(
    initial: MTProtoProfileEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, Int, String, String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var server by remember { mutableStateOf(initial?.server.orEmpty()) }
    var portText by remember { mutableStateOf(initial?.port?.toString() ?: "443") }
    var secret by remember { mutableStateOf(initial?.encryptedSecret?.let { KeystoreCryptoManager.decrypt(it) }.orEmpty()) }
    var countryCode by remember { mutableStateOf(initial?.countryCode ?: "UN") }
    var countryName by remember { mutableStateOf(initial?.countryName ?: "Unknown") }
    var city by remember { mutableStateOf(initial?.city ?: "Unknown") }
    var description by remember { mutableStateOf(initial?.description.orEmpty()) }
    var revealSecret by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add MTProto Proxy" else "Edit MTProto Proxy") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Profile Name") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = server, onValueChange = { server = it }, label = { Text("Server") }, modifier = Modifier.weight(2f), singleLine = true)
                    OutlinedTextField(value = portText, onValueChange = { portText = it.filter { ch -> ch.isDigit() } }, label = { Text("Port") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                OutlinedTextField(
                    value = secret,
                    onValueChange = { secret = it },
                    label = { Text("MTProto Secret") },
                    visualTransformation = if (revealSecret) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = countryCode, onValueChange = { countryCode = it.take(2) }, label = { Text("ISO") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = countryName, onValueChange = { countryName = it }, label = { Text("Country") }, modifier = Modifier.weight(2f), singleLine = true)
                }
                OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text("City") }, singleLine = true)
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description (optional)") }, maxLines = 2)
            }
        },
        confirmButton = {
            Button(onClick = {
                val port = portText.toIntOrNull() ?: 0
                if (server.isNotBlank() && port in 1..65535 && secret.isNotBlank()) {
                    onSave(name, server, port, secret, countryCode, countryName, city, description)
                }
            }) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
