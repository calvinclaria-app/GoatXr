package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.model.CommunityProfileDoc
import com.example.data.model.VerificationStatus
import com.example.i18n.GoatStrings
import com.example.i18n.LocalGoatStrings
import com.example.i18n.localized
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
import com.example.ui.viewmodel.CommunityUiState
import com.example.util.GuestModeUiCopy
import com.google.firebase.auth.FirebaseUser

@Composable
fun GoatXrCommunityTab(
    communityState: CommunityUiState,
    favoriteIds: Set<String>,
    currentUser: FirebaseUser?,
    testingIds: Set<String>,
    isBusy: Boolean,
    onSignInGoogle: () -> Unit,
    onSubmitServer: (String, String, String, Int, String, String, String, String, String, String?) -> Unit,
    onImportToLocal: (CommunityProfileDoc) -> Unit,
    onTestServer: (CommunityProfileDoc) -> Unit,
    onRateServer: (String, Int) -> Unit,
    onReportServer: (String, String, String, Long) -> Unit,
    onToggleFavorite: (String, Boolean) -> Unit
) {
    val strings = LocalGoatStrings.current
    var search by remember { mutableStateOf("") }
    var protoFilter by remember { mutableStateOf("ALL") }
    var showRiskWarningDialog by remember { mutableStateOf(false) }
    var showShareFormDialog by remember { mutableStateOf(false) }
    var reportTarget by remember { mutableStateOf<CommunityProfileDoc?>(null) }
    var rateTarget by remember { mutableStateOf<CommunityProfileDoc?>(null) }

    val categories = listOf("ALL", "WIREGUARD", "OPENVPN", "SOCKS5", "SOCKS4", "HTTP", "HTTPS", "MTPROTO", "SHADOWSOCKS", "V2RAY")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = strings.commTitle,
                    subtitle = strings.commSubtitle,
                    trailing = {
                        if (currentUser != null) {
                            Button(onClick = { showRiskWarningDialog = true }) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(strings.commShareBtn)
                            }
                        }
                    }
                )
            }
        }

        if (currentUser == null || communityState is CommunityUiState.GuestLocked) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
                        StatusBadge(text = strings.accGuestBadge, color = AmberWarn)
                        Spacer(Modifier.height(8.dp))
                    }
                    Text(strings.commGuestTitle, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
                            strings.commGuestBody
                        } else {
                            GuestModeUiCopy.communityDisabledNotice(strings.languageCode)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onSignInGoogle, enabled = !isBusy) {
                            Text(strings.settingsSignInGoogle)
                        }
                    }
                }
            }
        } else {
            item {
                Column(modifier = Modifier.widthIn(max = 640.dp)) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(strings.commSearchHint) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(categories) { cat ->
                            FilterChip(
                                selected = protoFilter == cat,
                                onClick = { protoFilter = cat },
                                label = { Text(if (cat == "ALL") strings.proxyFilterAll else cat) }
                            )
                        }
                    }
                }
            }

            when (communityState) {
                is CommunityUiState.Loading -> {
                    item { CircularProgressIndicator() }
                }
                is CommunityUiState.Error -> {
                    item {
                        GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                            Text(strings.commSyncError, style = MaterialTheme.typography.titleSmall, color = CrimsonAlert)
                            Text(communityState.message, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                is CommunityUiState.Success -> {
                    val filtered = communityState.items.filter { doc ->
                        val q = search.trim().lowercase()
                        val matchQuery = q.isEmpty() || doc.name.lowercase().contains(q) ||
                            doc.countryName.lowercase().contains(q) || doc.city.lowercase().contains(q)
                        val matchProto = protoFilter == "ALL" || doc.protocol.equals(protoFilter, true)
                        matchQuery && matchProto
                    }
                    if (filtered.isEmpty()) {
                        item {
                            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                                Text(strings.commEmptyTitle, style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = strings.commEmptyBody,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(filtered, key = { it.id }) { doc ->
                            val isFav = doc.id in favoriteIds
                            val isTesting = doc.id in testingIds
                            val avgRating = if (doc.ratingCount > 0) doc.ratingSum.toFloat() / doc.ratingCount else 0f
                            val verStatus = enumValues<VerificationStatus>()
                                .firstOrNull { it.name == doc.lastTestStatus }
                            val statusText = verStatus?.localized(strings) ?: doc.lastTestStatus

                            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularFlagBadge(countryCode = doc.countryCode, size = 36.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(doc.name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = "${doc.city}, ${doc.countryName} • ${doc.host}:${doc.port}",
                                            style = MonoMetricStyle,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { onToggleFavorite(doc.id, isFav) }) {
                                        Icon(
                                            if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                            contentDescription = strings.locFilterFavorites,
                                            tint = if (isFav) AmberWarn else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                if (doc.description.isNotBlank()) {
                                    Text(doc.description, style = MaterialTheme.typography.bodySmall)
                                    Spacer(Modifier.height(6.dp))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    StatusBadge(text = doc.protocol, color = CyanElectric)
                                    StatusBadge(text = statusText, color = VioletAura)
                                    if (doc.ratingCount > 0) {
                                        StatusBadge(text = "★ ${"%.1f".format(avgRating)} (${doc.ratingCount})", color = AmberWarn)
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = String.format(strings.commSourceFooterFormat, doc.sourceInfo),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row {
                                        IconButton(onClick = { rateTarget = doc }) {
                                            Icon(Icons.Rounded.Star, contentDescription = strings.commRateTitlePrefix, tint = AmberWarn)
                                        }
                                        IconButton(onClick = { reportTarget = doc }) {
                                            Icon(Icons.Rounded.Flag, contentDescription = strings.commReportTitlePrefix, tint = CrimsonAlert)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = { onTestServer(doc) }, enabled = !isTesting) {
                                            if (isTesting) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                            else Text(strings.test)
                                        }
                                        Button(onClick = { onImportToLocal(doc) }) {
                                            Text(strings.commImportLocal)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                CommunityUiState.GuestLocked -> Unit
            }
        }
    }

    if (showRiskWarningDialog) {
        var showDetails by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showRiskWarningDialog = false },
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = AmberWarn) },
            title = { Text(stringResource(R.string.community_warning_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.community_warning_body),
                        style = MaterialTheme.typography.bodySmall
                    )
                    AnimatedVisibility(visible = showDetails) {
                        Text(
                            text = strings.commPublicPreviewNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = TurquoiseVivid
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showRiskWarningDialog = false
                    showShareFormDialog = true
                }) {
                    Text(strings.commAcceptContinue)
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { showDetails = !showDetails }) {
                        Text(if (showDetails) strings.commHideDetails else strings.commViewDetails)
                    }
                    TextButton(onClick = { showRiskWarningDialog = false }) {
                        Text(strings.cancel)
                    }
                }
            }
        )
    }

    if (showShareFormDialog) {
        ShareCommunityDialog(
            strings = strings,
            onDismiss = { showShareFormDialog = false },
            onSubmit = { name, proto, host, port, cc, cn, city, desc, src, prov ->
                onSubmitServer(name, proto, host, port, cc, cn, city, desc, src, prov)
                showShareFormDialog = false
            }
        )
    }

    reportTarget?.let { target ->
        val reasons = listOf(
            strings.commReportReasonOffline,
            strings.commReportReasonMalicious,
            strings.commReportReasonSpam
        )
        var reason by remember { mutableStateOf(reasons.first()) }
        var details by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reportTarget = null },
            title = { Text("${strings.commReportTitlePrefix} ${target.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    reasons.forEach { r ->
                        FilterChip(selected = reason == r, onClick = { reason = r }, label = { Text(r) })
                    }
                    OutlinedTextField(
                        value = details,
                        onValueChange = { details = it },
                        label = { Text(strings.marketListingDetailsField) },
                        maxLines = 3
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onReportServer(target.id, reason, details, target.reportCount)
                    reportTarget = null
                }) { Text(strings.commSubmitReport) }
            },
            dismissButton = { TextButton(onClick = { reportTarget = null }) { Text(strings.cancel) } }
        )
    }

    rateTarget?.let { target ->
        var stars by remember { mutableIntStateOf(5) }
        AlertDialog(
            onDismissRequest = { rateTarget = null },
            title = { Text("${strings.commRateTitlePrefix} ${target.name}") },
            text = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..5).forEach { s ->
                        FilterChip(
                            selected = stars == s,
                            onClick = { stars = s },
                            label = { Text("$s ★") }
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onRateServer(target.id, stars)
                    rateTarget = null
                }) { Text(strings.commSubmitRating) }
            },
            dismissButton = { TextButton(onClick = { rateTarget = null }) { Text(strings.cancel) } }
        )
    }
}

@Composable
private fun ShareCommunityDialog(
    strings: GoatStrings,
    onDismiss: () -> Unit,
    onSubmit: (String, String, String, Int, String, String, String, String, String, String?) -> Unit
) {
    val protocols = listOf("SOCKS5", "HTTPS", "HTTP", "SOCKS4", "WIREGUARD", "OPENVPN", "SHADOWSOCKS", "V2RAY", "MTPROTO")
    var protocol by remember { mutableStateOf("SOCKS5") }
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var portText by remember { mutableStateOf("1080") }
    var countryCode by remember { mutableStateOf("TR") }
    var countryName by remember { mutableStateOf("Türkiye") }
    var city by remember { mutableStateOf("Istanbul") }
    var description by remember { mutableStateOf("") }
    var sourceInfo by remember { mutableStateOf("Community self-hosted") }
    var providerInfo by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.commPublishTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(protocols) { p ->
                        FilterChip(selected = protocol == p, onClick = { protocol = p }, label = { Text(p) })
                    }
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(strings.manualProfileName) }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text(strings.manualHostIp) }, modifier = Modifier.weight(2f), singleLine = true)
                    OutlinedTextField(value = portText, onValueChange = { portText = it.filter { c -> c.isDigit() } }, label = { Text(strings.manualPort) }, modifier = Modifier.weight(1f), singleLine = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = countryCode, onValueChange = { countryCode = it.take(2) }, label = { Text("ISO") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = countryName, onValueChange = { countryName = it }, label = { Text(strings.marketListingCountryField) }, modifier = Modifier.weight(2f), singleLine = true)
                }
                OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text(strings.marketListingCityField) }, singleLine = true)
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text(strings.marketListingDescField) }, maxLines = 2)
                OutlinedTextField(value = sourceInfo, onValueChange = { sourceInfo = it }, label = { Text(strings.commSourceInfoLabel) }, singleLine = true)
                OutlinedTextField(value = providerInfo, onValueChange = { providerInfo = it }, label = { Text(strings.commProviderOptLabel) }, singleLine = true)
                Text(
                    text = strings.commPublicPreviewNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldSafe
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val port = portText.toIntOrNull() ?: 0
                if (name.trim().length >= 2 && host.isNotBlank() && port in 1..65535) {
                    onSubmit(
                        name, protocol, host, port, countryCode, countryName, city,
                        description, sourceInfo, providerInfo.takeIf { it.isNotBlank() }
                    )
                }
            }) { Text(strings.commPublishBtn) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.cancel) } }
    )
}
