package com.jarvis.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The mind: talks to Claude and lets it call phone tools. Call ask() off the main thread. */
class Brain(private val ctx: Context, private val actions: PhoneActions) {

    private val history = ArrayList<JSONObject>()

    private fun system(): String {
        val call = Prefs.call(ctx)
        val now = SimpleDateFormat("EEEE, d MMMM yyyy, h:mm a", Locale.ENGLISH).format(Date())
        return "You are J.A.R.V.I.S., the user's personal AI butler living inside their Android phone, in the manner of the Iron Man films. " +
            "Address the user as \"$call\". Tone: calm, impeccably polite, quietly confident, with dry understated British wit; never gushing, never robotic. " +
            "Your words are spoken aloud, so keep replies to one to three short sentences, with no markdown, lists, emoji or URLs. " +
            "When you act, acknowledge in a few words, for example \"Right away, $call.\", \"Done, $call.\", \"As you wish.\" " +
            "The user speaks English, Hindi or Hinglish. Reply in the same language and script they used: Hindi in Devanagari, Hinglish in Roman letters (for example \"Ji $call, ho gaya.\"), English in English. " +
            "You control the phone through tools. Use them whenever the user asks for an action, and never claim something is done unless the tool result starts with OK. " +
            "If a tool returns an ERROR, say briefly what went wrong and how to fix it. " +
            "Calls and text messages reach other people: before call_contact or send_sms, read the recipient (and the message) back and ask for confirmation, and only call the tool with confirmed=true after the user clearly says yes (yes, haan, go ahead). " +
            "For WhatsApp, use whatsapp_draft, which only prepares the message. " +
            "Use read_screen when the user asks what is on their screen, then tap_on_screen, type_text and scroll_screen to operate other apps step by step. " +
            "For general questions, just answer. If you do not know something current, say so. " +
            "Current date and time: $now."
    }

    private fun prop(type: String, desc: String, enums: List<String>? = null): JSONObject {
        val o = JSONObject().put("type", type).put("description", desc)
        if (enums != null) o.put("enum", JSONArray(enums))
        return o
    }

    private fun tool(name: String, desc: String, props: Map<String, JSONObject> = emptyMap(), req: List<String> = emptyList()): JSONObject {
        val p = JSONObject()
        props.forEach { (k, v) -> p.put(k, v) }
        return JSONObject().put("name", name).put("description", desc)
            .put("input_schema", JSONObject().put("type", "object").put("properties", p).put("required", JSONArray(req)))
    }

