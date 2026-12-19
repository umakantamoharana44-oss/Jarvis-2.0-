package com.jarvis.assistant

import android.content.Context

object Prefs {
    private fun p(c: Context) = c.getSharedPreferences("jarvis", Context.MODE_PRIVATE)
    fun get(c: Context, k: String, d: String) = p(c).getString(k, d) ?: d
    fun set(c: Context, k: String, v: String) = p(c).edit().putString(k, v).apply()
    fun key(c: Context) = get(c, "key", "")
    fun model(c: Context) = get(c, "model", "claude-sonnet-5-5")
    fun call(c: Context) = get(c, "call", "sir")
    fun lang(c: Context) = get(c, "lang", "en-IN")
}
