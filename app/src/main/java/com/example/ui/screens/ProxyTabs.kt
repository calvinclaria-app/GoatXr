package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.local.ApiSourceEntity
import com.example.data.local.ProxyProfileEntity
import com.example.data.local.WebshareAccountEntity
import com.example.data.model.ProtocolType
import com.example.data.model.VerificationStatus
import com.example.security.KeystoreCryptoManager
import com.example.ui.components.CircularFlagBadge
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.TurquoiseVivid
import com.example.ui.theme.VioletAura

@Composable
fun FreeProxyTab(
    proxies: List<ProxyProfileEntity>,
    apiSources: List<ApiSourceEntity>,
    testingIds: Set<String>,
    isBusy: Boolean,
    onRefreshSource: (ApiSourceEntity) -> Unit,
    onSaveSource: (ApiSourceEntity) -> Unit,
    onTestProxy: (ProxyProfileEntity) -> Unit,
    onConnectProxy: (ProxyProfileEntity) -> Unit,
    onToggleFavorite: (ProxyProfileEntity) -> Unit
) {
    val defaultApi = apiSources.firstOrNull { it.isBuiltInDefault } ?: apiSources.firstOrNull()
    var editableUrl by remember(defaultApi?.url) {
        mutableStateOf(defaultApi?.url ?: "https://chillyproxy.com/api/tools/free-proxies?protocol=all&country=ALL")
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(
                modifier = Modifier.widthIn(max = 640.dp),
                highlightBorder = AmberWarn.copy(alpha = 0.5f)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = AmberWarn)
                    Spacer(Modifier.width(8.dp))
                    Text("Untrusted Public Proxies Warning", style = MaterialTheme.typography.titleSmall, color = AmberWarn)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Public free proxies are operated by unknown third parties. Traffic may be logged or unencrypted, and API entries do not guarantee country, latency, or online status until tested.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = "Free Proxy API Source",
                    subtitle = defaultApi?.lastStatusMessage ?: "Ready to fetch"
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = editableUrl,
                    onValueChange = { editableUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("API Endpoint URL") },
                    singleLine = true
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (defaultApi != null) {
                                onSaveSource(defaultApi.copy(url = editableUrl.trim()))
                            }
                        }
                    ) {
                        Text("Save URL")
                    }
                    Button(
                        onClick = {
                            val src = (defaultApi ?: ApiSourceEntity(
                                id = "builtin_chillyproxy",
                                name = "ChillyProxy Free API",
                                url = editableUrl.trim(),
                                isBuiltInDefault = true
                            )).copy(url = editableUrl.trim())
                            onRefreshSource(src)
                        },
                        enabled = !isBusy,
                        modifier = Modifier.testTag("refresh_free_proxies_button")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("Refresh")
                    }
                }
            }
        }

        if (proxies.isEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text("No Cached Free Proxies", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Tap Refresh above to fetch entries from ChillyProxy or your custom API sources.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(proxies, key = { it.id }) { proxy ->
                ProxyEntryCard(
                    proxy = proxy,
                    isTesting = proxy.id in testingIds,
                    onTest = { onTestProxy(proxy) },
                    onConnect = { onConnectProxy(proxy) },
                    onToggleFavorite = { onToggleFavorite(proxy) }
                )
            }
        }
    }
}

