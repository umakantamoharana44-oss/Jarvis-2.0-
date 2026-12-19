package com.jarvis.assistant

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var orb: View
    private lateinit var status: TextView
    private lateinit var logBox: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var wakeBtn: Button
    private var wakeOn = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = Color.parseColor("#060c16")
        window.navigationBarColor = Color.parseColor("#060c16")

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#060c16"))
            setPadding(dp(14), dp(40), dp(14), dp(10))
        }

        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(TextView(this).apply {
            text = "J.A.R.V.I.S."; setTextColor(Color.parseColor("#19c3ee")); textSize = 18f
            typeface = Typeface.DEFAULT_BOLD; letterSpacing = 0.25f
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        wakeBtn = smallBtn("Hands-free: off") { toggleWake() }
        top.addView(wakeBtn)
        top.addView(smallBtn("Setup") { setup() })
        top.addView(smallBtn("⚙") { settingsDialog() })
        root.addView(top)

        orb = View(this)
        root.addView(orb, LinearLayout.LayoutParams(dp(120), dp(120)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(18) })
        orb.setOnClickListener { talk() }

        status = TextView(this).apply { gravity = Gravity.CENTER; setTextColor(Color.parseColor("#6f8da3")); textSize = 12f; letterSpacing = 0.15f }
        root.addView(status, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10); bottomMargin = dp(6) })

        logBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll = ScrollView(this).apply { addView(logBox) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val row = LinearLayout(this)
        val input = EditText(this).apply {
            hint = "Type a command…"; setHintTextColor(Color.GRAY); setTextColor(Color.WHITE)
            imeOptions = EditorInfo.IME_ACTION_SEND; inputType = InputType.TYPE_CLASS_TEXT; maxLines = 1
        }
        row.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(smallBtn("Send") {
            val t = input.text.toString().trim()
            if (t.isNotEmpty() && ensureMic()) { input.setText(""); send(JarvisService.A_TEXT, t) }
        })
        root.addView(row)
        setContentView(root)

        JarvisBus.history.forEach { addMsg(it.first, it.second) }
        if (JarvisBus.history.isEmpty()) addMsg("Jarvis", "At your service, ${Prefs.call(this)}. Tap Setup once to grant my permissions, add your API key under the gear, then tap the orb and speak.")
        JarvisBus.onLog = { who, text -> addMsg(who, text) }
        JarvisBus.onState = { setState(it) }
        setState(JarvisBus.lastState)
    }

    override fun onDestroy() {
        JarvisBus.onLog = null; JarvisBus.onState = null
        super.onDestroy()
    }

    private fun smallBtn(t: String, f: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 12f; setTextColor(Color.parseColor("#d8f3ff"))
        background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setStroke(dp(1), Color.parseColor("#16304a")); setColor(Color.TRANSPARENT) }
        minHeight = 0; minimumHeight = dp(36); setPadding(dp(10), 0, dp(10), 0)
        setOnClickListener { f() }
        layoutParams = LinearLayout.LayoutParams(-2, dp(36)).apply { leftMargin = dp(6) }
    }

    private fun addMsg(who: String, text: String) {
        val me = who == "You"
        val tv = TextView(this).apply {
            this.text = text; textSize = 15f
            setTextColor(if (me) Color.WHITE else Color.parseColor("#d8f3ff"))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor(if (me) "#0f2a44" else "#0d1a2b"))
                setStroke(dp(1), Color.parseColor(if (me) "#1c4a73" else "#16304a"))
            }
        }
        logBox.addView(tv, LinearLayout.LayoutParams(-2, -2).apply {
            gravity = if (me) Gravity.END else Gravity.START; topMargin = dp(8)
            if (me) leftMargin = dp(48) else rightMargin = dp(48)
        })
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun setState(s: String) {
        val (c1, c2, label) = when (s) {
            "listening" -> Triple("#ffffff", "#3df0a8", "LISTENING…")
            "thinking" -> Triple("#cfd8ff", "#6c7bff", "THINKING…")
            "speaking" -> Triple("#ffffff", "#ffb347", "SPEAKING…")
            "wake" -> Triple("#b9f4ff", "#0f7ea3", "SAY \"JARVIS\"")
            else -> Triple("#b9f4ff", "#19c3ee", "TAP THE ORB AND SPEAK")
        }
        orb.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor(c1), Color.parseColor(c2), Color.parseColor("#0a2a45"))).apply {
            shape = GradientDrawable.OVAL; gradientType = GradientDrawable.RADIAL_GRADIENT; gradientRadius = dp(70).toFloat()
        }
        status.text = label
        orb.animate().cancel()
        if (s == "listening" || s == "speaking") pulse() else orb.animate().scaleX(1f).scaleY(1f).setDuration(150).start()
    }

    private fun pulse() {
        orb.animate().scaleX(1.12f).scaleY(1.12f).setDuration(450).withEndAction {
            orb.animate().scaleX(1f).scaleY(1f).setDuration(450).withEndAction {
                if (JarvisBus.lastState == "listening" || JarvisBus.lastState == "speaking") pulse()
            }.start()
        }.start()
    }

    private fun send(action: String, text: String? = null) {
        val i = Intent(this, JarvisService::class.java).setAction(action)
        if (text != null) i.putExtra("t", text)
        startForegroundService(i)
    }

    private fun ensureMic(): Boolean {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) return true
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        Toast.makeText(this, "Please allow the microphone, then try again", Toast.LENGTH_SHORT).show()
        return false
    }

    private fun talk() { if (ensureMic()) send(JarvisService.A_TALK) }

    private fun toggleWake() {
        if (!ensureMic()) return
        wakeOn = !wakeOn
        wakeBtn.text = "Hands-free: " + if (wakeOn) "on" else "off"
        send(if (wakeOn) JarvisService.A_WAKE_ON else JarvisService.A_WAKE_OFF)
    }

    /** One-tap permission walk-through. */
    private fun setup() {
        val perms = mutableListOf(
            Manifest.permission.RECORD_AUDIO, Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS,
            Manifest.permission.READ_CONTACTS
        )
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(perms.toTypedArray(), 2)
    }

    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(code, p, r)
        if (code != 2) return
        val steps = mutableListOf<String>()
        if (!Settings.canDrawOverlays(this)) steps.add("overlay")
        if (JarvisAccessibility.instance == null) steps.add("a11y")
        if (steps.isEmpty()) { Toast.makeText(this, "All set, sir.", Toast.LENGTH_SHORT).show(); return }
        AlertDialog.Builder(this).setTitle("Two more switches")
            .setMessage("• \"Display over other apps\" lets me open apps while I'm in the background.\n• Accessibility lets me tap, scroll, type and press back/home.\n\nI'll open each screen in turn.")
            .setPositiveButton("Continue") { _, _ ->
                if ("overlay" in steps) startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                else startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }.setNegativeButton("Later", null).show()
    }

    override fun onResume() {
        super.onResume()
        if (Settings.canDrawOverlays(this) && JarvisAccessibility.instance == null && getSharedPreferences("jarvis", 0).getBoolean("asked_overlay", false)) {
            getSharedPreferences("jarvis", 0).edit().putBoolean("asked_overlay", false).apply()
            Toast.makeText(this, "Now enable Jarvis under Accessibility", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } else if (!Settings.canDrawOverlays(this)) {
            getSharedPreferences("jarvis", 0).edit().putBoolean("asked_overlay", true).apply()
        }
    }

    private fun settingsDialog() {
        fun field(hint: String, v: String, pw: Boolean = false) = EditText(this).apply {
            this.hint = hint; setText(v); setSingleLine()
            if (pw) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val key = field("Anthropic API key (sk-ant-…)", Prefs.key(this), true)
        val model = field("Model", Prefs.model(this))
        val call = field("What should I call you?", Prefs.call(this))
        val langs = arrayOf("en-IN", "hi-IN", "en-US", "en-GB")
        val lang = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, langs)
            setSelection(langs.indexOf(Prefs.lang(this@MainActivity)).coerceAtLeast(0))
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(10), dp(20), 0)
            addView(key); addView(model); addView(call)
            addView(TextView(this@MainActivity).apply { text = "Listening language (en-IN handles Hinglish well)"; textSize = 12f })
            addView(lang)
        }
        AlertDialog.Builder(this).setTitle("Settings").setView(box)
            .setPositiveButton("Save") { _, _ ->
                Prefs.set(this, "key", key.text.toString().trim())
                Prefs.set(this, "model", model.text.toString().trim().ifEmpty { "claude-sonnet-5-5" })
                Prefs.set(this, "call", call.text.toString().trim().ifEmpty { "sir" })
                Prefs.set(this, "lang", lang.selectedItem.toString())
            }.setNegativeButton("Cancel", null).show()
    }
}
