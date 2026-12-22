package tm.perde.feature.piano

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import tm.perde.core.audio.PianoAudio
import tm.perde.core.midi.Hand
import tm.perde.core.midi.PedalChange
import tm.perde.core.midi.PianoRange
import tm.perde.core.midi.Song
import tm.perde.core.midi.SongNote
import tm.perde.core.ui.stage.NoteColor
import tm.perde.core.ui.stage.StageState

enum class LoopPhase {
    Empty,

    /** Recording begins with the first note. */
    Armed,
    Recording,
    Playing,

    /** The loop plays and what the player adds joins it. */
    Overdubbing,
}

data class LoopState(val phase: LoopPhase = LoopPhase.Empty, val layers: Int = 0)

/**
 * Repeats what was played and lets the player add layer upon layer.
 *
 * With the drums or the metronome running, a loop is a whole number of bars and follows their
 * clock. Without them it is exactly as long as it was played. Main thread only.
 */
class Looper(
    private val audio: PianoAudio,
    private val stage: StageState,
    private val onChange: (LoopState) -> Unit,
    /** Hears the notes of the loop as they sound, so that a recording can include them. */
    private val listener: (note: Int, velocity: Float, timeNanos: Long) -> Unit = { _, _, _ -> },
) {
    /** [note] is the key and [pitch] what it sounds after transposing. Times are nanoseconds. */
    private class LoopNote(val note: Int, val pitch: Int, val velocity: Float, var at: Long, var length: Long)
    private class Open(val pitch: Int, val velocity: Float, val start: Long)
    private class Light(val note: LoopNote, val on: Long, val off: Long, var lit: Boolean = false)

    private val layers = ArrayList<ArrayList<LoopNote>>()
    private val open = arrayOfNulls<Open>(128)
    private val lights = ArrayList<Light>()

    private var phase = LoopPhase.Empty

    /** When the current pass began, and how long a pass is; 0 until the first one is closed. */
    private var start = 0L
    private var length = 0L
    private var handedOver = 0L

    /** Bars in the loop; 0 for a loop without a beat. */
    private var bars = 0
    private var barLength = 0L

    /** Pedal of the player, which holds the notes of the loop as well. */
    var pedal = false
        set(value) {
            if (field == value) return
            field = value
            if (running) audio.schedulePedal(value, System.nanoTime())
        }

    val running: Boolean get() = phase == LoopPhase.Playing || phase == LoopPhase.Overdubbing
    val state: LoopState get() = LoopState(phase, layers.size)

    /** The one big button. [bar] is the length of a bar while something keeps the beat, else 0. */
    fun press(now: Long, bar: Long) {
        when (phase) {
            LoopPhase.Empty -> phase = LoopPhase.Armed
            LoopPhase.Armed -> phase = LoopPhase.Empty
            LoopPhase.Recording -> close(now, bar)
            LoopPhase.Playing -> {
                if (layers.size >= MAX_LAYERS) return
                layers += ArrayList<LoopNote>()
                phase = LoopPhase.Overdubbing
            }
            LoopPhase.Overdubbing -> endOverdub(now)
        }
        onChange(state)
    }

    private fun begin(now: Long, bar: Long) {
        layers.clear()
        layers += ArrayList<LoopNote>()
        val line = audio.barNanos()
        start = if (bar > 0 && line > 0) {
            // A first note just ahead of the beat still belongs to the bar that it opens.
            line + floor((now - line + bar * EARLY) / bar).toLong() * bar
        } else {
            now
        }
        length = 0
        phase = LoopPhase.Recording
        onChange(state)
    }

    private fun close(now: Long, bar: Long) {
        for (note in open.indices) finish(note, now)
        if (layers.last().isEmpty()) {
            clear()
            return
        }
        barLength = bar
        bars = if (bar > 0) max(1, ((now - start).toDouble() / bar).roundToInt()) else 0
        length = if (bars > 0) bars * bar else max(MIN_LENGTH, now - start)
        for (n in layers.last()) n.at = Math.floorMod(n.at, length)
        phase = LoopPhase.Playing
        // The first pass has been played by hand; the loop takes over where it ends.
        start += length
        while (start + length <= now) start += length
        // A press just after the bar line must not cost the first note: it sounds at once.
        handedOver = max(start - 1, now - LATE)
        audio.schedulePedal(pedal, now)
        stage.wake()
    }

    private fun endOverdub(now: Long) {
        for (note in open.indices) finish(note, now)
        if (layers.last().isEmpty()) layers.removeAt(layers.lastIndex)
        phase = LoopPhase.Playing
    }

    /** Takes the newest layer away; without any left the loop is over. */
    fun undo(now: Long = System.nanoTime()) {
        open.fill(null)
        if (layers.size <= 1) {
            clear()
            return
        }
        layers.removeAt(layers.lastIndex)
        phase = LoopPhase.Playing
        restart(now)
        onChange(state)
    }

    /** Silences the loop and forgets it. */
    fun clear() {
        val sounding = running
        phase = LoopPhase.Empty
        layers.clear()
        open.fill(null)
        length = 0
        if (sounding) audio.stopSong()
        darken()
        onChange(state)
    }

    /** What was handed over still contains the layer that is gone. */
    private fun restart(now: Long) {
        audio.stopSong()
        darken()
        handedOver = now
        audio.schedulePedal(pedal, now)
    }

    private fun darken() {
        for (l in lights) if (l.lit) stage.noteOff(l.note.note)
        lights.clear()
    }

    fun onNoteOn(note: Int, pitch: Int, velocity: Float, timeNanos: Long, bar: Long) {
        if (phase == LoopPhase.Armed) begin(timeNanos, bar)
        if (phase != LoopPhase.Recording && phase != LoopPhase.Overdubbing) return
        finish(note, timeNanos)
        open[note] = Open(pitch, velocity, timeNanos)
    }

    fun onNoteOff(note: Int, timeNanos: Long) = finish(note, timeNanos)

    private fun finish(note: Int, now: Long) {
        val o = open[note] ?: return
        open[note] = null
        val layer = layers.lastOrNull() ?: return
        if (layer.size >= MAX_NOTES) return
        val held = max(MIN_NOTE, now - o.start)
        val at = o.start - start
        layer += LoopNote(
            note, o.pitch, o.velocity,
            if (length > 0) Math.floorMod(at, length) else at,
            if (length > 0) minOf(held, length - MIN_NOTE) else held,
        )
    }

    /** The beat got faster or slower: a loop that keeps to it does the same. */
    fun retime(bar: Long, now: Long = System.nanoTime()) {
        if (!running || bars == 0 || bar <= 0 || bar == barLength) return
        // Another kind of bar, such as a waltz under a loop in four, leaves the loop alone.
        val ratio = bar.toDouble() / barLength
        val position = (now - start) * ratio
        for (layer in layers) for (n in layer) {
            n.at = (n.at * ratio).roundToLong()
            n.length = (n.length * ratio).roundToLong()
        }
        barLength = bar
        length = bars * bar
        start = now - position.toLong()
        restart(now)
    }

    /** Where in the loop we are, 0..1; negative while there is nothing to show. */
    fun progress(now: Long): Float =
        if (length <= 0 || !running) -1f else (Math.floorMod(now - start, length).toDouble() / length).toFloat()

    /** Hands over the notes that are due soon. Returns whether the loop is running. */
    fun frame(now: Long): Boolean {
        if (phase == LoopPhase.Recording && now - start > MAX_LENGTH) press(now, 0)
        if (!running || length <= 0) return phase == LoopPhase.Recording
        val until = now + AHEAD
        if (handedOver < now - AHEAD) handedOver = now // frames were missing for a while
        while (handedOver < until) {
            val end = start + length
            handOver(handedOver, minOf(until, end - 1))
            handedOver = minOf(until, end - 1)
            if (until < end) break
            start = follow(end)
            handedOver = start - 1
        }
        light(now)
        return true
    }

    /** Clocks of sound and system drift apart, so every pass starts on the bar line of the drums. */
    private fun follow(next: Long): Long {
        val line = audio.barNanos()
        if (bars == 0 || line <= 0 || barLength <= 0) return next
        val near = line + ((next - line).toDouble() / barLength).roundToLong() * barLength
        return if (abs(near - next) < barLength / 3) near else next
    }

    private fun handOver(from: Long, to: Long) {
        for (layer in layers) for (n in layer) {
            val due = start + n.at
            if (due <= from || due > to) continue
            audio.scheduleNoteOn(n.pitch, n.velocity, due)
            audio.scheduleNoteOff(n.pitch, due + n.length)
            lights += Light(n, due, due + n.length)
        }
    }

    private fun light(now: Long) {
        val each = lights.iterator()
        while (each.hasNext()) {
            val l = each.next()
            if (!l.lit && l.on <= now) {
                l.lit = true
                stage.noteOn(l.note.note, l.note.velocity, NoteColor.LEFT)
                listener(l.note.pitch, l.note.velocity, l.on)
            }
            if (l.off <= now) {
                stage.noteOff(l.note.note)
                listener(l.note.pitch, 0f, l.off)
                each.remove()
            }
        }
    }

    /** A few passes of the loop as a song, or null when there is none. */
    fun toSong(title: String): Song? {
        if (length <= 0 || layers.all { it.isEmpty() }) return null
        val passes = (SAVED_LENGTH / length).toInt().coerceIn(2, 16)
        val notes = (0 until passes).flatMap { pass ->
            layers.flatMap { layer ->
                layer.map {
                    val at = (pass * length + it.at) / 1000
                    SongNote(it.pitch.coerceIn(PianoRange.FIRST, PianoRange.LAST), at, it.length / 1000, it.velocity, if (it.pitch < 60) Hand.Left else Hand.Right)
                }
            }
        }.sortedWith(Song.noteOrder)
        val lines = if (bars > 0) (0..passes * bars).map { it * barLength / 1000 } else emptyList()
        val pedals = if (pedal) listOf(PedalChange(0, true), PedalChange(passes * length / 1000, false)) else emptyList()
        return Song(title, notes, pedals, lines)
    }

    companion object {
        const val MAX_LAYERS = 12
        private const val MAX_NOTES = 600
        private const val EARLY = 0.08
        private const val LATE = 150_000_000L
        private const val AHEAD = 260_000_000L
        private const val MIN_NOTE = 30_000_000L
        private const val MIN_LENGTH = 300_000_000L
        private const val MAX_LENGTH = 120_000_000_000L
        private const val SAVED_LENGTH = 40_000_000_000L
    }
}
