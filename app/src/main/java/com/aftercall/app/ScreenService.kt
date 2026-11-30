package com.aftercall.app

import android.telecom.Call
import android.telecom.CallScreeningService

// يفرز المكالمات الواردة قبل أن يرن الهاتف.
//
// النظام يستدعي هذه الخدمة لأن «حولني» هو تطبيق الهاتف الافتراضي.
// لا شيء يُرسل لأي مكان: القرار يُتخذ من قائمة على الجهاز.
class ScreenService : CallScreeningService() {

    override fun onScreenCall(details: Call.Details) {
        val incoming = details.callDirection == Call.Details.DIRECTION_INCOMING
        if (!incoming) {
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
