package com.friday.assistant

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.friday.assistant.ui.ChatViewModel
import com.friday.assistant.ui.FridayApp
import com.friday.assistant.ui.theme.FRIDAYTheme
import com.friday.assistant.wake.WakeWordService

class MainActivity : ComponentActivity() {
    private val chatViewModel: ChatViewModel by viewModels()
    private var wakeWordRequest by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setOnExitAnimationListener { provider -> provider.remove() }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        wakeWordRequest = intent?.getBooleanExtra(WakeWordService.EXTRA_WAKE_WORD, false) == true
        intent?.removeExtra(WakeWordService.EXTRA_WAKE_WORD)
        setContent {
            FRIDAYTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    FridayApp(
                        viewModel = chatViewModel,
                        wakeWordRequest = wakeWordRequest,
                        onWakeWordRequestHandled = { wakeWordRequest = false }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(WakeWordService.EXTRA_WAKE_WORD, false)) {
            wakeWordRequest = true
        }
        intent.removeExtra(WakeWordService.EXTRA_WAKE_WORD)
    }
}
