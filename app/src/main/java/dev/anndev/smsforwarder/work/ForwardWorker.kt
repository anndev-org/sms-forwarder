package dev.anndev.smsforwarder.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.anndev.smsforwarder.Graph
import dev.anndev.smsforwarder.callerid.CallVerification
import dev.anndev.smsforwarder.callerid.EventContext
import dev.anndev.smsforwarder.callerid.RiskAssessment
import dev.anndev.smsforwarder.data.ActivityLog.Kind
import dev.anndev.smsforwarder.data.ActivityLog.Status
import dev.anndev.smsforwarder.discord.DiscordWebhook
import dev.anndev.smsforwarder.discord.MessageFormatter
import dev.anndev.smsforwarder.otp.OtpDetector
import dev.anndev.smsforwarder.telephony.SimInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Identifies the sender, builds the Discord message and posts it, with retries. */
class ForwardWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val logId = inputData.getString(KEY_LOG_ID).orEmpty()
        val kind = Kind.valueOf(inputData.getString(KEY_KIND) ?: Kind.SMS.name)
        val sender = inputData.getString(KEY_SENDER).orEmpty()
        val body = inputData.getString(KEY_BODY).orEmpty()
        val sim = inputData.getString(KEY_SIM)
        val time = inputData.getLong(KEY_TIME, System.currentTimeMillis())
        val verification = inputData.getString(KEY_VERIFICATION)?.let { CallVerification.valueOf(it) }
        val blocked = inputData.getBoolean(KEY_BLOCKED, false)

        val settings = Graph.settings
        val region = SimInfo.region(applicationContext)
        val info = Graph.identifier.identify(sender, region)
        val otp = if (kind == Kind.SMS) OtpDetector.find(body) else null
        val warnings = RiskAssessment.warnings(
            info,
            EventContext(
                isCodeMessage = otp != null,
                hasLink = kind == Kind.SMS && LINK.containsMatchIn(body),
                simRegion = region,
                callVerification = verification,
            ),
        )
        val deleteAfter = settings.codeDeleteMinutes
        val payload = when (kind) {
            Kind.SMS -> MessageFormatter.sms(info, body, sim, otp, deleteAfter, warnings, time)
            Kind.CALL -> MessageFormatter.call(info, sim, verification, blocked, warnings, time)
        }
        // Caller ID is shown in the app even when nothing can be delivered.
        Graph.log.update(logId) {
            it.copy(displayName = info.displayName, details = info.details, warnings = warnings, spam = info.spam)
        }

        val url = settings.webhookUrl
        if (DiscordWebhook.normalize(url) == null) {
            Graph.log.update(logId) { it.copy(status = Status.SKIPPED, statusNote = "No Discord webhook set up") }
            return@withContext Result.failure()
        }

        val webhook = DiscordWebhook(Graph.http, url)
        when (val r = webhook.send(payload)) {
            is DiscordWebhook.Result.Ok -> {
                Graph.log.update(logId) {
                    it.copy(
                        status = if (blocked) Status.BLOCKED else Status.SENT,
                        statusNote = null,
                        discordMessageId = r.messageId,
                    )
                }
                if (otp != null && deleteAfter > 0 && r.messageId != null) {
                    Forwarding.scheduleDelete(applicationContext, webhook.webhookId, r.messageId, deleteAfter)
                }
                Result.success()
            }
            is DiscordWebhook.Result.Retry -> {
                if (runAttemptCount >= MAX_ATTEMPTS) {
                    Graph.log.update(logId) { it.copy(status = Status.FAILED, statusNote = "Gave up: ${r.reason}") }
                    Result.failure()
                } else {
                    Graph.log.update(logId) { it.copy(status = Status.RETRYING, statusNote = r.reason) }
                    Result.retry()
                }
            }
            is DiscordWebhook.Result.Fail -> {
                Graph.log.update(logId) { it.copy(status = Status.FAILED, statusNote = r.reason) }
                Result.failure()
            }
        }
    }

    companion object {
        const val KEY_LOG_ID = "log_id"
        const val KEY_KIND = "kind"
        const val KEY_SENDER = "sender"
        const val KEY_BODY = "body"
        const val KEY_SIM = "sim"
        const val KEY_TIME = "time"
        const val KEY_VERIFICATION = "verification"
        const val KEY_BLOCKED = "blocked"

        // With 30 s exponential backoff (capped at 5 h by WorkManager) this covers ~1.5 days.
        private const val MAX_ATTEMPTS = 15
        private val LINK = Regex("""(?i)\bhttps?://|\bwww\.""")
    }
}
