package com.aftercall.app

import android.content.Context

// قائمة الأرقام المحظورة، على الجهاز فقط.
//
// المطابقة بآخر تسع خانات مثل باقي التطبيق، حتى يُحظر الرقم سواء جاء
// بصيغة محلية أو دولية أو بمسافات.
object Blocked {

    private fun p(c: Context) = c.getSharedPreferences("blocked", Context.MODE_PRIVATE)

    private fun key(number: String): String {
        val d = Store.ascii(number).filter { it in '0'..'9' }
        return if (d.length > 9) d.takeLast(9) else d
    }

    class Item(val number: String, val reason: String, val at: Long)

    fun isBlocked(c: Context, number: String): Boolean {
        val k = key(number)
        // رقم مخفي: يُحظر فقط إذا اختار المستخدم ذلك صراحةً
        if (k.isEmpty()) return hideUnknown(c)
        return p(c).contains(k)
    }

    fun add(c: Context, number: String, reason: String = "") {
        val k = key(number)
        if (k.isEmpty()) return
        p(c).edit().putString(k, Store.cleanPhone(number) + "|" + reason.trim().replace('|', ' ') + "|" +
            System.currentTimeMillis()).apply()
    }

    fun remove(c: Context, number: String) {
        val k = key(number)
        if (k.isEmpty()) return
        p(c).edit().remove(k).apply()
    }

    fun all(c: Context): List<Item> {
        val out = ArrayList<Item>()
        for ((k, v) in p(c).all) {
            if (k == KEY_HIDE_UNKNOWN) continue
            val s = v?.toString() ?: continue
            val parts = s.split("|")
            out.add(
                Item(
                    parts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: k,
                    parts.getOrNull(1) ?: "",
                    parts.getOrNull(2)?.toLongOrNull() ?: 0L
                )
            )
        }
        out.sortByDescending { it.at }
        return out
    }

    fun count(c: Context): Int = all(c).size

    const val KEY_HIDE_UNKNOWN = "hide_unknown"

    fun hideUnknown(c: Context): Boolean = p(c).getBoolean(KEY_HIDE_UNKNOWN, false)

    fun setHideUnknown(c: Context, v: Boolean) {
        p(c).edit().putBoolean(KEY_HIDE_UNKNOWN, v).apply()
    }
}
