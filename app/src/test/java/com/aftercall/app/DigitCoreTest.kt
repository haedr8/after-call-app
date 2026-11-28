package com.aftercall.app

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class DigitCoreTest {
    private val net = DigitNet.load(File("src/main/assets/digits.bin").inputStream())

    private fun scan(res: String): List<String> {
        val d = java.io.DataInputStream(javaClass.classLoader!!.getResourceAsStream(res))
        val w = d.readInt()
        val h = d.readInt()
        val raw = ByteArray(w * h)
        d.readFully(raw)
        val g = IntArray(w * h) { raw[it].toInt() and 255 }
        val all = ArrayList<String>()
        for (div in intArrayOf(10, 7, 5)) all.addAll(DigitCore.read(g, w, h, net, (w / div) or 1))
        return PhoneScan.findAll(null, all.joinToString("\n"))
    }

    // صور مولّدة بأرقام وهمية: +964 مع مسافات وميلان، بدون صفر، خط رفيع مع مسافات، رقم ملتصق
    @Test fun internationalWithSpacesTilted() = assertTrue(scan("scan0.gray").contains("07701234567"))
    @Test fun withoutLeadingZero() = assertTrue(scan("scan1.gray").contains("07801234567"))
    @Test fun thinFontWithSpaces() = assertTrue(scan("scan2.gray").contains("07501234567"))
    @Test fun boldCondensed() = assertTrue(scan("scan3.gray").contains("07901234567"))
    @Test fun noWrongNumbers() {
        for (i in 0..3) assertTrue(scan("scan$i.gray").size <= 1)
    }

    @Test fun readsArabicDigitsFromImage() {
        val net = DigitNet.load(File("src/main/assets/digits.bin").inputStream())
        val d = java.io.DataInputStream(javaClass.classLoader!!.getResourceAsStream("fake_number.gray"))
        val w = d.readInt()
        val h = d.readInt()
        val raw = ByteArray(w * h)
        d.readFully(raw)
        val g = IntArray(w * h) { raw[it].toInt() and 255 }
        val all = ArrayList<String>()
        for (div in intArrayOf(10, 7, 5)) all.addAll(DigitCore.read(g, w, h, net, (w / div) or 1))
        val nums = PhoneScan.findAll(null, all.joinToString("\n"))
        assertTrue("got $all -> $nums", nums.contains("07701234567"))
    }
}