@Composable
fun ManualProfilesTab(
    proxies: List<ProxyProfileEntity>,
    testingIds: Set<String>,
    onSave: (
        existingId: String?,
        name: String,
        protocol: ProtocolType,
        host: String,
        port: Int,
        username: String,
        passwordPlain: String,
        sock4UserId: String,
        customDns: String,
        tlsVerify: Boolean,
        supportsUdp: Boolean,
        notes: String
    ) -> Unit,
    onDuplicate: (ProxyProfileEntity) -> Unit,
    onDelete: (String) -> Unit,
    onFavorite: (ProxyProfileEntity) -> Unit,
    onTest: (ProxyProfileEntity) -> Unit,
    onConnect: (ProxyProfileEntity) -> Unit,
    onShowMessage: (String) -> Unit
) {
    var editingProfile by remember { mutableStateOf<ProxyProfileEntity?>(null) }
    var showEditorDialog by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = "Manual Proxy Profiles",
                    subtitle = "SOCKS5, HTTPS, SOCKS4, and HTTP profiles with Keystore-encrypted credentials",
                    trailing = {
                        Button(
                            onClick = {
                                editingProfile = null
                                showEditorDialog = true
                            },
                            modifier = Modifier.testTag("add_manual_proxy_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Create")
                        }
                    }
                )
            }
        }

        if (proxies.isEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text("No Manual Profiles Yet", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Create SOCKS5, HTTPS, SOCKS4, or HTTP profiles manually, or import from GitHub/TXT.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(proxies, key = { it.id }) { proxy ->
                ProxyEntryCard(
                    proxy = proxy,
                    isTesting = proxy.id in testingIds,
                    onTest = { onTest(proxy) },
                    onConnect = { onConnect(proxy) },
                    onToggleFavorite = { onFavorite(proxy) },
                    extraActions = {
                        IconButton(onClick = {
                            editingProfile = proxy
                            showEditorDialog = true
                        }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit profile")
                        }
                        IconButton(onClick = { onDuplicate(proxy) }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate profile")
                        }
                        IconButton(onClick = {
                            val scheme = proxy.protocol.lowercase()
                            val uri = "$scheme://${proxy.host}:${proxy.port}"
                            clipboard.setText(AnnotatedString(uri))
                            onShowMessage("Copied $uri (credentials excluded for safety)")
                        }) {
                            Icon(Icons.Rounded.Key, contentDescription = "Export URI")
                        }
                        IconButton(onClick = { onDelete(proxy.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete profile", tint = CrimsonAlert)
                        }
                    }
                )
            }
        }
    }

    if (showEditorDialog) {
        ManualProxyEditorDialog(
            initial = editingProfile,
            onDismiss = { showEditorDialog = false },
            onSave = { name, proto, host, port, user, pass, s4uid, dns, tls, udp, notes ->
                onSave(editingProfile?.id, name, proto, host, port, user, pass, s4uid, dns, tls, udp, notes)
                showEditorDialog = false
            }
        )
    }
}

@Composable
fun WebshareTab(
    accounts: List<WebshareAccountEntity>,
    proxies: List<ProxyProfileEntity>,
    testingIds: Set<String>,
    isBusy: Boolean,
    onSaveAccount: (String?, String, String) -> Unit,
    onSyncAccount: (WebshareAccountEntity) -> Unit,
    onDeleteAccount: (String) -> Unit,
    onTestProxy: (ProxyProfileEntity) -> Unit,
    onConnectProxy: (ProxyProfileEntity) -> Unit,
    onToggleFavorite: (ProxyProfileEntity) -> Unit
) {
    var profileName by remember { mutableStateOf("") }
    var apiToken by remember { mutableStateOf("") }
    var showToken by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = "Webshare Provider Integration",
                    subtitle = "Official API Token authentication stored via Android Keystore (separated from public proxies)"
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = profileName,
                    onValueChange = { profileName = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Profile Label (e.g. Webshare Pro)") },
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = apiToken,
                    onValueChange = { apiToken = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Webshare API Token") },
                    visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showToken = !showToken }) {
                            Icon(
                                if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle token visibility"
                            )
                        }
                    },
                    singleLine = true
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (apiToken.isNotBlank()) {
                            onSaveAccount(null, profileName, apiToken)
                            profileName = ""
                            apiToken = ""
                        }
                    },
                    enabled = !isBusy && apiToken.isNotBlank()
                ) {
                    Text("Save Encrypted Token & Sync")
                }
            }
        }

        items(accounts, key = { it.id }) { acc ->
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(acc.profileName, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${acc.proxyCount} proxies • ${acc.lastSyncStatus}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { onSyncAccount(acc) }, enabled = !isBusy) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Webshare")
                    }
                    IconButton(onClick = { onDeleteAccount(acc.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete Webshare account", tint = CrimsonAlert)
                    }
                }
            }
        }

        items(proxies, key = { it.id }) { proxy ->
            ProxyEntryCard(
                proxy = proxy,
                isTesting = proxy.id in testingIds,
                onTest = { onTestProxy(proxy) },
                onConnect = { onConnectProxy(proxy) },
                onToggleFavorite = { onToggleFavorite(proxy) }
            )
        }
    }
}

