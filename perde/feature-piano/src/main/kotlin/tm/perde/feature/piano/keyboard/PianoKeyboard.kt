package tm.perde.feature.piano.keyboard

import android.os.Build
import android.view.InputDevice
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import kotlinx.coroutines.channels.Channel
import tm.perde.core.audio.NoteSink
import tm.perde.core.midi.NoteNaming
import tm.perde.core.ui.preferences.TouchCurve
import tm.perde.core.ui.theme.InstrumentSans
import tm.perde.core.ui.theme.LocalPerdeColors

/**
 * The whole keyboard on one canvas.
 *
 * [firstWhite] is the leftmost visible white key (0..51) and [visibleWhites] how many fit.
 */
@Composable
fun PianoKeyboard(
    notes: NoteSink,
    firstWhite: Float,
    visibleWhites: Float,
    naming: NoteNaming,
    touchCurve: TouchCurve,
    description: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPerdeColors.current
    val view = LocalView.current
    val textMeasurer = rememberTextMeasurer(cacheSize = 0)
    val motion = remember { KeyMotion() }
    val tracker = remember(notes, motion) {
        TouchTracker(
            object : NoteSink {
                override fun noteOn(note: Int, velocity: Float, eventTimeNanos: Long) {
                    notes.noteOn(note, velocity, eventTimeNanos) // sound first, picture second
                    motion.press(note)
                }

                override fun noteOff(note: Int) {
                    notes.noteOff(note)
                    motion.release(note)
                }
            },
        )
    }
    tracker.curve = touchCurve

    LaunchedEffect(motion) {
        val wakeUps = Channel<Unit>(Channel.CONFLATED)
        motion.wake = { wakeUps.trySend(Unit) }
        while (true) {
            wakeUps.receive()
            var last = withFrameNanos { it }
            var moving = motion.step(FIRST_STEP)
            while (moving) {
                val now = withFrameNanos { it }
                moving = motion.step((now - last) / 1e9f)
                last = now
            }
        }
    }

    // Deliver finger movement as it happens instead of once per frame, for tighter glissandi.
    DisposableEffect(view) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            view.requestUnbufferedDispatch(InputDevice.SOURCE_TOUCHSCREEN)
        }
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                view.requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_NONE)
            }
        }
    }

    Spacer(
        modifier
            .semantics { contentDescription = description }
            .systemGestureExclusion()
            .keyboardTouch(tracker, firstWhite, visibleWhites)
            .drawWithCache {
                val feltHeight = FELT_HEIGHT.toPx()
                val geometry = KeyboardGeometry(size.width, size.height, firstWhite, visibleWhites)
                val painter = KeyboardPainter(
                    geometry = geometry,
                    colors = colors,
                    naming = naming,
                    textMeasurer = textMeasurer,
                    fontFamily = InstrumentSans,
                    feltHeight = feltHeight,
                    density = this,
                )
                onDrawBehind {
                    motion.frame // redraw whenever a key moves
                    with(painter) { drawKeyboard(motion) }
                }
            },
    )
}

private const val FIRST_STEP = 1f / 120f
