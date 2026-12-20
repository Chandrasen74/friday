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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
internal fun AgentSetupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val agentStore = remember { AgentSettingsStore(context) }
    var agentEnabled by remember { mutableStateOf(agentStore.isEnabled()) }
    var confirmSensitive by remember { mutableStateOf(agentStore.confirmSensitiveActions()) }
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
                                "Allow F.R.I.D.A.Y. to control apps on screen",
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
                        "F.R.I.D.A.Y. can control apps on your screen when you ask it to. This requires the Accessibility permission.",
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
                                "Ask before the agent pays, submits, deletes, or types into sensitive fields",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextTertiary
                            )
                        }
                        Switch(
                            checked = confirmSensitive,
                            onCheckedChange = { checked ->
                                confirmSensitive = checked
                                agentStore.setConfirmSensitiveActions(checked)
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
                "Only start agent tasks you trust. You can turn this off any time in Accessibility settings.",
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}