package tm.yakyn.call

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import android.util.Log
import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.PeerConnection
import org.webrtc.VideoTrack
import tm.yakyn.Graph
import tm.yakyn.core.Crypto
import tm.yakyn.core.Link
import tm.yakyn.core.PeerId
import tm.yakyn.core.Signal
import tm.yakyn.core.Wire
import tm.yakyn.data.CallResult
import tm.yakyn.service.NearService

enum class Phase { Ringing, Calling, Talking, Ended }

enum class Attendance { Invited, Ringing, Connecting, Connected, Gone }

data class Attendee(
    val id: PeerId,
    val name: String,
    val picture: String?,
    val accent: Int,
    val attendance: Attendance = Attendance.Invited,
    val microphone: Boolean = true,
    val camera: Boolean = false,
)

data class CallState(
    val id: String,
    /** The chat this call belongs to: a person or a group. */
    val chat: String,
    val isGroup: Boolean,
    val title: String,
    val picture: String?,
    val accent: Int,
    val video: Boolean,
    val incoming: Boolean,
    val from: PeerId,
    val phase: Phase,
    val people: List<Attendee>,
    val startedAt: Long,
    /** On the clock that never jumps; 0 until somebody can be heard. */
    val connectedAt: Long = 0,
    val microphone: Boolean = true,
    val camera: Boolean = false,
    val front: Boolean = true,
    val result: CallResult? = null,
) {
    val connected: List<Attendee> get() = people.filter { it.attendance == Attendance.Connected }
    val present: List<Attendee> get() = people.filter { it.attendance == Attendance.Connected || it.attendance == Attendance.Connecting }
}

/**
 * Calls, one at a time, with one person or a whole group. In a group everybody is connected to
 * everybody. Whoever joins says so to all others, and in each pair the one with the smaller id
 * makes the offer, so two phones never talk past each other.
 *
 * Everything in here happens on the main thread.
 */
class Calls(private val graph: Graph) {
    private val main = CoroutineScope(graph.scope.coroutineContext + Dispatchers.Main.immediate)
    private val messenger get() = graph.messenger
    private val me get() = graph.messenger.me

    private val _state = MutableStateFlow<CallState?>(null)
    val state: StateFlow<CallState?> = _state

    /** The pictures of the others, by person. */
    private val _videos = MutableStateFlow<Map<PeerId, VideoTrack>>(emptyMap())
    val videos: StateFlow<Map<PeerId, VideoTrack>> = _videos

    private val _levels = MutableStateFlow<Map<PeerId, Float>>(emptyMap())

    /** Who is how loud right now, 0 to 1. */
    val levels: StateFlow<Map<PeerId, Float>> = _levels

    private val router by lazy { AudioRouter(graph.context) }
    val audio: StateFlow<AudioChoice> get() = router.state

    private var media: Media? = null
    private val legs = HashMap<PeerId, Leg>()
    private val farewells = HashMap<PeerId, Job>()
    private var bell: Job? = null
    private var ears: Job? = null
    private var ringback: ToneGenerator? = null

    val egl: EglBase.Context? get() = media?.egl?.eglBaseContext
    val ownVideo: VideoTrack? get() = media?.camera

    init {
        messenger.onSignal = { link, call, signal -> main.launch { onSignal(link, call, signal) } }
        messenger.onPeerGone = { peer -> main.launch { onPeerGone(peer) } }
    }

    private fun change(change: (CallState) -> CallState) = _state.update { it?.let(change) }

    private fun changePerson(id: PeerId, change: (Attendee) -> Attendee) =
        change { state -> state.copy(people = state.people.map { if (it.id == id) change(it) else it }) }

    private fun say(to: PeerId, signal: Signal) {
        _state.value?.let { messenger.mesh.send(to, Wire.Call(it.id, signal)) }
    }

    private suspend fun attendee(id: PeerId): Attendee {
        val peer = graph.database.peers().get(id)
        return Attendee(id, peer?.name ?: id.take(6), peer?.avatar, peer?.accent ?: 0)
    }

    // ---- What the user does ----

    /** Calls a person or a group. Returns false when nobody is around to answer. */
    suspend fun call(chat: String, video: Boolean): Boolean {
        if (_state.value != null) return false
        val group = graph.database.groups().get(chat)
        if (group == null) messenger.introduce(chat)
        val members = if (group != null) graph.database.groups().members(chat).map { it.peer }.filter { it != me } else listOf(chat)
        val here = members.filter { messenger.mesh.link(it) != null }.take(MAX_PEOPLE)
        if (here.isEmpty()) return false
        val people = here.map { attendee(it) }
        val state = CallState(
            id = Crypto.newId(), chat = chat, isGroup = group != null,
            title = group?.name ?: people.first().name, picture = if (group != null) group.avatar else people.first().picture,
            accent = group?.accent ?: people.first().accent, video = video, incoming = false, from = me,
            phase = Phase.Calling, people = people, startedAt = System.currentTimeMillis(), camera = video,
        )
        // Somebody may have called us while we were looking things up.
        if (!_state.compareAndSet(null, state)) return false
        for (person in here) say(person, Signal.Invite(video, group?.id, listOf(me) + here))
        begin(video)
        bell = main.launch {
            delay(RING_TIME)
            if (_state.value?.phase == Phase.Calling) finish(CallResult.Unanswered)
        }
        return true
    }

