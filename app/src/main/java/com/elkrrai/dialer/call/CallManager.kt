@file:Suppress("DEPRECATION") // Call.getState() is the only option below API 31.

package com.elkrrai.dialer.call

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.DisconnectCause
import android.telecom.TelecomManager
import com.elkrrai.dialer.data.CallOutcomes
import com.elkrrai.dialer.data.Outcome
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
    /** Several people merged into one call. It has no number of its own. */
    val conference: Boolean = false,
)

/** Someone inside a conference, with what the network lets you do with them. */
data class Participant(
    val id: Int,
    val number: String,
    val canTalkPrivately: Boolean,
    val canRemove: Boolean,
)

data class AudioUi(
    val muted: Boolean = false,
    val route: Int = CallAudioState.ROUTE_EARPIECE,
    val supported: Int = CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER,
    /** Name of the connected Bluetooth device, when the phone says. */
    val bluetooth: String? = null,
)

data class CallsState(
    val call: CallUi? = null,
    val audio: AudioUi = AudioUi(),
    /** A second call ringing while [call] is in progress. */
    val waiting: CallUi? = null,
    /** Another call parked on hold behind [call]. */
    val held: CallUi? = null,
    /** Who is in [call] when it is a conference. Some networks don't say. */
    val people: List<Participant> = emptyList(),
    /** The numbers in [held] when that one is a conference. */
    val heldPeople: List<String> = emptyList(),
    /** [call] and [held] can be merged. */
    val canMerge: Boolean = false,
    /** A merge was just asked for and didn't happen. */
    val mergeFailed: Boolean = false,
)

/** Single source of truth for calls. All Telecom callbacks arrive on the main thread. */
object CallManager {
    private class Meta(val incoming: Boolean, val startedAt: Long, val busy: Boolean) {
        var connectedAt = 0L
    }

    private val calls = LinkedHashMap<Call, Meta>()
    private val handler = Handler(Looper.getMainLooper())
    private val closeEnded = Runnable { dismissEnded() }
    private var service: DialerInCallService? = null
    private var writingNote = false
    private var merging: Merge? = null
    /** The screen last showed a conference, so its end is shown as one too. */
    private var inConference = false
    private val checkMerge = Runnable { checkMerged() }
    private val hideMergeFailure = Runnable { _state.update { it.copy(mergeFailed = false) } }

    /** A merge that has been asked for, and how many people the two calls held then. */
    private class Merge(val first: Call, val second: Call, val children: Int)

    /** How long the network gets to merge before it counts as refused. */
    private const val MERGE_WAIT_MS = 10_000L
    private const val MERGE_FAILURE_MS = 6000L
    private const val EVENT_MERGE_FAILED = "android.telecom.event.CALL_MERGE_FAILED"

    /** How long the screen of a finished call stays, leaving time to reach for the note button. */
    private const val ENDED_MS = 3000L
    private const val AFTER_NOTE_MS = 2500L
    private const val DECLINED_WITHIN_MS = 20_000L

