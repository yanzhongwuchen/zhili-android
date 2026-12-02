// SPDX-License-Identifier: GPL-3.0-only
package app.van.timetable.ai

import app.shiyu.journal.ScheduleNotices
import android.app.*
import android.content.*
import android.net.Uri
import android.os.Build
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher

internal data class NoticeAlarm(val kind: String, val title: String, val details: String, val place: String,
                               val due: Long, val at: Long, val zone: String,
                               val id: String = UUID.nameUUIDFromBytes(listOf(kind, title, place, due.toString()).joinToString("\u0000").toByteArray()).toString(),
                               val dateOnly: String = "") {
    fun json(): String = JSONObject().put("kind", kind).put("title", title).put("details", details).put("place", place)
        .put("due", due).put("at", at).put("zone", zone).toString()
    companion object {
        fun parse(id: String, s: String) = JSONObject(s).run { NoticeAlarm(getString("kind"), getString("title"),
            getString("details"), getString("place"), getLong("due"), getLong("at"), getString("zone"), id) }
    }
}

internal object NoticeAlarms {
    private val worker = Executors.newSingleThreadExecutor()
    val dispatcher = worker.asCoroutineDispatcher()

    fun onOpen(context: Context) {
        val app = context.applicationContext
        worker.execute { migrate(app) }
    }

    fun dispatchBroadcast(context: Context, pending: BroadcastReceiver.PendingResult) {
        worker.execute { try { migrate(context) } finally { pending.finish() } }
    }

    private fun migrate(context: Context) {
        val prefs = context.getSharedPreferences("notice_alarms", Context.MODE_PRIVATE)
        for ((id, raw) in prefs.all) {
            if (raw !is String) continue
            try {
                val notice = NoticeAlarm.parse(id, raw)
                ScheduleNotices.save(context, notice, migrating = true)
                val intent = Intent(context, NoticeAlarmReceiver::class.java)
                    .setAction("app.van.timetable.ai.NOTICE_DUE").setData(Uri.parse("vanai://reminders/$id"))
                PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
                    ?.let { context.getSystemService(AlarmManager::class.java).cancel(it) }
                prefs.edit().remove(id).commit()
            } catch (e: Exception) {
                android.util.Log.e("Zhili", "课程提醒迁移未完成", e)
            }
        }
    }
}

class NoticeAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) =
        NoticeAlarms.dispatchBroadcast(context.applicationContext, goAsync())
}
