package com.aftercall.app

import java.io.DataInputStream
import java.io.InputStream

// شبكة عصبية صغيرة (257 → 96 → 10) تصنّف شكل رقم عربي/فارسي (١-٩)، والصنف 0 = ليس رقمًا.
// الأوزان في assets/digits.bin (درّبتها على خطوط عربية + عينات حقيقية).
class DigitNet(
    private val nIn: Int, private val nHid: Int, private val nOut: Int,
    private val w1: FloatArray, private val b1: FloatArray,
    private val w2: FloatArray, private val b2: FloatArray
) {
    // k = الرقم (0 يعني «ليس رقماً»)، p ثقته.
    // dk/dp = أفضل رقم فعلي وثقته، حتى لو فاز «ليس رقماً»: تُستعمل لإنقاذ
    // رقم ترددت فيه الشبكة لكنه يقع وسط سطر أرقام مؤكد.
    class Cls(val k: Int, val p: Float, val dk: Int = 0, val dp: Float = 0f)

    fun classify(f: FloatArray): Cls {
        val h = FloatArray(nHid)
        for (j in 0 until nHid) h[j] = b1[j]
        for (i in 0 until nIn) {
            val v = f[i]
            if (v == 0f) continue
            val o = i * nHid
            for (j in 0 until nHid) h[j] += v * w1[o + j]
        }
        val z = FloatArray(nOut)
        for (k in 0 until nOut) z[k] = b2[k]
        for (j in 0 until nHid) {
            val v = if (h[j] > 0f) h[j] else 0f
            if (v == 0f) continue
            val o = j * nOut
            for (k in 0 until nOut) z[k] += v * w2[o + k]
        }
        var m = z[0]
        for (k in 1 until nOut) if (z[k] > m) m = z[k]
        var s = 0f
        for (k in 0 until nOut) {
            z[k] = Math.exp((z[k] - m).toDouble()).toFloat()
            s += z[k]
        }
        var best = 0
        for (k in 1 until nOut) if (z[k] > z[best]) best = k
        var dbest = 1
        for (k in 2 until nOut) if (z[k] > z[dbest]) dbest = k
        return Cls(best, z[best] / s, dbest, z[dbest] / s)
    }

    companion object {
        fun load(s: InputStream): DigitNet {
            val d = DataInputStream(s.buffered())
            val a = d.readInt()
            val b = d.readInt()
            val c = d.readInt()
            fun arr(n: Int) = FloatArray(n) { d.readFloat() }
            return DigitNet(a, b, c, arr(a * b), arr(b), arr(b * c), arr(c))
        }
    }
}

// قراءة أرقام الهاتف المكتوبة بالأرقام العربية من صورة رمادية: تقطيع الأشكال ثم تصنيف كل شكل.
// كود نقي بدون أندرويد حتى يُختبر على JVM.
object DigitCore {
    private class Comp(val x: Int, val y: Int, val w: Int, val h: Int, val id: Int, val area: Int)
    private class Dg(val x: Int, val y: Int, val w: Int, val h: Int, val k: Int)
    private class Row(val items: ArrayList<Dg>) {
        var cy = 0.0
        var h = 0.0
    }
    private class Item(val x: Int, val w: Int, val c: Char, val cy: Double)
    private class Sub(val ox: Int, val m: ByteArray, val w: Int, val h: Int)

    // ---------- تحويل إلى أبيض/أسود بعتبة محلية ----------
    private fun binarize(g: IntArray, w: Int, h: Int, win: Int, c: Float): ByteArray {
        val iw = w + 1
        val ii = IntArray(iw * (h + 1))
        for (y in 0 until h) {
            var row = 0
            for (x in 0 until w) {
                row += g[y * w + x]
                ii[(y + 1) * iw + x + 1] = ii[y * iw + x + 1] + row
            }
        }
        val r = win / 2
        val out = ByteArray(w * h)
        for (y in 0 until h) {
            val y0 = maxOf(0, y - r)
            val y1 = minOf(h, y + r + 1)
            for (x in 0 until w) {
                val x0 = maxOf(0, x - r)
                val x1 = minOf(w, x + r + 1)
                val s = ii[y1 * iw + x1] - ii[y0 * iw + x1] - ii[y1 * iw + x0] + ii[y0 * iw + x0]
                val n = (y1 - y0) * (x1 - x0)
                val mean = s.toFloat() / n.toFloat()
                if (g[y * w + x].toFloat() < mean - c) out[y * w + x] = 1
            }
        }
        return out
    }

