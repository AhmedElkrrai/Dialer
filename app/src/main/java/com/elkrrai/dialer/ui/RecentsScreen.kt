package com.elkrrai.dialer.ui

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.text.format.DateFormat
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elkrrai.dialer.data.Blocking
import com.elkrrai.dialer.data.CallKind
import com.elkrrai.dialer.data.Categories
import com.elkrrai.dialer.data.Category
import com.elkrrai.dialer.data.Contact
import com.elkrrai.dialer.data.ContactBook
import com.elkrrai.dialer.data.QuietHours
import com.elkrrai.dialer.data.CallOutcomes
import com.elkrrai.dialer.data.Outcome
import com.elkrrai.dialer.data.ScreenedCall
import com.elkrrai.dialer.data.Search
import com.elkrrai.dialer.data.RecentCall
import com.elkrrai.dialer.data.RecentCalls
import com.elkrrai.dialer.data.Reminder
import com.elkrrai.dialer.data.Reminders
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private sealed interface History {
    data object Loading : History
    data object NoAccess : History
    data class Loaded(val calls: List<RecentCall>) : History
}

/**
 * Call history. Touching a row only opens its actions; calling takes the Call button or a
 * swipe to the right, so scrolling can't place a call by accident.
 */
@Composable
fun RecentsScreen(
    refreshKey: Int,
    onCall: (String) -> Unit,
    onOpenContact: (Long) -> Unit,
    onOpenNumber: (String) -> Unit,
    onOpenQuiet: () -> Unit,
    onOpenBlocked: () -> Unit,
    onOpenReminders: () -> Unit,
) {
    val context = LocalContext.current
    val quiet = rememberQuietWindow()
    val screened by QuietHours.log.collectAsState()
    val outcomes by CallOutcomes.log.collectAsState()
    val blocking by Blocking.settings.collectAsState()
    // The number waiting for the user to confirm that it should be blocked.
    var toBlock by rememberSaveable { mutableStateOf<String?>(null) }
    val reminders by Reminders.list.collectAsState()
    // The log id of the row a reminder is being set from.
    var toRemind by rememberSaveable { mutableLongStateOf(-1L) }
    var changes by remember { mutableIntStateOf(0) }
    DisposableEffect(refreshKey) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                changes++
            }
        }
        // Registering needs call log access; refreshKey retries once it is granted.
        runCatching {
            context.contentResolver.registerContentObserver(CallLog.Calls.CONTENT_URI, true, observer)
        }
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    val last = RecentCalls.cached?.let { History.Loaded(it) } ?: History.Loading
    val log by produceState<History>(last, refreshKey, changes) {
        value = RecentCalls.load(context)?.let { History.Loaded(it) } ?: History.NoAccess
    }

    var missedOnly by rememberSaveable { mutableStateOf(false) }
    var openId by rememberSaveable { mutableLongStateOf(-1L) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val categories by Categories.list.collectAsState()
    val book = rememberContactBook(refreshKey)
    val contacts = (book as? BookState.Loaded)?.contacts
    val byNumber = remember(contacts) { ContactBook.byNumber(contacts.orEmpty()) }
    fun contactFor(call: RecentCall): Contact? = byNumber[ContactBook.numberKey(call.number)]

    val calls = (log as? History.Loaded)?.calls.orEmpty()
    val shown = calls.filter {
        (!missedOnly || it.kind == CallKind.MISSED) &&
            Search.matches(query, contactFor(it)?.name ?: it.loggedName.orEmpty(), listOf(it.number))
    }
    val unseen = calls.sumOf { it.unseen }
    // Each reminder is marked once, on the newest row of its number.
    val reminderRows = shown
        .distinctBy { ContactBook.numberKey(it.number) }
        .mapNotNull { call ->
            val key = ContactBook.numberKey(call.number)
            reminders.firstOrNull { it.key == key }?.let { call.id to it }
        }
        .toMap()

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Recents", fontSize = 30.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
            )
            Box(Modifier.padding(end = 8.dp)) {
                IconSquare(Icons.Ban, "Blocked numbers", onClick = onOpenBlocked)
            }
            // Lit while quiet hours are running.
            Box(
                Modifier
                    .padding(end = 8.dp)
                    .size(42.dp)
                    .then(if (quiet != null) Modifier.glow(Violet) else Modifier)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (quiet != null) Brush.linearGradient(listOf(Moon, Violet)) else SolidColor(Glass),
                    )
                    .clickable(onClick = onOpenQuiet),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Moon, contentDescription = "Quiet hours", Modifier.size(20.dp),
                    tint = if (quiet != null) OnMoon else Ink,
                )
            }
            IconSquare(Icons.Search, "Search history", selected = searching) {
                searching = !searching
                query = ""
            }
        }
        if (quiet != null) {
            val silenced = screened.count { it.reason.isEmpty() && it.time >= quiet.first }
            Row(
                Modifier
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Violet.copy(alpha = 0.16f))
                    .border(1.dp, Violet.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                    .clickable(onClick = onOpenQuiet)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Moon, contentDescription = null, Modifier.size(18.dp), tint = Moon)
                Text(
                    "Quiet until ${clockText(context, quiet.last)}", color = Moon, fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 10.dp),
                )
                if (silenced > 0) Text("$silenced silenced", fontSize = 12.sp)
            }
        }
        if (reminders.isNotEmpty()) ReminderStrip(reminders, onOpenReminders)
        if (searching) SearchField(query, { query = it }, "Search name or number", Modifier.padding(top = 8.dp))
        Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip("All", selected = !missedOnly) { missedOnly = false }
            FilterChip("Missed", selected = missedOnly, badge = unseen) { missedOnly = true }
        }
        when {
            log is History.NoAccess -> Hint("Allow the Phone permission to see your call history.")
            // Rows wait for the contacts too, so they don't show up as numbers and then change.
            log is History.Loading || book is BookState.Loading -> RecentsPlaceholder()
            shown.isEmpty() -> Hint(if (query.isNotEmpty()) "No matches." else if (missedOnly) "No missed calls." else "No calls yet.")
            else -> LazyColumn(Modifier.fillMaxSize()) {
                var section = ""
                shown.forEach { call ->
                    val day = call.day
                    if (day != section) {
                        section = day
                        item(key = "day-${call.id}") {
                            Text(
                                day.uppercase(Locale.US), color = Dim, fontSize = 11.sp, letterSpacing = 1.5.sp,
                                modifier = Modifier.padding(start = 6.dp, top = 12.dp, bottom = 4.dp),
                            )
                        }
                    }
                    item(key = call.id) {
                        val contact = contactFor(call)
                        CallRow(
                            call = call,
                            screened = QuietHours.find(screened, call.number, call.time),
                            outcome = CallOutcomes.find(outcomes, call.number, call.time),
                            contact = contact,
                            category = contact?.let { found -> categories.firstOrNull { it.holds(found.groups) } },
                            open = openId == call.id,
                            onToggle = { openId = if (openId == call.id) -1L else call.id },
                            onCall = { onCall(call.number) },
                            onText = { sendText(context, call.number) },
                            blocked = blocking.holds(call.number),
                            onBlock = { toBlock = call.number },
                            onUnblock = { Blocking.unblock(listOf(call.number)) },
                            reminder = reminders.firstOrNull { it.key == ContactBook.numberKey(call.number) },
                            marked = call.id in reminderRows,
                            onRemind = { toRemind = call.id },
                            onInfo = {
                                if (contact != null) onOpenContact(contact.id) else onOpenNumber(call.number)
                            },
                        )
                    }
                }
            }
        }
    }

    calls.firstOrNull { it.id == toRemind }?.let { call ->
        val name = byNumber[ContactBook.numberKey(call.number)]?.name?.takeIf { it.isNotBlank() }
        // A reminder that already exists keeps the call it was set for.
        val existing = reminders.firstOrNull { it.key == ContactBook.numberKey(call.number) }
        ReminderSheet(
            name ?: call.number,
            call.number,
            callAt = existing?.callAt ?: call.time,
            declined = existing?.declined ?: (call.kind == CallKind.DECLINED),
            onDone = { toRemind = -1L },
        )
    }

    toBlock?.let { number ->
        val name = byNumber[ContactBook.numberKey(number)]?.name?.takeIf { it.isNotBlank() }
        BlockSheet(
            name ?: number,
            onBlock = {
                Blocking.block(listOf(number))
                toBlock = null
            },
            onDismiss = { toBlock = null },
        )
    }
}

