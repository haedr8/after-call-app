package com.aftercall.app

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

// اللافتة بالقياس الذي تصله الكاميرا فعلاً: إطار 1280×720 يُدار إلى
// 720×1280، ثم يُقص 42% من وسطه = 720×537. الأرقام هنا بارتفاع ~66 بكسل
// لا 160، وهذا ما يراه التطبيق على الجهاز.
class FrameScaleTest {

    private val net = DigitNet.load(File("src/main/assets/digits.bin").inputStream())

    private fun load(res: String): Triple<IntArray, Int, Int> {
        val d = java.io.DataInputStream(javaClass.classLoader!!.getResourceAsStream(res))
        val w = d.readInt()
        val h = d.readInt()
        val raw = ByteArray(w * h)
        d.readFully(raw)
        return Triple(IntArray(w * h) { raw[it].toInt() and 255 }, w, h)
    }

    @Test
    fun readsTheSignAtRealCameraScale() {
        val (g, w, h) = load("sign_frame_720.gray")
        val inv = IntArray(g.size) { 255 - g[it] }
        val all = ArrayList<String>()
        for (div in intArrayOf(20, 14, 10, 7, 5, 3)) {
            val a = DigitCore.read(inv, w, h, net, (w / div) or 1)
            val b = DigitCore.read(g, w, h, net, (w / div) or 1)
            println("FRAME div=$div win=${(w / div) or 1} inv=$a nor=$b")
            all.addAll(a); all.addAll(b)
        }
        val got = PhoneScan.findAll(null, all.joinToString("\n"))
        println("FRAME result=$got")
        assertTrue("لم يُقرأ الرقم بقياس الكاميرا الحقيقي: $got", got.contains("07700155711"))
    }
}
