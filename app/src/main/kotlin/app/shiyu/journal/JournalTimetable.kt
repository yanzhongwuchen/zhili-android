package app.shiyu.journal

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import app.van.timetable.data.JournalLink
import app.van.timetable.domain.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.time.*
import java.time.temporal.TemporalAdjusters

/** A confirmed archive card is an input to the timetable. Timetable-only edits own
 * recurrence exceptions, extra sessions, notes by week, holidays and import history. */
class JournalTimetable(private val app: Shiyu) {
    internal val transferLock = Mutex()
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val main = Handler(Looper.getMainLooper())
    private val alarmOwners = app.getSharedPreferences("timetable-links", 0)
    @Volatile private var state: Pair<List<Schedule>, Preferences>? = null
    @Volatile private var targets: Map<Long, String> = emptyMap()
    @Volatile private var problem = ""

    fun start() {
        app.scope.launch {
            app.schedulePreferences.collect {
                state = it
                refreshHome()
            }
        }
        app.scope.launch {
            for (ignored in requests) {
                try {
                    transferLock.withLock { if (!app.restoring) synchronize() }
                    problem = ""
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    problem = e.localizedMessage ?: "课程接入失败"
                    Log.e("JournalTimetable", "Unable to update timetable", e)
                }
                refreshHome()
            }
        }
        changed()
    }

    private fun refreshHome() { main.post { app.observer?.run(); BoardWidget.refresh(app) } }
    fun changed() { requests.trySend(Unit) }
    fun ownsAlarm(id: Long) = alarmOwners.contains(id.toString())
    private fun key(id: Long) = "zhili-course-" + id
    private fun archiveInput(i: Ledger.Item): JSONObject {
        val m = Organizer.`object`(i.metadata)
        return JSONObject().put("name", i.title).put("note", i.detail).put("day", m.optInt("weekday",1))
            .put("from", m.optInt("firstWeek",1)).put("to", m.optInt("lastWeek",16))
            .put("parity", m.optString("parity","all")).put("clock",m.optString("clock"))
            .put("period",m.optInt("period",1)).put("periodEnd",m.optInt("periodEnd",m.optInt("period",1)))
            .put("place",m.optString("location")).put("teacher",m.optString("teacher"))
            .put("advance",m.optInt("advance",0))
    }

    private suspend fun synchronize() {
        val store = app.store
        val inputs = app.db.list("kind='course' AND done=0").associate { it.id to archiveInput(it) }
        val prefs = store.prefs()
        val monday = LocalDate.parse(app.org.options().getString("semester"))
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        var activate: String? = null
        val committed = store.journalTransaction { dao ->
            val links = dao.journalLinks().associateBy { it.item }.toMutableMap()
            for ((id, link) in links.toMap()) {
                if (id in inputs) continue
                store.find(link.target)?.let { s ->
                    val courseId = key(id)
                    val removed = s.sessions.filter { it.courseId == courseId }.map { it.id }.toSet()
                    if (s.courses.any { it.id == courseId }) store.save(s.copy(
                        courses = s.courses.filter { it.id != courseId }.map { if (it.parentCourseId == courseId) it.copy(parentCourseId=null) else it },
                        sessions = s.sessions.filter { it.id !in removed },
                        sessionOverrides = s.sessionOverrides.filter { it.sessionId !in removed }))
                }
                dao.forgetLink(id)
                links.remove(id)
            }
            for ((id, input) in inputs) {
                val link = links[id]
                if (link?.input == input.toString()) continue
                val target = link?.target ?: prefs.activeScheduleId ?: "zhili-archive"
                var schedule = store.find(target)
                // A native deletion or full backup restore takes precedence over an old archive card.
                if (link != null && (schedule == null || schedule.courses.none { it.id == key(id) })) continue
                if (schedule == null) {
                    schedule = Schedule(id=target, name="我的课表", week1Monday=monday.toString(),
                        zone=ZoneId.systemDefault().id, source="智理归档")
                }
                if (prefs.activeScheduleId == null) activate = target
                val updated = merge(schedule, id, input, link?.let { JSONObject(it.input) })
                store.save(updated)
                val receipt = JournalLink(id, target, input.toString())
                dao.putLink(receipt)
                links[id] = receipt
            }
            links.mapValues { it.value.target }
        }
        // Also finish activation if the application stopped between the two stores on first import.
        val initial = activate ?: if (!alarmOwners.contains("initialized") && prefs.activeScheduleId==null)
            committed.values.firstOrNull() else null
        if (initial != null) store.updatePreferences {
            if (it.activeScheduleId != null) it else it.copy(activeScheduleId=initial,
                reminders=it.reminders || (!alarmOwners.contains("initialized") && inputs.values.any { row -> row.getString("clock").isNotEmpty() }))
        }
        val edit = alarmOwners.edit()
        for (old in alarmOwners.all.keys.filter { it.toLongOrNull() != null && it.toLong() !in committed }) edit.remove(old)
        for (id in committed.keys) {
            if (!ownsAlarm(id)) { Bells.cancel(app, id); edit.putBoolean(id.toString(), true) }
        }
        if (committed.isNotEmpty()) edit.putBoolean("initialized",true)
        edit.apply()
        targets = committed
    }

