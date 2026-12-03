package com.elkrrai.dialer.data

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog.Calls
import android.telecom.TelecomManager
import android.text.format.DateUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class CallKind { INCOMING, OUTGOING, MISSED, DECLINED, BLOCKED, VOICEMAIL }

/** One Recents row: consecutive calls with the same number and kind on the same day. */
data class RecentCall(
    /** Call log id of the newest call in the group. */
    val id: Long,
    val number: String,
    val kind: CallKind,
    val time: Long,
    val durationSec: Long,
    val count: Int,
    /** Missed calls in the group that haven't been seen yet. */
    val unseen: Int,
    /** Name the call log itself remembers, shown until the contacts have been read. */
    val loggedName: String?,
    /** "Today", "Yesterday" or the date, worked out once while loading. */
    val day: String,
)

object RecentCalls {
    private const val MAX_ENTRIES = 500

    /** The last result, so the list can be drawn at once while it reloads. */
    @Volatile
    var cached: List<RecentCall>? = null
        private set

    /** Newest first, or null if call log access isn't granted. */
    suspend fun load(context: Context): List<RecentCall>? = withContext(Dispatchers.IO) {
        if (context.checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
            cached = null
            return@withContext null
        }
        Blocking.init(context)
        val rejected = Blocking.log.value
        val rows = mutableListOf<RecentCall>()
        context.contentResolver.query(
            Calls.CONTENT_URI,
            arrayOf(
                Calls._ID, Calls.NUMBER, Calls.TYPE, Calls.DATE, Calls.DURATION, Calls.NEW, Calls.CACHED_NAME,
            ),
            null, null,
            "${Calls.DATE} DESC",
        )?.use { cursor ->
            val dateFormat = SimpleDateFormat("EEE, d MMM", Locale.US)
            var read = 0
            while (read++ < MAX_ENTRIES && cursor.moveToNext()) {
                val number = cursor.getString(1).orEmpty()
                val time = cursor.getLong(3)
                // Some phones log a call we rejected as missed.
                val kind = kindOf(cursor.getInt(2)).let {
                    if (it != CallKind.OUTGOING && it != CallKind.VOICEMAIL &&
                        Blocking.wasRejected(rejected, number, time)
                    ) CallKind.BLOCKED else it
                }
                val unseen = if (kind == CallKind.MISSED && cursor.getInt(5) == 1) 1 else 0
                val last = rows.lastOrNull()
                if (last != null && last.number == number && last.kind == kind && sameDay(last.time, time)) {
                    rows[rows.lastIndex] = last.copy(count = last.count + 1, unseen = last.unseen + unseen)
                } else {
                    rows += RecentCall(
                        id = cursor.getLong(0),
                        number = number,
                        kind = kind,
                        time = time,
                        durationSec = cursor.getLong(4),
                        count = 1,
                        unseen = unseen,
                        loggedName = cursor.getString(6)?.takeIf { it.isNotBlank() },
                        day = when {
                            DateUtils.isToday(time) -> "Today"
                            DateUtils.isToday(time + DateUtils.DAY_IN_MILLIS) -> "Yesterday"
                            else -> dateFormat.format(Date(time))
                        },
                    )
                }
            }
        }
        rows.also { cached = it }
    }

    /** Clears the new-missed-call markers and the system's missed call notification. */
    fun markMissedSeen(context: Context) {
        // Either call fails without the permission or the default-app role; there is nothing to clear then.
        runCatching {
            val values = ContentValues().apply {
                put(Calls.NEW, 0)
                put(Calls.IS_READ, 1)
            }
            context.contentResolver.update(
                Calls.CONTENT_URI, values,
                "${Calls.TYPE} = ? AND ${Calls.NEW} = 1", arrayOf(Calls.MISSED_TYPE.toString()),
            )
        }
        runCatching {
            context.getSystemService(TelecomManager::class.java).cancelMissedCallsNotification()
        }
    }

    private fun kindOf(type: Int): CallKind = when (type) {
        Calls.OUTGOING_TYPE -> CallKind.OUTGOING
        Calls.MISSED_TYPE -> CallKind.MISSED
        Calls.REJECTED_TYPE -> CallKind.DECLINED
        Calls.BLOCKED_TYPE -> CallKind.BLOCKED
        Calls.VOICEMAIL_TYPE -> CallKind.VOICEMAIL
        else -> CallKind.INCOMING
    }

    private fun sameDay(a: Long, b: Long): Boolean = localDay(a) == localDay(b)

    private fun localDay(time: Long): Long =
        (time + TimeZone.getDefault().getOffset(time)) / DateUtils.DAY_IN_MILLIS
}
