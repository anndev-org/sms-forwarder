package dev.anndev.smsforwarder.data

import android.content.Context

/** App settings in private SharedPreferences (excluded from backups; see data_extraction_rules). */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** The Discord webhook URL. A secret: anyone holding it can post to the channel. */
    var webhookUrl: String
        get() = prefs.getString(KEY_WEBHOOK, "").orEmpty()
        set(v) = prefs.edit().putString(KEY_WEBHOOK, v.trim()).apply()

    var forwardSms: Boolean
        get() = prefs.getBoolean(KEY_FORWARD_SMS, true)
        set(v) = prefs.edit().putBoolean(KEY_FORWARD_SMS, v).apply()

    var reportCalls: Boolean
        get() = prefs.getBoolean(KEY_REPORT_CALLS, true)
        set(v) = prefs.edit().putBoolean(KEY_REPORT_CALLS, v).apply()

    var blockSpamCalls: Boolean
        get() = prefs.getBoolean(KEY_BLOCK_SPAM, false)
        set(v) = prefs.edit().putBoolean(KEY_BLOCK_SPAM, v).apply()

    /** Minutes after which a code message is deleted from Discord; 0 = keep it. */
    var codeDeleteMinutes: Int
        get() = prefs.getInt(KEY_CODE_DELETE, 5)
        set(v) = prefs.edit().putInt(KEY_CODE_DELETE, v.coerceAtLeast(0)).apply()

    private companion object {
        const val KEY_WEBHOOK = "webhook_url"
        const val KEY_FORWARD_SMS = "forward_sms"
        const val KEY_REPORT_CALLS = "report_calls"
        const val KEY_BLOCK_SPAM = "block_spam_calls"
        const val KEY_CODE_DELETE = "code_delete_minutes"
    }
}
