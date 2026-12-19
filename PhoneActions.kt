package com.jarvis.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.SmsManager
import android.view.KeyEvent
import org.json.JSONObject

/** The things Jarvis can actually do on the phone. Every tool returns a short result string. */
class PhoneActions(private val ctx: Context) {

    private fun start(i: Intent) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); ctx.startActivity(i) }
    private fun has(p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private val a11y get() = JarvisAccessibility.instance
    private val needA11y = "ERROR: Accessibility access is off. Ask the user to enable Jarvis under Settings > Accessibility."

    fun run(name: String, a: JSONObject): String = try {
        when (name) {
            "open_app" -> openApp(a.getString("name"))
            "call_contact" -> call(a.getString("who"), a.optBoolean("confirmed"))
            "send_sms" -> sms(a.getString("to"), a.getString("message"), a.optBoolean("confirmed"))
            "whatsapp_draft" -> whatsapp(a.getString("to"), a.optString("message"))
            "set_alarm" -> {
                start(Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, a.getInt("hour"))
                    .putExtra(AlarmClock.EXTRA_MINUTES, a.optInt("minute", 0))
                    .putExtra(AlarmClock.EXTRA_MESSAGE, a.optString("label", "Jarvis"))
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
                "OK: alarm set"
            }
            "set_timer" -> {
                start(Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, a.getInt("seconds"))
                    .putExtra(AlarmClock.EXTRA_MESSAGE, a.optString("label", "Jarvis"))
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
                "OK: timer started"
            }
            "flashlight" -> torch(a.getBoolean("on"))
            "volume" -> volume(a.getString("action"), a.optInt("percent", 50))
            "media" -> media(a.getString("action"))
            "navigate" -> { start(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(a.getString("destination"))))); "OK: navigation opened" }
            "web_search" -> { start(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(a.getString("query"))))); "OK: search opened" }
            "play_youtube" -> { start(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(a.getString("query"))))); "OK: YouTube opened" }
            "open_settings" -> settings(a.getString("page"))
            "open_camera" -> { start(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)); "OK: camera opened" }
            "system_action" -> a11y?.let { if (it.global(a.getString("action"))) "OK" else "ERROR: action failed or unsupported on this Android version" } ?: needA11y
            "tap_on_screen" -> a11y?.let { if (it.tapText(a.getString("text"))) "OK: tapped" else "ERROR: nothing on screen matched that label" } ?: needA11y
            "type_text" -> a11y?.let { if (it.typeText(a.getString("text"))) "OK: typed" else "ERROR: no text field found" } ?: needA11y
            "scroll_screen" -> a11y?.let { if (it.scroll(a.getString("direction") == "down")) "OK: scrolled" else "ERROR: nothing scrollable" } ?: needA11y
            "read_screen" -> a11y?.let { it.screenText().ifBlank { "The screen has no readable text." } } ?: needA11y
            "phone_status" -> status()
            else -> "ERROR: unknown tool $name"
        }
    } catch (e: Exception) {
        "ERROR: " + (e.message ?: e.javaClass.simpleName)
    }

    private fun openApp(name: String): String {
        val pm = ctx.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(main, 0)
        val q = name.trim().lowercase()
        val hit = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == q }
            ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(q) }
            ?: return "ERROR: no installed app matches '$name'"
        val i = pm.getLaunchIntentForPackage(hit.activityInfo.packageName) ?: return "ERROR: cannot launch it"
        start(i)
        return "OK: opened " + hit.loadLabel(pm)
    }

    private fun resolveNumber(who: String): String? {
        if (who.none { it.isLetter() } && who.count { it.isDigit() } >= 6) return who.filter { it.isDigit() || it == '+' }
        if (!has(Manifest.permission.READ_CONTACTS)) return null
        ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?", arrayOf("%$who%"), null
        )?.use { c -> if (c.moveToFirst()) return c.getString(0) }
        return null
    }

    private fun call(who: String, confirmed: Boolean): String {
        if (!confirmed) return "NOT_EXECUTED: read the recipient back to the user and ask for a yes first, then call again with confirmed=true"
        val n = resolveNumber(who) ?: return "ERROR: no contact or number found for '$who' (contacts permission may be off)"
        return if (has(Manifest.permission.CALL_PHONE)) { start(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(n)))); "OK: calling $who" }
        else { start(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(n)))); "OK: dialler opened (call permission is off, so the user must press call)" }
    }

    private fun sms(to: String, msg: String, confirmed: Boolean): String {
        if (!confirmed) return "NOT_EXECUTED: read the recipient and message back to the user and ask for a yes first, then call again with confirmed=true"
        if (!has(Manifest.permission.SEND_SMS)) return "ERROR: SMS permission is off"
        val n = resolveNumber(to) ?: return "ERROR: no contact or number found for '$to'"
        val sm = if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(SmsManager::class.java) else @Suppress("DEPRECATION") SmsManager.getDefault()
        sm.sendMultipartTextMessage(n, null, sm.divideMessage(msg), null, null)
        return "OK: text sent to $to"
    }

    private fun whatsapp(to: String, msg: String): String {
        var n = resolveNumber(to) ?: return "ERROR: no contact or number found for '$to'"
        n = n.filter { it.isDigit() }
        if (n.length == 10) n = "91$n"
        start(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$n?text=" + Uri.encode(msg))))
        return "OK: WhatsApp chat opened with the message typed in. The user must press send."
    }

    private fun torch(on: Boolean): String {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return "ERROR: no flashlight on this phone"
        cm.setTorchMode(id, on)
        return "OK: flashlight " + if (on) "on" else "off"
    }

    private fun volume(action: String, pct: Int): String {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val s = AudioManager.STREAM_MUSIC
        when (action) {
            "up" -> am.adjustStreamVolume(s, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            "down" -> am.adjustStreamVolume(s, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            "mute" -> am.adjustStreamVolume(s, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
            "unmute" -> am.adjustStreamVolume(s, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
            "set" -> am.setStreamVolume(s, am.getStreamMaxVolume(s) * pct.coerceIn(0, 100) / 100, AudioManager.FLAG_SHOW_UI)
            else -> return "ERROR: unknown volume action"
        }
        return "OK"
    }

    private fun media(action: String): String {
        val code = when (action) {
            "play_pause" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> return "ERROR: unknown media action"
        }
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        return "OK"
    }

    private fun settings(page: String): String {
        val act = when (page) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> Settings.ACTION_SOUND_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "apps" -> Settings.ACTION_APPLICATION_SETTINGS
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "airplane" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            "nfc" -> Settings.ACTION_NFC_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        start(Intent(act))
        return "OK: settings page opened. Android does not let apps flip this switch directly; use tap_on_screen if the user wants it toggled."
    }

    private fun status(): String {
        val b = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val lvl = b?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = b?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val st = b?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        return "Battery " + (lvl * 100 / scale) + "%" + (if (charging) ", charging" else ", not charging")
    }
}
