package com.aftercall.app

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

// وصل مطعم حقيقي صوّره المستخدم. كل أرقامه لاتينية (0774…)، فالماسح
// العربي ما المفروض يطلّع منه شيئاً. إذا طلّع رقماً فهو مخترع، وهذا
// أخطر من ألا يقرأ: المستخدم يتصل برقم غلط وهو يظن أنه قرأه من الورقة.
//
// أرقام الوصل الحقيقية:
//   07744455571  07744455572  07714730230  07726199086  07875321502
class ReceiptLatinTest {

    private val net = DigitNet.load(File("src/main/assets/digits.bin").inputStream())

    private val real = setOf(
        "07744455571", "07744455572", "07714730230", "07726199086", "07875321502"
    )

    private fun gray(res: String): Triple<IntArray, Int, Int> {
        val d = java.io.DataInputStream(javaClass.classLoader!!.getResourceAsStream(res))
        val w = d.readInt()
        val h = d.readInt()
        val raw = ByteArray(w * h)
        d.readFully(raw)
        return Triple(IntArray(w * h) { raw[it].toInt() and 255 }, w, h)
    }

    // نفس ترتيب DigitOcr: قطبيتان، وخمسة مقاييس
    private fun arabicReads(res: String): List<String> {
        val (g, w, h) = gray(res)
        val out = ArrayList<String>()
        for (inv in listOf(false, true)) {
            val src = if (inv) IntArray(g.size) { 255 - g[it] } else g
            for (div in intArrayOf(5, 10, 20, 7, 14)) {
                out.addAll(DigitCore.read(src, w, h, net, (w / div) or 1))
            }
        }
        return out
    }

    @Test
    fun theArabicScannerMustNotInventNumbersFromALatinReceipt() {
        val raw = arabicReads("receipt_latin.gray")
        val numbers = PhoneScan.findAll(null, raw.joinToString("\n"))
        println("RECEIPT RAW LINES: " + raw.take(40))
        println("RECEIPT NUMBERS: " + numbers)
        val invented = numbers.filter { it !in real }
        assertTrue(
            "الماسح العربي اخترع أرقاماً من وصل لاتيني: $invented",
            invented.isEmpty()
        )
    }
}
