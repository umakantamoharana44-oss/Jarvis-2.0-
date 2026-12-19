package com.jarvis.assistant

import android.os.Handler
import android.os.Looper

/** Tiny event bus so the service can talk to the screen. */
object JarvisBus {
    private val main = Handler(Looper.getMainLooper())
    val history = ArrayList<Pair<String, String>>()
    var onLog: ((String, String) -> Unit)? = null
    var onState: ((String) -> Unit)? = null
    var lastState = "idle"

    fun log(who: String, text: String) {
        history.add(who to text)
        main.post { onLog?.invoke(who, text) }
    }

    fun state(s: String) {
        lastState = s
        main.post { onState?.invoke(s) }
    }
}
