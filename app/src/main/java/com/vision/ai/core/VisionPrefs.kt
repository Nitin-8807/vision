package com.vision.ai.core

import android.content.Context
import android.content.SharedPreferences

object VisionPrefs {
    private const val PREF_NAME = "vision_ai_prefs"

    const val DEFAULT_GEMINI_MODEL = "gemini-3.5-flash-lite"
    const val DEFAULT_OPENAI_URL = "https://openrouter.ai/api/v1/chat/completions"
    const val DEFAULT_OPENAI_MODEL = "meta-llama/llama-3.3-70b-instruct:free"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    var geminiModel: String = DEFAULT_GEMINI_MODEL
    fun getGeminiModel(c: Context): String = prefs(c).getString("gemini_model", DEFAULT_GEMINI_MODEL) ?: DEFAULT_GEMINI_MODEL
    fun setGeminiModel(c: Context, v: String) = prefs(c).edit().putString("gemini_model", v.trim().ifEmpty { DEFAULT_GEMINI_MODEL }).apply()

    fun getOpenAiUrl(c: Context): String = prefs(c).getString("openai_url", DEFAULT_OPENAI_URL) ?: DEFAULT_OPENAI_URL
    fun setOpenAiUrl(c: Context, v: String) = prefs(c).edit().putString("openai_url", v.trim().ifEmpty { DEFAULT_OPENAI_URL }).apply()

    fun getOpenAiModel(c: Context): String = prefs(c).getString("openai_model", DEFAULT_OPENAI_MODEL) ?: DEFAULT_OPENAI_MODEL
    fun setOpenAiModel(c: Context, v: String) = prefs(c).edit().putString("openai_model", v.trim().ifEmpty { DEFAULT_OPENAI_MODEL }).apply()



    fun isForceOffline(c: Context): Boolean = prefs(c).getBoolean("force_offline", false)
    fun setForceOffline(c: Context, v: Boolean) = prefs(c).edit().putBoolean("force_offline", v).apply()

    fun isWakeWordEnabled(c: Context): Boolean = prefs(c).getBoolean("wake_word_enabled", false)
    fun setWakeWordEnabled(c: Context, v: Boolean) = prefs(c).edit().putBoolean("wake_word_enabled", v).apply()

    fun isProactiveBatteryEnabled(c: Context): Boolean = prefs(c).getBoolean("proactive_battery", true)
    fun setProactiveBatteryEnabled(c: Context, v: Boolean) = prefs(c).edit().putBoolean("proactive_battery", v).apply()

    fun isProactiveWifiEnabled(c: Context): Boolean = prefs(c).getBoolean("proactive_wifi", true)
    fun setProactiveWifiEnabled(c: Context, v: Boolean) = prefs(c).edit().putBoolean("proactive_wifi", v).apply()

    fun isProactiveNotifEnabled(c: Context): Boolean = prefs(c).getBoolean("proactive_notif", true)
    fun setProactiveNotifEnabled(c: Context, v: Boolean) = prefs(c).edit().putBoolean("proactive_notif", v).apply()

    fun getThemeId(c: Context): String = prefs(c).getString("hud_theme_v2", HudThemes.ITACHI_GOLD.id) ?: HudThemes.ITACHI_GOLD.id
    fun setThemeId(c: Context, id: String) = prefs(c).edit().putString("hud_theme_v2", id).apply()

    fun getNeuralVoiceEnabled(c: Context): Boolean = prefs(c).getBoolean("neural_tts_enabled", true)
    fun setNeuralVoiceEnabled(c: Context, v: Boolean) = prefs(c).edit().putBoolean("neural_tts_enabled", v).apply()

    fun getNeuralSpeakerId(c: Context): Int = prefs(c).getInt("neural_speaker_id", 6)
    fun setNeuralSpeakerId(c: Context, v: Int) = prefs(c).edit().putInt("neural_speaker_id", v).apply()

    fun getNeuralSpeed(c: Context): Float = prefs(c).getFloat("neural_speed", 1.05f)
    fun setNeuralSpeed(c: Context, v: Float) = prefs(c).edit().putFloat("neural_speed", v.coerceIn(0.75f, 1.45f)).apply()

    fun getNeuralSteps(c: Context): Int = prefs(c).getInt("neural_steps", 8)
    fun setNeuralSteps(c: Context, v: Int) = prefs(c).edit().putInt("neural_steps", v.coerceIn(4, 12)).apply()

    fun getNeuralLangMode(c: Context): String = prefs(c).getString("neural_lang_mode", "auto") ?: "auto"
    fun setNeuralLangMode(c: Context, v: String) = prefs(c).edit().putString("neural_lang_mode", v).apply()

    fun isUltronPersona(c: Context): Boolean = prefs(c).getBoolean("ultron_persona", true)
    fun setUltronPersona(c: Context, v: Boolean) = prefs(c).edit().putBoolean("ultron_persona", v).apply()
    fun isHoloCursorEnabled(c: Context): Boolean = prefs(c).getBoolean("holo_cursor", true)
    fun setHoloCursorEnabled(c: Context, v: Boolean) = prefs(c).edit().putBoolean("holo_cursor", v).apply()
    fun isFloatingOrbEnabled(c: Context): Boolean = prefs(c).getBoolean("floating_orb", true)
    fun setFloatingOrbEnabled(c: Context, v: Boolean) = prefs(c).edit().putBoolean("floating_orb", v).apply()

    /** Always-listening wake-word mode: keeps mic open in foreground service */
    fun isAlwaysListeningEnabled(c: Context): Boolean = prefs(c).getBoolean("always_listening", false)
    fun setAlwaysListeningEnabled(c: Context, v: Boolean) = prefs(c).edit().putBoolean("always_listening", v).apply()

    /** Use fast preinstalled System TTS as default voice (Maya AI style instant response) */
    fun isNeuralVoicePreferred(c: Context): Boolean = prefs(c).getBoolean("neural_voice_preferred", false)
    fun setNeuralVoicePreferred(c: Context, v: Boolean) = prefs(c).edit().putBoolean("neural_voice_preferred", v).apply()

    /** Accessibility watchdog: auto-nag when service turns off */
    fun isAccessibilityWatchdogEnabled(c: Context): Boolean = prefs(c).getBoolean("accessibility_watchdog", true)
    fun setAccessibilityWatchdogEnabled(c: Context, v: Boolean) = prefs(c).edit().putBoolean("accessibility_watchdog", v).apply()
}