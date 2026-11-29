package com.aftercall.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// اختبارات متانة قارئ الأرقام: نأخذ الصور الحقيقية ونفسدها عمداً
// (ميلان، تشويش، إضاءة، تصغير، ضوضاء) ثم نتأكد من شيئين:
//   1) القارئ لا يخترع رقماً خاطئاً أبداً — وهذا الأهم، لأن رقماً غلطاً
//      أسوأ من لا رقم.
//   2) لا تنخفض نسبة القراءة الصحيحة عن المستوى المقاس اليوم.
class DigitRobustTest {

    private val net = DigitNet.load(File("src/main/assets/digits.bin").inputStream())

    private class Img(val g: IntArray, val w: Int, val h: Int)

    private fun load(res: String): Img {
        val d = java.io.DataInputStream(javaClass.classLoader!!.getResourceAsStream(res))
        val w = d.readInt()
        val h = d.readInt()
        val raw = ByteArray(w * h)
        d.readFully(raw)
        return Img(IntArray(w * h) { raw[it].toInt() and 255 }, w, h)
    }

    private fun read(i: Img): List<String> {
        val all = ArrayList<String>()
        for (div in intArrayOf(10, 7, 5)) all.addAll(DigitCore.read(i.g, i.w, i.h, net, (i.w / div) or 1))
        return PhoneScan.findAll(null, all.joinToString("\n"))
    }

    // ---------- تشويهات ----------

    private fun blur(i: Img, r: Int): Img {
        val out = IntArray(i.w * i.h)
        for (y in 0 until i.h) {
            for (x in 0 until i.w) {
                var s = 0
                var n = 0
                for (dy in -r..r) for (dx in -r..r) {
                    val xx = x + dx
                    val yy = y + dy
                    if (xx in 0 until i.w && yy in 0 until i.h) {
                        s += i.g[yy * i.w + xx]; n++
                    }
                }
                out[y * i.w + x] = s / n
            }
        }
        return Img(out, i.w, i.h)
    }

    private fun light(i: Img, mul: Double, add: Int) =
        Img(IntArray(i.w * i.h) { (i.g[it] * mul + add).toInt().coerceIn(0, 255) }, i.w, i.h)

    private fun scale(i: Img, f: Double): Img {
        val w = (i.w * f).toInt().coerceAtLeast(8)
        val h = (i.h * f).toInt().coerceAtLeast(8)
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val sx = (x / f).toInt().coerceIn(0, i.w - 1)
            val sy = (y / f).toInt().coerceIn(0, i.h - 1)
            out[y * w + x] = i.g[sy * i.w + sx]
        }
        return Img(out, w, h)
    }

    private fun noise(i: Img, amp: Int): Img {
        val r = java.util.Random(7)
        return Img(IntArray(i.w * i.h) { (i.g[it] + r.nextInt(2 * amp + 1) - amp).coerceIn(0, 255) }, i.w, i.h)
    }

    // ميلان بسيط: إزاحة كل سطر أفقياً
    private fun tilt(i: Img, px: Int): Img {
        val out = IntArray(i.w * i.h) { 255 }
        for (y in 0 until i.h) {
            val sh = (px * (y.toDouble() / i.h - 0.5) * 2).toInt()
            for (x in 0 until i.w) {
                val sx = x - sh
                if (sx in 0 until i.w) out[y * i.w + x] = i.g[y * i.w + sx]
            }
        }
        return Img(out, i.w, i.h)
    }

    private val cases = listOf(
        "scan0.gray" to "07701234567",
        "scan1.gray" to "07801234567",
        "scan2.gray" to "07501234567",
        "scan3.gray" to "07901234567"
    )

    private fun variants(i: Img): List<Pair<String, Img>> = listOf(
        "original" to i,
        "blur1" to blur(i, 1),
        "blur2" to blur(i, 2),
        "dark" to light(i, 0.65, 0),
        "bright" to light(i, 1.0, 55),
        "lowcontrast" to light(i, 0.5, 70),
        "small85" to scale(i, 0.85),
        "small70" to scale(i, 0.70),
        "noise12" to noise(i, 12),
        "noise25" to noise(i, 25),
        "tilt6" to tilt(i, 6),
        "tilt12" to tilt(i, 12)
    )

    // الخاصية الأهم: لا رقم عراقي خاطئ مهما ساءت الصورة.
    //
    // الأرقام التي تبدأ بـ + تُستثنى هنا فقط لأن التحقق منها يحتاج مكتبة
    // libphonenumber التي لا تُحمَّل خارج الجهاز؛ على الجهاز تمر كل نتيجة
    // دولية على المكتبة وتُرفض إن لم تكن رقماً صحيحاً في بلدها.
    @Test
    fun neverInventsAWrongIraqiNumber() {
        val wrong = ArrayList<String>()
        for ((res, expect) in cases) {
            val img = load(res)
            for ((name, v) in variants(img)) {
                for (n in read(v)) if (n != expect && !n.startsWith("+")) wrong.add("$res/$name -> $n")
            }
        }
        assertEquals("أرقام عراقية خاطئة: $wrong", 0, wrong.size)
    }

    // نسبة القراءة الصحيحة لا تنخفض عن المستوى المقاس.
    @Test
    fun keepsReadingRateUnderDamage() {
        var hit = 0
        var total = 0
        val missed = ArrayList<String>()
        for ((res, expect) in cases) {
            val img = load(res)
            for ((name, v) in variants(img)) {
                total++
                if (read(v).contains(expect)) hit++ else missed.add("$res/$name")
            }
        }
        println("ROBUST SCORE: $hit / $total   missed=$missed")
        assertTrue("نسبة القراءة انخفضت: $hit من $total، الفائت: $missed", hit >= MIN_HITS)
    }

    // الصورة الأصلية يجب أن تُقرأ دائماً.
    @Test
    fun readsEveryOriginal() {
        for ((res, expect) in cases) {
            assertTrue("$res لم يُقرأ", read(load(res)).contains(expect))
        }
    }

    companion object {
        // المستوى المقاس فعلياً في البناء 214 (46 من 48، والفائت: صورة واحدة مع إضاءة زائدة وأخرى بتباين منخفض)؛ يُرفع إذا تحسّن القارئ، ولا يُخفَّض.
        private const val MIN_HITS = 46
    }
}
