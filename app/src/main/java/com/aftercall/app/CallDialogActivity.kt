package com.aftercall.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class CallDialogActivity : Activity() {

    private class Opt(val label: String, val outline: Boolean = false, val action: () -> Unit)

    private var number = ""
    private var name = ""
    private var noteView: TextView? = null
    private var pendingLoc: ((Location) -> Unit)? = null

    private fun dp(v: Int): Int = T.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        T.sync(this)
        number = Store.cleanPhone(intent.getStringExtra("number") ?: "")
        name = intent.getStringExtra("name") ?: ""
        build()
    }

    private fun build() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL
        root.setPadding(dp(18), dp(18), dp(18), dp(10))

        if (number.isNotBlank()) {
            // ---- رأس: حرف أول + الاسم + الرقم المقسم ----
            val head = LinearLayout(this)
            head.orientation = LinearLayout.HORIZONTAL
            head.gravity = Gravity.CENTER_VERTICAL
            head.layoutDirection = View.LAYOUT_DIRECTION_RTL
            val av = TextView(this)
            av.text = if (name.isNotBlank()) name.trim().take(1) else "#"
            av.gravity = Gravity.CENTER
            av.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            av.typeface = Typeface.DEFAULT_BOLD
            av.setTextColor(T.TEAL)
            av.background = T.shape(this, T.TONAL, 24)
            head.addView(av, LinearLayout.LayoutParams(dp(48), dp(48)))
            val htx = LinearLayout(this)
            htx.orientation = LinearLayout.VERTICAL
            htx.setPadding(dp(12), 0, dp(4), 0)
            val title = T.label(this, if (name.isNotBlank()) name else Store.prettyLtr(number), 20f, T.INK, true)
            if (name.isBlank()) title.textDirection = View.TEXT_DIRECTION_LTR
            title.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            title.maxLines = 1
            htx.addView(title)
            val sub = T.label(this, if (name.isNotBlank()) Store.prettyLtr(number) else "رقم غير محفوظ", 14f, T.MUTED)
            if (name.isNotBlank()) sub.textDirection = View.TEXT_DIRECTION_LTR
            sub.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            htx.addView(sub)
            head.addView(htx, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            root.addView(head)

            val nv = T.label(this, "", 14f, T.WARN, true)
            nv.background = T.shape(this, T.AMBER, 12)
            nv.setPadding(dp(12), dp(8), dp(12), dp(8))
            T.iconStart(this, nv, R.drawable.ic_note, T.WARN, 18)
            noteView = nv
            root.addView(nv, T.gap(this, 12))
            refreshNote()

            // ---- الإجراءان الأساسيان ----
            val main = LinearLayout(this)
            main.orientation = LinearLayout.HORIZONTAL
            main.layoutDirection = View.LAYOUT_DIRECTION_RTL
            main.addView(bigBtn("اتصال", R.drawable.ic_call, T.TEAL) { callBack() }, bigLp())
            main.addView(bigBtn("اتصال واتساب", R.drawable.ic_call, WA_GREEN) { waCall() }, bigLp())
            root.addView(main, T.gap(this, 14))

            // ---- رسائل واتساب الجاهزة ----
            root.addView(T.label(this, "رسالة واتساب جاهزة", 13f, T.MUTED, true), T.gap(this, 16))
            addTemplates(root)

            // ---- أدوات ثانوية ----
            val tools = LinearLayout(this)
            tools.orientation = LinearLayout.HORIZONTAL
            tools.layoutDirection = View.LAYOUT_DIRECTION_RTL
            tools.addView(smallBtn("موقعي", R.drawable.ic_location) { sendLocation() }, smallLp())
            tools.addView(smallBtn("العنوان", R.drawable.ic_note) { editNote() }, smallLp())
            tools.addView(smallBtn("SMS", R.drawable.ic_sms) { openSms() }, smallLp())
            if (name.isBlank()) tools.addView(smallBtn("حفظ", R.drawable.ic_person_add) { saveContact() }, smallLp())
            root.addView(tools, T.gap(this, 12))
        } else {
            root.addView(T.label(this, "رسالة واتساب", 20f, T.INK, true))
            val msg = T.label(
                this, "اختر رسالة لفتح واتساب، أو حدّد الرقم أولًا لإرسالها له مباشرة.",
                14f, T.MUTED
            )
            root.addView(msg, T.gap(this, 4))
            root.addView(T.label(this, "رسالة واتساب جاهزة", 13f, T.MUTED, true), T.gap(this, 14))
            addTemplates(root)
            val tools = LinearLayout(this)
            tools.orientation = LinearLayout.HORIZONTAL
            tools.layoutDirection = View.LAYOUT_DIRECTION_RTL
            tools.addView(smallBtn("أدخل الرقم", R.drawable.ic_dialpad) { askNumber() }, smallLp())
            tools.addView(smallBtn("جهات الاتصال", R.drawable.ic_person) { pickContact() }, smallLp())
            tools.addView(smallBtn("موقعي", R.drawable.ic_location) { sendLocation() }, smallLp())
            tools.addView(smallBtn("الاتصال", R.drawable.ic_call) { callBack() }, smallLp())
            root.addView(tools, T.gap(this, 12))
        }

        // ---- إغلاق ----
        val close = TextView(this)
        close.text = "إغلاق"
        close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        close.setTextColor(T.MUTED)
        close.typeface = Typeface.DEFAULT_BOLD
        close.gravity = Gravity.CENTER
        close.setPadding(0, dp(12), 0, dp(12))
        close.background = T.ripple(this, T.WHITE, 14)
        close.setOnClickListener { finish() }
        root.addView(close, T.gap(this, 6))

        val sv = ScrollView(this)
        sv.addView(root)
        setContentView(sv)
        window.setBackgroundDrawable(T.shape(this, T.WHITE, 24))
        val sw = resources.displayMetrics.widthPixels
        window.setLayout(minOf((sw * 0.94f).toInt(), dp(460)), ViewGroup.LayoutParams.WRAP_CONTENT)
        setFinishOnTouchOutside(true)
    }

    private val WA_GREEN = 0xFF1FA67A.toInt()

    private fun bigLp(): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(0, dp(76), 1f)
        p.setMargins(dp(4), 0, dp(4), 0)
        return p
    }

    private fun smallLp(): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(0, dp(64), 1f)
        p.setMargins(dp(3), 0, dp(3), 0)
        return p
    }

    // زر كبير ممتلئ بأيقونة فوق النص
    private fun bigBtn(t: String, icon: Int, color: Int, onClick: () -> Unit): TextView {
        val b = TextView(this)
        b.text = t
        b.gravity = Gravity.CENTER
        b.setTextColor(T.WHITE)
        b.typeface = Typeface.DEFAULT_BOLD
        b.maxLines = 1
        b.setAutoSizeTextTypeUniformWithConfiguration(11, 16, 1, TypedValue.COMPLEX_UNIT_SP)
        b.background = T.ripple(this, color, 18)
        b.setPadding(dp(6), dp(10), dp(6), dp(8))
        T.iconTop(this, b, icon, T.WHITE, 24)
        b.isClickable = true
        b.setOnClickListener { onClick() }
        return b
    }

    // زر صغير بإطار وأيقونة فوق النص
    private fun smallBtn(t: String, icon: Int, onClick: () -> Unit): TextView {
        val b = TextView(this)
        b.text = t
        b.gravity = Gravity.CENTER
        b.setTextColor(T.TEAL)
        b.maxLines = 1
        b.setAutoSizeTextTypeUniformWithConfiguration(10, 13, 1, TypedValue.COMPLEX_UNIT_SP)
        b.background = T.ripple(this, T.WHITE, 14, T.LINE)
        b.setPadding(dp(4), dp(8), dp(4), dp(6))
        T.iconTop(this, b, icon, T.TEAL, 20)
        b.isClickable = true
        b.setOnClickListener { onClick() }
        return b
    }

    private fun addTemplates(root: LinearLayout) {
        val t = Store.templates(this)
        var i = 0
        while (i < t.size) {
            val a = t[i]
            val b = if (i + 1 < t.size) t[i + 1] else null
            addRow(
                root,
                Opt(a.label) { openWhatsApp(a.text) },
                if (b != null) Opt(b.label) { openWhatsApp(b.text) } else null
            )
            i += 2
        }
    }

    private fun askNumber() {
        val et = T.edit(this)
        et.inputType = android.text.InputType.TYPE_CLASS_PHONE
        et.hint = "07xxxxxxxxx"
        et.textDirection = View.TEXT_DIRECTION_LTR
        T.dialog(this)
            .setTitle("رقم الزبون")
            .setView(et)
            .setPositiveButton("تم") { _, _ ->
                val n = et.text.toString().trim()
                if (n.isNotBlank()) {
                    number = Store.cleanPhone(n)
                    name = ""
                    build()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun pickContact() {
        try {
            startActivityForResult(
                Intent(
                    Intent.ACTION_PICK,
                    android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI
                ),
                31
            )
        } catch (e: Exception) {
            Toast.makeText(this, "تعذر فتح جهات الاتصال", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode == 31 && resultCode == RESULT_OK && uri != null) {
            try {
                contentResolver.query(
                    uri,
                    arrayOf(
                        android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER,
                        android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME
                    ),
                    null, null, null
                )?.use { c ->
                    if (c.moveToFirst()) {
                        number = Store.cleanPhone(c.getString(0) ?: "")
                        name = c.getString(1) ?: ""
                    }
                }
            } catch (e: Exception) {
            }
            build()
        }
    }

    private fun refreshNote() {
        val a = Store.getAddr(this, number)
        val t = when {
            a.text.isNotBlank() && a.hasLoc -> "\uD83D\uDCCD " + a.text
            a.hasLoc -> "\uD83D\uDCCD موقع محفوظ لهذا الزبون"
            else -> a.text
        }
        noteView?.text = t
        noteView?.visibility = if (t.isBlank()) View.GONE else View.VISIBLE
    }

    private fun editNote() {
        val a = Store.getAddr(this, number)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val pad = T.dp(this, 18)
        box.setPadding(pad, T.dp(this, 8), pad, 0)

        val et = T.edit(this)
        et.hint = "مثال: عمارة 5 / الطابق 3 / الباب الأزرق / يحتاج نداء"
        et.layoutDirection = View.LAYOUT_DIRECTION_RTL
        et.setText(a.text)
        box.addView(et)

        lateinit var dlg: AlertDialog

        if (a.hasLoc) {
            val when_ = if (a.at > 0) {
                android.text.format.DateUtils.getRelativeTimeSpanString(
                    a.at, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS
                ).toString()
            } else ""
            box.addView(T.label(this, "موقع محفوظ $when_", 13f, T.MUTED), T.gap(this, 10))
            box.addView(T.button(this, "\uD83D\uDDFA افتح العنوان بالخريطة", false) {
                dlg.dismiss()
                openSavedAddr()
            }, T.gap(this, 8))
        }
        box.addView(T.button(this, "\uD83D\uDCCD احفظ موقعي الحالي كعنوان الزبون", true) {
            Store.setNote(this, number, et.text.toString())
            dlg.dismiss()
            saveAddrHere()
        }, T.gap(this, 8))

        val b = T.dialog(this)
            .setTitle("عنوان هذا الزبون")
            .setView(box)
            .setPositiveButton("حفظ") { _, _ ->
                Store.setNote(this, number, et.text.toString())
                refreshNote()
            }
            .setNegativeButton("إلغاء", null)
        if (!a.isEmpty) {
            b.setNeutralButton("حذف") { _, _ ->
                Store.clearAddr(this, number)
                refreshNote()
            }
        }
        dlg = b.create()
        dlg.show()
    }

    private fun makeBtn(o: Opt): Button {
        val b = if (o.outline) {
            T.button(this, o.label, false) { o.action() }
        } else {
            T.tonal(this, o.label) { o.action() }
        }
        b.maxLines = 1
        b.setAutoSizeTextTypeUniformWithConfiguration(10, 16, 1, TypedValue.COMPLEX_UNIT_SP)
        return b
    }

    private fun addRow(root: LinearLayout, a: Opt, b: Opt?) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.layoutDirection = View.LAYOUT_DIRECTION_RTL
        fun lp(): LinearLayout.LayoutParams {
            val p = LinearLayout.LayoutParams(0, dp(50), 1f)
            p.setMargins(dp(4), dp(3), dp(4), dp(3))
            return p
        }
        row.addView(makeBtn(a), lp())
        if (b != null) row.addView(makeBtn(b), lp())
        root.addView(
            row,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
    }

    private fun lastKnown(lm: LocationManager): Location? {
        var best: Location? = null
        for (p in lm.getProviders(true)) {
            try {
                val l = lm.getLastKnownLocation(p)
                if (l != null && (best == null || l.time > best.time)) best = l
            } catch (e: SecurityException) {
            }
        }
        return best
    }

    private fun shareLoc(l: Location) {
        openWhatsApp(
            "السلام عليكم، هذا موقعي الحالي:\nhttps://maps.google.com/?q=" + l.latitude + "," + l.longitude
        )
    }

    private fun withLocation(cb: (Location) -> Unit) {
        val fine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) {
            pendingLoc = cb
            Grant.request(
                this,
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                21
            )
            return
        }
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val best = lastKnown(lm)
        if (best != null && System.currentTimeMillis() - best.time < 120000) {
            cb(best)
            return
        }
        if (Build.VERSION.SDK_INT >= 30) {
            val prov = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .firstOrNull {
                    try {
                        lm.isProviderEnabled(it)
                    } catch (e: Exception) {
                        false
                    }
                }
            if (prov != null) {
                Toast.makeText(this, "جاري تحديد الموقع...", Toast.LENGTH_SHORT).show()
                try {
                    lm.getCurrentLocation(prov, null, mainExecutor) { loc ->
                        if (loc != null) {
                            cb(loc)
                        } else if (best != null) {
                            cb(best)
                        } else {
                            Toast.makeText(this, "تعذر تحديد الموقع", Toast.LENGTH_LONG).show()
                        }
                    }
                    return
                } catch (e: SecurityException) {
                }
            }
        }
        if (best != null) {
            cb(best)
        } else {
            Toast.makeText(this, "شغّل الموقع (GPS) وحاول مرة ثانية", Toast.LENGTH_LONG).show()
        }
    }

    private fun sendLocation() = withLocation { shareLoc(it) }

    // الزبون أمامك الآن: ضغطة واحدة تحفظ بابه لهذا الرقم إلى الأبد
    private fun saveAddrHere() {
        withLocation { l ->
            Store.setAddrLoc(this, number, l.latitude, l.longitude)
            Toast.makeText(this, "انحفظ موقع الزبون لهذا الرقم ✅", Toast.LENGTH_SHORT).show()
            refreshNote()
        }
    }

    private fun openSavedAddr() {
        val a = Store.getAddr(this, number)
        if (!a.hasLoc) return
        val label = Uri.encode(if (a.text.isBlank()) "عنوان الزبون" else a.text)
        try {
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("geo:${a.lat},${a.lon}?q=${a.lat},${a.lon}($label)"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            Toast.makeText(this, "ما لقيت تطبيق خرائط", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 21 && grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
            val cb = pendingLoc
            pendingLoc = null
            if (cb != null) withLocation(cb) else sendLocation()
        }
        if (requestCode == 41 && grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
            callBack()
        }
    }

    private fun withWa(go: (String?) -> Unit) {
        if (Store.waPref(this) == "ask" &&
            Store.isInstalled(this, Store.WA) && Store.isInstalled(this, Store.WA_B)
        ) {
            T.dialog(this)
                .setTitle("أي واتساب؟")
                .setItems(arrayOf("واتساب العادي", "واتساب للأعمال (Business)")) { _, w ->
                    go(if (w == 0) Store.WA else Store.WA_B)
                }
                .setNegativeButton("إلغاء", null)
                .show()
            return
        }
        go(Store.waPackage(this))
    }

    private fun waCall() {
        withWa { pkg -> doWaCall(pkg) }
    }

    // البحث عن سطر «اتصال واتساب» داخل جهات الاتصال يمر على كل الجهات،
    // فيُنفَّذ بالخلفية حتى لا تتجمّد النافذة عند كثرة الأرقام.
    private fun doWaCall(pkg: String?) {
        Toast.makeText(this, "جارٍ فتح واتساب…", Toast.LENGTH_SHORT).show()
        Thread {
            val u = findWaCallUri(pkg)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (u != null && openWaCall(u, pkg)) return@runOnUiThread
                // الرقم غير مزامَن مع واتساب: نفتح المحادثة مباشرة لتضغط أيقونة الاتصال
                launchWa("", pkg)
            }
        }.start()
    }

    private fun openWaCall(u: Uri, pkg: String?): Boolean {
        val mime = waMime(pkg)
        val tries = ArrayList<Intent>()
        tries.add(Intent(Intent.ACTION_VIEW).setDataAndType(u, mime).apply { if (pkg != null) setPackage(pkg) })
        if (pkg != null) tries.add(Intent(Intent.ACTION_VIEW).setDataAndType(u, mime))
        for (i in tries) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            try {
                startActivity(i)
                finish()
                return true
            } catch (e: Exception) {
            }
        }
        return false
    }

    private fun waMime(pkg: String?): String =
        if (pkg == Store.WA_B) "vnd.android.cursor.item/vnd.com.whatsapp.w4b.voip.call"
        else "vnd.android.cursor.item/vnd.com.whatsapp.voip.call"

    private fun findWaCallUri(pkg: String?): Uri? {
        val n = Store.waNumber(this, number)
        val mime = waMime(pkg)
        val tail = n.takeLast(9)
        var uri: Uri? = null
        if (!Phone.granted(this, Manifest.permission.READ_CONTACTS)) return null
        run {
            val DC = android.provider.ContactsContract.Data.CONTENT_URI
            val ids = ArrayList<Long>()
            // 1) كل جهات الاتصال المطابقة للرقم (قد يكون الرقم محفوظاً أكثر من مرة)
            try {
                contentResolver.query(
                    Uri.withAppendedPath(android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
                    arrayOf(android.provider.ContactsContract.PhoneLookup._ID), null, null, null
                )?.use { c -> while (c.moveToNext()) ids.add(c.getLong(0)) }
                for (cid in ids) {
                    if (uri != null) break
                    contentResolver.query(
                        DC, arrayOf(android.provider.ContactsContract.Data._ID),
                        android.provider.ContactsContract.Data.MIMETYPE + "=? AND " +
                            android.provider.ContactsContract.Data.CONTACT_ID + "=?",
                        arrayOf(mime, cid.toString()), null
                    )?.use { c ->
                        if (c.moveToFirst()) uri = android.content.ContentUris.withAppendedId(DC, c.getLong(0))
                    }
                }
            } catch (e: Exception) {
            }
            // 2) مطابقة آخر 9 أرقام ضمن أسطر اتصال واتساب، ونتوقف عند أول تطابق
            if (uri == null && tail.length >= 7) {
                try {
                    contentResolver.query(
                        DC,
                        arrayOf(android.provider.ContactsContract.Data._ID, android.provider.ContactsContract.Data.DATA1),
                        android.provider.ContactsContract.Data.MIMETYPE + "=?", arrayOf(mime), null
                    )?.use { c ->
                        while (c.moveToNext()) {
                            val d = Store.ascii((c.getString(1) ?: "").substringBefore("@")).filter { it in '0'..'9' }
                            if (d.endsWith(tail)) {
                                uri = android.content.ContentUris.withAppendedId(DC, c.getLong(0))
                                break
                            }
                        }
                    }
                } catch (e: Exception) {
                }
            }
        }
        return uri
    }

    private fun openWhatsApp(text: String) {
        if (Store.waPref(this) == "ask" &&
            Store.isInstalled(this, Store.WA) && Store.isInstalled(this, Store.WA_B)
        ) {
            T.dialog(this)
                .setTitle("أي واتساب؟")
                .setItems(arrayOf("واتساب العادي", "واتساب للأعمال (Business)")) { _, w ->
                    launchWa(text, if (w == 0) Store.WA else Store.WA_B)
                }
                .setNegativeButton("إلغاء", null)
                .show()
            return
        }
        launchWa(text, Store.waPackage(this))
    }

    private fun launchWa(text: String, pkg: String?) {
        try {
            startActivity(Store.waIntent(this, number, text, pkg))
        } catch (e: Exception) {
            try {
                startActivity(Store.waIntent(this, number, text, null))
            } catch (e2: Exception) {
                Toast.makeText(this, "واتساب غير موجود", Toast.LENGTH_SHORT).show()
            }
        }
        finish()
    }

    private fun saveContact() {
        try {
            val i = Intent(Intent.ACTION_INSERT, android.provider.ContactsContract.Contacts.CONTENT_URI)
            i.putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, number)
            startActivity(i)
            finish()
        } catch (e: Exception) {
            Toast.makeText(this, "تعذر فتح جهات الاتصال", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openSms() {
        try {
            startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))))
        } catch (e: Exception) {
            Toast.makeText(this, "تعذر فتح الرسائل", Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    private fun callBack() {
        if (number.isNotBlank()) {
            // يبدأ الاتصال مباشرة، وإذا الصلاحية ناقصة يطلبها ثم يكمل
            if (Phone.place(this, number)) finish()
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:")))
        } catch (e: Exception) {
            Toast.makeText(this, "تعذر فتح الاتصال", Toast.LENGTH_SHORT).show()
        }
        finish()
    }
}
