package com.example.vpn

import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.ConnectionState

/**
 * V32.1 canonical connection lifecycle states (single source of truth).
 */
enum class MelissaConnectionState(
    val titleTr: String,
    val titleEn: String,
    val isBusy: Boolean,
    val isTerminalFailure: Boolean
) {
    IDLE("Bağlan", "Connect", isBusy = false, isTerminalFailure = false),
    PREPARING("Bağlanıyor…", "Connecting…", isBusy = true, isTerminalFailure = false),
    PERMISSION_REQUIRED("VPN İzni Gerekli", "Permission Required", isBusy = false, isTerminalFailure = false),
    ENGINE_LOADING("Bağlanıyor…", "Connecting…", isBusy = true, isTerminalFailure = false),
    CONNECTING("Bağlanıyor…", "Connecting…", isBusy = true, isTerminalFailure = false),
    TUN_ESTABLISHING("Bağlanıyor…", "Connecting…", isBusy = true, isTerminalFailure = false),
    HANDSHAKING("Bağlanıyor…", "Connecting…", isBusy = true, isTerminalFailure = false),
    VERIFYING_EXIT_IP("Bağlanıyor…", "Connecting…", isBusy = true, isTerminalFailure = false),
    CONNECTED("Bağlandı", "Connected", isBusy = false, isTerminalFailure = false),
    RETRYING("En uygun sunucu deneniyor…", "Trying the best server…", isBusy = true, isTerminalFailure = false),
    DISCONNECTING("Bağlantı kesiliyor…", "Disconnecting…", isBusy = true, isTerminalFailure = false),
    FAILED("Bağlantı kurulamadı", "Connection failed", isBusy = false, isTerminalFailure = true),
    REVOKED("Bağlantı izni iptal edildi", "VPN permission revoked", isBusy = false, isTerminalFailure = true)
}

/**
 * Exact Goat Man background scene derived from [MelissaConnectionState].
 * Zero tobacco, alcohol, vaping, or adult imagery.
 */
enum class MelissaGoatScene {
    /** IDLE / DISCONNECTED: calm relaxed neutral goat scene */
    NEUTRAL,
    /** PREPARING / CONNECTING / ENGINE_LOADING / TUN_ESTABLISHING / HANDSHAKING / VERIFYING_EXIT_IP: running goat */
    RUNNING,
    /** RETRYING / Auto Plus failover: praying goat with optional "Hah, oldu olacak…" */
    PRAYING,
    /** CONNECTED (only after tunnel confirmed!): calmly gazing at landscape horizon */
    LANDSCAPE_SUCCESS,
    /** FAILED / REVOKED: concerned goat (never shows success landscape!) */
    CONCERNED,
    /** DISCONNECTING: calm winding down */
    DISCONNECTING;

    companion object {
        fun fromState(state: MelissaConnectionState): MelissaGoatScene = when (state) {
            MelissaConnectionState.IDLE,
            MelissaConnectionState.PERMISSION_REQUIRED -> NEUTRAL
            MelissaConnectionState.PREPARING,
            MelissaConnectionState.ENGINE_LOADING,
            MelissaConnectionState.CONNECTING,
            MelissaConnectionState.TUN_ESTABLISHING,
            MelissaConnectionState.HANDSHAKING,
            MelissaConnectionState.VERIFYING_EXIT_IP -> RUNNING
            MelissaConnectionState.RETRYING -> PRAYING
            MelissaConnectionState.CONNECTED -> LANDSCAPE_SUCCESS
            MelissaConnectionState.FAILED,
            MelissaConnectionState.REVOKED -> CONCERNED
            MelissaConnectionState.DISCONNECTING -> DISCONNECTING
        }
    }
}

data class MelissaConnectionSnapshot(
    val state: MelissaConnectionState = MelissaConnectionState.IDLE,
    val stageCode: String = "IDLE",
    val messageTr: String = "",
    val messageEn: String = "",
    val errorCategory: ConnectionErrorCategory? = null,
    val safeErrorCode: String = "",
    val retryable: Boolean = false,
    val attemptNumber: Int = 0,
    val maxAttempts: Int = 0,
    val candidateLabel: String = "",
    val exitIpVerified: Boolean = false,
    val updatedAtMs: Long = 0L
) {
    val goatScene: MelissaGoatScene
        get() = MelissaGoatScene.fromState(state)

    fun primaryHeadline(isTurkish: Boolean): String = when {
        state == MelissaConnectionState.CONNECTED && !exitIpVerified ->
            if (isTurkish) "Bağlandı — çıkış IP doğrulanmadı" else "Connected — exit IP unverified"
        isTurkish -> state.titleTr
        else -> state.titleEn
    }
}

