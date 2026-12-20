package com.example.ai

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.DiagnosticRedactor
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private const val TAG = "GoatXrAiViewModel"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

sealed interface GoatAiUiState {
    data object Idle : GoatAiUiState
    data object Loading : GoatAiUiState
    data class Streaming(val text: String) : GoatAiUiState
    data class Success(val text: String) : GoatAiUiState
    data class Error(val message: String) : GoatAiUiState
}

/**
 * Real Firebase AI Logic (Gemini API) network diagnostics & troubleshooting assistant.
 * Uses gemini-4-hydrogen (ThinkingLevel.LOW) with automatic failover to gemini-3.5-flash-lite
 * (ThinkingLevel.MINIMAL) on transient errors, streaming responses, and zero client API keys.
 */
class GoatXrAiViewModel : ViewModel() {

    private val systemPrompt = content {
        text(
            "You are the GoatXr Network Diagnostics Assistant inside an Android VPN/proxy utility. " +
                "Respond concisely in Turkish unless the user writes in another language. " +
                "Always be strictly honest: explain CORE_NOT_FOUND when native .so TUN cores are unbundled, " +
                "never advise disabling TLS verification or downloading untrusted binaries, " +
                "never promise full-device VPN protection from an app-level proxy, " +
                "and redact any accidental credentials or tokens in your replies."
        )
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryModel by lazy {
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private val _uiState = MutableStateFlow<GoatAiUiState>(GoatAiUiState.Idle)
    val uiState: StateFlow<GoatAiUiState> = _uiState.asStateFlow()

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    fun askNetworkAssistant(userQuestion: String, redactedDiagnosticContext: String = "") {
        val cleanQuestion = DiagnosticRedactor.redact(userQuestion.trim())
        if (cleanQuestion.isBlank()) {
            _uiState.value = GoatAiUiState.Error("Lütfen bir soru veya tanı özeti girin.")
            return
        }
        val prompt = buildString {
            append(cleanQuestion)
            if (redactedDiagnosticContext.isNotBlank()) {
                append("\n\nMaskelenmiş tanı bağlamı:\n")
                append(DiagnosticRedactor.redact(redactedDiagnosticContext).take(1500))
            }
        }

        viewModelScope.launch {
            _uiState.value = GoatAiUiState.Loading
            try {
                val fullText = runWithFallback { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            buffer.append(delta)
                            _uiState.value = GoatAiUiState.Streaming(buffer.toString())
                        }
                    }
                    buffer.toString()
                }
                if (fullText.isNotBlank()) {
                    _uiState.value = GoatAiUiState.Success(fullText)
                } else {
                    _uiState.value = GoatAiUiState.Error("Model boş bir yanıt döndürdü.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini streaming timed out after fallback", e)
                _uiState.value = GoatAiUiState.Error("Yanıt süresi doldu. Lütfen tekrar deneyin.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Firebase AI generation failed", e)
                _uiState.value = GoatAiUiState.Error(
                    e.localizedMessage ?: "Gemini AI isteği başarısız oldu."
                )
            }
        }
    }

    fun reset() {
        _uiState.value = GoatAiUiState.Idle
    }
}
