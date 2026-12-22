package tm.perde.feature.piano.keyboard

import kotlin.math.pow
import tm.perde.core.ui.preferences.TouchCurve

private const val MIN_VELOCITY = 0.18f

/** Touches in the last few percent of a key already count as full strength. */
private const val FULL_DEPTH = 0.94f

/** Turns the touch position along the key (0 back, 1 front) into a strike velocity. */
fun TouchCurve.velocityAt(depth: Float): Float {
    val exponent = when (this) {
        TouchCurve.Light -> 0.55f
        TouchCurve.Balanced -> 1f
        TouchCurve.Firm -> 1.8f
    }
    val x = (depth / FULL_DEPTH).coerceIn(0f, 1f)
    return MIN_VELOCITY + (1f - MIN_VELOCITY) * x.pow(exponent)
}
