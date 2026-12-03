package com.elkrrai.dialer.ui

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elkrrai.dialer.data.Categories
import com.elkrrai.dialer.data.Category
import com.elkrrai.dialer.data.Contact
import com.elkrrai.dialer.data.ContactBook
import com.elkrrai.dialer.data.Contacts
import kotlinx.coroutines.launch

/** Starred contacts as large tiles. Tapping a tile opens its actions and never calls. */
@Composable
fun FavoritesScreen(refreshKey: Int, onCall: (String) -> Unit, onOpenContact: (Long) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val book = rememberContactBook(refreshKey)
    val categories by Categories.list.collectAsState()
    var openId by remember { mutableLongStateOf(-1L) }
    var picking by remember { mutableStateOf(false) }

    val contacts = (book as? BookState.Loaded)?.contacts.orEmpty()
    val favorites = contacts.filter { it.starred }
    fun categoryOf(contact: Contact): Category? = categories.firstOrNull { it.holds(contact.groups) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Favorites", fontSize = 30.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
            )
            IconSquare(Icons.Plus, "Choose favorites") { picking = true }
        }
        when {
            book is BookState.NoAccess -> Hint("Allow the Contacts permission to see your favorites.")
            book is BookState.Loaded && favorites.isEmpty() -> Hint("Tap + to put contacts here.")
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(favorites, key = { it.id }) { contact ->
                    Tile(contact, categoryOf(contact)) { openId = contact.id }
                }
            }
        }
    }

    favorites.firstOrNull { it.id == openId }?.let { contact ->
        FavoriteDialog(
            contact = contact,
            onCall = {
                openId = -1L
                onCall(it)
            },
            onInfo = {
                openId = -1L
                onOpenContact(contact.id)
            },
            onRemove = {
                openId = -1L
                scope.launch { ContactBook.setStarred(context, contact, false) }
            },
            onDismiss = { openId = -1L },
        )
    }
    if (picking) {
        PickerDialog(
            contacts = contacts,
            onToggle = { scope.launch { ContactBook.setStarred(context, it, !it.starred) } },
            onDismiss = { picking = false },
        )
    }
}

@Composable
private fun Tile(contact: Contact, category: Category?, onClick: () -> Unit) {
    val context = LocalContext.current
    val cartoon = rememberFace(faceFor(contact.numbers.map { it.number }))
    val photo by produceState<ImageBitmap?>(null, contact.photoUri) {
        value = contact.photoUri?.let { Contacts.photo(context, it) }
    }
    val style = categoryStyle(category)
    Box(
        Modifier
            .height(164.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(Brush.linearGradient(style.fill))
            .clickable(onClick = onClick),
    ) {
        val bitmap = cartoon ?: photo
        if (bitmap != null) {
            Image(bitmap, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Text(
                contact.name.firstOrNull { it.isLetter() }?.uppercase() ?: "#",
                color = Color.White.copy(alpha = 0.18f), fontSize = 120.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.align(Alignment.TopEnd).offset(y = (-18).dp).padding(end = 6.dp),
            )
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Bg.copy(alpha = 0.85f))))
                .padding(start = 14.dp, end = 14.dp, top = 28.dp, bottom = 12.dp),
        ) {
            Text(contact.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (category != null) Text(category.name, color = style.ring, fontSize = 12.sp)
        }
    }
}

@Composable
private fun FavoriteDialog(
    contact: Contact,
    onCall: (String) -> Unit,
    onInfo: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    // A call button may appear right under the finger, so a double tap on the tile is ignored.
    val openedAt = remember { SystemClock.elapsedRealtime() }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141830),
        title = { Text(contact.name) },
        text = {
            Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                contact.numbers.forEach { phone ->
                    NumberLine(phone) { number ->
                        if (SystemClock.elapsedRealtime() - openedAt > 500) onCall(number)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onInfo) { Text("Info") } },
        dismissButton = { TextButton(onClick = onRemove) { Text("Remove from favorites", color = Dim) } },
    )
}

@Composable
private fun PickerDialog(contacts: List<Contact>, onToggle: (Contact) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val shown = contacts.filter { it.matches(query) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141830),
        title = { Text("Choose favorites") },
        text = {
            Column {
                SearchField(query, { query = it }, "Search contacts")
                LazyColumn(Modifier.heightIn(max = 320.dp).padding(top = 8.dp)) {
                    items(shown, key = { it.id }) { contact ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onToggle(contact) }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                contact.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                Icons.Star,
                                contentDescription = if (contact.starred) "Favorite" else "Not a favorite",
                                Modifier.size(22.dp),
                                tint = if (contact.starred) Amber else Dim.copy(alpha = 0.4f),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
