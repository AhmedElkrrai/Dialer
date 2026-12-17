package com.elkrrai.dialer.data

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.provider.CallLog.Calls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** One call as it was copied from the phone's log. [type] is a CallLog.Calls type. */
data class HistoryCall(val number: String, val type: Int, val date: Long, val durationSec: Long) {
    val outgoing: Boolean get() = type == Calls.OUTGOING_TYPE

    /** An incoming call that was picked up. */
    val incoming: Boolean get() = type == Calls.INCOMING_TYPE || type == Calls.ANSWERED_EXTERNALLY_TYPE
}

/** [missed] is every incoming call that wasn't picked up, so the three counts add up to [total]. */
data class CallStats(
    val total: Int,
    val outgoing: Int,
    val incoming: Int,
    val missed: Int,
    val noAnswer: Int,
    val talkSec: Long,
    val averageSec: Long,
    val longestSec: Long,
    /** When someone last actually talked, or null if never. */
    val lastTalked: Long?,
) {
    companion object {
        fun of(calls: List<HistoryCall>): CallStats {
            val talked = calls.filter { it.durationSec > 0 && (it.outgoing || it.incoming) }
            val talk = talked.sumOf { it.durationSec }
            val outgoing = calls.count { it.outgoing }
            val incoming = calls.count { it.incoming }
            return CallStats(
                total = calls.size,
                outgoing = outgoing,
                incoming = incoming,
                missed = calls.size - outgoing - incoming,
                noAnswer = calls.count { it.outgoing && it.durationSec == 0L },
                talkSec = talk,
                averageSec = if (talked.isEmpty()) 0 else talk / talked.size,
                longestSec = talked.maxOfOrNull { it.durationSec } ?: 0,
                lastTalked = talked.maxOfOrNull { it.date },
            )
        }
    }
}

/**
 * Dialer's own copy of the call log. The phone drops old entries; this one never does, so it
 * also keeps calls that were later deleted from the phone's log. Uninstalling erases it.
 */
object CallHistory {
    private const val TABLE = "calls"

    private class Database(context: Context) : SQLiteOpenHelper(context, "history.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE $TABLE (number TEXT NOT NULL, number_key TEXT NOT NULL, " +
                    "type INTEGER NOT NULL, date INTEGER NOT NULL, duration INTEGER NOT NULL, " +
                    "UNIQUE (number, date, type))"
            )
            db.execSQL("CREATE INDEX calls_by_number ON $TABLE (number_key, date)")
        }

        // Any later schema change must migrate these rows: they exist nowhere else.
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    private var database: Database? = null

    private val _version = MutableStateFlow(0)

    /** Goes up whenever calls are added, so open screens know to reload. */
    val version: StateFlow<Int> = _version.asStateFlow()

    @Synchronized
    private fun open(context: Context): SQLiteDatabase =
        (database ?: Database(context.applicationContext).also { database = it }).writableDatabase

    /**
     * Copies any call not yet stored. Blocking: call off the main thread. The whole log is read
     * each time, because a long call is logged after shorter calls that started later.
     */
    @Synchronized
    fun sync(context: Context) {
        if (context.checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        // A failed copy is retried by the next sync.
        runCatching {
            val db = open(context)
            var added = 0
            context.contentResolver.query(
                Calls.CONTENT_URI,
                arrayOf(Calls.NUMBER, Calls.TYPE, Calls.DATE, Calls.DURATION),
                null, null, null,
            )?.use { cursor ->
                db.beginTransaction()
                try {
                    while (cursor.moveToNext()) {
                        val number = cursor.getString(0).orEmpty()
                        val values = ContentValues().apply {
                            put("number", number)
                            put("number_key", ContactBook.numberKey(number))
                            put("type", cursor.getInt(1))
                            put("date", cursor.getLong(2))
                            put("duration", cursor.getLong(3))
                        }
                        if (db.insertWithOnConflict(TABLE, null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L) {
                            added++
                        }
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
            if (added > 0) _version.update { it + 1 }
        }
    }

    /** The last counts read, so a list sorted by them can be drawn at once. */
    @Volatile
    var cachedCallCounts: Map<String, Int>? = null
        private set

    /** How many times each number has been called from this phone, by number key. */
    suspend fun callCounts(context: Context): Map<String, Int> = withContext(Dispatchers.IO) {
        val counts = HashMap<String, Int>()
        runCatching {
            open(context).query(
                TABLE,
                arrayOf("number_key", "COUNT(*)"),
                "type = ? AND number_key != ''",
                arrayOf(Calls.OUTGOING_TYPE.toString()),
                "number_key", null, null,
            ).use { cursor ->
                while (cursor.moveToNext()) counts[cursor.getString(0)] = cursor.getInt(1)
            }
        }
        counts.also { cachedCallCounts = it }
    }

    /** Every stored call with any of these numbers, newest first. */
    suspend fun load(context: Context, numbers: List<String>): List<HistoryCall> = withContext(Dispatchers.IO) {
        val keys = numbers.map { ContactBook.numberKey(it) }.filter { it.isNotEmpty() }.distinct()
        if (keys.isEmpty()) return@withContext emptyList()
        val result = mutableListOf<HistoryCall>()
        open(context).query(
            TABLE,
            arrayOf("number", "type", "date", "duration"),
            "number_key IN (${keys.joinToString { "?" }})",
            keys.toTypedArray(),
            null, null,
            "date DESC",
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += HistoryCall(cursor.getString(0), cursor.getInt(1), cursor.getLong(2), cursor.getLong(3))
            }
        }
        result
    }
}
