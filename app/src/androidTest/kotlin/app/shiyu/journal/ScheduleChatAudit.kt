package app.shiyu.journal

import app.van.timetable.domain.*
import java.time.*
import kotlinx.coroutines.*
import org.json.JSONObject

object ScheduleChatAudit {
    fun run(app: Shiyu,instrumentation: android.app.Instrumentation,phone: Boolean): String = runBlocking {
        val previous=app.store.prefs()
        val options=app.org.options()
        val today=LocalDate.now()
        val next=today.plusDays(1)
        val plain=TimeRoutine()
        val custom=TimeRoutine(name="验收季节作息",sections=plain.sections.map { when(it.number) {
            5 -> Section(5,"13:27","14:11"); 6 -> Section(6,"14:21","15:07"); else -> it
        } })
        val course=Course(name="验收调动课")
        val session=CourseSession(courseId=course.id,date=today.toString(),startSection=5,endSection=6)
        val cancelled=Course(name="验收停开的课")
        val stopped=CourseSession(courseId=cancelled.id,date=next.toString())
        val s=Schedule(name="节次验收",zone=ZoneId.systemDefault().id,week1Monday=today.minusDays(today.dayOfWeek.value-1L).toString(),
            routines=listOf(plain,custom),activeRoutineId=plain.id,routineRules=listOf(RoutineRule(custom.id,next.toString(),next.toString())),
            courses=listOf(course,cancelled),sessions=listOf(session,stopped),sessionOverrides=listOf(
                SessionOverride(session.id,today.toString(),targetDate=next.toString(),start="14:09",end="15:19",place="实验室A"),
                SessionOverride(stopped.id,next.toString(),cancelled=true)))
        val tempItems=mutableListOf<Long>()
        val tempMessages=mutableListOf<Long>()
        suspend fun send(text: String): String {
            instrumentation.runOnMainSync { app.send(text,0,"","","",false);tempMessages+=app.db.recent(1).single().id() }
            withTimeout(18000){while(app.current!=null)delay(50)}
            val reply=app.db.recent(1).single()
            check(reply.role()=="assistant"){reply.state()}
            tempMessages+=reply.id()
            return reply.body()
        }
        fun item(kind: String,title: String,meta: JSONObject){
            val row=Ledger.Item().also { it.title=title;it.kind=kind;it.metadata=meta.toString() }
            tempItems+=app.db.save(row)
        }
        try {
            app.store.save(s)
            app.store.updatePreferences { it.copy(activeScheduleId=s.id) }
            withTimeout(6000){while(app.timetable.overview(next.toString(),1).optString("id")!=s.id)delay(50)}
            item("event","跨日实验",JSONObject().put("startAt","${today}T23:00").put("endAt","${next}T14:40"))
            item("task","报告截止",JSONObject().put("planDate",next.toString()))
            item("event","午夜已结束",JSONObject().put("startAt","${today}T22:00").put("endAt","${next}T00:00"))
            val ref=System.currentTimeMillis()
            for(expression in listOf("明天下午五六节是几点","明天第5-6节是什么时间","明天第五节到第六节几点","明天第5、6节几点结束")){
                check(app.timetable.localSectionAnswer(expression,ref)?.contains("13:27–15:07")==true){expression}
            }
            check(app.timetable.localSectionAnswer("下午五六节是几点",ref)!!.contains("14:30–16:10"))
            check(app.timetable.localSectionAnswer("明天第二十节是几点",ref)!!.contains("未设置"))
            check(app.timetable.localSectionAnswer("明天下午五六节开会",ref)==null)
            val fixture=ProfileFixture(app,false)
            try {
                app.keys.save(fixture.base()+"/v1","fixture-text","fixture-t",true)
                app.org.options(JSONObject(options.toString()).put("modelSchedule",false))
                check(send("明天下午五六节是几点？").contains("13:27–15:07"))
                val question="明天下午五六节有课吗，有哪些日程冲突？"+fixture.marker+"问课"
                app.org.options(JSONObject(options.toString()).put("modelSchedule",true))
                val answer=send(question)
                check(answer.contains(fixture.marker) && answer.contains("查询日期：$next"))
                val weekend=ScheduleLanguage.dateLabel(ScheduleLanguage.dates("下周末",today))
                check(send("下周末有什么安排？"+fixture.marker+"问课").contains("查询日期：$weekend"))
                check(send(question).contains(fixture.marker))
                val data=checkNotNull(fixture.scheduleSummary())
                for(value in listOf("13:27–15:07","14:09–15:19","验收调动课","实验室A","跨日实验","报告截止",next.toString()))check(value in data){value}
                check("午夜已结束" !in data && "验收停开的课" !in data)
                if(phone){
                    val cal=CalendarFixture(instrumentation)
                    try{
                        cal.seed()
                        val phoneQuestion="2027年2月6日有哪些日历安排？"+fixture.marker+"问课"
                        app.org.options(JSONObject(options.toString()).put("modelSchedule",true).put("modelCalendar",true))
                        check(send(phoneQuestion).contains(fixture.marker))
                        val summary=checkNotNull(fixture.scheduleSummary())
                        for(value in listOf("audit overnight","audit repeating","2027-02-06 至 2027-02-07 全天 · audit all day","春节假期"))check(value in summary){summary}
                        for(value in listOf("audit midnight end","audit private location","audit private description"))check(value !in summary){summary}
                        app.org.options(JSONObject(options.toString()).put("modelSchedule",true).put("modelCalendar",false))
                        check(send(phoneQuestion).contains(fixture.marker))
                        check("audit overnight" !in checkNotNull(fixture.scheduleSummary()))
                        check(send("2027年春节放假几天？").contains("9天"))
                    }finally{cal.close()}
                }
                app.org.options(JSONObject(options.toString()).put("modelSchedule",false))
                check(send(question).contains(fixture.marker) && fixture.scheduleSummary()==null)
            } finally { fixture.close() }
        }finally{
            app.org.options(options)
            tempMessages.forEach { app.org.sql().delete("msg","id=?",arrayOf(it.toString())) }
            tempItems.forEach(app.db::remove)
            app.store.updatePreferences { it.copy(activeScheduleId=previous.activeScheduleId) }
            app.store.delete(s.id)
        }
        "本机节次、不同日期作息、缺失节次、普通对话回环请求、单次调停课、跨日活动、截止日期、撤销摘要通过"
    }
}
