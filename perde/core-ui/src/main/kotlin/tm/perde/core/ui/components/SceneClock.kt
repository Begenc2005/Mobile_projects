package tm.perde.core.ui.components

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/** Holds every small scene at one moment, for screenshots. */
val LocalStillAt = staticCompositionLocalOf<Float?> { null }

/** Seconds that pass while something small on the screen should move. Half the frames will do. */
@Composable
fun sceneClock(moving: Boolean): () -> Float {
    val still = LocalStillAt.current
    var time by remember { mutableFloatStateOf(still ?: 0f) }
    if (moving && still == null) {
        LaunchedEffect(Unit) {
            val start = withInfiniteAnimationFrameNanos { it }
            while (true) {
                withInfiniteAnimationFrameNanos { }
                time = (withInfiniteAnimationFrameNanos { it } - start) / 1e9f
            }
        }
    }
    return { time }
}
