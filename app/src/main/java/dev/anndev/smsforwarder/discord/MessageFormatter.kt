package dev.anndev.smsforwarder.discord

import dev.anndev.smsforwarder.callerid.CallVerification
import dev.anndev.smsforwarder.callerid.CallerInfo
import dev.anndev.smsforwarder.otp.OtpDetector
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/**
 * Builds Discord webhook payloads. SMS text is untrusted input, so it is neutralised:
 * - no pings: allowed_mentions is empty, so "@everyone" or "<@id>" in an SMS can't notify anyone;
 * - markdown is escaped, so "[bank.com](evil.site)" can't disguise a link;
 * - links are wrapped in <...>, which stops Discord fetching and previewing them.
 */
object MessageFormatter {
    private const val CONTENT_LIMIT = 2000
    private const val BODY_LIMIT = 1600
    private const val FIELD_LIMIT = 1024

    private const val COLOR_KNOWN = 0x3BA55D
    private const val COLOR_NEUTRAL = 0x5865F2
    private const val COLOR_WARN = 0xFAA61A
    private const val COLOR_DANGER = 0xED4245

    private val urlRegex = Regex("""(?i)\bhttps?://\S+|\bwww\.\S+""")
    // ':' and '@' stay as-is: escaping them would show stray backslashes ("12\:30"), and pings
    // are already disabled through allowed_mentions.
    private val markdownChars = setOf('\\', '*', '_', '~', '`', '|', '>', '#', '[', ']', '<')

    fun sms(
        info: CallerInfo,
        body: String,
        sim: String?,
        otp: OtpDetector.Match?,
        deleteAfterMinutes: Int,
        warnings: List<String>,
        receivedAt: Long,
    ): JSONObject {
        val text = renderBody(body.take(BODY_LIMIT) + if (body.length > BODY_LIMIT) "…" else "", otp)
        val header = "📩 **${escape(info.displayName)}**"
        val footer = when {
            otp != null && deleteAfterMinutes > 0 -> "\n-# 🔐 Code message — deleted from Discord in $deleteAfterMinutes min"
            otp != null -> "\n-# 🔐 Code message"
            else -> ""
        }
        val content = "$header\n$text$footer".take(CONTENT_LIMIT)
        return payload(content, card(info, sim, warnings, receivedAt, extra = emptyList()))
    }

    fun call(
        info: CallerInfo,
        sim: String?,
        verification: CallVerification?,
        blocked: Boolean,
        warnings: List<String>,
        at: Long,
    ): JSONObject {
        val verb = if (blocked) "🚫 Blocked call from" else "📞 Incoming call from"
        val extra = listOfNotNull(
            when (verification) {
                CallVerification.PASSED -> "Network check" to "✅ Caller number verified"
                CallVerification.FAILED -> "Network check" to "❌ Verification failed"
                null -> null
            },
        )
        return payload("$verb **${escape(info.displayName)}**", card(info, sim, warnings, at, extra))
    }

    fun test(): JSONObject = payload(
        "✅ **SMS Forwarder** is connected to this channel.",
        null,
    )

    /** Escapes markdown and wraps links; the code (if any) becomes a ||spoiler||. */
    fun renderBody(body: String, otp: OtpDetector.Match?): String {
        val sb = StringBuilder()
        var i = 0
        val links = urlRegex.findAll(body).toList()
        for (link in links) {
            appendPlain(sb, body, i, link.range.first, otp)
            sb.append('<').append(link.value.replace(">", "%3E")).append('>')
            i = link.range.last + 1
        }
        appendPlain(sb, body, i, body.length, otp)
        return sb.toString()
    }

    private fun appendPlain(sb: StringBuilder, body: String, from: Int, to: Int, otp: OtpDetector.Match?) {
        if (from >= to) return
        val codeRange = otp?.range
        if (codeRange != null && codeRange.first >= from && codeRange.last < to) {
            sb.append(escape(body.substring(from, codeRange.first)))
            sb.append("||").append(otp.code).append("||")
            sb.append(escape(body.substring(codeRange.last + 1, to)))
        } else {
            sb.append(escape(body.substring(from, to)))
        }
    }

    fun escape(text: String): String = buildString(text.length + 8) {
        for (c in text) {
            if (c in markdownChars) append('\\')
            append(c)
        }
    }

    private fun card(
        info: CallerInfo,
        sim: String?,
        warnings: List<String>,
        at: Long,
        extra: List<Pair<String, String>>,
    ): JSONObject {
        val fields = JSONArray()
        fun field(name: String, value: String, inline: Boolean = false) {
            if (value.isBlank()) return
            fields.put(JSONObject().put("name", name).put("value", value.take(FIELD_LIMIT)).put("inline", inline))
        }

        val identity = listOfNotNull(
            info.contactName?.let { "👤 Contact: ${escape(it)}" },
            info.label?.let { "🏷️ Your label: ${escape(it)}" },
            *info.providerHits.mapNotNull { h ->
                listOfNotNull(h.name, h.note).joinToString(" — ").ifBlank { null }
                    ?.let { "🔎 ${escape(h.providerId)}: ${escape(it)}" }
            }.toTypedArray(),
        ).joinToString("\n")

        field("From", escape(info.details.ifBlank { info.displayName }))
        field("Caller ID", identity)
        sim?.let { field("SIM", escape(it), inline = true) }
        extra.forEach { (k, v) -> field(k, v, inline = true) }
        if (warnings.isNotEmpty()) field("⚠️ Check", warnings.joinToString("\n") { "• ${escape(it)}" })

        val color = when {
            info.spam || warnings.any { "spoof" in it || "spam" in it } -> COLOR_DANGER
            warnings.isNotEmpty() -> COLOR_WARN
            info.known -> COLOR_KNOWN
            else -> COLOR_NEUTRAL
        }
        return JSONObject()
            .put("color", color)
            .put("fields", fields)
            .put("timestamp", Instant.ofEpochMilli(at).toString())
    }

    private fun payload(content: String, embed: JSONObject?): JSONObject = JSONObject()
        .put("content", content)
        .put("allowed_mentions", JSONObject().put("parse", JSONArray()))
        .apply { if (embed != null) put("embeds", JSONArray().put(embed)) }
}
