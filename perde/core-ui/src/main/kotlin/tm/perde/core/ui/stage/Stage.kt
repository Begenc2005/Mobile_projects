package tm.perde.core.ui.stage

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.channels.Channel
import tm.perde.core.midi.NoteNaming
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
    naming: NoteNaming = NoteNaming.Off,
) {
    val colors = LocalPerdeColors.current
    val density = LocalDensity.current.density
    val trusted = rememberRich(colors.id.name)
    val rich = remember(colors, trusted) { Scene.create(colors, density, trusted) }
    // Takes over on a phone that cannot keep up with the shader.
    val light = remember(colors) { lazy(LazyThreadSafetyMode.NONE) { Scene.create(colors, density, rich = false) } }
    val input = remember { SceneInput() }
    state.spark = colors.spark
    // A new scene fades in from the dark, as between two acts.
    val shade = remember { Animatable(0f) }
    var shown by remember { mutableStateOf(colors) }
    LaunchedEffect(colors) {
        if (shown == colors) return@LaunchedEffect
        shown = colors
        state.wake()
        shade.snapTo(1f)
        shade.animateTo(0f, tween(650))
    }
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
                val painter = StagePainter(colors, size.width, size.height, density, naming)
                onDrawBehind {
                    state.frame
                    val keys = KeyboardGeometry(
                        size.width, size.height, viewport.firstWhite, viewport.visibleWhites,
                    )
                    drawIntoCanvas {
                        val canvas = it.nativeCanvas
                        state.describe(input, keys)
                        val scene = if (state.quality < SIMPLE_BELOW) light.value else rich
                        scene.draw(canvas, size.width, size.height, input)
                        painter.draw(canvas, state, keys, falling)
                    }
                    if (shade.value > 0f) drawRect(colors.lacquer, alpha = shade.value)
                }
            },
    )
}

private const val SIMPLE_BELOW = 0.5f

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
            var lastClock = System.nanoTime()
            var alive = true
            while (alive) {
                if (state.idle) withFrameNanos { } // half the frames for a scene nobody is playing in
                val now = withFrameNanos { it }
                val clock = System.nanoTime()
                val busy = frame(now)
                alive = state.step((now - last) / 1e9f, level()) || busy
                // By the wall clock: that is what the player sees, whatever the frame clock says.
                watchdog.frame(clock - lastClock, state.idle)
                lastClock = clock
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
    private var hopeless = 0

    /** Once the rich scene has proved too much, it stays away instead of flickering back and forth. */
    private var ceiling = 1f

    /** [resting] frames come at half the pace on purpose, so only a crawl counts against them. */
    fun frame(nanos: Long, resting: Boolean = false) {
        if (nanos <= 0) return
        // A phone at under ten frames a second needs help now, not after two seconds of statistics.
        if (nanos > 100_000_000) {
            if (++hopeless >= 6) {
                hopeless = 0
                lower(0.55f)
            }
            return
        }
        if (resting) return
        if (nanos in 6_000_000 until shortest) shortest = nanos
        if (nanos > shortest * 17 / 10) late++
        if (++frames < 120) return
        if (late > 18) {
            lower(0.25f)
        } else if (late < 3) {
            state.quality = (state.quality + 0.05f).coerceAtMost(ceiling)
        }
        frames = 0
        late = 0
        hopeless = 0
    }

    private fun lower(by: Float) {
        state.quality = (state.quality - by).coerceAtLeast(0.25f)
        if (state.quality < SIMPLE_BELOW) ceiling = SIMPLE_BELOW - 0.05f
    }
}
