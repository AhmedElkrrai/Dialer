package com.elkrrai.dialer.ui

import android.content.Context
import android.text.format.DateUtils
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.elkrrai.dialer.data.Categories
import com.elkrrai.dialer.data.Contact
import com.elkrrai.dialer.data.ContactBook
import com.elkrrai.dialer.data.Reminder
import com.elkrrai.dialer.data.Reminders
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

private const val TONIGHT = 20 * 60
private const val MORNING = 9 * 60

/** The current time, moving on often enough to notice a reminder falling due. */
@Composable
fun rememberNow(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(15_000)
        }
    }
    return now
}

/** The next time the clock shows [minutes] after midnight, or that time [days] from today. */
private fun clockAt(minutes: Int, days: Int? = null): Long {
    val time = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, minutes / 60)
        set(Calendar.MINUTE, minutes % 60)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    if (days != null) time.add(Calendar.DAY_OF_YEAR, days)
    else if (time.timeInMillis <= System.currentTimeMillis()) time.add(Calendar.DAY_OF_YEAR, 1)
    return time.timeInMillis
}

private fun dayName(time: Long): String = when {
    DateUtils.isToday(time) -> "today"
    DateUtils.isToday(time - DateUtils.DAY_IN_MILLIS) -> "tomorrow"
    DateUtils.isToday(time + DateUtils.DAY_IN_MILLIS) -> "yesterday"
    else -> SimpleDateFormat("d MMM", Locale.US).format(Date(time))
}

/** A time on its own if it is today, otherwise with its day. */
fun shortWhen(context: Context, time: Long): String =
    if (DateUtils.isToday(time)) clockText(context, time) else "${dayName(time)} ${clockText(context, time)}"

/** Asks when to be reminded to call [number] back. Closing it without choosing changes nothing. */
@Composable
fun ReminderSheet(
    who: String,
    number: String,
    callAt: Long,
    declined: Boolean,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val key = ContactBook.numberKey(number)
    val reminders by Reminders.list.collectAsState()
    val existing = reminders.firstOrNull { it.key == key }
    var picking by rememberSaveable { mutableStateOf(false) }
    val set = { dueAt: Long ->
        Reminders.set(context, number, dueAt, callAt, declined)
        onDone()
    }

    if (picking) {
        val start = remember {
            val later = Calendar.getInstance().apply { add(Calendar.HOUR_OF_DAY, 2) }
            val minutes = later.get(Calendar.HOUR_OF_DAY) * 60 + later.get(Calendar.MINUTE)
            (minutes + 14) / 15 * 15 % (24 * 60)
        }
        TimeDialSheet(start, onSave = { set(clockAt(it)) }, onDismiss = { picking = false })
        return
    }

    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize()) {
            // The window covers the screen, so the dismissing tap has to be caught here.
            Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null, onClick = onDone))
            val shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .clip(shape)
                    .background(Brush.verticalGradient(listOf(Color(0xFF171A38), Color(0xFF0C0E20))))
                    .border(1.dp, Amber.copy(alpha = 0.6f), shape)
                    // Taps on the sheet itself stay here.
                    .clickable(interactionSource = null, indication = null, onClick = {})
                    .verticalScroll(rememberScrollState())
                    .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 20.dp),
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 12.dp)
                        .size(width = 42.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(Color(0x30FFFFFF)),
                )
                Text("Remind me to call back", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                val call = "${if (declined) "declined" else "missed"} at ${shortWhen(context, callAt)}"
                Text("$who · $call", color = Dim, fontSize = 12.sp, modifier = Modifier.padding(bottom = 4.dp))

                val hour = System.currentTimeMillis() + DateUtils.HOUR_IN_MILLIS
                Choice(Icons.Clock, "In 1 hour", clockText(context, hour)) {
                    set(System.currentTimeMillis() + DateUtils.HOUR_IN_MILLIS)
                }
                // Once the evening has begun there is no "tonight" left to offer.
                val tonight = clockAt(TONIGHT, days = 0)
                if (tonight > System.currentTimeMillis()) {
                    Choice(Icons.Moon, "Tonight", clockText(context, tonight)) { set(tonight) }
                }
                val morning = clockAt(MORNING, days = 1)
                Choice(Icons.Clock, "Tomorrow morning", clockText(context, morning)) { set(morning) }
                Choice(Icons.Pencil, "Pick a time", "night dial") { picking = true }

                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SheetButton("Cancel", Ink, Modifier.weight(1f), onDone)
                    if (existing != null) {
                        SheetButton("Remove reminder", Red, Modifier.weight(1f)) {
                            Reminders.remove(context, listOf(key))
                            onDone()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Choice(icon: ImageVector, label: String, detail: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(Glass)
            .border(1.dp, GlassEdge, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = Amber)
        Text(label, fontSize = 15.sp, modifier = Modifier.weight(1f).padding(start = 12.dp))
        Text(detail, color = Dim, fontSize = 13.sp)
    }
}

@Composable
private fun SheetButton(label: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0x10FFFFFF))
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = color, fontSize = 14.sp)
    }
}

