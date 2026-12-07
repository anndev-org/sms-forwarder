package dev.anndev.smsforwarder.discord

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException

/** Minimal Discord webhook client: post (returning the message id) and delete. */
class DiscordWebhook(private val client: OkHttpClient, url: String) {

    sealed interface Result {
        data class Ok(val messageId: String?) : Result
        /** Temporary problem (network, rate limit, Discord outage): try again later. */
        data class Retry(val reason: String) : Result
        /** Permanent problem (bad/deleted webhook, rejected payload): retrying won't help. */
        data class Fail(val reason: String) : Result
    }

    private val base: String = requireNotNull(normalize(url)) { "Not a Discord webhook URL" }
    val webhookId: String = URL_REGEX.matchEntire(base)!!.groupValues[1]

    fun send(payload: JSONObject): Result {
        val request = Request.Builder()
            .url("$base?wait=true") // wait=true makes Discord return the created message (its id)
            .post(payload.toString().toRequestBody(JSON))
            .build()
        return execute(request) { body -> runCatching { JSONObject(body).optString("id") }.getOrNull()?.ifBlank { null } }
    }

    fun delete(messageId: String): Result {
        val request = Request.Builder().url("$base/messages/$messageId").delete().build()
        return when (val r = execute(request) { null }) {
            // Already gone (deleted by hand, or a retry after a lost response): that's success.
            is Result.Fail -> if (r.reason.startsWith("404")) Result.Ok(null) else r
            else -> r
        }
    }

    private fun execute(request: Request, parseId: (String) -> String?): Result = try {
        client.newCall(request).execute().use { response ->
            val body = response.body.string()
            when {
                response.isSuccessful -> Result.Ok(parseId(body))
                response.code == 429 -> Result.Retry("Rate limited by Discord")
                response.code >= 500 -> Result.Retry("Discord error ${response.code}")
                response.code == 404 -> Result.Fail("404: webhook or message not found — was the webhook deleted?")
                response.code == 401 || response.code == 403 -> Result.Fail("${response.code}: webhook token rejected")
                else -> Result.Fail("${response.code}: ${body.take(200)}")
            }
        }
    } catch (e: IOException) {
        Result.Retry("Network: ${e.message ?: e.javaClass.simpleName}")
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()

        // https://discord.com/api/webhooks/<id>/<token> (also discordapp.com, ptb/canary, /api/v10/)
        val URL_REGEX = Regex(
            """^https://(?:(?:ptb|canary)\.)?discord(?:app)?\.com/api(?:/v\d+)?/webhooks/(\d{5,25})/([A-Za-z0-9_\-]{20,})$"""
        )

        /** Trims whitespace, a trailing slash and any query string; null if it isn't a webhook URL. */
        fun normalize(url: String): String? {
            val cleaned = url.trim().substringBefore('?').substringBefore('#').trimEnd('/')
            return cleaned.takeIf { URL_REGEX.matches(it) }
        }

        fun idOf(url: String): String? = normalize(url)?.let { URL_REGEX.matchEntire(it)?.groupValues?.get(1) }
    }
}
