package com.aftercall.app

import android.telecom.Call
import android.telecom.CallScreeningService

// يفرز المكالمات الواردة قبل أن يرن الهاتف.
//
// النظام يستدعي هذه الخدمة لأن «حولني» هو تطبيق الهاتف الافتراضي.
// لا شيء يُرسل لأي مكان: القرار يُتخذ من قائمة على الجهاز.
class ScreenService : CallScreeningService() {

    override fun onScreenCall(details: Call.Details) {
        // اتجاه المكالمة متاح من أندرويد 10؛ وقبله لا تُستدعى الخدمة
        // إلا للمكالمات الواردة أصلاً.
        val outgoing = android.os.Build.VERSION.SDK_INT >= 29 &&
            details.callDirection == Call.Details.DIRECTION_OUTGOING
        if (outgoing) {
            respondToCall(details, CallResponse.Builder().build())
            return
        }
        val number = details.handle?.schemeSpecificPart ?: ""
        val block = try {
            Blocked.isBlocked(applicationContext, number)
        } catch (e: Exception) {
            false
        }
        if (!block) {
            respondToCall(details, CallResponse.Builder().build())
            return
        }
        // نرفض بصمت ولا ندع المكالمة تظهر ولا تُسجَّل كفائتة
        val r = CallResponse.Builder()
            .setDisallowCall(true)
            .setRejectCall(true)
            .setSkipCallLog(false)
            .setSkipNotification(true)
            .build()
        respondToCall(details, r)
    }
}
