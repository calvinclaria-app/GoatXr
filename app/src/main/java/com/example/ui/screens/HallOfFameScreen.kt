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
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.VerifiedConnectionSessionEntity
import com.example.data.repository.HallOfFameCatalog
import com.example.data.repository.HallOfFameSummary
import com.example.data.repository.PlayGamesSyncAdapter
import com.example.i18n.AppLanguage
import com.example.i18n.LocalGoatStrings
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.MonoMetricStyle
import com.example.util.ShareCardAspect

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HallOfFameScreen(
    summary: HallOfFameSummary,
    sessions: List<VerifiedConnectionSessionEntity>,
    language: AppLanguage,
    useNeutralLabels: Boolean,
    nickname: String,
    onToggleNeutralLabels: (Boolean) -> Unit,
    onNicknameChange: (String) -> Unit,
    onShareCard: (ShareCardAspect) -> Unit
) {
    val context = LocalContext.current
    val strings = LocalGoatStrings.current
    val playGamesStatus = remember(language) { PlayGamesSyncAdapter.inspectCapability(context, language) }
    val durationLabel = HallOfFameCatalog.formatDurationHoursMinutes(summary.totalVerifiedSeconds, language)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("hall_of_fame_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = strings.v81.hofTitle,
                    subtitle = strings.v81.hofSubtitle
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(strings.v81.hofVerifiedTimeLabel, style = MaterialTheme.typography.labelSmall)
                        Text(durationLabel, style = MonoMetricStyle, color = EmeraldSafe)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(strings.v81.hofVerifiedSessionsLabel, style = MaterialTheme.typography.labelSmall)
                        Text("${summary.verifiedSessionCount}", style = MonoMetricStyle, color = CyanElectric)
                    }
                }
                summary.nextLocked?.let { next ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "${next.spec.resolveDisplayTitle(useNeutralLabels, language)} (${(next.progressFraction * 100).toInt()}%)",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { next.progressFraction },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.v81.hofNeutralToggleLabel, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = strings.v81.hofNeutralToggleSub,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = useNeutralLabels,
                        onCheckedChange = onToggleNeutralLabels,
                        modifier = Modifier.testTag("hof_neutral_toggle")
                    )
                }
            }
        }

        // Local PNG Share Card Controls
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                OutlinedTextField(
                    value = nickname,
                    onValueChange = onNicknameChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(strings.v81.hofShareNicknameLabel) }
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = strings.v81.hofShareNoSecretsNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onShareCard(ShareCardAspect.PORTRAIT_9_16) },
                        modifier = Modifier.testTag("hof_share_916_btn")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.v81.hofShareCard916Btn)
                    }
                    OutlinedButton(
                        onClick = { onShareCard(ShareCardAspect.SQUARE_1_1) },
                        modifier = Modifier.testTag("hof_share_11_btn")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.v81.hofShareCard11Btn)
                    }
                }
            }
        }

        // 7 Achievement Tiers
        items(summary.tiers, key = { it.spec.id }) { tier ->
            val accent = Color(tier.spec.badgeHexColor)
            val title = tier.spec.resolveDisplayTitle(useNeutralLabels, language)
            val subtitle = tier.spec.resolveSubtitle(language)
            GoatGlassCard(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .testTag("hof_tier_${tier.spec.id.lowercase()}"),
                highlightBorder = if (tier.unlocked) accent else null
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = if (tier.unlocked) Icons.Rounded.EmojiEvents else Icons.Rounded.Lock,
                            contentDescription = title,
                            tint = if (tier.unlocked) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(title, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    StatusBadge(
                        text = if (tier.unlocked) strings.v81.hofUnlockedBadge else strings.v81.hofLockedBadge,
                        color = if (tier.unlocked) EmeraldSafe else AmberWarn
                    )
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { tier.progressFraction },
                    modifier = Modifier.fillMaxWidth(),
                    color = accent
                )
            }
        }

        // Optional Play Games Capability Card
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.SportsEsports, contentDescription = null, tint = CyanElectric)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.v81.hofPlayGamesTitle, style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.height(6.dp))
                StatusBadge(
                    text = playGamesStatus.statusTitle,
                    color = if (playGamesStatus.sdkConfigured) EmeraldSafe else AmberWarn
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = playGamesStatus.statusDetail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Verified Session Audit Log
        if (sessions.isNotEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Verified, contentDescription = null, tint = EmeraldSafe)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.recentVerifiedSessions, style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(6.dp))
                    sessions.take(5).forEach { s ->
                        Text(
                            text = "• ${s.profileName} (${s.protocol}) — ${HallOfFameCatalog.formatDurationHoursMinutes(s.verifiedActiveSeconds, language)} [${s.status}]",
                            style = MonoMetricStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
