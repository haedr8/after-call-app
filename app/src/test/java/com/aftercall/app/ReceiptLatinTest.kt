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

    // كم مرّة طلع كل رقم عبر القطبيتين والمقاييس الخمسة.
    // الفكرة: الرقم الحقيقي يتكرر عبر عدة مقاييس، والمخترع يطلع مرة
    // واحدة من مقياس واحد بالصدفة.
    private fun agreement(res: String): Map<String, Int> {
        val (g, w, h) = gray(res)
        val tally = LinkedHashMap<String, Int>()
        for (inv in listOf(false, true)) {
            val src = if (inv) IntArray(g.size) { 255 - g[it] } else g
            for (div in intArrayOf(5, 10, 20, 7, 14)) {
                val lines = DigitCore.read(src, w, h, net, (w / div) or 1)
                for (n in PhoneScan.findAll(null, lines.joinToString("\n")).toSet()) {
                    tally[n] = (tally[n] ?: 0) + 1
                }
            }
        }
        return tally
    }

    @Test
    fun howOftenDoesEachNumberRepeat() {
        for (f in listOf(
            "receipt_latin.gray", "scan0.gray", "scan1.gray", "scan2.gray",
            "scan3.gray", "sign_white_on_red_1280.gray", "sign_frame_720.gray"
        )) {
            val t = try {
                agreement(f)
            } catch (e: Exception) {
                mapOf("<تعذر: " + e.message + ">" to 0)
            }
            println("AGREE $f -> " + t.entries.joinToString { it.key + "x" + it.value })
        }
    }

    // قاعدة التأكيد المطبّقة في DigitOcr.readConfirmed
    private fun confirmed(res: String) =
        agreement(res).filter { it.value >= 2 }.keys

    @Test
    fun theArabicScannerMustNotInventNumbersFromALatinReceipt() {
        val out = confirmed("receipt_latin.gray")
        val invented = out.filter { it !in real }
        println("RECEIPT CONFIRMED: " + out)
        assertTrue(
            "الماسح العربي اخترع أرقاماً من وصل لاتيني: $invented",
            invented.isEmpty()
        )
    }

    @Test
    fun confirmationMustNotLoseRealNumbers() {
        val cases = mapOf(
            "scan0.gray" to "07701234567",
            "scan1.gray" to "07801234567",
            "scan2.gray" to "07501234567",
            "scan3.gray" to "07901234567",
            "sign_white_on_red_1280.gray" to "07700155711",
            "sign_frame_720.gray" to "07700155711"
        )
        for ((f, want) in cases) {
            val out = confirmed(f)
            assertTrue("$f: ضاع الرقم الحقيقي بعد شرط التأكيد، طلع $out", want in out)
            assertTrue("$f: بقي رقم مخترع: $out", out.all { it == want })
        }
    }
}
