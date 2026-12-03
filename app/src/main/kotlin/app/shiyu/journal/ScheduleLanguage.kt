package app.shiyu.journal

import app.van.timetable.domain.*
import java.time.LocalDate

/** Calendar dates are resolved before the model sees them. Never use a fixed school bell time. */
internal object ScheduleLanguage {
    private const val digit = "一二三四五六七八九"
    private const val num = "(?:[0-9]{1,2}|[一二]?十[一二三四五六七八九]?|[一二三四五六七八九])"
    private val period = Regex("""(?<![0-9零一二三四五六七八九十])第?\s*($num)\s*(?:(?:节?\s*(?:到|至|[-/~～–—、，,和与])\s*第?\s*|(?=[$digit]))($num)\s*)?节""")
    private val weekDay = Regex("""(上上|下下|上|下|这|本)?(?:个)?(?:星期|周|礼拜)([一二三四五六日天末1-7])?""")
    private val explicitDate = Regex("""(?<!\d)(?:(\d{4})[-年/])?(\d{1,2})[月/-](\d{1,2})[日号]?(?!\d|\s*节)""")
    private val calendarWords = Regex("日程|课表|课程|有课|什么课|上课|下课|哪节|作息|空档|安排|截止|待办|有空|冲突|空闲")
    private val relativeDays = mapOf("大后天" to 3L,"大前天" to -3L,"后天" to 2L,"前天" to -2L,"明天" to 1L,"明日" to 1L,"昨天" to -1L,"昨日" to -1L,"今天" to 0L,"今日" to 0L)
    private val offsets = mapOf("上上" to -2L,"下下" to 2L,"上" to -1L,"下" to 1L)
    private fun number(s: String): Int = s.toIntOrNull() ?: if ('十' in s) {
        val (tens,ones)=s.split('十')
        (if(tens.isEmpty()) 1 else digit.indexOf(tens)+1)*10 + (if(ones.isEmpty()) 0 else digit.indexOf(ones)+1)
    } else digit.indexOf(s)+1

    fun sections(text: String): IntRange? {
        val m=period.findAll(text).singleOrNull() ?: return null
        val first=number(m.groupValues[1])
        val last=m.groupValues[2].takeIf { it.isNotEmpty() }?.let(::number) ?: first
        if(last>first+1 && m.value.none { it in "-~～–—至到" })return null
        return (first..last).takeIf { first in 1..24 && last in first..24 }
    }

    fun calendarQuestion(text: String) = period.containsMatchIn(text) || calendarWords.containsMatchIn(text) ||
        PublicHolidays.relevant(text) || "日历" in text || weekDay.containsMatchIn(text) || explicitDate.containsMatchIn(text) || relativeDays.keys.any(text::contains)

    fun dates(text: String,today: LocalDate,defaultDays: Int=7): List<LocalDate> {
        val result=sortedSetOf<LocalDate>()
        fun span(start: LocalDate,n: Int) { repeat(n) { result += start.plusDays(it.toLong()) } }
        var prior: Pair<Int,LocalDate>?=null
        var hasExplicitDate=false
        explicitDate.findAll(text).take(8).forEach { m ->
            hasExplicitDate=true
            val before=text.substring(0,m.range.first).trimEnd()
            val qualifier=listOf("明年","去年","今年","后年").firstOrNull { before.endsWith(it) }.orEmpty()
            val prev=prior
            val connector=prev?.let { text.substring(it.first,m.range.first).trim().removeSuffix(qualifier).trim() }
            val range=prev!=null && connector in listOf("至","到","–","—","~","～","-")
            val month=m.groupValues[2].toInt()
            val year=m.groupValues[1].toIntOrNull() ?: when {
                qualifier.isNotEmpty() -> today.year+when(qualifier) { "明年"->1;"后年"->2;"去年"->-1;else->0 }
                range -> prev!!.second.year + if (month < prev.second.monthValue) 1 else 0
                else -> today.year
            }
            val date=runCatching { LocalDate.of(year,month,m.groupValues[3].toInt()) }.getOrNull() ?: return emptyList()
            if(range){
                val days=java.time.temporal.ChronoUnit.DAYS.between(prev!!.second,date)+1
                if(days<=0)return emptyList()
                span(prev.second,minOf(days,62L).toInt())
            }
            result+=date
            prior=m.range.last+1 to date
        }
        Regex("大前天|大后天|前天|后天|明天|明日|今天|今日|昨天|昨日").findAll(text).forEach { result+=today.plusDays(relativeDays.getValue(it.value)) }
        val monday=today.minusDays(today.dayOfWeek.value-1L)
        weekDay.findAll(text).forEach { m ->
            val prefix=m.groupValues[1]
            val weekday=m.groupValues[2]
            if(prefix.isEmpty() && weekday.isEmpty())return@forEach
            val start=monday.plusWeeks(offsets[prefix] ?: 0)
            if(weekday=="末")span(start.plusDays(5),2)
            else if(weekday.isEmpty())span(start,7)
            else {
                val n=weekday.toIntOrNull() ?: ("一二三四五六".indexOf(weekday)+1).takeIf { it>0 } ?: 7
                result+=start.plusDays(n-1L)
            }
        }
        Regex("(上|下|本|这)个?月").findAll(text).forEach { m ->
            val start=today.withDayOfMonth(1).plusMonths(offsets[m.groupValues[1]]?:0)
            span(start,start.lengthOfMonth())
        }
        if (result.isEmpty() && !hasExplicitDate) {
            PublicHolidays.dates(text,today)?.let { return it.take(62) }
            span(today,defaultDays)
        }
        return result.take(62)
    }

