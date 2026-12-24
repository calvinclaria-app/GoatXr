package com.example.ui.components

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.provider.Settings
import android.view.Surface as AndroidSurface
import android.view.TextureView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Troubleshoot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.TurquoiseVivid
import com.example.vpn.MelissaConnectionSnapshot
import com.example.vpn.MelissaConnectionState
import com.example.vpn.MelissaGoatScene

/**
 * Pure, testable playback policy for the V98 single Home connection card media assets:
 * - `res/raw/goat_connecting_blurred.mp4` (640x360, 16:9, 18fps, 8s, muted/no audio)
 * - `res/drawable-nodpi/goat_connected_still.webp` (640x360, 16:9 static poster)
 */
object MelissaMediaPolicy {
    fun shouldPlayConnectingVideo(
        state: MelissaConnectionState,
        animationsEnabled: Boolean,
        isForeground: Boolean,
        systemReducedMotion: Boolean
    ): Boolean {
        if (!animationsEnabled || !isForeground || systemReducedMotion) return false
        return when (state) {
            MelissaConnectionState.PREPARING,
            MelissaConnectionState.ENGINE_LOADING,
            MelissaConnectionState.CONNECTING,
            MelissaConnectionState.TUN_ESTABLISHING,
            MelissaConnectionState.HANDSHAKING,
            MelissaConnectionState.VERIFYING_EXIT_IP,
            MelissaConnectionState.RETRYING -> true
            MelissaConnectionState.IDLE,
            MelissaConnectionState.PERMISSION_REQUIRED,
            MelissaConnectionState.CONNECTED,
            MelissaConnectionState.DISCONNECTING,
            MelissaConnectionState.FAILED,
            MelissaConnectionState.REVOKED -> false
        }
    }

    fun shouldShowStaticConnectedPoster(state: MelissaConnectionState): Boolean =
        state == MelissaConnectionState.CONNECTED

    fun shouldStopVideoDecoder(state: MelissaConnectionState): Boolean =
        !shouldPlayConnectingVideo(
            state = state,
            animationsEnabled = true,
            isForeground = true,
            systemReducedMotion = false
        )
}

/**
 * V98 unified single Home connection card featuring the real muted looping
 * `goat_connecting_blurred.mp4` (during connecting/retrying) and static
 * `goat_connected_still.webp` (when connected, idle, failed, or fallback).
 */