    // ---------- مكوّنات متصلة (8 اتجاهات) ----------
    private fun components(m: ByteArray, w: Int, h: Int, labels: IntArray): ArrayList<Comp> {
        val comps = ArrayList<Comp>()
        val stack = IntArray(w * h)
        var id = 0
        for (start in 0 until w * h) {
            if (m[start].toInt() == 0 || labels[start] != 0) continue
            id++
            var sp = 0
            stack[sp++] = start
            labels[start] = id
            var minX = w
            var maxX = 0
            var minY = h
            var maxY = 0
            var area = 0
            while (sp > 0) {
                val p = stack[--sp]
                val px = p % w
                val py = p / w
                area++
                if (px < minX) minX = px
                if (px > maxX) maxX = px
                if (py < minY) minY = py
                if (py > maxY) maxY = py
                for (dy in -1..1) {
                    val ny = py + dy
                    if (ny < 0 || ny >= h) continue
                    for (dx in -1..1) {
                        val nx = px + dx
                        if (nx < 0 || nx >= w) continue
                        val q = ny * w + nx
                        if (m[q].toInt() != 0 && labels[q] == 0) {
                            labels[q] = id
                            stack[sp++] = q
                        }
                    }
                }
            }
            if (area >= 6) comps.add(Comp(minX, minY, maxX - minX + 1, maxY - minY + 1, id, area))
        }
        return comps
    }

    // ---------- ميزات الشكل: 16×16 + نسبة العرض/الارتفاع ----------
    private fun feat(mk: ByteArray, w: Int, h: Int): FloatArray {
        val s = 14.0 / maxOf(h, w)
        val tw = maxOf(1, Math.rint(w * s).toInt())
        val th = maxOf(1, Math.rint(h * s).toInt())
        val out = FloatArray(257)
        val oy = (16 - th) / 2
        val ox = (16 - tw) / 2
        for (i in 0 until th) {
            val y0 = (i * h) / th
            val y1 = maxOf(y0 + 1, ((i + 1) * h + th - 1) / th)
            for (j in 0 until tw) {
                val x0 = (j * w) / tw
                val x1 = maxOf(x0 + 1, ((j + 1) * w + tw - 1) / tw)
                var sum = 0f
                for (y in y0 until y1) for (x in x0 until x1) sum += mk[y * w + x]
                out[(oy + i) * 16 + ox + j] = sum / ((y1 - y0) * (x1 - x0)).toFloat()
            }
        }
        out[256] = minOf(w.toFloat() / h.toFloat(), 2f) / 2f
        return out
    }

    private fun trim(mk: ByteArray, w: Int, h: Int, from: Int, to: Int): Sub? {
        var first = -1
        var last = -1
        for (x in from until to) {
            var any = false
            for (y in 0 until h) if (mk[y * w + x].toInt() != 0) {
                any = true
                break
            }
            if (any) {
                if (first < 0) first = x
                last = x
            }
        }
        if (first < 0) return null
        val sw = last - first + 1
        val sub = ByteArray(sw * h)
        for (y in 0 until h) for (x in 0 until sw) sub[y * sw + x] = mk[y * w + first + x]
        return Sub(first, sub, sw, h)
    }

