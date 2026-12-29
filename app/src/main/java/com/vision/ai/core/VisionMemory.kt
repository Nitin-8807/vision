package com.vision.ai.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Privacy-filtered local memory (never persists passwords, OTPs, PINs, cards, or API keys)
 * plus execution trace history for diagnostics.
 */
object VisionMemory {
    private const val PREF_NAME = "vision_memory_store"
    private const val KEY_FACTS = "facts"
    private const val KEY_HISTORY = "history"
    private const val KEY_TRACES = "traces"
    private const val MAX_HISTORY = 20
    private const val MAX_TRACES = 30

    private val SENSITIVE = listOf(
        Regex("(?i)\\b(password|passcode|pin|otp|cvv|cvc|api[_\\s-]?key|secret|token)\\b"),
        Regex("\\b(?:\\d[ -]*?){13,16}\\b"),
        Regex("\\b(AIza[0-9A-Za-z_-]{20,}|sk-[0-9A-Za-z_-]{20,}|ghp_[0-9A-Za-z]{20,})\\b")
    )

    fun isSensitive(text: String): Boolean = SENSITIVE.any { it.containsMatchIn(text) }

    fun saveFact(context: Context, fact: String): Boolean {
        val clean = fact.trim()
        if (clean.isEmpty() || isSensitive(clean)) return false
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString(KEY_FACTS, "[]"))
        for (i in 0 until arr.length()) {
            if (arr.optString(i).equals(clean, ignoreCase = true)) return true
        }
        arr.put(clean)
        prefs.edit().putString(KEY_FACTS, arr.toString()).apply()
        return true
    }

    fun getFacts(context: Context): List<String> {
        val arr = JSONArray(
            context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getString(KEY_FACTS, "[]")
        )
        return (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
    }

    fun addMessage(context: Context, role: String, text: String) {
        val safe = if (isSensitive(text)) "[REDACTED]" else text.take(1200)
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString(KEY_HISTORY, "[]"))
        arr.put(JSONObject().put("role", role).put("text", safe).put("ts", System.currentTimeMillis()))
        while (arr.length() > MAX_HISTORY) arr.remove(0)
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    fun getHistoryJson(context: Context): JSONArray = JSONArray(
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_HISTORY, "[]")
    )

    fun addTrace(context: Context, engine: String, task: String, latencyMs: Long, ok: Boolean) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString(KEY_TRACES, "[]"))
        arr.put(
            JSONObject()
                .put("engine", engine)
                .put("task", task.take(60))
                .put("ms", latencyMs)
                .put("ok", ok)
        )
        while (arr.length() > MAX_TRACES) arr.remove(0)
        prefs.edit().putString(KEY_TRACES, arr.toString()).apply()
    }

    fun getTracesSummary(context: Context): String {
        val arr = JSONArray(
            context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getString(KEY_TRACES, "[]")
        )
        if (arr.length() == 0) return "No execution traces yet."
        val start = (arr.length() - 6).coerceAtLeast(0)
        return buildString {
            for (i in arr.length() - 1 downTo start) {
                val o = arr.optJSONObject(i) ?: continue
                append("• [${o.optString("engine")}] ")
                append(if (o.optBoolean("ok")) "OK" else "FAIL")
                append(" ${o.optLong("ms")}ms — ${o.optString("task")}\n")
            }
        }.trim()
    }

    fun clearAll(context: Context) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
