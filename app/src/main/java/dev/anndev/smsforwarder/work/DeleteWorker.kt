package dev.anndev.smsforwarder.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.anndev.smsforwarder.Graph
import dev.anndev.smsforwarder.data.ActivityLog.Status
import dev.anndev.smsforwarder.discord.DiscordWebhook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Deletes a code message from Discord once its time is up. */
class DeleteWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val webhookId = inputData.getString(KEY_WEBHOOK_ID) ?: return@withContext Result.failure()
        val messageId = inputData.getString(KEY_MESSAGE_ID) ?: return@withContext Result.failure()
        val url = Graph.settings.webhookUrl

        // A webhook can only delete its own messages. If the user switched webhooks since,
        // this one is out of reach — say so instead of retrying forever.
        if (DiscordWebhook.idOf(url) != webhookId) {
            mark(messageId, Status.SENT, "Not auto-deleted: webhook changed — delete it in Discord")
            return@withContext Result.failure()
        }

        when (val r = DiscordWebhook(Graph.http, url).delete(messageId)) {
            is DiscordWebhook.Result.Ok -> {
                mark(messageId, Status.DELETED, "Deleted from Discord")
                Result.success()
            }
            is DiscordWebhook.Result.Retry ->
                if (runAttemptCount >= MAX_ATTEMPTS) {
                    mark(messageId, Status.SENT, "Auto-delete failed: ${r.reason} — delete it in Discord")
                    Result.failure()
                } else {
                    Result.retry()
                }
            is DiscordWebhook.Result.Fail -> {
                mark(messageId, Status.SENT, "Auto-delete failed: ${r.reason} — delete it in Discord")
                Result.failure()
            }
        }
    }

    private fun mark(messageId: String, status: Status, note: String) {
        Graph.log.findByDiscordId(messageId)?.let { e ->
            Graph.log.update(e.id) { it.copy(status = status, statusNote = note) }
        }
    }

    companion object {
        const val KEY_WEBHOOK_ID = "webhook_id"
        const val KEY_MESSAGE_ID = "message_id"
        private const val MAX_ATTEMPTS = 20
    }
}
