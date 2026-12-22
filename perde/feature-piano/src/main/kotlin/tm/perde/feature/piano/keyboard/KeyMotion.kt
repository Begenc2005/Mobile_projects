package tm.perde.feature.piano.keyboard

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.min
import tm.perde.core.midi.PianoRange

/**
 * Spring-driven depth of all 88 keys, 0 = up and 1 = fully down.
 *
 * Drawing code reads [frame], so a moving key redraws the canvas without any recomposition.
 * [wake] starts the frame loop; the loop ends by itself once every key is at rest.
 */
@Stable
class KeyMotion {
    var frame by mutableIntStateOf(0)
        private set

    /** Called when a key starts moving while the loop is idle. */
    var wake: () -> Unit = {}

    private val depth = FloatArray(PianoRange.KEY_COUNT)
    private val speed = FloatArray(PianoRange.KEY_COUNT)
    private val target = FloatArray(PianoRange.KEY_COUNT)

    fun depthOf(note: Int): Float = depth[note - PianoRange.FIRST]

    fun press(note: Int) = aim(note, 1f)

    fun release(note: Int) = aim(note, 0f)

    private fun aim(note: Int, value: Float) {
        target[note - PianoRange.FIRST] = value
        wake()
    }

    /** Advances the springs and returns whether anything is still moving. */
    fun step(seconds: Float): Boolean {
        var moving = false
        var remaining = min(seconds, MAX_FRAME)
        while (remaining > 0f) {
            val dt = min(remaining, SUBSTEP)
            remaining -= dt
            moving = false
            for (key in depth.indices) {
                val offset = target[key] - depth[key]
                if (offset == 0f && speed[key] == 0f) continue
                if (abs(offset) < REST_OFFSET && abs(speed[key]) < REST_SPEED) {
                    depth[key] = target[key]
                    speed[key] = 0f
                    continue
                }
                val stiffness = if (target[key] > 0.5f) PRESS_STIFFNESS else RELEASE_STIFFNESS
                val damping = if (target[key] > 0.5f) PRESS_DAMPING else RELEASE_DAMPING
                speed[key] += (stiffness * offset - damping * speed[key]) * dt
                depth[key] += speed[key] * dt
                moving = true
            }
        }
        frame++
        return moving
    }

    private companion object {
        const val SUBSTEP = 1f / 480f
        const val MAX_FRAME = 1f / 20f
        const val REST_OFFSET = 0.002f
        const val REST_SPEED = 0.02f

        // Down fast and almost without overshoot, back up a little slower with a soft bounce.
        const val PRESS_STIFFNESS = 5200f
        const val PRESS_DAMPING = 120f
        const val RELEASE_STIFFNESS = 1500f
        const val RELEASE_DAMPING = 48f
    }
}
