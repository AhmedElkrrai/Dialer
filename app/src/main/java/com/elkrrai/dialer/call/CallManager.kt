@file:Suppress("DEPRECATION") // Call.getState() is the only option below API 31.

package com.elkrrai.dialer.call

import android.os.Handler
import android.os.Looper
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.DisconnectCause
import android.telecom.TelecomManager
import com.elkrrai.dialer.data.Reminders
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class Phase { DIALING, INCOMING, ACTIVE, HOLDING, ENDING, ENDED }

data class CallUi(
    val number: String,
    val phase: Phase,
    val incoming: Boolean,
    /** Wall-clock time the call was answered, 0 if it never was. */
    val connectedAt: Long = 0L,
    val canHold: Boolean = false,
    val endReason: String = "",
    val durationMs: Long = 0L,
    /** Wall-clock time the call began, the same moment the phone's call log records. */
    val startedAt: Long = 0L,
)

data class AudioUi(
    val muted: Boolean = false,
    val route: Int = CallAudioState.ROUTE_EARPIECE,
    val supported: Int = CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER,
)

data class CallsState(
    val call: CallUi? = null,
    val audio: AudioUi = AudioUi(),
    /** A second call ringing while [call] is in progress. */
    val waiting: CallUi? = null,
    /** Another call parked on hold behind [call]. */
    val held: CallUi? = null,
)

/** Single source of truth for calls. All Telecom callbacks arrive on the main thread. */
object CallManager {
    private class Meta(val incoming: Boolean, val startedAt: Long) {
        var connectedAt = 0L
    }

    private val calls = LinkedHashMap<Call, Meta>()
    private val handler = Handler(Looper.getMainLooper())
    private val closeEnded = Runnable { dismissEnded() }
    private var service: DialerInCallService? = null
    private var writingNote = false

    /** How long the screen of an answered call stays, leaving time to reach for the note button. */
    private const val ENDED_MS = 6000L
    private const val AFTER_NOTE_MS = 2500L