    // الأرقام الملتصقة (مثل ٧٧ أو ٣٣): نقطع من اليسار عند الموضع الذي يعطي أوضح رقم وأضعف عمود
    private fun split(mk: ByteArray, w: Int, h: Int, net: DigitNet): List<Sub> {
        if (w <= 1.15 * h || w < 8) return listOf(Sub(0, mk, w, h))
        val cs = FloatArray(w)
        for (y in 0 until h) for (x in 0 until w) cs[x] += mk[y * w + x]
        var cmax = 0f
        for (v in cs) if (v > cmax) cmax = v
        val out = ArrayList<Sub>()
        var start = 0
        while (w - start > 1.15 * h && out.size < 8) {
            val lo = start + maxOf(2, (0.2 * h).toInt())
            val hi = minOf(w - 2, start + (1.05 * h).toInt())
            var bestSc = 0.0
            var bestC = -1
            var bestSub: Sub? = null
            for (c in lo..hi) {
                val sub = trim(mk, w, h, start, c) ?: continue
                val r = net.classify(feat(sub.m, sub.w, sub.h))
                val sc = (if (r.k > 0) r.p.toDouble() else 0.0) - 0.5 * cs[c] / cmax
                if (bestSub == null || sc > bestSc) {
                    bestSc = sc
                    bestC = c
                    bestSub = sub
                }
            }
            if (bestSub == null || bestSc < 0.3) break
            out.add(bestSub)
            start = bestC
            while (start < w && cs[start] == 0f) start++
        }
        trim(mk, w, h, start, w)?.let { out.add(it) }
        return out
    }

    // تشخيص مؤقت للاختبارات فقط
    @JvmField var DEBUG = false

    private fun median(v: List<Int>): Double {
        val s = v.sorted()
        val n = s.size
        return if (n % 2 == 1) s[n / 2].toDouble() else (s[n / 2 - 1] + s[n / 2]) / 2.0
    }