/**
 * Pure, testable state machine enforcing legal V32.1 transitions,
 * rejecting illegal jumps (e.g., FAILED -> CONNECTED without connecting),
 * and guarding against duplicate Connect taps.
 */
class ConnectionStateMachine(
    initialState: MelissaConnectionState = MelissaConnectionState.IDLE,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private var snapshot = MelissaConnectionSnapshot(
        state = initialState,
        stageCode = initialState.name,
        updatedAtMs = clockMs()
    )

    fun current(): MelissaConnectionSnapshot = snapshot

    /**
     * Returns false if a connection attempt or disconnect is already underway,
     * preventing duplicate parallel connect loops from rapid taps.
     */
    fun canAcceptConnectTap(): Boolean = when (snapshot.state) {
        MelissaConnectionState.IDLE,
        MelissaConnectionState.PERMISSION_REQUIRED,
        MelissaConnectionState.FAILED,
        MelissaConnectionState.REVOKED -> true
        else -> false
    }

    fun isLegalTransition(from: MelissaConnectionState, to: MelissaConnectionState): Boolean {
        if (from == to) return true
        // Revoke or Disconnect can interrupt almost any active state.
        if (to == MelissaConnectionState.REVOKED) return true
        if (to == MelissaConnectionState.DISCONNECTING && from != MelissaConnectionState.IDLE) return true
        return when (from) {
            MelissaConnectionState.IDLE -> to in setOf(
                MelissaConnectionState.PREPARING,
                MelissaConnectionState.PERMISSION_REQUIRED,
                MelissaConnectionState.RETRYING,
                MelissaConnectionState.FAILED
            )
            MelissaConnectionState.PERMISSION_REQUIRED -> to in setOf(
                MelissaConnectionState.IDLE,
                MelissaConnectionState.PREPARING,
                MelissaConnectionState.FAILED
            )
            MelissaConnectionState.PREPARING -> to in setOf(
                MelissaConnectionState.PERMISSION_REQUIRED,
                MelissaConnectionState.ENGINE_LOADING,
                MelissaConnectionState.CONNECTING,
                MelissaConnectionState.RETRYING,
                MelissaConnectionState.FAILED,
                MelissaConnectionState.IDLE
            )
            MelissaConnectionState.ENGINE_LOADING -> to in setOf(
                MelissaConnectionState.CONNECTING,
                MelissaConnectionState.TUN_ESTABLISHING,
                MelissaConnectionState.RETRYING,
                MelissaConnectionState.FAILED
            )
            MelissaConnectionState.CONNECTING -> to in setOf(
                MelissaConnectionState.TUN_ESTABLISHING,
                MelissaConnectionState.HANDSHAKING,
                MelissaConnectionState.RETRYING,
                MelissaConnectionState.FAILED
            )
            MelissaConnectionState.TUN_ESTABLISHING -> to in setOf(
                MelissaConnectionState.HANDSHAKING,
                MelissaConnectionState.VERIFYING_EXIT_IP,
                MelissaConnectionState.RETRYING,
                MelissaConnectionState.FAILED
            )
            MelissaConnectionState.HANDSHAKING -> to in setOf(
                MelissaConnectionState.VERIFYING_EXIT_IP,
                MelissaConnectionState.CONNECTED,
                MelissaConnectionState.RETRYING,
                MelissaConnectionState.FAILED
            )
            MelissaConnectionState.VERIFYING_EXIT_IP -> to in setOf(
                MelissaConnectionState.CONNECTED,
                MelissaConnectionState.RETRYING,
                MelissaConnectionState.FAILED
            )
            MelissaConnectionState.CONNECTED -> to in setOf(
                MelissaConnectionState.DISCONNECTING,
                MelissaConnectionState.RETRYING,
                MelissaConnectionState.FAILED
            )
            MelissaConnectionState.RETRYING -> to in setOf(
                MelissaConnectionState.PREPARING,
                MelissaConnectionState.ENGINE_LOADING,
                MelissaConnectionState.CONNECTING,
                MelissaConnectionState.TUN_ESTABLISHING,
                MelissaConnectionState.HANDSHAKING,
                MelissaConnectionState.VERIFYING_EXIT_IP,
                MelissaConnectionState.CONNECTED,
                MelissaConnectionState.FAILED,
                MelissaConnectionState.IDLE
            )
            MelissaConnectionState.DISCONNECTING -> to in setOf(
                MelissaConnectionState.IDLE,
                MelissaConnectionState.FAILED
            )
            MelissaConnectionState.FAILED,
            MelissaConnectionState.REVOKED -> to in setOf(
                MelissaConnectionState.IDLE,
                MelissaConnectionState.PREPARING,
                MelissaConnectionState.PERMISSION_REQUIRED,
                MelissaConnectionState.RETRYING
            )
        }
    }

    fun transition(
        to: MelissaConnectionState,
        stageCode: String = to.name,
        messageTr: String = "",
        messageEn: String = "",
        errorCategory: ConnectionErrorCategory? = null,
        safeErrorCode: String = "",
        retryable: Boolean = false,
        attemptNumber: Int = snapshot.attemptNumber,
        maxAttempts: Int = snapshot.maxAttempts,
        candidateLabel: String = snapshot.candidateLabel,
        exitIpVerified: Boolean = if (to == MelissaConnectionState.CONNECTED) snapshot.exitIpVerified else false
    ): Boolean {
        if (!isLegalTransition(snapshot.state, to)) return false
        val resetCounters = to == MelissaConnectionState.IDLE || to == MelissaConnectionState.DISCONNECTING
        snapshot = MelissaConnectionSnapshot(
            state = to,
            stageCode = stageCode,
            messageTr = messageTr,
            messageEn = messageEn,
            errorCategory = errorCategory,
            safeErrorCode = safeErrorCode,
            retryable = retryable,
            attemptNumber = if (resetCounters) 0 else attemptNumber,
            maxAttempts = if (resetCounters) 0 else maxAttempts,
            candidateLabel = if (resetCounters) "" else candidateLabel,
            exitIpVerified = exitIpVerified,
            updatedAtMs = clockMs()
        )
        return true
    }

    fun resetToIdle() {
        snapshot = MelissaConnectionSnapshot(
            state = MelissaConnectionState.IDLE,
            stageCode = "IDLE",
            updatedAtMs = clockMs()
        )
    }

    companion object {
        fun fromLegacyState(
            state: ConnectionState,
            tunnelVerificationStage: String = "",
            errorCategory: ConnectionErrorCategory? = null,
            autoPlusAttempt: Int = 0,
            autoPlusMaxAttempts: Int = 0,
            autoPlusCandidateLabel: String = "",
            exitIpVerified: Boolean = false
        ): MelissaConnectionSnapshot {
            val mapped = when {
                autoPlusAttempt > 0 && (state.isInProgress || state == ConnectionState.SCANNING) ->
                    MelissaConnectionState.RETRYING
                state == ConnectionState.DISCONNECTED || state == ConnectionState.SERVER_SELECTED ->
                    MelissaConnectionState.IDLE
                state == ConnectionState.SCANNING ->
                    MelissaConnectionState.PREPARING
                state == ConnectionState.CONNECTING -> when (tunnelVerificationStage) {
                    "ENGINE_LOADING" -> MelissaConnectionState.ENGINE_LOADING
                    "TUN_ESTABLISHING" -> MelissaConnectionState.TUN_ESTABLISHING
                    else -> MelissaConnectionState.CONNECTING
                }
                state == ConnectionState.AUTHENTICATING ->
                    MelissaConnectionState.HANDSHAKING
                state == ConnectionState.HANDSHAKE_VERIFICATION -> when (tunnelVerificationStage) {
                    "EXIT_IP_CHECK" -> MelissaConnectionState.VERIFYING_EXIT_IP
                    else -> MelissaConnectionState.HANDSHAKING
                }
                state == ConnectionState.RECONNECTING ->
                    MelissaConnectionState.RETRYING
                state == ConnectionState.CONNECTED ->
                    MelissaConnectionState.CONNECTED
                state == ConnectionState.DISCONNECTING ->
                    MelissaConnectionState.DISCONNECTING
                errorCategory == ConnectionErrorCategory.VPN_PERMISSION_DENIED ->
                    MelissaConnectionState.PERMISSION_REQUIRED
                errorCategory == ConnectionErrorCategory.VPN_PERMISSION_REVOKED ->
                    MelissaConnectionState.REVOKED
                state.isFailure ->
                    MelissaConnectionState.FAILED
                else -> MelissaConnectionState.IDLE
            }
            return MelissaConnectionSnapshot(
                state = mapped,
                stageCode = tunnelVerificationStage.ifBlank { mapped.name },
                errorCategory = errorCategory,
                safeErrorCode = errorCategory?.v8DiagnosticCode.orEmpty(),
                retryable = errorCategory?.retryable == true,
                attemptNumber = autoPlusAttempt,
                maxAttempts = autoPlusMaxAttempts,
                candidateLabel = autoPlusCandidateLabel,
                exitIpVerified = mapped == MelissaConnectionState.CONNECTED && exitIpVerified
            )
        }
    }
}
