package com.elkrrai.dialer.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import android.widget.Toast
import java.util.Locale

// Also listed under <queries> in the manifest, or it couldn't be seen.
private const val PACKAGE = "com.truecaller"

/** Numbers worth asking about: not a service code, and long enough to belong to someone. */
fun canLookUp(number: String): Boolean =
    '*' !in number && '#' !in number && number.count { it.isDigit() } >= 6

fun truecallerInstalled(context: Context): Boolean =
    context.packageManager.getLaunchIntentForPackage(PACKAGE) != null

/**
 * Takes the number to Truecaller. Its app has no way to be opened on a number from outside, so
 * the number is copied for pasting into its search. Without the app, its website is opened.
 * The number leaves this app only here, when asked.
 */
fun lookUpNumber(context: Context, number: String) {
    val app = context.packageManager.getLaunchIntentForPackage(PACKAGE)
    if (app == null) {
        openIntent(context, Intent(Intent.ACTION_VIEW, Uri.parse(webAddress(context, number))))
        return
    }
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    runCatching {
        clipboard.setPrimaryClip(ClipData.newPlainText("Phone number", number.filter { it.isDigit() || it == '+' }))
    }
    Toast.makeText(context, "Number copied. Paste it into Truecaller's search.", Toast.LENGTH_LONG).show()
    openIntent(context, app)
}

private fun webAddress(context: Context, number: String): String {
    val plain = PhoneNumberUtils.normalizeNumber(number)
    val telephony = context.getSystemService(TelephonyManager::class.java)
    val country = telephony?.simCountryIso.orEmpty().ifEmpty { telephony?.networkCountryIso.orEmpty() }
        .lowercase(Locale.US)
    val international = plain.startsWith("+") || plain.startsWith("00") || country.isEmpty()
    return if (international) {
        val full = if (plain.startsWith("00")) "+" + plain.drop(2) else plain
        "https://www.truecaller.com/search/global/${Uri.encode(full)}"
    } else {
        // The site wants the number without the 0 that is dialled before it at home.
        "https://www.truecaller.com/search/$country/${plain.removePrefix("0")}"
    }
}
