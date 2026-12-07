package dev.anndev.smsforwarder.callerid

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.util.Log
import dev.anndev.smsforwarder.data.LabelStore

/** Combines contacts, offline number data, the user's labels and any extra providers. */
class CallerIdentifier(
    private val context: Context,
    private val labels: LabelStore,
    private val providers: List<CallerIdProvider> = emptyList(),
) {
    fun identify(rawSender: String?, defaultRegion: String): CallerInfo {
        val sender = PhoneNumbers.classify(rawSender, defaultRegion)
        val label = labels.get(sender.key)
        return CallerInfo(
            sender = sender,
            contactName = contactName(sender),
            label = label?.label?.ifBlank { null },
            spam = label?.spam == true,
            providerHits = providers.mapNotNull { p ->
                runCatching { p.lookup(sender) }
                    .onFailure { Log.w(TAG, "provider ${p.id} failed", it) }
                    .getOrNull()
            },
        )
    }

    private fun contactName(sender: Sender): String? {
        val number = when (sender) {
            is Sender.Number -> sender.e164
            is Sender.ShortCode -> sender.raw
            else -> return null
        }
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        return try {
            context.contentResolver.query(
                uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null,
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        } catch (e: Exception) {
            Log.w(TAG, "contact lookup failed", e)
            null
        }
    }

    private companion object {
        const val TAG = "CallerIdentifier"
    }
}
