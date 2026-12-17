package com.friday.assistant.agent

import android.app.Service
import android.content.Intent
import android.os.IBinder

/**
 * Stub foreground service that will host the Mika-inspired agent control loop
 * (Stage 1: manifest/service scaffolding only).
 *
 * Declared in the manifest with foregroundServiceType="specialUse". No
 * foreground notification or task logic is implemented yet; the class exists
 * so the manifest entry compiles.
 */
class AgentControlService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // TODO: start foreground service with a notification, then run the
        // agent task loop. For now just don't let the system restart us.
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.friday.assistant.agent.action.START"
        const val ACTION_STOP = "com.friday.assistant.agent.action.STOP"
        const val NOTIFICATION_CHANNEL_ID = "friday_agent"
        const val NOTIFICATION_ID = 2001
    }
}