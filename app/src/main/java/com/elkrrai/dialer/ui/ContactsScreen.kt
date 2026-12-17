package com.elkrrai.dialer.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.TextUnit
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elkrrai.dialer.data.CallHistory
import com.elkrrai.dialer.data.Categories
import com.elkrrai.dialer.data.Category
import com.elkrrai.dialer.data.Contact
import com.elkrrai.dialer.data.ContactBook
import com.elkrrai.dialer.data.PhoneNumber
import kotlinx.coroutines.launch

sealed interface BookState {
    data object Loading : BookState
    data object NoAccess : BookState
    data class Loaded(val contacts: List<Contact>) : BookState
}

/** The address book, reloaded when contacts change or the screen resumes. */
@Composable
fun rememberContactBook(refreshKey: Int): BookState {
    val context = LocalContext.current
    var changes by remember { mutableIntStateOf(0) }
    DisposableEffect(refreshKey) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                changes++
            }
        }
        runCatching {
            context.contentResolver.registerContentObserver(ContactsContract.AUTHORITY_URI, true, observer)
        }
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    val last = ContactBook.cached?.let { BookState.Loaded(it) } ?: BookState.Loading
    val book by produceState<BookState>(last, refreshKey, changes) {
        value = ContactBook.load(context)?.let { BookState.Loaded(it) } ?: BookState.NoAccess
    }
    return book
}

private const val ALL = "All"
private const val MOST_CALLED = "MOST CALLED"

