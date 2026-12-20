package com.example.ui.components

import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import com.example.R
import com.example.util.AppVersionInfo
import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * V17 pure-black startup splash presentation.
 * - Zero loading bar, zero percentage indicator, zero network dependency.
 * - Displays an offline quote attributed to "Malbora Kazım" from local res/values/malbora_quotes.xml.
 * - Respects reduced-motion preferences and transitions quickly (~1.5s) without ever trapping startup.
 */
@Composable
fun GoatXrBootSplash(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val quotes = remember(context) {
        runCatching { context.resources.getStringArray(R.array.malbora_kazim_quotes).toList() }
            .getOrDefault(emptyList())
            .ifEmpty { listOf("Keçi yolunu kaybetmez, sadece farklı bir sunucu dener.") }
    }
    val attribution = remember(context) {
        runCatching { context.getString(R.string.malbora_kazim_attribution) }
            .getOrDefault("— Malbora Kazım")
    }
    val selectedQuote = remember(quotes) {
        quotes[Random.nextInt(quotes.size)]
    }
    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }

    var visible by remember { mutableStateOf(reduceMotion) }
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = if (reduceMotion) 0 else 420),
        label = "goat_splash_fade"
    )

    LaunchedEffect(Unit) {
        visible = true
        delay(if (reduceMotion) 750L else 1450L)
        visible = false
        delay(if (reduceMotion) 0L else 280L)
        onFinished()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onFinished
            )
            .testTag("goatxr_boot_splash")
            .semantics { contentDescription = "GoatXr startup screen" }
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_goat_splash_1797808896908),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(alpha)
        )

        // Pure black edge vignette to keep typography effortlessly legible
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.85f),
                        0.28f to Color.Transparent,
                        0.68f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.96f)
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 28.dp, vertical = 32.dp)
                .alpha(alpha),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = AppVersionInfo.headerBrandLabel(),
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Light,
                        letterSpacing = 3.sp
                    ),
                    color = Color.White
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "“$selectedQuote”",
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontStyle = FontStyle.Italic,
                        lineHeight = 24.sp
                    ),
                    color = Color.White.copy(alpha = 0.90f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("malbora_kazim_quote_text")
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = attribution,
                    style = MaterialTheme.typography.labelMedium.copy(
                        letterSpacing = 1.sp
                    ),
                    color = Color(0xFF8FB8C9)
                )
            }
        }
    }
}
