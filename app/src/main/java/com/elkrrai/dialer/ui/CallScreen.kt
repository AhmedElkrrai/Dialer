package com.elkrrai.dialer.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elkrrai.dialer.call.CallManager
import com.elkrrai.dialer.call.CallUi
import com.elkrrai.dialer.call.CallsState
import com.elkrrai.dialer.call.Phase
import com.elkrrai.dialer.data.Category
import com.elkrrai.dialer.data.ContactBook
import com.elkrrai.dialer.data.Notes
import com.elkrrai.dialer.data.ContactInfo
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import android.telecom.CallAudioState
import android.text.format.DateUtils

/** One screen per call state. The colour of the whole screen says which one you're in. */
@Composable
fun CallScreen(
    state: CallsState,
    contact: ContactInfo?,
    category: Category?,
    /** Every number of the caller, for the notes of earlier calls. */
    numbers: List<String>,
    /** Who is in the call, when it is a conference. */
    people: List<ConferencePerson>,
    /** Names for the waiting and held calls, if there are any. */
    waitingName: String,
    heldName: String,
    onCallAgain: (String) -> Unit,
    onOpenContacts: () -> Unit,
    /** Declines the ringing call and asks when to be reminded to return it. */
    onRemind: (number: String, callAt: Long) -> Unit,
) {
    val call = state.call ?: return
    val color by animateColorAsState(
        when (call.phase) {
            Phase.INCOMING -> Cyan
            Phase.DIALING -> Amber
            Phase.ACTIVE -> Green
            Phase.HOLDING -> Violet
            Phase.ENDING, Phase.ENDED -> Red
        },
        animationSpec = tween(350),
        label = "state colour",
    )
    val number = call.number.ifEmpty { "Private number" }
    val name = if (call.conference) {
        conferenceName(people.map { it.name })
    } else {
        contact?.name?.takeIf { it.isNotBlank() } ?: number
    }
    var managing by remember { mutableStateOf(false) }
    // Only offered if the network lets something be done with at least one of them.
    val manageable = call.conference && people.any { it.participant.canTalkPrivately || it.participant.canRemove }
    // A second caller must not be hidden behind the sheet, and it ends with the conference.
    LaunchedEffect(state.waiting != null, manageable) {
        if (state.waiting != null || !manageable) managing = false
    }
    var keypadOpen by remember { mutableStateOf(false) }
    val inCall = call.phase == Phase.DIALING || call.phase == Phase.ACTIVE || call.phase == Phase.HOLDING
    val showKeypad = keypadOpen && inCall

    val context = LocalContext.current
    val noteKey = ContactBook.numberKey(call.number)
    val notes = rememberNotes(numbers)
    val thisNote = notes.firstOrNull { it.numberKey == noteKey && it.callDate == call.startedAt }
    val lastNote = notes.firstOrNull { it.callDate != call.startedAt }
    var draft by rememberSaveable(stateSaver = NoteDraftSaver) { mutableStateOf<NoteDraft?>(null) }
    val openNote = {
        draft = NoteDraft(
            noteKey, call.startedAt, noteTitle(context, name, call.startedAt),
            thisNote?.text.orEmpty(), existed = thisNote != null,
        )
    }
    // Another call ringing must not be hidden behind the sheet: keep what was typed and close it.
    val ringing = call.phase == Phase.INCOMING || state.waiting != null
    LaunchedEffect(ringing) {
        val open = draft ?: return@LaunchedEffect
        if (ringing && open.callDate != call.startedAt || state.waiting != null) {
            if (open.text.isNotBlank()) Notes.save(context, open.numberKey, open.callDate, open.text)
            draft = null
        }
    }
    val writing = draft != null
    DisposableEffect(writing) {
        if (writing) CallManager.setWritingNote(true)
        onDispose { if (writing) CallManager.setWritingNote(false) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .aura(color, color, strength = 0.38f)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (state.waiting != null) {
            WaitingBanner(waitingName)
            Spacer(Modifier.height(12.dp))
        }
        StatusPill(call, color)
        if (state.held != null) {
            HeldStrip(heldName, canMerge = state.canMerge && state.waiting == null)
            if (state.mergeFailed) MergeFailed()
        }

        if (showKeypad) {
            Spacer(Modifier.weight(1f))
            DtmfPad()
            Spacer(Modifier.weight(1f))
        } else {
            // The avatar takes whatever height is left, so short screens never clip the buttons.
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                // With the second-call banner up there may be no room worth drawing in.
                if (maxHeight >= 72.dp && call.conference && people.isNotEmpty()) {
                    ConferenceFaces(people, color, diameter = minOf(maxHeight, maxWidth / 2.4f, 130.dp))
                } else if (maxHeight >= 72.dp) {
                    Halo(
                        name, contact?.photoUri, color,
                        pulsing = call.phase == Phase.INCOMING || call.phase == Phase.DIALING,
                        diameter = minOf(maxHeight, maxWidth, 236.dp),
                        colors = if (category != null) categoryStyle(category).fill else AvatarColors,
                        // Only a saved contact gets a cartoon, not a number that once was one.
                        face = faceFor(listOfNotNull(contact?.number)),
                    )
                }
            }
            Text(
                name, fontSize = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (category != null) {
                Text(category.name, color = categoryStyle(category).ring, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            if (!call.conference && name != number) Text(number, color = Dim, fontSize = 15.sp)
            if (call.phase == Phase.ACTIVE || call.phase == Phase.HOLDING) {
                CallTimer(call.connectedAt, color)
                if (call.phase == Phase.ACTIVE && state.waiting == null && !call.conference) Wave(color)
                if (manageable && state.waiting == null) ManageButton { managing = true }
            }
            if (call.phase == Phase.ENDED) {
                val detail = if (call.durationMs > 0) formatDuration(call.durationMs) else "Not answered"
                Text(detail, color = Dim, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
            }
            val connected = call.phase == Phase.ACTIVE || call.phase == Phase.HOLDING
            if (connected && noteKey.isNotEmpty() && state.waiting == null) {
                NoteButton(existing = thisNote != null, Modifier.padding(top = 8.dp).height(40.dp), openNote)
            }
            // What was written last time, there before you answer or while it rings.
            val waitingForAnswer = call.phase == Phase.INCOMING || call.phase == Phase.DIALING
            if (waitingForAnswer && lastNote != null && state.waiting == null) {
                val age = DateUtils.getRelativeTimeSpanString(
                    lastNote.callDate, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS,
                ).toString()
                NoteCard("Your last note · $age", lastNote.text, Modifier.padding(top = 12.dp), maxLines = 3)
            }
            Spacer(Modifier.height(16.dp))
        }

        when {
            call.phase == Phase.INCOMING -> {
                // A hidden number can't be called back.
                if (noteKey.isNotEmpty()) {
                    RemindPill { onRemind(call.number, call.startedAt) }
                    Spacer(Modifier.height(14.dp))
                }
                AnswerSlider(onAnswer = CallManager::answer, onDecline = CallManager::decline)
            }

            inCall -> {
                Controls(state, call, showKeypad, onKeypad = { keypadOpen = !keypadOpen }, onContacts = onOpenContacts)
                Spacer(Modifier.height(16.dp))
                PillButton(
                    if (call.conference) "End for everyone" else "End call", CallManager::hangUp,
                    icon = Icons.Phone, brush = StopBrush, contentColor = Color.White,
                )
            }

            call.phase == Phase.ENDED -> {
                if (noteKey.isNotEmpty()) {
                    NoteButton(existing = thisNote != null, Modifier.fillMaxWidth().height(60.dp), openNote)
                    Spacer(Modifier.height(10.dp))
                }
                if (call.number.isNotEmpty()) {
                    PillButton(
                        "Call again", { onCallAgain(call.number) },
                        icon = Icons.Phone, brush = GoBrush, contentColor = OnBright,
                    )
                    Spacer(Modifier.height(10.dp))
                }
                PillButton("Close", CallManager::dismissEnded)
            }
        }
    }

    if (managing) PeopleSheet(people, onDismiss = { managing = false })

    draft?.let { open ->
        NoteSheet(open, onChange = { draft = open.copy(text = it) }, onClose = { draft = null })
    }
}

@Composable
private fun StatusPill(call: CallUi, color: Color) {
    val answered = call.phase == Phase.ACTIVE
    val label = when (call.phase) {
        Phase.INCOMING -> "INCOMING CALL"
        Phase.DIALING -> "CALLING…"
        // For an incoming call you answered yourself, the same green badge confirms it connected.
        Phase.ACTIVE -> if (call.conference) "CONFERENCE" else "ANSWERED"
        Phase.HOLDING -> "ON HOLD"
        Phase.ENDING -> "ENDING…"
        Phase.ENDED -> call.endReason.uppercase()
    }
    val icon: ImageVector? = when (call.phase) {
        Phase.DIALING -> Icons.Outgoing
        Phase.ACTIVE -> Icons.Check
        Phase.HOLDING -> Icons.Pause
        Phase.ENDED -> Icons.Close
        else -> null
    }
    val content = if (answered) OnBright else color
    val scale = remember { Animatable(1f) }
    LaunchedEffect(answered) {
        if (answered) {
            scale.snapTo(0.6f)
            scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
        }
    }
    Row(
        Modifier
            .scale(scale.value)
            .clip(CircleShape)
            .background(if (answered) color else color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.55f), CircleShape)
            .padding(horizontal = if (answered) 30.dp else 20.dp, vertical = if (answered) 14.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, Modifier.padding(end = 8.dp).size(20.dp), tint = content)
        Text(
            label, color = content, fontWeight = FontWeight.Bold,
            fontSize = if (answered) 20.sp else 13.sp, letterSpacing = 2.sp,
        )
    }
}

/** A second caller. The current call carries on until one of the buttons is tapped. */
@Composable
private fun WaitingBanner(name: String) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF0E2233))
            .border(1.dp, Cyan, shape)
            .padding(12.dp),
    ) {
        Text("SECOND CALL", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Text(name, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Action("Decline", Icons.Close, CallManager::declineWaiting, Modifier.weight(1f))
            Action("Hold and answer", Icons.Phone, CallManager::answerWaiting, Modifier.weight(1.6f), primary = true)
        }
    }
}

