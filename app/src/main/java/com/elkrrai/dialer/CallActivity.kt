package com.elkrrai.dialer

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.elkrrai.dialer.call.CallManager
import com.elkrrai.dialer.call.Phase
import com.elkrrai.dialer.call.Phone
import com.elkrrai.dialer.data.Avatars
import com.elkrrai.dialer.data.Categories
import com.elkrrai.dialer.data.ContactBook
import com.elkrrai.dialer.data.ContactInfo
import com.elkrrai.dialer.data.Contacts
import com.elkrrai.dialer.ui.CONTACTS_TAB
import com.elkrrai.dialer.ui.CallScreen
import com.elkrrai.dialer.ui.ConferencePerson
import com.elkrrai.dialer.ui.conferenceName
import com.elkrrai.dialer.ui.DialerTheme

/** Hosts the call screens, over the lock screen too. */
class CallActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Categories.init(this)
        Avatars.init(this)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        setContent {
            DialerTheme {
                val state by CallManager.state.collectAsState()
                val call = state.call
                val contact by produceState<ContactInfo?>(null, call?.number) {
                    value = null
                    value = call?.number?.let { Contacts.byNumber(this@CallActivity, it) }
                }
                // A contact added since the lists were last open has no avatar yet.
                LaunchedEffect(contact) {
                    val number = contact?.number ?: return@LaunchedEffect
                    if (ContactBook.numberKey(number) !in Avatars.choices.value) {
                        ContactBook.load(this@CallActivity)
                    }
                }

                // All of a saved caller's numbers, so a note from any of them shows.
                val numbers by produceState(emptyList<String>(), call?.number, contact?.id) {
                    val dialled = listOfNotNull(call?.number)
                    value = dialled
                    val id = contact?.id ?: return@produceState
                    val book = ContactBook.cached ?: ContactBook.load(this@CallActivity)
                    value = dialled + book?.firstOrNull { it.id == id }?.numbers?.map { it.number }.orEmpty()
                }

                val categories by Categories.list.collectAsState()
                val groups by produceState(emptySet<String>(), contact?.id) {
                    value = contact?.id?.let { Categories.memberships(this@CallActivity)[it] }.orEmpty()
                }

                val people by produceState(emptyList<ConferencePerson>(), state.people) {
                    value = state.people.map { ConferencePerson(it, Contacts.byNumber(this@CallActivity, it.number)) }
                }

                val waitingName = callerName(state.waiting?.number)
                val heldCaller = callerName(state.held?.number)
                val heldNames by produceState(emptyList<String>(), state.heldPeople) {
                    value = state.heldPeople.map {
                        Contacts.byNumber(this@CallActivity, it)?.name?.takeIf { name -> name.isNotBlank() }
                            ?: it.ifEmpty { "Private number" }
                    }
                }
                val heldName = if (state.held?.conference == true) conferenceName(heldNames) else heldCaller

                LaunchedEffect(call == null) {
                    if (call == null) finishAndRemoveTask()
                }
                // Stay lit while ringing or dialing. Otherwise the usual screen timeout
                // applies, and the proximity sensor handles the ear.
                LaunchedEffect(call?.phase, state.waiting != null) {
                    val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                    val waiting = call?.phase == Phase.INCOMING || call?.phase == Phase.DIALING ||
                        state.waiting != null
                    if (waiting) window.addFlags(flag) else window.clearFlags(flag)
                }

                CallScreen(
                    state, contact,
                    category = categories.firstOrNull { it.holds(groups) },
                    numbers = numbers,
                    people = people,
                    waitingName = waitingName,
                    heldName = heldName,
                    onCallAgain = { Phone.place(this, it) },
                    onOpenContacts = ::openContacts,
                    onRemind = ::declineAndRemind,
                )
            }
        }
    }

    /** Contact name for a number, falling back to the number itself. */
    @Composable
    private fun callerName(number: String?): String {
        val name by produceState("", number) {
            value = number?.let { Contacts.byNumber(this@CallActivity, it)?.name }.orEmpty()
        }
        return name.ifEmpty { number.orEmpty().ifEmpty { "Private number" } }
    }

    private fun declineAndRemind(number: String, callAt: Long) {
        // Opened first, while this screen is still in front.
        startActivity(ReminderActivity.intent(this, number, callAt))
        CallManager.decline()
    }

    private fun openContacts() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(MainActivity.EXTRA_TAB, CONTACTS_TAB)
        )
    }
}
