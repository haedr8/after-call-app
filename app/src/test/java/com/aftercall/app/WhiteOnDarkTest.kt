package com.aftercall.app

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// أرقام بيضاء على خلفية ملوّنة غامقة: لافتات المحلات وملصقات الطلبات.
// اللقطة الحقيقية هنا من لافتة «ابو جعفر» (أرقام بيضاء على أحمر) التي
// فشل القارئ في قراءتها قبل إضافة قلب التدرّج.
class WhiteOnDarkTest {

    private val net = DigitNet.load(File("src/main/assets/digits.bin").inputStream())

    private fun load(res: String): Triple<IntArray, Int, Int> {
        val d = java.io.DataInputStream(javaClass.classLoader!!.getResourceAsStream(res))
        val w = d.readInt()
        val h = d.readInt()
        val raw = ByteArray(w * h)
        d.readFully(raw)
        return Triple(IntArray(w * h) { raw[it].toInt() and 255 }, w, h)
    }

    private fun read(g: IntArray, w: Int, h: Int, invert: Boolean): List<String> {
        val src = if (invert) IntArray(g.size) { 255 - g[it] } else g
        val all = ArrayList<String>()
        for (div in intArrayOf(10, 7, 5)) all.addAll(DigitCore.read(src, w, h, net, (w / div) or 1))
        return PhoneScan.findAll(null, all.joinToString("\n"))
    }

    @Test
    fun readsWhiteDigitsOnARedSign() {
        val (g, w, h) = load("sign_white_on_red.gray")
        val got = read(g, w, h, invert = true)
        assertTrue("لم يُقرأ الرقم من اللافتة: $got", got.contains("07700155711"))
    }

    // توثيق سبب العطل: بدون قلب التدرّج لا يُقرأ الرقم إطلاقاً.
    @Test
    fun darkInkPassAloneCannotReadIt() {
        val (g, w, h) = load("sign_white_on_red.gray")
        assertFalse(read(g, w, h, invert = false).contains("07700155711"))
    }

    // نفس اللافتة بالمقاس الذي يصل التطبيق فعلاً (عرض 1280). هنا ظهر خلط
    // «٠» بـ«٥»: الصفر العربي نقطة صغيرة، والدائرة بكامل ارتفاع السطر هي ٥،
    // والنموذج لا يرى الحجم لأنه يصغّر كل رقم لمربّع ثابت.
    @Test
    fun readsTheSignAtTheSizeTheAppActuallyUses() {
        val (g, w, h) = load("sign_white_on_red_1280.gray")
        val inv = IntArray(g.size) { 255 - g[it] }
        for (div in intArrayOf(14, 10, 7, 5, 3)) {
            println("RAW inv div=$div -> " + DigitCore.read(inv, w, h, net, (w / div) or 1))
            println("RAW nor div=$div -> " + DigitCore.read(g, w, h, net, (w / div) or 1))
        }
        val got = read(g, w, h, invert = true)
        assertTrue("لم يُقرأ الرقم بمقاس التطبيق: $got", got.contains("07700155711"))
    }

    // قلب التدرّج يجب ألا يُنتج أرقاماً خاطئة من الصور العادية.
    @Test
    fun invertedPassInventsNoWrongNumberOnNormalPhotos() {
        val cases = mapOf(
            "scan0.gray" to "07701234567",
            "scan1.gray" to "07801234567",
            "scan2.gray" to "07501234567",
            "scan3.gray" to "07901234567"
        )
        val wrong = ArrayList<String>()
        for ((res, expect) in cases) {
            val (g, w, h) = load(res)
            for (n in read(g, w, h, invert = true)) if (n != expect) wrong.add("$res -> $n")
        }
        assertTrue("المسار المقلوب أنتج أرقاماً خاطئة: $wrong", wrong.isEmpty())
    }
}
