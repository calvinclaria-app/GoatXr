package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ConnectionState
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe

/**
 * V18 iOS-inspired authoritative VPN connection toggle.
 * - Left / Neutral Dark Grey = BAĞLI DEĞİL (never green on failure)
 * - Middle / Cyan spinner = Connecting stage (tapping cancels)
 * - Right / Green = BAĞLI (only after real verified connection)
 */
@Composable
fun IosConnectionSwitch(
    state: ConnectionState,
    enabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    stageLabelOverride: String? = null
) {
    val isConnected = state == ConnectionState.CONNECTED
    val isConnecting = state.isInProgress

    val trackWidth = 112.dp
    val trackHeight = 60.dp
    val thumbSize = 50.dp
    val trackPadding = 5.dp

    val trackColor by animateColorAsState(
        targetValue = when {
            isConnected -> Color(0xFF22C55E) // Verified ON green
            isConnecting -> CyanElectric.copy(alpha = 0.45f)
            else -> Color(0xFF2C313A) // Neutral dark grey OFF
        },
        label = "ios_switch_track"
    )
    val thumbOffset by animateDpAsState(
        targetValue = when {
            isConnected -> trackWidth - thumbSize - trackPadding * 2
            isConnecting -> (trackWidth - thumbSize - trackPadding * 2) / 2
            else -> 0.dp
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "ios_switch_thumb_offset"
    )

    val mainLabel = when {
        isConnected -> "BAĞLI"
        isConnecting -> stageLabelOverride?.takeIf { it.isNotBlank() } ?: resolveConnectingStageTr(state)
        else -> "BAĞLI DEĞİL"
    }
    val labelColor = when {
        isConnected -> EmeraldSafe
        isConnecting -> CyanElectric
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .width(trackWidth)
                .height(trackHeight)
                .clip(RoundedCornerShape(50))
                .background(trackColor)
                .border(
                    width = 1.dp,
                    color = if (isConnected) EmeraldSafe.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(50)
                )
                .clickable(
                    enabled = enabled,
                    role = Role.Switch,
                    onClick = onToggle
                )
                .padding(trackPadding)
                .testTag("ios_connection_switch")
                .semantics {
                    contentDescription = "GoatXr bağlantı anahtarı"
                    stateDescription = mainLabel
                },
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(thumbSize)
                    .shadow(elevation = 6.dp, shape = CircleShape)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                if (isConnecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.5.dp,
                        color = Color(0xFF0A1424)
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = mainLabel,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            ),
            color = labelColor,
            modifier = Modifier.testTag("ios_connection_switch_label")
        )
    }
}

private fun resolveConnectingStageTr(state: ConnectionState): String = when (state) {
    ConnectionState.SCANNING -> "Sunucu aranıyor..."
    ConnectionState.CONNECTING -> "Çekirdek hazırlanıyor..."
    ConnectionState.AUTHENTICATING -> "Protokol doğrulanıyor..."
    ConnectionState.HANDSHAKE_VERIFICATION -> "Bağlantı doğrulanıyor..."
    ConnectionState.RECONNECTING -> "Yeniden bağlanıyor..."
    ConnectionState.DISCONNECTING -> "Bağlantı kesiliyor..."
    else -> "Tünel başlatılıyor..."
}