/** The line at the top of Recents while anything is waiting. */
@Composable
fun ReminderStrip(reminders: List<Reminder>, onOpen: () -> Unit) {
    val context = LocalContext.current
    val now = rememberNow()
    val overdue = reminders.count { it.dueAt <= now }
    val next = reminders.firstOrNull { it.dueAt > now }
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(Amber.copy(alpha = 0.12f))
            .border(1.dp, Amber.copy(alpha = 0.4f), shape)
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Bell, contentDescription = null, Modifier.size(18.dp), tint = Amber)
        Text(
            if (reminders.size == 1) "1 call-back reminder" else "${reminders.size} call-back reminders",
            color = Amber, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f).padding(start = 10.dp),
        )
        when {
            overdue > 0 -> Text("$overdue overdue", color = Red, fontSize = 12.sp)
            next != null -> Text("Next ${shortWhen(context, next.dueAt)}", fontSize = 12.sp)
        }
    }
}

/** Everything waiting to be called back. */
@Composable
fun RemindersScreen(refreshKey: Int, onBack: () -> Unit, onCall: (String) -> Unit) {
    val context = LocalContext.current
    val reminders by Reminders.list.collectAsState()
    val book = rememberContactBook(refreshKey)
    val contacts = (book as? BookState.Loaded)?.contacts
    val byNumber = remember(contacts) { ContactBook.byNumber(contacts.orEmpty()) }
    val categories by Categories.list.collectAsState()
    val now = rememberNow()
    // The reminder whose time is being changed.
    var changing by rememberSaveable { mutableStateOf<String?>(null) }
    fun nameOf(reminder: Reminder) =
        byNumber[reminder.key]?.name?.takeIf { it.isNotBlank() } ?: reminder.number

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconSquare(Icons.Back, "Back", onClick = onBack)
            Text("Call back", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp))
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            if (reminders.isEmpty()) {
                item(key = "none") {
                    Text(
                        "Nothing waiting. Tap a missed call in Recents to set a reminder.",
                        color = Dim, fontSize = 13.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                    )
                }
            } else {
                item(key = "title") {
                    Text(
                        "WAITING", color = Dim, fontSize = 11.sp, letterSpacing = 1.5.sp,
                        modifier = Modifier.padding(start = 6.dp, top = 12.dp),
                    )
                }
                items(reminders, key = { it.key }) { reminder ->
                    val contact = byNumber[reminder.key]
                    val category = contact?.let { found -> categories.firstOrNull { it.holds(found.groups) } }
                    ReminderCard(
                        reminder, nameOf(reminder), contact, categoryStyle(category),
                        late = reminder.dueAt <= now,
                        onChange = { changing = reminder.key },
                        onCall = { onCall(reminder.number) },
                        onRemove = { Reminders.remove(context, listOf(reminder.key)) },
                    )
                }
                item(key = "foot") {
                    Text(
                        "Tap a time to change it. A reminder clears by itself once you have talked to that person.",
                        color = Dim, fontSize = 12.sp, modifier = Modifier.padding(6.dp),
                    )
                }
            }
        }
    }

    reminders.firstOrNull { it.key == changing }?.let {
        ReminderSheet(nameOf(it), it.number, it.callAt, it.declined, onDone = { changing = null })
    }
}

@Composable
private fun ReminderCard(
    reminder: Reminder,
    name: String,
    contact: Contact?,
    style: CategoryStyle,
    late: Boolean,
    onChange: () -> Unit,
    onCall: () -> Unit,
    onRemove: () -> Unit,
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier
            .padding(top = 10.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(if (late) Red.copy(alpha = 0.08f) else Glass)
            .border(1.dp, if (late) Red.copy(alpha = 0.47f) else GlassEdge, shape)
            .clickable(onClick = onChange)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(
            name, contact?.thumbnailUri, 46.dp, style.ring,
            colors = style.fill,
            face = faceFor(contact?.numbers?.map { it.number }.orEmpty()),
        )
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(name, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val due = if (late) {
                "Overdue · was ${shortWhen(context, reminder.dueAt)}"
            } else {
                "${dayName(reminder.dueAt).replaceFirstChar { it.uppercase() }} ${clockText(context, reminder.dueAt)}"
            }
            Text(due, color = if (late) Red else Amber, fontSize = 12.sp)
            val call = "${if (reminder.declined) "Declined" else "Missed"} at ${shortWhen(context, reminder.callAt)}"
            Text(call, color = Dim, fontSize = 12.sp)
        }
        CardButton(Icons.Phone, "Call $name", Cyan.copy(alpha = 0.12f), Cyan, onCall)
        Box(Modifier.padding(start = 8.dp)) {
            CardButton(Icons.Trash, "Remove reminder", Glass, Ink, onRemove)
        }
    }
}

@Composable
private fun CardButton(icon: ImageVector, description: String, back: Color, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(back)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, Modifier.size(17.dp), tint = tint)
    }
}