    fun answer(withCamera: Boolean) {
        val state = _state.value?.takeIf { it.phase == Phase.Ringing } ?: return
        bell?.cancel()
        change { it.copy(phase = Phase.Talking, camera = withCamera) }
        graph.notifier.incomingCallOver()
        begin(withCamera)
        for (person in state.people) {
            if (messenger.mesh.link(person.id) != null) say(person.id, Signal.Join)
        }
        announceMedia()
        changePerson(state.from) { it.copy(attendance = Attendance.Connecting) }
        main.launch {
            delay(CONNECT_TIME)
            if (_state.value?.id == state.id && _state.value?.connectedAt == 0L) finish(CallResult.Failed)
        }
    }

    fun decline() {
        if (_state.value?.phase != Phase.Ringing) return
        _state.value?.people?.forEach { say(it.id, Signal.Decline()) }
        finish(CallResult.Declined)
    }

    fun hangUp() {
        val state = _state.value ?: return
        if (state.phase == Phase.Ringing) return decline()
        if (state.phase == Phase.Ended) return
        finish(if (state.connectedAt > 0) CallResult.Answered else CallResult.Unanswered)
    }

    fun setMicrophone(on: Boolean) {
        change { it.copy(microphone = on) }
        media?.microphone?.setEnabled(on)
        announceMedia()
    }

    fun setCamera(on: Boolean) {
        val state = _state.value ?: return
        val running = if (on) filming(state.front) else false.also { media?.stopCamera() }
        change { it.copy(camera = running) }
        if (running) router.preferSpeaker(true)
        announceMedia()
        NearService.refresh(graph.context)
    }

    private fun filming(front: Boolean): Boolean {
        val crowd = (_state.value?.people?.size ?: 1) > 2
        return media?.startCamera(front, if (crowd) 640 else 1280, if (crowd) 480 else 720) == true
    }

    fun switchCamera() = media?.switchCamera { front -> main.launch { change { it.copy(front = front) } } }

    fun choose(route: AudioRoute) = router.choose(route)

    private fun announceMedia() {
        val state = _state.value ?: return
        for (person in state.people) say(person.id, Signal.Media(state.microphone, state.camera))
    }

    // ---- What the others say ----

    private suspend fun onSignal(link: Link, call: String, signal: Signal) {
        val peer = link.id
        val state = _state.value
        if (signal is Signal.Invite) return onInvite(link, call, signal)
        if (state == null || state.id != call || state.phase == Phase.Ended) {
            // They still think we are part of it.
            if (signal is Signal.Join || signal is Signal.Sdp) link.send(Wire.Call(call, Signal.Leave))
            return
        }
        if (state.people.none { it.id == peer }) return
        when (signal) {
            is Signal.Ringing -> {
                changePerson(peer) { if (it.attendance == Attendance.Invited) it.copy(attendance = Attendance.Ringing) else it }
                if (state.phase == Phase.Calling) startRingback()
            }
            is Signal.Join -> {
                changePerson(peer) { it.copy(attendance = Attendance.Connecting) }
                if (state.phase == Phase.Ringing) return
                if (state.phase == Phase.Calling) {
                    bell?.cancel()
                    stopRingback()
                    change { it.copy(phase = Phase.Talking) }
                }
                say(peer, Signal.Media(state.microphone, _state.value?.camera == true))
                if (me < peer) offer(peer) else say(peer, Signal.Here)
            }
            is Signal.Here -> if (me < peer) {
                changePerson(peer) { it.copy(attendance = Attendance.Connecting) }
                offer(peer)
            }
            is Signal.Decline -> gone(peer, if (signal.busy) CallResult.Busy else CallResult.Declined)
            is Signal.Leave -> gone(peer, null)
            is Signal.Sdp -> onSdp(peer, signal)
            is Signal.Ice -> legs[peer]?.add(IceCandidate(signal.mid, signal.line, signal.candidate))
            is Signal.Media -> changePerson(peer) { it.copy(microphone = signal.microphone, camera = signal.camera) }
            is Signal.Invite -> Unit
        }
    }

