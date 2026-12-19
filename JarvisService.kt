package com.jarvis.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/** Keeps Jarvis alive in the background so "Jarvis, ..." works with the app closed. */
class JarvisService : Service() {
    companion object {
        const val A_TALK = "talk"
        const val A_WAKE_ON = "wake_on"
        const val A_WAKE_OFF = "wake_off"
        const val A_TEXT = "text"
        const val A_STOP = "stop"
        @Volatile var running = false
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var engine: VoiceEngine
    private lateinit var brain: Brain

    override fun onCreate() {
        super.onCreate()
        running = true
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("jarvis", "Jarvis", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "jarvis")
            .setContentTitle("Jarvis is online")
            .setContentText("Say \"Jarvis\" or tap to open")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(open).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(1, n)
        engine = VoiceEngine(this) { handle(it) }
        brain = Brain(this, PhoneActions(this))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            A_TALK -> engine.listenNow()
            A_WAKE_ON -> engine.enableWake(true)
            A_WAKE_OFF -> engine.enableWake(false)
            A_TEXT -> handle(intent.getStringExtra("t") ?: "")
            A_STOP -> { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
        }
        return START_STICKY
    }

    private fun handle(text: String) {
        if (text.isBlank()) return
        JarvisBus.log("You", text)
        engine.thinking()
        Thread {
            val reply = try { brain.ask(text) } catch (e: Exception) {
                "I'm afraid something went wrong, " + Prefs.call(this) + ": " + (e.message ?: "unknown error")
            }
            main.post {
                JarvisBus.log("Jarvis", reply)
                engine.speak(reply)
            }
        }.start()
    }

    override fun onDestroy() {
        running = false
        engine.shutdown()
        JarvisBus.state("idle")
        super.onDestroy()
    }

    override fun onBind(i: Intent?): IBinder? = null
}
