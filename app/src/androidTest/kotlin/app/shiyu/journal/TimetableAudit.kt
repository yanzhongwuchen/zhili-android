package app.shiyu.journal

import android.content.Intent
import android.app.Notification
import android.app.NotificationManager
import app.van.timetable.system.Scheduler
import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.net.Uri
import java.io.File
import app.van.timetable.system.DocumentFiles
import app.van.timetable.domain.*
import app.van.timetable.system.Files
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.*
import java.time.temporal.TemporalAdjusters

object TimetableAudit {
    @JvmStatic fun withStyleSchedule(app: Shiyu, verify: Runnable) = runBlocking {
        val previous = app.store.prefs().activeScheduleId
        val monday = LocalDate.now(ZoneId.of(DEFAULT_ZONE)).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val titles = listOf("线性代数", "大学英语", "程序设计", "数据库原理", "实验物理")
        val courses = titles.mapIndexed { i, name -> Course(name = name, color = i, reminder = false) }
        val table = Schedule(name = "秋季学期", week1Monday = monday.toString(), courses = courses,
            sessions = courses.mapIndexed { i, c -> CourseSession(courseId = c.id, day = i + 1,
                startSection = 1 + i % 3 * 2, endSection = 2 + i % 3 * 2, place = "教学楼 ${201 + i}") })
        try {
            app.store.save(table)
            app.store.updatePreferences { it.copy(activeScheduleId = table.id) }
            verify.run()
        } finally {
            app.store.updatePreferences { it.copy(activeScheduleId = previous) }
            app.store.delete(table.id)
        }
    }

    @JvmStatic fun widgetTomorrow(app: Shiyu): String = runBlocking {
        val zone = app.store.active()?.zone ?: DEFAULT_ZONE
        LocalDate.now(ZoneId.of(zone)).plusDays(1).toString()
    }
    private suspend fun await(check: suspend () -> Boolean) {
        withTimeout(15000) { while(!check()) delay(100) }
    }

