package com.vision.ai.daily

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.vision.ai.R
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Saved tasks and reminders. */
object DailyCommands {
    private const val PREF = "vision_daily"
    private const val CHANNEL = "vision_reminders"

    private fun prefs(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    private fun load(c: Context, key: String) = JSONArray(prefs(c).getString(key, "[]"))
    private fun save(c: Context, key: String, a: JSONArray) = prefs(c).edit().putString(key, a.toString()).apply()
    private fun items(a: JSONArray) = (0 until a.length()).map { a.getJSONObject(it) }
    private fun time(t: Long) = SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()).format(Date(t))

    /** Returns the reply to show and speak. Stop is handled by the caller. */
    fun run(c: Context, cmd: DailyCommand): String = when (cmd) {
        is DailyCommand.Stop -> "Ruk gaya."
        is DailyCommand.RemindNeedsTime -> "Kab yaad dilau? Jaise: 20 minute baad yaad dilana."
        is DailyCommand.Remind -> {
            val r = JSONObject().put("id", (System.currentTimeMillis() % Int.MAX_VALUE).toInt())
                .put("at", cmd.atMillis).put("text", cmd.text)
            save(c, "reminders", load(c, "reminders").put(r))
            schedule(c, r)
            "Theek hai, ${time(cmd.atMillis)} ko yaad dilaunga: ${cmd.text}"
        }
        is DailyCommand.ListReminders -> items(load(c, "reminders")).sortedBy { it.getLong("at") }
            .joinToString("\n") { "${time(it.getLong("at"))}: ${it.getString("text")}" }
            .ifEmpty { "Koi reminder nahi hai." }
        is DailyCommand.CancelReminders -> {
            val alarms = c.getSystemService(AlarmManager::class.java)
            items(load(c, "reminders")).forEach { alarms.cancel(pending(c, it.getInt("id"))) }
            save(c, "reminders", JSONArray())
            "Saare reminders cancel kar diye."
        }
        is DailyCommand.AddTask -> {
            save(c, "tasks", load(c, "tasks").put(JSONObject().put("title", cmd.title)))
            "Task add ho gaya: ${cmd.title}"
        }
        is DailyCommand.ListTasks -> items(load(c, "tasks"))
            .mapIndexed { i, t -> "${i + 1}. ${t.getString("title")}" }
            .joinToString("\n").ifEmpty { "Aaj koi task nahi hai." }
        is DailyCommand.DoneTask -> {
            val a = load(c, "tasks")
            if (cmd.number !in 1..a.length()) "Task ${cmd.number} nahi mila." else {
                val title = a.getJSONObject(cmd.number - 1).getString("title")
                a.remove(cmd.number - 1)
                save(c, "tasks", a)
                "Ho gaya: $title"
            }
        }
    }

    private fun pending(c: Context, id: Int): PendingIntent = PendingIntent.getBroadcast(
        c, id, Intent(c, ReminderReceiver::class.java).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun schedule(c: Context, r: JSONObject) {
        val alarms = c.getSystemService(AlarmManager::class.java)
        val at = r.getLong("at")
        val pi = pending(c, r.getInt("id"))
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms())
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    /** Alarms are lost on reboot. Overdue ones fire at once. */
    fun rescheduleAll(c: Context) = items(load(c, "reminders")).forEach { schedule(c, it) }

    fun deliver(c: Context, id: Int) {
        val all = items(load(c, "reminders"))
        val due = all.firstOrNull { it.getInt("id") == id } ?: return
        save(c, "reminders", JSONArray(all.filter { it.getInt("id") != id }))
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "VISION Reminders", NotificationManager.IMPORTANCE_HIGH))
        nm.notify(
            id,
            Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_vision_notif)
                .setContentTitle("Yaad dilana tha")
                .setContentText(due.getString("text"))
                .setAutoCancel(true)
                .build()
        )
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        DailyCommands.deliver(context, intent?.getIntExtra("id", 0) ?: return)
    }
}
