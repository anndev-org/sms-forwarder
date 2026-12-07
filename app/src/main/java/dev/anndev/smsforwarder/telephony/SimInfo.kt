package dev.anndev.smsforwarder.telephony

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import java.util.Locale

object SimInfo {

    /** "SIM 2 · Partner" for the subscription an SMS arrived on; null if unknown. */
    fun describe(context: Context, subId: Int): String? {
        if (subId < 0 || !hasPhoneState(context)) return null
        return try {
            val sm = context.getSystemService(SubscriptionManager::class.java)
            val info = sm.getActiveSubscriptionInfo(subId) ?: return null
            listOfNotNull(
                "SIM ${info.simSlotIndex + 1}",
                info.carrierName?.toString()?.ifBlank { null } ?: info.displayName?.toString(),
            ).joinToString(" · ")
        } catch (_: SecurityException) {
            null
        }
    }

    /** Label of the SIM (phone account) a call came in on; null if unknown. */
    fun describeCall(context: Context, handle: PhoneAccountHandle?): String? {
        if (handle == null || !hasPhoneState(context)) return null
        return try {
            context.getSystemService(TelecomManager::class.java)
                .getPhoneAccount(handle)?.label?.toString()?.ifBlank { null }
        } catch (_: SecurityException) {
            null
        }
    }

    /** ISO country of the SIM (e.g. "IL"), for numbers that arrive in national format. */
    fun region(context: Context): String {
        val tm = context.getSystemService(TelephonyManager::class.java)
        return listOf(tm?.simCountryIso, tm?.networkCountryIso, Locale.getDefault().country)
            .firstOrNull { !it.isNullOrBlank() }
            ?.uppercase(Locale.ROOT)
            ?: "ZZ" // libphonenumber's "unknown region": only +international numbers parse

    }

    private fun hasPhoneState(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
}
