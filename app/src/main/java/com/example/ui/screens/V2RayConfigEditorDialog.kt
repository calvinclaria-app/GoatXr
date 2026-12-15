package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.VpnProfileEntity
import com.example.data.model.ProtocolType
import com.example.data.remote.V2RayConfigHelper
import com.example.data.remote.V2RayValidationResult
import com.example.data.remote.ValidatedV2RayPreview
import com.example.security.KeystoreCryptoManager
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.LocalGoatTokens
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.VioletAura

/**
 * Lightweight, theme-aware JSON syntax highlighter preserving exact character offsets.
 */
class JsonSyntaxHighlightTransformation(private val isDark: Boolean) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val trimmed = raw.trimStart()
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) {
            return TransformedText(text, OffsetMapping.Identity)
        }
        val keyColor = if (isDark) Color(0xFF38BDF8) else Color(0xFF0369A1)
        val stringColor = if (isDark) Color(0xFF34D399) else Color(0xFF047857)
        val numberColor = if (isDark) Color(0xFFFBBF24) else Color(0xFFB45309)
        val boolColor = if (isDark) Color(0xFFC084FC) else Color(0xFF7E22CE)
        val punctColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF475569)

        val highlighted = buildAnnotatedString {
            append(raw)
            var i = 0
            while (i < raw.length) {
                val ch = raw[i]
                when {
                    ch == '"' -> {
                        val start = i
                        i++
                        while (i < raw.length) {
                            if (raw[i] == '\\') {
                                i += 2
                            } else if (raw[i] == '"') {
                                i++
                                break
                            } else {
                                i++
                            }
                        }
                        val end = i.coerceAtMost(raw.length)
                        var look = end
                        while (look < raw.length && raw[look].isWhitespace()) look++
                        val isKey = look < raw.length && raw[look] == ':'
                        addStyle(SpanStyle(color = if (isKey) keyColor else stringColor), start, end)
                    }
                    ch in setOf('{', '}', '[', ']', ':', ',') -> {
                        addStyle(SpanStyle(color = punctColor, fontWeight = FontWeight.Bold), i, i + 1)
                        i++
                    }
                    ch == '-' || ch.isDigit() -> {
                        val start = i
                        while (i < raw.length && (raw[i].isDigit() || raw[i] in setOf('.', 'e', 'E', '+', '-'))) i++
                        addStyle(SpanStyle(color = numberColor), start, i)
                    }
                    raw.startsWith("true", i) -> {
                        addStyle(SpanStyle(color = boolColor, fontWeight = FontWeight.SemiBold), i, i + 4)
                        i += 4
                    }
                    raw.startsWith("false", i) -> {
                        addStyle(SpanStyle(color = boolColor, fontWeight = FontWeight.SemiBold), i, i + 5)
                        i += 5
                    }
                    raw.startsWith("null", i) -> {
                        addStyle(SpanStyle(color = boolColor, fontWeight = FontWeight.SemiBold), i, i + 4)
                        i += 4
                    }
                    else -> i++
                }
            }
        }
        return TransformedText(highlighted, OffsetMapping.Identity)
    }
}