/** The tap on the strip swaps the calls, as before; merging takes its own button. */
@Composable
private fun HeldStrip(name: String, canMerge: Boolean) {
    Row(
        Modifier
            .padding(top = 10.dp)
            .fillMaxWidth()
            .clip(CircleShape)
            .background(Violet.copy(alpha = 0.2f))
            .clickable(onClick = CallManager::swap)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "On hold: $name", fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 10.dp),
        )
        if (canMerge) {
            Text(
                "Merge", color = Bg, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier
                    .padding(end = 14.dp)
                    .clip(CircleShape)
                    .background(Cyan)
                    .clickable(onClick = CallManager::merge)
                    .padding(horizontal = 16.dp, vertical = 7.dp),
            )
        }
        Text("Swap", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
private fun CallTimer(connectedAt: Long, color: Color) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(connectedAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }
    Text(formatDuration(now - connectedAt), color = color, fontSize = 44.sp, fontWeight = FontWeight.ExtraLight)
}

private fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val minutes = (total / 60 % 60).toString().padStart(2, '0')
    val seconds = (total % 60).toString().padStart(2, '0')
    return if (total >= 3600) "${total / 3600}:$minutes:$seconds" else "$minutes:$seconds"
}

/** Decoration only: it doesn't measure anyone's voice. */
@Composable
private fun Wave(color: Color) {
    val transition = rememberInfiniteTransition(label = "wave")
    Row(Modifier.height(26.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(18) { index ->
            val height by transition.animateFloat(
                initialValue = 5f,
                targetValue = 24f,
                animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse, StartOffset(index * 137 % 700)),
                label = "bar",
            )
            Box(
                Modifier
                    .padding(horizontal = 2.dp)
                    .width(4.dp)
                    .height(height.dp)
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}

@Composable
private fun Controls(
    state: CallsState,
    call: CallUi,
    keypadOpen: Boolean,
    onKeypad: () -> Unit,
    onContacts: () -> Unit,
) {
    val audio = state.audio
    val connected = call.phase != Phase.DIALING
    val hasBluetooth = audio.supported and CallAudioState.ROUTE_BLUETOOTH != 0
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(30.dp))
            .background(Glass)
            .border(1.dp, GlassEdge, RoundedCornerShape(30.dp))
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Control(Icons.MicOff, "Mute", audio.muted, CallManager::toggleMute)
            Control(Icons.Keypad, "Keypad", keypadOpen, onKeypad)
            Control(Icons.Speaker, "Speaker", audio.route == CallAudioState.ROUTE_SPEAKER, CallManager::toggleSpeaker)
        }
        val canHold = connected && call.canHold
        // The second row makes way for the tone keypad.
        if (!keypadOpen) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                if (hasBluetooth) {
                    Control(
                        Icons.Bluetooth, audio.bluetooth ?: "Bluetooth",
                        audio.route == CallAudioState.ROUTE_BLUETOOTH, CallManager::toggleBluetooth,
                    )
                }
                if (canHold) Control(Icons.Pause, "Hold", call.phase == Phase.HOLDING, CallManager::toggleHold)
                Control(Icons.Users, "Contacts", false, onContacts)
            }
        }
    }
}

