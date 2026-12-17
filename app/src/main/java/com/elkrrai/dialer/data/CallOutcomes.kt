package com.elkrrai.dialer.data

import android.content.Context
import android.content.SharedPreferences
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Why a call nobody answered ended. The call log itself only knows it wasn't answered. */
enum class Outcome(val word: String) {
    DECLINED("declined"),
    BUSY("busy"),
    CANCELLED("cancelled"),
    FAILED("failed"),
}

data class LoggedOutcome(val time: Long, val numberKey: String, val outcome: Outcome)

/** What the phone said about each unanswered call, kept here so Recents can show it. */
object CallOutcomes {
    private const val MAX_LOG = 300
    private const val MATCH_WINDOW = 60_000L

    private var preferences: SharedPreferences? = null
    private val _log = MutableStateFlow(emptyList<LoggedOutcome>())

    /** Newest first. */
    val log: StateFlow<List<LoggedOutcome>> = _log.asStateFlow()

    fun init(context: Context) {
        if (preferences != null) return
        val saved = context.applicationContext.getSharedPreferences("outcomes", Context.MODE_PRIVATE)
        preferences = saved
        _log.value = saved.getString("log", "").orEmpty().lineSequence().mapNotNull { line ->
            val parts = line.split('|', limit = 3)
            val time = parts.firstOrNull()?.toLongOrNull()
            val outcome = parts.getOrNull(2)?.let { name -> Outcome.entries.firstOrNull { it.name == name } }
            if (parts.size == 3 && time != null && outcome != null) LoggedOutcome(time, parts[1], outcome) else null
        }.toList()
    }

    fun record(context: Context, number: String, time: Long, outcome: Outcome) {
        init(context)
        val log = (listOf(LoggedOutcome(time, ContactBook.numberKey(number), outcome)) + _log.value).take(MAX_LOG)
        _log.value = log
        preferences?.edit()
            ?.putString("log", log.joinToString("\n") { "${it.time}|${it.numberKey}|${it.outcome.name}" })
            ?.apply()
    }

    /** The outcome of the call logged at [time] from [number], if one was kept. */
    fun find(log: List<LoggedOutcome>, number: String, time: Long): Outcome? {
        val key = ContactBook.numberKey(number)
        return log
            .filter { it.numberKey == key && abs(it.time - time) < MATCH_WINDOW }
            .minByOrNull { abs(it.time - time) }
            ?.outcome
    }
}
