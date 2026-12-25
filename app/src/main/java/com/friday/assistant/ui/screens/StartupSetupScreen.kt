package com.friday.assistant.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.friday.assistant.ui.ChatViewModel

@Composable
internal fun StartupSetupScreen(viewModel: ChatViewModel, onDone: () -> Unit) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var micGranted by remember { mutableStateOf(hasPermission(context, Manifest.permission.RECORD_AUDIO)) }
    var notificationsGranted by remember { mutableStateOf(notificationsAllowed(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                micGranted = hasPermission(context, Manifest.permission.RECORD_AUDIO)
                notificationsGranted = notificationsAllowed(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micGranted = granted
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsGranted = granted
    }
    val canEnableWakeWord = micGranted && notificationsGranted
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Set up FRIDAY", style = MaterialTheme.typography.headlineMedium)
        Text(
            "A few device permissions make voice and hands-free use work. You can change these later in Android Settings.",
            style = MaterialTheme.typography.bodyMedium
        )
        SetupRow(
            title = "Microphone",
            body = "Needed for the \"Hey FRIDAY\" wake word and hands-free listening. Microphone use always shows the system indicator.",
            status = if (micGranted) "Allowed" else "Not allowed",
            actionLabel = if (micGranted) null else "Allow microphone",
            onAction = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
        )
        SetupRow(
            title = "Notifications",
            body = "Needed to show the ongoing wake word notification while FRIDAY listens.",
            status = if (notificationsGranted) "Allowed" else "Not allowed",
            actionLabel = if (notificationsGranted) null else "Allow notifications",
            onAction = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    openNotificationSettings(context)
                }
            }
        )
        SetupRow(
            title = "Battery",
            body = "Continuous listening can be stopped by battery optimization. Set FRIDAY to Unrestricted in battery settings for reliable hands-free use.",
            status = null,
            actionLabel = "Open battery settings",
            onAction = { openBatterySettings(context) }
        )
        SetupRow(
            title = "Hey FRIDAY wake word",
            body = when {
                !canEnableWakeWord -> "Allow microphone and notifications first."
                state.wakeWordEnabled -> "On. Say \"Hey FRIDAY\" to open the app and start voice input. Continuous listening uses more battery."
                else -> "Off. Turn on to listen for \"Hey FRIDAY\" while the app is in the background."
            },
            status = null,
            actionLabel = null,
            trailing = {
                Switch(
                    checked = state.wakeWordEnabled,
                    onCheckedChange = { enabled ->
                        if (!enabled || canEnableWakeWord) {
                            viewModel.setWakeWordEnabled(enabled)
                        } else {
                            Toast.makeText(context, "Allow microphone and notifications first.", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            }
        )
        Spacer(Modifier.height(6.dp))
        ActionButton(text = "Continue", primary = true, enabled = true, onClick = onDone)
    }
}

@Composable
private fun SetupRow(
    title: String,
    body: String,
    status: String?,
    actionLabel: String?,
    onAction: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (status != null) {
                    Text(
                        status,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(body, style = MaterialTheme.typography.bodySmall)
            }
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                trailing()
            }
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(8.dp))
            ActionButton(text = actionLabel, primary = false, enabled = true, onClick = onAction)
        }
    }
}

private fun hasPermission(context: Context, permission: String): Boolean =
    context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

private fun notificationsAllowed(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)
    } else {
        true
    }

private fun openBatterySettings(context: Context) {
    val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
        .onFailure { Toast.makeText(context, "Could not open battery settings", Toast.LENGTH_SHORT).show() }
}

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
        .onFailure { Toast.makeText(context, "Could not open notification settings", Toast.LENGTH_SHORT).show() }
}
