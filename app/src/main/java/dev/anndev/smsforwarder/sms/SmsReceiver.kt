package dev.anndev.smsforwarder.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SubscriptionManager
import dev.anndev.smsforwarder.Graph
import dev.anndev.smsforwarder.work.Forwarding

/**
 * Receives every incoming SMS (from both SIMs). The manifest restricts it to the system
 * (BROADCAST_SMS), so other apps can't inject fake messages.
 */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (!Graph.settings.forwardSms) return

        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)?.filterNotNull().orEmpty()
        if (parts.isEmpty()) return
        val subId = intent.getIntExtra(
            SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX,
            SubscriptionManager.INVALID_SUBSCRIPTION_ID,
        )

        // One broadcast carries all parts of a long (multipart) SMS; join them per sender.
        parts.groupBy { it.originatingAddress ?: it.displayOriginatingAddress.orEmpty() }
            .forEach { (sender, msgs) ->
                Forwarding.enqueueSms(
                    context = context,
                    sender = sender,
                    body = msgs.joinToString("") { it.messageBody.orEmpty() },
                    subId = subId,
                    receivedAt = msgs.first().timestampMillis.takeIf { it > 0 } ?: System.currentTimeMillis(),
                )
            }
    }
}
