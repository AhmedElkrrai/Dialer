package com.elkrrai.dialer

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.elkrrai.dialer.call.Phone
import com.elkrrai.dialer.call.ReminderAlarms
import com.elkrrai.dialer.data.Contacts
import com.elkrrai.dialer.data.Reminders
import com.elkrrai.dialer.ui.DialerTheme
import com.elkrrai.dialer.ui.ReminderSheet

/**
 * The notification's Call button. It isn't exported, so no other app can use it to place a
 * call, and it only dials the number of a reminder that exists.
 */
class ReminderCallActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Reminders.init(this)
        val key = intent.data?.schemeSpecificPart.orEmpty()
        Reminders.find(key)?.let {
            // The reminder itself stays until the call is answered.
            ReminderAlarms.dismiss(this, key)
            Phone.place(this, it.number)
        }
        finish()
    }
}

/** Asks when to be reminded, over whatever is showing, after a call is declined from its screen. */
class ReminderActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Reminders.init(this)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        val number = intent.getStringExtra(EXTRA_NUMBER).orEmpty()
        val callAt = intent.getLongExtra(EXTRA_CALL_AT, System.currentTimeMillis())
        setContent {
            DialerTheme {
                val name by produceState(number) {
                    value = Contacts.byNumber(this@ReminderActivity, number)?.name?.takeIf { it.isNotBlank() }
                        ?: number
                }
                ReminderSheet(
                    name, number, callAt, declined = true,
                    onDone = { finishAndRemoveTask() },
                )
            }
        }
    }

    companion object {
        private const val EXTRA_NUMBER = "number"
        private const val EXTRA_CALL_AT = "callAt"

        fun intent(context: Context, number: String, callAt: Long): Intent =
            Intent(context, ReminderActivity::class.java)
                // A fresh sheet each time, never one left over from an earlier call.
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra(EXTRA_NUMBER, number)
                .putExtra(EXTRA_CALL_AT, callAt)
    }
}
