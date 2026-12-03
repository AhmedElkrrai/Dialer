package com.elkrrai.dialer.data

import android.content.Context
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.elkrrai.dialer.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AvatarGroup(val label: String) { YOUNG_MEN("Young"), OLD_MEN("Old"), WOMEN("Women"), KIDS("Kids") }

/** One cartoon picture. [id] is what gets saved, so it must never be reused for another picture. */
class Face(val id: Int, @param:DrawableRes val res: Int, val group: AvatarGroup)

/**
 * The cartoon avatar of each contact, kept inside Dialer only. Choices are saved by phone number,
 * which survives renaming and relinking a contact. Contacts sharing a number share the avatar.
 */
object Avatars {
    /** The saved choice "no avatar": show the contact's photo or initial. */
    const val NONE = 0

    val all: List<Face> = listOf(
        young(1, R.drawable.avatar_01), young(2, R.drawable.avatar_02), young(3, R.drawable.avatar_03),
        young(11, R.drawable.avatar_11), young(12, R.drawable.avatar_12), young(13, R.drawable.avatar_13),
        young(14, R.drawable.avatar_14), young(15,R.drawable.avatar_15), young(16, R.drawable.avatar_16), young(17, R.drawable.avatar_17),
        young(18, R.drawable.avatar_18), young(19, R.drawable.avatar_19), young(20, R.drawable.avatar_20),
        young(21, R.drawable.avatar_21), young(22, R.drawable.avatar_22), young(23, R.drawable.avatar_23),
        young(24, R.drawable.avatar_24), young(25, R.drawable.avatar_25), young(26, R.drawable.avatar_26),
        young(27, R.drawable.avatar_27),
        // Men in their fifties first, then the elderly.
        older(44, R.drawable.avatar_44), older(45, R.drawable.avatar_45), older(46, R.drawable.avatar_46),
        older(47, R.drawable.avatar_47), older(48, R.drawable.avatar_48), older(49, R.drawable.avatar_49),
        older(50, R.drawable.avatar_50), older(51, R.drawable.avatar_51), older(4, R.drawable.avatar_04),
        older(28, R.drawable.avatar_28), older(29, R.drawable.avatar_29), older(30, R.drawable.avatar_30),
        woman(6, R.drawable.avatar_06), woman(31, R.drawable.avatar_31), woman(32, R.drawable.avatar_32),
        woman(33, R.drawable.avatar_33), woman(34, R.drawable.avatar_34), woman(35, R.drawable.avatar_35),
        woman(36, R.drawable.avatar_36), woman(37, R.drawable.avatar_37), woman(38, R.drawable.avatar_38),
        woman(39, R.drawable.avatar_39), woman(40, R.drawable.avatar_40), woman(41, R.drawable.avatar_41),
        woman(42, R.drawable.avatar_42), woman(43, R.drawable.avatar_43),
        woman(5, R.drawable.avatar_05),woman(7, R.drawable.avatar_07), woman(8, R.drawable.avatar_08),
        woman(52, R.drawable.avatar_52), woman(53, R.drawable.avatar_53), woman(54, R.drawable.avatar_54),
        woman(55, R.drawable.avatar_55), woman(56, R.drawable.avatar_56), woman(57, R.drawable.avatar_57),
        woman(58, R.drawable.avatar_58), woman(59, R.drawable.avatar_59), woman(60, R.drawable.avatar_60),
        woman(61, R.drawable.avatar_61),
        Face(9, R.drawable.avatar_09, AvatarGroup.KIDS),
        Face(10, R.drawable.avatar_10, AvatarGroup.KIDS),
    )

    private val byId = all.associateBy { it.id }

    /** What a contact with no choice yet is given one of. */
    private val randomPool = all.filter { it.group == AvatarGroup.YOUNG_MEN }

    private fun young(id: Int, @DrawableRes res: Int) = Face(id, res, AvatarGroup.YOUNG_MEN)

    private fun woman(id: Int, @DrawableRes res: Int) = Face(id, res, AvatarGroup.WOMEN)

    private fun older(id: Int, @DrawableRes res: Int) = Face(id, res, AvatarGroup.OLD_MEN)

    private var preferences: SharedPreferences? = null

    private val _choices = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** Avatar id by [ContactBook.numberKey]. */
    val choices: StateFlow<Map<String, Int>> = _choices.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (preferences != null) return
        val saved = context.applicationContext.getSharedPreferences("avatars", Context.MODE_PRIVATE)
        preferences = saved
        _choices.value = saved.all.mapNotNull { (key, value) -> (value as? Int)?.let { key to it } }.toMap()
    }

    fun face(id: Int): Face? = byId[id]

    /** The saved choice for a contact with these numbers, or [NONE]. */
    fun of(choices: Map<String, Int>, numbers: List<String>): Int =
        numbers.firstNotNullOfOrNull { choices[ContactBook.numberKey(it)] } ?: NONE

    /**
     * Gives every contact that has no choice yet a random young man, and copies a contact's
     * choice to numbers added since. A choice already saved is never changed.
     */
    @Synchronized
    fun assignMissing(context: Context, contacts: List<Contact>) {
        init(context)
        val result = HashMap(_choices.value)
        val added = HashMap<String, Int>()
        contacts.forEach { contact ->
            val keys = contact.numbers.map { ContactBook.numberKey(it.number) }.filter { it.isNotEmpty() }
            if (keys.all { it in result }) return@forEach
            val id = keys.firstNotNullOfOrNull { result[it] } ?: randomPool.random().id
            keys.forEach { key ->
                if (key !in result) {
                    result[key] = id
                    added[key] = id
                }
            }
        }
        save(result, added)
    }

    /** Sets the choice for all of a contact's numbers. */
    @Synchronized
    fun set(context: Context, numbers: List<String>, id: Int) {
        init(context)
        val changed = numbers.map { ContactBook.numberKey(it) }.filter { it.isNotEmpty() }.associateWith { id }
        save(_choices.value + changed, changed)
    }

    private fun save(result: Map<String, Int>, changed: Map<String, Int>) {
        if (changed.isEmpty()) return
        preferences?.edit()?.apply {
            changed.forEach { (key, id) -> putInt(key, id) }
            apply()
        }
        _choices.value = result
    }

    /** Decoded pictures, up to 8 MB. */
    private val bitmaps = object : LruCache<Int, ImageBitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: ImageBitmap): Int = value.width * value.height * 4
    }

    /** [small] decodes at half size, enough for list rows. Cheap enough for the main thread. */
    fun bitmap(context: Context, face: Face, small: Boolean): ImageBitmap {
        val key = face.id * 2 + if (small) 1 else 0
        return bitmaps.get(key) ?: BitmapFactory.decodeResource(
            context.resources,
            face.res,
            BitmapFactory.Options().apply { inSampleSize = if (small) 2 else 1 },
        ).asImageBitmap().also { bitmaps.put(key, it) }
    }
}
