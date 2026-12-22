package tm.perde.feature.piano.keyboard

import tm.perde.core.midi.PianoRange
import tm.perde.core.midi.isBlackKey

/**
 * Where the 88 keys are, for one size and one scroll position.
 *
 * [firstWhite] is the scroll offset in white keys and may be fractional. Lookups use precomputed
 * tables and allocate nothing, because they run for every touch event and every drawn frame.
 */
class KeyboardGeometry(
    val width: Float,
    val height: Float,
    val firstWhite: Float,
    val visibleWhites: Float,
) {
    val whiteWidth = width / visibleWhites
    val blackWidth = whiteWidth * BLACK_WIDTH
    val blackHeight = height * BLACK_HEIGHT

    fun left(note: Int): Float = if (isBlackKey(note)) {
        (blackCenter[note - PianoRange.FIRST] - firstWhite) * whiteWidth - blackWidth / 2
    } else {
        (whiteIndex[note - PianoRange.FIRST] - firstWhite) * whiteWidth
    }

    fun widthOf(note: Int): Float = if (isBlackKey(note)) blackWidth else whiteWidth

    fun isVisible(note: Int): Boolean {
        val left = left(note)
        return left < width && left + widthOf(note) > 0f
    }

    /** The key under a point, or [NO_KEY] outside the keyboard. */
    fun noteAt(x: Float, y: Float): Int {
        if (x < 0f || y < 0f || x >= width || y >= height) return NO_KEY
        val position = firstWhite + x / whiteWidth
        val white = position.toInt()
        if (position < 0f || white >= PianoRange.WHITE_COUNT) return NO_KEY
        val whiteNote = whiteNotes[white]
        if (y < blackHeight) {
            // Black keys are narrow, so their touch area reaches a little past their edges.
            val reach = BLACK_WIDTH / 2 * BLACK_TOUCH_REACH
            for (note in whiteNote - 1..whiteNote + 1) {
                if (note < PianoRange.FIRST || note > PianoRange.LAST || !isBlackKey(note)) continue
                val center = blackCenter[note - PianoRange.FIRST]
                if (position > center - reach && position < center + reach) return note
            }
        }
        return whiteNote
    }

    /** How far down its key a touch is: 0 at the back edge, 1 at the player's edge. */
    fun depthOf(note: Int, y: Float): Float {
        val length = if (isBlackKey(note)) blackHeight else height
        return (y / length).coerceIn(0f, 1f)
    }

    companion object {
        const val NO_KEY = -1
        private const val BLACK_WIDTH = 0.58f
        private const val BLACK_HEIGHT = 0.63f
        private const val BLACK_TOUCH_REACH = 1.12f

        private val whiteIndex = IntArray(PianoRange.KEY_COUNT)
        private val whiteNotes = IntArray(PianoRange.WHITE_COUNT)

        /** Centers of the black keys, in white-key units. Zero for white keys. */
        private val blackCenter = FloatArray(PianoRange.KEY_COUNT)

        init {
            var white = 0
            for (note in PianoRange.FIRST..PianoRange.LAST) {
                val key = note - PianoRange.FIRST
                if (isBlackKey(note)) {
                    // Real black keys are not centered on the gap, except for G sharp.
                    val offset = when (note % 12) {
                        1 -> -0.09f
                        3 -> 0.09f
                        6 -> -0.13f
                        10 -> 0.13f
                        else -> 0f
                    }
                    blackCenter[key] = white + offset
                } else {
                    whiteIndex[key] = white
                    whiteNotes[white++] = note
                }
            }
        }

        /** Position of a white key counted from the left end, 0..51. */
        fun whiteIndexOf(note: Int): Int = whiteIndex[note - PianoRange.FIRST]

        fun whiteNoteAt(index: Int): Int = whiteNotes[index.coerceIn(0, PianoRange.WHITE_COUNT - 1)]
    }
}