    private fun merge(s: Schedule, id: Long, row: JSONObject, before: JSONObject?): Schedule {
        val courseId = key(id)
        fun changed(vararg fields: String) = before == null || fields.any { row.opt(it) != before.opt(it) }
        val existing = s.courses.find { it.id == courseId } ?: Course(id=courseId, name=row.getString("name"),
            color=(id % 12).toInt(), reminder=row.getString("clock").isNotBlank())
        val c = existing.copy(name=if (changed("name")) row.getString("name") else existing.name,
            note=if (changed("note")) row.getString("note") else existing.note,
            leadMinutes=if (changed("advance")) row.getInt("advance").coerceIn(0,1440) else existing.leadMinutes,
            reminder=if (changed("clock")) row.getString("clock").isNotBlank() else existing.reminder)
        val sid = courseId + "-session"
        val old = s.sessions.find { it.id == sid }
        if (before != null && old == null) return s.copy(courses=s.courses.map { if(it.id==courseId)c else it })
        val base = old ?: CourseSession(id=sid,courseId=courseId)
        val first = row.getInt("from").coerceIn(1,53)
        val last = row.getInt("to").coerceIn(first,53)
        val weeks = (first..last).filter { w -> when(row.getString("parity")) {
            "odd" -> w%2==1; "even" -> w%2==0; else -> true
        }}.toSet()
        val a = row.getInt("period").coerceIn(1,24)
        val b = row.getInt("periodEnd").coerceIn(a,24)
        val explicit = row.getString("clock").takeIf { it.isNotBlank() }?.let(LocalTime::parse)
        val sections = s.routines.firstOrNull()?.sections.orEmpty()
        val sectionMode = s.routines.isNotEmpty() && s.routines.all { it.sections.size >= b }
        val mode = when {
            weeks.isEmpty() -> TimeMode.UNTIMED
            explicit != null && (!sectionMode || LocalTime.parse(sections[a-1].start) != explicit) -> TimeMode.CLOCK
            sectionMode -> TimeMode.SECTIONS
            else -> TimeMode.UNTIMED
        }
        val duration = if (sectionMode) Duration.between(LocalTime.parse(sections[a-1].start), LocalTime.parse(sections[b-1].end)).toMinutes() else 45L
        val end = explicit?.let { LocalTime.ofSecondOfDay((it.toSecondOfDay()+duration*60).coerceAtMost(86399L)) }
        val timing = changed("period","periodEnd","clock","from","to","parity")
        val session = base.copy(day=if(changed("day")) row.getInt("day").coerceIn(1,7) else base.day,
            weeks=if(changed("from","to","parity")) weeks.ifEmpty { setOf(first) } else base.weeks,
            mode=if(timing)mode else base.mode,
            startSection=if(timing)a else base.startSection, endSection=if(timing)b else base.endSection,
            start=if(timing && explicit!=null)explicit.toString() else base.start,
            end=if(timing && end!=null)end.toString() else base.end,
            teacher=if(changed("teacher"))row.getString("teacher") else base.teacher,
            place=if(changed("place"))row.getString("place") else base.place)
        return s.copy(courses=s.courses.filterNot { it.id==courseId }+c,
            sessions=s.sessions.filterNot { it.id==sid }+session, maxWeeks=maxOf(s.maxWeeks,session.weeks.maxOrNull()?:1))
    }

