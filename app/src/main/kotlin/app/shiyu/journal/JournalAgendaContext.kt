package app.shiyu.journal

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** The model only needs the title and time, not the note body or checklist contents. */
internal fun journalAgenda(db: Ledger, dates: List<LocalDate>, zone: ZoneId): String = buildString {
    val first=dates.first()
    val until=dates.last().plusDays(1)
    val query="""
        SELECT title,kind,deadline_local,due,metadata FROM item
        WHERE done=0 AND kind IN ('task','event','checklist') AND
          ((deadline_local<? AND (deadline_local>=? OR kind='event')) OR
           (deadline_local IS NULL AND due>=? AND due<?))
        ORDER BY deadline_local,due,id
    """.trimIndent()
    val args=arrayOf(until.toString(),first.toString(),first.atStartOfDay(zone).toInstant().toEpochMilli().toString(),
        until.atStartOfDay(zone).toInstant().toEpochMilli().toString())
    appendLine("未完成日程与待办（手机时区 $zone），查询日期：" + ScheduleLanguage.dateLabel(dates))
    var count=0
    db.readableDatabase.rawQuery(query,args).use { rows ->
        while(rows.moveToNext()){
            val title=rows.getString(0).take(120)
            val event=rows.getString(1)=="event"
            val planned=rows.getString(2)
            val at=planned ?: Instant.ofEpochMilli(rows.getLong(3)).atZone(zone).toLocalDateTime().toString()
            val start=LocalDate.parse(at.take(10))
            val endText=if(event) Organizer.`object`(rows.getString(4)).optString("endAt") else ""
            val end=endText.takeIf { it>at }?.let { runCatching { LocalDateTime.parse(it).minusNanos(1).toLocalDate() }.getOrNull() } ?: start
            if(dates.none { it>=start && it<=end })continue
            if(count==60){appendLine("已达60条，仅列部分记录。");break}
            val label=when { planned==null -> "提醒";event -> "日程";else -> "截止" }
            appendLine("$label $at" + (if(endText.isNotEmpty() && endText!=at) " 至 $endText" else "")+" "+title)
            count++
        }
    }
    if(count==0)appendLine("这些日期没有匹配的未完成日程或待办。")
}
