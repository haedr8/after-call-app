package com.aftercall.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.View
import android.view.WindowInsets
import org.json.JSONArray
import org.json.JSONObject

class Tpl(val label: String, val text: String)

object Ui {
    // ألوان أيقونات شريط الحالة والتنقّل تتبع الوضع، وإلا اختفت
    // الأيقونات الداكنة على خلفية داكنة.
    fun bars(a: android.app.Activity) {
        try {
            val w = a.window
            // الأشرطة شفافة من الثيم (Haulni.Light/Dark)، ولون الخلفية يبين وراها
            w.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(T.BG))
            val dec = w.decorView
            // نفس سلوك أندرويد 15 فما فوق على كل النسخ
            if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false)
            barIcons(w, dec)
            // مرة ثانية بعد ما تلتصق النافذة: الضبط قبلها كان ينمحي،
            // فتطلع الساعة وزر الرجوع بيض على خلفية فاتحة
            dec.post { barIcons(w, dec) }
        } catch (e: Exception) {
        }
    }

    private fun barIcons(w: android.view.Window, dec: View) {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                val mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                w.insetsController?.setSystemBarsAppearance(if (T.dark) 0 else mask, mask)
            } else {
                var f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                if (!T.dark) f = f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                    View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                @Suppress("DEPRECATION")
                dec.systemUiVisibility = f
            }
        } catch (e: Exception) {
        }
    }

    fun fit(v: View, side: Int, vert: Int) {
        v.setOnApplyWindowInsetsListener { view, ins ->
            val top: Int
            val bottom: Int
            if (Build.VERSION.SDK_INT >= 30) {
                // أشرطة النظام + نتوء الكاميرا، حتى لا يختفي شيء خلفهما
                // على أندرويد 15 فما فوق حيث تمتد الشاشة للحواف.
                val b = ins.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                )
                top = b.top
                // ومع لوحة المفاتيح، وإلا غطّت آخر القائمة
                bottom = maxOf(b.bottom, ins.getInsets(WindowInsets.Type.ime()).bottom)
            } else {
                @Suppress("DEPRECATION")
                top = ins.systemWindowInsetTop
                @Suppress("DEPRECATION")
                bottom = ins.systemWindowInsetBottom
            }
            // داخل قائمة تنسحب: الحشو على القائمة نفسها، حتى ما يمر المحتوى
            // ورا الساعة والبطارية وتختلط الكتابة
            val p = view.parent
            if (p is android.widget.ScrollView) {
                p.setPadding(0, top, 0, bottom)
                view.setPadding(side, vert, side, vert)
            } else {
                if (view is android.widget.ListView) view.clipToPadding = true
                view.setPadding(side, top + vert, side, bottom + vert)
            }
            ins
        }
    }
}

object Store {
    const val WA = "com.whatsapp"
    const val WA_B = "com.whatsapp.w4b"

    private fun sp(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private fun notes(c: Context) = c.getSharedPreferences("notes", Context.MODE_PRIVATE)

    fun defaults(): List<Tpl> = listOf(
        Tpl("طلب لوكيشن", "السلام عليكم، ممكن تدزّلي اللوكيشن (الموقع)؟"),
        Tpl("باركود / نداء", "السلام عليكم، ممكن تدزّلي الباركود أو تسوّيلي نداء حتى أدخل للمجمّع؟"),
        Tpl("واتساب", "السلام عليكم"),
        Tpl("وصلت", "السلام عليكم، وصلت عند الباب."),
        Tpl("بالطريق", "السلام عليكم، أنا بالطريق إلك.")
    )

    // نصوص الإصدارات السابقة: إذا المستخدم ما غيّرها نستبدلها بالنصوص المصححة
    private val oldDefaultTexts = listOf(
        "سلام عليكم، دز لي لوكيشن (موقع)",
        "سلام عليكم، ممكن تدز لي باركود أو تسوي لي نداء حتى أدخل للمجمع",
        "السلام عليكم",
        "سلام عليكم، وصلت عند الباب",
        "سلام عليكم، أنا بالطريق إلك"
    )

    // نفس pretty لكن معزول باتجاه LTR حتى لا تنقلب مجموعات الرقم داخل نص عربي
    fun prettyLtr(n: String): String = "\u2066" + pretty(n) + "\u2069"

    // رقم عراقي بصيغة محلية مقسمة: 0770 123 4567
    fun pretty(n: String): String {
        val d = ascii(n).filter { it in '0'..'9' }
        val loc = when {
            d.length == 15 && d.startsWith("009647") -> "0" + d.drop(5)
            d.length == 13 && d.startsWith("9647") -> "0" + d.drop(3)
            d.length == 14 && d.startsWith("96407") -> d.drop(3)
            d.length == 10 && d.startsWith("7") -> "0$d"
            else -> d
        }
        return if (loc.length == 11 && loc.startsWith("07")) {
            loc.substring(0, 4) + " " + loc.substring(4, 7) + " " + loc.substring(7)
        } else n
    }

    fun templates(c: Context): List<Tpl> {
        val raw = sp(c).getString("tpl", null) ?: return defaults()
        return try {
            val a = JSONArray(raw)
            val l = ArrayList<Tpl>()
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                l.add(Tpl(o.getString("l"), o.getString("t")))
            }
            if (l.isEmpty() || l.map { it.text } == oldDefaultTexts) defaults() else l
        } catch (e: Exception) {
            defaults()
        }
    }

