package com.elkrrai.dialer.data

import android.content.Context
import android.content.SharedPreferences
import com.elkrrai.dialer.call.ReminderAlarms
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** A call to return. There is one per number, saved by [ContactBook.numberKey]. */
data class Reminder(
    val key: String,
    val number: String,
    val dueAt: Long,
    /** When the call that is to be returned came in. */
    val callAt: Long,
    /** That call was declined rather than missed. */
    val declined: Boolean,
    /** Its notification has been shown. */
    val notified: Boolean = false,
)

/** Call-back reminders, kept inside Dialer only. Each one has an alarm in [ReminderAlarms]. */
object Reminders {
    private var preferences: SharedPreferences? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _list = MutableStateFlow(emptyList<Reminder>())

    /** Soonest first. */
    val list: StateFlow<List<Reminder>> = _list.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (preferences != null) return
        val saved = context.applicationContext.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        preferences = saved
        _list.value = saved.getString("list", "").orEmpty().lineSequence().mapNotNull { line ->
            val parts = line.split('|', limit = 6)
            val dueAt = parts.getOrNull(1)?.toLongOrNull()
            val callAt = parts.getOrNull(2)?.toLongOrNull()
            if (parts.size < 6 || dueAt == null || callAt == null) null
            else Reminder(parts[0], parts[5], dueAt, callAt, declined = parts[3] == "1", notified = parts[4] == "1")
        }.sortedBy { it.dueAt }.toList()
    }

    fun find(key: String): Reminder? = _list.value.firstOrNull { it.key == key }

    /** Sets the reminder for a number, replacing any it already had. */
    @Synchronized
    fun set(context: Context, number: String, dueAt: Long, callAt: Long, declined: Boolean) {
        init(context)
        val key = ContactBook.numberKey(number)
        if (key.isEmpty()) return
        val reminder = Reminder(key, number, dueAt, callAt, declined)
        save(_list.value.filter { it.key != key } + reminder)
        ReminderAlarms.dismiss(context, key)
        ReminderAlarms.schedule(context, reminder)
    }

    /** Moves an existing reminder to another time. */
    @Synchronized
    fun move(context: Context, key: String, dueAt: Long) {
        init(context)
        val old = find(key) ?: return
        set(context, old.number, dueAt, old.callAt, old.declined)
    }

    @Synchronized
    fun remove(context: Context, keys: Collection<String>) {
        init(context)
        val gone = _list.value.filter { it.key in keys }
        if (gone.isEmpty()) return
        save(_list.value - gone.toSet())
        gone.forEach {
            ReminderAlarms.cancel(context, it.key)
            ReminderAlarms.dismiss(context, it.key)
        }
    }

    @Synchronized
    fun markNotified(context: Context, key: String) {
        init(context)
        save(_list.value.map { if (it.key == key) it.copy(notified = true) else it })
    }

    /**
     * A call with [number] was answered, so there is nothing left to return, whichever of that
     * contact's numbers the reminder was for.
     */
    fun talkedTo(context: Context, number: String) {
        val app = context.applicationContext
        init(app)
        val key = ContactBook.numberKey(number)
        if (key.isEmpty() || _list.value.isEmpty()) return
        scope.launch {
            val book = runCatching {
                Categories.init(app)
                ContactBook.cached ?: ContactBook.load(app)
            }.getOrNull()
            val others = book?.let { ContactBook.byNumber(it)[key] }
                ?.numbers?.map { ContactBook.numberKey(it.number) }.orEmpty()
            remove(app, others + key)
        }
    }

    private fun save(reminders: List<Reminder>) {
        val sorted = reminders.sortedBy { it.dueAt }
        _list.value = sorted
        preferences?.edit()?.putString(
            "list",
            // The number comes last, where a stray separator can't shift the other fields.
            sorted.joinToString("\n") {
                "${it.key}|${it.dueAt}|${it.callAt}|${if (it.declined) 1 else 0}|${if (it.notified) 1 else 0}|${it.number}"
            },
        )?.apply()
    }
}
