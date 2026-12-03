package com.elkrrai.dialer.data

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale

data class PhoneNumber(val number: String, val label: String, val isDefault: Boolean)

data class Contact(
    val id: Long,
    val lookupKey: String,
    val name: String,
    val photoUri: String?,
    val thumbnailUri: String?,
    val numbers: List<PhoneNumber>,
    /** The phone's own favorite flag. */
    val starred: Boolean,
    /** Lower-cased titles of the phone's contact groups this contact is in. */
    val groups: Set<String>,
) {
    val uri: Uri get() = requireNotNull(ContactsContract.Contacts.getLookupUri(id, lookupKey))

    /** The number a swipe calls, or null when there are several and none is the default. */
    val mainNumber: String?
        get() = numbers.singleOrNull()?.number ?: numbers.firstOrNull { it.isDefault }?.number

    /** Heading this contact sits under. */
    val section: String by lazy { Search.fold(name).firstOrNull { it.isLetter() }?.uppercase() ?: "#" }

    fun matches(query: String): Boolean = Search.matches(query, name, numbers.map { it.number })
}

/** Name and number matching that ignores common Arabic spelling differences. */
object Search {
    fun fold(text: String): String = buildString {
        for (c in text.lowercase(Locale.ROOT)) {
            when (c) {
                // Short vowel marks and the stretching stroke.
                in 'ً'..'ٟ', 'ـ', 'ٰ' -> Unit
                'أ', 'إ', 'آ' -> append('ا') // alef with hamza or madda
                'ة' -> append('ه') // ta marbuta
                'ى' -> append('ي') // alef maqsura
                in '٠'..'٩' -> append('0' + (c - '٠')) // Arabic-Indic digits
                else -> append(c)
            }
        }
    }

    fun matches(query: String, name: String, numbers: List<String>): Boolean {
        val wanted = fold(query.trim())
        if (wanted.isEmpty() || fold(name).contains(wanted)) return true
        if (wanted.any { it.isLetter() }) return false
        val digits = wanted.filter { it.isDigit() }
        return digits.isNotEmpty() && numbers.any { number -> number.filter { it.isDigit() }.contains(digits) }
    }
}

object ContactBook {
    /** The last result, so lists can be drawn at once while it reloads. */
    @Volatile
    var cached: List<Contact>? = null
        private set

    /** What two spellings of a number share: "+20 100…" and "0100…" end the same way. */
    fun numberKey(number: String): String = number.filter { it.isDigit() }.takeLast(9)

    /** Contacts by [numberKey], to name many numbers without a query for each. */
    fun byNumber(contacts: List<Contact>): Map<String, Contact> {
        val result = HashMap<String, Contact>()
        contacts.forEach { contact ->
            contact.numbers.forEach {
                val key = numberKey(it.number)
                if (key.isNotEmpty()) result.getOrPut(key) { contact }
            }
        }
        return result
    }

    /** Contacts that have a phone number, sorted by name, or null without contacts access. */
    suspend fun load(context: Context): List<Contact>? = withContext(Dispatchers.IO) {
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            cached = null
            return@withContext null
        }
        val groups = Categories.memberships(context)
        val contacts = LinkedHashMap<Long, Contact>()
        context.contentResolver.query(
            Phone.CONTENT_URI,
            arrayOf(
                Phone.CONTACT_ID, Phone.LOOKUP_KEY, Phone.DISPLAY_NAME_PRIMARY, Phone.PHOTO_URI,
                Phone.PHOTO_THUMBNAIL_URI, Phone.NUMBER, Phone.TYPE, Phone.LABEL, Phone.IS_SUPER_PRIMARY,
                Phone.STARRED,
            ),
            null, null, null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val number = cursor.getString(5)?.takeIf { it.isNotBlank() } ?: continue
                val phone = PhoneNumber(
                    number = number,
                    label = Phone.getTypeLabel(context.resources, cursor.getInt(6), cursor.getString(7)).toString(),
                    isDefault = cursor.getInt(8) != 0,
                )
                val known = contacts[id]
                contacts[id] = if (known == null) {
                    Contact(
                        id = id,
                        lookupKey = cursor.getString(1).orEmpty(),
                        name = cursor.getString(2)?.takeIf { it.isNotBlank() } ?: number,
                        photoUri = cursor.getString(3),
                        thumbnailUri = cursor.getString(4),
                        numbers = listOf(phone),
                        starred = cursor.getInt(9) != 0,
                        groups = groups[id].orEmpty(),
                    )
                } else if (known.numbers.none { sameNumber(it.number, number) }) {
                    known.copy(numbers = known.numbers + phone)
                } else {
                    // Linked accounts often repeat a number. Keep one, and keep its default flag.
                    known.copy(
                        numbers = known.numbers.map {
                            if (phone.isDefault && sameNumber(it.number, number)) it.copy(isDefault = true) else it
                        }
                    )
                }
            }
        }
        val collator = Collator.getInstance()
        contacts.values.sortedWith(
            compareBy<Contact> { it.section == "#" }
                .thenBy { it.section }
                .thenBy(collator) { it.name }
        ).also {
            Avatars.assignMissing(context, it)
            cached = it
        }
    }

    /** Deletes the contact from the phone and, through sync, from its accounts. */
    suspend fun delete(context: Context, contact: Contact): Boolean = withContext(Dispatchers.IO) {
        runCatching { context.contentResolver.delete(contact.uri, null, null) > 0 }.getOrDefault(false)
    }

    suspend fun setStarred(context: Context, contact: Contact, starred: Boolean) {
        withContext(Dispatchers.IO) {
            // Fails only without the contacts permission, and then the tile simply doesn't change.
            runCatching {
                val values = ContentValues().apply { put(ContactsContract.Contacts.STARRED, if (starred) 1 else 0) }
                context.contentResolver.update(contact.uri, values, null, null)
            }
        }
    }

    private fun sameNumber(a: String, b: String): Boolean = numberKey(a) == numberKey(b)
}