    private val _state = MutableStateFlow(CallsState())
    val state: StateFlow<CallsState> = _state.asStateFlow()

    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            onState(call, state)
            publish()
        }

        override fun onDetailsChanged(call: Call, details: Call.Details) = publish()
    }

    fun attach(inCallService: DialerInCallService) {
        service = inCallService
    }

    fun detach(inCallService: DialerInCallService) {
        if (service === inCallService) service = null
    }

    fun add(call: Call) {
        handler.removeCallbacks(closeEnded)
        calls[call] = Meta(
            incoming = call.state == Call.STATE_RINGING,
            startedAt = call.details.creationTimeMillis.takeIf { it > 0 } ?: System.currentTimeMillis(),
        )
        // A call that is already active here was answered before we attached, so don't buzz for it.
        if (call.state == Call.STATE_ACTIVE || call.state == Call.STATE_HOLDING) {
            calls[call]?.connectedAt = connectTime(call)
            talked(call)
        }
        call.registerCallback(callback)
        onState(call, call.state)
        publish()
    }

    fun remove(call: Call) {
        call.unregisterCallback(callback)
        val meta = calls.remove(call) ?: return
        if (calls.isNotEmpty()) {
            publish()
            return
        }
        showEnded(call, meta)
    }

    fun audioChanged(audio: CallAudioState) {
        _state.update { it.copy(audio = AudioUi(audio.isMuted, audio.route, audio.supportedRouteMask)) }
        service?.updateProximityLock()
    }

    fun answer() {
        primary()?.answer(android.telecom.VideoProfile.STATE_AUDIO_ONLY)
    }

    fun decline() {
        primary()?.reject(false, null)
    }

    fun hangUp() {
        primary()?.disconnect()
    }

    fun toggleHold() {
        val call = primary() ?: return
        if (call.state == Call.STATE_HOLDING) call.unhold() else call.hold()
    }

    /** Telecom puts the current call on hold when the waiting one is answered. */
    fun answerWaiting() {
        waitingCall()?.answer(android.telecom.VideoProfile.STATE_AUDIO_ONLY)
    }

    fun declineWaiting() {
        waitingCall()?.reject(false, null)
    }

    /** Resumes the held call, which holds the current one. */
    fun swap() {
        heldCall()?.unhold()
    }

    fun toggleMute() {
        service?.setMuted(!_state.value.audio.muted)
    }

    fun toggleSpeaker() = toggleRoute(CallAudioState.ROUTE_SPEAKER)

    fun toggleBluetooth() = toggleRoute(CallAudioState.ROUTE_BLUETOOTH)

    private fun toggleRoute(route: Int) {
        val next = if (_state.value.audio.route == route) CallAudioState.ROUTE_WIRED_OR_EARPIECE else route
        service?.setAudioRoute(next)
    }

    fun playDtmf(digit: Char) {
        val call = primary() ?: return
        call.playDtmfTone(digit)
        handler.postDelayed({ call.stopDtmfTone() }, 150)
    }

    fun dismissEnded() {
        handler.removeCallbacks(closeEnded)
        if (_state.value.call?.phase == Phase.ENDED) _state.update { it.copy(call = null) }
    }

    /** An ended call stays on screen for as long as its note is being written. */
    fun setWritingNote(writing: Boolean) {
        writingNote = writing
        handler.removeCallbacks(closeEnded)
        val ended = _state.value.call?.takeIf { it.phase == Phase.ENDED } ?: return
        if (!writing && ended.durationMs > 0) handler.postDelayed(closeEnded, AFTER_NOTE_MS)
    }

    /** True while the phone may be held to the ear, so the proximity sensor should blank the screen. */
    fun inUse(): Boolean = _state.value.call?.phase.let { it == Phase.DIALING || it == Phase.ACTIVE }

    private fun onState(call: Call, state: Int) {
        val meta = calls[call] ?: return
        if (state == Call.STATE_ACTIVE && meta.connectedAt == 0L) {
            meta.connectedAt = connectTime(call)
            if (!meta.incoming) service?.vibrateAnswered()
            talked(call)
        }
        if (state == Call.STATE_SELECT_PHONE_ACCOUNT) selectFirstAccount(call)
    }

    /** Once you are talking, a reminder to call this person back has done its job. */
    private fun talked(call: Call) {
        service?.let { Reminders.talkedTo(it, numberOf(call)) }
    }

    private fun connectTime(call: Call): Long =
        call.details.connectTimeMillis.takeIf { it > 0 } ?: System.currentTimeMillis()

    @Suppress("MissingPermission")
    private fun selectFirstAccount(call: Call) {
        val telecom = service?.getSystemService(TelecomManager::class.java) ?: return
        try {
            val account = telecom.callCapablePhoneAccounts.firstOrNull() ?: return
            call.phoneAccountSelected(account, false)
        } catch (_: SecurityException) {
            call.disconnect()
        }
    }

    /**
     * The call that owns the screen: the one being placed or talked on, then a held one. A
     * ringing call takes the screen only when there is nothing else, otherwise it's a banner.
     */
    private fun primary(): Call? = calls.keys.minByOrNull {
        when (it.state) {
            Call.STATE_SELECT_PHONE_ACCOUNT, Call.STATE_CONNECTING, Call.STATE_DIALING -> 0
            Call.STATE_ACTIVE -> 1
            Call.STATE_HOLDING -> 2
            Call.STATE_RINGING -> 3
            else -> 4
        }
    }

    private fun waitingCall(): Call? {
        val primary = primary()
        return calls.keys.firstOrNull { it !== primary && it.state == Call.STATE_RINGING }
    }

    private fun heldCall(): Call? {
        val primary = primary()
        return calls.keys.firstOrNull { it !== primary && it.state == Call.STATE_HOLDING }
    }

    private fun publish() {
        val call = primary() ?: return
        val ui = describe(call) ?: return
        _state.update {
            it.copy(
                call = ui,
                waiting = waitingCall()?.let(::describe),
                held = heldCall()?.let(::describe),
            )
        }
        service?.onCallsChanged(ui)
    }

    private fun describe(call: Call): CallUi? {
        val meta = calls[call] ?: return null
        val phase = when (call.state) {
            Call.STATE_RINGING -> Phase.INCOMING
            Call.STATE_ACTIVE -> Phase.ACTIVE
            Call.STATE_HOLDING -> Phase.HOLDING
            Call.STATE_DISCONNECTING, Call.STATE_DISCONNECTED -> Phase.ENDING
            else -> Phase.DIALING
        }
        return CallUi(
            number = numberOf(call),
            phase = phase,
            incoming = meta.incoming,
            connectedAt = meta.connectedAt,
            canHold = call.details.can(Call.Details.CAPABILITY_HOLD),
            startedAt = meta.startedAt,
        )
    }

    private fun showEnded(call: Call, meta: Meta) {
        val answered = meta.connectedAt > 0
        val code = call.details.disconnectCause?.code ?: DisconnectCause.UNKNOWN
        // An incoming call that was never answered needs no end screen.
        if (meta.incoming && !answered) {
            _state.update { it.copy(call = null, waiting = null, held = null) }
            return
        }
        val reason = when {
            answered -> "Call ended"
            code == DisconnectCause.BUSY -> "Line busy"
            code == DisconnectCause.REJECTED -> "Declined"
            code == DisconnectCause.LOCAL || code == DisconnectCause.CANCELED -> "Call cancelled"
            code == DisconnectCause.ERROR -> "Call failed"
            code == DisconnectCause.RESTRICTED -> "Call restricted"
            else -> "Not answered"
        }
        val ui = CallUi(
            number = numberOf(call),
            phase = Phase.ENDED,
            incoming = meta.incoming,
            connectedAt = meta.connectedAt,
            endReason = reason,
            durationMs = if (answered) System.currentTimeMillis() - meta.connectedAt else 0L,
            startedAt = meta.startedAt,
        )
        _state.update { it.copy(call = ui, waiting = null, held = null) }
        // Failures stay on screen so they can be read and retried.
        when {
            writingNote -> Unit
            answered -> handler.postDelayed(closeEnded, ENDED_MS)
            code == DisconnectCause.LOCAL || code == DisconnectCause.CANCELED ->
                handler.postDelayed(closeEnded, 1200)
        }
    }

    private fun numberOf(call: Call): String = call.details.handle?.schemeSpecificPart.orEmpty()
}
