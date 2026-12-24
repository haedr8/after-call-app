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
        val type: Int, val date: Long, val dur: Long, val acc: String
    )

    private fun dp(v: Int) = T.dp(this, v)

    private val main = Handler(Looper.getMainLooper())
    private var items: List<Entry> = emptyList()
    private var all: List<Entry> = emptyList()
    private var sims: List<Sims.Sim> = emptyList()
    private var filter = ""
    private var failed = false
    private var chips: LinearLayout? = null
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
        val ch = LinearLayout(this)
        ch.orientation = LinearLayout.HORIZONTAL
        ch.layoutDirection = View.LAYOUT_DIRECTION_RTL
        ch.visibility = View.GONE
        chips = ch
        col.addView(ch, T.gap(this, 10))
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

    // «الكل / شريحة 1 / شريحة 2»، تطلع بس إذا الجهاز بشريحتين
    private fun drawChips() {
        val ch = chips ?: return
        ch.removeAllViews()
        ch.visibility = if (sims.isEmpty()) View.GONE else View.VISIBLE
        if (sims.isEmpty()) {
            filter = ""
            return
        }
        val opts = listOf<Triple<String, String, Int>>(Triple("", "الكل", T.TEAL)) +
            sims.map { Triple(it.id, it.full, it.color) }
        for ((id, label, color) in opts) {
            val on = filter == id
            val t = T.label(this, label, 14f, if (on) (if (id.isEmpty()) T.ONCOLOR else 0xFFFFFFFF.toInt()) else T.INK, true)
            t.gravity = Gravity.CENTER
            t.maxLines = 1
            t.ellipsize = android.text.TextUtils.TruncateAt.END
            t.background = T.ripple(this, if (on) color else T.TONAL, 22)
            t.setPadding(dp(8), 0, dp(8), 0)
            t.setOnClickListener {
                filter = id
                drawChips()
                show()
            }
            val lp = LinearLayout.LayoutParams(0, dp(42), if (id.isEmpty()) 0.7f else 1f)
            lp.setMargins(dp(3), 0, dp(3), 0)
            ch.addView(t, lp)
        }
    }

    private fun show() {
        items = if (filter.isEmpty()) all else all.filter { Sims.find(sims, it.acc)?.id == filter }
        adapter.notifyDataSetChanged()
        status?.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        status?.text = when {
            failed -> "ما كدرت أقرأ السجل. تأكد من صلاحية سجل المكالمات"
            filter.isNotEmpty() -> "لا توجد مكالمات على هذه الشريحة"
            else -> "لا توجد مكالمات"
        }
        clearBtn?.visibility = if (all.isEmpty()) View.GONE else View.VISIBLE
    }

    // Reads the log off the main thread so the screen opens immediately.
    private fun load() {
        val my = ++gen
        Thread {
            val out = ArrayList<Entry>()
            val sl = Sims.dual(applicationContext)
            var bad = false
            try {
                val args = Bundle().apply {
                    putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, CallLog.Calls.DATE + " DESC")
                    putInt(ContentResolver.QUERY_ARG_LIMIT, 300)
                }
                contentResolver.query(
                    CallLog.Calls.CONTENT_URI,
                    arrayOf(
                        CallLog.Calls._ID, CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME,
                        CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION,
                        CallLog.Calls.PHONE_ACCOUNT_ID
                    ),
                    args, null
                )?.use { c ->
                    while (c.moveToNext()) {
                        out.add(
                            Entry(
                                c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "",
                                c.getInt(3), c.getLong(4), c.getLong(5), c.getString(6) ?: ""
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                bad = out.isEmpty()
            }
            main.post {
                if (my != gen || isFinishing) return@post
                all = out
                failed = bad
                sims = sl
                if (sl.none { it.id == filter }) filter = ""
                drawChips()
                show()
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
        txt.setPaddingRelative(dp(12), 0, 0, 0)
        val l1 = T.label(this, "", 16f, T.INK, true)
        l1.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        txt.addView(l1)
        val l2 = T.label(this, "", 13f, T.MUTED)
        l2.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        txt.addView(l2)
        line.addView(txt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sb = T.label(this, "", 14f, 0xFFFFFFFF.toInt(), true)
        sb.gravity = Gravity.CENTER
        line.addView(sb, LinearLayout.LayoutParams(dp(26), dp(30)).also { it.marginStart = dp(8) })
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
        val sb = line.getChildAt(2) as TextView
        val sim = Sims.find(sims, e.acc)
        sb.visibility = if (sim == null) View.GONE else View.VISIBLE
        if (sim != null) {
            sb.text = sim.slot.toString()
            sb.background = T.shape(this, sim.color, 7)
            sb.contentDescription = sim.full
        }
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
                        .putExtra("sim", sim?.id ?: "")
                )
            }
        }
        box.setOnLongClickListener {
            T.dialog(this)
                .setTitle(
                    if (e.name.isNotBlank()) e.name
                    else if (e.number.isBlank()) "رقم مخفي" else Store.pretty(e.number)
                )
                .setItems(
                    // الرقم المخفي ما ينحظر من هنا (ماكو رقم)، حظره من شاشة الأرقام المحظورة
                    if (e.number.isBlank()) arrayOf("حذف من السجل") else arrayOf(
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
        T.dialog(this)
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
