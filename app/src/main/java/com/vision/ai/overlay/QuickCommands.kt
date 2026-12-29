package com.vision.ai.overlay

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.vision.ai.control.VisionAccessibilityService
import com.vision.ai.core.VisionPrefs
import com.vision.ai.voice.VisionVoicePipeline
import kotlinx.coroutines.*

/** Offline, turant chalne wale commands (LLM ki zarurat nahi). */
class QuickCommands(private val context: Context, private val scope: CoroutineScope) {
    private var autoScroll: Job? = null
    private val a11y get() = VisionAccessibilityService.instance

    fun handle(raw: String): Boolean {
        val t = raw.lowercase().trim()
        fun has(vararg w: String) = w.any { it in t }
        when {
            has("sunna band", "सुनना बंद") -> { wake(false); say("Sunna band") }
            has("sunna chalu", "सुनना चालू") -> { wake(true); say("Sun raha hoon") }
            has("ruk", "stop", "रुक", "बंद करो") -> { autoScroll?.cancel(); say("Ruk gaya") }
            has("reel", "रील") -> {
                open("https://www.instagram.com/reels/", "com.instagram.android")
                startAutoScroll()
            }
            has("auto scroll", "scroll karte") -> startAutoScroll()
            has("agli", "next", "अगली") -> swipe("down")
            has("pichli", "previous", "पिछली") -> swipe("up")
            has("youtube", "यूट्यूब") -> {
                val q = t.replace(Regex("youtube|यूट्यूब|\\b(pe|par|lagao|chalao|play|on)\\b|लगाओ|चलाओ|पे|पर"), " ").trim()
                open("https://www.youtube.com/results?search_query=" + Uri.encode(q), "com.google.android.youtube")
            }
            has("lock karo", "screen off") -> {
                if (Build.VERSION.SDK_INT >= 28) a11y?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
            }
            has("fast awaaz", "fast voice") -> {
                VisionPrefs.setNeuralVoiceEnabled(context, false); say("Fast awaaz chalu")
            }
            has("neural awaaz", "neural voice") -> {
                VisionPrefs.setNeuralVoiceEnabled(context, true)
                VisionPrefs.setNeuralSteps(context, 4); say("Neural awaaz chalu")
            }
            has("voice engine badlo", "change voice engine") -> {
                VisionPrefs.setNeuralVoiceEnabled(context, false)
                say("Engine: " + VisionVoicePipeline.nextEngine(context))
            }
            else -> return false
        }
        return true
    }

    private fun wake(on: Boolean) =
        context.getSharedPreferences("vision_tts", 0).edit().putBoolean("wake", on).apply()

    private fun startAutoScroll() {
        autoScroll?.cancel()
        autoScroll = scope.launch(Dispatchers.Main) {
            while (isActive) {
                delay(10_000)
                val app = a11y?.currentPackageName().orEmpty()
                // Sirf video apps mein scroll, kahin aur nahi
                if (app == "com.instagram.android" || app == "com.google.android.youtube") swipe("down")
            }
        }
    }

    private fun swipe(dir: String) {
        if (a11y?.scroll(dir) != true) say("Accessibility service on kijiye")
    }

    private fun open(url: String, pkg: String) {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(Intent(i).setPackage(pkg)) }
            .onFailure { runCatching { context.startActivity(i) } }
    }

    private fun say(s: String) = VisionVoicePipeline.speak(context, s)
}
