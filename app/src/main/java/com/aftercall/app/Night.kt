package com.aftercall.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.location.LocationManager

// يقرر متى يصير التطبيق داكناً.
//
// الوضع الافتراضي «تلقائي»: يحسب الغروب والشروق من موقعك على الجهاز
// نفسه، بلا إنترنت. وإن لم يعرف موقعك، يعتمد من السادسة مساءً حتى
// السادسة صباحاً.
object Night {

    const val AUTO = "auto"
    const val LIGHT = "light"
    const val DARK = "dark"
    const val SYSTEM = "system"

    private const val KEY = "theme_mode"
    private const val KEY_LAT = "sun_lat"
    private const val KEY_LON = "sun_lon"

    private fun p(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun mode(c: Context): String = p(c).getString(KEY, AUTO) ?: AUTO

    fun setMode(c: Context, m: String) {
        p(c).edit().putString(KEY, m).apply()
        cachedAt = 0L
    }

    fun label(m: String): String = when (m) {
        LIGHT -> "فاتح دائماً"
        DARK -> "داكن دائماً"
        SYSTEM -> "حسب إعداد الهاتف"
        else -> "تلقائي (غروب وشروق الشمس)"
    }

    // تُستدعى عند فتح كل شاشة، فنحفظ النتيجة دقيقة بدل قراءة الموقع كل مرة
    private var cached = false
    private var cachedAt = 0L
    private var cachedMode = ""

    fun isDark(c: Context): Boolean {
        val m = mode(c)
        val now = System.currentTimeMillis()
        if (m == cachedMode && now - cachedAt < 60_000L) return cached
        cached = when (m) {
            LIGHT -> false
            DARK -> true
            SYSTEM -> systemDark(c)
            else -> autoDark(c)
        }
        cachedMode = m
        cachedAt = now
        return cached
    }

    // بعد استعادة نسخة احتياطية تتغيّر الإعدادات من تحتنا
    fun invalidate() {
        cachedAt = 0L
    }

    private fun systemDark(c: Context): Boolean =
        (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private fun autoDark(c: Context): Boolean {
        val ll = location(c) ?: return Sun.fallbackNight()
        return Sun.isNight(ll.first, ll.second)
    }

    // آخر موقع معروف، ويُحفظ ليعمل الحساب لاحقاً بلا تشغيل GPS
    private fun location(c: Context): Pair<Double, Double>? {
        val sp = p(c)
        val fresh = readLocation(c)
        if (fresh != null) {
            sp.edit()
                .putFloat(KEY_LAT, fresh.first.toFloat())
                .putFloat(KEY_LON, fresh.second.toFloat())
                .apply()
            return fresh
        }
        val lat = sp.getFloat(KEY_LAT, 0f)
        val lon = sp.getFloat(KEY_LON, 0f)
        return if (lat == 0f && lon == 0f) null else Pair(lat.toDouble(), lon.toDouble())
    }

    private fun readLocation(c: Context): Pair<Double, Double>? {
        val ok = c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!ok) return null
        return try {
            val lm = c.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            var best: android.location.Location? = null
            for (prov in lm.getProviders(true)) {
                val l = lm.getLastKnownLocation(prov) ?: continue
                if (best == null || l.time > best!!.time) best = l
            }
            best?.let { Pair(it.latitude, it.longitude) }
        } catch (e: Exception) {
            null
        }
    }

    // وصف قصير يُعرض في الإعدادات
    fun describe(c: Context): String {
        if (mode(c) != AUTO) return label(mode(c))
        val ll = location(c) ?: return "تلقائي — بلا موقع، يعتمد 6 مساءً إلى 6 صباحاً"
        val t = Sun.times(ll.first, ll.second) ?: return "تلقائي"
        fun hm(m: Int) = String.format(java.util.Locale.US, "%02d:%02d", m / 60, m % 60)
        return "تلقائي — الشروق " + hm(t.riseMin) + " والغروب " + hm(t.setMin)
    }
}
