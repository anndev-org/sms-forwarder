package dev.anndev.smsforwarder.calls

import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.Connection
import android.util.Log
import dev.anndev.smsforwarder.Graph
import dev.anndev.smsforwarder.callerid.CallVerification
import dev.anndev.smsforwarder.callerid.PhoneNumbers
import dev.anndev.smsforwarder.telephony.SimInfo
import dev.anndev.smsforwarder.work.Forwarding

/**
 * Android's official hook for caller-ID apps: bound by the system for incoming calls while this
 * app holds the "Caller ID & spam" role. It must answer within a few seconds, so the decision
 * uses only local data (the spam list); the Discord report runs afterwards in a worker.
 */
class ScreeningService : CallScreeningService() {

    override fun onScreenCall(details: Call.Details) {
        if (details.callDirection != Call.Details.DIRECTION_INCOMING) {
            respondToCall(details, CallResponse.Builder().build())
            return
        }

        val settings = Graph.settings
        val number = details.handle?.schemeSpecificPart.orEmpty()
        val sender = PhoneNumbers.classify(number, SimInfo.region(this))
        val spam = Graph.labels.get(sender.key)?.spam == true
        val block = settings.blockSpamCalls && spam

        val response = if (block) {
            CallResponse.Builder()
                .setDisallowCall(true)
                .setRejectCall(true)
                .setSkipNotification(true) // still appears in the call log
                .build()
        } else {
            CallResponse.Builder().build()
        }
        respondToCall(details, response)

        if (!settings.reportCalls && !block) return
        val verification = when (details.callerNumberVerificationStatus) {
            Connection.VERIFICATION_STATUS_PASSED -> CallVerification.PASSED
            Connection.VERIFICATION_STATUS_FAILED -> CallVerification.FAILED
            else -> null // not supported by the network (e.g. in Israel) or not checked
        }
        try {
            Forwarding.enqueueCall(
                context = this,
                number = number,
                sim = SimInfo.describeCall(this, details.accountHandle),
                verification = verification,
                blocked = block,
                at = System.currentTimeMillis(),
            )
        } catch (e: Exception) {
            Log.e("ScreeningService", "could not queue call report", e)
        }
    }
}
