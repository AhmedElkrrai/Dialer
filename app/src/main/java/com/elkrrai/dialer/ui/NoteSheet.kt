package com.elkrrai.dialer.ui

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.view.WindowManager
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.elkrrai.dialer.data.ContactBook
import com.elkrrai.dialer.data.Note
import com.elkrrai.dialer.data.Notes
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val QuickWords = listOf("Call back", "Send", "Pay", "Meet")

/** A note being written. [existed] says whether there is a saved one it would replace. */
data class NoteDraft(
    val numberKey: String,
    val callDate: Long,
    val title: String,
    val text: String,
    val existed: Boolean,
)

/** Keeps a half written note through the screen being recreated. */
val NoteDraftSaver: Saver<NoteDraft?, Any> = listSaver<NoteDraft?, Any>(
    save = { draft ->
        if (draft == null) emptyList()
        else listOf(draft.numberKey, draft.callDate, draft.title, draft.text, draft.existed)
    },
    restore = { NoteDraft(it[0] as String, it[1] as Long, it[2] as String, it[3] as String, it[4] as Boolean) },
)

/** "Omar · today 10:45". */
fun noteTitle(context: Context, name: String, callDate: Long): String {
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    val day = when {
        DateUtils.isToday(callDate) -> "today"
        DateUtils.isToday(callDate + DateUtils.DAY_IN_MILLIS) -> "yesterday"
        else -> SimpleDateFormat("d MMM", Locale.US).format(Date(callDate))
    }
    return "$name · $day ${SimpleDateFormat(pattern, Locale.US).format(Date(callDate))}"
}

/** The notes of these numbers, latest call first. */
@Composable
fun rememberNotes(numbers: List<String>): List<Note> {
    val context = LocalContext.current
    val version by Notes.version.collectAsState()
    val keys = numbers.map { ContactBook.numberKey(it) }.filter { it.isNotEmpty() }.distinct()
    val notes by produceState(emptyList<Note>(), keys, version) {
        value = Notes.load(context, keys)
    }
    // The last numbers' notes are still held while the new ones load.
    return notes.filter { it.numberKey in keys }
}

