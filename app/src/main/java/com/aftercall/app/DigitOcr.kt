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

    // invert = null ‏→ الشكلان معاً (للصور الملتقطة يدوياً ومن المعرض)
    // invert = false/true ‏→ شكل واحد (للمعاينة الحيّة، نبدّله بين لقطة وأخرى
    // حتى تبقى سرعة كل لقطة كما هي)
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
            if (invert != true) {
                for (div in intArrayOf(10, 7, 5)) out.addAll(DigitCore.read(g, w, h, n, (w / div) or 1))
            }
            if (invert != false) {
                val inv = IntArray(g.size) { 255 - g[it] }
                for (div in intArrayOf(10, 7, 5)) out.addAll(DigitCore.read(inv, w, h, n, (w / div) or 1))
            }
            out.toList()
        } catch (e: Throwable) {
            emptyList()
        }
    }
}
