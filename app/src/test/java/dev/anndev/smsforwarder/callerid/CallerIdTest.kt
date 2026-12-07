package dev.anndev.smsforwarder.callerid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallerIdTest {
    private val il = "IL"

    @Test fun israeliMobileInNationalFormat() {
        val s = PhoneNumbers.classify("050-234-5678", il) as Sender.Number
        assertEquals("+972502345678", s.e164)
        assertEquals(LineType.MOBILE, s.lineType)
        assertEquals("IL", s.regionCode)
        assertTrue(s.valid)
    }

    @Test fun sameKeyForAllFormats() {
        val keys = listOf("0502345678", "+972 50-234-5678", "+972502345678", "050 234 5678")
            .map { PhoneNumbers.keyFor(it, il) }.toSet()
        assertEquals(setOf("+972502345678"), keys)
    }

    @Test fun telAvivLandlineHasLocation() {
        val s = PhoneNumbers.classify("03-6123456", il) as Sender.Number
        assertEquals(LineType.LANDLINE, s.lineType)
        assertTrue("location was ${s.location}", s.location?.contains("Tel Aviv") == true)
    }

    @Test fun alphanumericSender() {
        val s = PhoneNumbers.classify("Google", il)
        assertTrue(s is Sender.Name)
        assertEquals("name:google", s.key)
    }

    @Test fun labelKeysDisplayFormatted() {
        assertEquals("+972 50-234-5678", PhoneNumbers.displayForKey("+972502345678", "0502345678"))
        assertEquals("Google", PhoneNumbers.displayForKey("name:google", "Google"))
        assertEquals("8200", PhoneNumbers.displayForKey("short:8200", "8200"))
    }

    @Test fun shortCode() = assertTrue(PhoneNumbers.classify("8200", il) is Sender.ShortCode)

    @Test fun hidden() = assertEquals(Sender.Hidden, PhoneNumbers.classify("", il))

    @Test fun foreignNumber() {
        val s = PhoneNumbers.classify("+1 650-253-0000", il) as Sender.Number
        assertEquals("US", s.regionCode)
    }

    private fun ctx(code: Boolean = false, link: Boolean = false) =
        EventContext(isCodeMessage = code, hasLink = link, simRegion = il)

    @Test fun codeFromPersonalNumberIsFlagged() {
        val info = CallerInfo(PhoneNumbers.classify("0502345678", il))
        val w = RiskAssessment.warnings(info, ctx(code = true))
        assertTrue(w.toString(), w.any { "personal number" in it })
    }

    @Test fun codeFromSenderNameIsNotFlagged() {
        val info = CallerInfo(PhoneNumbers.classify("Google", il))
        assertTrue(RiskAssessment.warnings(info, ctx(code = true)).isEmpty())
    }

    @Test fun knownContactIsNotFlagged() {
        val info = CallerInfo(PhoneNumbers.classify("0502345678", il), contactName = "Mom")
        assertTrue(RiskAssessment.warnings(info, ctx(code = true, link = true)).isEmpty())
        assertEquals("Mom", info.displayName)
    }

    @Test fun linkFromSenderNameWarnsAboutFaking() {
        val info = CallerInfo(PhoneNumbers.classify("Leumi", il))
        val w = RiskAssessment.warnings(info, ctx(link = true))
        assertTrue(w.toString(), w.any { "can be faked" in it })
    }

    @Test fun foreignNumberIsFlagged() {
        val info = CallerInfo(PhoneNumbers.classify("+1 650-253-0000", il))
        assertTrue(RiskAssessment.warnings(info, ctx()).any { "Foreign number" in it })
    }

    @Test fun spamLabelIsFlaggedAndNotKnown() {
        val info = CallerInfo(PhoneNumbers.classify("0502345678", il), label = "Scam", spam = true)
        assertFalse(info.known)
        assertTrue(RiskAssessment.warnings(info, ctx()).contains("On your spam list"))
    }

    @Test fun failedCallVerificationIsFlagged() {
        val info = CallerInfo(PhoneNumbers.classify("0502345678", il), contactName = "Bank")
        val w = RiskAssessment.warnings(info, ctx().copy(callVerification = CallVerification.FAILED))
        assertTrue(w.any { "spoofed" in it })
    }
}
