package com.aftercall.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

// نسخة احتياطية كاملة لكل بيانات التطبيق في ملف واحد على جهازك.
//
// لا يرفع شيئاً إلى أي خادم: أنت تختار مكان الملف، وأنت وحدك تملكه.
// النسخ عام: يحفظ ملفات الإعدادات كما هي بأنواع قيمها، فأي إعداد يضاف
// لاحقاً يدخل النسخة تلقائياً بلا تعديل هنا.
object Backup {

    const val VERSION = 1
    const val EXT = "haulni"

    // كل مخازن التطبيق
    private val STORES = listOf("settings", "notes", "budget", "blocked", "dtmf", "remind")

    fun fileName(): String {
        val t = java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.US)
            .format(java.util.Date())
        return "حولني-نسخة-$t.$EXT"
    }

    fun export(c: Context): String {
        val root = JSONObject()
        root.put("app", "haulni")
        root.put("v", VERSION)
        root.put("at", System.currentTimeMillis())
        val stores = JSONObject()
        for (name in STORES) {
            val p = c.getSharedPreferences(name, Context.MODE_PRIVATE)
            val one = JSONObject()
            for ((k, v) in p.all) {
                if (v == null) continue
                val cell = JSONObject()
                when (v) {
                    is Boolean -> cell.put("t", "b").put("v", v)
                    is Int -> cell.put("t", "i").put("v", v)
                    is Long -> cell.put("t", "l").put("v", v)
                    is Float -> cell.put("t", "f").put("v", v.toDouble())
                    is Set<*> -> {
                        val a = JSONArray()
                        for (s in v) a.put(s.toString())
                        cell.put("t", "s").put("v", a)
                    }
                    else -> cell.put("t", "x").put("v", v.toString())
                }
                one.put(k, cell)
            }
            stores.put(name, one)
        }
        root.put("stores", stores)
        return root.toString(2)
    }

    class Result(val ok: Boolean, val message: String)

    fun import(c: Context, text: String): Result {
        val root = try {
            JSONObject(text.trim())
        } catch (e: Exception) {
            return Result(false, "الملف غير صالح")
        }
        if (root.optString("app") != "haulni") {
            return Result(false, "هذا الملف ليس نسخة من حولني")
        }
        if (root.optInt("v", 0) > VERSION) {
            return Result(false, "النسخة من إصدار أحدث من التطبيق")
        }
        val stores = root.optJSONObject("stores") ?: return Result(false, "الملف ناقص")

        // نتحقق قبل أن نمسح: نسخة فارغة أو تالفة يجب أن تُرفض ولا تمس
        // بيانات المستخدم. كان المسح يسبق التحقق فتضيع البيانات.
        var found = 0
        for (name in STORES) {
            val one = stores.optJSONObject(name) ?: continue
            val ks = one.keys()
            while (ks.hasNext()) {
                if (one.optJSONObject(ks.next()) != null) found++
            }
        }
        if (found == 0) return Result(false, "لم أجد بيانات في الملف")

        var count = 0
        for (name in STORES) {
            val one = stores.optJSONObject(name) ?: continue
            val ed = c.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
            ed.clear()
            val keys = one.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val cell = one.optJSONObject(k) ?: continue
                try {
                    when (cell.optString("t")) {
                        "b" -> ed.putBoolean(k, cell.getBoolean("v"))
                        "i" -> ed.putInt(k, cell.getInt("v"))
                        "l" -> ed.putLong(k, cell.getLong("v"))
                        "f" -> ed.putFloat(k, cell.getDouble("v").toFloat())
                        "s" -> {
                            val a = cell.getJSONArray("v")
                            val set = LinkedHashSet<String>()
                            for (i in 0 until a.length()) set.add(a.getString(i))
                            ed.putStringSet(k, set)
                        }
                        else -> ed.putString(k, cell.getString("v"))
                    }
                    count++
                } catch (e: Exception) {
                }
            }
            ed.apply()
        }
        if (count == 0) return Result(false, "لم أجد بيانات في الملف")
        val at = root.optLong("at", 0L)
        val when_ = if (at > 0) {
            " (" + java.text.SimpleDateFormat("yyyy/MM/dd", java.util.Locale.US)
                .format(java.util.Date(at)) + ")"
        } else ""
        return Result(true, "تمت استعادة النسخة$when_")
    }
}
