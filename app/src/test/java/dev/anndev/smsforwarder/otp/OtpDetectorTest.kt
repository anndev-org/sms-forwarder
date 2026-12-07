package dev.anndev.smsforwarder.otp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OtpDetectorTest {

    private fun code(body: String) = OtpDetector.find(body)?.code

    @Test fun englishCode() = assertEquals("482913", code("Your verification code is 482913. Don't share it."))

    @Test fun googleStyle() = assertEquals("123456", code("G-123456 is your Google verification code."))

    @Test fun hebrewCode() = assertEquals("7731", code("קוד האימות שלך הוא: 7731"))

    @Test fun hebrewPassword() = assertEquals("559012", code("סיסמה חד פעמית לכניסה: 559012"))

    @Test fun spacedCode() = assertEquals("123456", code("Your login code: 123 456"))

    @Test fun dashedCode() = assertEquals("987654", code("Code: 987-654"))

    @Test fun noKeywordNoCode() = assertNull(code("Your package 48291 will arrive tomorrow at 14:00"))

    @Test fun ignoresMoney() = assertEquals("4412", code("Payment of 1250₪ approved. Verification code 4412"))

    @Test fun ignoresDecimalAmount() = assertEquals("8821", code("Charged 1500.00 — code 8821"))

    @Test fun picksNumberClosestToKeyword() =
        assertEquals("246810", code("Order 55555512 shipped. Use code 246810 to confirm delivery."))

    @Test fun noCodeWhenOnlyKeyword() = assertNull(code("Please call us about your code request"))

    @Test fun rangePointsAtDigits() {
        val body = "Your code is 4321"
        val m = OtpDetector.find(body)!!
        assertEquals("4321", body.substring(m.range))
        assertEquals("Your code is ••••••", OtpDetector.mask(body, m))
    }
}
