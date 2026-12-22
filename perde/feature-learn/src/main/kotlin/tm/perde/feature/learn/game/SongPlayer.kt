package tm.perde.feature.learn.game

import kotlin.math.max
import kotlin.math.min
import tm.perde.core.audio.PianoAudio
import tm.perde.core.midi.Hand
import tm.perde.core.midi.Song
import tm.perde.core.midi.SongNote
import tm.perde.core.ui.stage.FallingNotes
import tm.perde.core.ui.stage.NoteColor
import tm.perde.core.ui.stage.StageState

/**
 * Runs a song: moves its clock, hands the notes the app plays to the audio engine ahead of time,
 * and keeps the stage in step. Call [frame] once per displayed frame, on the main thread.
 *
 * What is seen and what is heard line up because notes are handed over earlier by exactly the
 * output latency of the device.
 */
class SongPlayer(
    private val audio: PianoAudio,
    private val stage: StageState,
    val session: GameSession,
) : FallingNotes {
    private val song: Song = session.song

    override val notes: List<SongNote> = song.notes
    override val barLines: List<Long> = song.barLines
    override var songTime: Long = -LEAD_IN
        private set
    override var window: Long = (WINDOW * session.speed).toLong()
        private set

    var playing = false
        private set
    var finished = false
        private set

    /** Section to repeat, in song time. Both ends are set or neither is. */
    var loop: LongRange? = null
        set(value) {
            field = value
            if (value != null && songTime !in value) seek(value.first)
        }

    /** Time of the previous frame; 0 until the first one after [play]. */
    private var lastNanos = 0L
    private var nextToSchedule = 0
    private var nextPedal = 0
    private var nextToLight = 0
    private val lit = ArrayList<SongNote>()
    private val longest: Long = notes.maxOfOrNull { it.duration } ?: 0

    override fun isAutomatic(hand: Hand) = !session.isPractised(hand)
    override fun isFaint(hand: Hand) = isAutomatic(hand) && session.mode != GameMode.Watch
    override fun status(index: Int) = session.status(index)

    /** A binary search back to where the longest possible note could still be sounding. */
    override fun firstVisible(): Int = indexAt(songTime - longest - 500_000)

    private fun indexAt(time: Long): Int {
        var low = 0
        var high = notes.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (notes[middle].start < time) low = middle + 1 else high = middle
        }
        return low
    }

    /** Song time starts moving with the next frame, so it only ever depends on the frame clock. */
    fun play() {
        if (finished) return
        playing = true
        lastNanos = 0
    }

    fun pause() {
        playing = false
        silence()
    }

    /** Jumps to [time], a moment early so that nobody is taken by surprise. */
    fun seek(time: Long) {
        silence()
        songTime = max(-LEAD_IN, time - (RUN_UP * session.speed).toLong())
        finished = false
        session.skipTo(time)
        nextToSchedule = indexAt(time)
        nextToLight = nextToSchedule
        nextPedal = song.pedal.indexOfFirst { it.time >= time }.let { if (it < 0) song.pedal.size else it }
    }

    private fun silence() {
        audio.stopSong()
        for (n in lit) stage.noteOff(n.note)
        lit.clear()
        // What was handed over but not heard yet has to be handed over again.
        nextToSchedule = indexAt(songTime)
        nextPedal = song.pedal.indexOfFirst { it.time >= songTime }.let { if (it < 0) song.pedal.size else it }
        nextToLight = nextToSchedule
    }

    /** Song time at a moment in the recent past, for judging a touch by its own time stamp. */
    fun timeAt(nanos: Long): Long {
        if (!playing || lastNanos == 0L) return songTime
        val back = min(150_000_000L, max(0L, lastNanos - nanos))
        val ahead = min(50_000_000L, max(0L, nanos - lastNanos))
        val time = songTime + ((ahead - back) / 1000 * session.speed).toLong()
        return session.gate()?.let { min(it, time) } ?: time
    }

    /** Returns whether the song is running. */
    fun frame(nanos: Long, onMiss: (note: Int) -> Unit = {}): Boolean {
        if (!playing) return false
        if (lastNanos == 0L) lastNanos = nanos
        val passed = min(max(0L, nanos - lastNanos), 100_000_000L)
        lastNanos = nanos
        val gate = session.gate()
        val next = songTime + (passed / 1000 * session.speed).toLong()
        songTime = if (gate != null) min(next, gate) else next
        session.advance(songTime, onMiss)
        light()
        schedule(nanos, session.gate())
        loop?.let { if (songTime >= it.last) seek(it.first) }
        if (songTime > song.duration + ENDING) {
            playing = false
            finished = true
            for (n in lit) stage.noteOff(n.note)
            lit.clear()
        }
        return true
    }

    private fun schedule(nanos: Long, gate: Long?) {
        // While the song waits for the player, nothing from the gate on may sound yet.
        val limit = songTime + (AHEAD * session.speed).toLong()
        fun due(time: Long) =
            nanos + ((time - songTime) * 1000 / session.speed).toLong() - audio.outputLatencyNanos
        while (nextPedal < song.pedal.size) {
            val p = song.pedal[nextPedal]
            if (p.time > limit || (gate != null && p.time >= gate)) break
            audio.schedulePedal(p.down, due(p.time))
            nextPedal++
        }
        while (nextToSchedule < notes.size) {
            val n = notes[nextToSchedule]
            if (n.start > limit || (gate != null && n.start >= gate)) break
            nextToSchedule++
            if (session.isPractised(n.hand)) continue
            audio.scheduleNoteOn(n.note, n.velocity, due(n.start))
            audio.scheduleNoteOff(n.note, due(n.end))
        }
    }

    /** Presses the keys of the notes that the app plays itself. */
    private fun light() {
        lit.removeAll { n ->
            val over = n.end <= songTime
            if (over) stage.noteOff(n.note)
            over
        }
        while (nextToLight < notes.size && notes[nextToLight].start <= songTime) {
            val n = notes[nextToLight++]
            if (session.isPractised(n.hand) || n.end <= songTime) continue
            stage.noteOn(n.note, n.velocity, colorOf(n.hand))
            lit += n
        }
    }

    companion object {
        const val LEAD_IN = 2_600_000L
        const val WINDOW = 2_800_000L
        private const val RUN_UP = 1_500_000L
        private const val AHEAD = 260_000L
        private const val ENDING = 1_400_000L

        fun colorOf(hand: Hand) = if (hand == Hand.Right) NoteColor.RIGHT else NoteColor.LEFT
    }
}
