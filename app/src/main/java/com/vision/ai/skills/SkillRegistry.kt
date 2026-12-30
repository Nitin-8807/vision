package com.vision.ai.skills

import android.content.Context
import com.vision.ai.control.DeviceController
import com.vision.ai.control.VisionAccessibilityService
import com.vision.ai.control.VisionNotificationService
import com.vision.ai.core.VisionMemory
import com.vision.ai.core.VisionStateHub
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class SkillExecutionResult(
    val handled: Boolean,
    val message: String,
    val speakText: String = message
)

/**
 * OpenUltron-style modular Skill Registry combining:
 * - Built-in offline instant skills (flashlight, volume, brightness, Wi-Fi/BT, alarms, timers, calendar, calls, SMS, WhatsApp, battery, notifications, file search, calculator)
 * - User-installed declarative skills imported from GitHub (injected into both Instant Router and ReAct Agent prompt!)
 */
object SkillRegistry {
    private const val PREF_NAME = "vision_custom_skills"
    private const val KEY_SKILLS = "installed_json"

    val BUILT_IN_SKILLS: List<InstalledSkill> = listOf(
        InstalledSkill("device_controls", "Device Controls", "Torch, volume, brightness, Wi-Fi, Bluetooth, settings", "builtin", listOf("torch", "flashlight", "volume", "brightness", "wifi", "bluetooth"), isBuiltIn = true),
        InstalledSkill("time_alarms", "Alarms & Timers", "Instant offline timers, alarms, time, date", "builtin", listOf("timer", "alarm", "time", "date"), isBuiltIn = true),
        InstalledSkill("calendar_comms", "Calendar, Calls & SMS", "Quick events, safe dialer & SMS/WhatsApp compose", "builtin", listOf("call", "dial", "sms", "whatsapp", "calendar", "event"), isBuiltIn = true),
        InstalledSkill("notif_brain", "Notification Brain", "Summarize missed notifications & inline replies", "builtin", listOf("notification", "missed", "reply"), isBuiltIn = true),
        InstalledSkill("file_search", "Local Semantic File Search", "Xiaoyaosearch-style PDF, image, APK, doc finder", "builtin", listOf("find", "search file", "resume", "pdf", "apk"), isBuiltIn = true),
        InstalledSkill("calc_sys", "Calculator & System Info", "Battery status, clipboard, safe math evaluator", "builtin", listOf("battery", "calculate", "clipboard", "status"), isBuiltIn = true),
        InstalledSkill("movie_routine", "Movie Time Routine", "Torch off, volume 40%, open YouTube", "builtin", listOf("movie time"), steps = listOf(SkillActionStep("torch_off"), SkillActionStep("set_volume", "40"), SkillActionStep("open_app", "YouTube")), isBuiltIn = true),
        InstalledSkill("focus_routine", "Focus Mode Routine", "Mute media, pause playback", "builtin", listOf("focus mode"), steps = listOf(SkillActionStep("set_volume", "0"), SkillActionStep("media_control", "pause")), isBuiltIn = true),
        InstalledSkill("night_routine", "Night Mode Routine", "Torch off, volume 15%, brightness 15%", "builtin", listOf("night mode"), steps = listOf(SkillActionStep("torch_off"), SkillActionStep("set_volume", "15"), SkillActionStep("brightness", "15")), isBuiltIn = true)
    )

