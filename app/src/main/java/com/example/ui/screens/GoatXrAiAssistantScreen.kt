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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.GoatAiUiState
import com.example.ai.GoatXrAiViewModel
import com.example.ui.components.GoatGlassCard
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.VioletAura

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoatXrAiAssistantScreen(
    redactedDiagnosticContext: String = "",
    aiViewModel: GoatXrAiViewModel = viewModel()
) {
    val uiState by aiViewModel.uiState.collectAsStateWithLifecycle()
    var question by remember { mutableStateOf("") }

    val quickPrompts = listOf(
        "CORE_NOT_FOUND hatası neden oluşur?",
        "SOCKS5 ile HTTP CONNECT arasındaki fark nedir?",
        "DNS sızıntısını nasıl azaltırım?",
        "Uygulama düzeyi proxy güvenli midir?"
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = VioletAura)
                    Spacer(Modifier.width(8.dp))
                    Text("GoatXr AI Ağ Asistanı", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Gemini tabanlı ağ tanı ve protokol rehberi (Firebase AI Logic & App Check üzerinden, istemci API anahtarı olmadan çalışır). Parola ve belirteçler gönderilmeden önce maskelenir.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickPrompts.forEach { preset ->
                        AssistChip(
                            onClick = {
                                question = preset
                                aiViewModel.askNetworkAssistant(preset, redactedDiagnosticContext)
                            },
                            label = { Text(preset) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it },
                    label = { Text("Ağ veya bağlantı sorunuz") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("ai_assistant_question_input")
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    enabled = uiState !is GoatAiUiState.Loading,
                    onClick = { aiViewModel.askNetworkAssistant(question, redactedDiagnosticContext) },
                    modifier = Modifier.testTag("ai_assistant_send_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Gemini ile Analiz Et")
                }
            }
        }

        item {
            when (val state = uiState) {
                GoatAiUiState.Idle -> Unit
                GoatAiUiState.Loading -> {
                    GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(strokeWidth = 2.dp, color = CyanElectric)
                            Text("Yanıt hazırlanıyor...", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                is GoatAiUiState.Streaming -> {
                    GoatGlassCard(
                        modifier = Modifier.widthIn(max = 640.dp),
                        highlightBorder = CyanElectric.copy(alpha = 0.6f)
                    ) {
                        Text("Yanıt (akış)", style = MaterialTheme.typography.labelMedium, color = CyanElectric)
                        Spacer(Modifier.height(6.dp))
                        Text(state.text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                is GoatAiUiState.Success -> {
                    GoatGlassCard(
                        modifier = Modifier.widthIn(max = 640.dp),
                        highlightBorder = EmeraldSafe.copy(alpha = 0.55f)
                    ) {
                        Text("Gemini Yanıtı", style = MaterialTheme.typography.labelMedium, color = EmeraldSafe)
                        Spacer(Modifier.height(6.dp))
                        Text(state.text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                is GoatAiUiState.Error -> {
                    GoatGlassCard(
                        modifier = Modifier.widthIn(max = 640.dp),
                        highlightBorder = CrimsonAlert.copy(alpha = 0.6f)
                    ) {
                        Text("Hata", style = MaterialTheme.typography.labelMedium, color = CrimsonAlert)
                        Spacer(Modifier.height(4.dp))
                        Text(state.message, style = MaterialTheme.typography.bodySmall, color = AmberWarn)
                    }
                }
            }
        }
    }
}
