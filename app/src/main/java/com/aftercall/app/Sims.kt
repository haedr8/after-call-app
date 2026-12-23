package com.aftercall.app

import android.Manifest
import android.content.Context
import android.os.Build
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager

// الشرايح الموجودة بالجهاز. كل الواجهات تسأل dual():
// قائمة فارغة = شريحة وحدة، والتطبيق يبقى بشكله العادي.
object Sims {

    class Sim(val handle: PhoneAccountHandle?, val id: String, val subId: Int, val slot: Int, val name: String) {
        val color: Int get() = colorOf(slot)
        val short: String get() = "شريحة $slot"
        val full: String get() = if (name.isBlank()) short else "$short ($name)"
    }

    // ألوان ثابتة بالوضعين، والنص فوقها أبيض دائماً
    const val C1 = 0xFF0B7285.toInt()
    const val C2 = 0xFFB85A0A.toInt()
    fun colorOf(slot: Int): Int = if (slot % 2 == 1) C1 else C2

    // يعطي كل شريحة رقمها (1 أو 2): رقم الفتحة إذا معروف، وإلا أول رقم فارغ
    fun assignSlots(raw: List<Int>): List<Int> {
        val out = IntArray(raw.size)
        val used = HashSet<Int>()
        raw.forEachIndexed { i, s -> if (s >= 1 && used.add(s)) out[i] = s }
        for (i in out.indices) if (out[i] == 0) {
            var n = 1
            while (!used.add(n)) n++
            out[i] = n
        }
        return out.toList()
    }

    // سجل المكالمات يحفظ معرّف الحساب، وبعض الأجهزة تحفظ رقم الاشتراك بداله
    fun find(l: List<Sim>, id: String?): Sim? {
        if (id.isNullOrBlank()) return null
        return l.firstOrNull { it.id == id } ?: l.firstOrNull { it.subId >= 0 && it.subId.toString() == id }
    }

    fun dual(c: Context): List<Sim> {
        val l = all(c)
        return if (l.size >= 2) l else emptyList()
    }

    private fun all(c: Context): List<Sim> {
        if (!Phone.granted(c, Manifest.permission.READ_PHONE_STATE)) return emptyList()
        return try {
            val tm = c.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            val handles = tm.callCapablePhoneAccounts.filter { isSim(tm, it) }
            if (handles.size < 2) return emptyList()
            val subs = handles.map { subOf(c, it) }
            val slots = assignSlots(subs.map { slotOf(c, it) })
            handles.indices
                .map { Sim(handles[it], handles[it].id ?: "", subs[it], slots[it], nameOf(c, tm, handles[it], subs[it])) }
                .sortedBy { it.slot }
        } catch (e: Exception) {
            emptyList()
        }
    }

    // حسابات الإنترنت (SIP) مو شرايح
    private fun isSim(tm: TelecomManager, h: PhoneAccountHandle): Boolean = try {
        tm.getPhoneAccount(h)?.hasCapabilities(PhoneAccount.CAPABILITY_SIM_SUBSCRIPTION) ?: true
    } catch (e: Exception) {
        true
    }

    private fun subOf(c: Context, h: PhoneAccountHandle): Int {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                val t = c.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
                val s = t.getSubscriptionId(h)
                if (s >= 0) return s
            }
        } catch (e: Exception) {
        }
        // قبل أندرويد 11: معرّف الحساب هو رقم الاشتراك أو رقم الشريحة التسلسلي
        return try {
            val sm = c.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
            @Suppress("DEPRECATION")
            sm.activeSubscriptionInfoList?.firstOrNull {
                it.subscriptionId.toString() == h.id || (!it.iccId.isNullOrBlank() && it.iccId == h.id)
            }?.subscriptionId ?: -1
        } catch (e: Exception) {
            -1
        }
    }

    private fun slotOf(c: Context, sub: Int): Int {
        if (sub < 0) return 0
        return try {
            val sm = c.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
            (sm.getActiveSubscriptionInfo(sub)?.simSlotIndex ?: -1) + 1
        } catch (e: Exception) {
            0
        }
    }

    private fun nameOf(c: Context, tm: TelecomManager, h: PhoneAccountHandle, sub: Int): String {
        if (sub >= 0) {
            try {
                val t = (c.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager).createForSubscriptionId(sub)
                val op = t.simOperatorName?.trim() ?: ""
                if (op.isNotEmpty()) return op
            } catch (e: Exception) {
            }
            try {
                val sm = c.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
                val d = sm.getActiveSubscriptionInfo(sub)?.displayName?.toString()?.trim() ?: ""
                if (d.isNotEmpty()) return d
            } catch (e: Exception) {
            }
        }
        return try {
            tm.getPhoneAccount(h)?.label?.toString()?.trim() ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    // نافذة «من أي شريحة؟» لما ما نعرف الشريحة
    fun ask(a: android.app.Activity, l: List<Sim>, go: (Sim) -> Unit) {
        T.dialog(a)
            .setTitle("تتصل من أي شريحة؟")
            .setItems(l.map { it.full }.toTypedArray()) { _, w -> go(l[w]) }
            .setNegativeButton("إلغاء", null)
            .show()
    }
}
