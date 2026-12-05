package com.elkrrai.dialer.ui

import android.content.Intent
import android.provider.ContactsContract
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elkrrai.dialer.data.Avatars
import com.elkrrai.dialer.data.Blocking
import com.elkrrai.dialer.data.Categories
import com.elkrrai.dialer.data.ContactBook
import kotlinx.coroutines.launch

/** How long the avatar takes to move between the Info and History tabs. */
private const val MOVE_MS = 350

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ContactPage(contactId: Long, refreshKey: Int, onBack: () -> Unit, onCall: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val categories by Categories.list.collectAsState()
    val book = rememberContactBook(refreshKey)
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmBlock by rememberSaveable { mutableStateOf(false) }
    val blocking by Blocking.settings.collectAsState()

    val contact = (book as? BookState.Loaded)?.contacts?.firstOrNull { it.id == contactId }
    // Deleted here or elsewhere: there is nothing left to show.
    LaunchedEffect(book, contact) {
        if (book !is BookState.Loading && contact == null) onBack()
    }
    if (contact == null) return

    val style = categoryStyle(categories.firstOrNull { it.holds(contact.groups) })

    var showHistory by rememberSaveable { mutableStateOf(false) }
    var period by rememberSaveable { mutableStateOf(Period.ALL) }
    val numbers = contact.numbers.map { it.number }
    val blocked = numbers.any { blocking.holds(it) }
    val calls = rememberHistory(numbers)
    val notes = rememberNotes(numbers)
    var draft by rememberSaveable(stateSaver = NoteDraftSaver) { mutableStateOf<NoteDraft?>(null) }
    val face = faceFor(numbers)
    var pickingAvatar by remember { mutableStateOf(false) }
    val tabs: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Segment("Info", !showHistory, Modifier.weight(1f)) { showHistory = false }
            Segment("History", showHistory, Modifier.weight(1f)) { showHistory = true }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconSquare(Icons.Back, "Back", onClick = onBack)
            Spacer(Modifier.weight(1f))
            BlockButton(blocked) { if (blocked) Blocking.unblock(numbers) else confirmBlock = true }
            IconSquare(
                Icons.Star,
                if (contact.starred) "Remove from favorites" else "Add to favorites",
                selected = contact.starred,
            ) {
                scope.launch { ContactBook.setStarred(context, contact, !contact.starred) }
            }
            IconSquare(Icons.Pencil, "Edit contact") {
                openIntent(
                    context,
                    Intent(Intent.ACTION_EDIT)
                        .setDataAndType(contact.uri, ContactsContract.Contacts.CONTENT_ITEM_TYPE)
                        .putExtra("finishActivityOnSaveCompleted", true),
                )
            }
            IconSquare(Icons.Trash, "Delete contact") { confirmDelete = true }
        }

        // The avatar, name and tabs travel between their places on the two tabs, growing and
        // shrinking on the way, while the rest fades.
        SharedTransitionLayout(Modifier.fillMaxWidth().weight(1f)) {
            AnimatedContent(
                targetState = showHistory,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = { fadeIn(tween(MOVE_MS)) togetherWith fadeOut(tween(MOVE_MS / 2)) },
                label = "contactTab",
            ) { history ->
                val move = BoundsTransform { _, _ -> tween(MOVE_MS) }
                val avatarMove = Modifier.sharedElement(
                    rememberSharedContentState("avatar"), this@AnimatedContent, boundsTransform = move,
                )
                // The text size differs, so the name is scaled between the two.
                val nameMove = Modifier.sharedBounds(
                    rememberSharedContentState("name"), this@AnimatedContent, boundsTransform = move,
                )
                val tabsMove = Modifier.sharedElement(
                    rememberSharedContentState("tabs"), this@AnimatedContent, boundsTransform = move,
                )
                if (history) {
                    LazyColumn(Modifier.fillMaxSize()) {
                        item(key = "who") {
                            val category = categories.firstOrNull { it.holds(contact.groups) }
                            val subtitle = listOfNotNull(category?.name, contact.numbers.first().number).joinToString(" · ")
                            WhoRow(contact.name, subtitle, contact.thumbnailUri, style, face, avatarMove, nameMove)
                        }
                        item(key = "tabs") { Box(tabsMove) { tabs() } }
                        historyItems(
                            calls, period, { period = it },
                            detailed = true, showNumber = contact.numbers.size > 1,
                            notes = notes,
                            onNote = { key, date, text ->
                                draft = NoteDraft(
                                    key, date, noteTitle(context, contact.name, date), text, existed = text.isNotEmpty(),
                                )
                            },
                        )
                    }
                } else {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Avatar(
                                contact.name, contact.photoUri, 140.dp, style.ring,
                                modifier = avatarMove.glow(style.ring).clip(CircleShape).clickable { pickingAvatar = true },
                                colors = style.fill, face = face,
                            )
                            Text(
                                "Tap picture to change", color = Dim, fontSize = 12.sp,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                            Text(
                                contact.name, fontSize = 28.sp, fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp).then(nameMove),
                            )
                            if (blocked) {
                                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Ban, contentDescription = null, Modifier.padding(end = 6.dp).size(14.dp), tint = Red)
                                    Text("Blocked", color = Red, fontSize = 13.sp)
                                }
                            }
                        }

                        Box(tabsMove) { tabs() }
                        Spacer(Modifier.height(12.dp))

                        val shape = RoundedCornerShape(24.dp)
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(Glass)
                                .border(1.dp, GlassEdge, shape)
                                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp, top = 2.dp),
                        ) {
                            contact.numbers.forEach { NumberLine(it, onContactPage = true, onCall = onCall) }
                        }

                        // A note written here is filed under the default number.
                        val noteKey = contact.numbers.sortedByDescending { it.isDefault }
                            .map { ContactBook.numberKey(it.number) }
                            .firstOrNull { it.isNotEmpty() }
                        if (noteKey != null) {
                            ContactNotes(
                                notes,
                                onAdd = {
                                    val now = System.currentTimeMillis()
                                    draft = NoteDraft(
                                        noteKey, now, noteTitle(context, contact.name, now), "", existed = false,
                                    )
                                },
                                onOpen = { note ->
                                    draft = NoteDraft(
                                        note.numberKey, note.callDate, noteTitle(context, contact.name, note.callDate),
                                        note.text, existed = true,
                                    )
                                },
                            )
                        }

                        Text(
                            "CATEGORIES", color = Dim, fontSize = 11.sp, letterSpacing = 1.5.sp,
                            modifier = Modifier.padding(start = 6.dp, top = 20.dp, bottom = 8.dp),
                        )
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            categories.forEach { category ->
                                val member = category.holds(contact.groups)
                                FilterChip(category.name, selected = member, color = categoryStyle(category).ring) {
                                    scope.launch {
                                        if (member) {
                                            Categories.unassign(context, listOf(contact.id), category)
                                        } else if (Categories.assign(context, listOf(contact.id), category) > 0) {
                                            Toast.makeText(context, "SIM contacts can't have categories", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            }
                        }
                        Text("Tap to add or remove.", color = Dim, fontSize = 12.sp, modifier = Modifier.padding(6.dp))
                    }
                }
            }
        }
    }

    draft?.let { open ->
        NoteSheet(open, onChange = { draft = open.copy(text = it) }, onClose = { draft = null })
    }

    if (pickingAvatar) {
        AvatarPickerDialog(
            current = face,
            onPick = {
                Avatars.set(context, numbers, it)
                pickingAvatar = false
            },
            onDismiss = { pickingAvatar = false },
        )
    }

    if (confirmBlock) {
        BlockSheet(
            contact.name,
            onBlock = {
                Blocking.block(numbers)
                confirmBlock = false
            },
            onDismiss = { confirmBlock = false },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${contact.name}?") },
            text = { Text("This removes the contact from your phone and from any account it syncs with.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        if (!ContactBook.delete(context, contact)) {
                            Toast.makeText(context, "Couldn't delete this contact", Toast.LENGTH_LONG).show()
                        }
                    }
                }) { Text("Delete", color = Red) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

/** Lit red while the contact is blocked. */
@Composable
private fun BlockButton(blocked: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .size(42.dp)
            .clip(shape)
            .background(if (blocked) Red.copy(alpha = 0.15f) else Glass)
            .then(if (blocked) Modifier.border(1.dp, Red.copy(alpha = 0.47f), shape) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Ban, contentDescription = if (blocked) "Unblock" else "Block", Modifier.size(20.dp),
            tint = if (blocked) Red else Ink,
        )
    }
}
