package com.vision.ai.core
import android.content.Context
import android.util.Log

object VisionCrashGuard {
    private const val PREF = "vision_crash_guard"
    private const val KEY = "last_crash"
    fun install(context: Context) {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                    .edit().putString(KEY, Log.getStackTraceString(e).take(1600)).commit()
            } catch (_: Exception) {}
            prev?.uncaughtException(t, e)
        }
    }
    fun get(context: Context): String? =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, null)
    fun clear(context: Context) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}