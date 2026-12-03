package com.elkrrai.dialer.data

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.CallLog.Calls
import android.provider.ContactsContract.PhoneLookup
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Calendar
import kotlin.math.abs

/** [start] and [end] are minutes after midnight. An [end] before [start] is the next morning. */
data class QuietSettings(
    val enabled: Boolean = false,
    val start: Int = 22 * 60,
    val end: Int = 7 * 60,
    /** Calendar day numbers. A day means the quiet period that starts on it. */
    val days: Set<Int> = (Calendar.SUNDAY..Calendar.SATURDAY).toSet(),
    val favorites: Boolean = true,
    val repeatCallers: Boolean = true,
    /** Lower-cased names of the categories that can still ring. */
    val categories: Set<String> = setOf("family"),
) {
    /** From and to of the quiet period containing [now], or null outside quiet hours. */
    fun window(now: Long): LongRange? {
        if (!enabled || start == end) return null
        // The period may have started today, or yesterday evening.
        for (offset in 0 downTo -1) {
            val from = at(now, offset, start)
            if (from.get(Calendar.DAY_OF_WEEK) !in days) continue
            val to = at(now, if (end < start) offset + 1 else offset, end)
            if (now >= from.timeInMillis && now < to.timeInMillis) return from.timeInMillis..to.timeInMillis
        }
        return null
    }

    private fun at(now: Long, dayOffset: Int, minutes: Int): Calendar = Calendar.getInstance().apply {
        timeInMillis = now
        add(Calendar.DAY_OF_MONTH, dayOffset)
        set(Calendar.HOUR_OF_DAY, minutes / 60)
        set(Calendar.MINUTE, minutes % 60)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
}

/** An incoming call that arrived during quiet hours. An empty [reason] means it was silenced. */
data class ScreenedCall(val time: Long, val numberKey: String, val reason: String)

object QuietHours {
    private const val REPEAT_WINDOW = 15 * 60 * 1000L
    private const val MAX_LOG = 300

    private var preferences: SharedPreferences? = null

    private val _settings = MutableStateFlow(QuietSettings())
    val settings: StateFlow<QuietSettings> = _settings.asStateFlow()

    private val _log = MutableStateFlow(emptyList<ScreenedCall>())

    /** Newest first. */
    val log: StateFlow<List<ScreenedCall>> = _log.asStateFlow()

    fun init(context: Context) {
        if (preferences != null) return
        val saved = context.applicationContext.getSharedPreferences("quiet", Context.MODE_PRIVATE)
        preferences = saved
        val defaults = QuietSettings()
        _settings.value = QuietSettings(
            enabled = saved.getBoolean("enabled", defaults.enabled),
            start = saved.getInt("start", defaults.start),
            end = saved.getInt("end", defaults.end),
            days = saved.getStringSet("days", null)?.mapNotNull { it.toIntOrNull() }?.toSet() ?: defaults.days,
            favorites = saved.getBoolean("favorites", defaults.favorites),
            repeatCallers = saved.getBoolean("repeatCallers", defaults.repeatCallers),
            categories = saved.getStringSet("categories", null)?.toSet() ?: defaults.categories,
        )
        _log.value = saved.getString("log", "").orEmpty().lineSequence().mapNotNull { line ->
            val parts = line.split('|', limit = 3)
            val time = parts.firstOrNull()?.toLongOrNull()
            if (parts.size == 3 && time != null) ScreenedCall(time, parts[1], parts[2]) else null
        }.toList()
    }

    fun update(settings: QuietSettings) {
        _settings.value = settings
        preferences?.edit()?.apply {
            putBoolean("enabled", settings.enabled)
            putInt("start", settings.start)
            putInt("end", settings.end)
            putStringSet("days", settings.days.map { it.toString() }.toSet())
            putBoolean("favorites", settings.favorites)
            putBoolean("repeatCallers", settings.repeatCallers)
            putStringSet("categories", settings.categories)
            apply()
        }
    }

    fun categoryRenamed(context: Context, from: String, to: String) {
        init(context)
        val current = _settings.value
        if (from.lowercase() in current.categories) {
            update(current.copy(categories = current.categories - from.lowercase() + to.lowercase()))
        }
    }

    /** The quiet-hours record of the call logged at [time] from [number], if there is one. */
    fun find(log: List<ScreenedCall>, number: String, time: Long): ScreenedCall? {
        val key = ContactBook.numberKey(number)
        return log.firstOrNull { it.numberKey == key && abs(it.time - time) < 30_000 }
    }

    /**
     * Whether an incoming call must not ring, and notes it for Recents. Runs while the phone is
     * starting to ring, so it is blocking and quick. Anything going wrong lets the call ring.
     */
    fun silences(context: Context, number: String, time: Long): Boolean = runCatching {
        init(context)
        val settings = _settings.value
        if (settings.window(System.currentTimeMillis()) == null) return false
        val key = ContactBook.numberKey(number)
        val reason = allowedBecause(context, settings, number, key, time)
        record(ScreenedCall(time, key, reason.orEmpty()))
        reason == null
    }.getOrDefault(false)

    /** Why this caller may ring during quiet hours, or null if they may not. */
    private fun allowedBecause(
        context: Context,
        settings: QuietSettings,
        number: String,
        key: String,
        time: Long,
    ): String? {
        val contacts = lookUp(context, number)
        if (settings.favorites && contacts.any { it.second }) return "favorite"
        if (contacts.isNotEmpty() && settings.categories.isNotEmpty()) {
            Categories.init(context)
            val memberships = Categories.membershipsNow(context)
            val groups = contacts.flatMap { memberships[it.first].orEmpty() }.toSet()
            Categories.list.value
                .firstOrNull { it.name.lowercase() in settings.categories && it.holds(groups) }
                ?.let { return it.name }
        }
        if (settings.repeatCallers && key.isNotEmpty() && calledRecently(context, key, time)) return "repeat caller"
        return null
    }

    /** Id and favorite flag of each contact with this number. */
    private fun lookUp(context: Context, number: String): List<Pair<Long, Boolean>> {
        if (number.isBlank()) return emptyList()
        val result = mutableListOf<Pair<Long, Boolean>>()
        val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        runCatching {
            context.contentResolver
                .query(uri, arrayOf(PhoneLookup.CONTACT_ID, PhoneLookup.STARRED), null, null, null)
                ?.use { cursor ->
                    while (cursor.moveToNext()) result += cursor.getLong(0) to (cursor.getInt(1) != 0)
                }
        }
        return result
    }

    private fun calledRecently(context: Context, key: String, now: Long): Boolean {
        val since = now - REPEAT_WINDOW
        // The log entry of a call that has only just ended may not be written yet.
        if (_log.value.any { it.numberKey == key && it.time in since until now }) return true
        return runCatching {
            context.contentResolver.query(
                Calls.CONTENT_URI,
                arrayOf(Calls.NUMBER),
                "${Calls.DATE} >= ? AND ${Calls.DATE} < ? AND ${Calls.TYPE} IN (?, ?, ?)",
                arrayOf(
                    since.toString(), now.toString(),
                    Calls.INCOMING_TYPE.toString(), Calls.MISSED_TYPE.toString(), Calls.REJECTED_TYPE.toString(),
                ),
                null,
            )?.use { cursor ->
                var found = false
                while (!found && cursor.moveToNext()) {
                    found = ContactBook.numberKey(cursor.getString(0).orEmpty()) == key
                }
                found
            } ?: false
        }.getOrDefault(false)
    }

    private fun record(call: ScreenedCall) {
        val log = (listOf(call) + _log.value).take(MAX_LOG)
        _log.value = log
        preferences?.edit()
            ?.putString("log", log.joinToString("\n") { "${it.time}|${it.numberKey}|${it.reason}" })
            ?.apply()
    }
}
