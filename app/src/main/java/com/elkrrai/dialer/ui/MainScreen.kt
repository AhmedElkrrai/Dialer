package com.elkrrai.dialer.ui

import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.awaitCancellation
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elkrrai.dialer.data.ContactInfo
import com.elkrrai.dialer.data.Contacts

private val Tabs = listOf(
    "Recents" to Icons.Clock,
    "Contacts" to Icons.Users,
    "Favorites" to Icons.Star,
    "Keypad" to Icons.Keypad,
)
const val RECENTS_TAB = 0
const val CONTACTS_TAB = 1
private const val FAVORITES_TAB = 2
const val KEYPAD_TAB = 3
private const val NO_CONTACT = -1L

@Composable
fun MainScreen(
    tab: Int,
    onTabChange: (Int) -> Unit,
    /** Changes when the screen resumes, so lists reload after permission or day changes. */
    refreshKey: Int,
    number: String,
    onNumberChange: (String) -> Unit,
    onCall: (String) -> Unit,
    isDefault: Boolean,
    onMakeDefault: () -> Unit,
    hasOngoingCall: Boolean,
    onReturnToCall: () -> Unit,
    /** Set when a reminder notification was tapped, to open the list of reminders. */
    showReminders: Boolean,
    onRemindersShown: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .aura(Violet, Magenta)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        if (hasOngoingCall) {
            PillButton("Return to call", onReturnToCall, icon = Icons.Phone, brush = GoBrush, contentColor = OnBright)
            Spacer(Modifier.height(10.dp))
        }
        if (!isDefault) {
            PillButton("Make Dialer your phone app", onMakeDefault)
            Spacer(Modifier.height(10.dp))
        }

        var contactId by rememberSaveable { mutableLongStateOf(NO_CONTACT) }
        var openNumber by rememberSaveable { mutableStateOf<String?>(null) }
        var quietOpen by rememberSaveable { mutableStateOf(false) }
        var blockedOpen by rememberSaveable { mutableStateOf(false) }
        var remindersOpen by rememberSaveable { mutableStateOf(false) }
        val closePage = {
            contactId = NO_CONTACT
            openNumber = null
            quietOpen = false
            blockedOpen = false
            remindersOpen = false
        }
        LaunchedEffect(showReminders) {
            if (showReminders) {
                closePage()
                remindersOpen = true
                onRemindersShown()
            }
        }
        val openContact = { id: Long ->
            openNumber = null
            contactId = id
        }
        val pageOpen = contactId != NO_CONTACT || openNumber != null || quietOpen || blockedOpen || remindersOpen
        BackHandler(enabled = pageOpen, onBack = closePage)
        // Keeps each tab's search, filter and scroll position while another is shown.
        val tabState = rememberSaveableStateHolder()

        Box(Modifier.weight(1f).fillMaxWidth()) {
            val unsaved = openNumber
            if (remindersOpen) {
                RemindersScreen(refreshKey, onBack = closePage, onCall = onCall)
            } else if (quietOpen) {
                QuietHoursScreen(onBack = closePage)
            } else if (blockedOpen) {
                BlockedScreen(refreshKey, onBack = closePage)
            } else if (contactId != NO_CONTACT) {
                ContactPage(contactId, refreshKey, onBack = closePage, onCall = onCall)
            } else if (unsaved != null) {
                NumberPage(unsaved, refreshKey, onBack = closePage, onCall = onCall, onOpenContact = openContact)
            } else {
                tabState.SaveableStateProvider(tab) {
                    when (tab) {
                        RECENTS_TAB -> RecentsScreen(
                            refreshKey, onCall, openContact,
                            onOpenNumber = { openNumber = it },
                            onOpenQuiet = { quietOpen = true },
                            onOpenBlocked = { blockedOpen = true },
                            onOpenReminders = { remindersOpen = true },
                        )
                        CONTACTS_TAB -> ContactsScreen(refreshKey, onCall, openContact)
                        FAVORITES_TAB -> FavoritesScreen(refreshKey, onCall, openContact)
                        else -> Dialpad(number, onNumberChange, onCall, refreshKey)
                    }
                }
            }
        }

        NavBar(tab, onSelect = {
            closePage()
            onTabChange(it)
        })
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun Dialpad(
    number: String,
    onNumberChange: (String) -> Unit,
    onCall: (String) -> Unit,
    refreshKey: Int,
) {
    val context = LocalContext.current
    // Looked at again whenever the screen resumes, since the copy happens in another app.
    val copied by produceState<String?>(null, refreshKey, number.isEmpty()) {
        value = if (number.isEmpty()) clipboardNumber(context) else null
    }
    val suggestion by produceState<ContactInfo?>(null, number) {
        value = Contacts.suggest(context, number)
    }
    // The number with its cursor. A tap in the number moves the cursor, and the keys work there.
    var field by remember { mutableStateOf(TextFieldValue(number, TextRange(number.length))) }
    // Changed from outside, by Paste or a suggestion say: the cursor goes to the end.
    if (field.text != number) field = TextFieldValue(number, TextRange(number.length))
    fun edit(from: Int, to: Int, insert: String) {
        val text = field.text.replaceRange(from, to, insert)
        field = TextFieldValue(text, TextRange(from + insert.length))
        onNumberChange(text)
    }
    fun type(key: Char) = edit(field.selection.min, field.selection.max, key.toString())
    fun delete() {
        val selection = field.selection
        if (!selection.collapsed) edit(selection.min, selection.max, "")
        else if (selection.min > 0) edit(selection.min - 1, selection.min, "")
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val keyHeight = if (maxHeight < 540.dp) 50.dp else 64.dp
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(68.dp)) {
                val paste = copied
                if (suggestion == null && paste != null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        PasteButton(paste) { onNumberChange(paste) }
                    }
                }
                suggestion?.let { match ->
                    // Tapping only fills the number in. Calling always takes the call button.
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { onNumberChange(match.number.filter { it.isDigit() || it in "+*#" }) }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(match.name, match.photoUri, 52.dp, Cyan, face = faceFor(listOf(match.number)))
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(match.name, fontWeight = FontWeight.SemiBold)
                            Text(match.number, color = Dim, fontSize = 13.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.size(48.dp))
                // The field takes a cursor and the copy and paste menu, but the keypad below
                // does the typing, so the phone's own keyboard is kept away.
                InterceptPlatformTextInput(interceptor = { _, _ -> awaitCancellation() }) {
                    BasicTextField(
                        value = field,
                        onValueChange = { changed ->
                            // Anything pasted in is cut down to what can be dialled.
                            val text = dialable(changed.text)
                            field = if (text == changed.text) changed
                            else TextFieldValue(text, TextRange(dialable(changed.text.take(changed.selection.max)).length))
                            if (text != number) onNumberChange(text)
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = Ink,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Light,
                            textAlign = TextAlign.Center,
                        ),
                        cursorBrush = SolidColor(Cyan),
                        modifier = Modifier.weight(1f),
                    )
                }
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    if (number.isNotEmpty()) {
                        Icon(
                            Icons.Backspace,
                            contentDescription = "Delete. Hold to clear",
                            tint = Dim,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .combinedClickable(
                                    onClick = { delete() },
                                    onLongClick = { onNumberChange("") },
                                )
                                .padding(12.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            KeyGrid(
                onKey = { type(it) },
                keyHeight = keyHeight,
                onZeroLongPress = { type('+') },
            )
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .size(72.dp)
                    .glow(Green)
                    .clip(CircleShape)
                    .background(GoBrush)
                    .clickable { onCall(number) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Phone, contentDescription = "Call", Modifier.size(30.dp), tint = OnBright)
            }
            Spacer(Modifier.weight(1f))
        }
    }
}

/** What is on the clipboard if it is only a phone number or digits, tidied up to dial. */
private fun clipboardNumber(context: Context): String? = runCatching {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    if (!clipboard.hasPrimaryClip()) return@runCatching null
    val clip = clipboard.primaryClip?.takeIf { it.itemCount > 0 } ?: return@runCatching null
    val text = clip.getItemAt(0).coerceToText(context).toString().trim()
    // Anything with words in it is not a number, however many digits it holds.
    if (text.isEmpty() || text.length > 32) return@runCatching null
    val separators = " -()."
    val plain = text.all {
        it.isDigit() || it in "+*#" || it in separators || it.isWhitespace() || it.category == CharCategory.FORMAT
    }
    if (!plain) return@runCatching null
    val out = StringBuilder()
    for (c in text) {
        when {
            // Other scripts' digits become the ones the keypad uses.
            c.isDigit() -> out.append(Character.digit(c, 10))
            c == '+' && out.isEmpty() -> out.append(c)
            c == '*' || c == '#' -> out.append(c)
        }
    }
    out.toString().takeIf { it.count(Char::isDigit) in 3..20 }
}.getOrNull()

/** Only what a phone can dial, with other scripts' digits turned into the keypad's. */
private fun dialable(text: String): String = buildString {
    for (c in text) {
        if (c.isDigit()) append(Character.digit(c, 10)) else if (c in "+*#") append(c)
    }
}

@Composable
private fun PasteButton(number: String, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(Cyan.copy(alpha = 0.12f))
            .border(1.dp, Cyan.copy(alpha = 0.47f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Paste, contentDescription = null, Modifier.padding(end = 8.dp).size(18.dp), tint = Cyan)
        Text("Paste $number", color = Cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun NavBar(selected: Int, onSelect: (Int) -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(androidx.compose.ui.graphics.Color(0xFF141830))
            .border(1.dp, GlassEdge, shape)
            .padding(8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Tabs.forEachIndexed { index, (label, icon) ->
            val on = index == selected
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (on) Cyan.copy(alpha = 0.1f) else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = if (on) Cyan else Dim)
                Text(label, fontSize = 11.sp, color = if (on) Cyan else Dim)
            }
        }
    }
}