/** Bottom sheet to write, change or delete one note. It stays above the keyboard. */
@Composable
fun NoteSheet(draft: NoteDraft, onChange: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current

    fun save(text: String) {
        Notes.save(context, draft.numberKey, draft.callDate, text)
        onClose()
    }

    // A tap beside the sheet does nothing, so a stray one can't throw the text away.
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        val view = LocalView.current
        SideEffect {
            @Suppress("DEPRECATION")
            (view.parent as? DialogWindowProvider)?.window
                ?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }

        // The cursor starts at the end of what is already written.
        var field by remember(draft.numberKey, draft.callDate) {
            mutableStateOf(TextFieldValue(draft.text, TextRange(draft.text.length)))
        }
        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(Unit) {
            // The dialog's window needs a moment before it can take the keyboard.
            delay(150)
            focus.requestFocus()
            keyboard?.show()
        }

        fun write(next: TextFieldValue) {
            field = next
            onChange(next.text)
        }

        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            val shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(Brush.verticalGradient(listOf(Color(0xFF171A38), Color(0xFF0C0E20))))
                    .border(1.dp, NoteYellow.copy(alpha = 0.47f), shape)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 18.dp),
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 12.dp)
                        .size(width = 42.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(Color(0x30FFFFFF)),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Note", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    if (draft.existed) {
                        Text(
                            "Delete", color = Red, fontSize = 13.sp,
                            modifier = Modifier
                                .padding(start = 10.dp)
                                .clip(CircleShape)
                                .clickable { save("") }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    Text(
                        draft.title, color = Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                    )
                }

                val fieldShape = RoundedCornerShape(20.dp)
                BasicTextField(
                    value = field,
                    onValueChange = ::write,
                    textStyle = TextStyle(
                        color = Ink, fontSize = 15.sp, lineHeight = 22.sp, textDirection = TextDirection.Content,
                    ),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    cursorBrush = SolidColor(NoteYellow),
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .fillMaxWidth()
                        .height(104.dp)
                        .clip(fieldShape)
                        .background(Color(0x0AFFFFFF))
                        .border(1.dp, NoteYellow, fieldShape)
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .focusRequester(focus),
                )

                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QuickWords.forEach { word ->
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .border(1.dp, GlassEdge, CircleShape)
                                .clickable {
                                    val before = field.text
                                    val gap = if (before.isEmpty() || before.last().isWhitespace()) "" else " "
                                    val next = "$before$gap$word "
                                    write(TextFieldValue(next, TextRange(next.length)))
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(word, color = Dim, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }

                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val button = RoundedCornerShape(18.dp)
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(button)
                            .background(Color(0x10FFFFFF))
                            .clickable(onClick = onClose)
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Cancel", fontSize = 14.sp)
                    }
                    Box(
                        Modifier
                            .weight(2f)
                            .clip(button)
                            .background(Brush.horizontalGradient(listOf(NoteYellow, Amber)))
                            .clickable { save(field.text) }
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Save note", color = OnNote, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** How many notes the contact page shows. The rest are in its history. */
private const val CONTACT_NOTES = 3

/** "Today 10:45", "Yesterday 18:20", "28 Nov", or with the year once it is an older one. */
private fun noteStamp(context: Context, date: Long): String {
    fun format(pattern: String) = SimpleDateFormat(pattern, Locale.US).format(Date(date))
    val time = format(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a")
    val year = Calendar.getInstance().get(Calendar.YEAR)
    return when {
        DateUtils.isToday(date) -> "Today $time"
        DateUtils.isToday(date + DateUtils.DAY_IN_MILLIS) -> "Yesterday $time"
        Calendar.getInstance().apply { timeInMillis = date }.get(Calendar.YEAR) == year -> format("d MMM")
        else -> format("d MMM yyyy")
    }
}

/** The contact page's notes: the latest few, and a button to write one without a call. */
@Composable
fun ContactNotes(notes: List<Note>, onAdd: () -> Unit, onOpen: (Note) -> Unit) {
    val context = LocalContext.current
    Text(
        "NOTES", color = Dim, fontSize = 11.sp, letterSpacing = 1.5.sp,
        modifier = Modifier.padding(start = 6.dp, top = 20.dp, bottom = 8.dp),
    )
    notes.take(CONTACT_NOTES).forEach { note ->
        NoteCard(
            noteStamp(context, note.callDate), note.text, Modifier.padding(bottom = 8.dp),
            maxLines = 4, icon = false,
        ) { onOpen(note) }
    }
    NoteButton(existing = false, Modifier.fillMaxWidth().height(44.dp), onAdd)
}

/** A note as it is shown: on the call screen, the contact page and in the history. */
@Composable
fun NoteCard(
    label: String,
    text: String,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    icon: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(NoteYellow.copy(alpha = 0.11f))
            .border(1.dp, NoteYellow.copy(alpha = 0.4f), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon) {
                Icon(Icons.Pencil, contentDescription = null, Modifier.padding(end = 6.dp).size(13.dp), tint = NoteYellow)
            }
            Text(label, color = NoteYellow, fontSize = 11.sp)
        }
        Text(
            text,
            style = TextStyle(color = Ink, fontSize = 14.sp, lineHeight = 20.sp, textDirection = TextDirection.Content),
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
        )
    }
}

/** The yellow "Add note" button of the call screens. */
@Composable
fun NoteButton(existing: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .clip(CircleShape)
            .background(NoteYellow.copy(alpha = 0.1f))
            .border(1.dp, NoteYellow.copy(alpha = 0.4f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Pencil, contentDescription = null, Modifier.padding(end = 8.dp).size(18.dp), tint = NoteYellow)
        Text(if (existing) "Edit note" else "Add note", color = NoteYellow, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}
