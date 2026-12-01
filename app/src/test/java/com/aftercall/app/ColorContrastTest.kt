package com.aftercall.app

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

// الماسح يحوّل الصورة إلى رمادي قبل أن يقرأ، فهو أعمى عن الألوان:
// لونان واضحان للعين قد تتقارب إضاءتهما فيصيران رمادياً واحداً
// ويختفي الرقم تماماً.
//
// هنا نأخذ صور الأرقام الحقيقية التي عندنا (وفيها كل الخانات من ٠
// إلى ٩ بخطوط وأحجام مختلفة) ونلوّنها: الحبر بلون والخلفية بلون.
// ثم نقيس كم يقرأ الماسح بالطريقتين: الإضاءة المعتادة، والإسقاط
// على أكبر تباين لوني.
class ColorContrastTest {

    private val net = DigitNet.load(File("src/main/assets/digits.bin").inputStream())

    private class Img(val px: IntArray, val w: Int, val h: Int)

    private fun gray(res: String): Triple<IntArray, Int, Int> {
        val d = java.io.DataInputStream(javaClass.classLoader!!.getResourceAsStream(res))
        val w = d.readInt()
        val h = d.readInt()
        val raw = ByteArray(w * h)
        d.readFully(raw)
        return Triple(IntArray(w * h) { raw[it].toInt() and 255 }, w, h)
    }

    // نلوّن صورة رمادية: الأغمق يصير لون الحبر والأفتح لون الخلفية
    private fun colorize(g: IntArray, w: Int, h: Int, fg: Int, bg: Int): Img {
        var lo = 255
        var hi = 0
        for (v in g) {
            if (v < lo) lo = v
            if (v > hi) hi = v
        }
        val span = (hi - lo).coerceAtLeast(1)
        val fr = (fg shr 16) and 255; val fgr = (fg shr 8) and 255; val fb = fg and 255
        val br = (bg shr 16) and 255; val bgr = (bg shr 8) and 255; val bb = bg and 255
        val out = IntArray(g.size)
        for (i in g.indices) {
            val t = (g[i] - lo).toFloat() / span          // 0 = حبر، 1 = خلفية
            val r = (fr + (br - fr) * t).toInt().coerceIn(0, 255)
            val gg = (fgr + (bgr - fgr) * t).toInt().coerceIn(0, 255)
            val b = (fb + (bb - fb) * t).toInt().coerceIn(0, 255)
            out[i] = (0xFF shl 24) or (r shl 16) or (gg shl 8) or b
        }
        return Img(out, w, h)
    }

    // نفس ما يفعله DigitOcr على الجهاز: قطبيتان، لأن الحبر قد يكون
    // أفتح من الخلفية. قياس بقطبية واحدة لا يمثّل التطبيق.
    private fun reads(g: IntArray, w: Int, h: Int): List<String> {
        val all = ArrayList<String>()
        for (inv in listOf(false, true)) {
            val src = if (inv) IntArray(g.size) { 255 - g[it] } else g
            for (div in intArrayOf(10, 7, 5)) all.addAll(DigitCore.read(src, w, h, net, (w / div) or 1))
        }
        return PhoneScan.findAll(null, all.joinToString("\n"))
    }

    private fun rgb(r: Int, g: Int, b: Int) = (r shl 16) or (g shl 8) or b

    private fun luminance(c: Int) =
        (77 * ((c shr 16) and 255) + 150 * ((c shr 8) and 255) + 29 * (c and 255)) shr 8

    // أزواج (حبر، خلفية). الأخيرة متقاربة الإضاءة عمداً.
    private val pairs = listOf(
        Triple("أسود على أبيض", rgb(0, 0, 0), rgb(255, 255, 255)),
        Triple("أبيض على أسود", rgb(255, 255, 255), rgb(0, 0, 0)),
        Triple("أبيض على أحمر", rgb(255, 255, 255), rgb(200, 20, 20)),
        Triple("أبيض على أزرق", rgb(255, 255, 255), rgb(20, 40, 160)),
        Triple("أبيض على أخضر", rgb(255, 255, 255), rgb(10, 110, 60)),
        Triple("أسود على أصفر", rgb(0, 0, 0), rgb(250, 220, 40)),
        Triple("أحمر على أبيض", rgb(190, 20, 20), rgb(255, 255, 255)),
        Triple("أزرق على أبيض", rgb(20, 40, 170), rgb(255, 255, 255)),
        Triple("أصفر على أزرق", rgb(250, 220, 40), rgb(20, 40, 160)),
        Triple("أبيض على رمادي", rgb(255, 255, 255), rgb(120, 120, 120)),
        Triple("أحمر على أخضر", rgb(190, 30, 30), rgb(20, 120, 50)),
        Triple("أحمر على رمادي", rgb(200, 25, 25), rgb(105, 105, 105)),
        Triple("أزرق على بني", rgb(40, 60, 190), rgb(120, 70, 20)),
        Triple("أخضر على رمادي", rgb(30, 140, 60), rgb(125, 125, 125)),
        Triple("بنفسجي على زيتوني", rgb(130, 40, 160), rgb(95, 100, 30)),
        Triple("برتقالي على سماوي", rgb(230, 120, 20), rgb(60, 170, 200))
    )

    private val cases = mapOf(
        "scan0.gray" to "07701234567",
        "scan1.gray" to "07801234567",
        "scan2.gray" to "07501234567",
        "scan3.gray" to "07901234567",
        "sign_white_on_red_1280.gray" to "07700155711"
    )

    @Test
    fun measureWhereTheScannerGoesBlind() {
        var hl = 0; var hp = 0; var total = 0
        var wrongL = 0; var wrongP = 0
        val lines = ArrayList<String>()
        val invented = LinkedHashSet<String>()

        for ((label, fg, bg) in pairs) {
            var pl = 0; var pp = 0; var n = 0
            for ((res, want) in cases) {
                val (g, w, h) = gray(res)
                val im = colorize(g, w, h, fg, bg)
                val gotL = reads(Gray.luma(im.px), w, h)
                val gotP = reads(Gray.principal(im.px), w, h)
                n++
                if (want in gotL) pl++
                if (want in gotP) pp++
                for (x in gotL) if (x != want) {
                    wrongL++; invented.add("إضاءة/$label/$res -> $x")
                }
                for (x in gotP) if (x != want) {
                    wrongP++; invented.add("تباين/$label/$res -> $x")
                }
            }
            hl += pl; hp += pp; total += n
            val dl = Math.abs(luminance(fg) - luminance(bg))
            lines.add(
                "COLORMATRIX %-20s فرق الإضاءة %3d  |  إضاءة %d/%d  تباين لوني %d/%d"
                    .format(label, dl, pl, n, pp, n)
            )
        }

        lines.forEach { println(it) }
        println("COLORMATRIX TOTAL إضاءة $hl/$total  تباين لوني $hp/$total")
        println("COLORMATRIX WRONG إضاءة $wrongL  تباين لوني $wrongP")
        invented.forEach { println("COLORMATRIX INVENTED $it") }
        assertTrue("ما تولّدت أي حالة", total > 0)
        // قياسنا: الإضاءة وحدها ٥٨/٨٠، ومع التباين اللوني ٨٠/٨٠.
        // نثبّت المكسب حتى لا يرجع العمى من حيث لا ندري.
        assertTrue(
            "التباين اللوني تراجع: $hp من $total (كان ٨٠/٨٠)",
            hp >= total - 2
        )
        assertTrue(
            "التباين اللوني صار أسوأ من الإضاءة: $hp مقابل $hl",
            hp >= hl
        )
    }
}