    @JvmOverloads fun overview(date: String, days: Int, scheduleId: String = "", week: JSONObject? = null): JSONObject {
        val (all,prefs) = state ?: return JSONObject().put("ready",false)
        val s = all.find { it.id==scheduleId.ifBlank { prefs.activeScheduleId.orEmpty() } }
        val out = JSONObject().put("ready",true).put("error",problem)
        if (s==null) return out.put("missingSchedule", scheduleId.isNotBlank() && problem.isBlank())
        val from = LocalDate.parse(date)
        val rows = JSONArray()
        val occupied = mutableListOf<Pair<LocalTime, LocalTime>>()
        val visibleDays = week?.optInt("days", 7) ?: 7
        repeat(days.coerceIn(1,7)) { n ->
            val day = from.plusDays(n.toLong())
            val routine=CourseEngine.routine(s,day).sections
            for (o in CourseEngine.resolveDay(s,day,prefs.globalDayOverrides)) {
                if (week != null && n < visibleDays) occupied.add(o.start to o.end)
                rows.put(JSONObject().put("nativeCourse",o.course.id).put("session",o.session.id)
                    .put("date",day.toString()).put("originalDate",CourseEngine.originalDate(o))
                    .put("schedule",s.id).put("title",o.course.name).put("kind","course")
                    .put("tone",Math.floorMod(o.course.color,6)).put("location",o.place).put("teacher",o.session.teacher)
                    .put("clock",o.start.toString()).put("endClock",o.end.toString())
                    .put("separateTime",routine.getOrNull(o.session.startSection-1)?.start != o.start.toString() ||
                        routine.getOrNull(o.session.endSection-1)?.end != o.end.toString())
                    .put("period",o.session.startSection).put("periodEnd",o.session.endSection))
            }
        }
        if (week != null) {
            val additional = week.optJSONArray("occupied") ?: JSONArray()
            for (i in 0 until additional.length()) {
                val pair = additional.getJSONArray(i)
                val start = pair.getInt(0).coerceIn(0, 86399)
                val end = pair.getInt(1).coerceIn(start + 1, 86400)
                occupied.add(LocalTime.ofSecondOfDay(start.toLong()) to
                    if (end == 86400) LocalTime.MAX else LocalTime.ofSecondOfDay(end.toLong()))
            }
            val sections = CourseEngine.routine(s, from).sections
            val compact = prefs.showCourseGaps?.not() ?: GridTimeline.canCollapseGaps(s, prefs.globalDayOverrides)
            val axis = if (compact) GridTimeline.compact(sections, occupied) else GridTimeline.create(
                sections, 0.42f, { minutes -> if (minutes < 20) 0.05f else (0.42f * minutes / 60).coerceIn(0.2f, 0.9f) },
                occupied, edgeGapUnits = 0.05f
            )
            val labels = sections.associate { it.number to it.label.ifBlank { it.number.toString() } }
            out.put("bands", JSONArray(axis.bands.map { band ->
                JSONObject().put("start", band.start.toSecondOfDay())
                    .put("end", if (band.end == LocalTime.MAX) 86400 else band.end.toSecondOfDay())
                    .put("units", band.units.toDouble()).put("number", band.section)
                    .put("label", labels[band.section])
            }))
        }
        return out.put("id",s.id).put("name",s.name).put("semester",s.week1Monday)
            .put("sections",JSONArray(CourseEngine.routine(s,from).sections.map { it.start })).put("rows",rows)
    }

    // Called on the conversation worker. A cold launch may precede the first Room emission.
    private fun activeForChat(): Pair<Schedule,Preferences>? {
        val (all,prefs)=state ?: runBlocking { withTimeoutOrNull(2000) { app.schedulePreferences.first() } } ?: return null
        return all.firstOrNull { it.id==prefs.activeScheduleId }?.let { it to prefs }
    }

