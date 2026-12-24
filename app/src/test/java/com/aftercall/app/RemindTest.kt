package com.aftercall.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class RemindTest {
    private fun at(day: Int, h: Int = 9): Long =
        Calendar.getInstance().apply { set(2026, Calendar.JANUARY, 1, h, 0, 0); set(Calendar.MILLISECOND, 0); add(Calendar.DAY_OF_YEAR, day) }.timeInMillis

    @Test
    fun countsCalendarDays() {
        assertEquals(30, Remind.daysLeft(at(0, 23), 30, at(0, 23)))
        assertEquals(1, Remind.daysLeft(at(0, 23), 30, at(29, 1)))
        assertEquals(0, Remind.daysLeft(at(0, 23), 30, at(30, 1)))
        assertEquals(-3, Remind.daysLeft(at(0), 30, at(33)))
    }

    @Test
    fun oilRemindsOnceADayAndNotEarly() {
        assertFalse(Remind.shouldNotify(at(0), 30, 0L, 1, at(29)))
        assertTrue(Remind.shouldNotify(at(0), 30, 0L, 1, at(30)))
        assertFalse(Remind.shouldNotify(at(0), 30, at(30, 10), 1, at(30, 20)))
        assertTrue(Remind.shouldNotify(at(0), 30, at(30, 20), 1, at(31, 10)))
    }

    @Test
    fun changingTheOilStopsIt() {
        assertFalse(Remind.shouldNotify(at(31), 30, at(30), 1, at(32)))
        assertTrue(Remind.shouldNotify(at(31), 30, at(30), 1, at(61)))
    }

    @Test
    fun backupRepeatsWeeklyOnly() {
        assertTrue(Remind.shouldNotify(at(0), 30, 0L, 7, at(30)))
        assertFalse(Remind.shouldNotify(at(0), 30, at(30), 7, at(35)))
        assertTrue(Remind.shouldNotify(at(0), 30, at(30), 7, at(37)))
    }

    @Test
    fun badValuesNeverNotifyAndWrongClockRecovers() {
        assertFalse(Remind.shouldNotify(0L, 30, 0L, 1, at(99)))
        assertFalse(Remind.shouldNotify(at(0), 0, 0L, 1, at(99)))
        assertTrue(Remind.shouldNotify(at(0), 30, at(500), 1, at(40)))
    }

    @Test
    fun nextCheckIsTenInTheMorning() {
        assertEquals(at(0, 10), Remind.next10(at(0, 9)))
        assertEquals(at(1, 10) / 1000, Remind.next10(at(0, 10) + 1000) / 1000)
    }

    @Test
    fun arabicDayWords() {
        assertEquals("يوم واحد", Remind.days(1))
        assertEquals("يومين", Remind.days(2))
        assertEquals("5 أيام", Remind.days(5))
        assertEquals("30 يوم", Remind.days(30))
    }

    @Test
    fun everyMissedCallerKeepsItsOwnNotification() {
        val a = Notifier.missedId("07700155711")
        assertEquals(a, Notifier.missedId("+9647700155711"))
        assertTrue(a != Notifier.missedId("07700155712"))
        assertTrue(a > 1000 && a % 1000 == 0)
    }
}
