package com.vision.ai.daily

import java.util.Calendar

/** Hindi / Hinglish / English everyday commands. Ported from ITACHI (MIT) Mind/Daily.cs. Pure Kotlin. */
sealed class DailyCommand {
    object Stop : DailyCommand()
    data class Remind(val atMillis: Long, val text: String) : DailyCommand()
    object RemindNeedsTime : DailyCommand()
    object ListReminders : DailyCommand()
    object CancelReminders : DailyCommand()
    data class AddTask(val title: String) : DailyCommand()
    object ListTasks : DailyCommand()
    data class DoneTask(val number: Int) : DailyCommand()
}

object DailyParser {
    private val numbers = mapOf(
        "half an" to 0.5, "half a" to 0.5, "half" to 0.5, "a" to 1.0, "an" to 1.0, "one" to 1.0, "two" to 2.0,
        "three" to 3.0, "four" to 4.0, "five" to 5.0, "ten" to 10.0, "fifteen" to 15.0, "twenty" to 20.0,
        "thirty" to 30.0, "ek" to 1.0, "do" to 2.0, "teen" to 3.0, "char" to 4.0, "paanch" to 5.0, "panch" to 5.0,
        "das" to 10.0, "pandrah" to 15.0, "bees" to 20.0, "tees" to 30.0, "aadha" to 0.5, "aadhe" to 0.5,
        "एक" to 1.0, "दो" to 2.0, "तीन" to 3.0, "चार" to 4.0, "पाँच" to 5.0, "पांच" to 5.0, "दस" to 10.0,
        "पंद्रह" to 15.0, "बीस" to 20.0, "तीस" to 30.0, "आधा" to 0.5, "आधे" to 0.5
    )
    private const val START = "(?<![\\p{L}\\p{M}\\p{N}])"
    private const val END = "(?![\\p{L}\\p{M}\\p{N}])"
    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    private val duration = rx(
        START + "(?:(?:in|after)\\s+)?(\\d+(?:\\.\\d+)?|" +
            numbers.keys.sortedByDescending { it.length }.joinToString("|") +
            ")[\\s-]*(seconds?|secs?|minutes?|mins?|minat|hours?|hrs?|ghante|ghanta|सेकंड|मिनट|घंटे|घंटा)" + END +
            "(?:\\s+(?:baad|mein|me|later|from now|में|बाद)$END)?"
    )
    private val clock = rx(
        START + "(?:(kal|tomorrow|कल)\\s+)?(?:(subah|सुबह|morning|shaam|sham|शाम|evening|raat|रात|night|dopahar|दोपहर)\\s+)?" +
            "(?:at\\s+(\\d{1,2})(?::(\\d\\d))?\\s*(am|pm)?|(\\d{1,2})(?::(\\d\\d))?\\s*(am|pm|baje|बजे))" + END
    )
    private val tomorrow = rx(START + "(kal|tomorrow|कल)" + END)
    private val remindWords = rx("remind me( to)?|set (a )?reminder( to| for)?|(mujhe |मुझे )?(yaad|याद) (dila|दिला)[\\p{L}\\p{M}]*( dena| do| देना| दो)?")

    private val leading = rx("^((mujhe|मुझे|and|aur|और|to) )+")

