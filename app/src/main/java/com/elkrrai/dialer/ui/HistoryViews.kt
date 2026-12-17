package com.elkrrai.dialer.ui

import android.content.Intent
import android.provider.CallLog.Calls
import android.provider.ContactsContract
import android.text.format.DateFormat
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elkrrai.dialer.data.Avatars
import com.elkrrai.dialer.data.Blocking
import com.elkrrai.dialer.data.CallHistory
import com.elkrrai.dialer.data.CallOutcomes
import com.elkrrai.dialer.data.CallStats
import com.elkrrai.dialer.data.ContactBook
import com.elkrrai.dialer.data.HistoryCall
import com.elkrrai.dialer.data.Note
import com.elkrrai.dialer.data.Outcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** [days] counts back from now. Null means everything. */
enum class Period(val label: String, val days: Int?) {
    WEEK("Week", 7),
    MONTH("Month", 30),
    YEAR("Year", 365),
    ALL("All", null),
}

/** Stored calls with these numbers, or null while first loading. */
@Composable
fun rememberHistory(numbers: List<String>): List<HistoryCall>? {
    val context = LocalContext.current
    val version by CallHistory.version.collectAsState()
    // Pick up anything logged since the last copy; a change bumps the version and reloads.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { CallHistory.sync(context) }
    }
    val calls by produceState<List<HistoryCall>?>(null, numbers, version) {
        value = CallHistory.load(context, numbers)
    }
    return calls
}

/** The log's time of a call and the one saved with its note may differ by a little. */
private const val NOTE_MATCH_MS = 2 * 60 * 1000L

/**
 * The totals, chart and call list, as items of a lazy list because the list can get long.
 * [detailed] adds the facts and the monthly chart. Each note sits under its call; [onNote]
 * opens one to write or change it.
 */
fun LazyListScope.historyItems(
    calls: List<HistoryCall>?,
    period: Period,
    onPeriod: (Period) -> Unit,
    detailed: Boolean,
    showNumber: Boolean,
    notes: List<Note>,
    onNote: (numberKey: String, callDate: Long, text: String) -> Unit,
) {
    if (calls == null) return
    val since = period.days?.let { System.currentTimeMillis() - it * DateUtils.DAY_IN_MILLIS } ?: 0L
    val shown = calls.filter { it.date >= since }
    val stats = CallStats.of(shown)

    val noteOf = HashMap<HistoryCall, Note>()
    // Notes whose call isn't in the list, so none is ever out of reach.
    val loose = mutableListOf<Note>()
    if (notes.isNotEmpty()) {
        val byKey = calls.groupBy { ContactBook.numberKey(it.number) }
        fun nearest(note: Note) = byKey[note.numberKey]?.minByOrNull { abs(it.date - note.callDate) }
        // Closest first, so one added soon after a call can't take the place of that call's own.
        notes.sortedBy { note -> nearest(note)?.let { abs(it.date - note.callDate) } ?: Long.MAX_VALUE }.forEach { note ->
            val call = nearest(note)?.takeIf { abs(it.date - note.callDate) <= NOTE_MATCH_MS && it !in noteOf }
            if (call != null) noteOf[call] = note else if (note.callDate >= since) loose += note
        }
        loose.sortByDescending { it.callDate }
    }

    item(key = "period") {
        Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Period.entries.forEach {
                Segment(it.label, it == period, Modifier.weight(1f)) { onPeriod(it) }
            }
        }
    }
    item(key = "totals") {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigNumber(stats.total.toString(), if (stats.total == 1) "call" else "calls", Cyan, Modifier.weight(1f))
            BigNumber(formatTalk(stats.talkSec), "talked", Green, Modifier.weight(1f))
        }
    }
    if (stats.total > 0) {
        item(key = "split") { SplitCard(stats, detailed) }
    }
    if (detailed) {
        // The chart ignores the filter: it always shows the last six months.
        item(key = "chart") { MonthChart(calls) }
    }
    items(loose) { note ->
        val day = SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(note.callDate))
        NoteCard("Note · $day", note.text, Modifier.padding(top = 10.dp)) {
            onNote(note.numberKey, note.callDate, note.text)
        }
    }
    if (shown.isEmpty()) {
        item(key = "none") {
            Text(
                "No calls in this period.", color = Dim, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(24.dp),
            )
        }
    }

    val dayFormat = SimpleDateFormat("EEE, d MMM", Locale.US)
    val oldFormat = SimpleDateFormat("d MMM yyyy", Locale.US)
    val thisYear = Calendar.getInstance().get(Calendar.YEAR)
    val calendar = Calendar.getInstance()
    shown.groupBy {
        calendar.timeInMillis = it.date
        when {
            DateUtils.isToday(it.date) -> "Today"
            DateUtils.isToday(it.date + DateUtils.DAY_IN_MILLIS) -> "Yesterday"
            calendar.get(Calendar.YEAR) == thisYear -> dayFormat.format(Date(it.date))
            else -> oldFormat.format(Date(it.date))
        }
    }.forEach { (day, dayCalls) ->
        item(key = "day-$day") {
            Text(
                day.uppercase(Locale.US), color = Dim, fontSize = 11.sp, letterSpacing = 1.5.sp,
                modifier = Modifier.padding(start = 6.dp, top = 12.dp, bottom = 4.dp),
            )
        }
        items(dayCalls) { call ->
            val note = noteOf[call]
            val edit = {
                if (note != null) onNote(note.numberKey, note.callDate, note.text)
                else onNote(ContactBook.numberKey(call.number), call.date, "")
            }
            Column {
                HistoryLine(call, showNumber, onClick = edit)
                if (note != null) {
                    NoteCard("Note", note.text, Modifier.padding(start = 50.dp, end = 4.dp, bottom = 6.dp), onClick = edit)
                }
            }
        }
    }
}