@Composable
fun ModernVpnConfigEditorDialog(
    initial: VpnProfileEntity?,
    onDismiss: () -> Unit,
    onSave: (String, ProtocolType, String, Int, String, String, String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val tokens = LocalGoatTokens.current

    var profileName by remember { mutableStateOf(initial?.name.orEmpty()) }
    var configText by remember {
        mutableStateOf(initial?.encryptedConfigBlob?.let { KeystoreCryptoManager.decrypt(it) }.orEmpty())
    }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }
    var validationResult by remember { mutableStateOf<V2RayValidationResult?>(null) }
    var validatedSnapshot by remember { mutableStateOf<String?>(null) }
    var toolbarMessage by remember { mutableStateOf<String?>(null) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (text.length > 2 * 1024 * 1024) {
                    toolbarMessage = "Selected file exceeds 2 MB safety limit."
                } else {
                    configText = text
                    validationResult = V2RayConfigHelper.validateAndParseConfig(text, profileName)
                    validatedSnapshot = if (validationResult?.isValid == true) text else null
                    toolbarMessage = "Loaded ${uri.lastPathSegment ?: "file"}"
                }
            }.onFailure {
                toolbarMessage = "Unable to read file: ${it.localizedMessage}"
            }
        }
    }

    val isCurrentTextValidated = validationResult?.isValid == true &&
        validationResult?.preview != null &&
        validatedSnapshot == configText

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 18.dp),
            shape = RoundedCornerShape(tokens.cardCorner),
            color = tokens.cardTint.copy(alpha = 0.98f),
            contentColor = tokens.cardContentColor,
            border = BorderStroke(1.2.dp, CyanElectric.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (initial == null) "Modern V2Ray & VPN Config Editor" else "Edit ${initial.name}",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "V2Ray JSON, VLESS, VMess, Trojan, Shadowsocks, WireGuard, OpenVPN",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.cardSecondaryContentColor
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close editor")
                    }
                }

                OutlinedTextField(
                    value = profileName,
                    onValueChange = { profileName = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_profile_name_input"),
                    label = { Text("Profile Name (auto-filled if blank)") },
                    singleLine = true
                )

                // Top Toolbar: Paste, Import File, Format JSON, Validate, Clear
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ToolbarActionChip(
                        icon = Icons.Rounded.ContentPaste,
                        label = "Paste",
                        testTag = "editor_paste_button",
                        onClick = {
                            val clip = clipboard.getText()?.text.orEmpty()
                            if (clip.isBlank()) {
                                toolbarMessage = "Clipboard is empty."
                            } else {
                                configText = clip
                                validationResult = null
                                validatedSnapshot = null
                                toolbarMessage = "Pasted ${clip.length} chars — tap Validate."
                            }
                        }
                    )
                    ToolbarActionChip(
                        icon = Icons.Rounded.FileOpen,
                        label = "Import File",
                        testTag = "editor_import_file_button",
                        onClick = {
                            filePicker.launch(arrayOf("application/json", "text/*", "application/octet-stream", "*/*"))
                        }
                    )
                    ToolbarActionChip(
                        icon = Icons.Rounded.AutoFixHigh,
                        label = "Format JSON",
                        testTag = "editor_format_json_button",
                        onClick = {
                            V2RayConfigHelper.formatJsonIfValid(configText)
                                .onSuccess { formatted ->
                                    configText = formatted
                                    validationResult = null
                                    validatedSnapshot = null
                                    toolbarMessage = "JSON formatted cleanly — tap Validate."
                                }
                                .onFailure { err ->
                                    toolbarMessage = err.message
                                }
                        }
                    )
                    ToolbarActionChip(
                        icon = Icons.Rounded.VerifiedUser,
                        label = "Validate",
                        accent = CyanElectric,
                        testTag = "editor_validate_button",
                        onClick = {
                            val result = V2RayConfigHelper.validateAndParseConfig(configText, profileName)
                            validationResult = result
                            validatedSnapshot = if (result.isValid) configText else null
                            toolbarMessage = if (result.isValid) {
                                result.preview?.let { p ->
                                    if (profileName.isBlank()) profileName = p.profileName
                                }
                                "Configuration validated."
                            } else {
                                "Validation failed."
                            }
                        }
                    )
                    ToolbarActionChip(
                        icon = Icons.Rounded.Clear,
                        label = "Clear",
                        accent = CrimsonAlert,
                        testTag = "editor_clear_button",
                        onClick = {
                            configText = ""
                            validationResult = null
                            validatedSnapshot = null
                            toolbarMessage = null
                        }
                    )
                }

                if (toolbarMessage != null) {
                    Text(
                        text = toolbarMessage!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (validationResult?.isValid == false) CrimsonAlert else CyanElectric
                    )
                }

                // Wide, bounded auto-height scrollable monospace editor with JSON syntax highlighting
                val editorBg = if (tokens.effectiveDark) Color(0xFF050B16) else Color(0xFFF8FAFC)
                val editorBorder = when {
                    validationResult?.isValid == false -> CrimsonAlert
                    isCurrentTextValidated -> EmeraldSafe
                    else -> CyanElectric.copy(alpha = 0.45f)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = 280.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(editorBg)
                        .border(1.2.dp, editorBorder, RoundedCornerShape(12.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp)
                ) {
                    if (configText.isEmpty()) {
                        Text(
                            text = "Paste V2Ray JSON ({\"outbounds\": [...]}),\nvless://..., vmess://..., trojan://..., ss://...,\nWireGuard [Interface]/[Peer], or OpenVPN .ovpn",
                            style = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = tokens.cardSecondaryContentColor.copy(alpha = 0.65f)
                            )
                        )
                    }
                    BasicTextField(
                        value = configText,
                        onValueChange = { updated ->
                            configText = updated
                            if (validatedSnapshot != updated) {
                                validationResult = null
                                validatedSnapshot = null
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 136.dp)
                            .testTag("v2ray_config_editor_input"),
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            color = tokens.cardContentColor
                        ),
                        cursorBrush = SolidColor(CyanElectric),
                        visualTransformation = remember(tokens.effectiveDark) {
                            JsonSyntaxHighlightTransformation(tokens.effectiveDark)
                        }
                    )
                }

                // Validation Errors Card
                val currentValidation = validationResult
                if (currentValidation != null && !currentValidation.isValid) {
                    GoatGlassCard(
                        highlightBorder = CrimsonAlert.copy(alpha = 0.7f),
                        contentPadding = 10.dp
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = CrimsonAlert, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Validation Errors (Not Saved)",
                                style = MaterialTheme.typography.titleSmall,
                                color = CrimsonAlert
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        currentValidation.errors.forEach { err ->
                            Text(
                                text = "• $err",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.cardContentColor
                            )
                        }
                    }
                }

                // Validated Preview Card with Masked Credentials
                val preview = currentValidation?.preview
                if (isCurrentTextValidated && preview != null) {
                    ValidatedConfigPreviewCard(preview = preview)
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Notes (optional)") },
                    singleLine = true
                )

                // Footer Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("Cancel")
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val p = preview ?: return@Button
                            val finalName = profileName.trim().ifBlank { p.profileName }
                            val transportUpper = if (p.transport.contains("udp", ignoreCase = true)) "UDP" else "TCP"
                            onSave(
                                finalName,
                                p.protocol,
                                p.host,
                                p.port,
                                transportUpper,
                                p.canonicalConfig,
                                notes
                            )
                        },
                        enabled = isCurrentTextValidated,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("editor_save_button")
                    ) {
                        Text("Save Profile")
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolbarActionChip(
    icon: ImageVector,
    label: String,
    testTag: String,
    accent: Color? = null,
    onClick: () -> Unit
) {
    FilterChip(
        selected = accent != null && accent == CyanElectric,
        onClick = onClick,
        modifier = Modifier.testTag(testTag),
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accent ?: LocalGoatTokens.current.cardContentColor,
                modifier = Modifier.size(16.dp)
            )
        },
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1
            )
        }
    )
}

