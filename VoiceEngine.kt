package com.jarvis.assistant

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Ears and voice: speech recognition, wake word ("Jarvis") and text to speech. */
class VoiceEngine(private val ctx: Context, private val onCommand: (String) -> Unit) :
    TextToSpeech.OnInitListener {

    private val main = Handler(Looper.getMainLooper())
    private val tts = TextToSpeech(ctx, this)
    private var ttsReady = false
    private var rec: SpeechRecognizer? = null
    var wake = false
        private set
    private var commandNext = false
    private var busy = false
    private var askedQuestion = false
    private val wakeRe = Regex("\\b(jarvis|jarvish|jarvas|service|jar vis)\\b|जार्विस|जारविस|जार्विश", RegexOption.IGNORE_CASE)

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { main.post { afterSpeak() } }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) { main.post { afterSpeak() } }
        })
    }

    /** Listen for one command right now (orb tap). */
    fun listenNow() {
        try { tts.stop() } catch (_: Exception) {}
        busy = false
        commandNext = true
        startRec()
    }

    fun enableWake(on: Boolean) {
        wake = on
        if (on) { if (!busy) startRec() } else if (!commandNext) { stopRec(); JarvisBus.state("idle") }
    }

    fun thinking() {
        busy = true
        stopRec()
        JarvisBus.state("thinking")
    }

    fun speak(text: String) {
        busy = true
        stopRec()
        askedQuestion = text.trimEnd().endsWith("?")
        if (!ttsReady) { afterSpeak(); return }
        val dev = text.any { it in '\u0900'..'\u097F' }
        val loc = when {
            dev -> Locale("hi", "IN")
            else -> Locale.UK
        }
        if (tts.isLanguageAvailable(loc) >= TextToSpeech.LANG_AVAILABLE) tts.language = loc
        tts.setPitch(0.88f)
        tts.setSpeechRate(1.0f)
        JarvisBus.state("speaking")
        val clean = text.replace(Regex("[*_`#>]"), "").replace(Regex("https?://\\S+"), "")
        tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "jarvis")
    }

    fun shutdown() {
        stopRec()
        try { tts.stop(); tts.shutdown() } catch (_: Exception) {}
    }

    private fun afterSpeak() {
        busy = false
        JarvisBus.state("idle")
        if (askedQuestion) {
            askedQuestion = false
            commandNext = true
            startRec()
        } else if (wake) startRec()
    }

    private fun stopRec() {
        rec?.let { try { it.cancel(); it.destroy() } catch (_: Exception) {} }
        rec = null
    }

    private fun startRec() {
        if (busy) return
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            JarvisBus.log("Jarvis", "Speech recognition isn't available on this phone, I'm afraid.")
            return
        }
        stopRec()
        val r = SpeechRecognizer.createSpeechRecognizer(ctx)
        rec = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(p: Bundle?) {}
            override fun onEvent(t: Int, p: Bundle?) {}
            override fun onResults(res: Bundle?) {
                val t = res?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                main.post { heard(t) }
            }
            override fun onError(code: Int) {
                main.post {
                    if (code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        JarvisBus.log("Jarvis", "I need microphone permission, sir.")
                        wake = false; commandNext = false; JarvisBus.state("idle"); return@post
                    }
                    if (commandNext) {
                        commandNext = false
                        JarvisBus.state("idle")
                    }
                    if (wake && !busy) {
                        val delay = if (code == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1200L else 350L
                        main.postDelayed({ if (wake && !busy && rec != null) startRec() }, delay)
                    }
                }
            }
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Prefs.lang(ctx))
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
        try {
            r.startListening(i)
            JarvisBus.state(if (commandNext) "listening" else "wake")
        } catch (e: Exception) {
            JarvisBus.log("Jarvis", "The microphone won't start: " + e.message)
        }
    }

    private fun heard(text: String?) {
        if (text.isNullOrBlank()) {
            if (commandNext) { commandNext = false; JarvisBus.state("idle") }
            if (wake && !busy) startRec()
            return
        }
        if (commandNext) {
            commandNext = false
            deliver(text)
            return
        }
        val m = wakeRe.find(text)
        if (m == null) { if (wake && !busy) startRec(); return }
        val rest = text.substring(m.range.last + 1).trim(' ', ',', '.', '!')
        if (rest.length > 1) deliver(rest) else speak("Yes, " + Prefs.call(ctx) + "?")
    }

    private fun deliver(t: String) {
        busy = true
        stopRec()
        onCommand(t)
    }
}
