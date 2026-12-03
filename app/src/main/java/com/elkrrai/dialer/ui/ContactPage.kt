package com.elkrrai.dialer.ui

import android.content.Intent
import android.provider.ContactsContract
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import com.elkrrai.dialer.data.Categories
import com.elkrrai.dialer.data.ContactBook
import kotlinx.coroutines.launch

@Composable
fun ContactPage(contactId: Long, refreshKey: Int, onBack: () -> Unit, onCall: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val categories by Categories.list.collectAsState()
    val book = rememberContactBook(refreshKey)
    var confirmDelete by remember { mutableStateOf(false) }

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
    val calls = rememberHistory(numbers)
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

        if (showHistory) {
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                item(key = "who") {
                    val category = categories.firstOrNull { it.holds(contact.groups) }
                    val subtitle = listOfNotNull(category?.name, contact.numbers.first().number).joinToString(" · ")
                    WhoRow(contact.name, subtitle, contact.thumbnailUri, style, face)
                }
                item(key = "tabs") { tabs() }
                historyItems(
                    calls, period, { period = it },
                    detailed = true, showNumber = contact.numbers.size > 1,
                )
            }
        } else {
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Avatar(
                        contact.name, contact.photoUri, 140.dp, style.ring,
                        modifier = Modifier.glow(style.ring).clip(CircleShape).clickable { pickingAvatar = true },
                        colors = style.fill, face = face,
                    )
                    Text(
                        "Tap picture to change", color = Dim, fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Text(
                        contact.name, fontSize = 28.sp, fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp),
                    )
                }

                tabs()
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
                    contact.numbers.forEach { NumberLine(it, onCall) }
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
