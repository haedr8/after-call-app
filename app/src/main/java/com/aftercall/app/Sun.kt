package com.aftercall.app

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

// حساب الشروق والغروب محلياً من خط الطول والعرض.
//
// حساب فلكي كامل على الجهاز، بلا إنترنت وبلا إرسال موقعك لأي جهة.
// الخوارزمية هي المعتمدة في التقويم الفلكي (NOAA).
object Sun {

    private const val ZENITH = 90.833 // يشمل انكسار الضوء وقرص الشمس

    private fun deg(r: Double) = Math.toDegrees(r)
    private fun rad(d: Double) = Math.toRadians(d)

    // الناتج بالساعات من منتصف الليل بتوقيت UTC، أو NaN إن لم يحدث
    private fun calc(lat: Double, lon: Double, day: Int, rise: Boolean): Double {
        val lngHour = lon / 15.0
        val t = if (rise) day + (6 - lngHour) / 24 else day + (18 - lngHour) / 24
        val m = (0.9856 * t) - 3.289
        var l = m + (1.916 * sin(rad(m))) + (0.020 * sin(rad(2 * m))) + 282.634
        l = (l + 360) % 360
        var ra = deg(Math.atan(0.91764 * tan(rad(l))))
        ra = (ra + 360) % 360
        val lq = floor(l / 90) * 90
        val rq = floor(ra / 90) * 90
        ra = (ra + (lq - rq)) / 15.0
        val sinDec = 0.39782 * sin(rad(l))
        val cosDec = cos(asin(sinDec))
        val cosH = (cos(rad(ZENITH)) - (sinDec * sin(rad(lat)))) / (cosDec * cos(rad(lat)))
        if (cosH > 1 || cosH < -1) return Double.NaN // شمس دائمة أو ليل دائم
        val h = if (rise) (360 - deg(acos(cosH))) / 15.0 else deg(acos(cosH)) / 15.0
        val localT = h + ra - (0.06571 * t) - 6.622
        return ((localT - lngHour) % 24 + 24) % 24
    }

    class Times(val riseMin: Int, val setMin: Int)

    // دقائق من منتصف الليل بالتوقيت المحلي للجهاز
    fun times(lat: Double, lon: Double, cal: Calendar = Calendar.getInstance()): Times? {
        val day = cal.get(Calendar.DAY_OF_YEAR)
        val r = calc(lat, lon, day, true)
        val s = calc(lat, lon, day, false)
        if (r.isNaN() || s.isNaN()) return null
        val offsetMin = cal.timeZone.getOffset(cal.timeInMillis) / 60000
        fun toLocal(utcHours: Double): Int {
            var mins = (utcHours * 60).toInt() + offsetMin
            mins = ((mins % 1440) + 1440) % 1440
            return mins
        }
        return Times(toLocal(r), toLocal(s))
    }

    // هل الوقت الآن ليل في هذا الموقع؟
    fun isNight(lat: Double, lon: Double, cal: Calendar = Calendar.getInstance()): Boolean {
        val t = times(lat, lon, cal) ?: return fallbackNight(cal)
        val now = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        // النهار بين الشروق والغروب؛ وإن انقلب الترتيب (مناطق قطبية) نعود للافتراضي
        if (abs(t.setMin - t.riseMin) < 5) return fallbackNight(cal)
        return if (t.riseMin < t.setMin) {
            now < t.riseMin || now >= t.setMin
        } else {
            now >= t.setMin && now < t.riseMin
        }
    }

    // بلا موقع: ليل من السادسة مساءً حتى السادسة صباحاً
    fun fallbackNight(cal: Calendar = Calendar.getInstance()): Boolean {
        val h = cal.get(Calendar.HOUR_OF_DAY)
        return h >= 18 || h < 6
    }
}