    fun saveTemplates(c: Context, l: List<Tpl>) {
        val a = JSONArray()
        for (t in l) a.put(JSONObject().put("l", t.label).put("t", t.text))
        sp(c).edit().putString("tpl", a.toString()).apply()
    }

    fun resetTemplates(c: Context) {
        sp(c).edit().remove("tpl").apply()
    }

    fun getBool(c: Context, k: String, d: Boolean): Boolean = sp(c).getBoolean(k, d)

    fun setBool(c: Context, k: String, v: Boolean) {
        sp(c).edit().putBoolean(k, v).apply()
    }

    fun allows(c: Context, type: Int): Boolean = when (type) {
        1 -> getBool(c, "in", true)
        2 -> getBool(c, "out", true)
        3, 5 -> getBool(c, "missed", true)
        else -> true
    }

    // ---- اختيار واتساب (العادي / للأعمال) ----
    fun waPref(c: Context): String = sp(c).getString("wa", "auto") ?: "auto"

    fun setWaPref(c: Context, v: String) {
        sp(c).edit().putString("wa", v).apply()
    }

    fun isInstalled(c: Context, pkg: String): Boolean {
        return try {
            c.packageManager.getPackageInfo(pkg, 0)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun waPackage(c: Context): String? = when (waPref(c)) {
        "regular" -> WA
        "business" -> WA_B
        else -> if (isInstalled(c, WA)) WA else if (isInstalled(c, WA_B)) WA_B else null
    }

    fun waIntent(c: Context, number: String, text: String, pkg: String?): Intent {
        // بدون رقم: المستخدم يختار المحادثة من واتساب نفسه. كان يفتح رقم «964»
        // الناقص فيطلع خطأ من واتساب.
        if (number.isBlank()) {
            if (text.isBlank()) {
                val home = pkg?.let { c.packageManager.getLaunchIntentForPackage(it) }
                if (home != null) return home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (pkg != null) {
                return Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(pkg)
                    .putExtra(Intent.EXTRA_TEXT, text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/?text=" + Uri.encode(text)))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val url = "https://wa.me/" + waNumber(c, number) +
            (if (text.isBlank()) "" else "?text=" + Uri.encode(text))
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (pkg != null) i.setPackage(pkg)
        return i
    }

    // ---- ملاحظات الأرقام ----
    private fun key(number: String): String {
        val d = ascii(number).filter { it in '0'..'9' }
        return if (d.length > 9) d.takeLast(9) else d
    }

    fun getNote(c: Context, number: String): String {
        val k = key(number)
        if (k.isEmpty()) return ""
        return notes(c).getString(k, "") ?: ""
    }

    fun setNote(c: Context, number: String, text: String) {
        val k = key(number)
        if (k.isEmpty()) return
        val ed = notes(c).edit()
        if (text.isBlank()) ed.remove(k) else ed.putString(k, text.trim())
        ed.apply()
    }

    // ---- ذاكرة العنوان ----
    // العنوان في العراق علامات لا شوارع مرقّمة، والزبون يتكرر. فنحفظ مع كل
    // رقم وصفَ الباب وموقعه على الخريطة، ويظهران تلقائياً في أي مكالمة
    // قادمة من نفس الرقم. كل ذلك على الجهاز ولا يغادره.
    class Addr(val text: String, val lat: Double, val lon: Double, val at: Long) {
        val hasLoc: Boolean get() = lat != 0.0 || lon != 0.0
        val isEmpty: Boolean get() = text.isBlank() && !hasLoc
    }

    fun getAddr(c: Context, number: String): Addr {
        val k = key(number)
        if (k.isEmpty()) return Addr("", 0.0, 0.0, 0L)
        // القراءة من all لا من getFloat: الاستعادة القديمة من الحافظة كانت
        // تحفظ الموقع كنص، فينهار التطبيق من يفتح رقم الزبون. هذي تقرأ الاثنين.
        val m = notes(c).all
        return Addr(
            m[k]?.toString() ?: "",
            m["$k#lat"]?.toString()?.toDoubleOrNull() ?: 0.0,
            m["$k#lon"]?.toString()?.toDoubleOrNull() ?: 0.0,
            m["$k#at"]?.toString()?.toLongOrNull() ?: 0L
        )
    }

    fun setAddrLoc(c: Context, number: String, lat: Double, lon: Double) {
        val k = key(number)
        if (k.isEmpty()) return
        notes(c).edit()
            .putFloat("$k#lat", lat.toFloat())
            .putFloat("$k#lon", lon.toFloat())
            .putLong("$k#at", System.currentTimeMillis())
            .apply()
    }

    fun clearAddr(c: Context, number: String) {
        val k = key(number)
        if (k.isEmpty()) return
        notes(c).edit().remove(k).remove("$k#lat").remove("$k#lon").remove("$k#at").apply()
    }

    // عدد الأرقام التي لها عنوان محفوظ
    fun addrCount(c: Context): Int =
        notes(c).all.keys.count { !it.contains('#') }

    // دولة الشريحة (مثل iq أو eg) لتحويل الأرقام المحلية للصيغة الدولية
    private fun countryIso(c: Context): String {
        return try {
            val tm = c.getSystemService(Context.TELEPHONY_SERVICE) as android.telephony.TelephonyManager
            val s = tm.simCountryIso
            val n = tm.networkCountryIso
            val iso = if (!s.isNullOrEmpty()) s else n
            if (iso.isNullOrEmpty()) "IQ" else iso.uppercase()
        } catch (e: Exception) {
            "IQ"
        }
    }

    fun ascii(s: String): String {
        val sb = StringBuilder()
        for (ch in s) {
            val d = Character.digit(ch, 10)
            if (d >= 0) sb.append(('0' + d)) else if (ch == '+') sb.append('+')
        }
        return sb.toString()
    }

    fun cleanPhone(s: String): String {
        val a = ascii(s.trim())
        return a.filter { it in '0'..'9' || it == '+' || it == '*' || it == '#' }
    }

    fun waNumber(c: Context, number: String): String {
        val raw = ascii(number.replace("(0)", "").trim())
        val digits = raw.filter { it in '0'..'9' }
        var out: String
        if (raw.startsWith("+")) out = digits
        else if (digits.startsWith("00")) out = digits.drop(2)
        else {
            var e = ""
            try {
                e = (android.telephony.PhoneNumberUtils.formatNumberToE164(raw, countryIso(c)) ?: "").filter { it in '0'..'9' }
            } catch (x: Exception) { }
            out = if (e.isNotEmpty()) e
            else if (digits.startsWith("0")) "964" + digits.drop(1)
            else if (digits.length <= 10) "964" + digits
            else digits
        }
        if (out.startsWith("9640")) out = "964" + out.drop(4)
        return out
    }

    private val boolKeys = listOf("in", "out", "missed")

    fun backup(c: Context): String {
        val o = JSONObject()
        val a = JSONArray()
        for (t in templates(c)) a.put(JSONObject().put("l", t.label).put("t", t.text))
        o.put("templates", a)
        val n = JSONObject()
        for ((k, v) in notes(c).all) n.put(k, v.toString())
        o.put("notes", n)
        for (k in boolKeys) o.put(k, getBool(c, k, true))
        o.put("wa", waPref(c))
        return "حولني-نسخة:" + o.toString()
    }

    fun restore(c: Context, text: String): Boolean {
        return try {
            val o = JSONObject(text.trim().removePrefix("حولني-نسخة:"))
            val a = o.getJSONArray("templates")
            val l = ArrayList<Tpl>()
            for (i in 0 until a.length()) {
                val t = a.getJSONObject(i)
                l.add(Tpl(t.getString("l"), t.getString("t")))
            }
            if (l.isNotEmpty()) saveTemplates(c, l)
            val n = o.getJSONObject("notes")
            val ed = notes(c).edit()
            val ks = n.keys()
            while (ks.hasNext()) {
                val k = ks.next()
                val v = n.getString(k)
                when {
                    k.endsWith("#lat") || k.endsWith("#lon") -> v.toFloatOrNull()?.let { ed.putFloat(k, it) }
                    k.endsWith("#at") -> v.toLongOrNull()?.let { ed.putLong(k, it) }
                    else -> ed.putString(k, v)
                }
            }
            ed.apply()
            for (k in boolKeys) {
                if (o.has(k)) setBool(c, k, o.getBoolean(k))
            }
            if (o.has("wa")) setWaPref(c, o.getString("wa"))
            true
        } catch (e: Exception) {
            false
        }
    }
}
