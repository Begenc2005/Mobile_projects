package tm.perde.core.ui.keyboard

import android.os.Build
import android.view.InputDevice
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import tm.perde.core.midi.NoteNaming
import tm.perde.core.midi.NoteSink
import tm.perde.core.ui.preferences.TouchCurve
import tm.perde.core.ui.stage.StageState
import tm.perde.core.ui.theme.InstrumentSans
import tm.perde.core.ui.theme.LocalPerdeColors

/** The keys, all on one canvas. What lights up is up to [stage]; what sounds, to [notes]. */
@Composable
fun PianoKeyboard(
    notes: NoteSink,
    stage: StageState,
    viewport: KeyboardViewport,
    naming: NoteNaming,
    touchCurve: TouchCurve,
    description: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPerdeColors.current
    val view = LocalView.current
    val textMeasurer = rememberTextMeasurer(cacheSize = 64)
    val tracker = remember(notes) { TouchTracker(notes) }
    tracker.curve = touchCurve

    // Deliver finger movement as it happens instead of once per frame, for tighter glissandi.
    DisposableEffect(view) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            view.requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_POINTER)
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
            .keyboardTouch(tracker, viewport)
            .drawWithCache {
                val painter = KeyboardPainter(size, colors, naming, textMeasurer, InstrumentSans, this)
                onDrawBehind {
                    stage.frame // redraw whenever something moves
                    val keys = KeyboardGeometry(
                        size.width, size.height, viewport.firstWhite, viewport.visibleWhites,
                    )
                    with(painter) { drawKeyboard(keys, stage) }
                }
            },
    )
}
