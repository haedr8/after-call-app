package com.aftercall.app

import android.content.Context

// أرقام لوحة المكالمة: تنظيف النص، والتسلسلات المحفوظة.
// الفاصلة «,» داخل التسلسل تعني توقّف ثانيتين قبل الرقم التالي.
object DtmfSeq {

    const val PAUSE = ','
    const val PAUSE_MS = 2000L

    data class Saved(val name: String, val seq: String)

    // أرقام عربية وفارسية تتحول لأرقام لاتينية، والباقي يُحذف
    fun clean(s: String, allowPause: Boolean): String {
        val out = StringBuilder()
        for (ch in s) {
            val c = when (ch) {
                in '٠'..'٩' -> '0' + (ch - '٠')
                in '۰'..'۹' -> '0' + (ch - '۰')
                '،' -> PAUSE
                else -> ch
            }
            if (c in '0'..'9' || c == '*' || c == '#') out.append(c)
            else if (allowPause && c == PAUSE && out.isNotEmpty() && out.last() != PAUSE) out.append(c)
        }
        while (out.isNotEmpty() && out.last() == PAUSE) out.setLength(out.length - 1)
        return out.toString()
    }

    fun encode(l: List<Saved>): String =
        l.joinToString("\n") { it.name.replace('\t', ' ').replace('\n', ' ') + "\t" + it.seq }

    fun decode(s: String?): List<Saved> {
        if (s.isNullOrBlank()) return emptyList()
        return s.split('\n').mapNotNull { line ->
            val i = line.indexOf('\t')
            if (i <= 0) return@mapNotNull null
            val name = line.substring(0, i).trim()
            val seq = clean(line.substring(i + 1), true)
            if (name.isEmpty() || seq.isEmpty()) null else Saved(name, seq)
        }
    }

    // كيف يظهر التسلسل على الزر: 1 ← 3
    fun pretty(seq: String): String =
        seq.split(PAUSE).filter { it.isNotEmpty() }.joinToString(" ← ")

    private fun sp(c: Context) = c.getSharedPreferences("dtmf", Context.MODE_PRIVATE)

    fun load(c: Context): List<Saved> = decode(sp(c).getString("saved", null))

    fun save(c: Context, l: List<Saved>) {
        sp(c).edit().putString("saved", encode(l)).apply()
    }
}
