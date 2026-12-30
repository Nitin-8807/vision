package com.vision.ai.control

import android.accessibilityservice.AccessibilityService as A
import android.content.Context
import android.os.Build
import kotlinx.coroutines.delay

object OfflineRunner {
    private val risky = Regex("(?i)\\b(pay|buy|purchase|transfer|send money|delete|uninstall|reset|wipe|format)\\b")

    suspend fun run(c: Context, steps: List<OfflineCommands.Step>): String {
        for ((i, s) in steps.withIndex()) {
            if (i > 0) delay(1500)
            if (!step(c, s)) return "Nahi ho paya: ${s.action} ${s.arg}. Accessibility service aur screen check karo."
        }
        return "Ho gaya."
    }

    private fun step(c: Context, s: OfflineCommands.Step): Boolean {
        when (s.action) {
            "open" -> return DeviceController.launchApp(c, s.arg)
            "playpause" -> return DeviceController.mediaControl(c, "toggle")
            "next", "previous" -> return DeviceController.mediaControl(c, s.action)
        }
        val a = VisionAccessibilityService.instance ?: return false
        val m = c.resources.displayMetrics
        return when (s.action) {
            "up", "down", "left", "right" -> a.scroll(s.action)
            "back" -> a.pressBack()
            "home" -> a.pressHome()
            "recents" -> a.pressRecents()
            "notifications" -> a.openNotifications()
            "quick" -> a.performGlobalAction(A.GLOBAL_ACTION_QUICK_SETTINGS)
            "power" -> a.performGlobalAction(A.GLOBAL_ACTION_POWER_DIALOG)
            "lock" -> Build.VERSION.SDK_INT >= 28 && a.performGlobalAction(A.GLOBAL_ACTION_LOCK_SCREEN)
            "screenshot" -> Build.VERSION.SDK_INT >= 28 && a.performGlobalAction(A.GLOBAL_ACTION_TAKE_SCREENSHOT)
            "tapcenter" -> a.performTap(m.widthPixels / 2f, m.heightPixels / 2f)
            // Never press payment or destructive buttons from a voice phrase.
            "click" -> !a.isSensitiveAppOpen() && !risky.containsMatchIn(s.arg) && a.clickByText(s.arg)
            "longpress" -> !a.isSensitiveAppOpen() && !risky.containsMatchIn(s.arg) && run {
                a.dumpUiXml()
                var n = 0
                var done = false
                while (!done && n < 85) {
                    val e = a.getElementByIndex(n)
                    if (e != null && e.toString().contains(s.arg, true)) done = a.longClickByIndex(n)
                    n++
                }
                done
            }
            "type" -> !a.isSensitiveAppOpen() && a.typeText(s.arg)
            else -> false
        }
    }
}
