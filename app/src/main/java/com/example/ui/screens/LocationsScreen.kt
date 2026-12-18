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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ProxyProfileEntity
import com.example.data.local.VpnProfileEntity
import com.example.data.model.ServerLiveStatus
import com.example.i18n.AppLanguage
import com.example.i18n.LocalGoatStrings
import com.example.i18n.LocaleFormatters
import com.example.i18n.localized
import com.example.ui.components.CircularFlagBadge
import com.example.ui.components.CountryFlag
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.LocalGoatTokens
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.TurquoiseVivid

@Composable
fun LocationsScreen(
    proxies: List<ProxyProfileEntity>,
    vpns: List<VpnProfileEntity>,
    activeProfileId: String?,
    testingIds: Set<String>,
    language: AppLanguage,
    autoMonitorEnabled: Boolean,
    monitorIntervalSeconds: Int,
    lastMonitorRunAt: Long?,
    onSetAutoMonitor: (Boolean) -> Unit,
    onSetMonitorInterval: (Int) -> Unit,
    onManualMonitorRefresh: () -> Unit,
    onSelectAndConnectProxy: (ProxyProfileEntity) -> Unit,
    onTestProxy: (ProxyProfileEntity) -> Unit,
    onToggleFavoriteProxy: (ProxyProfileEntity) -> Unit,
    onSelectVpn: (VpnProfileEntity) -> Unit,
    onTestVpn: (VpnProfileEntity) -> Unit,
    onToggleFavoriteVpn: (VpnProfileEntity) -> Unit,
    onNavigateToProxyHub: () -> Unit
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var availabilityFilter by rememberSaveable { mutableStateOf(ServerAvailabilityFilter.ALL) }
    var sortMode by rememberSaveable { mutableStateOf(ServerSortMode.DEFAULT_ONLINE_PING) }
    var selectedProtocol by rememberSaveable { mutableStateOf("ALL") }
    var selectedCountry by rememberSaveable { mutableStateOf("ALL") }
    var selectedSource by rememberSaveable { mutableStateOf("ALL") }
    var showAdvancedFilters by rememberSaveable { mutableStateOf(false) }
    var detailEntryId by remember { mutableStateOf<String?>(null) }

    val allEntries = remember(proxies, vpns, testingIds) {
        ServerLocationCatalog.buildEntries(proxies, vpns, testingIds)
    }

    val availableCountries = remember(allEntries) {
        listOf("ALL") + allEntries
            .map { it.countryCode }
            .filter { it != "UN" && it.length == 2 }
            .distinct()
            .sorted()
    }

    val displayedEntries = remember(
        allEntries,
        searchQuery,
        availabilityFilter,
        selectedProtocol,
        selectedCountry,
        selectedSource,
        sortMode
    ) {
        ServerLocationCatalog.filterAndSort(
            entries = allEntries,
            searchQuery = searchQuery,
            availabilityFilter = availabilityFilter,
            selectedProtocol = selectedProtocol,
            selectedCountry = selectedCountry,
            selectedSource = selectedSource,
            sortMode = sortMode
        )
    }

    val onlineCount = remember(allEntries) {
        allEntries.count { it.liveStatus == ServerLiveStatus.ONLINE || it.liveStatus == ServerLiveStatus.HIGH_LATENCY }
    }
    val offlineCount = remember(allEntries) {
        allEntries.count { it.liveStatus == ServerLiveStatus.OFFLINE }
    }

    val strings = LocalGoatStrings.current
    val protocolFilters = listOf("ALL", "SOCKS5", "HTTPS", "HTTP", "SOCKS4", "V2RAY", "WIREGUARD", "OPENVPN", "SHADOWSOCKS")
    val sourceFilters = listOf(
        "ALL" to strings.locAllSources,
        "FREE_PROXY_API" to com.example.data.model.ServerSourceType.FREE_PROXY_API.localized(strings),
        "WEBSHARE" to com.example.data.model.ServerSourceType.WEBSHARE.localized(strings),
        "USER_OWNED" to com.example.data.model.ServerSourceType.USER_OWNED.localized(strings),
        "IMPORTED" to com.example.data.model.ServerSourceType.IMPORTED.localized(strings),
        "COMMUNITY" to com.example.data.model.ServerSourceType.COMMUNITY.localized(strings)
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(modifier = Modifier.widthIn(max = 680.dp)) {
                SectionHeader(
                    title = strings.locTitle,
                    subtitle = String.format(strings.locSubtitleFormat, allEntries.size, onlineCount, offlineCount),
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { showAdvancedFilters = !showAdvancedFilters },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("locations_toggle_filters_button")
                            ) {
                                Icon(
                                    Icons.Rounded.FilterList,
                                    contentDescription = strings.locResetFilters,
                                    tint = if (showAdvancedFilters) CyanElectric else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = onManualMonitorRefresh,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("locations_refresh_all_button")
                            ) {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = strings.refresh,
                                    tint = CyanElectric
                                )
                            }
                        }
                    }
                )

                // Compact Live Connection Monitor Bar
                GoatGlassCard(contentPadding = 10.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (autoMonitorEnabled) EmeraldSafe else AmberWarn)
                                )
                                Text(
                                    text = if (autoMonitorEnabled) {
                                        String.format(strings.locLiveMonitorActive, monitorIntervalSeconds)
                                    } else {
                                        strings.locLiveMonitorPaused
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                                )
                                if (testingIds.isNotEmpty()) {
                                    StatusBadge(
                                        text = String.format(strings.locTestingBadge, testingIds.size),
                                        color = Color(0xFFFACC15)
                                    )
                                }
                            }
                            val lastCheckText = lastMonitorRunAt?.let {
                                String.format(strings.locLastSweepPrefix, LocaleFormatters.formatDateTime(it, language))
                            } ?: String.format(strings.locAutoCheckHint, monitorIntervalSeconds)
                            Text(
                                text = lastCheckText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = autoMonitorEnabled,
                            onCheckedChange = onSetAutoMonitor,
                            modifier = Modifier.testTag("live_monitor_switch")
                        )
                    }

                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.locIntervalLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        listOf(30, 45, 60).forEach { sec ->
                            FilterChip(
                                selected = monitorIntervalSeconds == sec,
                                onClick = { onSetMonitorInterval(sec) },
                                label = { Text("${sec}s", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("monitor_interval_${sec}s")
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("locations_search_input"),
                    placeholder = { Text(strings.locSearchHint) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = strings.locSearchHint) },
                    singleLine = true
                )

                Spacer(Modifier.height(6.dp))

                // Quick Availability + Sort Chips
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ServerAvailabilityFilter.entries) { filter ->
                        FilterChip(
                            selected = availabilityFilter == filter,
                            onClick = { availabilityFilter = filter },
                            label = { Text(filter.localized(strings), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                    items(ServerSortMode.entries) { mode ->
                        FilterChip(
                            selected = sortMode == mode,
                            onClick = { sortMode = mode },
                            label = { Text(mode.localized(strings), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                if (showAdvancedFilters) {
                    Spacer(Modifier.height(4.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(protocolFilters) { proto ->
                            FilterChip(
                                selected = selectedProtocol == proto,
                                onClick = { selectedProtocol = proto },
                                label = {
                                    Text(
                                        if (proto == "ALL") strings.locFilterAll else proto,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            )
                        }
                    }
                    if (availableCountries.size > 1) {
                        Spacer(Modifier.height(4.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(availableCountries) { iso ->
                                FilterChip(
                                    selected = selectedCountry == iso,
                                    onClick = { selectedCountry = iso },
                                    leadingIcon = if (iso != "ALL") {
                                        { CountryFlag(countryCode = iso, size = 18.dp) }
                                    } else null,
                                    label = {
                                        Text(
                                            if (iso == "ALL") strings.locAllCountries else iso,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(sourceFilters) { (code, label) ->
                            FilterChip(
                                selected = selectedSource == code,
                                onClick = { selectedSource = code },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }
        }

        if (displayedEntries.isEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 680.dp)) {
                    Text(strings.locNoMatchTitle, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = strings.locNoMatchBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onNavigateToProxyHub) {
                            Text(strings.locOpenProxyHub)
                        }
                        if (availabilityFilter != ServerAvailabilityFilter.ALL ||
                            selectedProtocol != "ALL" ||
                            selectedCountry != "ALL" ||
                            selectedSource != "ALL" ||
                            searchQuery.isNotBlank()
                        ) {
                            TextButton(onClick = {
                                searchQuery = ""
                                availabilityFilter = ServerAvailabilityFilter.ALL
                                selectedProtocol = "ALL"
                                selectedCountry = "ALL"
                                selectedSource = "ALL"
                            }) {
                                Text(strings.locResetFilters)
                            }
                        }
                    }
                }
            }
        } else {
            items(displayedEntries, key = { "${if (it.isVpn) "vpn" else "px"}_${it.id}" }) { entry ->
                CompactServerLocationCard(
                    entry = entry,
                    isSelected = entry.id == activeProfileId,
                    onClick = { detailEntryId = entry.id }
                )
            }
        }
    }

    val activeDetail = remember(detailEntryId, allEntries) {
        detailEntryId?.let { id -> allEntries.firstOrNull { it.id == id } }
    }
    if (activeDetail != null) {
        LiveServerDetailDialog(
            entry = activeDetail,
            language = language,
            isTesting = activeDetail.id in testingIds,
            onDismiss = { detailEntryId = null },
            onToggleFavorite = {
                activeDetail.proxyEntity?.let(onToggleFavoriteProxy)
                activeDetail.vpnEntity?.let(onToggleFavoriteVpn)
            },
            onRetest = {
                activeDetail.proxyEntity?.let(onTestProxy)
                activeDetail.vpnEntity?.let(onTestVpn)
            },
            onConnect = {
                detailEntryId = null
                activeDetail.proxyEntity?.let(onSelectAndConnectProxy)
                activeDetail.vpnEntity?.let(onSelectVpn)
            }
        )
    }
}

@Composable
private fun CompactServerLocationCard(
    entry: ServerLocationEntry,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalGoatTokens.current
    val strings = LocalGoatStrings.current
    val statusColor = liveStatusColor(entry.liveStatus)
    val netColor = networkStatusColor(entry.networkStatus)
    val shape = RoundedCornerShape(14.dp)
    val borderColor = if (isSelected) CyanElectric else tokens.cardBorder

    Surface(
        modifier = Modifier
            .widthIn(max = 680.dp)
            .fillMaxWidth()
            .heightIn(min = 66.dp, max = 80.dp)
            .clip(shape)
            .clickable(onClick = onClick)
            .testTag("compact_server_card_${entry.id}"),
        shape = shape,
        color = tokens.cardTint,
        contentColor = tokens.cardContentColor,
        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Country Flag + ISO Code
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.width(66.dp)
            ) {
                CircularFlagBadge(countryCode = entry.countryCode, size = 30.dp)
                Spacer(Modifier.width(6.dp))
                Column {
                    Text(
                        text = entry.countryCode,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                    Text(
                        text = entry.countryName.takeIf { !it.equals("Unknown", ignoreCase = true) } ?: strings.valueUnknown,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = tokens.cardSecondaryContentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            // Center: Host:Port + Protocol Pill + Network Status Tag
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = ServerLocationCatalog.formatCompactEndpoint(entry.host, entry.port),
                        style = MonoMetricStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(CyanElectric.copy(alpha = 0.14f))
                            .border(0.8.dp, CyanElectric.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = entry.protocolRaw.take(9),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                            color = CyanElectric,
                            maxLines = 1
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (entry.favorite) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = strings.locFilterFavorites,
                            tint = AmberWarn,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    Text(
                        text = entry.networkStatus.localized(strings),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                        color = netColor,
                        maxLines = 1
                    )
                    Text(
                        text = "• ${entry.name}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = tokens.cardSecondaryContentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            // Right: Live Dot + Status Label + Real Ping
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = entry.liveStatus.localized(strings),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        color = statusColor,
                        maxLines = 1
                    )
                }
                Text(
                    text = entry.latencyMs?.let { "$it ms" } ?: "—",
                    style = MonoMetricStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = if (entry.latencyMs != null) TurquoiseVivid else tokens.cardSecondaryContentColor,
                    maxLines = 1
                )
            }
        }
    }
}
