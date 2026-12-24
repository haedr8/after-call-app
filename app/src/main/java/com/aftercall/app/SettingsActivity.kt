package com.aftercall.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class SettingsActivity : Activity() {

    private val REQ_SAVE = 71
    private val REQ_OPEN = 72


    private var waLabel: TextView? = null

    private fun dp(v: Int): Int = T.dp(this, v)

    private fun chooseTheme() {
        val modes = arrayOf(Night.AUTO, Night.LIGHT, Night.DARK, Night.SYSTEM)
        val names = modes.map { Night.label(it) }.toTypedArray()
        val now = modes.indexOf(Night.mode(this)).coerceAtLeast(0)
        T.dialog(this)
            .setTitle("الوضع الداكن")
            .setSingleChoiceItems(names, now) { d, w ->
                Night.setMode(this, modes[w])
                d.dismiss()
                recreate()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun saveBackupFile() {
        try {
            startActivityForResult(
                Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/json")
                    .putExtra(Intent.EXTRA_TITLE, Backup.fileName()),
                REQ_SAVE
            )
        } catch (e: Exception) {
            toast("تعذر فتح مدير الملفات")
        }
    }

    private fun openBackupFile() {
        try {
            startActivityForResult(
                Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*"),
                REQ_OPEN
            )
        } catch (e: Exception) {
            toast("تعذر فتح مدير الملفات")
        }
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        val uri = data?.data
        if (res != RESULT_OK || uri == null) return
        when (req) {
            REQ_SAVE -> {
                val ok = try {
                    val os = try {
                        // t = يفرّغ الملف أولاً. بدونها، الحفظ فوق نسخة أكبر يترك
                        // بقاياها بالنهاية فيصير الملف تالف وما ينسترجع.
                        contentResolver.openOutputStream(uri, "wt")
                    } catch (e: Exception) {
                        contentResolver.openOutputStream(uri)
                    }
                    if (os == null) {
                        false
                    } else {
                        os.use { it.write(Backup.export(this).toByteArray(Charsets.UTF_8)) }
                        true
                    }
                } catch (e: Exception) {
                    false
                }
                if (ok) Remind.backupSaved(this)
                toast(if (ok) "تم حفظ النسخة ✅" else "تعذر حفظ الملف")
            }
            REQ_OPEN -> {
                val text = try {
                    contentResolver.openInputStream(uri)?.use {
                        String(it.readBytes(), Charsets.UTF_8)
                    } ?: ""
                } catch (e: Exception) {
                    ""
                }
                if (text.isBlank()) {
                    toast("تعذر قراءة الملف")
                    return
                }
                T.dialog(this)
                    .setTitle("استعادة نسخة")
                    .setMessage("راح تستبدل بياناتك الحالية ببيانات الملف. تريد تكمل؟")
                    .setPositiveButton("استعادة") { _, _ ->
                        val r = Backup.import(this, text)
                        toast(r.message)
                        if (r.ok) {
                            // عنده ملف نسخة، فما نذكّره هسه
                            Remind.backupSaved(this)
                            Remind.schedule(this)
                            Night.invalidate()
                            T.sync(this)
                            recreate()
                        }
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
            }
        }
    }

    private fun toast(s: String) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    }

    private fun sw(label: String, key: String, def: Boolean, after: ((Boolean) -> Unit)?): Switch {
        val s = Switch(this)
        s.text = label
        s.textSize = 15f
        s.setTextColor(T.INK)
        s.setPadding(0, dp(10), 0, dp(10))
        s.isChecked = Store.getBool(this, key, def)
        s.setOnCheckedChangeListener { _, v ->
            Store.setBool(this, key, v)
            if (after != null) after(v)
        }
        return s
    }

    private fun section(col: LinearLayout, title: String): LinearLayout {
        col.addView(T.label(this, title, 14f, T.MUTED, true), T.gap(this, 18))
        val c = T.card(this)
        col.addView(c, T.gap(this, 8))
        return c
    }

    private fun waName(v: String): String = when (v) {
        "regular" -> "واتساب العادي"
        "business" -> "واتساب للأعمال (Business)"
        "ask" -> "اسأل كل مرة"
        else -> "تلقائي"
    }

    private fun chooseWa() {
        val vals = arrayOf("auto", "regular", "business", "ask")
        val names = arrayOf(
            "تلقائي (العادي إذا موجود، وإلا Business)",
            "واتساب العادي",
            "واتساب للأعمال (Business)",
            "اسأل كل مرة"
        )
        var cur = vals.indexOf(Store.waPref(this))
        if (cur < 0) cur = 0
        T.dialog(this)
            .setTitle("أي واتساب تستخدم للرسائل؟")
            .setSingleChoiceItems(names, cur) { d, w ->
                Store.setWaPref(this, vals[w])
                waLabel?.text = "المختار: " + waName(vals[w])
                if (vals[w] == "business" && !Store.isInstalled(this, Store.WA_B)) {
                    toast("واتساب للأعمال غير مثبت على هذا الهاتف")
                }
                if (vals[w] == "regular" && !Store.isInstalled(this, Store.WA)) {
                    toast("واتساب العادي غير مثبت على هذا الهاتف")
                }
                d.dismiss()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        T.sync(this)
        Ui.bars(this)
        val sv = ScrollView(this)
        sv.setBackgroundColor(T.BG)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.layoutDirection = View.LAYOUT_DIRECTION_RTL
        col.setPadding(dp(16), dp(16), dp(16), dp(16))
        Ui.fit(col, dp(16), dp(16))

        val title = T.label(this, "⚙️ الإعدادات", 24f, T.INK, true)
        title.gravity = Gravity.CENTER
        col.addView(title, T.gap(this, 4))

        val a = section(col, "متى يظهر إشعار «انتهت المكالمة»؟")
        a.addView(sw("المكالمات الواردة", "in", true, null))
        a.addView(sw("المكالمات الصادرة", "out", true, null))
        a.addView(sw("المكالمات الفائتة (مع أزرار اتصال وواتساب)", "missed", true, null))

        val pp = section(col, "بعد إنهاء المكالمة")
        pp.addView(sw("افتح نافذة الخيارات مباشرة بعد إنهاء المكالمة", "popup", true, null))

        val ic = section(col, "الأرقام من التطبيقات الثانية")
        ic.addView(sw("عند الضغط على رقم بتطبيق آخر (طلبات…) افتح خيارات حولني", "intercept", true, null))

        val w = section(col, "تطبيق واتساب")
        val wl = T.label(this, "المختار: " + waName(Store.waPref(this)), 14f, T.MUTED)
        waLabel = wl
        w.addView(wl)
        w.addView(T.button(this, "📱 اختيار واتساب (العادي / للأعمال)", false) { chooseWa() }, T.gap(this, 10))

        val th = section(col, "المظهر")
        val thLbl = T.label(this, Night.describe(this), 13f, T.MUTED)
        th.addView(thLbl)
        th.addView(T.button(this, "🌙 الوضع الداكن", false) { chooseTheme() }, T.gap(this, 10))

        val bl = section(col, "حظر الأرقام")
        bl.addView(
            T.label(this, "المكالمة من رقم محظور تُرفض قبل أن يرن الهاتف.", 13f, T.MUTED)
        )
        bl.addView(T.button(this, "🚫 إدارة الأرقام المحظورة", false) {
            startActivity(Intent(this, BlockedActivity::class.java))
        }, T.gap(this, 10))

        val c = section(col, "الرسائل")
        c.addView(T.button(this, "✏️ تعديل رسائل الأزرار", true) { editTemplates() })

        val d = section(col, "النسخ الاحتياطي")
        d.addView(
            T.label(
                this,
                "تحفظ ملفاً على جهازك فيه كل شيء: الرسائل الجاهزة، المصاريف، " +
                    "الديون، عناوين الزباين، الأرقام المحظورة، التذكيرات والإعدادات. لا يُرسل لأي مكان.",
                13f, T.MUTED
            )
        )
        d.addView(T.button(this, "💾 حفظ نسخة في ملف", true) { saveBackupFile() }, T.gap(this, 10))
        d.addView(T.button(this, "📂 استعادة من ملف", false) { openBackupFile() }, T.gap(this, 10))
        d.addView(T.button(this, "📤 نسخ للحافظة (الطريقة القديمة)", false) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("حولني", Store.backup(this))
            if (Build.VERSION.SDK_INT >= 33) {
                val ex = PersistableBundle()
                ex.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                clip.description.extras = ex
            }
            cm.setPrimaryClip(clip)
            toast("تم النسخ ✅ الصقه بمكان آمن")
        }, T.gap(this, 14))
        d.addView(T.button(this, "📥 استعادة من الحافظة", false) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip
            val t = if (clip != null && clip.itemCount > 0) {
                clip.getItemAt(0).coerceToText(this).toString()
            } else {
                ""
            }
            toast(
                if (Store.restore(this, t)) "تمت الاستعادة ✅ أعد فتح الإعدادات"
                else "ما لقيت نسخة صالحة بالحافظة"
            )
        }, T.gap(this, 10))

        col.addView(T.button(this, "رجوع", true) { finish() }, T.gap(this, 22))

        sv.addView(
            col,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        setContentView(sv)
        // من إشعار «احفظ نسخة» أو شاشة التذكيرات: نفتح الحفظ مباشرة
        if (savedInstanceState == null && intent.getBooleanExtra("save_backup", false)) saveBackupFile()
    }

    // قائمة الأزرار: كل زر يُعدَّل لحاله ويُحفظ فوراً، والاستعادة الافتراضية تحتاج تأكيداً
    private fun editTemplates() {
        val cur = Store.templates(this)
        val items = ArrayList<String>()
        for (t in cur) items.add(t.label + "\n" + t.text)
        items.add("➕ إضافة زر جديد")
        items.add("↩️ استعادة الأزرار الافتراضية")
        T.dialog(this)
            .setTitle("أزرار الرسائل (اضغط على زر لتعديله)")
            .setItems(items.toTypedArray()) { _, w ->
                when {
                    w < cur.size -> editOne(w)
                    w == cur.size -> editOne(-1)
                    else -> confirmReset()
                }
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun editOne(idx: Int) {
        val cur = Store.templates(this)
        val old: Tpl? = if (idx >= 0 && idx < cur.size) cur[idx] else null
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.setPadding(dp(20), dp(10), dp(20), dp(4))
        val l = T.edit(this)
        l.hint = "اسم الزر (مثال: 📍 لوكيشن)"
        l.setSingleLine()
        l.setText(old?.label ?: "")
        val t = T.edit(this)
        t.hint = "نص الرسالة (اتركه فارغاً ليفتح المحادثة فقط)"
        t.minLines = 2
        t.setText(old?.text ?: "")
        box.addView(l)
        box.addView(t)
        val b = T.dialog(this)
            .setTitle(if (old == null) "زر جديد" else "تعديل الزر")
            .setView(box)
            .setCancelable(false)
            .setPositiveButton("حفظ", null)
            .setNegativeButton("إلغاء") { _, _ -> editTemplates() }
        if (old != null) {
            b.setNeutralButton("🗑 حذف") { _, _ -> confirmDelete(idx) }
        }
        val d = b.create()
        d.show()
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val x = l.text.toString().trim()
            val y = t.text.toString().trim()
            if (x.isEmpty()) {
                toast("اكتب اسم الزر")
                return@setOnClickListener
            }
            val list = ArrayList(Store.templates(this))
            if (old != null && idx < list.size) {
                list[idx] = Tpl(x, y)
            } else {
                if (list.size >= 12) {
                    toast("الحد الأقصى 12 زراً")
                    return@setOnClickListener
                }
                list.add(Tpl(x, y))
            }
            Store.saveTemplates(this, list)
            d.dismiss()
            toast("تم الحفظ ✅")
            editTemplates()
        }
    }

    private fun confirmDelete(idx: Int) {
        val list = ArrayList(Store.templates(this))
        if (idx < 0 || idx >= list.size) {
            editTemplates()
            return
        }
        T.dialog(this)
            .setTitle("حذف هذا الزر؟")
            .setMessage(list[idx].label)
            .setPositiveButton("حذف") { _, _ ->
                if (list.size <= 1) {
                    toast("لازم يبقى زر واحد على الأقل")
                } else {
                    list.removeAt(idx)
                    Store.saveTemplates(this, list)
                    toast("تم الحذف")
                }
                editTemplates()
            }
            .setNegativeButton("إلغاء") { _, _ -> editTemplates() }
            .show()
    }

    private fun confirmReset() {
        T.dialog(this)
            .setTitle("استعادة الأزرار الافتراضية؟")
            .setMessage("كل تعديلاتك على الأزرار راح تنحذف.")
            .setPositiveButton("استعادة") { _, _ ->
                Store.resetTemplates(this)
                toast("رجعت الأزرار الافتراضية ✅")
                editTemplates()
            }
            .setNegativeButton("إلغاء") { _, _ -> editTemplates() }
            .show()
    }
}
