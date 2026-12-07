package dev.anndev.smsforwarder.callerid

/** Everything we know about a sender, merged from all sources. */
data class CallerInfo(
    val sender: Sender,
    /** Name from the phone's own contacts. */
    val contactName: String? = null,
    /** User's own label for this sender. */
    val label: String? = null,
    /** User marked this sender as spam. */
    val spam: Boolean = false,
    /** Hits from pluggable providers (e.g. a future cloud lookup server). */
    val providerHits: List<ProviderHit> = emptyList(),
) {
    /** Best human name: contact > own label > provider name > the sender itself. */
    val displayName: String
        get() = contactName
            ?: label
            ?: providerHits.firstNotNullOfOrNull { it.name }
            ?: when (sender) {
                is Sender.Number -> sender.formatted
                is Sender.Name -> sender.raw
                is Sender.ShortCode -> sender.raw
                Sender.Hidden -> "Private number"
            }

    /** Known to the user: a contact or something they labelled (and not as spam). */
    val known: Boolean get() = (contactName != null || label != null) && !spam

    /** One-line technical description, e.g. "+972 50-123-4567 · Mobile · Israel · orig. Partner". */
    val details: String
        get() = when (val s = sender) {
            is Sender.Number -> listOfNotNull(
                s.formatted.takeIf { it != displayName },
                s.lineType.label.takeIf { s.lineType != LineType.UNKNOWN },
                s.location ?: PhoneNumbers.countryName(s.regionCode),
                s.originalCarrier?.let { "orig. carrier $it" },
                "invalid number".takeIf { !s.valid },
            ).joinToString(" · ")
            is Sender.ShortCode -> "Short code ${s.raw}"
            is Sender.Name -> "Sender name (not verifiable)"
            Sender.Hidden -> "Caller ID withheld"
        }
}

/**
 * Something that can tell us more about a number. Implementations run off the main thread and
 * must answer quickly (they are called while an SMS is being forwarded, and while a call rings).
 *
 * The planned cloud lookup server plugs in here: add an implementation and register it in
 * [CallerIdentifier]. Keep privacy in mind: a remote provider learns every number that
 * contacts this phone.
 */
interface CallerIdProvider {
    val id: String
    fun lookup(sender: Sender): ProviderHit?
}

data class ProviderHit(
    val providerId: String,
    val name: String? = null,
    /** 0 = clean, 100 = certainly spam; null = no opinion. */
    val spamScore: Int? = null,
    val note: String? = null,
)

/** Context that only exists for a particular message or call. */
data class EventContext(
    val isCodeMessage: Boolean = false,
    val hasLink: Boolean = false,
    /** ISO country of the receiving SIM, e.g. "IL". */
    val simRegion: String,
    /** Network caller verification (STIR/SHAKEN) for calls; null when not available. */
    val callVerification: CallVerification? = null,
)

enum class CallVerification { PASSED, FAILED }

/** Plain-language risk notes. Pure logic, unit-tested. */
object RiskAssessment {
    fun warnings(info: CallerInfo, ctx: EventContext): List<String> {
        val out = mutableListOf<String>()
        val s = info.sender

        if (info.spam) out += "On your spam list"
        info.providerHits.filter { (it.spamScore ?: 0) >= 70 }
            .forEach { out += "Reported as spam (${it.providerId})" }

        if (ctx.callVerification == CallVerification.FAILED) {
            out += "Caller number failed network verification — possibly spoofed"
        }

        if (s is Sender.Number && !info.known) {
            if (ctx.isCodeMessage && s.lineType in personalLines) {
                out += "Code sent from a personal number — real services use a sender name or short code"
            }
            if (s.lineType == LineType.VOIP) out += "VoIP / virtual number"
            if (s.lineType == LineType.PREMIUM) out += "Premium-rate number"
            if (s.regionCode != null && !s.regionCode.equals(ctx.simRegion, true)) {
                out += "Foreign number (${PhoneNumbers.countryName(s.regionCode) ?: s.regionCode})"
            }
            if (!s.valid) out += "Not a valid number for its country"
        }

        if (ctx.hasLink && !info.known) {
            out += when (s) {
                is Sender.Name -> "Contains a link — sender names like \"${s.raw}\" can be faked"
                else -> "Contains a link from an unknown sender"
            }
        }
        return out
    }

    private val personalLines = setOf(
        LineType.MOBILE, LineType.LANDLINE, LineType.LANDLINE_OR_MOBILE, LineType.VOIP,
    )
}
