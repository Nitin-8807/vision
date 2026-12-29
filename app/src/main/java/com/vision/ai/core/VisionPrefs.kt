package com.vision.ai.core

import android.content.Context
import android.content.SharedPreferences

object VisionPrefs {
    private const val PREF_NAME = "vision_ai_prefs"

    const val DEFAULT_GEMINI_MODEL = "gemini-2.5-flash"
    const val DEFAULT_OPENAI_URL = "https://openrouter.ai/api/v1/chat/completions"
    const val DEFAULT_OPENAI_MODEL = "meta-llama/llama-3.3-70b-instruct:free"
    const val DEFAULT_LOCAL_VLM_URL = "http://127.0.0.1:8080/v1/chat/completions"
    const val DEFAULT_LOCAL_VLM_MODEL = "qwen3-vl"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    var geminiModel: String = DEFAULT_GEMINI_MODEL
    fun getGeminiModel(c: Context): String = prefs(c).getString("gemini_model", DEFAULT_GEMINI_MODEL) ?: DEFAULT_GEMINI_MODEL
    fun setGeminiModel(c: Context, v: String) = prefs(c).edit().putString("gemini_model", v.trim().ifEmpty { DEFAULT_GEMINI_MODEL }).apply()

    fun getOpenAiUrl(c: Context): String = prefs(c).getString("openai_url", DEFAULT_OPENAI_URL) ?: DEFAULT_OPENAI_URL
    fun setOpenAiUrl(c: Context, v: String) = prefs(c).edit().putString("openai_url", v.trim().ifEmpty { DEFAULT_OPENAI_URL }).apply()

    fun getOpenAiModel(c: Context): String = prefs(c).getString("openai_model", DEFAULT_OPENAI_MODEL) ?: DEFAULT_OPENAI_MODEL
    fun setOpenAiModel(c: Context, v: String) = prefs(c).edit().putString("openai_model", v.trim().ifEmpty { DEFAULT_OPENAI_MODEL }).apply()

    fun getLocalVlmUrl(c: Context): String = prefs(c).getString("local_vlm_url", DEFAULT_LOCAL_VLM_URL) ?: DEFAULT_LOCAL_VLM_URL
    fun setLocalVlmUrl(c: Context, v: String) = prefs(c).edit().putString("local_vlm_url", v.trim().ifEmpty { DEFAULT_LOCAL_VLM_URL }).apply()

    fun getLocalVlmModel(c: Context): String = prefs(c).getString("local_vlm_model", DEFAULT_LOCAL_VLM_MODEL) ?: DEFAULT_LOCAL_VLM_MODEL
    fun setLocalVlmModel(c: Context, v: String) = prefs(c).edit().putString("local_vlm_model", v.trim().ifEmpty { DEFAULT_LOCAL_VLM_MODEL }).apply()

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

    fun getThemeId(c: Context): String = prefs(c).getString("hud_theme_id", HudThemes.VISION_CYAN.id) ?: HudThemes.VISION_CYAN.id
    fun setThemeId(c: Context, id: String) = prefs(c).edit().putString("hud_theme_id", id).apply()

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
}
