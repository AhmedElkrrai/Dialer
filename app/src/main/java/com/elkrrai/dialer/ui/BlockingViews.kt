package com.elkrrai.dialer.ui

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.elkrrai.dialer.data.BlockedNumber
import com.elkrrai.dialer.data.Blocking
import com.elkrrai.dialer.data.Categories
import com.elkrrai.dialer.data.Contact
import com.elkrrai.dialer.data.ContactBook
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Asks before blocking, so that a stray tap never blocks anyone. [who] is a name or a number. */
@Composable
fun BlockSheet(who: String, onBlock: () -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize()) {
            // The window covers the screen, so the dismissing tap has to be caught here.
            Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null, onClick = onDismiss))
            val shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .clip(shape)
                    .background(Brush.verticalGradient(listOf(Color(0xFF171A38), Color(0xFF0C0E20))))
                    .border(1.dp, Red.copy(alpha = 0.6f), shape)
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
                Text("Block $who?", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Their calls will be rejected. Your phone won't ring or notify you, and each call is " +
                        "listed in Recents as Blocked.",
                    fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 8.dp),
                )
                Text("Texts and WhatsApp are not affected.", fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val button = RoundedCornerShape(18.dp)
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(button)
                            .background(Color(0x10FFFFFF))
                            .clickable(onClick = onDismiss)
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Cancel", fontSize = 14.sp)
                    }
                    Box(
                        Modifier
                            .weight(2f)
                            .clip(button)
                            .background(Brush.horizontalGradient(listOf(Red, Color(0xFFFF2D87))))
                            .clickable(onClick = onBlock)
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Block", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** The blocked numbers, and the two broader rules. */
@Composable
fun BlockedScreen(refreshKey: Int, onBack: () -> Unit) {
    val settings by Blocking.settings.collectAsState()
    val book = rememberContactBook(refreshKey)
    val contacts = (book as? BookState.Loaded)?.contacts
    val byNumber = remember(contacts) { ContactBook.byNumber(contacts.orEmpty()) }
    val categories by Categories.list.collectAsState()

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconSquare(Icons.Back, "Back", onClick = onBack)
            Text("Blocked", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp))
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            item(key = "rules") {
                SectionTitle("ALSO BLOCK")
                val card = RoundedCornerShape(22.dp)
                Column(
                    Modifier.fillMaxWidth().clip(card).background(Glass).border(1.dp, GlassEdge, card)
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                ) {
                    Rule("Hidden numbers", "Callers who hide their number", settings.hidden) {
                        Blocking.update(settings.copy(hidden = it))
                    }
                    Rule("Numbers not in contacts", "Includes delivery drivers and new callers", settings.unknown) {
                        Blocking.update(settings.copy(unknown = it))
                    }
                }
                SectionTitle("BLOCKED NUMBERS")
            }
            if (settings.numbers.isEmpty()) {
                item(key = "none") {
                    Text(
                        "No numbers blocked. Tap a call in Recents to block one.",
                        color = Dim, fontSize = 13.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                    )
                }
            }
            items(settings.numbers, key = { it.key }) { blocked ->
                val contact = byNumber[blocked.key]
                val category = contact?.let { found -> categories.firstOrNull { it.holds(found.groups) } }
                BlockedRow(blocked, contact, categoryStyle(category)) { Blocking.unblock(listOf(blocked.number)) }
            }
            item(key = "foot") {
                Text(
                    "Calls only. Texts and WhatsApp still arrive. The two extra rules pause for an hour " +
                        "after you call an emergency number.",
                    color = Dim, fontSize = 12.sp, modifier = Modifier.padding(6.dp),
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text, color = Dim, fontSize = 11.sp, letterSpacing = 1.5.sp,
        modifier = Modifier.padding(start = 6.dp, top = 12.dp, bottom = 8.dp),
    )
}

@Composable
private fun Rule(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, fontSize = 14.sp)
            Text(detail, color = Dim, fontSize = 12.sp)
        }
        QuietSwitch(checked, Red, onChange)
    }
}

@Composable
private fun BlockedRow(blocked: BlockedNumber, contact: Contact?, style: CategoryStyle, onUnblock: () -> Unit) {
    val name = contact?.name?.takeIf { it.isNotBlank() } ?: blocked.number
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(
            name, contact?.thumbnailUri, 46.dp, style.ring,
            colors = style.fill,
            face = faceFor(contact?.numbers?.map { it.number }.orEmpty()),
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(name, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Ban, contentDescription = null, Modifier.padding(end = 4.dp).size(13.dp), tint = Dim)
                // A saved name needs its number said; a bare number says when it was blocked.
                Text(if (contact != null) blocked.number else blockedWhen(blocked.since), color = Dim, fontSize = 12.sp)
            }
        }
        Text(
            "Unblock", fontSize = 12.sp,
            modifier = Modifier
                .clip(CircleShape)
                .border(1.dp, GlassEdge, CircleShape)
                .clickable(onClick = onUnblock)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

private fun blockedWhen(since: Long): String = when {
    DateUtils.isToday(since) -> "Blocked today"
    DateUtils.isToday(since + DateUtils.DAY_IN_MILLIS) -> "Blocked yesterday"
    else -> "Blocked ${SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(since))}"
}
