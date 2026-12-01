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
    // أرقام مؤكّدة من صورة من المعرض.
    //
    // الماسح العربي قد يقرأ نصاً لاتينياً أو زخرفة فيطلّع سلسلة أرقام
    // تصادف أنها تشبه رقم هاتف عراقي. حصل هذا فعلاً مع وصل مطعم: طلع
    // رقم غير موجود بالورقة إطلاقاً، والمستخدم كاد يتصل به.
    //
    // الرقم الحقيقي يُقرأ نفسه عبر عدة مقاييس (٤ إلى ٥ من أصل ١٠ في
    // قياساتنا)، أما المخترع فيظهر مرة واحدة من مقياس واحد. فلا نقبل
    // إلا ما تكرر مرتين فأكثر.
    fun readConfirmed(ctx: android.content.Context?, src: Bitmap, maxW: Int = 1280): List<String> {
        val n = net ?: return emptyList()
        return try {
            val b = scaled(src, maxW)
            val px = pixelsOf(b)
            val w = b.width
            val h = b.height
            val tally = LinkedHashMap<String, Int>()
            // طريقتان لرؤية الصورة: الإضاءة المعتادة، والإسقاط على أكبر
            // تباين لوني الذي يكشف ما تخفيه الإضاءة (أحمر على أخضر مثلاً)
            for (g in listOf(Gray.luma(px), Gray.principal(px))) {
                for (inv in listOf(false, true)) {
                    val s2 = if (inv) IntArray(g.size) { 255 - g[it] } else g
                    for (div in DIVS) {
                        val lines = DigitCore.read(s2, w, h, n, (w / div) or 1)
                        if (lines.isEmpty()) continue
                        for (num in PhoneScan.findAll(ctx, lines.joinToString("\n")).toSet()) {
                            tally[num] = (tally[num] ?: 0) + 1
                        }
                    }
                }
            }
            tally.entries.filter { it.value >= MIN_AGREE }.map { it.key }
        } catch (e: Throwable) {
            emptyList()
        }
    }

    private val MIN_AGREE = 2

    private fun scaled(src: Bitmap, maxW: Int): Bitmap {
        if (src.width <= maxW) return src
        return Bitmap.createScaledBitmap(
            src, maxW, (src.height * maxW.toFloat() / src.width).toInt().coerceAtLeast(1), true
        )
    }

    private fun pixelsOf(b: Bitmap): IntArray {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return px
    }

    fun read(src: Bitmap, maxW: Int = 1280, invert: Boolean? = null): List<String> {
        val n = net ?: return emptyList()
        return try {
            var b = src
            if (b.width > maxW) {
                b = Bitmap.createScaledBitmap(b, maxW, (b.height * maxW.toFloat() / b.width).toInt().coerceAtLeast(1), true)
            }
            val w = b.width
            val h = b.height
            val px = pixelsOf(b)
            val g = Gray.luma(px)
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
            // لم تُجدِ الإضاءة: قد يكون اللونان متقاربي الإضاءة ومختلفين
            // تماماً (أحمر على أخضر). نعيد المحاولة باتجاه أكبر تباين لوني.
            if (PhoneScan.findAll(null, out.joinToString("\n")).isEmpty()) {
                val p2 = Gray.principal(px)
                second@ for (inv in listOf(false, true)) {
                    val src = if (inv) IntArray(p2.size) { 255 - p2[it] } else p2
                    for (div in DIVS) {
                        out.addAll(DigitCore.read(src, w, h, n, (w / div) or 1))
                        if (PhoneScan.findAll(null, out.joinToString("\n")).isNotEmpty()) break@second
                    }
                }
            }
            out.toList()
        } catch (e: Throwable) {
            emptyList()
        }
    }
}
