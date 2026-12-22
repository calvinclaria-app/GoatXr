package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ApiSourceEntity
import com.example.data.local.ProxyProfileEntity
import com.example.data.local.WebshareAccountEntity
import com.example.data.model.NetworkStatus
import com.example.data.model.ProtocolType
import com.example.data.model.ProxyPingState
import com.example.data.model.VerificationStatus
import com.example.i18n.GoatStrings
import com.example.i18n.LocalGoatStrings
import com.example.security.KeystoreCryptoManager
import com.example.ui.components.CountryFlag
import com.example.ui.components.CountryFlagUtils
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.LocalGoatTokens
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.TurquoiseVivid
import com.example.ui.theme.VioletAura

private enum class ProxyUsabilityFilter {
    ALL,
    TCP_REACHABLE,
    PROTOCOL_VERIFIED
}

private enum class ProxySortOption {
    LOWEST_PING,
    VERIFIED_FIRST,
    FAVORITES_FIRST
}

@Composable
fun FreeProxyTab(
    proxies: List<ProxyProfileEntity>,
    apiSources: List<ApiSourceEntity>,
    testingIds: Set<String>,
    pingingIds: Set<String>,
    loadingSourceIds: Set<String> = emptySet(),
    sourceFetchStates: Map<String, com.example.data.remote.ProviderFetchState> = emptyMap(),
    isBusy: Boolean,
    onRefreshAllProviders: () -> Unit,
    onRefreshSource: (ApiSourceEntity) -> Unit,
    onStartAutoPing: (List<ProxyProfileEntity>) -> Unit,
    onCancelAutoPing: () -> Unit,
    onTestProxy: (ProxyProfileEntity) -> Unit,
    onConnectProxy: (ProxyProfileEntity) -> Unit,
    onToggleFavorite: (ProxyProfileEntity) -> Unit,
    quarantinedCount: Int = 0,
    onOpenQuarantine: () -> Unit = {},
    onOpenManualImport: () -> Unit = {},
    onSelectBestVerified: () -> Unit = {},
    proxMintQuery: com.example.data.remote.ProxMintQuery = com.example.data.remote.ProxMintQuery(),
    proxMintResult: com.example.data.remote.ProxMintPageResult? = null,
    isProxMintLoading: Boolean = false,
    onProxMintQueryChange: (com.example.data.remote.ProxMintQuery) -> Unit = {},
    onRefreshProxMint: (Boolean) -> Unit = {},
    onImportProxMint: () -> Unit = {},
    onTestProxMintImported: () -> Unit = {}
) {
    val strings = LocalGoatStrings.current
    val tokens = LocalGoatTokens.current

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedProtocol by rememberSaveable { mutableStateOf("ALL") }
    var selectedProvider by rememberSaveable { mutableStateOf("ALL") }
    var usabilityFilter by rememberSaveable { mutableStateOf(ProxyUsabilityFilter.ALL) }
    var sortOption by rememberSaveable { mutableStateOf(ProxySortOption.LOWEST_PING) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var showSources by rememberSaveable { mutableStateOf(false) }

    val providerNames = remember(proxies, apiSources) {
        val fromProxies = proxies.mapNotNull { it.providerName.takeIf { name -> name.isNotBlank() } }
        val fromSources = apiSources.map { it.name }
        (listOf("ALL") + (fromSources + fromProxies).distinct())
    }

    val filteredProxies = remember(
        proxies,
        searchQuery,
        selectedProtocol,
        selectedProvider,
        usabilityFilter,
        sortOption
    ) {
        filterAndSortProxies(
            proxies = proxies,
            query = searchQuery,
            protocol = selectedProtocol,
            provider = selectedProvider,
            usability = usabilityFilter,
            sort = sortOption
        )
    }

    // Automatically trigger controlled TCP ping measurements when proxy list loads or changes
    val proxyIdsSignature = remember(proxies) {
        proxies.take(40).joinToString(",") { it.id }
    }
    LaunchedEffect(proxyIdsSignature) {
        if (proxies.isNotEmpty()) {
            onStartAutoPing(proxies)
        }
    }

    // Cancel active ping probes cleanly when leaving the screen
    DisposableEffect(Unit) {
        onDispose {
            onCancelAutoPing()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // V22.2 Compact Top Action Toolbar: [Proxy Ekle] [Yenile] [Tara] [Test]
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 680.dp), contentPadding = 10.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onOpenManualImport,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("compact_toolbar_add_proxy")
                    ) {
                        Text("Proxy Ekle", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = {
                            onCancelAutoPing()
                            onRefreshAllProviders()
                        },
                        enabled = !isBusy,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("refresh_free_proxies_button")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 1.8.dp)
                        } else {
                            Text("Yenile", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    OutlinedButton(
                        onClick = { onStartAutoPing(proxies) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("compact_toolbar_scan_proxies")
                    ) {
                        Text("Tara", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onSelectBestVerified,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("smart_select_best_verified_button")
                    ) {
                        Text("Test", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }

                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("proxy_search_input"),
                        placeholder = { Text("Proxy ara...", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = strings.proxyFilterSearchHint, modifier = Modifier.size(18.dp)) },
                        singleLine = true
                    )
                    IconButton(
                        onClick = { showFilters = !showFilters },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("proxy_toggle_filters_button")
                    ) {
                        Icon(
                            Icons.Rounded.FilterList,
                            contentDescription = "Filtreler",
                            tint = if (showFilters) CyanElectric else tokens.cardSecondaryContentColor
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${filteredProxies.size}/${proxies.size} sunucu • Karantina: $quarantinedCount",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.cardSecondaryContentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { showSources = !showSources },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(
                            text = if (showSources) "Kaynakları Gizle" else "Kaynaklar & ProxMint",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }

                if (showSources) {
                    Spacer(Modifier.height(6.dp))
                    val proxMintProxies = proxies.filter { it.providerName == com.example.data.remote.ProxMintProvider.PROVIDER_NAME }
                    val validatedCount = proxMintProxies.count {
                        it.verificationStatus == VerificationStatus.HANDSHAKE_OK.name ||
                            it.verificationStatus == VerificationStatus.TUNNEL_VERIFIED.name
                    }
                    val failedCount = proxMintProxies.count {
                        it.verificationStatus == VerificationStatus.UNAVAILABLE.name
                    }
                    com.example.ui.components.ProxMintProviderCard(
                        query = proxMintQuery,
                        lastResult = proxMintResult,
                        isLoading = isProxMintLoading,
                        validatedCount = validatedCount,
                        failedCount = failedCount,
                        onQueryChange = onProxMintQueryChange,
                        onRefresh = onRefreshProxMint,
                        onImportCurrent = onImportProxMint,
                        onTestImported = onTestProxMintImported
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = strings.proxyWarningBody,
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberWarn
                    )
                }

                if (showSources && apiSources.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        apiSources.forEach { src ->
                            val fetchState = sourceFetchStates[src.id]
                            val isSourceLoading = src.id in loadingSourceIds ||
                                fetchState == com.example.data.remote.ProviderFetchState.LOADING ||
                                fetchState == com.example.data.remote.ProviderFetchState.RETRYING
                            val isRetrying = fetchState == com.example.data.remote.ProviderFetchState.RETRYING
                            val isPartial = fetchState == com.example.data.remote.ProviderFetchState.PARTIALLY_LOADED
                            val hasError = fetchState == com.example.data.remote.ProviderFetchState.FAILED ||
                                src.lastStatusMessage.startsWith("HTTP ") ||
                                src.lastStatusMessage.startsWith("Hata") ||
                                src.lastStatusMessage.startsWith("TLS ") ||
                                src.lastStatusMessage.startsWith("İçerik ") ||
                                src.lastStatusMessage.startsWith("Zaman") ||
                                src.lastStatusMessage.startsWith("Engellendi")
                            val badgeColor = when {
                                !src.enabled -> AmberWarn
                                isRetrying -> AmberWarn
                                isSourceLoading -> CyanElectric
                                hasError -> CrimsonAlert
                                isPartial -> AmberWarn
                                fetchState == com.example.data.remote.ProviderFetchState.LOADED ||
                                    fetchState == com.example.data.remote.ProviderFetchState.CONNECTED ||
                                    src.lastEntryCount > 0 -> EmeraldSafe
                                else -> CyanElectric
                            }
                            val statusLabel = when {
                                isRetrying -> "Yeniden Deneniyor..."
                                isSourceLoading -> "Yükleniyor..."
                                isPartial -> "Kısmen Yüklendi • ${src.lastStatusMessage}"
                                fetchState != null && fetchState != com.example.data.remote.ProviderFetchState.IDLE ->
                                    "${fetchState.labelTr} • ${src.lastStatusMessage}"
                                else -> src.lastStatusMessage
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isSourceLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(12.dp),
                                        strokeWidth = 1.8.dp,
                                        color = CyanElectric
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(badgeColor)
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = src.name,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = tokens.cardContentColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = statusLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = if (hasError && !isSourceLoading) CrimsonAlert else if (isPartial || isRetrying) AmberWarn else tokens.cardSecondaryContentColor,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        onCancelAutoPing()
                                        onRefreshSource(src)
                                    },
                                    enabled = !isSourceLoading && !isBusy,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text(strings.proxyRefreshSingle, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }

                // Chips only when expanded to keep proxy list compact above the fold
                if (showFilters) {
                    Spacer(Modifier.height(4.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(ProxySortOption.entries) { opt ->
                            val label = when (opt) {
                                ProxySortOption.LOWEST_PING -> strings.proxySortLowestPing
                                ProxySortOption.VERIFIED_FIRST -> strings.proxySortVerifiedFirst
                                ProxySortOption.FAVORITES_FIRST -> strings.proxySortFavoritesFirst
                            }
                            FilterChip(
                                selected = sortOption == opt,
                                onClick = { sortOption = opt },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                        items(ProxyUsabilityFilter.entries) { uf ->
                            val label = when (uf) {
                                ProxyUsabilityFilter.ALL -> strings.proxyFilterAll
                                ProxyUsabilityFilter.TCP_REACHABLE -> strings.proxyFilterTcpReachable
                                ProxyUsabilityFilter.PROTOCOL_VERIFIED -> strings.proxyFilterVerifiedUsable
                            }
                            FilterChip(
                                selected = usabilityFilter == uf,
                                onClick = { usabilityFilter = uf },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                        item {
                            FilterChip(
                                selected = false,
                                onClick = onOpenQuarantine,
                                label = {
                                    Text(
                                        "Karantina ($quarantinedCount)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (quarantinedCount > 0) CrimsonAlert else tokens.cardSecondaryContentColor
                                    )
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("proxy_open_quarantine_chip")
                            )
                        }
                    }
                }

                if (showFilters) {
                    Spacer(Modifier.height(4.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("ALL", "SOCKS5", "HTTPS", "HTTP", "SOCKS4")) { proto ->
                            FilterChip(
                                selected = selectedProtocol == proto,
                                onClick = { selectedProtocol = proto },
                                label = {
                                    Text(
                                        if (proto == "ALL") strings.proxyFilterAll else proto,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            )
                        }
                    }
                    if (providerNames.size > 1) {
                        Spacer(Modifier.height(4.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(providerNames) { pName ->
                                FilterChip(
                                    selected = selectedProvider == pName,
                                    onClick = { selectedProvider = pName },
                                    label = {
                                        Text(
                                            if (pName == "ALL") strings.proxyFilterAll else pName,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        val hasVerifiedAvailable = filteredProxies.any { p ->
            val h = com.example.data.model.QuarantinePolicy.effectiveHealthStatus(p)
            h.isVerifiedUsable
        }
        if (filteredProxies.isEmpty() || (usabilityFilter == ProxyUsabilityFilter.PROTOCOL_VERIFIED && !hasVerifiedAvailable)) {
            item {
                GoatGlassCard(
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .testTag("no_verified_server_card"),
                    highlightBorder = AmberWarn.copy(alpha = 0.45f)
                ) {
                    Text(
                        text = com.example.data.model.ProxyQuarantineConstants.NO_VERIFIED_SERVER_TR,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = tokens.cardContentColor
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Düşük ping tek başına çalışan tünel anlamına gelmez. Sağlayıcıları yenileyin, yeniden tarama başlatın veya manuel profil içe aktarın.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.cardSecondaryContentColor
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onStartAutoPing(proxies) },
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("empty_state_rescan_button")
                        ) {
                            Text("Yeniden Tara", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = {
                                onCancelAutoPing()
                                onRefreshAllProviders()
                            },
                            enabled = !isBusy,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("empty_state_refresh_providers_button")
                        ) {
                            Text("Kaynakları Yenile", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenQuarantine,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("empty_state_open_quarantine_button")
                        ) {
                            Text("Karantina ($quarantinedCount)", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = onOpenManualImport,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("empty_state_manual_import_button")
                        ) {
                            Text("Manuel İçe Aktar", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        } else {
            items(filteredProxies, key = { it.id }) { proxy ->
                CompactProxyCard(
                    proxy = proxy,
                    strings = strings,
                    isTesting = proxy.id in testingIds,
                    isPinging = proxy.id in pingingIds,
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
    pingingIds: Set<String>,
    blockedExitCountries: List<String> = com.example.data.remote.GeoPolicyConfig.DEFAULT_BLOCKED_EXIT,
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
    val strings = LocalGoatStrings.current
    val tokens = LocalGoatTokens.current
    var editingProfile by remember { mutableStateOf<ProxyProfileEntity?>(null) }
    var showEditorDialog by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 680.dp)) {
                SectionHeader(
                    title = strings.manualTitle,
                    subtitle = strings.manualSubtitle,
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
                            Text(strings.manualCreate)
                        }
                    }
                )
            }
        }

        if (proxies.isEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 680.dp)) {
                    Text(strings.manualEmptyTitle, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = strings.manualEmptyBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.cardSecondaryContentColor
                    )
                }
            }
        } else {
            items(proxies, key = { it.id }) { proxy ->
                val isBlockedPolicy = com.example.data.remote.GeoAccessService.isCountryBlocked(
                    proxy.countryCode,
                    blockedExitCountries
                )
                CompactProxyCard(
                    proxy = proxy,
                    strings = strings,
                    isTesting = proxy.id in testingIds,
                    isPinging = proxy.id in pingingIds,
                    isPolicyBlocked = isBlockedPolicy,
                    onTest = { onTest(proxy) },
                    onConnect = { onConnect(proxy) },
                    onToggleFavorite = { onFavorite(proxy) },
                    extraActions = {
                        IconButton(
                            onClick = {
                                editingProfile = proxy
                                showEditorDialog = true
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = strings.edit, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { onDuplicate(proxy) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = strings.manualCreate, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                val scheme = proxy.protocol.lowercase()
                                val uri = "$scheme://${proxy.host}:${proxy.port}"
                                clipboard.setText(AnnotatedString(uri))
                                onShowMessage(String.format(strings.manualCopiedUriFormat, uri))
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Rounded.Key, contentDescription = "URI", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { onDelete(proxy.id) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = strings.delete, tint = CrimsonAlert, modifier = Modifier.size(18.dp))
                        }
                    }
                )
            }
        }
    }

    if (showEditorDialog) {
        ManualProxyEditorDialog(
            initial = editingProfile,
            strings = strings,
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
    pingingIds: Set<String>,
    isBusy: Boolean,
    onSaveAccount: (String?, String, String) -> Unit,
    onSyncAccount: (WebshareAccountEntity) -> Unit,
    onDeleteAccount: (String) -> Unit,
    onTestProxy: (ProxyProfileEntity) -> Unit,
    onConnectProxy: (ProxyProfileEntity) -> Unit,
    onToggleFavorite: (ProxyProfileEntity) -> Unit
) {
    val strings = LocalGoatStrings.current
    var profileName by remember { mutableStateOf("") }
    var apiToken by remember { mutableStateOf("") }
    var showToken by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 680.dp)) {
                SectionHeader(
                    title = strings.webshareTitle,
                    subtitle = strings.webshareSubtitle
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = profileName,
                    onValueChange = { profileName = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(strings.webshareProfileLabel) },
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = apiToken,
                    onValueChange = { apiToken = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(strings.webshareTokenLabel) },
                    visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showToken = !showToken }) {
                            Icon(
                                if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = strings.webshareTokenLabel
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
                    Text(strings.webshareSaveAndSync)
                }
            }
        }

        items(accounts, key = { it.id }) { acc ->
            GoatGlassCard(modifier = Modifier.widthIn(max = 680.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(acc.profileName, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${acc.proxyCount} ${strings.webshareProxiesSuffix} • ${acc.lastSyncStatus}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { onSyncAccount(acc) }, enabled = !isBusy) {
                        Icon(Icons.Rounded.Refresh, contentDescription = strings.refresh)
                    }
                    IconButton(onClick = { onDeleteAccount(acc.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = strings.delete, tint = CrimsonAlert)
                    }
                }
            }
        }

        items(proxies, key = { it.id }) { proxy ->
            CompactProxyCard(
                proxy = proxy,
                strings = strings,
                isTesting = proxy.id in testingIds,
                isPinging = proxy.id in pingingIds,
                onTest = { onTestProxy(proxy) },
                onConnect = { onConnectProxy(proxy) },
                onToggleFavorite = { onToggleFavorite(proxy) }
            )
        }
    }
}

/**
 * Compact mobile-optimized proxy card matching Locations density.
 * Separates TCP ping latency/reachability from protocol-level verification status.
 */
@Composable
private fun CompactProxyCard(
    proxy: ProxyProfileEntity,
    strings: GoatStrings,
    isTesting: Boolean,
    isPinging: Boolean,
    isPolicyBlocked: Boolean = false,
    onTest: () -> Unit,
    onConnect: () -> Unit,
    onToggleFavorite: () -> Unit,
    extraActions: (@Composable () -> Unit)? = null
) {
    val tokens = LocalGoatTokens.current
    val shape = RoundedCornerShape(14.dp)

    val verification = enumValues<VerificationStatus>()
        .firstOrNull { it.name == proxy.verificationStatus } ?: VerificationStatus.UNCHECKED
    val verificationLabel = when (verification) {
        VerificationStatus.UNCHECKED -> strings.verifyUnchecked
        VerificationStatus.PORT_REACHABLE -> strings.verifyPortReachable
        VerificationStatus.HANDSHAKE_OK -> strings.verifyHandshakeOk
        VerificationStatus.AUTH_OK -> strings.verifyAuthOk
        VerificationStatus.TUNNEL_VERIFIED -> strings.verifyTunnelVerified
        VerificationStatus.UNAVAILABLE -> strings.verifyUnavailable
    }
    val verificationColor = when (verification) {
        VerificationStatus.TUNNEL_VERIFIED, VerificationStatus.AUTH_OK -> EmeraldSafe
        VerificationStatus.HANDSHAKE_OK -> CyanElectric
        VerificationStatus.PORT_REACHABLE -> VioletAura
        VerificationStatus.UNAVAILABLE -> CrimsonAlert
        VerificationStatus.UNCHECKED -> AmberWarn
    }

    val pingState = if (isPinging) ProxyPingState.PINGING else ProxyPingState.fromStored(proxy.pingState)
    val pingDotColor = when (pingState) {
        ProxyPingState.PINGING -> CyanElectric
        ProxyPingState.REACHABLE -> when {
            (proxy.latencyMs ?: 999) <= 150 -> EmeraldSafe
            (proxy.latencyMs ?: 999) <= 400 -> TurquoiseVivid
            else -> AmberWarn
        }
        ProxyPingState.TIMEOUT, ProxyPingState.FAILED -> CrimsonAlert
        ProxyPingState.IDLE -> MaterialTheme.colorScheme.outline
    }
    val pingLabel = when (pingState) {
        ProxyPingState.PINGING -> strings.proxyPingPinging
        ProxyPingState.REACHABLE -> proxy.latencyMs?.let { "$it ms" } ?: "—"
        ProxyPingState.TIMEOUT -> strings.proxyPingTimeout
        ProxyPingState.FAILED -> strings.proxyPingFailed
        ProxyPingState.IDLE -> proxy.latencyMs?.let { "$it ms" } ?: strings.proxyPingIdle
    }

    val hasValidCountry = CountryFlagUtils.isValidIsoCode(proxy.countryCode)
    val countryLabel = if (hasValidCountry && !proxy.countryName.equals("Unknown", ignoreCase = true)) {
        proxy.countryName
    } else if (hasValidCountry) {
        proxy.countryCode.uppercase()
    } else {
        strings.valueUnknown
    }
    val sourceDisplay = proxy.providerName.ifBlank {
        when (proxy.sourceType) {
            "FREE_PROXY_API" -> "ProxyScrape"
            "WEBSHARE" -> "Webshare"
            "IMPORTED" -> strings.proxyTabImportExport
            "COMMUNITY" -> strings.proxyTabCommunity
            else -> strings.proxyTabManual
        }
    }

    val isQuarantined = proxy.isQuarantined ||
        proxy.healthStatus == com.example.data.model.ProxyHealthStatus.QUARANTINED.name
    val connectBlocked = isPolicyBlocked || isQuarantined
    val isPublicProxy = proxy.sourceType == "FREE_PROXY_API" || proxy.sourceType == "COMMUNITY"
    val healthStatus = com.example.data.model.QuarantinePolicy.effectiveHealthStatus(proxy)

    Surface(
        modifier = Modifier
            .widthIn(max = 680.dp)
            .fillMaxWidth()
            .clip(shape)
            .clickable(enabled = !connectBlocked, onClick = onConnect)
            .testTag("compact_proxy_card_${proxy.id}"),
        shape = shape,
        color = tokens.cardTint,
        contentColor = tokens.cardContentColor,
        border = BorderStroke(1.dp, if (connectBlocked) CrimsonAlert.copy(alpha = 0.55f) else tokens.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CountryFlag(
                    countryCode = proxy.countryCode,
                    size = 30.dp,
                    contentDescription = countryLabel
                )
                Spacer(Modifier.width(9.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${proxy.host}:${proxy.port}",
                            style = MonoMetricStyle.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        MiniBadge(
                            text = if (proxy.protocol.equals("Unknown", true)) strings.valueUnknown else proxy.protocol,
                            color = CyanElectric
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    val isExitVerified = verification == VerificationStatus.TUNNEL_VERIFIED ||
                        verification == VerificationStatus.HANDSHAKE_OK ||
                        verification == VerificationStatus.AUTH_OK
                    val countryDisplay = if (hasValidCountry) {
                        "$countryLabel${if (isExitVerified) " • Doğrulandı" else " • Uç Nokta"}"
                    } else {
                        "Bilinmiyor • Doğrulanmadı"
                    }
                    Text(
                        text = "$countryDisplay • $sourceDisplay",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = tokens.cardSecondaryContentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(6.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isPinging) {
                            CircularProgressIndicator(modifier = Modifier.size(10.dp), strokeWidth = 1.6.dp)
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(pingDotColor)
                            )
                        }
                        Text(
                            text = pingLabel,
                            style = MonoMetricStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            color = if (pingState == ProxyPingState.REACHABLE) TurquoiseVivid else pingDotColor,
                            maxLines = 1
                        )
                    }
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = if (proxy.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Favorite",
                            tint = if (proxy.favorite) AmberWarn else tokens.cardSecondaryContentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (isPolicyBlocked) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = com.example.data.remote.GoatXrPolicyConstants.BLOCKED_EXIT_PROFILE_MESSAGE_TR,
                    style = MaterialTheme.typography.labelSmall,
                    color = CrimsonAlert
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (isQuarantined) {
                        MiniBadge(text = "KARANTİNADA", color = CrimsonAlert)
                    } else if (isPolicyBlocked) {
                        MiniBadge(text = "ENGELLİ (${proxy.countryCode.uppercase()})", color = CrimsonAlert)
                    } else {
                        MiniBadge(text = healthStatus.displayLabelTr, color = verificationColor)
                    }
                    if (isPublicProxy && !isPolicyBlocked && !isQuarantined) {
                        MiniBadge(text = "Genel Proxy", color = AmberWarn)
                    }
                    val stageMetrics = buildList {
                        proxy.tcpLatencyMs?.let { add("TCP ${it}ms") }
                        proxy.handshakeDurationMs?.let { add("HS ${it}ms") }
                        proxy.endToEndResponseMs?.let { add("E2E ${it}ms") }
                    }
                    if (stageMetrics.isNotEmpty()) {
                        MiniBadge(text = stageMetrics.joinToString(" • "), color = TurquoiseVivid)
                    } else if (!proxy.anonymity.equals("Unknown", ignoreCase = true) && proxy.anonymity.isNotBlank()) {
                        MiniBadge(text = proxy.anonymity, color = TurquoiseVivid)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    extraActions?.invoke()
                    TextButton(
                        onClick = onTest,
                        enabled = !isTesting && !isPolicyBlocked,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(strings.test, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                    Button(
                        onClick = onConnect,
                        enabled = !connectBlocked,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("proxy_connect_button_${proxy.id}")
                    ) {
                        Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = when {
                                isQuarantined -> "Karantinada"
                                isPolicyBlocked -> "Engelli"
                                else -> strings.btnConnect
                            },
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniBadge(text: String, color: Color) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(color.copy(alpha = 0.14f))
            .border(0.8.dp, color.copy(alpha = 0.42f), shape)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun filterAndSortProxies(
    proxies: List<ProxyProfileEntity>,
    query: String,
    protocol: String,
    provider: String,
    usability: ProxyUsabilityFilter,
    sort: ProxySortOption
): List<ProxyProfileEntity> {
    val q = query.trim().lowercase()
    val filtered = proxies.filter { p ->
        val matchesQuery = q.isEmpty() ||
            p.host.lowercase().contains(q) ||
            p.port.toString().contains(q) ||
            p.countryCode.lowercase().contains(q) ||
            p.countryName.lowercase().contains(q) ||
            p.providerName.lowercase().contains(q) ||
            p.protocol.lowercase().contains(q)
        val matchesProto = protocol == "ALL" || p.protocol.equals(protocol, ignoreCase = true)
        val matchesProvider = provider == "ALL" || p.providerName.equals(provider, ignoreCase = true)
        val ver = enumValues<VerificationStatus>().firstOrNull { it.name == p.verificationStatus }
            ?: VerificationStatus.UNCHECKED
        val ping = ProxyPingState.fromStored(p.pingState)
        val matchesUsability = when (usability) {
            ProxyUsabilityFilter.ALL -> true
            ProxyUsabilityFilter.TCP_REACHABLE ->
                ping == ProxyPingState.REACHABLE || ver != VerificationStatus.UNCHECKED && ver != VerificationStatus.UNAVAILABLE
            ProxyUsabilityFilter.PROTOCOL_VERIFIED ->
                ver == VerificationStatus.HANDSHAKE_OK ||
                    ver == VerificationStatus.AUTH_OK ||
                    ver == VerificationStatus.TUNNEL_VERIFIED
        }
        matchesQuery && matchesProto && matchesProvider && matchesUsability
    }

    return when (sort) {
        ProxySortOption.LOWEST_PING -> filtered.sortedWith(
            compareBy<ProxyProfileEntity>(
                { it.pingState != ProxyPingState.REACHABLE.name && it.latencyMs == null },
                { it.latencyMs ?: Int.MAX_VALUE },
                { !it.favorite }
            )
        )
        ProxySortOption.VERIFIED_FIRST -> {
            com.example.data.model.SmartServerSelector.rankCandidates(filtered).map { it.profile }
        }
        ProxySortOption.FAVORITES_FIRST -> filtered.sortedWith(
            compareBy<ProxyProfileEntity>(
                { !it.favorite },
                { verificationPriority(it.verificationStatus) },
                { it.latencyMs ?: Int.MAX_VALUE }
            )
        )
    }
}

private fun verificationPriority(raw: String): Int = when (raw) {
    VerificationStatus.TUNNEL_VERIFIED.name -> 0
    VerificationStatus.AUTH_OK.name -> 1
    VerificationStatus.HANDSHAKE_OK.name -> 2
    VerificationStatus.PORT_REACHABLE.name -> 3
    VerificationStatus.UNCHECKED.name -> 4
    else -> 5
}

@Composable
private fun ManualProxyEditorDialog(
    initial: ProxyProfileEntity?,
    strings: GoatStrings,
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
        title = {
            Text(
                if (initial == null) strings.manualDialogCreateTitle
                else "${strings.manualDialogEditPrefix} ${initial.name}"
            )
        },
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
                    label = { Text(strings.manualProfileName) },
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text(strings.manualHostIp) },
                        modifier = Modifier.weight(2f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter { ch -> ch.isDigit() } },
                        label = { Text(strings.manualPort) },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
                if (protocol == ProtocolType.SOCKS4) {
                    OutlinedTextField(
                        value = sock4UserId,
                        onValueChange = { sock4UserId = it },
                        label = { Text(strings.manualSock4UserOpt) },
                        singleLine = true
                    )
                    Text(
                        text = strings.manualSock4NoUdpNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberWarn
                    )
                } else {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text(strings.manualUsernameOpt) },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(strings.manualPasswordOpt) },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = strings.manualPasswordOpt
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
                        label = { Text(strings.manualCustomDnsOpt) },
                        singleLine = true
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = supportsUdp, onCheckedChange = { supportsUdp = it })
                        Text(strings.manualSocks5UdpCheck, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (protocol == ProtocolType.HTTPS) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = tlsVerify, onCheckedChange = { tlsVerify = it })
                        Text(strings.manualTlsVerifyCheck, style = MaterialTheme.typography.bodySmall)
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(strings.manualNotesLabel) },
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
                Text(strings.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}
