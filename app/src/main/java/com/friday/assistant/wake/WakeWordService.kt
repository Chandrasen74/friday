package com.friday.assistant.wake

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.app.NotificationCompat
import com.friday.assistant.MainActivity
import com.friday.assistant.R

class WakeWordService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var consecutiveErrors = 0

    private val restartRunnable = Runnable {
        if (listening) startRecognition()
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(partialResults: Bundle?) {
            checkTranscripts(partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))
        }

        override fun onResults(results: Bundle?) {
            consecutiveErrors = 0
            checkTranscripts(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))
            scheduleRestart(RESTART_DELAY_MS)
        }

        override fun onError(error: Int) {
            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    Log.w("FRIDAY", "WAKE: microphone permission missing, stopping")
                    listening = false
                    stopSelf()
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                    consecutiveErrors++
                    val delay = WakeWordPolicy.retryDelayMs(consecutiveErrors)
                    Log.i("FRIDAY", "WAKE: retry in ${delay}ms after BUSY")
                    scheduleRestart(delay)
                }
                else -> {
                    consecutiveErrors++
                    val delay = WakeWordPolicy.retryDelayMs(consecutiveErrors)
                    Log.i("FRIDAY", "WAKE: retry in ${delay}ms after error $error")
                    scheduleRestart(delay)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).also {
            it.setRecognitionListener(recognitionListener)
        }
        Log.i("FRIDAY", "WAKE: service created")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (listening) return START_NOT_STICKY
        startForeground(NOTIFICATION_ID, buildNotification())
        listening = true
        startRecognition()
        Log.i("FRIDAY", "WAKE: listening started")
        return START_NOT_STICKY
    }

    private fun startRecognition() {
        if (!listening) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        runCatching { recognizer?.startListening(intent) }
            .onFailure { failure ->
                Log.w("FRIDAY", "WAKE: start failed (${failure.javaClass.simpleName})")
                scheduleRestart(RESTART_DELAY_MS)
            }
    }

    private fun scheduleRestart(delayMs: Long) {
        if (!listening) return
        handler.removeCallbacks(restartRunnable)
        handler.postDelayed(restartRunnable, delayMs)
    }

    private fun checkTranscripts(transcripts: List<String>?) {
        if (transcripts.isNullOrEmpty()) return
        if (transcripts.none { WakePhraseMatcher.matches(it) }) return
        onWakeWordDetected()
    }

    private fun onWakeWordDetected() {
        Log.i("FRIDAY", "WAKE: phrase detected")
        listening = false
        handler.removeCallbacks(restartRunnable)
        runCatching {
            val launch = packageManager.getLaunchIntentForPackage(packageName)?.apply {
                putExtra(EXTRA_WAKE_WORD, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            } ?: Intent(this, MainActivity::class.java).apply {
                putExtra(EXTRA_WAKE_WORD, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            startActivity(launch)
        }.onFailure { failure ->
            Log.w("FRIDAY", "WAKE: could not launch app (${failure.javaClass.simpleName})")
        }
        listening = true
        scheduleRestart(WAKE_RESTART_DELAY_MS)
    }

    override fun onDestroy() {
        listening = false
        handler.removeCallbacks(restartRunnable)
        runCatching { recognizer?.destroy() }
        recognizer = null
        Log.i("FRIDAY", "WAKE: service destroyed")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(NOTIFICATION_CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            "Wake word listener",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Ongoing notification while FRIDAY listens for the wake word."
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, WakeWordService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("FRIDAY is listening for \"Hey FRIDAY\"")
            .setContentText("Tap to open. Listening uses the microphone.")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp)
            .addAction(0, "Stop", stop)
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.friday.assistant.wake.action.STOP"
        const val EXTRA_WAKE_WORD = "com.friday.assistant.extra.WAKE_WORD"
        const val NOTIFICATION_CHANNEL_ID = "friday_wake"
        const val NOTIFICATION_ID = 2101
        private const val RESTART_DELAY_MS = 900L
        private const val WAKE_RESTART_DELAY_MS = 1500L
    }
}