    private suspend fun checkImports(context: Context, test: Context, csv: String): Schedule {
        val folder=File(context.cacheDir,"exports").apply { mkdirs() }
        suspend fun load(suffix: String, write: (File)->Unit): app.van.timetable.system.ImportedFile {
            val file=File.createTempFile("course-audit-",suffix,folder)
            return try {
                write(file)
                DocumentFiles.read(context,Uri.parse("content://${context.packageName}.files/exports/${file.name}"))
            } finally { file.delete() }
        }
        val schedule=load(".csv"){ it.writeText(csv) }.backup!!.schedules.single()
        val excel=load(".xlsx"){ f-> test.assets.open("课程验收.xlsx").use { i->f.outputStream().use {i.copyTo(it)} } }
        check(excel.document!!.pages.any { p->"验收物理" in p.rawText })
        val legacyExcel=load(".xls"){ file->test.assets.open("legacy-course.xls").use { input->file.outputStream().use {input.copyTo(it)} } }
        check(legacyExcel.document!!.pages.any { "QA Algebra" in it.rawText }) { "binary XLS import" }
        val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.BLACK; textSize=64f }
        val pdf=load(".pdf"){ file ->
            val doc=PdfDocument()
            try {
                val page=doc.startPage(PdfDocument.PageInfo.Builder(1000,500,1).create())
                page.canvas.drawText("MATH 305",75f,140f,paint)
                doc.finishPage(page)
                file.outputStream().use { doc.writeTo(it) }
            } finally { doc.close() }
        }
        check(pdf.document!!.pages.any { "305" in it.rawText }) { "PDF dropped text" }
        val img=load(".png"){ file->
            val bitmap=Bitmap.createBitmap(1000,360,Bitmap.Config.ARGB_8888)
            try {
                val canvas=Canvas(bitmap);canvas.drawColor(Color.WHITE)
                canvas.drawText("MATH 305",75f,170f,paint)
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
            } finally { bitmap.recycle() }
        }
        check(img.document!!.pages.any { "305" in it.rawText }) { "offline OCR dropped text" }
        val png=Files.image(schedule,1,false,true)
        checkNotNull(BitmapFactory.decodeByteArray(png,0,png.size)).recycle()
        return schedule
    }

    private suspend fun alarmCheck(app: Shiyu) {
        check(Scheduler.allowed(app)) { "请先在专用模拟器授予通知权限" }
        val prefs=app.store.prefs()
        val zone=ZoneId.systemDefault()
        val now=ZonedDateTime.now(zone)
        val start=now.plusSeconds(80).withNano(0)
        val day=start.toLocalDate()
        val clock=start.toLocalTime()
        val end=LocalTime.ofSecondOfDay((clock.toSecondOfDay()+180L).coerceAtMost(86399L))
        check(clock<end)
        val course=Course(name="智理课前通知验收",leadMinutes=1)
        val session=CourseSession(courseId=course.id,day=day.dayOfWeek.value,date=day.toString(),
            mode=TimeMode.CLOCK,start=clock.toString(),end=end.toString(),place="A203")
        val table=Schedule(week1Monday=day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString(),
            zone=zone.id,courses=listOf(course),sessions=listOf(session))
        val manager=app.getSystemService(NotificationManager::class.java)
        fun visible()=manager.activeNotifications.any { n ->
            n.notification.channelId=="courses" &&
                n.notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString().contains(course.name)
        }
        try {
            app.store.save(table)
            app.store.updatePreferences { it.copy(activeScheduleId=table.id,reminders=true) }
            Scheduler.reconcile(app)
            check(!visible()) { "课前通知提前出现" }
            app.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            withTimeout(95000) { while(!visible())delay(350) }
            check(Instant.now()>=start.toInstant().minusSeconds(60)) { "课程通知早于设置时间" }
        } finally {
            app.store.updatePreferences { it.copy(activeScheduleId=prefs.activeScheduleId,reminders=prefs.reminders) }
            app.store.delete(table.id)
            Scheduler.reconcile(app)
        }
    }

    @JvmStatic fun run(context: Context, test: Context, checkAlarm: Boolean): String = runBlocking(Dispatchers.IO) {
        val app=context.applicationContext as Shiyu
        val store=app.store
        val monday=LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        fun overview(date: LocalDate)=app.timetable.overview(date.toString(),1)
        fun names(date: LocalDate): List<String> {
            val rows=overview(date).optJSONArray("rows") ?: return emptyList()
            return (0 until rows.length()).map { rows.getJSONObject(it).getString("title") }
        }

        val previous=app.db.list("kind='course' AND done=0").map { it.id }
        await { previous.all(app.timetable::ownsAlarm) && overview(monday).optBoolean("ready") }
        val active=store.prefs().activeScheduleId
        val initialRecords=app.db.list("1").map { it.id to it.title }
        val csv="课程名称,星期,开始节数,结束节数,老师,地点,周数\n验收物理,1,1,2,林老师,A301,1-8\n验收听力,1,3,4,王老师,B201,1-8"
        val schedule=checkImports(context,test,csv).copy(week1Monday=monday.toString())
        var entry=0L
        var user=0L
        var assistant=0L
        try {
            store.save(schedule)
            store.updatePreferences { it.copy(activeScheduleId=schedule.id) }
            await { names(monday)==listOf("验收物理","验收听力") }
            val lesson=CourseEngine.resolveDay(schedule,monday).first()
            val cancelled=CourseEngine.cancelOccurrence(schedule,lesson)
            store.save(cancelled)
            await { names(monday)==listOf("验收听力") && names(monday.plusWeeks(1)).size==2 }
            val changed=CourseEngine.moveSessionForWeek(cancelled,schedule.sessions.last().id,1,1,2,3,4)
            store.save(changed)
            await { names(monday).isEmpty() && names(monday.plusDays(1))==listOf("验收听力") }
            check(Codec.restore(store.backup()).schedules.single { it.id==schedule.id }==changed)

            val title="验收对话课程-"+System.currentTimeMillis()
            user=app.db.message("user",title,"ok")
            assistant=app.db.message("assistant","验收整理卡","ok")
            val draft=Organizer.item(JSONObject().put("kind","course").put("title",title).put("category","学习/课程")
                .put("weekday",3).put("period",1).put("periodEnd",2).put("firstWeek",1).put("lastWeek",8)
                .put("place","").put("location","C101").put("parity","odd").put("clock","08:00"))
            app.org.propose(assistant,user,draft)
            check(title !in names(monday.plusDays(2)))
            val draftId=app.org.rows("SELECT id FROM draft WHERE reply=?",assistant.toString()).getJSONObject(0).getLong("id")
            app.org.accept(JSONArray().put(draftId),"")
            entry=app.db.list("source=?",user.toString()).single().id
            app.timetable.changed()
            await { title in names(monday.plusDays(2)) && app.timetable.ownsAlarm(entry) }
            check(title !in names(monday.plusDays(9)))
            val merged=store.find(schedule.id)!!
            val course=merged.courses.single { it.name==title }
            store.save(merged.copy(courses=merged.courses.map { if(it.id==course.id)it.copy(note="原生课程备注") else it }))
            val edited=Organizer.json(app.db.get(entry)).put("location","C202")
            app.org.edit(edited,0)
            app.timetable.changed()
            await { store.find(schedule.id)?.sessions?.any { it.courseId==course.id && it.place=="C202" }==true }
            val latest=store.find(schedule.id)!!
            check(latest.courses.single { it.name==title }.note=="原生课程备注")
            check(latest.sessionOverrides==changed.sessionOverrides)
            app.db.remove(entry)
            app.timetable.changed()
            await { title !in names(monday.plusDays(2)) && !app.timetable.ownsAlarm(entry) }
            entry=0
        } finally {
            if(entry!=0L){app.db.remove(entry);app.timetable.changed();await { !app.timetable.ownsAlarm(entry) }}
            val sql=app.org.sql()
            sql.delete("draft","reply=?",arrayOf(assistant.toString()))
            sql.delete("msg","id=? OR id=?",arrayOf(user.toString(),assistant.toString()))
            store.updatePreferences { it.copy(activeScheduleId=active) }
            store.delete(schedule.id)
        }
        check(app.db.list("1").map { it.id to it.title }==initialRecords)
        if(checkAlarm)alarmCheck(app)
        "background alarm="+checkAlarm+"; old courses="+previous.size+"; CSV, XLSX, PDF, offline image OCR, week image, switching, cancellation, cross-day move, backup, archive confirmation, odd weeks, native notes, deletion and cleanup passed"
    }
}
