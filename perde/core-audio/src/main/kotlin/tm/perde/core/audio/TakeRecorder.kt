package tm.perde.core.audio

import tm.perde.core.midi.Hand
import tm.perde.core.midi.PedalChange
import tm.perde.core.midi.Song
import tm.perde.core.midi.SongNote

/**
 * Collects what the player plays, note by note with its own time stamps. The song starts with the
 * first note, however long the player takes to begin. Main thread only.
 */
class TakeRecorder : PlayerListener {
    private class Open(val start: Long, val velocity: Float)

    private val open = arrayOfNulls<Open>(128)
    private val notes = ArrayList<SongNote>()
    private val pedal = ArrayList<PedalChange>()
    private var pedalDown = false
    private var origin = 0L

    val isEmpty: Boolean get() = notes.isEmpty() && open.all { it == null }

    override fun onNoteOn(note: Int, velocity: Float, timeNanos: Long) {
        if (isEmpty) {
            origin = timeNanos
            if (pedalDown) pedal += PedalChange(0, true)
        }
        close(note, timeNanos)
        open[note] = Open(micros(timeNanos), velocity)
    }

    override fun onNoteOff(note: Int, timeNanos: Long) = close(note, timeNanos)

    fun onPedal(down: Boolean, timeNanos: Long) {
        if (down == pedalDown) return
        pedalDown = down
        if (!isEmpty) pedal += PedalChange(micros(timeNanos), down)
    }

    private fun micros(nanos: Long) = maxOf(0L, (nanos - origin) / 1000)

    private fun close(note: Int, timeNanos: Long) {
        val started = open[note] ?: return
        open[note] = null
        val length = maxOf(30_000L, micros(timeNanos) - started.start)
        // Below middle C counts as the left hand, so that a take can be practised by hand too.
        val hand = if (note < 60) Hand.Left else Hand.Right
        notes += SongNote(note, started.start, length, started.velocity, hand)
    }

    fun finish(title: String, timeNanos: Long): Song {
        for (note in open.indices) close(note, timeNanos)
        if (pedalDown && notes.isNotEmpty()) pedal += PedalChange(micros(timeNanos), false)
        return Song(title, notes.sortedWith(Song.noteOrder), pedal.toList())
    }
}