    fun localSectionAnswer(input: String,at: Long): String? {
        if(input.length>120 || !ScheduleLanguage.singleTimeQuestion(input))return null
        val range=ScheduleLanguage.sections(input) ?: return null
        val s=activeForChat()?.first ?: return "暂时读不到当前课表。请在「日程 → 课程工具」选好课表并检查节次作息，再问我。"
        val today=Instant.ofEpochMilli(at).atZone(ZoneId.of(s.zone)).toLocalDate()
        val groups=ScheduleLanguage.dates(input,today,1).groupBy { date ->
            ScheduleLanguage.timeRange(CourseEngine.routine(s,date),range) ?: "作息表未设置这些节次"
        }
        if(groups.isEmpty())return "请核对日期，我需要有效日期才能查询那天的节次作息。"
        val label=if(range.first==range.last)"第${range.first}节" else "第${range.first}至${range.last}节"
        return "按「${s.name}」的作息，"+groups.entries.joinToString("；") { (time,dates) ->
            dates.joinToString("、") { if(it==today)"今天" else it.toString() }+"的"+label+"是 "+time
        }+"。"
    }

    data class ChatContext(val sources: List<String>,val sectionTimes: String,val dateRange: String) {
        fun summary(budget: Int): String {
            val heading=if(dateRange.isEmpty()) "" else "查询日期：$dateRange\n"
            if(budget<=heading.length)return ModelContext.excerpt(heading,budget)
            val parts=sources.filter(String::isNotBlank)
            var room=budget-heading.length-parts.size
            if(room<0)return heading
            val bounds=IntArray(parts.size)
            // Share space among the enabled sources, returning unused space to longer sections.
            for((rank,i) in parts.indices.sortedBy { parts[it].length }.withIndex()){
                bounds[i]=minOf(parts[i].length,room/(parts.size-rank))
                room-=bounds[i]
            }
            return heading+parts.indices.joinToString("\n") { ModelContext.excerpt(parts[it],bounds[it]) }
        }
    }

    fun chatContext(input: String,at: Long): ChatContext {
        val instant=Instant.ofEpochMilli(at)
        val zone=ZoneId.systemDefault()
        val dates=ScheduleLanguage.dates(input,instant.atZone(zone).toLocalDate())
        if(dates.isEmpty())return ChatContext(listOf("日期无法识别，请核对日期后再查。"),"","")
        val active=activeForChat()
        val requested=ScheduleLanguage.sections(input)
        var sectionTimes=""
        val courses=if(active==null) "未读取到当前课表，不能确定节次时间或课程。" else {
            val (s,prefs)=active
            val days=ScheduleLanguage.dates(input,instant.atZone(ZoneId.of(s.zone)).toLocalDate())
            if(requested!=null)sectionTimes=days.joinToString("\n") { day ->
                val times=ScheduleLanguage.timeRange(CourseEngine.routine(s,day),requested) ?: "未设置"
                "$day 第${requested.first}至${requested.last}节 $times（${s.zone}）"
            }
            courseFacts(s,prefs.globalDayOverrides,days,requested)
        }
        val sources=buildList {
            if(sectionTimes.isNotEmpty())add("所问节次\n"+sectionTimes)
            add(courses)
            add(journalAgenda(app.db,dates,zone))
            if(app.org.options().optBoolean("modelCalendar"))add(PhoneCalendar.summary(app,dates,zone))
            add(PublicHolidays.nationalNotes(dates))
        }
        return ChatContext(sources,sectionTimes,ScheduleLanguage.dateLabel(dates))
    }

    class WidgetLine(val due: Long, val title: String)
    fun widgetLines(now: Long, until: Long): List<WidgetLine> {
        val (all,prefs)=state ?: return emptyList()
        val s=all.find { it.id==prefs.activeScheduleId } ?: return emptyList()
        if(!prefs.reminders)return emptyList()
        val zone=ZoneId.of(s.zone)
        return ReminderPlan.upcoming(s,Instant.ofEpochMilli(now).atZone(zone).toLocalDate(),zone,
            prefs.leadMinutes,3,prefs.globalDayOverrides).map { WidgetLine(it.at.toEpochMilli(),it.occurrence.course.name) }
            .filter { it.due in now until until }
    }

    fun launch(activity: Home, args: JSONObject) {
        val intent=Intent(activity,ScheduleActivity::class.java)
        for (k in listOf("scheduleId","courseId","sessionId","date","originalDate","route"))
            if(args.optString(k).isNotBlank())intent.putExtra(k,args.getString(k))
        val archiveId=args.optLong("item")
        if(archiveId!=0L)targets[archiveId]?.let { intent.putExtra("scheduleId",it).putExtra("courseId",key(archiveId)) }
        if(!intent.hasExtra("courseId"))intent.putExtra("openTimetable",true)
        activity.startActivity(intent)
    }
}
