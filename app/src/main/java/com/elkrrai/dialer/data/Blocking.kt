package com.elkrrai.dialer.data

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.CallLog.Calls
import android.provider.ContactsContract.PhoneLookup
import android.telephony.PhoneNumberUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

/** A number the user blocked, saved by [ContactBook.numberKey] and shown as [number]. */
data class BlockedNumber(val key: String, val number: String, val since: Long)

data class BlockSettings(
    /** Latest blocked first. */
    val numbers: List<BlockedNumber> = emptyList(),
    /** Also block callers who hide their number. */
    val hidden: Boolean = false,
    /** Also block every number that isn't in the contacts. */
    val unknown: Boolean = false,
) {
    fun holds(number: String): Boolean {
        val key = ContactBook.numberKey(number)
        return key.isNotEmpty() && numbers.any { it.key == key }
    }
}

/** An incoming call that was rejected, kept so Recents can say so. */
data class RejectedCall(val time: Long, val numberKey: String)

object Blocking {
    private const val MAX_LOG = 1000
    private const val EMERGENCY_PAUSE = 60 * 60 * 1000L

    private var preferences: SharedPreferences? = null

    private val _settings = MutableStateFlow(BlockSettings())
    val settings: StateFlow<BlockSettings> = _settings.asStateFlow()

    private val _log = MutableStateFlow(emptyList<RejectedCall>())

    /** Newest first. */
    val log: StateFlow<List<RejectedCall>> = _log.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (preferences != null) return
        val saved = context.applicationContext.getSharedPreferences("blocking", Context.MODE_PRIVATE)
        preferences = saved
        _settings.value = BlockSettings(
            numbers = saved.getString("numbers", "").orEmpty().lineSequence().mapNotNull { line ->
                val parts = line.split('|', limit = 3)
                val since = parts.getOrNull(1)?.toLongOrNull()
                if (parts.size == 3 && since != null) BlockedNumber(parts[0], parts[2], since) else null
            }.toList(),
            hidden = saved.getBoolean("hidden", false),
            unknown = saved.getBoolean("unknown", false),
        )
        _log.value = saved.getString("log", "").orEmpty().lineSequence().mapNotNull { line ->
            val parts = line.split('|', limit = 2)
            val time = parts.firstOrNull()?.toLongOrNull()
            if (parts.size == 2 && time != null) RejectedCall(time, parts[1]) else null
        }.toList()
    }

    fun block(numbers: List<String>) {
        val now = System.currentTimeMillis()
        val added = numbers
            .map { BlockedNumber(ContactBook.numberKey(it), it, now) }
            .filter { it.key.isNotEmpty() }
            .distinctBy { it.key }
        val keys = added.map { it.key }.toSet()
        val current = _settings.value
        update(current.copy(numbers = added + current.numbers.filter { it.key !in keys }))
    }

    fun unblock(numbers: List<String>) {
        val keys = numbers.map { ContactBook.numberKey(it) }.toSet()
        val current = _settings.value
        update(current.copy(numbers = current.numbers.filter { it.key !in keys }))
    }

    fun update(settings: BlockSettings) {
        _settings.value = settings
        preferences?.edit()?.apply {
            putString("numbers", settings.numbers.joinToString("\n") { "${it.key}|${it.since}|${it.number}" })
            putBoolean("hidden", settings.hidden)
            putBoolean("unknown", settings.unknown)
            apply()
        }
    }

    /** Whether the call logged at [time] from [number] is one that was rejected. */
    fun wasRejected(log: List<RejectedCall>, number: String, time: Long): Boolean {
        val key = ContactBook.numberKey(number)
        return log.any { it.numberKey == key && abs(it.time - time) < 30_000 }
    }

    /**
     * Whether an incoming call must be rejected, and notes it for Recents if so. An empty
     * [number] is a hidden one. Runs before the phone rings, so it is blocking and quick.
     * Anything going wrong lets the call through.
     */
    fun rejects(context: Context, number: String, time: Long): Boolean = runCatching {
        init(context)
        val settings = _settings.value
        // The two broad rules step aside after an emergency call, so that a call back gets through.
        val reject = when {
            number.isEmpty() -> settings.hidden && !calledEmergencyRecently(context)
            settings.holds(number) -> true
            settings.unknown -> !isContact(context, number) && !calledEmergencyRecently(context)
            else -> false
        }
        if (reject) record(RejectedCall(time, ContactBook.numberKey(number)))
        reject
    }.getOrDefault(false)

    /** True when it can't be told, so that a contact is never rejected as a stranger. */
    private fun isContact(context: Context, number: String): Boolean = runCatching {
        val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        context.contentResolver.query(uri, arrayOf(PhoneLookup.CONTACT_ID), null, null, null)
            ?.use { it.count > 0 } ?: true
    }.getOrDefault(true)

    @Suppress("DEPRECATION") // The replacement needs a newer Android than this app supports.
    private fun calledEmergencyRecently(context: Context): Boolean = runCatching {
        context.contentResolver.query(
            Calls.CONTENT_URI,
            arrayOf(Calls.NUMBER),
            "${Calls.DATE} >= ? AND ${Calls.TYPE} = ?",
            arrayOf((System.currentTimeMillis() - EMERGENCY_PAUSE).toString(), Calls.OUTGOING_TYPE.toString()),
            null,
        )?.use { cursor ->
            var found = false
            while (!found && cursor.moveToNext()) {
                found = PhoneNumberUtils.isEmergencyNumber(cursor.getString(0).orEmpty())
            }
            found
        } ?: false
    }.getOrDefault(false)

    private fun record(call: RejectedCall) {
        val log = (listOf(call) + _log.value).take(MAX_LOG)
        _log.value = log
        preferences?.edit()
            ?.putString("log", log.joinToString("\n") { "${it.time}|${it.numberKey}" })
            ?.apply()
    }
}
