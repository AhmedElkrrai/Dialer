package com.elkrrai.dialer.call

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import com.elkrrai.dialer.data.Blocking

/** Asked by Telecom about an incoming call before the phone rings. Rejects blocked callers. */
class DialerScreeningService : CallScreeningService() {
    override fun onScreenCall(details: Call.Details) {
        // Older versions only ask about incoming calls.
        val incoming = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            details.callDirection == Call.Details.DIRECTION_INCOMING
        val number = details.handle?.schemeSpecificPart.orEmpty()
        val time = details.creationTimeMillis.takeIf { it > 0 } ?: System.currentTimeMillis()

        val response = CallResponse.Builder()
        if (incoming && Blocking.rejects(this, number, time)) {
            // It still goes into the call log, where Recents shows it as blocked.
            response.setDisallowCall(true).setRejectCall(true).setSkipNotification(true)
        }
        respondToCall(details, response.build())
    }
}
