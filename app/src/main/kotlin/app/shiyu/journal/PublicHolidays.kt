package app.shiyu.journal

import java.time.LocalDate

/** 国务院办公厅年度放假安排；调休假期不等于法定节日本日。来源见 README。 */
internal object PublicHolidays {
    private data class Break(val name: String, val first: LocalDate, val last: LocalDate, val makeup: List<LocalDate>) {
        fun includes(day: LocalDate) = day in first..last
        fun summary() = "$name 放假 $first" + (if (last == first) "" else " 至 $last") + "（${last.toEpochDay()-first.toEpochDay()+1}天）" +
            (if (makeup.isEmpty()) "，无调休补班" else "，补班 " + makeup.joinToString("、"))
    }
    private fun period(name: String, from: String, until: String, vararg work: String) =
        Break(name, LocalDate.parse(from), LocalDate.parse(until), work.map(LocalDate::parse))

    private val breaks = listOf(
        period("元旦","2025-01-01","2025-01-01"),
        period("春节","2025-01-28","2025-02-04","2025-01-26","2025-02-08"),
        period("清明节","2025-04-04","2025-04-06"),
        period("劳动节","2025-05-01","2025-05-05","2025-04-27"),
        period("端午节","2025-05-31","2025-06-02"),
        period("国庆节、中秋节","2025-10-01","2025-10-08","2025-09-28","2025-10-11"),
        period("元旦","2026-01-01","2026-01-03","2026-01-04"),
        period("春节","2026-02-15","2026-02-23","2026-02-14","2026-02-28"),
        period("清明节","2026-04-04","2026-04-06"),
        period("劳动节","2026-05-01","2026-05-05","2026-05-09"),
        period("端午节","2026-06-19","2026-06-21"),
        period("中秋节","2026-09-25","2026-09-27"),
        period("国庆节","2026-10-01","2026-10-07","2026-09-20","2026-10-10"),
        period("元旦","2027-01-01","2027-01-03"),
        period("春节","2027-02-05","2027-02-13","2027-01-31","2027-02-14"),
        period("清明节","2027-04-03","2027-04-05"),
        period("劳动节","2027-05-01","2027-05-05","2027-05-08"),
        period("端午节","2027-06-09","2027-06-09"),
        period("中秋节","2027-09-15","2027-09-15"),
        period("国庆节","2027-10-01","2027-10-07","2027-09-26","2027-10-09")
    )
    private val years = breaks.map { it.first.year }.toSet()
    private val alias = mapOf("元旦" to "元旦","春节" to "春节","过年" to "春节","清明" to "清明",
        "劳动节" to "劳动","五一" to "劳动","端午" to "端午","中秋" to "中秋","国庆" to "国庆")
    private val nextHoliday = Regex("下(?:一)?个(?:法定)?(?:节假日|假期|节日)")
    private val nextWork = Regex("下(?:一)?个工作日")
    private val yearPattern = Regex("""(\d{4})年""")
    private val questions = Regex("放假|节假日|假期|调休|补班|工作日|休息日|上班")
    private val afterBreak = Regex("(?:节?后|假期结束后)(?:的)?(?:首个|第一个|第一天|首日)?工作日")
    private fun named(text: String) = alias.entries.filter { it.key in text }.map { it.value }.distinct()
    private fun statedYear(text: String, today: LocalDate): Int? = yearPattern.find(text)?.groupValues?.get(1)?.toInt() ?: when {
        "明年" in text -> today.year + 1
        "后年" in text -> today.year + 2
        "去年" in text -> today.year - 1
        "今年" in text -> today.year
        else -> null
    }
    private fun matches(text: String, today: LocalDate): List<Break> {
        if (nextHoliday.containsMatchIn(text)) return listOfNotNull(breaks.firstOrNull { it.first > today })
        val year = statedYear(text,today)
        return named(text).mapNotNull { key ->
            val entries = breaks.filter { key in it.name }
            if (year != null) entries.firstOrNull { it.first.year == year }
            else entries.firstOrNull { it.last >= today }
        }.distinct()
    }
    fun relevant(text: String) = questions.containsMatchIn(text) || named(text).isNotEmpty() || nextHoliday.containsMatchIn(text)

    private fun followingWork(day: LocalDate): LocalDate? {
        var next = day.plusDays(1)
        while (next.year in years) {
            if (breaks.any { next in it.makeup } || (next.dayOfWeek.value <= 5 && breaks.none { it.includes(next) })) return next
            next = next.plusDays(1)
        }
        return null
    }

