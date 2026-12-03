package app.shiyu.journal

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class PublicHolidaysTest {
    private val today = LocalDate.of(2026,12,3)
    @Test fun holidayAcrossYear() {
        val days = ScheduleLanguage.dates("春节期间我有哪些日程",today)
        assertEquals(LocalDate.of(2027,2,5),days.first())
        assertEquals(LocalDate.of(2027,2,13),days.last())
        assertEquals(9,days.size)
        assertTrue(PublicHolidays.localAnswer("2027年春节放假几天？",today)!!.contains("9天"))
    }
    @Test fun weekendsAndCrossYearRanges(){
        for(word in listOf("周末","本周末","这周末"))
            assertEquals("2026-12-05 至 2026-12-06",ScheduleLanguage.dateLabel(ScheduleLanguage.dates(word,today)))
        assertEquals("2026-12-12 至 2026-12-13",ScheduleLanguage.dateLabel(ScheduleLanguage.dates("下个周末",today)))
        for(text in listOf("明年12月31日到1月2日","2027年12月31日至2028年1月2日","2027-12-31 ~ 01-02"))
            assertEquals("2027-12-31 至 2028-01-02",ScheduleLanguage.dateLabel(ScheduleLanguage.dates(text,today)))
        assertTrue(ScheduleLanguage.dates("2027年12月31日至2027年1月2日",today).isEmpty())
        assertEquals("2026-12-04、2026-12-07",ScheduleLanguage.dateLabel(ScheduleLanguage.dates("12月4日和12月7日",today)))
    }
    @Test fun workdayAndMakeup(){
        assertEquals(listOf(LocalDate.of(2027,2,14)),ScheduleLanguage.dates("春节后第一个工作日提醒我",today))
        assertEquals(listOf(LocalDate.of(2026,10,10)),ScheduleLanguage.dates("下一个工作日",LocalDate.of(2026,10,9)))
        assertTrue(PublicHolidays.facts("2027年2月14日是节假日吗",today).contains("春节调休补班"))
        assertEquals(2,ScheduleLanguage.dates("今年国庆哪几天补班",today).size)
    }
    @Test fun noPrivateOrInventedAnswers(){
        assertNull(PublicHolidays.localAnswer("春节提醒我订车票",today))
        assertNull(PublicHolidays.localAnswer("明年春节我要值班",today))
        assertNull(PublicHolidays.localAnswer("国庆期间有课吗",today))
        assertTrue(ScheduleLanguage.dates("2028年春节期间有课吗",today).isEmpty())
        assertTrue(PublicHolidays.facts("2028年春节放假几天",today).contains("未收录"))
        assertTrue(PublicHolidays.facts("2025年中秋放几天",today).contains("8天"))
    }
}
