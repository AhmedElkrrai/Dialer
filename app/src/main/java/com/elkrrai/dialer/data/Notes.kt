package com.elkrrai.dialer.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What was written about a number. [callDate] is when its call started, or when the note was
 * written if it was added from the contact page.
 */
data class Note(val numberKey: String, val callDate: Long, val text: String)

/**
 * Notes, kept inside Dialer only and saved by [ContactBook.numberKey] and date. They have their
 * own database so that nothing here can touch the stored call history.
 */
object Notes {
    private const val TABLE = "notes"

    private class Database(context: Context) : SQLiteOpenHelper(context, "notes.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE $TABLE (number_key TEXT NOT NULL, call_date INTEGER NOT NULL, " +
                    "text TEXT NOT NULL, PRIMARY KEY (number_key, call_date))"
            )
        }

        // Any later schema change must migrate these rows: they exist nowhere else.
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    private var database: Database? = null

    /** Outlives the screen that saved, which may close right away. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _version = MutableStateFlow(0)

    /** Goes up on every change, so open screens know to reload. */
    val version: StateFlow<Int> = _version.asStateFlow()

    @Synchronized
    private fun open(context: Context): SQLiteDatabase =
        (database ?: Database(context.applicationContext).also { database = it }).writableDatabase

    /** Every note for any of these number keys, latest call first. */
    suspend fun load(context: Context, keys: List<String>): List<Note> = withContext(Dispatchers.IO) {
        if (keys.isEmpty()) return@withContext emptyList()
        val result = mutableListOf<Note>()
        runCatching {
            open(context).query(
                TABLE,
                arrayOf("number_key", "call_date", "text"),
                "number_key IN (${keys.joinToString { "?" }})",
                keys.toTypedArray(),
                null, null,
                "call_date DESC",
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    result += Note(cursor.getString(0), cursor.getLong(1), cursor.getString(2))
                }
            }
        }
        result
    }

    /** Writes the note of one call, replacing what was there. Blank text removes it. */
    fun save(context: Context, numberKey: String, callDate: Long, text: String) {
        if (numberKey.isEmpty()) return
        val app = context.applicationContext
        val trimmed = text.trim()
        scope.launch {
            runCatching {
                if (trimmed.isEmpty()) {
                    open(app).delete(TABLE, "number_key = ? AND call_date = ?", arrayOf(numberKey, callDate.toString()))
                } else {
                    val values = ContentValues().apply {
                        put("number_key", numberKey)
                        put("call_date", callDate)
                        put("text", trimmed)
                    }
                    open(app).insertWithOnConflict(TABLE, null, values, SQLiteDatabase.CONFLICT_REPLACE)
                }
                _version.update { it + 1 }
            }
        }
    }
}