@Composable
private fun CallRow(
    call: RecentCall,
    screened: ScreenedCall?,
    /** Why this call went unanswered, when the phone said. */
    outcome: Outcome?,
    contact: Contact?,
    category: Category?,
    open: Boolean,
    onToggle: () -> Unit,
    onCall: () -> Unit,
    onText: () -> Unit,
    blocked: Boolean,
    onBlock: () -> Unit,
    onUnblock: () -> Unit,
    /** The reminder waiting for this number, if any. */
    reminder: Reminder?,
    /** Whether this is the row that shows the reminder's time while closed. */
    marked: Boolean,
    onRemind: () -> Unit,
    onInfo: () -> Unit,
) {
    val context = LocalContext.current
    // Hidden numbers come through empty and can't be called back.
    val callable = call.number.isNotEmpty()
    val name = contact?.name?.takeIf { it.isNotBlank() }
        ?: call.loggedName
        ?: call.number.ifEmpty { "Private number" }
    val shape = RoundedCornerShape(24.dp)

    SwipeToCall(enabled = callable, onCall = onCall) { swiping ->
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(
                    when {
                        swiping -> Color(0xFF12162B)
                        open -> Glass
                        else -> Color.Transparent
                    }
                )
                .then(if (open) Modifier.border(1.dp, Cyan.copy(alpha = 0.35f), shape) else Modifier)
                .clickable(onClick = onToggle)
                .animateContentSize()
                .padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val style = categoryStyle(category)
                Avatar(
                    name, contact?.thumbnailUri, 54.dp,
                    ring = if (call.unseen > 0) Red else style.ring,
                    colors = style.fill,
                    face = faceFor(contact?.numbers?.map { it.number }.orEmpty()),
                )
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(
                        name, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontWeight = if (call.unseen > 0) FontWeight.Bold else FontWeight.SemiBold,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        KindLine(call, screened, outcome)
                        if (marked && reminder != null) {
                            Icon(Icons.Bell, contentDescription = "Reminder", Modifier.padding(start = 8.dp, end = 3.dp).size(12.dp), tint = Amber)
                            Text(shortWhen(context, reminder.dueAt), color = Amber, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
                Text(timeLabel(context, call.time), color = Dim, fontSize = 12.sp)
            }
            if (open) {
                if (name != call.number && callable) {
                    CopyableNumber(call.number, Modifier.padding(start = 60.dp))
                }
                if (callable) {
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Action("Call", Icons.Phone, onCall, Modifier.weight(1.4f), primary = true)
                        Action("Text", Icons.Message, onText, Modifier.weight(1f))
                        Action("Info", Icons.User, onInfo, Modifier.weight(1f))
                    }
                    // Someone not in the contacts may be worth asking Truecaller about.
                    if (contact == null && canLookUp(call.number)) {
                        QuietLink(
                            if (truecallerInstalled(context)) "Look up in Truecaller" else "Look up online",
                            Icons.Search, Cyan, { lookUpNumber(context, call.number) },
                            Modifier.fillMaxWidth().padding(top = 4.dp),
                        )
                    }
                    val missed = call.kind == CallKind.MISSED || call.kind == CallKind.DECLINED
                    val onBlockLink = if (blocked) onUnblock else onBlock
                    if (missed || reminder != null) {
                        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            QuietLink(
                                if (reminder == null) "Remind me" else "Reminder ${shortWhen(context, reminder.dueAt)}",
                                Icons.Bell, Amber, onRemind,
                                Modifier.weight(1f).clip(CircleShape).background(Amber.copy(alpha = 0.1f)),
                            )
                            QuietLink(
                                if (blocked) "Unblock" else "Block", Icons.Ban, if (blocked) Dim else Red,
                                onBlockLink, Modifier.weight(1f),
                            )
                        }
                    } else {
                        QuietLink(
                            if (blocked) "Unblock this number" else "Block this number",
                            Icons.Ban, if (blocked) Dim else Red, onBlockLink,
                            Modifier.fillMaxWidth().padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

/** A quiet link under a row's buttons: blocking its number, or asking to be reminded. */
@Composable
private fun QuietLink(label: String, icon: ImageVector, color: Color, onClick: () -> Unit, modifier: Modifier) {
    Row(
        modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, Modifier.padding(end = 7.dp).size(16.dp), tint = color)
        Text(label, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun KindLine(call: RecentCall, screened: ScreenedCall?, outcome: Outcome?) {
    // Held back by quiet hours, and nobody picked it up some other way.
    val silenced = screened != null && screened.reason.isEmpty() && call.kind == CallKind.MISSED
    // It came in while the phone was already in a call, and went unanswered.
    val busy = outcome == Outcome.BUSY && call.kind == CallKind.MISSED && call.count == 1 && !silenced
    val (label, color) = if (silenced) "Silenced" to Moon else if (busy) "Incoming" to Amber else when (call.kind) {
        CallKind.INCOMING -> "Incoming" to Green
        CallKind.OUTGOING -> "Outgoing" to Cyan
        CallKind.MISSED -> "Missed" to Red
        CallKind.DECLINED -> "Declined" to Dim
        CallKind.BLOCKED -> "Blocked" to Dim
        CallKind.VOICEMAIL -> "Voicemail" to Dim
    }
    val detail = when {
        screened != null && screened.reason.isNotEmpty() -> " · rang as ${screened.reason}"
        call.count > 1 -> " (${call.count})"
        busy -> ", busy"
        call.kind == CallKind.OUTGOING && call.durationSec == 0L -> ", ${outcome?.word ?: "no answer"}"
        call.durationSec >= 60 -> ", ${call.durationSec / 60} min"
        call.durationSec > 0 -> ", ${call.durationSec} sec"
        else -> ""
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            when {
                silenced -> Icons.Moon
                call.kind == CallKind.BLOCKED -> Icons.Ban
                call.kind == CallKind.OUTGOING -> Icons.Outgoing
                else -> Icons.Incoming
            },
            contentDescription = null,
            Modifier.padding(end = 4.dp).size(13.dp),
            tint = color,
        )
        Text(label + detail, color = color, fontSize = 13.sp)
    }
}

private fun timeLabel(context: Context, time: Long): String {
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    return SimpleDateFormat(pattern, Locale.US).format(Date(time))
}
