package com.aftercall.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

@Suppress("DEPRECATION")
class InCallActivity : Activity() {

    private val h = Handler(Looper.getMainLooper())
    private var wake: PowerManager.WakeLock? = null
    private var ended = false
    private var stateV: TextView? = null
    private var sig = ""
    private var simAsked = false
    private val bg = 0xFF0F2A30.toInt()

    // لوحة الأرقام داخل شاشة المكالمة
    private var padOpen = false
    private val typed = StringBuilder()
    private var padV: TextView? = null
    private val queue = ArrayDeque<Char>()
    private var queueCall: Call? = null
    private var sending = false

    private val listener: () -> Unit = { render() }
    private val tick = object : Runnable {
        override fun run() {
            render()
            h.postDelayed(this, 1000)
        }
    }

    private fun dp(v: Int) = T.dp(this, v)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        T.sync(this)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )
        render()
    }

    override fun onNewIntent(intent: android.content.Intent?) {
        super.onNewIntent(intent)
        render()
    }

    override fun onResume() {
        super.onResume()
        CallManager.listen(listener)
        h.post(tick)
    }

    override fun onPause() {
        super.onPause()
        CallManager.unlisten(listener)
        h.removeCallbacks(tick)
        releaseWake()
    }

    private fun releaseWake() {
        try {
            if (wake?.isHeld == true) wake?.release()
        } catch (e: Exception) {
        }
        wake = null
    }

    private fun proximity(on: Boolean) {
        try {
            if (!on) {
                releaseWake()
                return
            }
            if (wake?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) return
            wake = pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "haulni:prox")
            wake?.acquire(60 * 60 * 1000L)
        } catch (e: Exception) {
        }
    }

    private fun stateText(c: Call): String = when (c.state) {
        Call.STATE_RINGING -> "مكالمة واردة"
        Call.STATE_DIALING, Call.STATE_CONNECTING, Call.STATE_NEW,
        Call.STATE_SELECT_PHONE_ACCOUNT, Call.STATE_PULLING_CALL -> "جاري الاتصال..."
        Call.STATE_HOLDING -> "معلّقة"
        Call.STATE_DISCONNECTING, Call.STATE_DISCONNECTED -> "انتهت المكالمة"
        Call.STATE_ACTIVE -> {
            val t = try {
                c.details.connectTimeMillis
            } catch (e: Exception) {
                0L
            }
            if (t > 0) {
                val s = ((System.currentTimeMillis() - t) / 1000).coerceAtLeast(0)
                String.format(java.util.Locale.US, "%02d:%02d", s / 60, s % 60)
            } else "متصل"
        }
        else -> ""
    }

    private fun big(text: String, size: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = text
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        t.setTextColor(color)
        t.gravity = Gravity.CENTER
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        return t
    }

    private fun circle(label: String, color: Int, on: Boolean = false, f: () -> Unit): TextView {
        val t = TextView(this)
        t.text = label
        t.setTextColor(0xFFFFFFFF.toInt())
        t.setAutoSizeTextTypeUniformWithConfiguration(9, 15, 1, TypedValue.COMPLEX_UNIT_SP)
        t.maxLines = 2
        t.gravity = Gravity.CENTER
        t.background = T.shape(this, if (on) 0xFF1CC47A.toInt() else color, 40)
        t.setOnClickListener { f() }
        return t
    }

    private fun lp(): LinearLayout.LayoutParams {
        val h = (resources.displayMetrics.heightPixels * 0.095f).toInt().coerceIn(dp(56), dp(84))
        val p = LinearLayout.LayoutParams(0, h, 1f)
        p.setMargins(dp(6), dp(6), dp(6), dp(6))
        return p
    }

    private fun render() {
        val p = CallManager.primary()
        if (p == null) {
            if (!ended) {
                ended = true
                setContentView(View(this).also { it.setBackgroundColor(bg) })
                h.postDelayed({ finish() }, 400)
            }
            return
        }
        val m = CallManager.meta[p] ?: CallMeta()
        val muted0 = try {
            CallManager.service?.callAudioState?.isMuted ?: false
        } catch (e: Exception) {
            false
        }
        val sigNow = p.state.toString() + "|" + m.name + "|" + m.number + "|" + m.simId + "|" +
            CallManager.others().joinToString(",") { it.state.toString() } + "|" + currentRoute() + "|" + muted0 +
            "|" + padOpen
        if (sigNow == sig && stateV != null) {
            stateV?.text = stateText(p)
            return
        }
        sig = sigNow
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(bg)
        root.setPadding(dp(16), dp(48), dp(16), dp(28))
        Ui.fit(root, dp(16), dp(24))
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL

        val sv0 = big(stateText(p), 16f, 0xFFB7D3D6.toInt())
        stateV = sv0
        root.addView(sv0)
        val title = when {
            m.name.isNotBlank() -> m.name
            m.number.isNotBlank() -> Store.prettyLtr(m.number)
            else -> "رقم غير معروف"
        }
        val nameV = big(title, 30f, 0xFFFFFFFF.toInt(), true)
        nameV.setPadding(0, dp(24), 0, dp(4))
        root.addView(nameV)
        if (m.name.isNotBlank() && m.number.isNotBlank() && !padOpen) {
            val n = big(Store.prettyLtr(m.number), 16f, 0xFFB7D3D6.toInt())
            n.textDirection = View.TEXT_DIRECTION_LTR
            root.addView(n)
        }

        if (m.simText.isNotBlank() && !padOpen) {
            val ringNow = p.state == Call.STATE_RINGING
            val tag = big((if (ringNow) "على " else "") + m.simText, if (ringNow) 18f else 15f, 0xFFFFFFFF.toInt(), true)
            tag.background = T.shape(this, Sims.colorOf(m.simSlot), 24)
            tag.setPadding(dp(20), dp(8), dp(20), dp(8))
            val tp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            tp.gravity = Gravity.CENTER_HORIZONTAL
            tp.topMargin = dp(16)
            root.addView(tag, tp)
        }

        for (o in CallManager.others()) {
            val om = CallManager.meta[o] ?: CallMeta()
            val row = big(
                "مكالمة أخرى: " + (om.name.ifBlank { om.number.ifBlank { "غير معروف" } }) + "  ⇄ تبديل",
                14f, 0xFFFFD27A.toInt()
            )
            row.setPadding(0, dp(18), 0, 0)
            row.setOnClickListener { swap(p, o) }
            root.addView(row)
        }

        val spacer = View(this)
        root.addView(spacer, LinearLayout.LayoutParams(0, 0, 1f))

        val ringing = p.state == Call.STATE_RINGING
        val active = !ringing && p.state != Call.STATE_DISCONNECTED && p.state != Call.STATE_DISCONNECTING
        val ctl = 0xFF1F4A52.toInt()

        if (active) {
            val route = currentRoute()
            val muted = try {
                CallManager.service?.callAudioState?.isMuted ?: false
            } catch (e: Exception) {
                false
            }
            val speaker = route == CallAudioState.ROUTE_SPEAKER
            proximity(p.state == Call.STATE_ACTIVE && route == CallAudioState.ROUTE_EARPIECE)
            if (padOpen) root.addView(pad(p), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            val r1 = LinearLayout(this)
            r1.orientation = LinearLayout.HORIZONTAL
            r1.addView(circle(if (muted) "🔇\nمكتوم" else "🎤\nكتم", ctl, muted) {
                CallManager.service?.setMuted(!muted)
                h.postDelayed({ render() }, 200)
            }, lp())
            val mask = try {
                CallManager.service?.callAudioState?.supportedRouteMask ?: 0
            } catch (e: Exception) {
                0
            }
            val bt = route == CallAudioState.ROUTE_BLUETOOTH
            val wired = route == CallAudioState.ROUTE_WIRED_HEADSET
            val audioLabel = when {
                bt -> "🎧\nبلوتوث"
                wired -> "🎧\nسماعة سلكية"
                speaker -> "🔊\nسبيكر"
                else -> "📱\nالأذن"
            }
            r1.addView(circle(audioLabel, ctl, speaker || bt || wired) {
                if (android.os.Build.VERSION.SDK_INT >= 34 && CallManager.endpoints.isNotEmpty()) endpointPicker()
                else audioPicker(mask, route)
            }, lp())
            r1.addView(circle("⌨️\nأرقام", ctl) { openPad() }, lp())
            val canHold = p.state == Call.STATE_ACTIVE || p.state == Call.STATE_HOLDING
            r1.addView(
                circle(if (!canHold) "⏸\nانتظار" else if (p.state == Call.STATE_HOLDING) "▶️\nاستئناف" else "⏸\nانتظار", ctl) {
                    if (p.state == Call.STATE_HOLDING) p.unhold() else if (canHold) p.hold()
                }, lp()
            )
            if (!padOpen) root.addView(r1)
        } else {
            proximity(false)
        }

        val r2 = LinearLayout(this)
        r2.orientation = LinearLayout.HORIZONTAL
        r2.gravity = Gravity.CENTER
        if (ringing) {
            r2.addView(circle("رد", 0xFF1CC47A.toInt()) { p.answer(0) }, lp())
            r2.addView(circle("رفض", 0xFFD32F2F.toInt()) { p.reject(false, null) }, lp())
        } else {
            r2.addView(circle("إنهاء", 0xFFD32F2F.toInt()) { p.disconnect() }, lp())
        }
        val q = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        q.topMargin = dp(12)
        root.addView(r2, q)
        if (active && padOpen) {
            val hide = big("إخفاء اللوحة", 15f, 0xFFB7D3D6.toInt(), true)
            hide.setPadding(0, dp(12), 0, dp(4))
            hide.setOnClickListener { closePad() }
            root.addView(hide)
        }
        if (!active) padOpen = false
        if (active && padOpen) {
            // الشاشات القصيرة: إذا اللوحة ما وسعت، تنزل بالسحب بدل ما يختفي زر الإنهاء
            val sc = android.widget.ScrollView(this)
            sc.isFillViewport = true
            sc.setBackgroundColor(bg)
            sc.addView(root, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            setContentView(sc)
        } else {
            setContentView(root)
        }
        if (p.state == Call.STATE_SELECT_PHONE_ACCOUNT) chooseSim(p) else simAsked = false
    }

    private fun chooseSim(p: Call) {
        if (simAsked) return
        simAsked = true
        try {
            val tm = getSystemService(Context.TELECOM_SERVICE) as android.telecom.TelecomManager
            // تتطلب READ_PHONE_STATE، وهي ممنوحة لتطبيق الهاتف الافتراضي؛
            // ومع ذلك نعالج رفضها صراحةً
            val accts = try {
                tm.callCapablePhoneAccounts
            } catch (se: SecurityException) {
                emptyList()
            }
            if (accts.isEmpty()) {
                p.disconnect()
                return
            }
            val sims = Sims.dual(this)
            val names = accts.map { h ->
                sims.firstOrNull { it.handle == h }?.full ?: tm.getPhoneAccount(h)?.label?.toString() ?: "SIM"
            }.toTypedArray()
            T.dialog(this)
                .setTitle("اتصال عبر أي شريحة؟")
                .setItems(names) { _, w -> p.phoneAccountSelected(accts[w], false) }
                .setNegativeButton("إلغاء") { _, _ -> p.disconnect() }
                .setOnCancelListener { p.disconnect() }
                .show()
        } catch (e: Exception) {
            try {
                p.disconnect()
            } catch (e2: Exception) {
            }
        }
    }

    private fun currentRoute(): Int {
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            val e = CallManager.currentEndpoint
            if (e is android.telecom.CallEndpoint) {
                return when (e.endpointType) {
                    android.telecom.CallEndpoint.TYPE_BLUETOOTH -> CallAudioState.ROUTE_BLUETOOTH
                    android.telecom.CallEndpoint.TYPE_WIRED_HEADSET -> CallAudioState.ROUTE_WIRED_HEADSET
                    android.telecom.CallEndpoint.TYPE_SPEAKER -> CallAudioState.ROUTE_SPEAKER
                    else -> CallAudioState.ROUTE_EARPIECE
                }
            }
        }
        return try {
            CallManager.service?.callAudioState?.route ?: 0
        } catch (e: Exception) {
            0
        }
    }

    @android.annotation.TargetApi(34)
    private fun endpointPicker() {
        val list = CallManager.endpoints.filterIsInstance<android.telecom.CallEndpoint>()
            .filter { it.endpointType != android.telecom.CallEndpoint.TYPE_STREAMING }
        val names = list.map {
            when (it.endpointType) {
                android.telecom.CallEndpoint.TYPE_BLUETOOTH -> "🎧 " + it.endpointName
                android.telecom.CallEndpoint.TYPE_WIRED_HEADSET -> "🎧 سماعة سلكية"
                android.telecom.CallEndpoint.TYPE_SPEAKER -> "🔊 السبيكر"
                else -> "📱 سماعة الأذن"
            }
        }.toTypedArray()
        val cur = CallManager.currentEndpoint
        val i = list.indexOfFirst { it == cur }
        T.dialog(this)
            .setTitle("مخرج الصوت")
            .setSingleChoiceItems(names, i) { d, w ->
                try {
                    CallManager.service?.requestCallEndpointChange(
                        list[w], mainExecutor,
                        object : android.os.OutcomeReceiver<Void, android.telecom.CallEndpointException> {
                            override fun onResult(result: Void?) {}
                            override fun onError(error: android.telecom.CallEndpointException) {}
                        }
                    )
                } catch (e: Exception) {
                }
                d.dismiss()
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun setRoute(r: Int) {
        try {
            CallManager.service?.setAudioRoute(r)
        } catch (e: Exception) {
        }
        h.postDelayed({ render() }, 250)
    }

    private fun audioPicker(mask: Int, current: Int) {
        val names = ArrayList<String>()
        val routes = ArrayList<Int>()
        if (mask and CallAudioState.ROUTE_BLUETOOTH != 0) {
            names.add("🎧 سماعة بلوتوث"); routes.add(CallAudioState.ROUTE_BLUETOOTH)
        }
        if (mask and CallAudioState.ROUTE_WIRED_HEADSET != 0) {
            names.add("🎧 سماعة سلكية"); routes.add(CallAudioState.ROUTE_WIRED_HEADSET)
        }
        if (mask and CallAudioState.ROUTE_EARPIECE != 0) {
            names.add("📱 سماعة الأذن"); routes.add(CallAudioState.ROUTE_EARPIECE)
        }
        if (mask and CallAudioState.ROUTE_SPEAKER != 0) {
            names.add("🔊 السبيكر"); routes.add(CallAudioState.ROUTE_SPEAKER)
        }
        if (routes.size <= 2 && routes.contains(CallAudioState.ROUTE_SPEAKER) &&
            routes.contains(CallAudioState.ROUTE_EARPIECE)
        ) {
            setRoute(
                if (current == CallAudioState.ROUTE_SPEAKER) CallAudioState.ROUTE_EARPIECE
                else CallAudioState.ROUTE_SPEAKER
            )
            return
        }
        val i = routes.indexOf(current)
        T.dialog(this)
            .setTitle("مخرج الصوت")
            .setSingleChoiceItems(names.toTypedArray(), i) { d, w ->
                setRoute(routes[w])
                d.dismiss()
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun swap(p: Call, o: Call) {
        try {
            if (p.state == Call.STATE_ACTIVE) p.hold()
            if (o.state == Call.STATE_HOLDING) o.unhold()
        } catch (e: Exception) {
        }
    }

    private fun openPad() {
        padOpen = true
        sig = ""
        render()
    }

    private fun closePad() {
        padOpen = false
        sig = ""
        render()
    }

    // ارتفاع زر الرقم حسب طول الشاشة، حتى تبين اللوحة كاملة بدون تنزيل
    private fun keyH(): Int {
        val hDp = resources.displayMetrics.heightPixels / resources.displayMetrics.density
        return dp(((hDp - 560f) / 4.4f).toInt().coerceIn(42, 72))
    }

    private fun pad(c: Call): LinearLayout {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        val keyBg = 0xFF1F4A52.toInt()

        // 1) شريط الأرقام المكتوبة + زر مسح
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.layoutDirection = View.LAYOUT_DIRECTION_LTR
        bar.background = T.shape(this, 0x55000000, 18)
        bar.setPadding(dp(16), dp(6), dp(8), dp(6))
        val shown = TextView(this)
        shown.setTextColor(0xFFF2B53F.toInt())
        shown.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
        shown.typeface = Typeface.DEFAULT_BOLD
        shown.textDirection = View.TEXT_DIRECTION_LTR
        shown.isSingleLine = true
        shown.ellipsize = android.text.TextUtils.TruncateAt.START
        shown.letterSpacing = 0.12f
        shown.text = typed.toString()
        shown.hint = "الأرقام اللي تكتبها تبين هنا"
        shown.setHintTextColor(0x88B7D3D6.toInt())
        shown.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (typed.isEmpty()) 14f else 26f)
        padV = shown
        bar.addView(shown, LinearLayout.LayoutParams(0, dp(48), 1f).also { it.gravity = Gravity.CENTER_VERTICAL })
        shown.gravity = Gravity.CENTER_VERTICAL
        val del = TextView(this)
        del.text = "⌫"
        del.setTextColor(0xFFE4F2F2.toInt())
        del.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
        del.gravity = Gravity.CENTER
        del.contentDescription = "مسح"
        del.setOnClickListener {
            if (typed.isNotEmpty()) typed.setLength(typed.length - 1)
            showTyped()
        }
        del.setOnLongClickListener {
            typed.setLength(0)
            showTyped()
            true
        }
        bar.addView(del, LinearLayout.LayoutParams(dp(52), dp(48)))
        box.addView(bar)

        // 2) لصق وإرسال + إضافة تسلسل
        val acts = LinearLayout(this)
        acts.orientation = LinearLayout.HORIZONTAL
        val paste = chip("📋 لصق وإرسال", 0xFFF2B53F.toInt(), 0xFF12303A.toInt()) { pasteSend(c) }
        val add = chip("＋ حفظ تسلسل", keyBg, 0xFFFFFFFF.toInt()) { addSeq() }
        val ap = LinearLayout.LayoutParams(0, dp(44), 1f)
        ap.setMargins(dp(4), dp(10), dp(4), 0)
        acts.addView(paste, ap)
        acts.addView(add, LinearLayout.LayoutParams(ap))
        box.addView(acts)

        // 3) التسلسلات المحفوظة: ضغطة ترسل، ضغطة طويلة تحذف
        val saved = DtmfSeq.load(this)
        if (saved.isNotEmpty()) {
            val sc = HorizontalScrollView(this)
            sc.isHorizontalScrollBarEnabled = false
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            for (sv in saved) {
                val t = chip(sv.name + ": " + DtmfSeq.pretty(sv.seq), 0x00000000, 0xFFFFFFFF.toInt()) {
                    send(c, sv.seq)
                }
                t.background = T.shape(this, 0x00000000, 22, 0x88E4F2F2.toInt())
                t.setPadding(dp(14), 0, dp(14), 0)
                t.setOnLongClickListener {
                    T.dialog(this)
                        .setMessage("تحذف «" + sv.name + "»؟")
                        .setPositiveButton("حذف") { _, _ ->
                            DtmfSeq.save(this, DtmfSeq.load(this).filter { it != sv })
                            sig = ""
                            render()
                        }
                        .setNegativeButton("لا", null)
                        .show()
                    true
                }
                val rp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38))
                rp.setMargins(dp(4), 0, dp(4), 0)
                row.addView(t, rp)
            }
            sc.addView(row)
            val sp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            sp.topMargin = dp(8)
            box.addView(sc, sp)
        }

        // 4) شبكة الأرقام بنفس ترتيب الهاتف الأصلي، من اليسار لليمين دائماً
        val keys = listOf(
            "1" to " ", "2" to "ABC", "3" to "DEF",
            "4" to "GHI", "5" to "JKL", "6" to "MNO",
            "7" to "PQRS", "8" to "TUV", "9" to "WXYZ",
            "*" to " ", "0" to "+", "#" to " "
        )
        val kh = keyH()
        for (r in 0 until 4) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.layoutDirection = View.LAYOUT_DIRECTION_LTR
            for (col in 0 until 3) {
                val (d, l) = keys[r * 3 + col]
                val k = TextView(this)
                val txt = android.text.SpannableString(d + "\n" + l)
                txt.setSpan(android.text.style.RelativeSizeSpan(0.36f), d.length + 1, txt.length, 0)
                txt.setSpan(android.text.style.ForegroundColorSpan(0x99E4F2F2.toInt()), d.length + 1, txt.length, 0)
                k.text = txt
                k.setTextColor(0xFFFFFFFF.toInt())
                k.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (kh < dp(52)) 22f else 28f)
                k.gravity = Gravity.CENTER
                k.setLineSpacing(0f, 0.9f)
                k.background = T.ripple(this, keyBg, 24)
                k.contentDescription = d
                k.setOnClickListener { v ->
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    typed.append(d)
                    showTyped()
                    send(c, d)
                }
                val kp = LinearLayout.LayoutParams(0, kh, 1f)
                kp.setMargins(dp(5), dp(5), dp(5), dp(5))
                row.addView(k, kp)
            }
            val rp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            if (r == 0) rp.topMargin = dp(8)
            box.addView(row, rp)
        }
        return box
    }

    private fun chip(label: String, fill: Int, ink: Int, f: () -> Unit): TextView {
        val t = TextView(this)
        t.text = label
        t.setTextColor(ink)
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        t.typeface = Typeface.DEFAULT_BOLD
        t.gravity = Gravity.CENTER
        t.isSingleLine = true
        t.background = T.ripple(this, fill, 22)
        t.setOnClickListener { f() }
        return t
    }

    private fun showTyped() {
        val v = padV ?: return
        v.text = typed.toString()
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (typed.isEmpty()) 14f else 26f)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // الأرقام تنرسل وحدة وحدة بالطابور، حتى ما تتداخل نغمتين
    private fun send(c: Call, seq: String) {
        if (c.state != Call.STATE_ACTIVE) {
            toast("الأرقام تنرسل بس والمكالمة مفتوحة")
            return
        }
        if (queueCall != null && queueCall != c) queue.clear()
        queueCall = c
        for (ch in seq) queue.addLast(ch)
        if (!sending) {
            sending = true
            h.post(nextTone)
        }
    }

    private val nextTone: Runnable = object : Runnable {
        override fun run() {
            val c = queueCall
            val ch = queue.removeFirstOrNull()
            if (c == null || ch == null || c.state != Call.STATE_ACTIVE) {
                queue.clear()
                sending = false
                return
            }
            if (ch == DtmfSeq.PAUSE) {
                h.postDelayed(this, DtmfSeq.PAUSE_MS)
                return
            }
            try {
                c.playDtmfTone(ch)
            } catch (e: Exception) {
            }
            h.postDelayed({
                try { c.stopDtmfTone() } catch (e: Exception) {}
                h.postDelayed(this, 120)
            }, 180)
        }
    }

    private fun pasteSend(c: Call) {
        val text = try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString() ?: ""
        } catch (e: Exception) {
            ""
        }
        val digits = DtmfSeq.clean(text, false)
        if (digits.isEmpty()) {
            toast("ماكو أرقام بالحافظة. انسخ الرقم أول")
            return
        }
        typed.append(digits)
        showTyped()
        send(c, digits)
    }

    private fun addSeq() {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        val pd = dp(20)
        box.setPadding(pd, dp(8), pd, 0)
        val name = T.edit(this)
        name.hint = "الاسم، مثلاً: طلبات"
        name.isSingleLine = true
        val seq = T.edit(this)
        seq.hint = "الأرقام، مثلاً: 1,3"
        seq.isSingleLine = true
        seq.inputType = android.text.InputType.TYPE_CLASS_PHONE
        seq.textDirection = View.TEXT_DIRECTION_LTR
        val note = TextView(this)
        note.text = "الفاصلة , تعني انتظار ثانيتين قبل الرقم الجاي"
        note.setTextColor(T.MUTED)
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        note.setPadding(0, dp(6), 0, 0)
        box.addView(name)
        box.addView(seq, T.gap(this, 10))
        box.addView(note)
        if (typed.isNotEmpty()) seq.setText(DtmfSeq.clean(typed.toString(), true))
        T.dialog(this)
            .setTitle("حفظ تسلسل")
            .setView(box)
            .setPositiveButton("حفظ") { _, _ ->
                val n = name.text.toString().trim()
                val s = DtmfSeq.clean(seq.text.toString(), true)
                if (n.isEmpty() || s.isEmpty()) {
                    toast("اكتب اسم وأرقام")
                } else {
                    val l = DtmfSeq.load(this).filter { it.name != n } + DtmfSeq.Saved(n, s)
                    DtmfSeq.save(this, l)
                    sig = ""
                    render()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    override fun onDestroy() {
        queue.clear()
        h.removeCallbacks(nextTone)
        try { queueCall?.stopDtmfTone() } catch (e: Exception) {}
        releaseWake()
        super.onDestroy()
    }
}
