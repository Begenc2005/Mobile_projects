package tm.perde.core.ui.stage

import android.provider.Settings
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.channels.Channel
import tm.perde.core.ui.keyboard.KeyboardGeometry
import tm.perde.core.ui.keyboard.KeyboardViewport
import tm.perde.core.ui.theme.LocalPerdeColors

/**
 * The space above the keys. Drag sideways to move along the keyboard, pinch to zoom: fingers here
 * never play, so the gestures cannot be confused with notes.
 */
@Composable
fun Stage(
    state: StageState,
    viewport: KeyboardViewport,
    modifier: Modifier = Modifier,
    falling: FallingNotes? = null,
) {
    val colors = LocalPerdeColors.current
    val curtain = remember(colors) { Curtain.create(colors) }
    Spacer(
        modifier
            .clipToBounds()
            .pointerInput(viewport) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    viewport.scrollBy(-pan.x / size.width * viewport.visibleWhites)
                    if (zoom != 1f) viewport.zoomBy(zoom, centroid.x / size.width)
                }
            }
            .drawWithCache {
                val painter = StagePainter(colors, size.width, size.height, density)
                onDrawBehind {
                    state.frame
                    val keys = KeyboardGeometry(
                        size.width, size.height, viewport.firstWhite, viewport.visibleWhites,
                    )
                    drawIntoCanvas {
                        val canvas = it.nativeCanvas
                        curtain.draw(canvas, size.width, size.height, state.time, state.energy)
                        painter.draw(canvas, state, keys, falling)
                    }
                }
            },
    )
}

/**
 * Runs the animation while something moves and sleeps otherwise. [onFrame] is called first in
 * every frame and returns true to keep the loop awake, as a running song does.
 */
@Composable
fun StageLoop(state: StageState, loudness: () -> Float, onFrame: (nanos: Long) -> Boolean = { false }) {
    val level by rememberUpdatedState(loudness)
    val frame by rememberUpdatedState(onFrame)
    val context = LocalContext.current
    LaunchedEffect(state) {
        // The system-wide "remove animations" switch counts as a wish for calm.
        val scale = Settings.Global.getFloat(
            context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
        )
        if (scale == 0f) state.calm = true

        val wakeUps = Channel<Unit>(Channel.CONFLATED)
        state.wake = { wakeUps.trySend(Unit) }
        state.keys.wake = state.wake
        val watchdog = FrameWatchdog(state)
        while (true) {
            var last = withFrameNanos { it }
            var alive = true
            while (alive) {
                val now = withFrameNanos { it }
                val busy = frame(now)
                alive = state.step((now - last) / 1e9f, level()) || busy
                watchdog.frame(now - last)
                last = now
            }
            wakeUps.receive()
        }
    }
}

/** Thins out the effects when frames are late, long before the sound could be affected. */
internal class FrameWatchdog(private val state: StageState) {
    private var shortest = 34_000_000L
    private var late = 0
    private var frames = 0

    fun frame(nanos: Long) {
        if (nanos <= 0 || nanos > 250_000_000) return // asleep in between, not slow
        if (nanos in 6_000_000 until shortest) shortest = nanos
        if (nanos > shortest * 17 / 10) late++
        if (++frames < 120) return
        if (late > 18) {
            state.quality = (state.quality - 0.25f).coerceAtLeast(0.25f)
        } else if (late < 3) {
            state.quality = (state.quality + 0.05f).coerceAtMost(1f)
        }
        frames = 0
        late = 0
    }
}
