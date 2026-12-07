package dev.anndev.smsforwarder.otp

/**
 * Finds a one-time code (MFA / verification / login code) in an SMS body.
 *
 * Heuristic, by design conservative: a message counts as a code message only when it contains
 * a code-ish keyword (English, Hebrew, Russian) AND a 4–8 digit token (or 3-3 with a dash or
 * space, or Google-style "G-123456"). When several numbers appear, the one closest to a keyword
 * wins, so amounts and dates elsewhere in the text are ignored.
 */
object OtpDetector {

    data class Match(
        /** The code as it should be shown, digits only (separators removed). */
        val code: String,
        /** Range of the code (without any "G-" prefix) inside the original body. */
        val range: IntRange,
    )

    private val keywords = listOf(
        // English
        "code", "otp", "passcode", "password", "pin", "verification", "verify", "one-time",
        "one time", "login", "log in", "sign in", "2fa", "authentication", "security",
        // Hebrew: code, password (both spellings), verification, one-time, login, identification
        "קוד", "סיסמה", "סיסמא", "אימות", "חד פעמי", "חד-פעמי", "כניסה", "הזדהות",
        // Russian: code, password
        "код", "пароль",
    )

    // Digits not glued to other letters/digits. Optional "X-" prefix (Google "G-123456").
    private val candidate = Regex(
        """(?<![\p{L}\p{N}])(?:[A-Z]-)?(\d{3}[- ]\d{3}|\d{4,8})(?![\p{L}\p{N}])"""
    )

    private const val MONEY_CHARS = "₪$€£%"

    fun find(body: String): Match? {
        val lower = body.lowercase()
        val keywordPositions = keywords.flatMap { kw -> lower.allIndicesOf(kw) }
        if (keywordPositions.isEmpty()) return null

        return candidate.findAll(body)
            .mapNotNull { m ->
                val group = m.groups[1] ?: return@mapNotNull null
                if (looksLikeMoney(body, group.range)) return@mapNotNull null
                val distance = keywordPositions.minOf { kp -> distance(kp, group.range) }
                Triple(group, distance, m)
            }
            .minByOrNull { it.second }
            ?.let { (group, _, _) -> Match(group.value.filter(Char::isDigit), group.range) }
    }

    /** Replaces the code inside [body] with [replacement] (e.g. "••••••" for local logs). */
    fun mask(body: String, match: Match, replacement: String = "••••••"): String =
        body.replaceRange(match.range, replacement)

    private fun looksLikeMoney(body: String, range: IntRange): Boolean {
        val before = body.substring((range.first - 2).coerceAtLeast(0), range.first)
        val after = body.substring(range.last + 1, (range.last + 3).coerceAtMost(body.length))
        // "1,250.00" style amounts: a decimal part right after the number.
        val decimal = after.startsWith(".") && after.drop(1).firstOrNull()?.isDigit() == true
        return before.any { it in MONEY_CHARS } || after.any { it in MONEY_CHARS } || decimal
    }

    private fun distance(position: Int, range: IntRange): Int = when {
        position < range.first -> range.first - position
        position > range.last -> position - range.last
        else -> 0
    }

    private fun String.allIndicesOf(needle: String): List<Int> {
        val out = mutableListOf<Int>()
        var i = indexOf(needle)
        while (i >= 0) {
            out += i
            i = indexOf(needle, i + needle.length)
        }
        return out
    }
}
