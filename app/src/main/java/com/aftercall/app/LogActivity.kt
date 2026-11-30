package com.aftercall.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ContentResolver
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast

class LogActivity : Activity() {

    private class Entry(
        val id: Long, val number: String, val name: String,
        val type: Int, val date: Long, val dur: Long
    )

    private fun dp(v: Int) = T.dp(this, v)

    private val main = Handler(Looper.getMainLooper())
    private var items: List<Entry> = emptyList()
    private var list: ListView? = null
    private var status: TextView? = null
    private var clearBtn: View? = null
    private var gen = 0
    private var pendingDelete: (() -> Unit)? = null

    private val adapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(p: Int) = items[p]
        override fun getItemId(p: Int) = items[p].id
        // إعادة استخدام الصفوف أثناء التمرير حتى يبقى السجل سلساً
        override fun getView(p: Int, convert: View?, parent: ViewGroup?): View =
            if (convert != null) bind(convert, items[p]) else row(items[p])
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        T.sync(this)
        Ui.bars(this)
        if (!Phone.granted(this, Manifest.permission.READ_CALL_LOG)) {
            noPermission()
            return
        }
        val lv = ListView(this)
        lv.layoutDirection = View.LAYOUT_DIRECTION_RTL
        lv.setBackgroundColor(T.BG)
        lv.divider = null
        lv.dividerHeight = 0
        lv.clipToPadding = false
        lv.setPadding(dp(12), dp(12), dp(12), dp(12))
        Ui.fit(lv, dp(12), dp(12))
        lv.addHeaderView(header(), null, false)
        lv.adapter = adapter
        list = lv
        setContentView(lv)
    }

    override fun onResume() {
        super.onResume()
        if (list != null) load()
    }

    private fun header(): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val title = T.label(this, "سجل المكالمات", 22f, T.INK, true)
        title.gravity = Gravity.CENTER
        col.addView(title, T.gap(this, 4))
        val clear = T.button(this, "مسح سجل المكالمات", false) { askClear() }
        clear.visibility = View.GONE
        clearBtn = clear
        col.addView(clear, T.gap(this, 10))
        val s = T.label(this, "جارِ التحميل…", 15f, T.MUTED)
        s.gravity = Gravity.CENTER
        status = s
        col.addView(s, T.gap(this, 16))
        col.setPadding(0, 0, 0, dp(6))
        col.layoutParams = AbsListView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        return col
    }

    // Reads the log off the main thread so the screen opens immediately.
    private fun load() {
        val my = ++gen
        Thread {
            val out = ArrayList<Entry>()
            try {
                val args = Bundle().apply {
                    putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, CallLog.Calls.DATE + " DESC")
                    putInt(ContentResolver.QUERY_ARG_LIMIT, 300)
                }
                contentResolver.query(
                    CallLog.Calls.CONTENT_URI,
                    arrayOf(
                        CallLog.Calls._ID, CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME,
                        CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION
                    ),
                    args, null
                )?.use { c ->
                    while (c.moveToNext()) {
                        out.add(
                            Entry(
                                c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "",
                                c.getInt(3), c.getLong(4), c.getLong(5)
                            )
                        )
                    }
                }
            } catch (e: Exception) {
            }
            main.post {
                if (my != gen || isFinishing) return@post
                items = out
                adapter.notifyDataSetChanged()
                status?.visibility = if (out.isEmpty()) View.VISIBLE else View.GONE
                status?.text = "لا توجد مكالمات"
                clearBtn?.visibility = if (out.isEmpty()) View.GONE else View.VISIBLE
            }
        }.start()
    }

    private fun kind(e: Entry): Triple<String, Int, String> = when (e.type) {
        CallLog.Calls.INCOMING_TYPE -> Triple("\u2199", T.OK, "واردة")
        CallLog.Calls.OUTGOING_TYPE -> Triple("\u2197", T.TEAL, "صادرة")
        CallLog.Calls.MISSED_TYPE -> Triple("\u2199", T.DANGER, "فائتة")
        CallLog.Calls.REJECTED_TYPE, CallLog.Calls.BLOCKED_TYPE -> Triple("\u2298", T.MUTED, "مرفوضة")
        else -> Triple("\u2022", T.MUTED, "")
    }

    // يبني صفاً جديداً فارغاً (البنية فقط)، ثم bind يملؤه ببيانات المكالمة
    private fun row(e: Entry): View {
        val box = T.card(this)
        box.setPadding(dp(14), dp(10), dp(14), dp(10))
        val line = LinearLayout(this)
        line.orientation = LinearLayout.HORIZONTAL
        line.gravity = Gravity.CENTER_VERTICAL
        line.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val a = T.label(this, "", 20f, T.MUTED, true)
        a.gravity = Gravity.CENTER
        a.background = T.shape(this, T.TONAL, 20)
        line.addView(a, LinearLayout.LayoutParams(dp(40), dp(40)))
        val txt = LinearLayout(this)
        txt.orientation = LinearLayout.VERTICAL
        txt.setPadding(dp(12), 0, 0, 0)
        val l1 = T.label(this, "", 16f, T.INK, true)
        l1.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        txt.addView(l1)
        val l2 = T.label(this, "", 13f, T.MUTED)
        l2.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        txt.addView(l2)
        line.addView(txt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(line)
        box.isClickable = true
        val wrap = FrameLayout(this)
        wrap.setPadding(0, dp(3), 0, dp(3))
        wrap.addView(box)
        return bind(wrap, e)
    }

    private fun bind(v: View, e: Entry): View {
        val box = (v as FrameLayout).getChildAt(0) as LinearLayout
        val line = box.getChildAt(0) as LinearLayout
        val a = line.getChildAt(0) as TextView
        val txt = line.getChildAt(1) as LinearLayout
        val l1 = txt.getChildAt(0) as TextView
        val l2 = txt.getChildAt(1) as TextView
        val (arrow, color, kindText) = kind(e)
        a.text = arrow
        a.setTextColor(color)
        val missed = e.type == CallLog.Calls.MISSED_TYPE
        l1.text = if (e.name.isNotBlank()) e.name
        else if (e.number.isBlank()) "رقم مخفي" else Store.prettyLtr(e.number)
        l1.setTextColor(if (missed) color else T.INK)
        l1.textDirection = if (e.name.isBlank()) View.TEXT_DIRECTION_LTR else View.TEXT_DIRECTION_FIRST_STRONG
        l2.text = (if (e.name.isNotBlank()) Store.prettyLtr(e.number) + "  \u2022  " else "") + kindText + "  \u2022  " +
            DateUtils.getRelativeTimeSpanString(e.date, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS) +
            (if (e.dur > 0) "  \u2022  " + e.dur / 60 + ":" + String.format(java.util.Locale.US, "%02d", e.dur % 60) else "")
        box.setOnClickListener {
            if (e.number.isNotBlank()) {
                startActivity(
                    Intent(this, CallDialogActivity::class.java)
                        .putExtra("number", e.number).putExtra("name", e.name)
                )
            }
        }
        box.setOnLongClickListener {
            AlertDialog.Builder(this)
                .setTitle(if (e.name.isNotBlank()) e.name else Store.pretty(e.number))
                .setItems(
                    arrayOf(
                        "حذف من السجل",
                        if (Blocked.isBlocked(this, e.number)) "رفع الحظر" else "حظر هذا الرقم"
                    )
                ) { _, w ->
                    when (w) {
                        0 -> withWrite { deleteOne(e.id) }
                        1 -> {
                            if (Blocked.isBlocked(this, e.number)) {
                                Blocked.remove(this, e.number)
                                Toast.makeText(this, "انرفع الحظر", Toast.LENGTH_SHORT).show()
                            } else {
                                Blocked.add(this, e.number)
                                Toast.makeText(this, "انحظر الرقم ✅", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
                .setNegativeButton("إغلاق", null)
                .show()
            true
        }
        return v
    }

    private fun askClear() {
        AlertDialog.Builder(this)
            .setTitle("مسح سجل المكالمات")
            .setMessage("راح تنحذف كل المكالمات من سجل الهاتف. ما تكدر ترجعها.")
            .setPositiveButton("مسح الكل") { _, _ -> withWrite { clearAll() } }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun withWrite(action: () -> Unit) {
        if (Phone.granted(this, Manifest.permission.WRITE_CALL_LOG)) {
            action()
        } else {
            pendingDelete = action
            requestPermissions(arrayOf(Manifest.permission.WRITE_CALL_LOG), 61)
        }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        if (code != 61) return
        val act = pendingDelete
        pendingDelete = null
        if (Phone.granted(this, Manifest.permission.WRITE_CALL_LOG)) {
            act?.invoke()
        } else {
            Toast.makeText(this, "لازم توافق على صلاحية تعديل السجل حتى تمسح", Toast.LENGTH_LONG).show()
        }
    }

    private fun clearAll() {
        Thread {
            val ok = try {
                contentResolver.delete(CallLog.Calls.CONTENT_URI, null, null); true
            } catch (e: Exception) {
                false
            }
            main.post {
                Toast.makeText(this, if (ok) "انمسح السجل" else "ما كدرت أمسح السجل", Toast.LENGTH_SHORT).show()
                load()
            }
        }.start()
    }

    private fun deleteOne(id: Long) {
        Thread {
            try {
                contentResolver.delete(CallLog.Calls.CONTENT_URI, CallLog.Calls._ID + "=?", arrayOf(id.toString()))
            } catch (e: Exception) {
            }
            main.post { load() }
        }.start()
    }

    private fun noPermission() {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.layoutDirection = View.LAYOUT_DIRECTION_RTL
        col.setBackgroundColor(T.BG)
        col.setPadding(dp(12), dp(12), dp(12), dp(12))
        Ui.fit(col, dp(12), dp(12))
        val title = T.label(this, "سجل المكالمات", 22f, T.INK, true)
        title.gravity = Gravity.CENTER
        col.addView(title, T.gap(this, 4))
        val m = T.label(
            this,
            "لعرض السجل اجعل «حولني» تطبيق الهاتف ووافق على صلاحية السجل من الشاشة الرئيسية.",
            15f, T.MUTED
        )
        m.gravity = Gravity.CENTER
        col.addView(m, T.gap(this, 20))
        col.addView(T.button(this, "فتح الشاشة الرئيسية", true) {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }, T.gap(this, 12))
        setContentView(col)
    }
}