@Composable
private fun ProxyEntryCard(
    proxy: ProxyProfileEntity,
    isTesting: Boolean,
    onTest: () -> Unit,
    onConnect: () -> Unit,
    onToggleFavorite: () -> Unit,
    extraActions: (@Composable () -> Unit)? = null
) {
    val verification = enumValues<VerificationStatus>()
        .firstOrNull { it.name == proxy.verificationStatus } ?: VerificationStatus.UNCHECKED
    val statusColor = when (verification) {
        VerificationStatus.TUNNEL_VERIFIED, VerificationStatus.AUTH_OK -> EmeraldSafe
        VerificationStatus.HANDSHAKE_OK, VerificationStatus.PORT_REACHABLE -> CyanElectric
        VerificationStatus.UNAVAILABLE -> CrimsonAlert
        VerificationStatus.UNCHECKED -> AmberWarn
    }

    GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularFlagBadge(countryCode = proxy.countryCode, size = 36.dp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(proxy.name, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "${proxy.host}:${proxy.port} • ${proxy.countryName}",
                    style = MonoMetricStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    if (proxy.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Favorite",
                    tint = if (proxy.favorite) AmberWarn else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusBadge(text = proxy.protocol, color = CyanElectric)
            StatusBadge(text = verification.label, color = statusColor)
            if (proxy.latencyMs != null) {
                StatusBadge(text = "${proxy.latencyMs} ms", color = TurquoiseVivid)
            }
        }
        if (proxy.notes.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = proxy.notes,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row {
                extraActions?.invoke()
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onTest, enabled = !isTesting) {
                    if (isTesting) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    else Text("Test")
                }
                Button(onClick = onConnect) {
                    Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Connect")
                }
            }
        }
    }
}

@Composable
private fun ManualProxyEditorDialog(
    initial: ProxyProfileEntity?,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        protocol: ProtocolType,
        host: String,
        port: Int,
        username: String,
        passwordPlain: String,
        sock4UserId: String,
        customDns: String,
        tlsVerify: Boolean,
        supportsUdp: Boolean,
        notes: String
    ) -> Unit
) {
    val allowed = listOf(ProtocolType.SOCKS5, ProtocolType.HTTPS, ProtocolType.SOCKS4, ProtocolType.HTTP)
    var protocol by remember {
        mutableStateOf(enumValues<ProtocolType>().firstOrNull { it.name == initial?.protocol } ?: ProtocolType.SOCKS5)
    }
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var host by remember { mutableStateOf(initial?.host.orEmpty()) }
    var portText by remember { mutableStateOf(initial?.port?.toString() ?: "1080") }
    var username by remember { mutableStateOf(initial?.username.orEmpty()) }
    var password by remember {
        mutableStateOf(initial?.encryptedPassword?.let { KeystoreCryptoManager.decrypt(it) }.orEmpty())
    }
    var showPassword by remember { mutableStateOf(false) }
    var sock4UserId by remember { mutableStateOf(initial?.sock4UserId.orEmpty()) }
    var customDns by remember { mutableStateOf(initial?.customDns.orEmpty()) }
    var tlsVerify by remember { mutableStateOf(initial?.tlsVerifyEnabled ?: true) }
    var supportsUdp by remember { mutableStateOf(initial?.supportsUdp ?: false) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Create Manual Proxy" else "Edit ${initial.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    allowed.forEach { p ->
                        FilterChip(
                            selected = protocol == p,
                            onClick = { protocol = p },
                            label = { Text(p.displayName) }
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Profile Name") },
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Host / IP") },
                        modifier = Modifier.weight(2f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Port") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
                if (protocol == ProtocolType.SOCKS4) {
                    OutlinedTextField(
                        value = sock4UserId,
                        onValueChange = { sock4UserId = it },
                        label = { Text("SOCKS4 User ID (optional)") },
                        singleLine = true
                    )
                    Text(
                        text = "Note: SOCKS4 does not support UDP tunneling.",
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberWarn
                    )
                } else {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Username (optional)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password (optional)") },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Reveal password"
                                )
                            }
                        },
                        singleLine = true
                    )
                }
                if (protocol == ProtocolType.SOCKS5) {
                    OutlinedTextField(
                        value = customDns,
                        onValueChange = { customDns = it },
                        label = { Text("Optional DNS (e.g. 1.1.1.1)") },
                        singleLine = true
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = supportsUdp, onCheckedChange = { supportsUdp = it })
                        Text("Server supports SOCKS5 UDP Associate", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (protocol == ProtocolType.HTTPS) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = tlsVerify, onCheckedChange = { tlsVerify = it })
                        Text("Strict TLS Certificate Validation (Required)", style = MaterialTheme.typography.bodySmall)
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes") },
                    maxLines = 2
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val port = portText.toIntOrNull() ?: 0
                    if (host.isNotBlank() && port in 1..65535) {
                        onSave(name, protocol, host, port, username, password, sock4UserId, customDns, true, supportsUdp, notes)
                    }
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
