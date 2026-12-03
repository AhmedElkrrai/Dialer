package com.elkrrai.dialer.call

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.telecom.TelecomManager
import android.widget.Toast

/** Outgoing calls and the default-phone-app role. */
object Phone {
    fun place(context: Context, number: String) {
        if (number.isBlank()) return
        if (context.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(context, "Allow the Phone permission to make calls", Toast.LENGTH_LONG).show()
            return
        }
        val telecom = context.getSystemService(TelecomManager::class.java)
        // fromParts encodes '#', which USSD codes such as *100# need.
        telecom.placeCall(Uri.fromParts("tel", number, null), Bundle())
    }

    fun isDefault(context: Context): Boolean =
        context.getSystemService(TelecomManager::class.java).defaultDialerPackage == context.packageName

    fun requestDefaultIntent(context: Context): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.getSystemService(RoleManager::class.java)
                .createRequestRoleIntent(RoleManager.ROLE_DIALER)
        } else {
            Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).putExtra(
                TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME,
                context.packageName,
            )
        }
}
