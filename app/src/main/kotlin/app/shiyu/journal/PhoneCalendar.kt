package app.shiyu.journal

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Instances
import java.time.*
import java.time.format.DateTimeFormatter

internal object PhoneCalendar {
    fun allowed(context: Context) = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    private val clock = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val fields = arrayOf(Instances.EVENT_ID, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.TITLE)
    private const val limit = 24

    /** Called on the conversation worker. Instances expands recurring appointments and applies exceptions. */
    fun summary(context: Context, days: List<LocalDate>, zone: ZoneId): String {
        if (!allowed(context)) return "手机日历未获系统读取权限。"
        val dates = days.distinct().sorted()
        val result = mutableListOf<String>()
        val seen = mutableSetOf<Pair<Long,Long>>()
        try {
            var i = 0
            while (i < dates.size) {
                val first = dates[i++]
                var last = first
                while (i < dates.size && dates[i] == last.plusDays(1)) last = dates[i++]
                val until = last.plusDays(1)
                val from = first.atStartOfDay(zone).toInstant().toEpochMilli()
                val to = until.atStartOfDay(zone).toInstant().toEpochMilli()
                val utcFrom = first.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                val utcTo = until.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                val uri = Instances.CONTENT_URI.buildUpon()
                ContentUris.appendId(uri, minOf(from,utcFrom))
                ContentUris.appendId(uri, maxOf(to,utcTo))
                val selection = "${Instances.VISIBLE}=1 AND (${Instances.STATUS} IS NULL OR ${Instances.STATUS}!=${Instances.STATUS_CANCELED})"
                val cursor = context.contentResolver.query(uri.build(),fields,selection,null,Instances.BEGIN+" ASC, "+Instances.EVENT_ID+" ASC")
                    ?: return "手机日历暂时无法读取。"
                cursor.use {
                    while (it.moveToNext()) {
                        val begin = it.getLong(1)
                        val end = it.getLong(2).coerceAtLeast(begin)
                        val allDay = it.getInt(3) != 0
                        val low = if (allDay) utcFrom else from
                        val high = if (allDay) utcTo else to
                        if (begin >= high || (if (end == begin) begin < low else end <= low)) continue
                        if (!seen.add(it.getLong(0) to begin)) continue
                        if (result.size == limit) return header(zone) + result.joinToString("\n") + "\n还有其他日历事件未列出。"
                        val start = Instant.ofEpochMilli(begin)
                        val time = if (allDay) {
                            val a = start.atZone(ZoneOffset.UTC).toLocalDate()
                            val b = Instant.ofEpochMilli(maxOf(begin,end-1)).atZone(ZoneOffset.UTC).toLocalDate()
                            if (a == b) "$a 全天" else "$a 至 $b 全天"
                        } else {
                            val a = start.atZone(zone).format(clock)
                            val b = Instant.ofEpochMilli(end).atZone(zone).format(clock)
                            if (begin == end) a else "$a 至 $b"
                        }
                        val title = it.getString(4).orEmpty().take(100).replace(Regex("[\\p{Cntrl}]+")," ").ifBlank { "无标题" }
                        result += "$time · $title"
                    }
                }
            }
        } catch (_: SecurityException) {
            return "手机日历读取权限已撤销。"
        } catch (_: RuntimeException) {
            return "手机日历服务暂时不可用，无法核对日历冲突。"
        }
        return header(zone) + result.joinToString("\n").ifEmpty { "所查日期没有可见日历事件。" }
    }
    private fun header(zone: ZoneId) = "手机日历（$zone，仅读取可见事件的时间和标题）\n"
}
