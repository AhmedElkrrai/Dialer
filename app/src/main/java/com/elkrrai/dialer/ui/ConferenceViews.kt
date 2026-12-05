package com.elkrrai.dialer.ui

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.elkrrai.dialer.call.CallManager
import com.elkrrai.dialer.call.Participant
import com.elkrrai.dialer.data.ContactInfo

/** Someone in a conference, with their saved contact if they have one. */
class ConferencePerson(val participant: Participant, val contact: ContactInfo?) {
    val name: String
        get() = contact?.name?.takeIf { it.isNotBlank() }
            ?: participant.number.ifEmpty { "Private number" }
}

/** "Omar & Karim": first names, and a count once there are too many to list. */
fun conferenceName(names: List<String>): String {
    // A bare number has spaces too, and must not be cut at the first one.
    val short = names.map { name ->
        if (name == "Private number" || name.none { it.isLetter() }) name else name.substringBefore(' ')
    }
    return when (short.size) {
        0 -> "Conference call"
        1 -> short[0]
        2 -> "${short[0]} & ${short[1]}"
        3 -> "${short[0]}, ${short[1]} & ${short[2]}"
        else -> "${short[0]}, ${short[1]} & ${short.size - 2} others"
    }
}

@Composable
private fun PersonAvatar(person: ConferencePerson, size: Dp, ring: Color, modifier: Modifier = Modifier) {
    Avatar(
        person.name, person.contact?.photoUri, size, ring, modifier,
        face = faceFor(listOfNotNull(person.contact?.number)),
    )
}

/** Up to three of the people, overlapping. */
@Composable
fun ConferenceFaces(people: List<ConferencePerson>, color: Color, diameter: Dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(-diameter / 4)) {
        people.take(3).forEach { person ->
            key(person.participant.id) {
                PersonAvatar(person, diameter, color, Modifier.glow(color))
            }
        }
    }
}

@Composable
fun ManageButton(onClick: () -> Unit) {
    Row(
        Modifier
            .padding(top = 8.dp)
            .clip(CircleShape)
            .background(Cyan.copy(alpha = 0.12f))
            .border(1.dp, Cyan.copy(alpha = 0.47f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Users, contentDescription = null, Modifier.padding(end = 8.dp).size(18.dp), tint = Cyan)
        Text("Manage people", color = Cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

/** Shown when the calls stayed apart. */
@Composable
fun MergeFailed() {
    val shape = RoundedCornerShape(18.dp)
    Text(
        "Couldn't merge the calls. Your network may not support conference calls.",
        color = Amber, fontSize = 13.sp,
        modifier = Modifier
            .padding(top = 10.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(Amber.copy(alpha = 0.1f))
            .border(1.dp, Amber.copy(alpha = 0.4f), shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

/** Everyone in the conference, with what can be done about each. */
@Composable
fun PeopleSheet(people: List<ConferencePerson>, onDismiss: () -> Unit) {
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
                    .border(1.dp, Cyan.copy(alpha = 0.47f), shape)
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("In this call", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    val count = if (people.size == 1) "1 person and you" else "${people.size} people and you"
                    Text(count, color = Dim, fontSize = 12.sp)
                }
                people.forEach { person ->
                    key(person.participant.id) { PersonRow(person, onDismiss) }
                }
                Box(
                    Modifier
                        .padding(top = 14.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0x10FFFFFF))
                        .clickable(onClick = onDismiss)
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Close", fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun PersonRow(person: ConferencePerson, onDismiss: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        PersonAvatar(person, 50.dp, Green)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(person.name, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("In the call", color = Dim, fontSize = 12.sp)
        }
        if (person.participant.canTalkPrivately) {
            PersonButton("Private", Ink, GlassEdge) {
                CallManager.talkPrivately(person.participant.id)
                onDismiss()
            }
        }
        if (person.participant.canRemove) {
            Box(Modifier.padding(start = 8.dp)) {
                PersonButton("Remove", Red, Red.copy(alpha = 0.47f)) {
                    CallManager.removeFromConference(person.participant.id)
                }
            }
        }
    }
}

@Composable
private fun PersonButton(label: String, color: Color, edge: Color, onClick: () -> Unit) {
    Text(
        label, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(CircleShape)
            .border(1.dp, edge, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    )
}