@Composable
fun MelissaConnectionCard(
    snapshot: MelissaConnectionSnapshot,
    selectedServerName: String,
    selectedProtocolLabel: String,
    countryLabel: String,
    durationText: String,
    conciseStatusLine: String,
    isTurkish: Boolean,
    enabled: Boolean,
    animationsEnabled: Boolean,
    onPrimaryAction: () -> Unit,
    onCancelRetry: () -> Unit,
    onChangeServer: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isForeground by remember { mutableStateOf(true) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isForeground = event.targetState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val systemReducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }

    val scene = snapshot.goatScene
    val playConnectingVideo = MelissaMediaPolicy.shouldPlayConnectingVideo(
        state = snapshot.state,
        animationsEnabled = animationsEnabled,
        isForeground = isForeground,
        systemReducedMotion = systemReducedMotion
    )

    val accentColor by animateColorAsState(
        targetValue = when (snapshot.state) {
            MelissaConnectionState.CONNECTED -> if (snapshot.exitIpVerified) EmeraldSafe else CyanElectric
            MelissaConnectionState.RETRYING,
            MelissaConnectionState.DISCONNECTING,
            MelissaConnectionState.PERMISSION_REQUIRED -> AmberWarn
            MelissaConnectionState.FAILED,
            MelissaConnectionState.REVOKED -> CrimsonAlert
            MelissaConnectionState.PREPARING,
            MelissaConnectionState.ENGINE_LOADING,
            MelissaConnectionState.CONNECTING,
            MelissaConnectionState.TUN_ESTABLISHING,
            MelissaConnectionState.HANDSHAKING,
            MelissaConnectionState.VERIFYING_EXIT_IP -> CyanElectric
            MelissaConnectionState.IDLE -> TurquoiseVivid
        },
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        label = "melissaCardAccent"
    )

    val headline = snapshot.primaryHeadline(isTurkish)
    val isDisconnecting = snapshot.state == MelissaConnectionState.DISCONNECTING
    val isRetrying = snapshot.state == MelissaConnectionState.RETRYING
    val isConnected = snapshot.state == MelissaConnectionState.CONNECTED
    val isFailed = snapshot.state == MelissaConnectionState.FAILED || snapshot.state == MelissaConnectionState.REVOKED
    val isConnecting = snapshot.state.isBusy && !isRetrying && !isDisconnecting

    val primaryButtonText = when {
        isConnected -> if (isTurkish) "Bağlantıyı Kes" else "Disconnect"
        isDisconnecting -> if (isTurkish) "Kesiliyor…" else "Stopping…"
        isRetrying -> if (isTurkish) "Denemeyi İptal Et" else "Cancel Retry"
        isConnecting -> if (isTurkish) "İptal Et" else "Cancel"
        isFailed -> if (isTurkish) "Tekrar Dene" else "Retry"
        else -> if (isTurkish) "Bağlan" else "Connect"
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 640.dp)
            .testTag("melissa_single_connection_card"),
        shape = RoundedCornerShape(24.dp),
        color = Color(0xFF0A1426),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
        shadowElevation = 6.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 216.dp)
                .clip(RoundedCornerShape(24.dp))
                .semantics {
                    contentDescription = when {
                        isConnected -> if (isTurkish) "Bağlantı kartı: Bağlandı" else "Connection card: Connected"
                        playConnectingVideo -> if (isTurkish) "Bağlantı kartı: Bağlanıyor videosu" else "Connection card: Connecting video"
                        isFailed -> if (isTurkish) "Bağlantı kartı: Bağlantı kurulamadı" else "Connection card: Connection failed"
                        else -> if (isTurkish) "Bağlantı kartı: Hazır" else "Connection card: Ready"
                    }
                }
                .testTag("melissa_scene_${scene.name.lowercase()}")
        ) {
            // Static 16:9 poster (shown when connected, idle, failed, reduced motion, or decoder fallback)
            Image(
                painter = painterResource(id = R.drawable.goat_connected_still),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .testTag("melissa_static_poster")
            )

            // Muted looping MP4 only while actively connecting/verifying/retrying in foreground
            if (playConnectingVideo) {
                MutedLoopingConnectionVideo(
                    rawResId = R.raw.goat_connecting_blurred,
                    modifier = Modifier
                        .matchParentSize()
                        .testTag("melissa_connecting_video")
                )
            }

            // State-matched translucent overlay scrim so text stays sharp and errors never look like success
            val scrimBrush = when {
                isConnected -> Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xD8061522),
                        Color(0xA6082735),
                        Color(0x400A3742)
                    )
                )
                isRetrying -> Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xE0141320),
                        Color(0xB8211926),
                        Color(0x55122036)
                    )
                )
                isFailed -> Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xF01C0D14),
                        Color(0xDD17101C),
                        Color(0xA80E121D)
                    )
                )
                isConnecting -> Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xDA071324),
                        Color(0xA60A2138),
                        Color(0x4A0C2A44)
                    )
                )
                else -> Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xE8071120),
                        Color(0xC209172B),
                        Color(0x700A1A30)
                    )
                )
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(scrimBrush)
            )

            // Foreground interactive controls (clean iOS-inspired hierarchy)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("melissa_connection_headline")
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = selectedServerName,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = Color(0xFFF1F5F9),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaParts = buildList {
                        if (selectedProtocolLabel.isNotBlank()) add(selectedProtocolLabel)
                        if (countryLabel.isNotBlank() && countryLabel != "UN") add(countryLabel)
                        if (isConnected) add(durationText)
                    }.joinToString("  •  ")
                    Text(
                        text = metaParts,
                        style = MonoMetricStyle,
                        color = Color(0xFFBBD2EA),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                when {
                    isRetrying -> {
                        Text(
                            text = if (isTurkish) "Başka sunucu deneniyor…" else "Trying another server…",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = AmberWarn
                        )
                        if (snapshot.maxAttempts > 0 && snapshot.attemptNumber > 0) {
                            val cand = snapshot.candidateLabel.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                            Text(
                                text = if (isTurkish) {
                                    "Deneme ${snapshot.attemptNumber}/${snapshot.maxAttempts}$cand"
                                } else {
                                    "Attempt ${snapshot.attemptNumber}/${snapshot.maxAttempts}$cand"
                                },
                                style = MonoMetricStyle,
                                color = Color(0xFFE2E8F0),
                                modifier = Modifier.testTag("melissa_retry_attempt_text")
                            )
                        }
                    }
                    isFailed -> {
                        Text(
                            text = conciseStatusLine.ifBlank {
                                if (isTurkish) "Sunucuya güvenli bağlantı kurulamadı." else "Could not establish a secure connection."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFECACA),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("melissa_failure_reason")
                        )
                    }
                    conciseStatusLine.isNotBlank() -> {
                        Text(
                            text = conciseStatusLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFCBD5E1),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = if (isRetrying) onCancelRetry else onPrimaryAction,
                        enabled = enabled && !isDisconnecting,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = when {
                                isConnected -> Color(0xFF0E7490)
                                isRetrying -> AmberWarn
                                isFailed -> CrimsonAlert
                                else -> accentColor
                            },
                            contentColor = Color(0xFF04101D),
                            disabledContainerColor = accentColor.copy(alpha = 0.25f),
                            disabledContentColor = Color.White.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier
                            .height(52.dp)
                            .semantics { role = Role.Button }
                            .testTag("main_connect_button")
                    ) {
                        if (isConnecting || isDisconnecting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.2.dp,
                                color = if (isDisconnecting) Color.White else Color(0xFF04101D)
                            )
                        } else if (isRetrying) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                        } else {
                            Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = primaryButtonText,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (!isFailed) {
                        OutlinedButton(
                            onClick = onChangeServer,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.26f)),
                            modifier = Modifier
                                .height(52.dp)
                                .testTag("dashboard_change_server_button")
                        ) {
                            Icon(
                                Icons.Rounded.SwapHoriz,
                                contentDescription = if (isTurkish) "Sunucu Değiştir" else "Change Server",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isTurkish) "Sunucu" else "Server",
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (isFailed) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onOpenDiagnostics,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("melissa_view_diagnostics_button")
                        ) {
                            Icon(
                                Icons.Rounded.Troubleshoot,
                                contentDescription = null,
                                tint = CyanElectric,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isTurkish) "Tanılamayı Gör" else "View Diagnostics",
                                color = CyanElectric,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        TextButton(
                            onClick = onChangeServer,
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text(
                                text = if (isTurkish) "Sunucu Değiştir" else "Change Server",
                                color = Color(0xFFE2E8F0)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Zero-new-dependency muted looping raw MP4 renderer using TextureView + MediaPlayer.
 * Automatically stops & releases the decoder when detached or on error so the static
 * poster underneath stays visible with zero crash or memory leak risk.
 */
@Composable
private fun MutedLoopingConnectionVideo(
    rawResId: Int,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var failed by remember(rawResId) { mutableStateOf(false) }

    if (failed) return

    var activePlayer by remember(rawResId) { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(rawResId) {
        onDispose {
            runCatching {
                activePlayer?.let { player ->
                    if (player.isPlaying) player.stop()
                    player.reset()
                    player.release()
                }
            }
            activePlayer = null
        }
    }

    val videoUri = remember(context, rawResId) {
        Uri.parse("android.resource://${context.packageName}/$rawResId")
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .aspectRatio(16f / 9f, matchHeightConstraintsFirst = false),
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = false
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        private var surfaceRef: AndroidSurface? = null

                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                            runCatching {
                                val surface = AndroidSurface(st)
                                surfaceRef = surface
                                val mp = MediaPlayer().apply {
                                    setSurface(surface)
                                    setDataSource(ctx, videoUri)
                                    isLooping = true
                                    setVolume(0f, 0f)
                                    setOnPreparedListener { ready ->
                                        runCatching {
                                            ready.setVolume(0f, 0f)
                                            ready.start()
                                        }
                                    }
                                    setOnErrorListener { _, _, _ ->
                                        failed = true
                                        true
                                    }
                                    prepareAsync()
                                }
                                activePlayer = mp
                            }.onFailure {
                                failed = true
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            runCatching {
                                activePlayer?.let { player ->
                                    if (player.isPlaying) player.stop()
                                    player.reset()
                                    player.release()
                                }
                            }
                            activePlayer = null
                            runCatching { surfaceRef?.release() }
                            surfaceRef = null
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                    }
                }
            }
        )
    }
}
