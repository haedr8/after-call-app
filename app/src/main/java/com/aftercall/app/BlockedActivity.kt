package com.aftercall.app

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast

// إدارة الأرقام المحظورة
class BlockedActivity : Activity() {

    private fun dp(v: Int) = T.dp(this, v)

    private var items: List<Blocked.Item> = emptyList()
    private var status: TextView? = null

    private val adapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(p: Int) = items[p]
        override fun getItemId(p: Int) = p.toLong()
        override fun getView(p: Int, convert: View?, parent: ViewGroup?): View = row(items[p])
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        T.sync(this)
        Ui.bars(this)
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
        setContentView(lv)
        load()
    }

    private fun header(): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val title = T.label(this, "الأرقام المحظورة", 22f, T.INK, true)
        title.gravity = Gravity.CENTER
        col.addView(title, T.gap(this, 4))
        val hint = T.label(
            this,
            "المكالمة من رقم محظور تُرفض قبل أن يرن الهاتف، ولا يظهر لك إشعار.",
            13f, T.MUTED
        )
        hint.gravity = Gravity.CENTER
        col.addView(hint, T.gap(this, 12))
        col.addView(T.button(this, "➕ إضافة رقم", true) { addDialog() }, T.gap(this, 10))

        val sw = android.widget.Switch(this)
        sw.text = "حظر المكالمات من الأرقام المخفية"
        sw.textSize = 15f
        sw.layoutDirection = View.LAYOUT_DIRECTION_RTL
        sw.isChecked = Blocked.hideUnknown(this)
        sw.setTextColor(T.INK)
        sw.setOnCheckedChangeListener { _, v -> Blocked.setHideUnknown(this, v) }
        col.addView(sw, T.gap(this, 14))

        val s = T.label(this, "", 15f, T.MUTED)
        s.gravity = Gravity.CENTER
        status = s
        col.addView(s, T.gap(this, 16))
        col.setPadding(0, 0, 0, dp(6))
        col.layoutParams = AbsListView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        return col
    }

    private fun load() {
        items = Blocked.all(this)
        adapter.notifyDataSetChanged()
        status?.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        status?.text = "ما عندك أرقام محظورة"
    }

    private fun addDialog(prefill: String = "") {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val pad = dp(18)
        box.setPadding(pad, dp(8), pad, 0)
        val num = EditText(this)
        num.hint = "رقم الهاتف"
        num.inputType = android.text.InputType.TYPE_CLASS_PHONE
        num.setText(prefill)
        box.addView(num)
        val why = EditText(this)
        why.hint = "السبب (اختياري)"
        why.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.addView(why)
        AlertDialog.Builder(this)
            .setTitle("حظر رقم")
            .setView(box)
            .setPositiveButton("حظر") { _, _ ->
                val n = num.text.toString()
                if (n.filter { it.isDigit() }.length < 6) {
                    Toast.makeText(this, "الرقم قصير", Toast.LENGTH_SHORT).show()
                } else {
                    Blocked.add(this, n, why.text.toString())
                    load()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun row(e: Blocked.Item): View {
        val box = T.card(this)
        box.setPadding(dp(14), dp(12), dp(14), dp(12))
        val line = LinearLayout(this)
        line.orientation = LinearLayout.HORIZONTAL
        line.gravity = Gravity.CENTER_VERTICAL
        line.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val txt = LinearLayout(this)
        txt.orientation = LinearLayout.VERTICAL
        val l1 = T.label(this, Store.prettyLtr(e.number), 16f, T.INK, true)
        l1.textDirection = View.TEXT_DIRECTION_LTR
        l1.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        txt.addView(l1)
        if (e.reason.isNotBlank()) {
            val l2 = T.label(this, e.reason, 13f, T.MUTED)
            l2.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            txt.addView(l2)
        }
        line.addView(txt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        line.addView(T.button(this, "رفع الحظر", false) {
            Blocked.remove(this, e.number)
            load()
        })
        box.addView(line)
        val wrap = FrameLayout(this)
        wrap.setPadding(0, dp(3), 0, dp(3))
        wrap.addView(box)
        return wrap
    }
}
