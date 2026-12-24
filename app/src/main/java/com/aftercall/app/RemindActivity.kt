package com.aftercall.app

import android.app.Activity
import android.app.DatePickerDialog
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// شاشة التذكيرات: الدهن والنسخة الاحتياطية
class RemindActivity : Activity() {

    private lateinit var sv: ScrollView

    private fun dp(v: Int) = T.dp(this, v)
    private fun date(t: Long): String = SimpleDateFormat("d/M/yyyy", Locale.US).format(Date(t))

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        T.sync(this)
        Ui.bars(this)
        sv = ScrollView(this)
        sv.setBackgroundColor(T.BG)
        setContentView(sv)
    }

    override fun onResume() {
        super.onResume()
        draw()
    }

    private fun toggle(text: String, on: Boolean, f: (Boolean) -> Unit): Switch {
        val s = Switch(this)
        s.text = text
        s.textSize = 16f
        s.setTextColor(T.INK)
        s.layoutDirection = View.LAYOUT_DIRECTION_RTL
        s.isChecked = on
        s.setOnCheckedChangeListener { _, v ->
            f(v)
            draw()
        }
        return s
    }

    private fun draw() {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.layoutDirection = View.LAYOUT_DIRECTION_RTL
        col.setPadding(dp(16), dp(16), dp(16), dp(16))
        Ui.fit(col, dp(16), dp(16))
        val title = T.label(this, "⏰ التذكيرات", 24f, T.INK, true)
        title.gravity = Gravity.CENTER
        col.addView(title)

        if (!Remind.canNotify(this)) {
            val w = T.card(this)
            w.addView(T.label(this, "الإشعارات مطفية، فما راح يوصلك أي تذكير.", 14f, T.WARN, true))
            w.addView(T.button(this, "تشغيل الإشعارات", true) {
                Grant.openFirst(
                    this,
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                )
            }, T.gap(this, 10))
            col.addView(w, T.gap(this, 14))
        }

        // ---- الدهن ----
        val o = T.card(this)
        val on = Remind.oilOn(this)
        o.addView(toggle("🛢 ذكّرني بتبديل الدهن", on) {
            Remind.setOilOn(this, it)
            if (it) askDays()
        })
        if (on) {
            val last = Remind.oilLast(this)
            val days = Remind.oilDays(this)
            val left = Remind.daysLeft(last, days, System.currentTimeMillis())
            val st = when {
                left > 0 -> "باقي " + Remind.days(left)
                left == 0 -> "اليوم موعده"
                else -> "تأخر " + Remind.days(-left)
            }
            o.addView(T.label(this, st, 22f, if (left > 0) T.OK else T.DANGER, true), T.gap(this, 10))
            o.addView(
                T.label(
                    this, "آخر تبديل: " + date(last) + "\nالموعد الجاي: " + date(Remind.dueAt(last, days)) +
                        "\nالمدة: كل " + Remind.days(days), 14f, T.MUTED
                ), T.gap(this, 4)
            )
            o.addView(T.button(this, "✅ بدّلته اليوم", true) {
                Remind.setOilLast(this, System.currentTimeMillis())
                toast("تمام، أذكّرك بعد " + Remind.days(Remind.oilDays(this)))
                draw()
            }, T.gap(this, 12))
            o.addView(T.button(this, "📅 تاريخ آخر تبديل", false) { askDate() }, T.gap(this, 8))
            o.addView(T.button(this, "🔁 كل كم يوم؟", false) { askDays() }, T.gap(this, 8))
        } else {
            o.addView(
                T.label(this, "تحدد كل كم يوم تبدّل، ويجيك إشعار من يصير الموعد.", 13f, T.MUTED), T.gap(this, 6)
            )
        }
        col.addView(o, T.gap(this, 14))

        // ---- النسخة ----
        val k = T.card(this)
        k.addView(toggle("💾 ذكّرني أحفظ نسخة كل شهر", Remind.backupOn(this)) { Remind.setBackupOn(this, it) })
        val bl = Remind.backupLast(this)
        k.addView(
            T.label(
                this, if (bl == 0L) "ما محفوظة أي نسخة لحد الآن" else "آخر نسخة: " + date(bl),
                15f, if (bl == 0L) T.WARN else T.OK, true
            ), T.gap(this, 8)
        )
        k.addView(
            T.label(
                this, "النسخة بيها العناوين والمصاريف والديون والأرقام المحظورة. إذا تبدّل موبايلك، تسترجعها كلها.",
                13f, T.MUTED
            ), T.gap(this, 4)
        )
        k.addView(T.button(this, "💾 احفظ نسخة هسه", true) {
            startActivity(Intent(this, SettingsActivity::class.java).putExtra("save_backup", true))
        }, T.gap(this, 12))
        col.addView(k, T.gap(this, 14))

        // ---- الدين ----
        val d = T.card(this)
        d.addView(T.label(this, "💳 تذكير شخص بدين", 16f, T.INK, true))
        d.addView(
            T.label(
                this, "من «مصاريفي» اضغط على اسم الشخص اللي داينته، واختار «ذكّره بالواتساب».", 13f, T.MUTED
            ), T.gap(this, 4)
        )
        d.addView(T.button(this, "فتح مصاريفي", false) {
            startActivity(Intent(this, BudgetActivity::class.java))
        }, T.gap(this, 10))
        col.addView(d, T.gap(this, 14))

        val y = sv.scrollY
        sv.removeAllViews()
        sv.addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.requestApplyInsets()
        sv.post { sv.scrollTo(0, y) }
    }

    private fun askDays() {
        val et = T.edit(this)
        et.inputType = InputType.TYPE_CLASS_NUMBER
        et.textDirection = View.TEXT_DIRECTION_LTR
        et.hint = "مثال: 30"
        et.setText(Remind.oilDays(this).toString())
        et.setSelection(et.text.length)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)
        box.addView(et)
        val dlg = T.dialog(this)
            .setTitle("كل كم يوم تبدّل الدهن؟")
            .setView(box)
            .setNegativeButton("إلغاء", null)
        T.keep(dlg, "حفظ") {
            val v = Budget.parse(et.text.toString())
            if (v !in 1..365) {
                toast("اكتب رقم من 1 إلى 365")
                return@keep false
            } else {
                Remind.setOilDays(this, v.toInt())
                draw()
            }
            true
        }
    }

    private fun askDate() {
        val c = Calendar.getInstance().apply { timeInMillis = Remind.oilLast(this@RemindActivity) }
        val d = DatePickerDialog(
            this,
            if (T.dark) android.R.style.Theme_Material_Dialog_Alert
            else android.R.style.Theme_Material_Light_Dialog_Alert,
            { _, y, m, day ->
                val x = Calendar.getInstance().apply { set(y, m, day, 12, 0, 0) }
                Remind.setOilLast(this, x.timeInMillis)
                draw()
            },
            c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)
        )
        d.datePicker.maxDate = System.currentTimeMillis()
        d.show()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
