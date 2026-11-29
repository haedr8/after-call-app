package com.aftercall.app

import android.content.Context
import android.graphics.Bitmap

// قارئ الأرقام العربية على الجهاز بدون إنترنت. يجرّب ثلاث عتبات محلية ويجمع النتائج.
//
// الأرقام تأتي بشكلين: حبر غامق على خلفية فاتحة (ورقة، فاتورة)، أو أرقام
// بيضاء على خلفية ملوّنة غامقة (لافتات المحلات، ملصقات الطلبات). القارئ
// يبحث عن الغامق، فالشكل الثاني يحتاج قلب التدرّج قبل القراءة.
class DigitOcr(ctx: Context) {
    private val net: DigitNet? = try {
        ctx.applicationContext.assets.open("digits.bin").use { DigitNet.load(it) }
    } catch (e: Throwable) {
        null
    }

    val ready: Boolean get() = net != null

    // آخر ما قرأته الشبكة قبل التحقق، لعرضه عند تعذّر إيجاد رقم صحيح
    @Volatile var lastRaw: String = ""
        private set

    // نوافذ عتبة متعددة: الصغيرة تناسب الأرقام الصغيرة والبعيدة، والكبيرة
    // الأرقام القريبة. مرتّبة بالأرخص والأكثر نجاحاً أولاً، والبحث يتوقف
    // عند أول رقم صحيح فلا تكلّف الزوائد شيئاً عند النجاح المبكر.
    private val DIVS = intArrayOf(5, 10, 20, 7, 14)

    // هل الحبر أفتح من الخلفية؟ النص أقلية من البكسلات، فنقارن عدد البكسلات
    // الفاتحة بعدد الغامقة حول المتوسط.
    private fun inkIsLight(g: IntArray): Boolean {
        var sum = 0L
        for (v in g) sum += v
        val mean = (sum / g.size).toInt()
        var dark = 0
        var light = 0
        for (v in g) {
            if (v < mean - 25) dark++ else if (v > mean + 25) light++
        }
        return light in 1 until dark
    }

    // invert = null ‏→ يختار الشكل تلقائياً ويتوقف عند النجاح (الوضع المعتاد)
    // invert = false/true ‏→ شكل واحد محدّد
    fun read(src: Bitmap, maxW: Int = 1280, invert: Boolean? = null): List<String> {
        val n = net ?: return emptyList()
        return try {
            var b = src
            if (b.width > maxW) {
                b = Bitmap.createScaledBitmap(b, maxW, (b.height * maxW.toFloat() / b.width).toInt().coerceAtLeast(1), true)
            }
            val w = b.width
            val h = b.height
            val px = IntArray(w * h)
            b.getPixels(px, 0, w, 0, 0, w, h)
            val g = IntArray(w * h)
            for (i in px.indices) {
                val p = px[i]
                g[i] = (77 * ((p shr 16) and 255) + 150 * ((p shr 8) and 255) + 29 * (p and 255)) shr 8
            }
            val out = LinkedHashSet<String>()
            if (invert != null) {
                val src = if (invert) IntArray(g.size) { 255 - g[it] } else g
                for (div in DIVS) out.addAll(DigitCore.read(src, w, h, n, (w / div) or 1))
                return out.toList()
            }
            // نرتّب الشكلين حسب لون الحبر الغالب، ونتوقف عند أول شكل يعطي رقماً
            // طويلاً. فالصورة العادية تكلّف ثلاث قراءات كما كانت، لا ستاً.
            val first = inkIsLight(g)
            outer@ for (pass in 0..1) {
                val inv = if (pass == 0) first else !first
                val src = if (inv) IntArray(g.size) { 255 - g[it] } else g
                for (div in DIVS) {
                    out.addAll(DigitCore.read(src, w, h, n, (w / div) or 1))
                    // نتوقف أول ما يظهر رقم صحيح فعلاً، لا مجرد سلسلة أرقام
                    if (PhoneScan.findAll(null, out.joinToString("\n")).isNotEmpty()) break@outer
                }
            }
            lastRaw = out.joinToString(" ")
            out.toList()
        } catch (e: Throwable) {
            emptyList()
        }
    }
}
