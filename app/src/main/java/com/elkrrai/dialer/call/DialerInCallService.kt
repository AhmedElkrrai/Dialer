package com.elkrrai.dialer.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.TelecomManager
import com.elkrrai.dialer.CallActivity
import com.elkrrai.dialer.R
import com.elkrrai.dialer.data.Blocking
import com.elkrrai.dialer.data.CallHistory
import com.elkrrai.dialer.data.QuietHours
import kotlin.concurrent.thread

/** Bound by Telecom for the duration of calls while this is the default phone app. */
class DialerInCallService : InCallService() {
    private var proximityLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        CallManager.attach(this)
        val power = getSystemService(PowerManager::class.java)
        if (power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
            proximityLock = power
                .newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "dialer:proximity")
                .apply { setReferenceCounted(false) }
        }
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "Ongoing calls", NotificationManager.IMPORTANCE_LOW)
        )
        // High importance is what lets a ringing call take over a locked, dark screen. The
        // phone's own ringer makes the sound, so this channel makes none.
        notifications.createNotificationChannel(
            NotificationChannel(INCOMING_CHANNEL, "Incoming calls", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
    }

    override fun onDestroy() {
        releaseProximityLock()
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        CallManager.detach(this)
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        callAudioState?.let { CallManager.audioChanged(it) }
        if (call.state == Call.STATE_RINGING && rejectedAsBlocked(call)) return
        // Only a call arriving on its own is held back: during another call you're awake.
        if (call.state == Call.STATE_RINGING && calls.size == 1 && silencedForQuietHours(call)) return
        show(call)
    }

    private fun show(call: Call) {
        CallManager.add(call)
        startActivity(callScreenIntent())
    }

    /**
     * Blocked callers are normally turned away by [DialerScreeningService] before they get
     * here. This catches them on a phone that doesn't ask it.
     */
    private fun rejectedAsBlocked(call: Call): Boolean {
        if (!Blocking.rejects(this, numberOf(call), timeOf(call))) return false
        call.reject(false, null)
        return true
    }

    private fun numberOf(call: Call) = call.details.handle?.schemeSpecificPart.orEmpty()

    private fun timeOf(call: Call) =
        call.details.creationTimeMillis.takeIf { it > 0 } ?: System.currentTimeMillis()

    /** Stops the ringing of a call that quiet hours hold back. No screen or notification follows. */
    @Suppress("MissingPermission") // Allowed to the default phone app.
    private fun silencedForQuietHours(call: Call): Boolean {
        if (!QuietHours.silences(this, numberOf(call), timeOf(call))) return false
        // If the ringer can't be stopped, show the call rather than ring with no screen.
        runCatching { getSystemService(TelecomManager::class.java).silenceRinger() }
            .onFailure { return false }
        // Answered all the same, by a headset button say: then it needs its screen.
        call.registerCallback(object : Call.Callback() {
            override fun onStateChanged(call: Call, state: Int) {
                if (state == Call.STATE_ACTIVE) {
                    call.unregisterCallback(this)
                    show(call)
                }
            }
        })
        return true
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        CallManager.remove(call)
        // The system writes the log entry a moment after the call ends.
        val app = applicationContext
        Handler(Looper.getMainLooper()).postDelayed({ thread { CallHistory.sync(app) } }, 3000)
        if (calls.isEmpty()) {
            releaseProximityLock()
            getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        }
    }

    override fun onCallAudioStateChanged(audioState: CallAudioState) {
        super.onCallAudioStateChanged(audioState)
        CallManager.audioChanged(audioState)
    }

    fun onCallsChanged(call: CallUi) {
        updateProximityLock()
        showNotification(call)
    }

    fun updateProximityLock() {
        val onEarpiece = CallManager.state.value.audio.route == CallAudioState.ROUTE_EARPIECE
        if (onEarpiece && CallManager.inUse()) {
            proximityLock?.let { if (!it.isHeld) it.acquire() }
        } else {
            releaseProximityLock()
        }
    }

    fun vibrateAnswered() {
        getSystemService(Vibrator::class.java)
            ?.vibrate(VibrationEffect.createOneShot(250, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun releaseProximityLock() {
        proximityLock?.let { if (it.isHeld) it.release() }
    }

    private fun callScreenIntent() =
        Intent(this, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** The way back to the call screen after leaving it. */
    private fun showNotification(call: CallUi) {
        val open = PendingIntent.getActivity(
            this, 0, callScreenIntent(),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = when (call.phase) {
            Phase.INCOMING -> "Incoming call"
            Phase.DIALING -> "Calling"
            Phase.HOLDING -> "Call on hold"
            else -> "Ongoing call"
        }
        val ringing = call.phase == Phase.INCOMING
        val builder = Notification.Builder(this, if (ringing) INCOMING_CHANNEL else CHANNEL)
            .setSmallIcon(R.drawable.ic_call)
            .setContentTitle(title)
            .setContentText(
                if (call.conference) "Conference call" else call.number.ifEmpty { "Private number" }
            )
            .setContentIntent(open)
            .setCategory(Notification.CATEGORY_CALL)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        // The system opens this over the lock screen and wakes the display. On a phone in
        // use it shows as a banner instead, with the call screen already open behind it.
        if (ringing) builder.setFullScreenIntent(open, true)
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, builder.build())
    }

    private companion object {
        const val CHANNEL = "calls"
        const val INCOMING_CHANNEL = "incoming"
        const val NOTIFICATION_ID = 1
    }
}
