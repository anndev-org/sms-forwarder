package dev.anndev.smsforwarder.callerid

import com.google.i18n.phonenumbers.PhoneNumberUtil
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberFormat
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberType
import com.google.i18n.phonenumbers.PhoneNumberToCarrierMapper
import com.google.i18n.phonenumbers.geocoding.PhoneNumberOfflineGeocoder
import java.util.Locale

/** What a sender address is, before any lookup. Pure (no Android), so it is unit-tested. */
sealed class Sender {
    abstract val raw: String

    /** Stable key for labels: E.164 for numbers, "name:<lowercase>" for alphanumeric senders. */
    abstract val key: String

    /** A full phone number that libphonenumber could parse. */
    data class Number(
        override val raw: String,
        val e164: String,
        val formatted: String,
        val regionCode: String?,
        val lineType: LineType,
        val location: String?,
        val originalCarrier: String?,
        val valid: Boolean,
    ) : Sender() {
        override val key get() = e164
    }

    /** Short codes (e.g. "019", "8200") used by services and operators. */
    data class ShortCode(override val raw: String) : Sender() {
        override val key get() = "short:$raw"
    }

    /** Alphanumeric sender IDs ("Google", "Leumi"): set freely by the sender, never verified. */
    data class Name(override val raw: String) : Sender() {
        override val key get() = "name:${raw.trim().lowercase()}"
    }

    /** No caller ID at all (private / withheld calls). */
    data object Hidden : Sender() {
        override val raw get() = ""
        override val key get() = "hidden"
    }
}

enum class LineType(val label: String) {
    MOBILE("Mobile"),
    LANDLINE("Landline"),
    LANDLINE_OR_MOBILE("Landline/mobile"),
    VOIP("VoIP / virtual"),
    TOLL_FREE("Toll-free"),
    PREMIUM("Premium rate"),
    SHARED_COST("Shared cost"),
    PERSONAL("Personal number"),
    PAGER("Pager"),
    UAN("Business number"),
    VOICEMAIL("Voicemail"),
    UNKNOWN("Unknown type"),
}

object PhoneNumbers {
    private val util: PhoneNumberUtil = PhoneNumberUtil.getInstance()
    private val geocoder: PhoneNumberOfflineGeocoder = PhoneNumberOfflineGeocoder.getInstance()
    private val carriers: PhoneNumberToCarrierMapper = PhoneNumberToCarrierMapper.getInstance()

    private val phoneLike = Regex("""^\+?[0-9 ()\-.]+$""")

    /**
     * @param defaultRegion ISO country of the receiving SIM (e.g. "IL"), used for numbers
     * that arrive in national format such as "050-123-4567".
     */
    fun classify(raw: String?, defaultRegion: String, locale: Locale = Locale.ENGLISH): Sender {
        val address = raw?.trim().orEmpty()
        if (address.isEmpty() || address.equals("unknown", true) || address.equals("private", true)) {
            return Sender.Hidden
        }
        if (!phoneLike.matches(address) || address.count(Char::isDigit) == 0) {
            return Sender.Name(address)
        }
        val digits = address.filter(Char::isDigit)
        if (!address.startsWith("+") && digits.length <= 6) return Sender.ShortCode(digits)

        val parsed = runCatching { util.parse(address, defaultRegion) }.getOrNull()
            ?: return Sender.ShortCode(digits)

        val valid = util.isValidNumber(parsed)
        val region = util.getRegionCodeForNumber(parsed)
        return Sender.Number(
            raw = address,
            e164 = util.format(parsed, PhoneNumberFormat.E164),
            formatted = util.format(parsed, PhoneNumberFormat.INTERNATIONAL),
            regionCode = region,
            lineType = if (valid) util.getNumberType(parsed).toLineType() else LineType.UNKNOWN,
            location = if (valid) geocoder.getDescriptionForNumber(parsed, locale).ifBlank { null } else null,
            // Numbers are portable (in Israel too): this is the carrier the range was issued to.
            originalCarrier = if (valid) carriers.getNameForNumber(parsed, locale).ifBlank { null } else null,
            valid = valid,
        )
    }

    /** Label-store key for user input or a sender address. */
    fun keyFor(raw: String, defaultRegion: String): String = classify(raw, defaultRegion).key

    /**
     * How to show a stored label's sender: numbers in international format ("+972 50-234-5678"),
     * everything else as the user typed it ([fallback]).
     */
    fun displayForKey(key: String, fallback: String): String {
        if (!key.startsWith("+")) return fallback
        return runCatching { util.format(util.parse(key, "ZZ"), PhoneNumberFormat.INTERNATIONAL) }
            .getOrDefault(fallback)
    }

    fun countryName(regionCode: String?, locale: Locale = Locale.ENGLISH): String? =
        regionCode?.let { Locale.Builder().setRegion(it).build().getDisplayCountry(locale) }?.ifBlank { null }

    private fun PhoneNumberType.toLineType(): LineType = when (this) {
        PhoneNumberType.MOBILE -> LineType.MOBILE
        PhoneNumberType.FIXED_LINE -> LineType.LANDLINE
        PhoneNumberType.FIXED_LINE_OR_MOBILE -> LineType.LANDLINE_OR_MOBILE
        PhoneNumberType.VOIP -> LineType.VOIP
        PhoneNumberType.TOLL_FREE -> LineType.TOLL_FREE
        PhoneNumberType.PREMIUM_RATE -> LineType.PREMIUM
        PhoneNumberType.SHARED_COST -> LineType.SHARED_COST
        PhoneNumberType.PERSONAL_NUMBER -> LineType.PERSONAL
        PhoneNumberType.PAGER -> LineType.PAGER
        PhoneNumberType.UAN -> LineType.UAN
        PhoneNumberType.VOICEMAIL -> LineType.VOICEMAIL
        PhoneNumberType.UNKNOWN -> LineType.UNKNOWN
    }
}
