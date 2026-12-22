package tm.perde.feature.piano.keyboard

import tm.perde.core.audio.NoteSink
import tm.perde.core.ui.preferences.TouchCurve

/**
 * Turns pointer events into notes: any number of fingers up to [MAX_POINTERS], glissando when a
 * finger slides, and correct releases when two fingers share a key.
 *
 * It talks to the audio engine directly from the touch event and never waits for a frame.
 */
class TouchTracker(private val notes: NoteSink) {
    var geometry: KeyboardGeometry? = null
    var curve: TouchCurve = TouchCurve.Balanced

    private val pointers = LongArray(MAX_POINTERS)
    private val keys = IntArray(MAX_POINTERS) { FREE }

    fun down(pointer: Long, x: Float, y: Float, timeNanos: Long) {
        var slot = slotOf(pointer)
        if (slot < 0) slot = keys.indexOf(FREE)
        if (slot < 0) return
        release(slot)
        pointers[slot] = pointer
        keys[slot] = OFF_KEYBOARD
        moveSlot(slot, x, y, timeNanos)
    }

    fun move(pointer: Long, x: Float, y: Float, timeNanos: Long) {
        val slot = slotOf(pointer)
        if (slot >= 0) moveSlot(slot, x, y, timeNanos)
    }

    fun up(pointer: Long) {
        val slot = slotOf(pointer)
        if (slot < 0) return
        release(slot)
        keys[slot] = FREE
    }

    fun releaseAll() {
        for (slot in keys.indices) {
            release(slot)
            keys[slot] = FREE
        }
    }

    private fun moveSlot(slot: Int, x: Float, y: Float, timeNanos: Long) {
        val geometry = geometry ?: return
        val note = geometry.noteAt(x, y)
        val current = keys[slot]
        if (note == current || (note == KeyboardGeometry.NO_KEY && current == OFF_KEYBOARD)) return
        release(slot)
        if (note == KeyboardGeometry.NO_KEY) return
        keys[slot] = note
        notes.noteOn(note, curve.velocityAt(geometry.depthOf(note, y)), timeNanos)
    }

    /** Lifts the slot's finger off its key; the note ends once no other finger holds it. */
    private fun release(slot: Int) {
        val note = keys[slot]
        if (note < 0) return
        keys[slot] = OFF_KEYBOARD
        if (keys.none { it == note }) notes.noteOff(note)
    }

    private fun slotOf(pointer: Long): Int {
        for (slot in keys.indices) {
            if (keys[slot] != FREE && pointers[slot] == pointer) return slot
        }
        return -1
    }

    companion object {
        const val MAX_POINTERS = 32
        private const val FREE = -2
        private const val OFF_KEYBOARD = -1
    }
}
