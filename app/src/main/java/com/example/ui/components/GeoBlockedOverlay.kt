package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.remote.GeoPolicyDecision
import com.example.i18n.AppLanguage
import com.example.i18n.LocalGoatStrings
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.LocalGoatTokens

@Composable
fun GeoAccessGateScreen(
    decision: GeoPolicyDecision,
    currentLanguage: AppLanguage,
    isBusy: Boolean,
    onRetry: () -> Unit,
    onSubmitAppeal: (String) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit
) {
    val strings = LocalGoatStrings.current
    val tokens = LocalGoatTokens.current
    var showAppealDialog by remember { mutableStateOf(false) }
    var showLanguagePicker by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        when (decision) {
            is GeoPolicyDecision.Blocked -> {
                GoatGlassCard(
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .testTag("geo_blocked_card"),
                    highlightBorder = CrimsonAlert.copy(alpha = 0.65f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusBadge(text = decision.detectedCountryCode, color = CrimsonAlert)
                        TextButton(onClick = { showLanguagePicker = true }) {
                            Icon(Icons.Rounded.Language, contentDescription = strings.settingsLanguageTitle, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(currentLanguage.nativeName)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Icon(
                        imageVector = Icons.Rounded.Block,
                        contentDescription = strings.geoBlockedTitle,
                        tint = CrimsonAlert,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = strings.geoBlockedTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        color = tokens.cardContentColor
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = strings.geoBlockedMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.cardContentColor
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "${decision.detectedCountryName} (${decision.detectedCountryCode}) • ${strings.geoBlockedFootnote}",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.cardSecondaryContentColor
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onRetry,
                            enabled = !isBusy,
                            modifier = Modifier.testTag("geo_retry_button")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.geoRetryButton)
                        }
                        if (BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
                            OutlinedButton(
                                onClick = { showAppealDialog = true },
                                enabled = !isBusy,
                                modifier = Modifier.testTag("geo_appeal_button")
                            ) {
                                Icon(Icons.Rounded.SupportAgent, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(strings.geoAppealTitle)
                            }
                        }
                    }
                }
            }

            is GeoPolicyDecision.VerificationError -> {
                GoatGlassCard(
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .testTag("geo_error_card"),
                    highlightBorder = AmberWarn.copy(alpha = 0.65f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudOff,
                        contentDescription = strings.geoErrorTitle,
                        tint = AmberWarn,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = strings.geoErrorTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        color = tokens.cardContentColor
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "${strings.geoErrorMessage}\n(${decision.reason})",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.cardSecondaryContentColor
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = onRetry,
                        enabled = !isBusy,
                        modifier = Modifier.testTag("geo_error_retry_button")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.geoRetryButton)
                    }
                }
            }

            else -> Unit
        }
    }

    if (showAppealDialog) {
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAppealDialog = false },
            title = { Text(strings.geoAppealTitle) },
            text = {
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(strings.geoAppealHint) },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (note.isNotBlank()) {
                        onSubmitAppeal(note)
                        showAppealDialog = false
                    }
                }) {
                    Text(strings.geoAppealSubmit)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAppealDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showLanguagePicker) {
        AlertDialog(
            onDismissRequest = { showLanguagePicker = false },
            title = { Text(strings.settingsLanguageTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AppLanguage.entries.forEach { lang ->
                        TextButton(
                            onClick = {
                                onSelectLanguage(lang)
                                showLanguagePicker = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "${lang.nativeName} (${lang.englishName})",
                                color = if (lang == currentLanguage) CyanElectric else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguagePicker = false }) { Text(strings.cancel) }
            }
        )
    }
}