@Composable
fun ContactsScreen(refreshKey: Int, onCall: (String) -> Unit, onOpenContact: (Long) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val book = rememberContactBook(refreshKey)
    val categories by Categories.list.collectAsState()

    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(ALL) }
    var openId by rememberSaveable { mutableLongStateOf(-1L) }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    var assigning by remember { mutableStateOf(false) }
    var managing by remember { mutableStateOf(false) }

    fun stopSelecting() {
        selecting = false
        selected = emptySet()
        assigning = false
    }
    BackHandler(enabled = selecting) { stopSelecting() }

    val contacts = (book as? BookState.Loaded)?.contacts.orEmpty()
    // A renamed or removed category leaves its chip behind; fall back to everyone.
    val activeFilter = filter.takeIf { f -> categories.any { it.name == f } } ?: ALL
    val inFilter = contacts.filter { activeFilter == ALL || activeFilter.lowercase() in it.groups }
    val history by CallHistory.version.collectAsState()
    val numberCounts by produceState(CallHistory.cachedCallCounts, refreshKey, history) {
        value = CallHistory.callCounts(context)
    }
    val calls = remember(contacts, numberCounts) {
        contacts.associate { contact ->
            val keys = contact.numbers.map { ContactBook.numberKey(it.number) }.distinct()
            contact.id to keys.sumOf { numberCounts?.get(it) ?: 0 }
        }
    }
    // Most called first. The sort is stable, so equal counts stay in the book's alphabetical order.
    val shown = inFilter.filter { it.matches(query) }.sortedByDescending { calls[it.id] ?: 0 }
    fun sectionOf(contact: Contact) = if ((calls[contact.id] ?: 0) > 0) MOST_CALLED else contact.section

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (selecting) "${selected.size} selected" else "Contacts",
                fontSize = if (selecting) 22.sp else 30.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
            )
            if (selecting) {
                IconSquare(Icons.Close, "Stop selecting") { stopSelecting() }
            } else {
                IconSquare(Icons.Tag, "Edit categories") { managing = true }
                IconSquare(Icons.Select, "Select contacts") { selecting = true }
                IconSquare(Icons.Plus, "Add contact") { addNewContact(context) }
            }
        }
        val counted = if (inFilter.size == 1) "1 contact" else "${inFilter.size} contacts"
        SearchField(query, { query = it }, "Search $counted", Modifier.padding(top = 8.dp))
        Row(
            Modifier.padding(vertical = 10.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(ALL, selected = activeFilter == ALL) { filter = ALL }
            categories.forEach { category ->
                FilterChip(
                    category.name, selected = activeFilter == category.name,
                    color = categoryStyle(category).ring,
                ) { filter = category.name }
            }
        }

        Row(Modifier.weight(1f).fillMaxWidth()) {
            when {
                book is BookState.NoAccess -> Hint("Allow the Contacts permission to see your contacts.")
                // Drawn only once the order is known, or the list would open scrolled away from the top.
                numberCounts == null -> Unit
                book is BookState.Loaded && shown.isEmpty() ->
                    Hint(if (query.isEmpty()) "No contacts here yet." else "No matches.")

                else -> {
                    val listState = rememberLazyListState()
                    // Position of each letter heading, counting the headings themselves.
                    val headings = LinkedHashMap<String, Int>()
                    shown.forEachIndexed { index, contact ->
                        val heading = sectionOf(contact)
                        if (heading !in headings) headings[heading] = index + headings.size
                    }
                    LazyColumn(Modifier.weight(1f).fillMaxHeight(), state = listState) {
                        var section = ""
                        shown.forEach { contact ->
                            if (sectionOf(contact) != section) {
                                section = sectionOf(contact)
                                val heading = section
                                item(key = "section-$heading") {
                                    Text(
                                        heading, color = Dim, fontSize = 11.sp,
                                        modifier = Modifier.padding(start = 8.dp, top = 10.dp, bottom = 2.dp),
                                    )
                                }
                            }
                            item(key = contact.id) {
                                ContactRow(
                                    contact = contact,
                                    categories = categories.filter { it.holds(contact.groups) },
                                    // Under one category, every row would repeat its name.
                                    showSubtitle = activeFilter == ALL,
                                    open = !selecting && openId == contact.id,
                                    selecting = selecting,
                                    selected = contact.id in selected,
                                    onTap = {
                                        if (selecting) {
                                            selected =
                                                if (contact.id in selected) selected - contact.id
                                                else selected + contact.id
                                        } else {
                                            openId = if (openId == contact.id) -1L else contact.id
                                        }
                                    },
                                    onLongPress = {
                                        selecting = true
                                        selected = selected + contact.id
                                    },
                                    onSwipe = {
                                        // With several numbers and no default, let the user pick.
                                        val number = contact.mainNumber
                                        if (number != null) onCall(number) else openId = contact.id
                                    },
                                    onCall = onCall,
                                    onInfo = { onOpenContact(contact.id) },
                                )
                            }
                        }
                    }
                    LetterRail(headings.keys.filter { it != MOST_CALLED }) { letter ->
                        headings[letter]?.let { scope.launch { listState.scrollToItem(it) } }
                    }
                }
            }
        }

        if (selecting && selected.isNotEmpty()) {
            PillButton(
                "Set category", { assigning = true },
                modifier = Modifier.padding(bottom = 8.dp),
                icon = Icons.Tag, brush = GoBrush, contentColor = OnBright,
            )
        }
    }

    if (assigning) {
        val ids = selected
        AssignDialog(
            count = ids.size,
            onAdd = { category ->
                stopSelecting()
                scope.launch {
                    val failed = Categories.assign(context, ids, category)
                    if (failed > 0) {
                        Toast.makeText(
                            context,
                            "$failed couldn't be added. SIM contacts can't have categories.",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            },
            onRemove = { category ->
                stopSelecting()
                scope.launch { Categories.unassign(context, ids, category) }
            },
            onDismiss = { assigning = false },
        )
    }
    if (managing) ManageCategoriesDialog { managing = false }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContactRow(
    contact: Contact,
    categories: List<Category>,
    showSubtitle: Boolean,
    open: Boolean,
    selecting: Boolean,
    selected: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onSwipe: () -> Unit,
    onCall: (String) -> Unit,
    onInfo: () -> Unit,
) {
    val context = LocalContext.current
    val style = categoryStyle(categories.firstOrNull())
    val shape = RoundedCornerShape(24.dp)

    SwipeToCall(enabled = !selecting, onCall = onSwipe) { swiping ->
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(
                    when {
                        swiping -> Color(0xFF12162B)
                        open || selected -> Glass
                        else -> Color.Transparent
                    }
                )
                .then(if (open || selected) Modifier.border(1.dp, Cyan.copy(alpha = 0.35f), shape) else Modifier)
                .combinedClickable(onClick = onTap, onLongClick = onLongPress)
                .animateContentSize()
                .padding(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(
                    contact.name, contact.thumbnailUri, 54.dp, style.ring,
                    colors = style.fill, face = faceFor(contact.numbers.map { it.number }),
                )
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(
                        contact.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (showSubtitle) {
                        // Without a category the number is more useful than an empty line.
                        Text(
                            categories.joinToString(" · ") { it.name }.ifEmpty { contact.numbers.first().number },
                            color = style.ring, fontSize = 13.sp, maxLines = 1,
                        )
                    }
                }
                if (selecting) {
                    Icon(
                        Icons.Select,
                        contentDescription = if (selected) "Selected" else "Not selected",
                        Modifier.size(24.dp),
                        tint = if (selected) Cyan else Dim.copy(alpha = 0.35f),
                    )
                }
            }
            if (open) {
                val single = contact.numbers.singleOrNull()
                if (single != null) {
                    CopyableNumber(single.number, Modifier.padding(start = 60.dp))
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Action("Call", Icons.Phone, { onCall(single.number) }, Modifier.weight(1.4f), primary = true)
                        Action("Text", Icons.Message, { sendText(context, single.number) }, Modifier.weight(1f))
                        Action("Info", Icons.User, onInfo, Modifier.weight(1f))
                    }
                } else {
                    contact.numbers.forEach { NumberLine(it, onCall = onCall) }
                    Action("Info", Icons.User, onInfo, Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            }
        }
    }
}

/**
 * "+20 10…" the way it is dialled at home, "010…". Only for show: calls and messages use the
 * number as it is saved.
 */
private fun homeForm(number: String): String {
    val compact = number.filterNot { it == ' ' || it == '-' }
    return if (compact.startsWith("+20")) "0" + compact.drop(3).removePrefix("0") else number
}

/**
 * A number with its own call and text buttons. The contact page also offers WhatsApp, drops the
 * country code and leaves out the "Mobile" that nearly every number would say.
 */
@Composable
fun NumberLine(phone: PhoneNumber, onContactPage: Boolean = false, onCall: (String) -> Unit) {
    val context = LocalContext.current
    val mobile = ContactsContract.CommonDataKinds.Phone
        .getTypeLabel(context.resources, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE, "")
        .toString()
    val detail = listOfNotNull(
        phone.label.takeUnless { onContactPage && it == mobile },
        "default".takeIf { phone.isDefault },
    ).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            CopyableNumber(
                phone.number, shown = if (onContactPage) homeForm(phone.number) else phone.number,
                color = Ink, size = 15.sp,
            )
            if (detail.isNotEmpty()) Text(detail, color = Dim, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp))
        }
        if (onContactPage) WhatsAppSquare(phone.number)
        IconSquare(Icons.Message, "Text ${phone.number}") { sendText(context, phone.number) }
        IconSquare(Icons.Phone, "Call ${phone.number}", selected = true) { onCall(phone.number) }
    }
}