    private suspend fun onInvite(link: Link, call: String, invite: Signal.Invite) {
        val peer = link.id
        val group = invite.group?.let { graph.database.groups().get(it) }?.takeIf { it.member }
        if (invite.group != null && group == null) return
        val others = if (group == null) {
            listOf(peer)
        } else {
            val members = graph.database.groups().members(group.id).map { it.peer }
            (listOf(peer) + invite.members).distinct().filter { it != me && it in members && !messenger.isBlocked(it) }
        }
        val people = others.take(MAX_PEOPLE + 1).map { attendee(it) }
        val current = _state.value
        if (current != null && current.phase != Phase.Ended) {
            if (current.id == call) return
            val crossed = current.phase == Phase.Calling && !current.isGroup && group == null && current.chat == peer
            if (!crossed) {
                link.send(Wire.Call(call, Signal.Decline(busy = true)))
                messenger.logCall(call, group?.id ?: peer, peer, System.currentTimeMillis(), invite.video, CallResult.Missed, 0)
                return
            }
            // We are calling each other. The call of the smaller id wins, the other one joins it.
            if (me < peer) return
            val camera = current.camera
            _state.value = current.copy(id = call, from = peer, incoming = true, phase = Phase.Talking)
            bell?.cancel()
            stopRingback()
            changePerson(peer) { it.copy(attendance = Attendance.Connecting) }
            say(peer, Signal.Join)
            say(peer, Signal.Media(current.microphone, camera))
            return
        }
        _state.value = CallState(
            id = call, chat = group?.id ?: peer, isGroup = group != null, title = group?.name ?: people.first().name,
            picture = if (group != null) group.avatar else people.first().picture, accent = group?.accent ?: people.first().accent,
            video = invite.video, incoming = true, from = peer, phase = Phase.Ringing, people = people,
            startedAt = System.currentTimeMillis(),
        )
        say(peer, Signal.Ringing)
        graph.notifier.incomingCall(_state.value!!)
        bell?.cancel()
        bell = main.launch {
            delay(RING_TIME + 5_000)
            if (_state.value?.id == call && _state.value?.phase == Phase.Ringing) finish(CallResult.Missed)
        }
    }

    private fun gone(peer: PeerId, why: CallResult?) {
        val state = _state.value ?: return
        removeLeg(peer)
        changePerson(peer) { it.copy(attendance = Attendance.Gone, camera = false) }
        val left = _state.value?.people?.filter { it.attendance != Attendance.Gone }.orEmpty()
        when {
            state.phase == Phase.Ringing -> {
                // The caller gave up. In a group it goes on as long as somebody is in there.
                val ongoing = left.any { it.attendance == Attendance.Connecting }
                if (peer == state.from && !ongoing || left.isEmpty()) finish(CallResult.Missed)
            }
            left.isEmpty() || state.phase == Phase.Talking && left.none { it.attendance != Attendance.Invited && it.attendance != Attendance.Ringing } ->
                finish(if (state.connectedAt > 0) CallResult.Answered else why ?: CallResult.Unanswered)
        }
    }

    private fun onPeerGone(peer: PeerId) {
        val state = _state.value ?: return
        val person = state.people.firstOrNull { it.id == peer } ?: return
        when {
            messenger.isBlocked(peer) || person.attendance == Attendance.Invited || person.attendance == Attendance.Ringing ||
                state.phase == Phase.Ringing -> gone(peer, CallResult.Failed)
            // The voices take their own way. Only when that is broken as well, the person has left.
            person.attendance != Attendance.Gone -> sayFarewellTo(peer)
        }
    }

    /** Gives a broken connection some time to come back. */
    private fun sayFarewellTo(peer: PeerId) {
        if (farewells[peer]?.isActive == true) return
        farewells[peer] = main.launch {
            delay(PATIENCE)
            val person = _state.value?.people?.firstOrNull { it.id == peer }
            if (person != null && person.attendance == Attendance.Connecting) gone(peer, CallResult.Failed)
        }
    }

    // ---- Connections ----

    private fun leg(peer: PeerId): Leg? {
        legs[peer]?.let { return it }
        val media = media ?: return null
        val call = _state.value?.id
        fun here(action: () -> Unit) = main.launch { if (_state.value?.id == call) action() }
        val crowd = (_state.value?.people?.size ?: 1) > 2
        return media.connect(
            object : Leg.Listener {
                override fun onCandidate(candidate: IceCandidate) {
                    here { say(peer, Signal.Ice(candidate.sdpMid.orEmpty(), candidate.sdpMLineIndex, candidate.sdp)) }
                }

                override fun onState(state: PeerConnection.IceConnectionState) {
                    here { onIce(peer, state) }
                }

                override fun onVideo(track: VideoTrack) {
                    here { _videos.update { it + (peer to track) } }
                }
            },
            maxVideoBitrate = if (crowd) 1_000_000 else 4_000_000,
        ).also { legs[peer] = it }
    }

