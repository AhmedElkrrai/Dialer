package com.elkrrai.dialer.data

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.PhoneLookup
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ContactInfo(val id: Long, val name: String, val number: String, val photoUri: String?)

/** Read-only contact queries. Each returns null when nothing matches or access isn't granted. */
object Contacts {
    suspend fun byNumber(context: Context, number: String): ContactInfo? {
        if (number.isBlank()) return null
        val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        return first(
            context, uri,
            PhoneLookup.CONTACT_ID, PhoneLookup.DISPLAY_NAME, PhoneLookup.NUMBER, PhoneLookup.PHOTO_URI,
        )
    }

    /** Best match for partly typed digits. */
    suspend fun suggest(context: Context, digits: String): ContactInfo? {
        if (digits.length < 2 || digits.any { it == '*' || it == '#' }) return null
        val uri = Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(digits))
        return first(context, uri, Phone.CONTACT_ID, Phone.DISPLAY_NAME, Phone.NUMBER, Phone.PHOTO_URI)
    }

    /** Decoded photos, so scrolling a list doesn't decode them again. */
    private val photos = LruCache<String, ImageBitmap>(80)

    fun cachedPhoto(photoUri: String): ImageBitmap? = photos.get(photoUri)

    suspend fun photo(context: Context, photoUri: String): ImageBitmap? =
        photos.get(photoUri) ?: withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(Uri.parse(photoUri))?.use {
                    BitmapFactory.decodeStream(it)?.asImageBitmap()
                }
            }.getOrNull()?.also { photos.put(photoUri, it) }
        }

    private suspend fun first(
        context: Context,
        uri: Uri,
        idColumn: String,
        nameColumn: String,
        numberColumn: String,
        photoColumn: String,
    ): ContactInfo? = withContext(Dispatchers.IO) {
        // runCatching covers a missing READ_CONTACTS permission.
        runCatching {
            context.contentResolver
                .query(uri, arrayOf(idColumn, nameColumn, numberColumn, photoColumn), null, null, null)
                ?.use { cursor ->
                    if (!cursor.moveToFirst()) null
                    else ContactInfo(
                        id = cursor.getLong(0),
                        name = cursor.getString(1).orEmpty(),
                        number = cursor.getString(2).orEmpty(),
                        photoUri = cursor.getString(3),
                    )
                }
        }.getOrNull()
    }
}
