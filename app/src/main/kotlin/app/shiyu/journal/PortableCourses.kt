package app.shiyu.journal

import app.van.timetable.data.JournalLink
import app.van.timetable.data.ScheduleRecord
import app.van.timetable.domain.Backup
import app.van.timetable.domain.Codec
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Callable

internal object PortableCourses {
    @JvmStatic fun <T> exclusive(app: Shiyu, action: Callable<T>): T = runBlocking {
        app.timetable.transferLock.withLock { action.call() }
    }
    @JvmStatic fun snapshot(app: Shiyu): JSONObject = runBlocking {
        app.store.journalTransaction { dao ->
            val prefs = app.store.prefs().copy(keepLogin = false, wallpaperUri = "")
            val courses = Backup(schedules = app.store.all(), preferences = prefs)
            val links = JSONArray()
            dao.journalLinks().forEach { link ->
                links.put(JSONObject().put("item", link.item).put("target", link.target).put("input", JSONObject(link.input)))
            }
            JSONObject().put("backup", JSONObject(Codec.backup(courses))).put("links", links)
        }
    }
    private fun decode(data: JSONObject): Backup {
        val backup = Codec.restore(data.getJSONObject("backup").toString(), true)
        require(backup.scope == "full" && backup.preferences != null) { "缺少完整课表设置" }
        return backup
    }
    private fun links(data: JSONObject): List<JournalLink> {
        val rows = data.getJSONArray("links")
        return (0 until rows.length()).map { n ->
            val row = rows.getJSONObject(n)
            JournalLink(row.getLong("item"), row.getString("target"), row.getJSONObject("input").toString())
        }.also { list -> require(list.map { it.item }.distinct().size == list.size) { "课程关联重复" } }
    }
    @JvmStatic fun validate(data: JSONObject): Int {
        links(data)
        return decode(data).schedules.size
    }
    @JvmStatic fun apply(app: Shiyu, data: JSONObject) {
        val backup = decode(data)
        val receipts = links(data)
        runBlocking {
            app.store.journalTransaction { dao ->
                dao.clear()
                dao.journalLinks().forEach { dao.forgetLink(it.item) }
                backup.schedules.forEach { dao.put(ScheduleRecord(it.id, Codec.encode(it))) }
                receipts.forEach { dao.putLink(it) }
            }
            app.store.updatePreferences { backup.preferences!!.copy(keepLogin = false, wallpaperUri = "") }
        }
        val owners = app.getSharedPreferences("timetable-links",0).edit().clear().putBoolean("initialized",true)
        receipts.forEach { owners.putBoolean(it.item.toString(),true) }
        check(owners.commit()) { "无法保存课前提醒归属" }
    }
}
