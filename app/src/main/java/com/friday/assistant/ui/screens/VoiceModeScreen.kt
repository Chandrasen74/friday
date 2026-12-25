package com.friday.assistant.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.friday.assistant.data.ChatRole
import com.friday.assistant.ui.ChatUiState
import com.friday.assistant.ui.theme.StarkCyanPrimary
import com.friday.assistant.ui.theme.TelemetryAmber
import com.friday.assistant.ui.theme.TextPrimary
import com.friday.assistant.ui.theme.TextSecondary
import com.friday.assistant.voice.VoiceModePolicy
import com.friday.assistant.voice.VoiceModeState

/**
 * Focused voice screen: a pulsing orb shows idle, listening, thinking, and
 * speaking states, with a tap-to-speak action, stop speaking, the latest
 * assistant reply preview, and a way back to chat.
 */
@Composable
internal fun VoiceModeScreen(
    state: ChatUiState,
    listening: Boolean,
    onStartListening: () -> Unit,
    onStopSpeaking: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val voiceState = VoiceModePolicy.derive(
        listening = listening,
        generating = state.isGenerating,
        speaking = state.speakingMessageId != null
    )
    val transition = rememberInfiniteTransition(label = "voiceOrb")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(850), repeatMode = RepeatMode.Reverse),
        label = "voicePulse"
    )
    val scale = when (voiceState) {
        VoiceModeState.IDLE -> 1f
        VoiceModeState.LISTENING -> 1f + 0.14f * pulse
        VoiceModeState.THINKING -> 0.94f + 0.06f * pulse
        VoiceModeState.SPEAKING -> 1f + 0.18f * pulse
    }
    val orbColor = when (voiceState) {
        VoiceModeState.IDLE -> TextSecondary
        VoiceModeState.LISTENING -> StarkCyanPrimary
        VoiceModeState.THINKING -> TelemetryAmber
        VoiceModeState.SPEAKING -> StarkCyanPrimary
    }
    val lastReply = state.activeSession?.messages
        ?.lastOrNull { it.role == ChatRole.ASSISTANT && it.content.isNotBlank() && !it.isStreaming }
        ?.content
        ?.trim()
        ?.take(240)
        .orEmpty()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("VOICE MODE", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
        Spacer(Modifier.height(28.dp))
        Box(
            modifier = Modifier
                .size((180f * scale).dp)
                .background(orbColor.copy(alpha = 0.18f), CircleShape)
                .border(2.dp, orbColor.copy(alpha = 0.65f), CircleShape)
                .clickable(enabled = !listening) { onStartListening() },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size((104f * scale).dp)
                    .background(orbColor.copy(alpha = 0.35f), CircleShape)
                    .border(1.dp, orbColor, CircleShape)
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(
            VoiceModePolicy.label(voiceState),
            style = MaterialTheme.typography.headlineSmall,
            color = TextPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            VoiceModePolicy.hint(voiceState),
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            textAlign = TextAlign.Center
        )
        if (lastReply.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Text(
                text = lastReply,
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(orbColor.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            )
        }
        Spacer(Modifier.height(28.dp))
        ActionButton(
            text = if (listening) "Listening..." else "Tap to speak",
            primary = true,
            enabled = !listening,
            onClick = onStartListening
        )
        if (voiceState == VoiceModeState.SPEAKING) {
            Spacer(Modifier.height(10.dp))
            ActionButton(text = "Stop speaking", primary = false, enabled = true, onClick = onStopSpeaking)
        }
        Spacer(Modifier.height(10.dp))
        ActionButton(text = "Back to chat", primary = false, enabled = true, onClick = onClose)
    }
}