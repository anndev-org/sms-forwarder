package dev.anndev.smsforwarder.discord

import dev.anndev.smsforwarder.callerid.CallerInfo
import dev.anndev.smsforwarder.callerid.PhoneNumbers
import dev.anndev.smsforwarder.otp.OtpDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscordTest {
    private val token = "AbCdEfGhIjKlMnOpQrStUvWxYz_0123456789-abcdefghijklmnop"

    @Test fun acceptsWebhookUrls() {
        assertEquals(
            "https://discord.com/api/webhooks/123456789012345678/$token",
            DiscordWebhook.normalize("  https://discord.com/api/webhooks/123456789012345678/$token/?wait=true "),
        )
        assertEquals("123456789012345678", DiscordWebhook.idOf("https://discordapp.com/api/v10/webhooks/123456789012345678/$token"))
    }

    @Test fun rejectsOtherUrls() {
        assertNull(DiscordWebhook.normalize("https://evil.example/api/webhooks/123456789012345678/$token"))
        assertNull(DiscordWebhook.normalize("http://discord.com/api/webhooks/123456789012345678/$token"))
        assertNull(DiscordWebhook.normalize("https://discord.com/channels/123/456"))
        assertNull(DiscordWebhook.normalize(""))
    }

    @Test fun neutralisesMarkdownAndLinks() {
        val out = MessageFormatter.renderBody("Click [bank.com](https://evil.site/x) **now**", null)
        // The fake link text is escaped and the real URL is wrapped so Discord won't preview it.
        assertEquals("Click \\[bank.com\\](<https://evil.site/x)> \\*\\*now\\*\\*", out)
    }

    @Test fun codeBecomesSpoiler() {
        val body = "Your code is 482913"
        val out = MessageFormatter.renderBody(body, OtpDetector.find(body))
        assertEquals("Your code is ||482913||", out)
    }

    @Test fun payloadNeverPings() {
        val info = CallerInfo(PhoneNumbers.classify("0502345678", "IL"))
        val json = MessageFormatter.sms(info, "@everyone hi", null, null, 5, emptyList(), 0L)
        assertEquals(0, json.getJSONObject("allowed_mentions").getJSONArray("parse").length())
        assertTrue(json.getString("content").length <= 2000)
    }

    @Test fun longBodyIsTruncated() {
        val info = CallerInfo(PhoneNumbers.classify("Google", "IL"))
        val json = MessageFormatter.sms(info, "a".repeat(5000), null, null, 5, emptyList(), 0L)
        assertTrue(json.getString("content").length <= 2000)
    }

    @Test fun codeFooterMentionsDeletion() {
        val info = CallerInfo(PhoneNumbers.classify("Google", "IL"))
        val body = "G-123456 is your Google verification code."
        val content = MessageFormatter.sms(info, body, null, OtpDetector.find(body), 5, emptyList(), 0L)
            .getString("content")
        assertTrue(content, content.contains("||123456||"))
        assertTrue(content, content.contains("deleted from Discord in 5 min"))
        assertFalse(content.contains("G-123456 "))
    }
}
