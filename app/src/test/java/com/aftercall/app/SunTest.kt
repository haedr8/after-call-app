package com.aftercall.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

// القيم المتوقعة أدناه قورنت بحساب فلكي دقيق (NOAA) لبغداد على مدار
// السنة، والفرق لم يتجاوز دقيقة واحدة. السماح هنا ٣ دقائق.
class SunTest {

    private val BAGHDAD_LAT = 33.3152
    private val BAGHDAD_LON = 44.3661

    private fun cal(y: Int, m: Int, d: Int, hour: Int = 12, min: Int = 0): Calendar {
        val c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Baghdad"))
        c.clear()
        c.set(y, m - 1, d, hour, min, 0)
        return c
    }

    private fun hm(mins: Int) = String.format("%02d:%02d", mins / 60, mins % 60)

    private fun check(m: Int, d: Int, rise: String, set: String) {
        val t = Sun.times(BAGHDAD_LAT, BAGHDAD_LON, cal(2026, m, d))
        assertTrue("لا نتيجة ليوم $m/$d", t != null)
        val r = rise.split(":").let { it[0].toInt() * 60 + it[1].toInt() }
        val s = set.split(":").let { it[0].toInt() * 60 + it[1].toInt() }
        assertTrue(
            "شروق $m/$d: توقعت $rise وطلع ${hm(t!!.riseMin)}",
            Math.abs(t.riseMin - r) <= 3
        )
        assertTrue(
            "غروب $m/$d: توقعت $set وطلع ${hm(t.setMin)}",
            Math.abs(t.setMin - s) <= 3
        )
    }

    @Test
    fun baghdadAcrossTheYear() {
        check(1, 15, "07:06", "17:17")
        check(3, 21, "06:05", "18:14")
        check(6, 21, "04:53", "19:15")
        check(9, 23, "05:50", "17:58")
        check(12, 21, "07:02", "16:58")
    }

    @Test
    fun daylightIsNotNight() {
        // ظهر الحادي والعشرين من حزيران في بغداد: نهار
        assertFalse(Sun.isNight(BAGHDAD_LAT, BAGHDAD_LON, cal(2026, 6, 21, 12, 0)))
        // العاشرة ليلاً: ليل
        assertTrue(Sun.isNight(BAGHDAD_LAT, BAGHDAD_LON, cal(2026, 6, 21, 22, 0)))
        // الخامسة صباحاً في حزيران: قبل الشروق بقليل، ليل
        assertTrue(Sun.isNight(BAGHDAD_LAT, BAGHDAD_LON, cal(2026, 6, 21, 4, 30)))
        // السادسة مساءً في كانون الأول: بعد الغروب (الغروب 16:58)
        assertTrue(Sun.isNight(BAGHDAD_LAT, BAGHDAD_LON, cal(2026, 12, 21, 18, 0)))
        // السادسة مساءً في حزيران: قبل الغروب (الغروب 19:15) — نهار
        assertFalse(Sun.isNight(BAGHDAD_LAT, BAGHDAD_LON, cal(2026, 6, 21, 18, 0)))
    }

    @Test
    fun theFixedScheduleIsTheFallback() {
        assertTrue(Sun.fallbackNight(cal(2026, 6, 21, 19, 0)))
        assertTrue(Sun.fallbackNight(cal(2026, 6, 21, 3, 0)))
        assertFalse(Sun.fallbackNight(cal(2026, 6, 21, 12, 0)))
        assertFalse(Sun.fallbackNight(cal(2026, 6, 21, 6, 0)))
    }

    @Test
    fun polarNightDoesNotCrash() {
        // شمال النرويج في كانون الأول: لا شروق. يجب ألا ينهار، وأن
        // يعود إلى الجدول الثابت.
        val c = Calendar.getInstance(TimeZone.getTimeZone("Europe/Oslo"))
        c.clear()
        c.set(2026, 11, 21, 12, 0, 0)
        assertEquals(null, Sun.times(78.22, 15.65, c))
        assertFalse(Sun.isNight(78.22, 15.65, c)) // الظهر: الجدول الثابت يقول نهار
    }
}