    private val _state = MutableStateFlow(CallsState())
    val state: StateFlow<CallsState> = _state.asStateFlow()

    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            onState(call, state)
            // A finished call is let go now, not when the system gets round to removing it. Some
            // phones keep it listed while another call rings, and it would take the screen back
            // from the call that is really there.
            if (state == Call.STATE_DISCONNECTED) remove(call) else publish()
        }

        override fun onDetailsChanged(call: Call, details: Call.Details) = publish()

        override fun onParentChanged(call: Call, parent: Call?) = publish()

        override fun onChildrenChanged(call: Call, children: List<Call>) = publish()

        override fun onConferenceableCallsChanged(call: Call, conferenceableCalls: List<Call>) = publish()

        override fun onConnectionEvent(call: Call, event: String, extras: Bundle?) {
            if (event == EVENT_MERGE_FAILED) mergeFailed()
        }
    }

    fun attach(inCallService: DialerInCallService) {
        service = inCallService
    }

    fun detach(inCallService: DialerInCallService) {
        if (service === inCallService) service = null
    }

    fun add(call: Call) {
        handler.removeCallbacks(closeEnded)
        dropFinished(except = call)
        calls[call] = Meta(
            incoming = call.state == Call.STATE_RINGING,
            startedAt = call.details.creationTimeMillis.takeIf { it > 0 } ?: System.currentTimeMillis(),
            // Another call was going on when this one came in.
            busy = calls.keys.any { it !== call && it.state != Call.STATE_DISCONNECTED },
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
        noteOutcome(call, meta)
        if (calls.isNotEmpty()) {
            publish()
            return
        }
        showEnded(call, meta)
    }

    /** Keeps why a call nobody answered ended, for Recents to say. */
    private fun noteOutcome(call: Call, meta: Meta) {
        if (meta.connectedAt > 0 || isConference(call)) return
        val code = call.details.disconnectCause?.code ?: DisconnectCause.UNKNOWN
        val found: Outcome? = if (meta.incoming) {
            Outcome.BUSY.takeIf { meta.busy }
        } else when {
            code == DisconnectCause.BUSY -> Outcome.BUSY
            code == DisconnectCause.REJECTED -> Outcome.DECLINED
            code == DisconnectCause.LOCAL || code == DisconnectCause.CANCELED -> Outcome.CANCELLED
            code == DisconnectCause.ERROR -> Outcome.FAILED
            // A phone left to ring goes on far longer than this, so an earlier end came from the other side.
            code == DisconnectCause.REMOTE && System.currentTimeMillis() - meta.startedAt < DECLINED_WITHIN_MS ->
                Outcome.DECLINED
            else -> null
        }
        val outcome = found ?: return
        val context = service?.applicationContext ?: return
        CallOutcomes.record(context, numberOf(call), meta.startedAt, outcome)
    }

    /** Forgets calls that have finished but were never reported as removed. */
    private fun dropFinished(except: Call? = null) {
        calls.keys.filter { it !== except && it.state == Call.STATE_DISCONNECTED }.forEach {
            it.unregisterCallback(callback)
            calls.remove(it)
        }
    }

    fun audioChanged(audio: CallAudioState) {
        val hasBluetooth = audio.supportedRouteMask and CallAudioState.ROUTE_BLUETOOTH != 0
        _state.update {
            // The name is kept while Bluetooth stays, so the label doesn't flicker back.
            val name = if (hasBluetooth) it.audio.bluetooth else null
            it.copy(audio = AudioUi(audio.isMuted, audio.route, audio.supportedRouteMask, name))
        }
        if (hasBluetooth) findBluetoothName(audio)
        service?.updateProximityLock()
    }

    private fun setBluetoothName(name: String?) {
        if (name != null && name != _state.value.audio.bluetooth) {
            _state.update { it.copy(audio = it.audio.copy(bluetooth = name)) }
        }
    }

    /** Newer phones name the device in the audio state. Older ones are asked for it. */
    @Suppress("DEPRECATION", "MissingPermission")
    private fun findBluetoothName(audio: CallAudioState) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val device = runCatching { audio.activeBluetoothDevice ?: audio.supportedBluetoothDevices.firstOrNull() }
                .getOrNull()
            val name = device?.let(::nameOf)
            if (name != null) return setBluetoothName(name)
        }
        val context = service ?: return
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        runCatching {
            adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                    val name = runCatching { proxy.connectedDevices.firstOrNull()?.let(::nameOf) }.getOrNull()
                    adapter.closeProfileProxy(profile, proxy)
                    setBluetoothName(name)
                }

                override fun onServiceDisconnected(profile: Int) = Unit
            }, BluetoothProfile.HEADSET)
        }
    }

    /** The name the owner gave the device, or null if the phone won't say (no permission). */
    @Suppress("MissingPermission")
    private fun nameOf(device: BluetoothDevice): String? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) device.alias else device.name
    }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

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

    /** Joins the current call and the held one. */
    fun merge() {
        val request = mergeRequest() ?: return
        val active = primary() ?: return
        val other = heldCall() ?: return
        clearMergeFailure()
        merging = Merge(active, other, active.children.size + other.children.size)
        request()
        handler.removeCallbacks(checkMerge)
        handler.postDelayed(checkMerge, MERGE_WAIT_MS)
    }

    /** Takes one person out of the conference to talk alone, leaving the others on hold. */
    fun talkPrivately(id: Int) {
        participant(id)?.splitFromConference()
    }

    fun removeFromConference(id: Int) {
        participant(id)?.disconnect()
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
            // Merging is not someone answering.
            if (!meta.incoming && !isConference(call)) service?.vibrateAnswered()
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
    private fun primary(): Call? = ownCalls().minByOrNull {
        when (it.state) {
            Call.STATE_SELECT_PHONE_ACCOUNT, Call.STATE_CONNECTING, Call.STATE_DIALING -> 0
            Call.STATE_ACTIVE -> 1
            Call.STATE_HOLDING -> 2
            Call.STATE_RINGING -> 3
            else -> 4
        }
    }

    /** The calls that stand on their own. People inside a conference are reached through it. */
    private fun ownCalls(): List<Call> = calls.keys.filter { it.parent == null }

    private fun waitingCall(): Call? {
        val primary = primary()
        return ownCalls().firstOrNull { it !== primary && it.state == Call.STATE_RINGING }
    }

    private fun heldCall(): Call? {
        val primary = primary()
        return ownCalls().firstOrNull { it !== primary && it.state == Call.STATE_HOLDING }
    }

    private fun isConference(call: Call): Boolean =
        call.details.hasProperty(Call.Details.PROPERTY_CONFERENCE) || call.children.isNotEmpty()

    private fun participant(id: Int): Call? =
        calls.keys.firstOrNull { it.parent != null && System.identityHashCode(it) == id }

    private fun participants(conference: Call): List<Participant> = conference.children.map {
        Participant(
            id = System.identityHashCode(it),
            number = numberOf(it),
            canTalkPrivately = it.details.can(Call.Details.CAPABILITY_SEPARATE_FROM_CONFERENCE),
            canRemove = it.details.can(Call.Details.CAPABILITY_DISCONNECT_FROM_CONFERENCE),
        )
    }

    /**
     * How to merge the current call with the held one, or null if that can't be done yet. Networks
     * offer it in two ways: naming the call to join, or simply "merge" on one of the two.
     */
    private fun mergeRequest(): (() -> Unit)? {
        val active = primary()?.takeIf { it.state == Call.STATE_ACTIVE } ?: return null
        val other = heldCall() ?: return null
        return when {
            other in active.conferenceableCalls -> ({ active.conference(other) })
            active in other.conferenceableCalls -> ({ other.conference(active) })
            active.details.can(Call.Details.CAPABILITY_MERGE_CONFERENCE) -> ({ active.mergeConference() })
            other.details.can(Call.Details.CAPABILITY_MERGE_CONFERENCE) -> ({ other.mergeConference() })
            else -> null
        }
    }

    /** Nothing says when a merge is refused on every network, so the calls are looked at again. */
    private fun checkMerged() {
        val merge = merging ?: return
        merging = null
        val first = merge.first
        val second = merge.second
        val unchanged = first in calls && second in calls && first.parent == null && second.parent == null &&
            first.children.size + second.children.size == merge.children
        if (unchanged) mergeFailed()
    }

    private fun mergeFailed() {
        handler.removeCallbacks(checkMerge)
        merging = null
        _state.update { it.copy(mergeFailed = true) }
        handler.removeCallbacks(hideMergeFailure)
        handler.postDelayed(hideMergeFailure, MERGE_FAILURE_MS)
    }

    private fun clearMergeFailure() {
        handler.removeCallbacks(hideMergeFailure)
        _state.update { it.copy(mergeFailed = false) }
    }

    private fun publish() {
        // Only once another call is live, so that a call that failed still gets its end screen.
        if (calls.keys.any { it.state != Call.STATE_DISCONNECTED }) dropFinished()
        val call = primary() ?: return
        val ui = describe(call) ?: return
        val held = heldCall()
        // Not while the calls are closing, when a conference comes apart on its way out.
        if (call.state == Call.STATE_ACTIVE || call.state == Call.STATE_HOLDING) inConference = ui.conference
        _state.update {
            it.copy(
                call = ui,
                waiting = waitingCall()?.let(::describe),
                held = held?.let(::describe),
                people = participants(call),
                heldPeople = held?.children?.map(::numberOf).orEmpty(),
                canMerge = mergeRequest() != null,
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
        val conference = isConference(call)
        // A conference has been going on since its first person answered.
        val since = call.children.mapNotNull { calls[it]?.connectedAt?.takeIf { at -> at > 0 } }.minOrNull()
        return CallUi(
            number = if (conference) "" else numberOf(call),
            phase = phase,
            incoming = meta.incoming,
            connectedAt = since ?: meta.connectedAt,
            canHold = call.details.can(Call.Details.CAPABILITY_HOLD),
            startedAt = meta.startedAt,
            conference = conference,
        )
    }

    private fun showEnded(call: Call, meta: Meta) {
        val answered = meta.connectedAt > 0
        val code = call.details.disconnectCause?.code ?: DisconnectCause.UNKNOWN
        val conference = inConference || isConference(call)
        inConference = false
        handler.removeCallbacks(checkMerge)
        merging = null
        clearMergeFailure()
        // An incoming call that was never answered needs no end screen.
        if (meta.incoming && !answered) {
            _state.update { CallsState(audio = it.audio) }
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
            number = if (conference) "" else numberOf(call),
            conference = conference,
            phase = Phase.ENDED,
            incoming = meta.incoming,
            connectedAt = meta.connectedAt,
            endReason = reason,
            durationMs = if (answered) System.currentTimeMillis() - meta.connectedAt else 0L,
            startedAt = meta.startedAt,
        )
        _state.update { CallsState(call = ui, audio = it.audio) }
        // Every finished call lets go of the screen after the same short wait, unless a note is
        // being written. Someone who cancelled the call themselves doesn't need the wait.
        when {
            writingNote -> Unit
            !answered && (code == DisconnectCause.LOCAL || code == DisconnectCause.CANCELED) ->
                handler.postDelayed(closeEnded, 1200)
            else -> handler.postDelayed(closeEnded, ENDED_MS)
        }
    }

    private fun numberOf(call: Call): String = call.details.handle?.schemeSpecificPart.orEmpty()
}
