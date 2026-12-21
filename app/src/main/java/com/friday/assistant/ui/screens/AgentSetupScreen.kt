package com.friday.assistant.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import android.widget.Toast
import com.friday.assistant.agent.AgentBridge
import com.friday.assistant.agent.AgentSettingsStore
import com.friday.assistant.ui.components.ObsidianSurface
import com.friday.assistant.ui.theme.FridayDisplayFont
import com.friday.assistant.ui.theme.ObsidianSurfaceGlass
import com.friday.assistant.ui.theme.ObsidianVoid
import com.friday.assistant.ui.theme.SpecularHighlightStrong
import com.friday.assistant.ui.theme.StarkCyanPrimary
import com.friday.assistant.ui.theme.TextPrimary
import com.friday.assistant.ui.theme.TextSecondary
import com.friday.assistant.ui.theme.TextTertiary

/**
 * Agent setup sub-page: explains that F.R.I.D.A.Y. needs the Accessibility
 * permission to control apps on screen, shows whether the accessibility
 * service is currently connected, and offers a shortcut into the system
 * Accessibility settings. Status re-checks on every resume so returning
 * from the settings screen refreshes it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AgentSetupScreen(
    onBack: () -> Unit,
    modelReady: Boolean = false
) {
    val context = LocalContext.current
    val agentStore = remember { AgentSettingsStore(context) }
    var agentEnabled by remember { mutableStateOf(agentStore.isEnabled()) }
    var confirmSensitive by remember { mutableStateOf(agentStore.confirmSensitiveActions()) }
    var showDisableConfirmDialog by remember { mutableStateOf(false) }
    var serviceConnected by remember { mutableStateOf(false) }

    // Initial load of service connection state.
    LaunchedEffect(Unit) {
        serviceConnected = AgentBridge.isServiceConnected()
    }

    // Re-check the service binding whenever the screen resumes, since the
    // user may have toggled the permission in system settings.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                serviceConnected = AgentBridge.isServiceConnected()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        containerColor = ObsidianVoid,
        topBar = {
            Column(
                modifier = Modifier
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .background(ObsidianSurfaceGlass)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "AGENT SETUP",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = FridayDisplayFont,
                            letterSpacing = 1.5.sp
                        ),
                        color = TextPrimary
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(SpecularHighlightStrong)
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SettingsSectionHeader("AGENT CONTROL")
            ObsidianSurface(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "Before using /agent",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "The agent reads the current screen and can tap or type in other apps. " +
                            "Check the three requirements: a working model/provider (local or remote), " +
                            "the Accessibility service below, and the agent switch on. " +
                            "You can leave the agent off and still use chat.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                "Enable agent",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary
                            )
                            Text(
                                if (serviceConnected) "Ready to control apps when requested"
                                else "Requires the Accessibility service below",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextTertiary
                            )
                        }
                        Switch(
                            checked = agentEnabled,
                            onCheckedChange = { checked ->
                                agentEnabled = checked
                                agentStore.setEnabled(checked)
                            },
                            colors = androidx.compose.material3.SwitchDefaults.colors(
                                checkedThumbColor = StarkCyanPrimary,
                                checkedTrackColor = StarkCyanPrimary.copy(alpha = 0.32f),
                                uncheckedThumbColor = TextTertiary,
                                uncheckedTrackColor = TextTertiary.copy(alpha = 0.16f)
                            )
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Sensitive actions are confirmed before the agent continues. " +
                            "This covers /agent actions only; /browser tasks are not covered. " +
                            "Turning confirmation off lets sensitive actions run without that pause.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Confirm sensitive actions",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary
                            )
                            Text(
                                "Ask before actions such as payment, submission, deletion, or sensitive typing",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextTertiary
                            )
                        }
                        Switch(
                            checked = confirmSensitive,
                            onCheckedChange = { checked ->
                                // Turning confirmation off is the risky direction:
                                // ask once more (with the scope spelled out) before
                                // disabling. Turning it back on is immediate.
                                if (checked) {
                                    confirmSensitive = true
                                    agentStore.setConfirmSensitiveActions(true)
                                } else {
                                    showDisableConfirmDialog = true
                                }
                            },
                            colors = androidx.compose.material3.SwitchDefaults.colors(
                                checkedThumbColor = StarkCyanPrimary,
                                checkedTrackColor = StarkCyanPrimary.copy(alpha = 0.32f),
                                uncheckedThumbColor = TextTertiary,
                                uncheckedTrackColor = TextTertiary.copy(alpha = 0.16f)
                            )
                        )
                    }
                }
            }

            SettingsSectionHeader("STATUS")
            ObsidianSurface(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(
                                    if (serviceConnected) StarkCyanPrimary else TextTertiary
                                )
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            if (serviceConnected) "Accessibility service connected"
                            else "Accessibility service not connected",
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (serviceConnected) TextPrimary else TextTertiary
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(
                                    if (modelReady) StarkCyanPrimary else TextTertiary
                                )
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            if (modelReady) "Model / provider ready"
                            else "Model / provider not ready",
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (modelReady) TextPrimary else TextTertiary
                        )
                    }
                    if (!modelReady) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Load a local model or enter a working remote provider and API key in " +
                                "Settings before starting an /agent task. Chat without /agent also needs a model.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextTertiary
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    ActionButton(
                        text = "Open Accessibility settings",
                        primary = true,
                        enabled = true
                    ) {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }.onFailure { _ ->
                            Toast.makeText(context, "Could not open Accessibility settings", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }

            Text(
                "Keep confirmation on unless you are comfortable with the agent acting without approval. " +
                    "Android may turn off Accessibility access after system or app changes; check the status above before a task.",
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary
            )
            Spacer(Modifier.height(8.dp))
        }
    }

    if (showDisableConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDisableConfirmDialog = false },
            title = { Text("Turn off action confirmation?") },
            text = {
                Text(
                    "Sensitive actions such as payments, deletion and sensitive typing " +
                        "will run without asking first. This covers /agent actions only; " +
                        "/browser tasks are not covered either way. You can turn it back on any time."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDisableConfirmDialog = false
                    confirmSensitive = false
                    agentStore.setConfirmSensitiveActions(false)
                }) { Text("Turn off") }
            },
            dismissButton = {
                TextButton(onClick = { showDisableConfirmDialog = false }) {
                    Text("Keep confirmation on")
                }
            }
        )
    }
}
