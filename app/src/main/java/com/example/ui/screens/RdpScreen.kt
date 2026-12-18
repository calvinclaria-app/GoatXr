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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Monitor
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.ServerProfileEntity
import com.example.i18n.LocalGoatStrings
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.viewmodel.ServerHubUiState

@Composable
fun RdpScreen(
    profiles: List<ServerProfileEntity>,
    uiState: ServerHubUiState,
    onAddRdpProfile: () -> Unit,
    onProbeRdp: (ServerProfileEntity) -> Unit,
    onDeleteProfile: (ServerProfileEntity) -> Unit
) {
    val strings = LocalGoatStrings.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("rdp_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(
                modifier = Modifier.widthIn(max = 640.dp),
                highlightBorder = if (uiState.rdpCapability.isNativeEngineInstalled) EmeraldSafe else AmberWarn
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Monitor, contentDescription = null, tint = AmberWarn)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.rdpTitle, style = MaterialTheme.typography.titleMedium)
                    }
                    StatusBadge(
                        text = if (uiState.rdpCapability.isNativeEngineInstalled) "READY" else strings.rdpNotAvailableBadge,
                        color = if (uiState.rdpCapability.isNativeEngineInstalled) EmeraldSafe else AmberWarn
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = strings.rdpNotAvailableBody,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Button(onClick = onAddRdpProfile, modifier = Modifier.testTag("add_rdp_profile_btn")) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.srvAddProfile)
                }
            }
        }

        uiState.lastRdpProbe?.let { probe ->
            item {
                GoatGlassCard(
                    modifier = Modifier.widthIn(max = 640.dp),
                    highlightBorder = if (probe.reachable) EmeraldSafe else CrimsonAlert
                ) {
                    Text(probe.detail, style = MonoMetricStyle)
                }
            }
        }

        item {
            Column(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(title = strings.rdpSavedProfiles)
            }
        }

        items(profiles, key = { it.id }) { profile ->
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(profile.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${profile.username}@${profile.host}:${profile.port} • ${profile.rdpResolution}",
                            style = MonoMetricStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(onClick = { onProbeRdp(profile) }, enabled = !uiState.isBusy) {
                            Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.test)
                        }
                        IconButton(onClick = { onDeleteProfile(profile) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = strings.delete, tint = CrimsonAlert)
                        }
                    }
                }
            }
        }
    }
}
