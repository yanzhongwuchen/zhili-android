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