/** A number that is copied by tapping it, in the form it is dialled at home. */
@Composable
fun CopyableNumber(
    number: String,
    modifier: Modifier = Modifier,
    shown: String = number,
    color: Color = Dim,
    size: TextUnit = 13.sp,
) {
    val context = LocalContext.current
    Row(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = "Copy number") {
                val copy = homeForm(number).filter { it.isDigit() || it in "+*#" }
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                runCatching { clipboard.setPrimaryClip(ClipData.newPlainText("Phone number", copy)) }
                    .onSuccess { Toast.makeText(context, "Number copied", Toast.LENGTH_SHORT).show() }
                    .onFailure { Toast.makeText(context, "Couldn't copy the number", Toast.LENGTH_SHORT).show() }
            }
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(shown, color = color, fontSize = size, modifier = Modifier.weight(1f, fill = false))
        Icon(Icons.Copy, contentDescription = null, Modifier.padding(start = 6.dp).size(14.dp), tint = Dim)
    }
}

/** Letters down the side. Tap or drag to jump. */
@Composable
private fun LetterRail(letters: List<String>, onPick: (String) -> Unit) {
    if (letters.size < 2) return
    val pick by rememberUpdatedState(onPick)
    BoxWithConstraints(Modifier.width(20.dp).fillMaxHeight()) {
        // Show every nth letter when they don't all fit; touching still reaches each one.
        val room = (maxHeight / 15.dp).toInt().coerceAtLeast(1)
        val step = (letters.size + room - 1) / room
        fun letterAt(y: Float, height: Int) =
            letters[(y / height * letters.size).toInt().coerceIn(0, letters.lastIndex)]
        Column(
            Modifier
                .fillMaxSize()
                .pointerInput(letters) { detectTapGestures { pick(letterAt(it.y, size.height)) } }
                .pointerInput(letters) {
                    detectVerticalDragGestures { change, _ -> pick(letterAt(change.position.y, size.height)) }
                },
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            letters.filterIndexed { index, _ -> index % step == 0 }.forEach {
                Text(it, color = Dim, fontSize = 10.sp)
            }
        }
    }
}

/** Creating and editing contacts is left to the phone's contact editor. */
private fun addNewContact(context: Context) {
    openIntent(
        context,
        Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)
            .putExtra("finishActivityOnSaveCompleted", true),
    )
}