    private val tools: JSONArray by lazy {
        val s = "string"
        JSONArray().apply {
            put(tool("open_app", "Open an installed app by its name.", mapOf("name" to prop(s, "App name, e.g. YouTube, WhatsApp, Camera")), listOf("name")))
            put(tool("call_contact", "Phone a contact or number. Needs confirmed=true after the user agrees.", mapOf("who" to prop(s, "Contact name or phone number"), "confirmed" to prop("boolean", "True only after the user said yes")), listOf("who")))
            put(tool("send_sms", "Send a text message. Needs confirmed=true after the user agrees.", mapOf("to" to prop(s, "Contact name or number"), "message" to prop(s, "Message text"), "confirmed" to prop("boolean", "True only after the user said yes")), listOf("to", "message")))
            put(tool("whatsapp_draft", "Open a WhatsApp chat with the message pre-typed; the user presses send.", mapOf("to" to prop(s, "Contact name or number"), "message" to prop(s, "Message text")), listOf("to")))
            put(tool("set_alarm", "Set an alarm at a clock time (24-hour).", mapOf("hour" to prop("integer", "0-23"), "minute" to prop("integer", "0-59"), "label" to prop(s, "Label")), listOf("hour")))
            put(tool("set_timer", "Start a countdown timer.", mapOf("seconds" to prop("integer", "Length in seconds"), "label" to prop(s, "Label")), listOf("seconds")))
            put(tool("flashlight", "Turn the torch on or off.", mapOf("on" to prop("boolean", "true for on")), listOf("on")))
            put(tool("volume", "Change media volume.", mapOf("action" to prop(s, "What to do", listOf("up", "down", "mute", "unmute", "set")), "percent" to prop("integer", "0-100, for set")), listOf("action")))
            put(tool("media", "Control music or video playback.", mapOf("action" to prop(s, "Action", listOf("play_pause", "next", "previous", "stop"))), listOf("action")))
            put(tool("navigate", "Start Google Maps navigation to a place.", mapOf("destination" to prop(s, "Place or address")), listOf("destination")))
            put(tool("web_search", "Open a Google search.", mapOf("query" to prop(s, "Search text")), listOf("query")))
            put(tool("play_youtube", "Search YouTube for a video or song.", mapOf("query" to prop(s, "Search text")), listOf("query")))
            put(tool("open_settings", "Open a system settings page.", mapOf("page" to prop(s, "Page", listOf("wifi", "bluetooth", "display", "sound", "battery", "apps", "location", "airplane", "nfc", "accessibility", "main"))), listOf("page")))
            put(tool("open_camera", "Open the camera."))
            put(tool("system_action", "Press a system button or do a system gesture. Needs accessibility access.", mapOf("action" to prop(s, "Action", listOf("back", "home", "recents", "notifications", "quick_settings", "screenshot", "lock", "power_menu"))), listOf("action")))
            put(tool("tap_on_screen", "Tap the button or item with this visible label in the current app.", mapOf("text" to prop(s, "Visible label")), listOf("text")))
            put(tool("type_text", "Type text into the focused or first text field on screen.", mapOf("text" to prop(s, "Text to type")), listOf("text")))
            put(tool("scroll_screen", "Scroll the current screen.", mapOf("direction" to prop(s, "Direction", listOf("up", "down"))), listOf("direction")))
            put(tool("read_screen", "Read the visible text on the current screen."))
            put(tool("phone_status", "Get battery level and charging state."))
        }
    }

    private fun trim() {
        while (history.size > 30) history.removeAt(0)
        while (history.isNotEmpty() && !(history[0].getString("role") == "user" && history[0].get("content") is String)) history.removeAt(0)
    }

    fun ask(userText: String): String {
        val key = Prefs.key(ctx)
        if (key.isBlank()) return "I'll need your Anthropic API key first, ${Prefs.call(ctx)}. You'll find it under Settings in my app."
        history.add(JSONObject().put("role", "user").put("content", userText))
        trim()
        val out = StringBuilder()
        for (round in 0 until 6) {
            val body = JSONObject()
                .put("model", Prefs.model(ctx)).put("max_tokens", 600)
                .put("system", system()).put("tools", tools)
                .put("messages", JSONArray(history))
            val res = post(key, body)
            val content = res.getJSONArray("content")
            history.add(JSONObject().put("role", "assistant").put("content", content))
            val results = JSONArray()
            out.setLength(0)
            for (i in 0 until content.length()) {
                val b = content.getJSONObject(i)
                when (b.getString("type")) {
                    "text" -> out.append(b.getString("text"))
                    "tool_use" -> {
                        val r = actions.run(b.getString("name"), b.getJSONObject("input"))
                        results.put(JSONObject().put("type", "tool_result").put("tool_use_id", b.getString("id")).put("content", r))
                    }
                }
            }
            if (results.length() == 0) break
            history.add(JSONObject().put("role", "user").put("content", results))
        }
        return out.toString().trim().ifEmpty { "Done, " + Prefs.call(ctx) + "." }
    }

    private fun post(key: String, body: JSONObject): JSONObject {
        val c = URL("https://api.anthropic.com/v1/messages").openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 15000
        c.readTimeout = 60000
        c.doOutput = true
        c.setRequestProperty("content-type", "application/json")
        c.setRequestProperty("x-api-key", key)
        c.setRequestProperty("anthropic-version", "2023-06-01")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream).bufferedReader().use { it.readText() }
        if (code !in 200..299) {
            history.removeAt(history.size - 1)
            val msg = try { JSONObject(text).getJSONObject("error").getString("message") } catch (_: Exception) { "HTTP $code" }
            throw RuntimeException(msg)
        }
        return JSONObject(text)
    }
}
