package tm.perde.core.ui.keyboard

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import kotlin.math.max
import kotlinx.coroutines.Job
import tm.perde.core.midi.PianoRange
import tm.perde.core.midi.isBlackKey

/** Which part of the 88 keys is on screen, in white keys. Always valid. */
@Stable
class KeyboardViewport(first: Float, visible: Float) {
    var firstWhite by mutableFloatStateOf(0f)
        private set
    var visibleWhites by mutableFloatStateOf(MAX)
        private set

    init {
        show(first, visible)
    }

    /** The keyboard rolling on after a swipe. */
    internal var rolling: Job? = null

    /** A finger on the keys, or anywhere else that moves them, stops the roll. */
    internal fun halt() {
        rolling?.cancel()
        rolling = null
    }

    fun show(first: Float, visible: Float) {
        visibleWhites = visible.coerceIn(MIN, MAX)
        firstWhite = first.coerceIn(0f, MAX - visibleWhites)
    }

    fun scrollBy(whites: Float) = show(firstWhite + whites, visibleWhites)

    /** [anchor] is the fraction of the width that stays where it is. */
    fun zoomBy(factor: Float, anchor: Float) {
        val fixed = firstWhite + anchor * visibleWhites
        val visible = (visibleWhites / factor).coerceIn(MIN, MAX)
        show(fixed - anchor * visible, visible)
    }

    fun centerOn(white: Float) = show(white - visibleWhites / 2, visibleWhites)

    /** Shows the notes from [low] to [high] with a key to spare on each side. */
    fun fit(low: Int, high: Int, atLeast: Float) {
        val from = whiteBelow(low) - 1f
        val to = whiteBelow(high) + 2f
        val visible = max(atLeast, to - from)
        show((from + to - visible) / 2, visible)
    }

    private fun whiteBelow(note: Int): Float {
        val n = note.coerceIn(PianoRange.FIRST, PianoRange.LAST)
        val white = if (isBlackKey(n)) n - 1 else n
        return KeyboardGeometry.whiteIndexOf(white).toFloat()
    }

    companion object {
        const val MIN = 7f
        const val MAX = PianoRange.WHITE_COUNT.toFloat()

        val Saver: Saver<KeyboardViewport, Any> = listSaver(
            save = { listOf(it.firstWhite, it.visibleWhites) },
            restore = { KeyboardViewport(it[0], it[1]) },
        )
    }
}