@Composable
private fun ValidatedConfigPreviewCard(preview: ValidatedV2RayPreview) {
    val tokens = LocalGoatTokens.current
    GoatGlassCard(
        highlightBorder = EmeraldSafe.copy(alpha = 0.7f),
        contentPadding = 12.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = EmeraldSafe, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Validated Profile Preview",
                    style = MaterialTheme.typography.titleSmall,
                    color = EmeraldSafe
                )
            }
            StatusBadge(text = preview.protocolSubtype, color = VioletAura)
        }
        Spacer(Modifier.height(6.dp))
        PreviewField("Profile Name", preview.profileName)
        PreviewField("Protocol", "${preview.protocol.displayName} (${preview.protocolSubtype})")
        PreviewField("Server", preview.host, mono = true)
        PreviewField("Port", preview.port.toString(), mono = true)
        PreviewField("TLS / Security", preview.tlsInfo)
        PreviewField("Transport", preview.transport.uppercase())
        PreviewField("Credentials (Masked)", preview.maskedCredential, mono = true, accent = AmberWarn)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Secrets stay encrypted via Android Keystore and are masked in preview. Tap Save Profile to store (inactive until connected).",
            style = MaterialTheme.typography.labelSmall,
            color = tokens.cardSecondaryContentColor
        )
    }
}

@Composable
private fun PreviewField(
    label: String,
    value: String,
    mono: Boolean = false,
    accent: Color? = null
) {
    val tokens = LocalGoatTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tokens.cardSecondaryContentColor
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            style = if (mono) MonoMetricStyle.copy(fontSize = 12.sp) else MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = accent ?: tokens.cardContentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
