package com.aftercall.app

import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertTrue
import org.junit.Test

class DigitCoreTest {
    @Test fun readsArabicDigitsFromImage() {
        val net = DigitNet.load(File("src/main/assets/digits.bin").inputStream())
        val img = ImageIO.read(javaClass.classLoader!!.getResource("fake_number.png"))
        val w = img.width
        val h = img.height
        val g = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val p = img.getRGB(x, y)
            g[y * w + x] = (77 * ((p shr 16) and 255) + 150 * ((p shr 8) and 255) + 29 * (p and 255)) shr 8
        }
        val all = ArrayList<String>()
        for (div in intArrayOf(10, 7, 5)) all.addAll(DigitCore.read(g, w, h, net, (w / div) or 1))
        val nums = PhoneScan.findAll(null, all.joinToString("\n"))
        assertTrue("got $all -> $nums", nums.contains("07701234567"))
    }
}
