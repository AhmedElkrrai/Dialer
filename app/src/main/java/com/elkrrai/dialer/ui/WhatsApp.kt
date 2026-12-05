package com.elkrrai.dialer.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.util.Locale

// Both are also listed under <queries> in the manifest, or they couldn't be seen.
private val Packages = listOf("com.whatsapp", "com.whatsapp.w4b")

/**
 * What opens the WhatsApp chat with [number], or null if WhatsApp isn't installed or the number
 * is one it couldn't take. It only ever opens the chat.
 */
@Composable
private fun rememberWhatsApp(number: String): (() -> Unit)? {
    val context = LocalContext.current
    val intent = remember(number) { chatIntent(context, number) }
    return intent?.let { target -> { openIntent(context, target) } }
}

private fun chatIntent(context: Context, number: String): Intent? {
    val app = Packages.firstOrNull { context.packageManager.getLaunchIntentForPackage(it) != null } ?: return null
    val digits = internationalDigits(context, number) ?: return null
    return Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits")).setPackage(app)
}

/** WhatsApp wants the country code, without the plus. Local numbers get the SIM's country. */
private fun internationalDigits(context: Context, number: String): String? {
    // Service codes, not people.
    if ('*' in number || '#' in number) return null
    val plain = PhoneNumberUtils.normalizeNumber(number)
    val full = when {
        plain.startsWith("+") -> plain
        plain.startsWith("00") -> "+" + plain.drop(2)
        else -> {
            val telephony = context.getSystemService(TelephonyManager::class.java)
            val country = telephony?.simCountryIso.orEmpty().ifEmpty { telephony?.networkCountryIso.orEmpty() }
            PhoneNumberUtils.formatNumberToE164(plain, country.uppercase(Locale.US))
        }
    }
    return full?.removePrefix("+")?.takeIf { it.isNotEmpty() }
}

/** The green square beside a number on the contact page. */
@Composable
fun WhatsAppSquare(number: String) {
    val open = rememberWhatsApp(number) ?: return
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .size(42.dp)
            .clip(shape)
            .background(Green.copy(alpha = 0.12f))
            .border(1.dp, Green.copy(alpha = 0.4f), shape)
            .clickable(onClick = open),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.WhatsApp, contentDescription = "WhatsApp $number", Modifier.size(20.dp), tint = Green)
    }
}