@Composable
private fun Control(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.width(80.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(if (selected) Ink else Color(0x1FFFFFFF)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, Modifier.size(22.dp), tint = if (selected) Bg else Ink)
        }
        Text(
            label, fontSize = 12.sp, color = Color(0xFFC5CAE6), textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun DtmfPad() {
    var typed by remember { mutableStateOf("") }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(typed.takeLast(16), fontSize = 28.sp, modifier = Modifier.height(44.dp))
        KeyGrid(keyHeight = 52.dp, onKey = { key ->
            typed += key
            CallManager.playDtmf(key)
        })
    }
}

@Composable
private fun RemindPill(onClick: () -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(Amber.copy(alpha = 0.12f))
            .border(1.dp, Amber.copy(alpha = 0.47f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Bell, contentDescription = null, Modifier.padding(end = 8.dp).size(18.dp), tint = Amber)
        Text("Decline and remind me", color = Amber, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

/** Drag the knob right to answer or left to decline, so a pocket tap can't do either. */
@Composable
private fun AnswerSlider(onAnswer: () -> Unit, onDecline: () -> Unit) {
    val answer by rememberUpdatedState(onAnswer)
    val decline by rememberUpdatedState(onDecline)
    var offset by remember { mutableFloatStateOf(0f) }
    var trackWidth by remember { mutableIntStateOf(0) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(82.dp)
                .onSizeChanged { trackWidth = it.width }
                .clip(CircleShape)
                .background(
                    Brush.horizontalGradient(
                        0f to Red.copy(alpha = 0.35f),
                        0.4f to Glass,
                        0.6f to Glass,
                        1f to Green.copy(alpha = 0.35f),
                    )
                )
                .border(1.dp, GlassEdge, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("Decline", color = Red, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterStart).padding(start = 24.dp))
            Text("Answer", color = Green, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 24.dp))
            Box(
                Modifier
                    .offset { IntOffset(offset.roundToInt(), 0) }
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .pointerInput(Unit) {
                        // Half the track minus half the knob and a margin.
                        fun limit() = (trackWidth / 2f - 41.dp.toPx()).coerceAtLeast(1f)
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                when {
                                    offset > limit() * 0.7f -> answer()
                                    offset < -limit() * 0.7f -> decline()
                                }
                                offset = 0f
                            },
                            onDragCancel = { offset = 0f },
                        ) { change, dragAmount ->
                            change.consume()
                            offset = (offset + dragAmount).coerceIn(-limit(), limit())
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Phone, contentDescription = "Slide right to answer, left to decline", Modifier.size(28.dp), tint = Bg)
            }
        }
        Text("Slide to either side", color = Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
    }
}
