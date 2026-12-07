package dev.anndev.smsforwarder.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import dev.anndev.smsforwarder.Graph
import dev.anndev.smsforwarder.callerid.CallVerification
import dev.anndev.smsforwarder.callerid.PhoneNumbers
import dev.anndev.smsforwarder.data.ActivityLog
import dev.anndev.smsforwarder.otp.OtpDetector
import dev.anndev.smsforwarder.telephony.SimInfo
import java.util.concurrent.TimeUnit

/** Entry points used by the SMS receiver and the call screener. Fast: no network, no lookups. */
object Forwarding {
    private const val MAX_BODY = 4000 // WorkManager input data is capped at 10 KB

    fun enqueueSms(context: Context, sender: String, body: String, subId: Int, receivedAt: Long) {
        val sim = SimInfo.describe(context, subId)
        val otp = OtpDetector.find(body)
        val id = Graph.log.add(
            ActivityLog.Entry(
                id = ActivityLog.newId(),
                time = receivedAt,
                kind = ActivityLog.Kind.SMS,
                sender = sender,
                displayName = quickName(context, sender),
                details = "",
                preview = otp?.let { OtpDetector.mask(body, it) } ?: body,
                sim = sim,
                status = ActivityLog.Status.QUEUED,
                isCode = otp != null,
                spam = isSpam(context, sender),
            ),
        )
        enqueue(
            context,
            workDataOf(
                ForwardWorker.KEY_LOG_ID to id,
                ForwardWorker.KEY_KIND to ActivityLog.Kind.SMS.name,
                ForwardWorker.KEY_SENDER to sender,
                ForwardWorker.KEY_BODY to body.take(MAX_BODY),
                ForwardWorker.KEY_SIM to sim,
                ForwardWorker.KEY_TIME to receivedAt,
            ),
        )
    }

    fun enqueueCall(
        context: Context,
        number: String,
        sim: String?,
        verification: CallVerification?,
        blocked: Boolean,
        at: Long,
    ) {
        val id = Graph.log.add(
            ActivityLog.Entry(
                id = ActivityLog.newId(),
                time = at,
                kind = ActivityLog.Kind.CALL,
                sender = number,
                displayName = quickName(context, number),
                details = "",
                preview = if (blocked) "Blocked (on your spam list)" else "Incoming call",
                sim = sim,
                status = ActivityLog.Status.QUEUED,
                blocked = blocked,
                spam = isSpam(context, number),
            ),
        )
        enqueue(
            context,
            workDataOf(
                ForwardWorker.KEY_LOG_ID to id,
                ForwardWorker.KEY_KIND to ActivityLog.Kind.CALL.name,
                ForwardWorker.KEY_SENDER to number,
                ForwardWorker.KEY_SIM to sim,
                ForwardWorker.KEY_TIME to at,
                ForwardWorker.KEY_VERIFICATION to verification?.name,
                ForwardWorker.KEY_BLOCKED to blocked,
            ),
        )
    }

    fun scheduleDelete(context: Context, webhookId: String, messageId: String, afterMinutes: Int) {
        val request = OneTimeWorkRequestBuilder<DeleteWorker>()
            .setInitialDelay(afterMinutes.toLong(), TimeUnit.MINUTES)
            .setConstraints(networkConstraint)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .setInputData(workDataOf(DeleteWorker.KEY_WEBHOOK_ID to webhookId, DeleteWorker.KEY_MESSAGE_ID to messageId))
            .addTag(TAG_DELETE)
            .build()
        WorkManager.getInstance(context).enqueue(request)
    }

    private fun enqueue(context: Context, data: androidx.work.Data) {
        val request = OneTimeWorkRequestBuilder<ForwardWorker>()
            // Expedited = runs right away even under Doze; falls back to normal work if out of quota.
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(networkConstraint)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setInputData(data)
            .addTag(TAG_FORWARD)
            .build()
        WorkManager.getInstance(context).enqueue(request)
    }

    /** Name for the log before the full lookup runs: the user's label, else the sender as-is. */
    private fun quickName(context: Context, sender: String): String {
        val s = PhoneNumbers.classify(sender, SimInfo.region(context))
        return Graph.labels.get(s.key)?.label?.ifBlank { null } ?: sender.ifBlank { "Private number" }
    }

    private fun isSpam(context: Context, sender: String): Boolean =
        Graph.labels.get(PhoneNumbers.classify(sender, SimInfo.region(context)).key)?.spam == true

    private val networkConstraint =
        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    const val TAG_FORWARD = "forward"
    const val TAG_DELETE = "delete"
}