    fun dateLabel(dates: List<LocalDate>): String {
        val groups=mutableListOf<String>()
        var i=0
        while(i<dates.size){
            val first=dates[i++]
            var last=first
            while(i<dates.size && dates[i]==last.plusDays(1))last=dates[i++]
            groups+=if(first==last) first.toString() else "$first 至 $last"
        }
        return groups.joinToString("、")
    }

    fun singleTimeQuestion(text: String): Boolean {
        if(sections(text)==null || period.findAll(text).count()!=1)return false
        var rest=period.replace(text,"")
        rest=explicitDate.replace(weekDay.replace(rest,""),"")
        for(day in relativeDays.keys)rest=rest.replace(day,"")
        return Regex("""[\s，,。？?！!、：:“”「」]*(?:请问|查一下|帮我查一下)?(?:上午|下午|晚上|早上)?(?:是|从|在)?(?:几点到几点|几点开始|几点结束|几点|什么时间|什么时候)?[\s啊呢吗呀，,。？?！!]*""").matches(rest)
    }

    fun timeRange(routine: TimeRoutine,range: IntRange): String? {
        if(!range.all { n -> routine.sections.any { it.number==n } })return null
        val start=routine.sections.first { it.number==range.first }.start
        val end=routine.sections.first { it.number==range.last }.end
        return "$start–$end"
    }
}

internal fun courseFacts(s: Schedule, overrides: List<DayOverride>, dates: List<LocalDate>, requested: IntRange?=null): String = buildString {
    appendLine("课表 ${s.name.take(80)}（${s.zone}），仅列以下日期的定时课程。")
    val routines=mutableMapOf<TimeRoutine,Int>()
    for(date in dates){
        val routine=CourseEngine.routine(s,date)
        val index=routines.getOrPut(routine) {
            val id=routines.size+1
            appendLine("作息$id：" + routine.sections.joinToString("；") { "第${it.number}节 ${it.start}–${it.end}" })
            id
        }
        append("$date 周${"一二三四五六日"[date.dayOfWeek.value-1]} 作息$index")
        if(requested!=null)append("，第${requested.first}至${requested.last}节 "+(ScheduleLanguage.timeRange(routine,requested)?:"未设置"))
        CourseEngine.holiday(s,date)?.let { append("，校历假期 ${it.name.take(80)}") }
        val rows=CourseEngine.resolveDay(s,date,overrides)
        if(rows.isEmpty())append("，无定时课程")
        appendLine()
        for(o in rows){
            val section=if(o.session.mode==TimeMode.SECTIONS &&
                timeMatches(routine,o)) " 第${o.session.startSection}至${o.session.endSection}节" else ""
            appendLine("  ${o.start}–${o.end}$section ${o.course.name.take(100)} ${o.place.take(64)}".trimEnd())
            if(length>12000)break
        }
        if(length>12000){appendLine("摘要已达上限，后续课程未列出。");break}
    }
}

private fun timeMatches(routine: TimeRoutine,o: Occurrence): Boolean =
    routine.sections.firstOrNull { it.number==o.session.startSection }?.start?.let(java.time.LocalTime::parse)==o.start &&
    routine.sections.firstOrNull { it.number==o.session.endSection }?.end?.let(java.time.LocalTime::parse)==o.end
