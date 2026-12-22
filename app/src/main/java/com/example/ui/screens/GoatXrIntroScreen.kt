package com.example.ui.screens

import android.media.MediaPlayer
import android.net.Uri
import android.provider.Settings
import android.widget.VideoView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.NavyAbyss
import com.example.ui.theme.TurquoiseVivid

/**
 * Three-stage GoatXR cinematic onboarding experience (V22.2).
 *
 * Stage 1 — Goat Arrival
 * Stage 2 — Goat Workshop
 * Stage 3 — Baphomet Animation (plays bundled 9:16 `R.raw.baphomet_intro` muted by default with
 *           optional audio toggle, lifecycle pause/resume, replay, and completion-gated reveal).
 *
 * Never requests VPN permission during onboarding.
 */
@Composable
fun GoatXrIntroScreen(
    onComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }

    var stage by rememberSaveable { mutableIntStateOf(0) }
    var stage3Ready by rememberSaveable { mutableStateOf(reduceMotion) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("goatxr_intro_screen")
    ) {
        AnimatedContent(
            targetState = stage,
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    fadeIn(tween(420)) togetherWith fadeOut(tween(280))
                }
            },
            label = "goatxr_intro_stage"
        ) { activeStage ->
            when (activeStage) {
                0 -> IntroIllustratedStage(
                    imageRes = R.drawable.img_goat_arrival_1797932743097,
                    stageTitle = "GOAT ARRIVAL",
                    headline = "“Sunucular sponsorluk isteyebilir... Ama gökyüzündeki uzak rotalar bedavaydı.”",
                    subtitle = "Karanlıkta bile kendi rotanı çiz.",
                    testTag = "intro_stage_1"
                )
                1 -> IntroIllustratedStage(
                    imageRes = R.drawable.img_goat_workshop_1797932743607,
                    stageTitle = "GOAT WORKSHOP",
                    headline = "“Açık kaynak bazen bir tamir tezgâhıdır. Herkes gelir, kendi oyun alanını kurar.”",
                    subtitle = "Bağlantılar, özgürlük ve biraz da keçi inadı.",
                    testTag = "intro_stage_2"
                )
                else -> IntroBaphometVideoStage(
                    onVideoFinished = { stage3Ready = true }
                )
            }
        }

        // Top stage indicator dots (safe under status bar/cutout)
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(3) { idx ->
                val active = idx == stage
                Box(
                    modifier = Modifier
                        .size(width = if (active) 24.dp else 8.dp, height = 8.dp)
                        .clip(CircleShape)
                        .background(if (active) CyanElectric else Color.White.copy(alpha = 0.28f))
                )
            }
        }

        // Pinned responsive footer inside safe navigation bar insets
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (stage < 2) {
                Button(
                    onClick = { stage += 1 },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanElectric,
                        contentColor = NavyAbyss
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 420.dp)
                        .height(50.dp)
                        .testTag("intro_continue_button")
                ) {
                    Text("Devam Et", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            } else {
                AnimatedVisibility(
                    visible = stage3Ready,
                    enter = fadeIn(tween(if (reduceMotion) 0 else 500))
                ) {
                    Button(
                        onClick = onComplete,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TurquoiseVivid,
                            contentColor = NavyAbyss
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 420.dp)
                            .height(52.dp)
                            .testTag("intro_start_button")
                    ) {
                        Text(
                            "GOATXR'E BAŞLA",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            letterSpacing = 1.sp
                        )
                    }
                }
                if (!stage3Ready) {
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        onClick = { stage3Ready = true },
                        modifier = Modifier
                            .testTag("intro_accessible_skip_button")
                            .semantics { contentDescription = "Erişilebilir devam seçeneği" }
                    ) {
                        Text(
                            text = "Geç",
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IntroIllustratedStage(
    imageRes: Int,
    stageTitle: String,
    headline: String,
    subtitle: String,
    testTag: String
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag(testTag)
    ) {
        Image(
            painter = painterResource(id = imageRes),
            contentDescription = stageTitle,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.65f),
                        0.32f to Color.Transparent,
                        0.60f to Color(0xFF040914).copy(alpha = 0.62f),
                        1.0f to Color(0xFF030710).copy(alpha = 0.96f)
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 98.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stageTitle,
                style = MaterialTheme.typography.labelMedium.copy(
                    letterSpacing = 3.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = CyanElectric
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = headline,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontStyle = FontStyle.Italic,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFB3C7D6),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun IntroBaphometVideoStage(
    onVideoFinished: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val videoUri = remember(context.packageName) {
        Uri.parse("android.resource://${context.packageName}/${R.raw.baphomet_intro}")
    }

    var isMuted by rememberSaveable { mutableStateOf(true) }
    var isCompleted by rememberSaveable { mutableStateOf(false) }
    var mediaPlayerRef by remember { mutableStateOf<MediaPlayer?>(null) }
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }

    DisposableEffect(lifecycleOwner, videoViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            val vv = videoViewRef ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_PAUSE -> runCatching {
                    if (vv.isPlaying) vv.pause()
                }
                Lifecycle.Event.ON_RESUME -> runCatching {
                    if (!isCompleted && !vv.isPlaying) vv.start()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { videoViewRef?.stopPlayback() }
            mediaPlayerRef = null
            videoViewRef = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("intro_stage_3"),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    videoViewRef = this
                    setVideoURI(videoUri)
                    setOnPreparedListener { mp: MediaPlayer ->
                        mediaPlayerRef = mp
                        mp.isLooping = false
                        val vol = if (isMuted) 0f else 1f
                        mp.setVolume(vol, vol)
                        start()
                    }
                    setOnCompletionListener {
                        isCompleted = true
                        onVideoFinished()
                    }
                    setOnErrorListener { _, _, _ ->
                        isCompleted = true
                        onVideoFinished()
                        true
                    }
                }
            },
            modifier = Modifier
                .aspectRatio(9f / 16f)
                .fillMaxWidth()
        )

        // Contrast scrim so text remains razor-sharp over bright frames (00:05–00:07)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.55f),
                        0.22f to Color.Transparent,
                        0.66f to Color.Black.copy(alpha = 0.25f),
                        1.0f to Color.Black.copy(alpha = 0.90f)
                    )
                )
        )

        // Top-right media controls (Mute/Unmute + Replay after completion)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 8.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isCompleted) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f)
                ) {
                    IconButton(
                        onClick = {
                            isCompleted = false
                            runCatching {
                                videoViewRef?.seekTo(0)
                                videoViewRef?.start()
                            }
                        },
                        modifier = Modifier.testTag("intro_video_replay_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Replay,
                            contentDescription = "Videoyu yeniden oynat",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.55f)
            ) {
                IconButton(
                    onClick = {
                        val nextMuted = !isMuted
                        isMuted = nextMuted
                        val vol = if (nextMuted) 0f else 1f
                        runCatching { mediaPlayerRef?.setVolume(vol, vol) }
                    },
                    modifier = Modifier.testTag("intro_video_mute_button")
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = if (isMuted) "Sesi aç" else "Sesi kapat",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 104.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "“Ritüel tamamlandı. Keçi bağlantıyı onayladı. Şimdi kendi yolunu seç.”",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontStyle = FontStyle.Italic,
                    lineHeight = 24.sp
                ),
                color = Color.White,
                textAlign = TextAlign.Center
            )
        }
    }
}
