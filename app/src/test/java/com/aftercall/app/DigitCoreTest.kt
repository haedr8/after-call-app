package com.aftercall.app

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class DigitCoreTest {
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
