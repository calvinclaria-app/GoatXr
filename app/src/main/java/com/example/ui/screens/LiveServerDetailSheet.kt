package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.NetworkStatus
import com.example.data.model.ServerLiveStatus
import com.example.i18n.AppLanguage
import com.example.i18n.LocalGoatStrings
import com.example.i18n.LocaleFormatters
import com.example.i18n.localized
import com.example.ui.components.CircularFlagBadge
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.LocalGoatTokens
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.TurquoiseVivid
import com.example.ui.theme.VioletAura

@Composable
fun liveStatusColor(status: ServerLiveStatus): Color = when (status) {
    ServerLiveStatus.ONLINE -> EmeraldSafe
    ServerLiveStatus.HIGH_LATENCY -> AmberWarn
    ServerLiveStatus.TESTING -> Color(0xFFFACC15)
    ServerLiveStatus.OFFLINE -> CrimsonAlert
    ServerLiveStatus.UNKNOWN -> Color(0xFF94A3B8)
}

@Composable
fun networkStatusColor(status: NetworkStatus): Color = when (status) {
    NetworkStatus.ONLINE -> EmeraldSafe
    NetworkStatus.TCP_REACHABLE -> CyanElectric
    NetworkStatus.UDP_TESTED -> TurquoiseVivid
    NetworkStatus.TIMEOUT -> AmberWarn
    NetworkStatus.CONNECTION_FAILED -> CrimsonAlert
    NetworkStatus.UNKNOWN -> Color(0xFF94A3B8)
}

@Composable
fun LiveServerDetailDialog(
    entry: ServerLocationEntry,
    language: AppLanguage,
    isTesting: Boolean,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRetest: () -> Unit,
    onConnect: () -> Unit
) {
    val tokens = LocalGoatTokens.current
    val strings = LocalGoatStrings.current
    val statusColor = liveStatusColor(entry.liveStatus)
    val netColor = networkStatusColor(entry.networkStatus)
    val displayCountry = entry.countryName.takeIf { !it.equals("Unknown", ignoreCase = true) } ?: strings.valueUnknown
    val displayCity = entry.city.takeIf { !it.equals("Unknown", ignoreCase = true) } ?: strings.valueUnknown

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 24.dp),
            shape = RoundedCornerShape(tokens.cardCorner),
            color = tokens.cardTint.copy(alpha = 0.98f),
            contentColor = tokens.cardContentColor,
            border = BorderStroke(1.2.dp, CyanElectric.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header: Flag, Country, Name, Favorite, Close
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularFlagBadge(countryCode = entry.countryCode, size = 40.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.name,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$displayCountry (${entry.countryCode}) • $displayCity",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.cardSecondaryContentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("detail_favorite_button")
                    ) {
                        Icon(
                            imageVector = if (entry.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = strings.locFilterFavorites,
                            tint = if (entry.favorite) AmberWarn else tokens.cardSecondaryContentColor
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("detail_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = strings.cancel
                        )
                    }
                }

                // Live Availability + Network Status Badges
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50.dp))
                            .background(statusColor.copy(alpha = 0.16f))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isTesting) strings.detailTesting else entry.liveStatus.localized(strings),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = statusColor
                        )
                    }
                    StatusBadge(text = entry.networkStatus.localized(strings), color = netColor)
                    StatusBadge(text = entry.protocolRaw, color = VioletAura)
                }

                HorizontalDivider(color = tokens.cardBorder.copy(alpha = 0.4f))

                // Key-Value Telemetry Card
                GoatGlassCard(contentPadding = 12.dp) {
                    DetailSpecRow(strings.detailEndpointHost, entry.host, isMono = true)
                    DetailSpecRow(strings.detailPort, entry.port.toString(), isMono = true)
                    DetailSpecRow(strings.detailProtocol, entry.protocol.displayName)
                    DetailSpecRow(strings.detailSource, entry.sourceLabel)
                    DetailSpecRow(
                        label = strings.detailMeasuredPing,
                        value = if (entry.latencyMs != null) {
                            val tier = entry.latencyTier?.localized(strings)?.let { " • $it" }.orEmpty()
                            "${entry.latencyMs} ms$tier"
                        } else {
                            strings.proxyPingIdle
                        },
                        valueColor = if (entry.latencyMs != null) statusColor else tokens.cardSecondaryContentColor,
                        isMono = true
                    )
                    DetailSpecRow(
                        label = strings.detailReachability,
                        value = entry.verificationStatus.localized(strings)
                    )
                    DetailSpecRow(
                        label = strings.detailNetworkStatus,
                        value = "${entry.networkStatus.localized(strings)} (${strings.detailProbeOnlyNote})",
                        valueColor = netColor
                    )
                    DetailSpecRow(
                        label = strings.detailLastTested,
                        value = entry.lastTestedAt?.let {
                            LocaleFormatters.formatDateTime(it, language)
                        } ?: strings.detailNotTestedYet
                    )
                }

                // Engine Notice when non-native VPN engine or legacy PPTP
                if (!entry.isEngineConnectable) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(AmberWarn.copy(alpha = 0.14f))
                            .padding(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = AmberWarn,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = when {
                                entry.isPolicyBlocked ->
                                    com.example.data.remote.GoatXrPolicyConstants.BLOCKED_EXIT_PROFILE_MESSAGE_TR
                                entry.protocol.isLegacyUnsafe -> strings.detailPptpDisabled
                                else -> String.format(strings.detailVpnNativeNotice, entry.protocol.displayName)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = AmberWarn
                        )
                    }
                }

                if (entry.notes.isNotBlank()) {
                    Text(
                        text = entry.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.cardSecondaryContentColor
                    )
                }

                // Actions: Retest + Connect
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onRetest,
                        enabled = !isTesting,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("detail_retest_button")
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (isTesting) strings.detailTesting else strings.detailRetest)
                    }

                    Button(
                        onClick = onConnect,
                        enabled = entry.isEngineConnectable,
                        modifier = Modifier
                            .weight(1.2f)
                            .minimumInteractiveComponentSize()
                            .testTag("detail_connect_button")
                    ) {
                        Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when {
                                entry.isPolicyBlocked -> "Engelli"
                                entry.isEngineConnectable -> strings.btnConnect
                                else -> strings.detailEngineNa
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailSpecRow(
    label: String,
    value: String,
    valueColor: Color? = null,
    isMono: Boolean = false
) {
    val tokens = LocalGoatTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = tokens.cardSecondaryContentColor,
            modifier = Modifier.weight(0.9f)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            style = if (isMono) MonoMetricStyle else MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = valueColor ?: tokens.cardContentColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.3f)
        )
    }
}