    fun getCustomSkills(context: Context): List<InstalledSkill> {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getString(KEY_SKILLS, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val triggers = (o.optJSONArray("triggers") ?: JSONArray()).let { ta ->
                    (0 until ta.length()).mapNotNull { ta.optString(it).takeIf(String::isNotBlank) }
                }
                val steps = (o.optJSONArray("steps") ?: JSONArray()).let { sa ->
                    (0 until sa.length()).mapNotNull { idx ->
                        val so = sa.optJSONObject(idx) ?: return@mapNotNull null
                        SkillActionStep(so.optString("action"), so.optString("target"), so.optString("extra"))
                    }
                }
                InstalledSkill(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    description = o.optString("description"),
                    source = o.optString("source", "github"),
                    triggers = triggers,
                    promptInstructions = o.optString("promptInstructions"),
                    steps = steps,
                    enabled = o.optBoolean("enabled", true),
                    isBuiltIn = false
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getAllSkills(context: Context): List<InstalledSkill> =
        BUILT_IN_SKILLS + getCustomSkills(context)

    fun saveCustomSkill(context: Context, skill: InstalledSkill) {
        val list = getCustomSkills(context).toMutableList()
        list.removeAll { it.id == skill.id }
        list.add(0, skill)
        persistCustomSkills(context, list)
    }

    fun toggleCustomSkill(context: Context, id: String, enabled: Boolean) {
        val list = getCustomSkills(context).map { if (it.id == id) it.copy(enabled = enabled) else it }
        persistCustomSkills(context, list)
    }

    fun deleteCustomSkill(context: Context, id: String) {
        val list = getCustomSkills(context).filterNot { it.id == id }
        persistCustomSkills(context, list)
    }

    private fun persistCustomSkills(context: Context, list: List<InstalledSkill>) {
        val arr = JSONArray()
        for (s in list) {
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("description", s.description)
                put("source", s.source)
                put("promptInstructions", s.promptInstructions)
                put("enabled", s.enabled)
                put("triggers", JSONArray().apply { s.triggers.forEach { put(it) } })
                put("steps", JSONArray().apply {
                    s.steps.forEach {
                        put(JSONObject().put("action", it.action).put("target", it.target).put("extra", it.extra))
                    }
                })
            })
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putString(KEY_SKILLS, arr.toString()).apply()
        VisionStateHub.bumpSkillsVersion()
    }

    /**
     * Injects enabled GitHub-installed SKILL.md / JSON skill instructions into the AI Brain prompt.
     */
    fun getAgentPromptAddon(context: Context): String {
        val active = getCustomSkills(context).filter { it.enabled && it.promptInstructions.isNotBlank() }
        if (active.isEmpty()) return ""
        return buildString {
            append("\nInstalled External Skills (declarative guidance):\n")
            active.take(6).forEach { s ->
                append("[Skill: ").append(s.name).append("]\n")
                append(s.promptInstructions.take(600)).append("\n")
            }
        }
    }

    /**
     * Attempts instant offline rule-based execution with zero AI call.
     */
    fun tryExecuteInstant(context: Context, rawQuery: String): SkillExecutionResult? {
        val original = rawQuery.trim()
        val q = original.lowercase()
        if (q.isEmpty()) return null

        // 1. Check custom & built-in declarative routines first
        val allMatchable = getCustomSkills(context).filter { it.enabled && it.steps.isNotEmpty() } +
            BUILT_IN_SKILLS.filter { it.steps.isNotEmpty() }
        allMatchable.firstOrNull { skill ->
            skill.triggers.any { t -> q == t || q == "run $t" || q == "$t karo" }
        }?.let { skill ->
            val logs = skill.steps.map { step -> executeDeclarativeStep(context, step) }
            val summary = logs.joinToString(" • ")
            return SkillExecutionResult(true, "Skill '${skill.name}' executed: $summary", "${skill.name} activated.")
        }

        // 2. Time & Date
        if (q in setOf("time", "what time is it", "time kya hua", "samay")) {
            val t = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
            return SkillExecutionResult(true, "Abhi $t hue hain.")
        }
        if (q in setOf("date", "today date", "aaj ki date")) {
            val d = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date())
            return SkillExecutionResult(true, "Aaj $d hai.")
        }

        // 3. Battery / System info
        if (q.contains("battery") && (q.contains("kitn") || q.contains("status") || q.contains("percent") || q == "battery")) {
            val (pct, charging) = DeviceController.getBatteryInfo(context)
            return SkillExecutionResult(
                true,
                "Battery $pct%${if (charging) " (charging)" else ""} | Volume ${DeviceController.getVolumePercent(context)}%"
            )
        }

        // 4. Torch / Flashlight
        if (Regex("\\b(torch|flashlight|flash)\\b").containsMatchIn(q)) {
            if (q.contains("off") || q.contains("band")) {
                val ok = DeviceController.toggleTorch(context, false)
                return SkillExecutionResult(true, if (ok) "Flashlight band kar diya." else "Flashlight unavailable.")
            }
            if (q.contains("on") || q.contains("chalu") || q.contains("jala")) {
                val ok = DeviceController.toggleTorch(context, true)
                return SkillExecutionResult(true, if (ok) "Flashlight on kar diya." else "Flashlight unavailable.")
            }
        }

        // 5. Volume & Brightness
        Regex("(?:volume|awaz)\\s*(?:set\\s*)?(?:to|par|pe)?\\s*(\\d{1,3})").find(q)?.let { m ->
            val pct = DeviceController.setVolumePercent(context, m.groupValues[1].toIntOrNull() ?: 50)
            return SkillExecutionResult(true, "Volume $pct% set kar diya.")
        }
        if (q in setOf("volume up", "awaz badhao")) {
            DeviceController.adjustVolume(context, true)
            return SkillExecutionResult(true, "Volume badha diya.")
        }
        if (q in setOf("volume down", "awaz kam karo")) {
            DeviceController.adjustVolume(context, false)
            return SkillExecutionResult(true, "Volume kam kar diya.")
        }
        if (q in setOf("mute", "volume mute")) {
            DeviceController.setVolumePercent(context, 0)
            return SkillExecutionResult(true, "Volume mute kar diya.")
        }
        Regex("brightness\\s*(?:set\\s*)?(?:to)?\\s*(\\d{1,3})").find(q)?.let { m ->
            val pct = m.groupValues[1].toIntOrNull() ?: 50
            val ok = DeviceController.setBrightnessPercent(context, pct)
            return SkillExecutionResult(
                true,
                if (ok) "Brightness $pct% set kar diya." else "Write Settings/Root permission needed for brightness."
            )
        }

        // 6. Connectivity & Settings
        when (q) {
            "wifi", "wifi settings", "wifi kholo" -> {
                DeviceController.openWifiSettings(context)
                return SkillExecutionResult(true, "Wi-Fi settings khol diya.")
            }
            "bluetooth", "bluetooth settings", "bluetooth kholo" -> {
                DeviceController.openBluetoothSettings(context)
                return SkillExecutionResult(true, "Bluetooth settings khol diya.")
            }
            "settings", "settings kholo" -> {
                DeviceController.openSystemSettings(context)
                return SkillExecutionResult(true, "Settings khol diya.")
            }
            "notifications", "missed notifications", "what notifications did i miss", "notifications padho" -> {
                val summary = VisionNotificationService.instance?.getSummaryText()
                    ?: "Notification Access OFF hai. Dashboard se enable karein."
                return SkillExecutionResult(true, summary, summary.take(220))
            }
            "clipboard", "read clipboard" -> {
                val clip = DeviceController.getClipboardText(context)
                return SkillExecutionResult(true, if (clip.isNotBlank()) "Clipboard: $clip" else "Clipboard is empty.")
            }
            "home" -> {
                val ok = VisionAccessibilityService.instance?.pressHome() ?: false
                return SkillExecutionResult(true, if (ok) "Home screen." else "Accessibility service OFF hai.")
            }
            "back" -> {
                val ok = VisionAccessibilityService.instance?.pressBack() ?: false
                return SkillExecutionResult(true, if (ok) "Back." else "Accessibility service OFF hai.")
            }
        }

        // 7. Timers & Alarms
        Regex("(?:timer\\s*(?:for)?\\s*(\\d+)\\s*(sec|second|seconds|min|minute|minutes|hr|hour|hours)|(\\d+)\\s*(sec|min|minute|hour)\\s*(?:ka)?\\s*timer)").find(q)?.let { m ->
            val n = m.groupValues[1].ifEmpty { m.groupValues[3] }.toIntOrNull() ?: return@let
            val u = m.groupValues[2].ifEmpty { m.groupValues[4] }
            val secs = when {
                u.startsWith("h") -> n * 3600
                u.startsWith("m") -> n * 60
                else -> n
            }
            val ok = DeviceController.setTimer(context, secs, "$n $u timer")
            return SkillExecutionResult(true, if (ok) "$n $u ka timer set kar diya." else "Timer app unavailable.")
        }
        Regex("alarm\\s*(?:at|set)?\\s*(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?").find(q)?.let { m ->
            var h = m.groupValues[1].toIntOrNull() ?: return@let
            val min = m.groupValues[2].toIntOrNull() ?: 0
            val ampm = m.groupValues[3]
            if (ampm == "pm" && h < 12) h += 12
            if (ampm == "am" && h == 12) h = 0
            val ok = DeviceController.setAlarm(context, h, min)
            return SkillExecutionResult(
                true,
                if (ok) String.format(Locale.US, "Alarm %02d:%02d ke liye set.", h, min) else "Alarm app unavailable."
            )
        }

        // 8. Calendar quick event
        Regex("^(?:calendar|event|schedule)\\s+(.+)$").find(original)?.let { m ->
            val title = m.groupValues[1].trim()
            val start = Calendar.getInstance().apply { add(Calendar.HOUR_OF_DAY, 1) }.timeInMillis
            val ok = DeviceController.createCalendarEvent(context, title, start, start + 3_600_000L)
            return SkillExecutionResult(true, if (ok) "Calendar event composer opened: $title" else "Calendar app unavailable.")
        }

        // 9. Call / Dialer & SMS
        Regex("^(?:call|dial)\\s+([+\\d\\s-]{3,})$").find(q)?.let { m ->
            val ok = DeviceController.openDialer(context, m.groupValues[1])
            return SkillExecutionResult(true, if (ok) "Dialer opened for ${m.groupValues[1]}." else "Invalid number.")
        }
        Regex("^(?:sms|text)\\s+([+\\d]{3,})\\s+(.+)$").find(original)?.let { m ->
            val ok = DeviceController.composeSms(context, m.groupValues[1], m.groupValues[2])
            return SkillExecutionResult(true, if (ok) "SMS composer opened." else "SMS app unavailable.")
        }

        // 10. Local semantic file search
        if (q.startsWith("find ") || q.startsWith("search file") || q.contains("dhoondo") || q.contains("dhundo")) {
            val fileQuery = original
                .replaceFirst(Regex("(?i)^(find|search\\s+files?)\\s+"), "")
                .replace(Regex("(?i)\\b(dhoondo|dhundo)\\b"), "")
                .trim()
            if (fileQuery.isNotEmpty()) {
                val results = LocalFileSearch.search(context, fileQuery)
                val summary = LocalFileSearch.formatSummary(results, fileQuery)
                return SkillExecutionResult(
                    true,
                    summary,
                    if (results.isNotEmpty()) "Found ${results.size} files matching $fileQuery." else "No files found for $fileQuery."
                )
            }
        }

        // 11. App launcher ("open YouTube")
        Regex("^(?:open|launch)\\s+([a-zA-Z0-9 ._-]{2,30})$").find(original)?.let { m ->
            val app = m.groupValues[1].trim()
            if (!app.contains("and", ignoreCase = true) && !app.contains("aur", ignoreCase = true)) {
                val ok = DeviceController.launchApp(context, app)
                return SkillExecutionResult(true, if (ok) "Opened $app." else "App '$app' not found.")
            }
        }

        // 12. Memory save ("remember ...")
        Regex("^(?:remember|yaad rakho)\\s+(.+)$", RegexOption.IGNORE_CASE).find(original)?.let { m ->
            val saved = VisionMemory.saveFact(context, m.groupValues[1])
            return SkillExecutionResult(
                true,
                if (saved) "Saved to local memory." else "Blocked sensitive info (password/OTP/card) from memory."
            )
        }

        // 13. Offline math calculator
        val expr = q.removePrefix("calculate ").removePrefix("calc ").replace("x", "*").trim()
        if (Regex("^[0-9+\\-*/().\\s]+$").matches(expr) && Regex("[+\\-*/]").containsMatchIn(expr)) {
            evalMath(expr)?.let { v ->
                val out = if (v % 1.0 == 0.0) v.toLong().toString() else String.format(Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
                return SkillExecutionResult(true, "$expr = $out", "Answer is $out")
            }
        }

        return null
    }

    private fun executeDeclarativeStep(context: Context, step: SkillActionStep): String = when (step.action) {
        "torch_on" -> if (DeviceController.toggleTorch(context, true)) "torch ON" else "torch failed"
        "torch_off" -> if (DeviceController.toggleTorch(context, false)) "torch OFF" else "torch failed"
        "set_volume" -> "vol ${DeviceController.setVolumePercent(context, step.target.toIntOrNull() ?: 50)}%"
        "volume_up" -> { DeviceController.adjustVolume(context, true); "vol+" }
        "volume_down" -> { DeviceController.adjustVolume(context, false); "vol-" }
        "brightness" -> if (DeviceController.setBrightnessPercent(context, step.target.toIntOrNull() ?: 50)) "brightness set" else "brightness skipped"
        "wifi_settings" -> { DeviceController.openWifiSettings(context); "wifi" }
        "bluetooth_settings" -> { DeviceController.openBluetoothSettings(context); "bluetooth" }
        "open_app" -> if (DeviceController.launchApp(context, step.target)) "opened ${step.target}" else "missing ${step.target}"
        "media_control" -> { DeviceController.mediaControl(context, step.target); "media ${step.target}" }
        "back" -> { VisionAccessibilityService.instance?.pressBack(); "back" }
        "home" -> { VisionAccessibilityService.instance?.pressHome(); "home" }
        "recents" -> { VisionAccessibilityService.instance?.pressRecents(); "recents" }
        "notifications" -> { VisionAccessibilityService.instance?.openNotifications(); "notifications" }
        "set_timer" -> { DeviceController.setTimer(context, step.target.toIntOrNull() ?: 60); "timer" }
        "search_files" -> {
            val results = LocalFileSearch.search(context, step.target)
            LocalFileSearch.formatSummary(results, step.target)
        }
        else -> step.action
    }

    private fun evalMath(expr: String): Double? = try {
        object {
            var pos = -1
            var ch = 0
            fun nextChar() { ch = if (++pos < expr.length) expr[pos].code else -1 }
            fun eat(c: Int): Boolean {
                while (ch == ' '.code) nextChar()
                if (ch == c) { nextChar(); return true }
                return false
            }
            fun parse(): Double {
                nextChar()
                val v = expr()
                if (pos < expr.length) error("bad")
                return v
            }
            fun expr(): Double {
                var v = term()
                while (true) {
                    v = when {
                        eat('+'.code) -> v + term()
                        eat('-'.code) -> v - term()
                        else -> return v
                    }
                }
            }
            fun term(): Double {
                var v = factor()
                while (true) {
                    v = when {
                        eat('*'.code) -> v * factor()
                        eat('/'.code) -> v / factor()
                        else -> return v
                    }
                }
            }
            fun factor(): Double {
                if (eat('+'.code)) return factor()
                if (eat('-'.code)) return -factor()
                val start = pos
                val v = when {
                    eat('('.code) -> expr().also { eat(')'.code) }
                    ch in '0'.code..'9'.code || ch == '.'.code -> {
                        while (ch in '0'.code..'9'.code || ch == '.'.code) nextChar()
                        expr.substring(start, pos).toDouble()
                    }
                    else -> error("bad")
                }
                return v
            }
        }.parse().takeIf { it.isFinite() }
    } catch (_: Exception) {
        null
    }
}