    private val stop = rx("^(stop|stop it|stop everything|abort|cancel everything|ruko|ruk jao|ruk ja|bas|bas karo|रुको|रुक जाओ|बस|बस करो)[.!।]*$")
    private val listReminders = rx("^(show |list |mere |मेरे )?(my )?(reminders?|रिमाइंडर)( dikhao| batao| दिखाओ| बताओ)?[.?]*$")
    private val cancelReminders = rx("^(cancel|delete|clear) (all )?(my )?reminders?[.!]*$|^(saare |sab )?reminders? (cancel|hatao|delete)( karo| kar do| do)?[.!]*$")
    private val addTask = rx("^(?:add (?:a )?task|new task|task add(?: karo| kar do)?|task likho)\\s*[:\\-]?\\s+(.+)$")
    private val listTasks = rx("^(show |list |mere )?(my |aaj ke )?(tasks?|to-?do( list)?)( dikhao| batao)?[.?]*$|^(aaj|आज) (mujhe |मुझे )?(kya|kya kya|क्या|क्या क्या) (karna|करना) (hai|है)[.?]*$|^what('s| is) my plan( today)?[.?]*$")
    private val doneTask = rx("^(?:task (\\d+) (?:done|ho gaya|khatam|complete)|(?:done|complete|finish) task (\\d+))[.!]*$")

    fun parse(raw: String, now: Long = System.currentTimeMillis()): DailyCommand? {
        val text = raw.trim()
        if (stop.matches(text)) return DailyCommand.Stop
        if (cancelReminders.matches(text)) return DailyCommand.CancelReminders
        if (listReminders.matches(text)) return DailyCommand.ListReminders
        if (listTasks.containsMatchIn(text)) return DailyCommand.ListTasks
        doneTask.find(text)?.let { m ->
            val n = m.groupValues[1].ifEmpty { m.groupValues[2] }.toIntOrNull() ?: return null
            return DailyCommand.DoneTask(n)
        }
        addTask.find(text)?.let { return DailyCommand.AddTask(it.groupValues[1].trim()) }
        return if (remindWords.containsMatchIn(text)) reminder(text, now) else null
    }

    private fun reminder(text: String, now: Long): DailyCommand {
        var rest = text
        var at: Long? = null
        val spans = duration.findAll(text).toList()
        if (spans.isNotEmpty()) {
            var ms = 0.0
            for (m in spans) {
                val n = m.groupValues[1].toDoubleOrNull() ?: numbers[m.groupValues[1].lowercase()] ?: continue
                val u = m.groupValues[2].lowercase()
                val unit = if (u.startsWith("s") || u.startsWith("से")) 1000 else if (u.startsWith("m") || u.startsWith("म")) 60_000 else 3_600_000
                ms += n * unit
                rest = rest.replace(m.value, " ")
            }
            if (ms > 0) at = now + ms.toLong()
        } else clock.find(text)?.let { m ->
            val g = m.groupValues
            val hour = g[3].ifEmpty { g[6] }.toInt()
            val minute = g[4].ifEmpty { g[7] }.toIntOrNull() ?: 0
            if (hour > 23 || minute > 59) return DailyCommand.RemindNeedsTime
            val part = g[2].lowercase()
            val half = g[5].ifEmpty { g[8] }.lowercase().let {
                when {
                    it == "am" || part in setOf("subah", "सुबह", "morning") -> "am"
                    it == "pm" || part.isNotEmpty() -> "pm"
                    else -> ""
                }
            }
            var h = hour
            if (half == "pm" && h < 12) h += 12
            if (half == "am" && h == 12) h = 0
            if (part in setOf("raat", "रात", "night") && hour == 12) h = 0
            val c = Calendar.getInstance().apply {
                timeInMillis = now
                set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            if (tomorrow.containsMatchIn(text)) c.add(Calendar.DAY_OF_YEAR, 1)
            else {
                // A bare "5 baje" means the next time the clock shows 5.
                val step = if (half.isEmpty() && hour in 1..12) 12 else 24
                while (c.timeInMillis <= now) c.add(Calendar.HOUR_OF_DAY, step)
            }
            at = c.timeInMillis
            rest = rest.replace(m.value, " ")
        }
        val time = at ?: return DailyCommand.RemindNeedsTime
        val what = tomorrow.replace(remindWords.replace(rest, " "), " ")
            .replace(Regex("\\s+"), " ").trim(' ', ',', '.', '।')
            .replace(leading, "")
        return DailyCommand.Remind(time, what.ifEmpty { "Reminder" })
    }
}
