package com.aftercall.app

import java.io.File
import org.junit.Test

// قياس مؤقت: كم تكلّف كل قراءة وبأي دقة، حتى نختار أسرع إعداد لا يفقد رقماً.
class SpeedSweepTest {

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

    // تصغير بمتوسط المساحة
    private fun down(i: Img, tw: Int): Img {
        if (i.w <= tw) return i
        val th = (i.h.toLong() * tw / i.w).toInt().coerceAtLeast(1)
        val out = IntArray(tw * th)
        for (y in 0 until th) {
            val y0 = y * i.h / th
            val y1 = maxOf(y0 + 1, (y + 1) * i.h / th)
            for (x in 0 until tw) {
                val x0 = x * i.w / tw
                val x1 = maxOf(x0 + 1, (x + 1) * i.w / tw)
                var s = 0
                var n = 0
                for (yy in y0 until y1) for (xx in x0 until x1) {
                    s += i.g[yy * i.w + xx]; n++
                }
                out[y * tw + x] = s / n
            }
        }
        return Img(out, tw, th)
    }

    private val cases = listOf(
        Triple("scan0.gray", "07701234567", false),
        Triple("scan1.gray", "07801234567", false),
        Triple("scan2.gray", "07501234567", false),
        Triple("scan3.gray", "07901234567", false),
        Triple("sign_white_on_red_1280.gray", "07700155711", true)
    )

    @Test
    fun sweep() {
        for (w in intArrayOf(1280, 1024, 800, 640)) {
            for (div in intArrayOf(14, 10, 7, 5)) {
                var ms = 0L
                var hit = 0
                val detail = StringBuilder()
                for ((res, expect, inv) in cases) {
                    val o = down(load(res), w)
                    val src = if (inv) IntArray(o.g.size) { 255 - o.g[it] } else o.g
                    val t0 = System.nanoTime()
                    val raw = DigitCore.read(src, o.w, o.h, net, (o.w / div) or 1)
                    ms += (System.nanoTime() - t0) / 1_000_000
                    val ok = PhoneScan.findAll(null, raw.joinToString("\n")).contains(expect)
                    if (ok) hit++
                    detail.append(if (ok) "+" else ".")
                }
                println("SWEEP w=$w div=$div hits=$hit/5 [$detail] total=${ms}ms avg=${ms / 5}ms")
            }
        }
    }
}
