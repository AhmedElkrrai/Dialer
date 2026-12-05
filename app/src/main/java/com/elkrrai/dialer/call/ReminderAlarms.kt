package com.elkrrai.dialer.call

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import androidx.compose.ui.graphics.asAndroidBitmap
import com.elkrrai.dialer.MainActivity
import com.elkrrai.dialer.R
import com.elkrrai.dialer.ReminderCallActivity
import com.elkrrai.dialer.data.Avatars
import com.elkrrai.dialer.data.Categories
import com.elkrrai.dialer.data.Contact
import com.elkrrai.dialer.data.ContactBook
import com.elkrrai.dialer.data.Contacts
import com.elkrrai.dialer.data.Notes
import com.elkrrai.dialer.data.Reminder
import com.elkrrai.dialer.data.Reminders
import java.util.Date
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking

/** The alarm and notification behind each call-back reminder, told apart by its number key. */
object ReminderAlarms {
    private const val CHANNEL = "reminders"
    private const val NOTIFICATION_ID = 2
    const val SNOOZE_MS = 60 * 60 * 1000L

    const val ACTION_DUE = "com.elkrrai.dialer.REMINDER_DUE"
    const val ACTION_LATER = "com.elkrrai.dialer.REMINDER_LATER"
    const val ACTION_DONE = "com.elkrrai.dialer.REMINDER_DONE"

    fun schedule(context: Context, reminder: Reminder) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val due = broadcast(context, ACTION_DUE, reminder.key)
        // Newer Android only gives exact alarms by special permission. Without it the reminder
        // may arrive a few minutes late, which is good enough here.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.dueAt, due)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.dueAt, due)
        }
    }

    fun cancel(context: Context, key: String) {
        context.getSystemService(AlarmManager::class.java).cancel(broadcast(context, ACTION_DUE, key))
    }

    fun dismiss(context: Context, key: String) {
        context.getSystemService(NotificationManager::class.java).cancel(key, NOTIFICATION_ID)
    }

    /**
     * Sets every alarm again, for when the system has dropped them, and shows at once any
     * reminder that came due in the meantime. Does lookups, so not for the main thread.
     */
    fun restore(context: Context) {
        Reminders.init(context)
        val now = System.currentTimeMillis()
        Reminders.list.value.forEach {
            when {
                it.dueAt > now -> schedule(context, it)
                !it.notified -> show(context, it.key)
            }
        }
    }

    /** Posts the notification of a reminder, if it still exists. Not for the main thread. */
    fun show(context: Context, key: String) {
        Reminders.init(context)
        val reminder = Reminders.find(key) ?: return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Call-back reminders", NotificationManager.IMPORTANCE_HIGH)
        )

        // Without contacts access the number stands in for the name.
        val contact = runCatching {
            Categories.init(context)
            Avatars.init(context)
            val book = ContactBook.cached ?: runBlocking { ContactBook.load(context) }
            book?.let { ContactBook.byNumber(it)[key] }
        }.getOrNull()
        val keys = contact?.numbers?.map { ContactBook.numberKey(it.number) }.orEmpty() + key
        val note = runBlocking { Notes.load(context, keys.distinct()) }.firstOrNull()

        val time = android.text.format.DateFormat.getTimeFormat(context).format(Date(reminder.callAt))
        val call = "${if (reminder.declined) "Declined" else "Missed"} call at $time"
        val text = if (note == null) call else "$call\nNote: ${note.text}"

        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(MainActivity.EXTRA_REMINDERS, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val dial = PendingIntent.getActivity(
            context, 0,
            Intent(context, ReminderCallActivity::class.java)
                .setData(address(key))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val builder = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_reminder)
            .setContentTitle("Call back ${contact?.name?.takeIf { it.isNotBlank() } ?: reminder.number}")
            .setContentText(call)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setAutoCancel(false)
            .addAction(action(context, "Call", dial))
            .addAction(action(context, "In 1 hour", broadcast(context, ACTION_LATER, key)))
            .addAction(action(context, "Done", broadcast(context, ACTION_DONE, key)))
        contact?.let { picture(context, it) }?.let { builder.setLargeIcon(round(it)) }

        manager.notify(key, NOTIFICATION_ID, builder.build())
        Reminders.markNotified(context, key)
    }

    private fun action(context: Context, label: String, intent: PendingIntent) =
        Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_reminder), label, intent).build()

    /** The data makes each reminder's PendingIntent its own; extras alone would not. */
    private fun address(key: String): Uri = Uri.fromParts("reminder", key, null)

    private fun broadcast(context: Context, action: String, key: String): PendingIntent =
        PendingIntent.getBroadcast(
            context, 0,
            Intent(context, ReminderReceiver::class.java).setAction(action).setData(address(key)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    /** The avatar the lists show: the cartoon if there is one, otherwise the photo. */
    private fun picture(context: Context, contact: Contact): Bitmap? = runCatching {
        val face = Avatars.face(Avatars.of(Avatars.choices.value, contact.numbers.map { it.number }))
        if (face != null) {
            Avatars.bitmap(context, face, small = true).asAndroidBitmap()
        } else {
            contact.photoUri?.let { uri -> runBlocking { Contacts.photo(context, uri) } }?.asAndroidBitmap()
        }
    }.getOrNull()

    private fun round(source: Bitmap): Bitmap {
        val side = minOf(source.width, source.height)
        val result = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = BitmapShader(
            Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side),
            Shader.TileMode.CLAMP,
            Shader.TileMode.CLAMP,
        )
        Canvas(result).drawCircle(side / 2f, side / 2f, side / 2f, paint)
        return result
    }
}

/** Alarms going off, the notification's quiet buttons, and restarts that drop the alarms. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val action = intent.action
        val key = intent.data?.schemeSpecificPart.orEmpty()
        val pending = goAsync()
        thread {
            try {
                Reminders.init(app)
                when (action) {
                    ReminderAlarms.ACTION_DUE -> ReminderAlarms.show(app, key)
                    ReminderAlarms.ACTION_LATER ->
                        Reminders.move(app, key, System.currentTimeMillis() + ReminderAlarms.SNOOZE_MS)
                    ReminderAlarms.ACTION_DONE -> Reminders.remove(app, listOf(key))
                    Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                        // A restart clears the notification shade, so overdue ones are shown again.
                        if (action == Intent.ACTION_BOOT_COMPLETED) {
                            Reminders.list.value.forEach {
                                if (it.dueAt <= System.currentTimeMillis()) ReminderAlarms.show(app, it.key)
                            }
                        }
                        ReminderAlarms.restore(app)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