    private suspend fun offer(peer: PeerId, restart: Boolean = false) {
        val leg = leg(peer) ?: return
        runCatching { leg.offer(restart) }
            .onSuccess { say(peer, Signal.Sdp(offer = true, sdp = it)) }
            .onFailure { Log.w(TAG, "no offer", it) }
    }

    private suspend fun onSdp(peer: PeerId, signal: Signal.Sdp) {
        if (_state.value?.phase != Phase.Talking) return
        val leg = leg(peer) ?: return
        runCatching {
            if (signal.offer) say(peer, Signal.Sdp(offer = false, sdp = leg.answer(signal.sdp))) else leg.accept(signal.sdp)
        }.onFailure { Log.w(TAG, "bad description", it) }
    }

    private fun onIce(peer: PeerId, state: PeerConnection.IceConnectionState) {
        when (state) {
            PeerConnection.IceConnectionState.CONNECTED, PeerConnection.IceConnectionState.COMPLETED -> {
                farewells.remove(peer)?.cancel()
                changePerson(peer) { it.copy(attendance = Attendance.Connected) }
                change { if (it.connectedAt == 0L) it.copy(connectedAt = SystemClock.elapsedRealtime()) else it }
                graph.notifier.callChanged()
            }
            PeerConnection.IceConnectionState.DISCONNECTED -> {
                changePerson(peer) { it.copy(attendance = Attendance.Connecting) }
                sayFarewellTo(peer)
            }
            PeerConnection.IceConnectionState.FAILED -> {
                changePerson(peer) { it.copy(attendance = Attendance.Connecting) }
                sayFarewellTo(peer)
                if (me < peer) main.launch { offer(peer, restart = true) }
            }
            else -> Unit
        }
    }

    private fun removeLeg(peer: PeerId) {
        farewells.remove(peer)?.cancel()
        _videos.update { it - peer }
        _levels.update { it - peer }
        legs.remove(peer)?.close()
    }

    // ---- Beginning and end ----

    private fun begin(camera: Boolean) {
        NearService.refresh(graph.context)
        Media.prepare(graph.context)
        media = Media(graph.context).also { it.microphone.setEnabled(true) }
        router.start(speaker = camera || _state.value?.video == true)
        if (camera) change { it.copy(camera = filming(it.front)) }
        ears = main.launch {
            while (true) {
                delay(140)
                for ((peer, leg) in legs.toMap()) {
                    leg.levels { theirs, ours -> _levels.update { it + (peer to theirs) + (me to ours) } }
                }
            }
        }
    }

    private fun startRingback() {
        if (ringback != null) return
        ringback = runCatching { ToneGenerator(AudioManager.STREAM_VOICE_CALL, 55) }.getOrNull()
            ?.also { it.startTone(ToneGenerator.TONE_SUP_RINGTONE) }
    }

    private fun stopRingback() {
        ringback?.stopTone()
        ringback?.release()
        ringback = null
    }

    private fun finish(result: CallResult) {
        val state = _state.value ?: return
        if (state.phase == Phase.Ended) return
        // Also to those whose phone is still ringing.
        if (state.phase != Phase.Ringing) state.people.forEach { if (it.attendance != Attendance.Gone) say(it.id, Signal.Leave) }
        bell?.cancel()
        ears?.cancel()
        stopRingback()
        farewells.values.forEach(Job::cancel)
        farewells.clear()
        _videos.value = emptyMap()
        _levels.value = emptyMap()
        legs.values.forEach(Leg::close)
        legs.clear()
        router.stop()
        val old = media
        media = null
        change { it.copy(phase = Phase.Ended, result = result, camera = false) }
        graph.notifier.incomingCallOver()
        val duration = if (state.connectedAt > 0) SystemClock.elapsedRealtime() - state.connectedAt else 0
        graph.scope.launch {
            messenger.logCall(state.id, state.chat, state.from, state.startedAt, state.video, result, duration)
            if (state.incoming && result == CallResult.Missed) graph.notifier.missedCall(state)
        }
        main.launch {
            // The renderers on the screen need a moment to let go of the picture.
            delay(ENDING)
            old?.close()
            if (_state.value?.id == state.id) _state.value = null
            NearService.refresh(graph.context)
        }
    }

    /** Puts a call on the screen without making one, for screenshots. */
    @VisibleForTesting
    internal fun pretend(state: CallState?, levels: Map<PeerId, Float> = emptyMap()) {
        _state.value = state
        _levels.value = levels
    }

    companion object {
        const val MAX_PEOPLE = 7
        const val ENDING = 1_400L
        private const val TAG = "YakynCall"
        private const val RING_TIME = 45_000L
        private const val CONNECT_TIME = 20_000L
        private const val PATIENCE = 14_000L
    }
}