    /** null means this question has no named holiday range; an empty list is an unknown year. */
    fun dates(text: String, today: LocalDate): List<LocalDate>? {
        if (named(text).isEmpty() && !nextHoliday.containsMatchIn(text)) {
            return if (nextWork.containsMatchIn(text)) listOfNotNull(followingWork(today)) else null
        }
        return matches(text,today).flatMap { holiday ->
            when {
                afterBreak.containsMatchIn(text) -> listOfNotNull(followingWork(holiday.last))
                "补班" in text && "放假" !in text -> holiday.makeup
                else -> generateSequence(holiday.first) { it.plusDays(1) }.takeWhile { it <= holiday.last }.toList()
            }
        }.distinct().sorted()
    }

    private fun dayLabel(day: LocalDate): String {
        if (day.year !in years) return "该年度放假及补班安排未收录"
        val rest = breaks.firstOrNull { it.includes(day) }
        if (rest != null) return rest.name + "假期"
        val work = breaks.firstOrNull { day in it.makeup }
        if (work != null) return work.name + "调休补班"
        return if (day.dayOfWeek.value > 5) "普通周末" else "普通工作日"
    }
    fun nationalNotes(dates: List<LocalDate>): String {
        val special = dates.filter { day -> breaks.any { it.includes(day) || day in it.makeup } }
        val unknown = dates.map { it.year }.distinct().filter { it !in years }
        val lines = special.map { "$it ${dayLabel(it)}" } + unknown.map { "${it}年调休安排未收录" }
        return if (lines.isEmpty()) "" else "中国大陆全国放假安排（上课以校历为准）：" + lines.joinToString("；")
    }
    fun facts(text: String, today: LocalDate): String {
        val holidays = matches(text,today)
        val dates = ScheduleLanguage.dates(text,today,1)
        val year = statedYear(text,today)
        if (holidays.isEmpty() && named(text).isEmpty() && year != null && !Regex("""\d月|\d[-/]\d""").containsMatchIn(text) &&
            (annualQuestion.matches(text.trim()) || Regex("节假日|放假安排|假期安排").containsMatchIn(text))) {
            val entries = breaks.filter { it.first.year == year }
            if (entries.isNotEmpty()) return entries.joinToString("\n") { it.summary() }
            return "${year} 年的全国放假及补班安排未收录。"
        }
        if (holidays.isEmpty() && dates.isEmpty() && named(text).isNotEmpty() && year != null && year !in years)
            return "${year} 年的全国放假及补班安排未收录。"
        val parts = holidays.map { it.summary() }.toMutableList()
        if (dates.isNotEmpty() && (holidays.isEmpty() || dates(text,today) != dates || afterBreak.containsMatchIn(text))) parts += dates.joinToString("；") { "$it ${dayLabel(it)}" }
        return parts.joinToString("\n").ifEmpty { "所问日期的全国放假及补班安排未收录或未能确定。" }
    }

    // Strictly match informational questions. Instructions to record or remind continue through the organizer.
    private val pure = Regex("""(?:请问|查一下|帮我查一下)?(?:\d{4}年|今年|明年|后年|去年)?(?:元旦|春节|清明节?|劳动节|五一|端午节?|中秋节?|国庆节?|下(?:一)?个(?:法定)?(?:节假日|假期|节日)|下(?:一)?个工作日|今天|明天|后天|昨天|(?:\d{1,2}月\d{1,2}[日号]?))(?:假期|期间)?(?:的)?(?:是|有|要|怎么|如何|哪天|哪几天|什么时候|几号|几天|从几号到几号|到几号|放假|休息|调休|补班|上班|工作日|节假日|安排|假期|首个|第一个|节后|后|吗|呢|啊|呀|[？?，,。\s])*""")
    private val annualQuestion = Regex("""(?:请问|查一下)?(?:\d{4}年|今年|明年|后年|去年)(?:的)?(?:有哪些|有什么|全部|所有)?(?:法定)?(?:节假日|放假|假期)(?:安排|有哪些|怎么安排|是什么)?[？?。\s]*""")
    fun localAnswer(text: String, today: LocalDate): String? =
        if (text.length <= 100 && (annualQuestion.matches(text.trim()) || (relevant(text) && pure.matches(text.trim()) &&
            Regex("[？?吗呢]|请问|查一下|几点|几号|几天|哪|什么|如何|怎么").containsMatchIn(text))))
            "按中国大陆全国放假安排，" + facts(text,today)
        else null
}