/** History of a number that isn't saved, opened from Recents. */
@Composable
fun NumberPage(
    number: String,
    refreshKey: Int,
    onBack: () -> Unit,
    onCall: (String) -> Unit,
    onOpenContact: (Long) -> Unit,
) {
    val context = LocalContext.current
    val book = rememberContactBook(refreshKey)
    var period by rememberSaveable { mutableStateOf(Period.ALL) }
    val calls = rememberHistory(listOf(number))
    val notes = rememberNotes(listOf(number))
    var draft by rememberSaveable(stateSaver = NoteDraftSaver) { mutableStateOf<NoteDraft?>(null) }

    // Once the number is saved, the contact's own page takes over.
    val saved = (book as? BookState.Loaded)?.let {
        ContactBook.byNumber(it.contacts)[ContactBook.numberKey(number)]
    }
    LaunchedEffect(saved?.id) {
        if (saved != null) onOpenContact(saved.id)
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "back") { IconSquare(Icons.Back, "Back", onClick = onBack) }
        item(key = "who") { WhoRow(number, "Not in your contacts", null, NoCategoryStyle) }
        item(key = "actions") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Action("Call", Icons.Phone, { onCall(number) }, Modifier.weight(1f), primary = true)
                Action("Text", Icons.Message, { sendText(context, number) }, Modifier.weight(1f))
                Action("Add contact", Icons.User, {
                    openIntent(
                        context,
                        Intent(Intent.ACTION_INSERT_OR_EDIT)
                            .setType(ContactsContract.Contacts.CONTENT_ITEM_TYPE)
                            .putExtra(ContactsContract.Intents.Insert.PHONE, number),
                    )
                }, Modifier.weight(1.5f))
            }
        }
        if (canLookUp(number)) {
            item(key = "lookup") {
                Action(
                    if (truecallerInstalled(context)) "Look up in Truecaller" else "Look up online",
                    Icons.Search, { lookUpNumber(context, number) },
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        }
        historyItems(
            calls, period, { period = it }, detailed = false, showNumber = false,
            notes = notes,
            onNote = { key, date, text ->
                draft = NoteDraft(key, date, noteTitle(context, number, date), text, existed = text.isNotEmpty())
            },
        )
    }
    draft?.let { open ->
        NoteSheet(open, onChange = { draft = open.copy(text = it) }, onClose = { draft = null })
    }
}

/** Small avatar beside the name, so the history starts high on the screen. */
@Composable
fun WhoRow(
    name: String,
    subtitle: String,
    photoUri: String?,
    style: CategoryStyle,
    face: Int = Avatars.NONE,
    /** Lets the contact page animate these two to and from their larger selves. */
    avatarModifier: Modifier = Modifier,
    nameModifier: Modifier = Modifier,
) {
    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(name, photoUri, 66.dp, style.ring, avatarModifier, colors = style.fill, face = face)
        Column(Modifier.padding(start = 12.dp)) {
            Text(name, fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = nameModifier)
            Text(subtitle, color = Dim, fontSize = 13.sp)
        }
    }
}

