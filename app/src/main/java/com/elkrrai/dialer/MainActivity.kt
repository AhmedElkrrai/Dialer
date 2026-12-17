package com.elkrrai.dialer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.elkrrai.dialer.call.CallManager
import com.elkrrai.dialer.call.Phase
import com.elkrrai.dialer.call.Phone
import com.elkrrai.dialer.call.ReminderAlarms
import com.elkrrai.dialer.data.Avatars
import com.elkrrai.dialer.data.Blocking
import com.elkrrai.dialer.data.CallHistory
import com.elkrrai.dialer.data.CallOutcomes
import com.elkrrai.dialer.data.Categories
import com.elkrrai.dialer.data.QuietHours
import com.elkrrai.dialer.data.RecentCalls
import com.elkrrai.dialer.data.Reminders
import com.elkrrai.dialer.ui.DialerTheme
import com.elkrrai.dialer.ui.KEYPAD_TAB
import com.elkrrai.dialer.ui.MainScreen
import com.elkrrai.dialer.ui.RECENTS_TAB
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {
    private var number by mutableStateOf("")
    private var isDefault by mutableStateOf(false)
    private var tab by mutableIntStateOf(RECENTS_TAB)
    private var refreshKey by mutableIntStateOf(0)
    private var showReminders by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Categories.init(this)
        Avatars.init(this)
        QuietHours.init(this)
        Blocking.init(this)
        Reminders.init(this)
        CallOutcomes.init(this)
        // Only on a fresh start, so that rotating or coming back doesn't open the list again.
        if (savedInstanceState == null) showReminders = intent.getBooleanExtra(EXTRA_REMINDERS, false)
        number = savedInstanceState?.getString(KEY_NUMBER) ?: dialledNumber(intent)
        tab = savedInstanceState?.getInt(KEY_TAB) ?: tabFor(intent)
        setContent {
            DialerTheme {
                val calls by CallManager.state.collectAsState()
                val askDefault = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) { isDefault = Phone.isDefault(this) }
                MainScreen(
                    tab = tab,
                    onTabChange = { tab = it },
                    refreshKey = refreshKey,
                    number = number,
                    onNumberChange = { number = it },
                    onCall = { Phone.place(this, it) },
                    isDefault = isDefault,
                    onMakeDefault = { askDefault.launch(Phone.requestDefaultIntent(this)) },
                    hasOngoingCall = calls.call?.phase.let { it != null && it != Phase.ENDED },
                    onReturnToCall = { startActivity(Intent(this, CallActivity::class.java)) },
                    showReminders = showReminders,
                    onRemindersShown = { showReminders = false },
                )
            }
        }
        if (savedInstanceState == null) requestMissingPermissions()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        dialledNumber(intent).takeIf { it.isNotEmpty() }?.let { number = it }
        // Reopening from the launcher keeps the tab you were on.
        if (intent.action != Intent.ACTION_MAIN) tab = tabFor(intent)
        if (intent.getBooleanExtra(EXTRA_REMINDERS, false)) showReminders = true
    }

    override fun onResume() {
        super.onResume()
        isDefault = Phone.isDefault(this)
        refreshKey++
        syncHistory()
        // Some phones drop alarms when they close an app, so they are set again here.
        val app = applicationContext
        thread { ReminderAlarms.restore(app) }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshKey++
        syncHistory()
    }

    private fun syncHistory() {
        val app = applicationContext
        thread { CallHistory.sync(app) }
    }

    override fun onStop() {
        super.onStop()
        // Leaving Recents counts as having seen the missed calls.
        if (tab == RECENTS_TAB) {
            val app = applicationContext
            thread { RecentCalls.markMissedSeen(app) }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_NUMBER, number)
        outState.putInt(KEY_TAB, tab)
    }

    /** The number from a tel: link or another app's dial request. It is shown, never called. */
    private fun dialledNumber(intent: Intent?): String =
        intent?.data?.takeIf { it.scheme == "tel" }?.schemeSpecificPart.orEmpty()

    /** Dial requests open the keypad; everything else, including missed call taps, opens Recents. */
    private fun tabFor(intent: Intent?): Int = when {
        intent?.hasExtra(EXTRA_TAB) == true -> intent.getIntExtra(EXTRA_TAB, RECENTS_TAB)
        intent?.action == Intent.ACTION_DIAL || intent?.data?.scheme == "tel" -> KEYPAD_TAB
        else -> RECENTS_TAB
    }

    private fun requestMissingPermissions() {
        val wanted = mutableListOf(
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.WRITE_CALL_LOG,
        )
        // Newer Android shows no reminder without being allowed to.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) wanted += Manifest.permission.POST_NOTIFICATIONS
        // Newer Android only tells an app the name of a Bluetooth headset if allowed to.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) wanted += Manifest.permission.BLUETOOTH_CONNECT
        val missing = wanted.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 0)
    }

    companion object {
        /** Tab to open, used by the in-call Contacts button. */
        const val EXTRA_TAB = "com.elkrrai.dialer.TAB"
        /** Opens the list of call-back reminders. */
        const val EXTRA_REMINDERS = "com.elkrrai.dialer.REMINDERS"
        private const val KEY_NUMBER = "number"
        private const val KEY_TAB = "tab"
    }
}
