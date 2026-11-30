package com.aftercall.app

import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

// الماسح يحوّل الصورة إلى رمادي قبل أن يقرأ، فهو أعمى عن الألوان:
// لونان واضحان للعين قد تتقارب إضاءتهما فيختفي الرقم تماماً.
//
// هنا نولّد الصور داخل الاختبار نفسه (لا ملفات بالمستودع): كل مدى
// الأرقام العراقية ٠٧٣ إلى ٠٧٩، بالأرقام اللاتينية والعربية، بخطوط
// وأحجام مختلفة، وعلى عشرات أزواج الألوان. ثم نقيس كم يقرأ الماسح
// بالطريقتين: الإضاءة المعتادة، والإسقاط على أكبر تباين لوني.
class ColorContrastTest {

    private val net = DigitNet.load(File("src/main/assets/digits.bin").inputStream())

    private fun arabicDigits(s: String) = s.map {
        if (it in '0'..'9') ('٠' + (it - '0')) else it
    }.joinToString("")

    private fun render(text: String, font: Font, fg: Color, bg: Color, pad: Int): BufferedImage {
        val probe = BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB)
        val fm = probe.createGraphics().also { it.font = font }.fontMetrics
        val w = fm.stringWidth(text) + pad * 2
        val h = fm.height + pad * 2
        val im = BufferedImage(w.coerceAtLeast(16), h.coerceAtLeast(16), BufferedImage.TYPE_INT_RGB)
        val g = im.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = bg
        g.fillRect(0, 0, im.width, im.height)
        g.color = fg
        g.font = font
        g.drawString(text, pad, pad + fm.ascent)
        g.dispose()
        return im
    }

    private fun pixels(im: BufferedImage): IntArray {
        val px = IntArray(im.width * im.height)
        im.getRGB(0, 0, im.width, im.height, px, 0, im.width)
        return px
    }

    private fun reads(g: IntArray, w: Int, h: Int): List<String> {
        val all = ArrayList<String>()
        for (div in intArrayOf(10, 7, 5)) all.addAll(DigitCore.read(g, w, h, net, (w / div) or 1))
        return PhoneScan.findAll(null, all.joinToString("\n"))
    }

    // أزواج (نص، خلفية). الأخيرة متقاربة الإضاءة عمداً: هذي هي
    // الحالات التي يُتوقع أن تعمى عنها الإضاءة المعتادة.
    private val pairs = listOf(
        "أسود على أبيض" to (Color(0, 0, 0) to Color(255, 255, 255)),
        "أبيض على أسود" to (Color(255, 255, 255) to Color(0, 0, 0)),
        "أبيض على أحمر" to (Color(255, 255, 255) to Color(200, 20, 20)),
        "أبيض على أزرق" to (Color(255, 255, 255) to Color(20, 40, 160)),
        "أبيض على أخضر" to (Color(255, 255, 255) to Color(10, 110, 60)),
        "أسود على أصفر" to (Color(0, 0, 0) to Color(250, 220, 40)),
        "أحمر على أبيض" to (Color(190, 20, 20) to Color(255, 255, 255)),
        "أزرق على أبيض" to (Color(20, 40, 170) to Color(255, 255, 255)),
        "أصفر على أزرق" to (Color(250, 220, 40) to Color(20, 40, 160)),
        "أبيض على رمادي" to (Color(255, 255, 255) to Color(120, 120, 120)),
        // إضاءة متقاربة، ولون مختلف تماماً
        "أحمر على أخضر" to (Color(190, 30, 30) to Color(20, 120, 50)),
        "أحمر على رمادي" to (Color(200, 25, 25) to Color(105, 105, 105)),
        "أزرق على بني" to (Color(40, 60, 190) to Color(120, 70, 20)),
        "أخضر على رمادي" to (Color(30, 140, 60) to Color(125, 125, 125)),
        "بنفسجي على زيتوني" to (Color(130, 40, 160) to Color(95, 100, 30)),
        "برتقالي على سماوي" to (Color(230, 120, 20) to Color(60, 170, 200))
    )

    private val numbers = listOf(
        "07301234567", "07412345678", "07512345678", "07612345678",
        "07712345678", "07812345678", "07912345678", "0770 015 5711"
    )

    private fun fonts(): List<Font> {
        val out = ArrayList<Font>()
        for (name in listOf(Font.SANS_SERIF, Font.SERIF, Font.MONOSPACED)) {
            for (style in listOf(Font.PLAIN, Font.BOLD)) {
                for (size in listOf(34, 48)) out.add(Font(name, style, size))
            }
        }
        return out
    }

    private class Score(var tried: Int = 0, var hit: Int = 0, var wrong: Int = 0)

    @Test
    fun measureWhereTheScannerGoesBlind() {
        val byPair = LinkedHashMap<String, Pair<Score, Score>>()
        val fs = fonts()

        for ((label, cols) in pairs) {
            val sLuma = Score()
            val sPca = Score()
            for (num in numbers) {
                val plain = num.replace(" ", "")
                for (arabic in listOf(false, true)) {
                    val text = if (arabic) arabicDigits(num) else num
                    for (f in fs) {
                        if (arabic && !f.canDisplay('٧')) continue
                        val im = render(text, f, cols.first, cols.second, 14)
                        val px = pixels(im)
                        for ((score, g) in listOf(
                            sLuma to Gray.luma(px),
                            sPca to Gray.principal(px)
                        )) {
                            score.tried++
                            val got = reads(g, im.width, im.height)
                            if (plain in got) score.hit++
                            if (got.any { it != plain }) score.wrong++
                        }
                    }
                }
            }
            byPair[label] = sLuma to sPca
        }

        println("COLORMATRIX ===== لون/خلفية : إضاءة -> تباين لوني =====")
        var tl = 0; var hl = 0; var wl = 0
        var tp = 0; var hp = 0; var wp = 0
        for ((label, s) in byPair) {
            val (l, p) = s
            tl += l.tried; hl += l.hit; wl += l.wrong
            tp += p.tried; hp += p.hit; wp += p.wrong
            println(
                "COLORMATRIX %-22s إضاءة %3d/%-3d  تباين %3d/%-3d  مخترع %d/%d"
                    .format(label, l.hit, l.tried, p.hit, p.tried, l.wrong, p.wrong)
            )
        }
        println("COLORMATRIX TOTAL إضاءة $hl/$tl  تباين $hp/$tp  مخترع-إضاءة $wl  مخترع-تباين $wp")

        assertTrue("ما تولّدت أي حالة", tl > 0)
    }
}