/** One option of a row of choices: the tabs and the period filter. */
@Composable
fun Segment(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(CircleShape)
            .then(
                if (selected) Modifier.background(Brush.horizontalGradient(listOf(Cyan, Violet)))
                else Modifier.background(Glass).border(1.dp, GlassEdge, CircleShape)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, fontSize = 13.sp, color = if (selected) Bg else Dim,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

private val CardShape = RoundedCornerShape(22.dp)

private fun Modifier.card(edge: Color = GlassEdge): Modifier =
    clip(CardShape).background(Glass).border(1.dp, edge, CardShape).padding(horizontal = 14.dp, vertical = 12.dp)

@Composable
private fun BigNumber(value: String, label: String, color: Color, modifier: Modifier) {
    Column(modifier.card(color.copy(alpha = 0.35f))) {
        Text(value, color = color, fontSize = 28.sp, fontWeight = FontWeight.Light, maxLines = 1)
        Text(label, color = Dim, fontSize = 12.sp)
    }
}

@Composable
private fun SplitCard(stats: CallStats, detailed: Boolean) {
    Column(Modifier.padding(top = 10.dp).fillMaxWidth().card()) {
        Row(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape)) {
            listOf(stats.outgoing to Cyan, stats.incoming to Green, stats.missed to Red)
                .filter { it.first > 0 }
                .forEach { (count, color) ->
                    Box(Modifier.weight(count.toFloat()).height(10.dp).padding(end = 2.dp).background(color))
                }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${stats.outgoing} outgoing", color = Cyan, fontSize = 12.sp)
            Text("${stats.incoming} incoming", color = Green, fontSize = 12.sp)
            Text("${stats.missed} missed", color = Red, fontSize = 12.sp)
        }
        if (detailed) {
            val lastTalked = stats.lastTalked?.let {
                when {
                    DateUtils.isToday(it) -> "Today"
                    DateUtils.isToday(it + DateUtils.DAY_IN_MILLIS) -> "Yesterday"
                    else -> SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(it))
                }
            } ?: "Never"
            Row(Modifier.padding(top = 10.dp)) {
                Fact("Last talked", lastTalked, Modifier.weight(1f))
                Fact("Average call", formatDuration(stats.averageSec), Modifier.weight(1f))
            }
            Row(Modifier.padding(top = 8.dp)) {
                Fact("Longest call", formatDuration(stats.longestSec), Modifier.weight(1f))
                Fact("No answer", "${stats.noAnswer} of ${stats.outgoing} outgoing", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = Dim, fontSize = 11.sp)
        Text(value, fontSize = 14.sp)
    }
}

@Composable
private fun MonthChart(calls: List<HistoryCall>) {
    val format = SimpleDateFormat("MMM", Locale.US)
    // The six months ending with this one, oldest first.
    val months = (5 downTo 0).map { back ->
        val start = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MONTH, -back)
        }
        val end = (start.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
        format.format(start.time) to calls.count { it.date >= start.timeInMillis && it.date < end.timeInMillis }
    }
    val most = months.maxOf { it.second }.coerceAtLeast(1)

    Column {
        Text(
            "CALLS PER MONTH", color = Dim, fontSize = 11.sp, letterSpacing = 1.5.sp,
            modifier = Modifier.padding(start = 6.dp, top = 14.dp, bottom = 6.dp),
        )
        Row(
            Modifier.fillMaxWidth().card(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            months.forEach { (month, count) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(count.toString(), color = Dim, fontSize = 11.sp)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height((62f * count / most).coerceAtLeast(2f).dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Brush.verticalGradient(listOf(Cyan, Violet)))
                    )
                    Text(month, color = Dim, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun HistoryLine(call: HistoryCall, showNumber: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val rejected by Blocking.log.collectAsState()
    val outcomes by CallOutcomes.log.collectAsState()
    val outcome = CallOutcomes.find(outcomes, call.number, call.date)
    val (label, color) = when {
        !call.outgoing && Blocking.wasRejected(rejected, call.number, call.date) -> "Blocked" to Red
        call.outgoing && call.durationSec == 0L ->
            (outcome?.let { "Outgoing, ${it.word}" } ?: "No answer") to Cyan
        call.type == Calls.MISSED_TYPE && outcome == Outcome.BUSY -> "Incoming, busy" to Amber
        call.outgoing -> "Outgoing" to Cyan
        call.incoming -> "Incoming" to Green
        call.type == Calls.REJECTED_TYPE -> "Declined" to Red
        call.type == Calls.BLOCKED_TYPE -> "Blocked" to Red
        call.type == Calls.VOICEMAIL_TYPE -> "Voicemail" to Red
        else -> "Missed" to Red
    }
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    val time = SimpleDateFormat(pattern, Locale.US).format(Date(call.date))

    // A hidden number has nothing a note could be saved under.
    val canNote = ContactBook.numberKey(call.number).isNotEmpty()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = canNote, onClickLabel = "Note", onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(32.dp).clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (call.outgoing) Icons.Outgoing else Icons.Incoming,
                contentDescription = null, Modifier.size(16.dp), tint = color,
            )
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(label, fontSize = 14.sp)
            Text(if (showNumber) "$time · ${call.number}" else time, color = Dim, fontSize = 12.sp)
        }
        val talked = call.durationSec > 0 && (call.outgoing || call.incoming)
        Text(if (talked) formatDuration(call.durationSec) else "—", fontSize = 14.sp)
    }
}

/** "31m 12s". */
private fun formatDuration(seconds: Long): String = when {
    seconds >= 3600 -> formatTalk(seconds)
    seconds >= 60 -> "${seconds / 60}m ${(seconds % 60).toString().padStart(2, '0')}s"
    else -> "${seconds}s"
}

/** Totals drop the seconds once they pass an hour: "3h 18m". */
private fun formatTalk(seconds: Long): String =
    if (seconds >= 3600) "${seconds / 3600}h ${seconds / 60 % 60}m" else formatDuration(seconds)