    // سطور الأرقام المقروءة، مثل "07702491497" أو "964 777 5535137"
    fun read(gray: IntArray, w: Int, h: Int, net: DigitNet, win: Int, c: Float = 12f): List<String> {
        if (w < 16 || h < 16) return emptyList()
        val m = binarize(gray, w, h, win, c)
        val labels = IntArray(w * h)
        val all = components(m, w, h, labels)
        val comps = ArrayList<Comp>()
        for (cp in all) {
            if (cp.h < 3 || cp.h > h * 0.95 || cp.w > h) continue
            if (cp.x <= 0 || cp.y <= 0 || cp.x + cp.w >= w || cp.y + cp.h >= h) continue
            comps.add(cp)
        }
        val digs = ArrayList<Dg>()
        val maybe = ArrayList<Dg>()
        for (cp in comps) {
            if (cp.h < 8) continue
            val mk = ByteArray(cp.w * cp.h)
            for (y in 0 until cp.h) for (x in 0 until cp.w) {
                if (labels[(cp.y + y) * w + cp.x + x] == cp.id) mk[y * cp.w + x] = 1
            }
            for (s in split(mk, cp.w, cp.h, net)) {
                val r = net.classify(feat(s.m, s.w, s.h))
                if (s.h < 0.5 * s.w) continue
                if (r.k > 0 && r.p >= 0.55f) {
                    digs.add(Dg(cp.x + s.ox, cp.y, s.w, cp.h, r.k))
                } else if (r.dp >= 0.22f) {
                    // الشبكة ترددت. نحتفظ به جانباً، وإن وقع داخل سطر أرقام
                    // مؤكد وبارتفاع مناسب أضفناه هناك.
                    maybe.add(Dg(cp.x + s.ox, cp.y, s.w, cp.h, r.dk))
                }
            }
        }
        if (digs.isEmpty()) return emptyList()
        // تجميع الأسطر من اليسار لليمين (يتحمّل ميلان السطر)
        val sorted = digs.sortedWith(compareBy<Dg>({ it.x }, { it.y }))
        val rows = ArrayList<Row>()
        for (d in sorted) {
            val cy = d.y + d.h / 2.0
            var best: Row? = null
            var bestD = 0.0
            for (r in rows) {
                val l = r.items[r.items.size - 1]
                val lcy = l.y + l.h / 2.0
                val hh = maxOf(l.h, d.h).toDouble()
                val dd = Math.abs(lcy - cy)
                if (dd < 0.5 * hh && d.x - (l.x + l.w) < 3 * hh) {
                    if (best == null || dd < bestD) {
                        best = r
                        bestD = dd
                    }
                }
            }
            if (best != null) best.items.add(d) else rows.add(Row(arrayListOf(d)))
        }
        for (r in rows) {
            r.h = median(r.items.map { it.h })
            r.cy = r.items.sumOf { it.y + it.h / 2.0 } / r.items.size
        }
        // إنقاذ الأرقام المترددة: رقم ترددت فيه الشبكة لكنه بارتفاع السطر نفسه
        // وملاصق لأرقامه، هو رقم. السياق يعرف ما لا تعرفه الصورة وحدها.
        for (r in rows) {
            if (r.items.size < 3) continue
            val rh = r.h
            val x0 = r.items.minOf { it.x }
            val x1 = r.items.maxOf { it.x + it.w }
            for (d in maybe) {
                if (d.h < 0.7 * rh || d.h > 1.35 * rh) continue
                val cy = d.y + d.h / 2.0
                if (Math.abs(cy - r.cy) > 0.4 * rh) continue
                if (d.x + d.w < x0 - rh || d.x > x1 + rh) continue
                val clash = r.items.any { d.x < it.x + it.w && it.x < d.x + d.w }
                if (!clash) r.items.add(d)
            }
            r.items.sortBy { it.x }
        }
        val out = ArrayList<String>()
        for (r in rows) {
            val rh = r.h
            if (DEBUG) {
                val d = r.items.sortedBy { it.x }
                    .joinToString(" ") { "x${it.x}h${it.h}k${it.k}" }
                println("ROW rh=$rh n=${r.items.size} :: $d")
            }
            val items = ArrayList<Item>()
            for (d in r.items) {
                if (d.h >= 0.6 * rh && d.h <= 1.5 * rh) items.add(Item(d.x, d.w, '0' + d.k, d.y + d.h / 2.0))
            }
            // الصفر العربي «٠» نقطة صغيرة بين الأرقام (مرّتان حتى تُلتقط النقاط المتتالية مثل ٠٠)
            for (pass in 0..1) {
                for (cp in comps) {
                    if (items.isEmpty()) break
                    val cy = cp.y + cp.h / 2.0
                    var near = items[0]
                    var ng = Int.MAX_VALUE
                    for (it in items) {
                        val g = maxOf(it.x - (cp.x + cp.w), cp.x - (it.x + it.w), 0)
                        if (g < ng) {
                            ng = g
                            near = it
                        }
                    }
                    val fill = cp.area.toDouble() / (cp.w * cp.h)
                    val asp = cp.w.toDouble() / cp.h
                    if (cp.h >= 0.08 * rh && cp.h <= 0.6 * rh && cp.w >= 0.08 * rh && cp.w <= 0.7 * rh &&
                        Math.abs(cy - near.cy) < 0.45 * rh && cy > near.cy - 0.25 * rh && ng <= 0.8 * rh &&
                        fill >= 0.45 && asp >= 0.4 && asp <= 2.5
                    ) {
                        val dup = items.any { Math.abs(it.x - cp.x) < cp.w && Math.abs(it.cy - cy) < cp.h }
                        if (!dup) items.add(Item(cp.x, cp.w, '0', cy))
                    }
                }
            }
            items.sortWith(compareBy<Item>({ it.x }, { it.w }, { it.c }))
            val sb = StringBuilder()
            var prev = Int.MIN_VALUE
            for (it in items) {
                if (prev != Int.MIN_VALUE && it.x - prev > 0.9 * rh) sb.append(' ')
                sb.append(it.c)
                prev = it.x + it.w
            }
            if (sb.count { it != ' ' } >= 2) out.add(sb.toString())
        }
        return out
    }
}
