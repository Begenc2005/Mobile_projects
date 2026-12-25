package tm.perde.core.ui.keyboard

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import tm.perde.core.midi.PianoRange
import tm.perde.core.midi.isBlackKey
import tm.perde.core.ui.stage.StageState
import tm.perde.core.ui.theme.LocalPerdeColors

/** All 88 keys at a glance, with the visible part marked. Tap or drag to go anywhere. */
@Composable
fun MiniMap(
    viewport: KeyboardViewport,
    stage: StageState,
    description: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPerdeColors.current
    Spacer(
        modifier
            .semantics {
                contentDescription = description
                val last = KeyboardViewport.MAX - viewport.visibleWhites
                progressBarRangeInfo = ProgressBarRangeInfo(viewport.firstWhite, 0f..maxOf(last, 0.01f))
                setProgress { target ->
                    viewport.show(target, viewport.visibleWhites)
                    true
                }
            }
            .pointerInput(viewport) {
                awaitEachGesture {
                    fun go(x: Float) = viewport.centerOn(x / size.width * KeyboardViewport.MAX)
                    val down = awaitFirstDown()
                    viewport.halt()
                    val white = down.position.x / size.width * KeyboardViewport.MAX
                    val grabbed = white - viewport.firstWhite in 0f..viewport.visibleWhites
                    // Grabbing the frame moves it from where it is; elsewhere it jumps there first.
                    if (!grabbed) go(down.position.x)
                    down.consume()
                    var last = down.position.x
                    drag(down.id) { change ->
                        viewport.scrollBy((change.position.x - last) / size.width * KeyboardViewport.MAX)
                        last = change.position.x
                        change.consume()
                    }
                }
            }
            .drawBehind {
                stage.frame
                val inset = 5.dp.toPx()
                val h = size.height - 2 * inset
                val keys = KeyboardGeometry(size.width, h, 0f, KeyboardViewport.MAX)
                val gap = 0.5.dp.toPx()
                for (pass in 0..1) {
                    for (note in PianoRange.FIRST..PianoRange.LAST) {
                        if (isBlackKey(note) != (pass == 1)) continue
                        val key = note - PianoRange.FIRST
                        val color = when {
                            stage.isDown(note) && stage.color[key] == 0 -> colors.glowMid
                            stage.isDown(note) -> if (stage.color[key] == 1) colors.rightHand else colors.leftHand
                            pass == 1 -> colors.ebony
                            else -> colors.ivoryShade
                        }
                        drawRect(
                            color,
                            Offset(keys.left(note) + gap / 2, inset),
                            Size(keys.widthOf(note) - gap, if (pass == 1) h * 0.6f else h),
                        )
                    }
                }
                val unit = size.width / KeyboardViewport.MAX
                val left = viewport.firstWhite * unit
                val width = viewport.visibleWhites * unit
                val shade = colors.lacquer.copy(alpha = 0.62f)
                drawRect(shade, Offset(0f, inset), Size(left, h))
                drawRect(shade, Offset(left + width, inset), Size(size.width - left - width, h))
                val stroke = 2.dp.toPx()
                drawRoundRect(
                    colors.accent,
                    Offset(left + stroke / 2, inset - 2.dp.toPx()),
                    Size(width - stroke, h + 4.dp.toPx()),
                    CornerRadius(4.dp.toPx()),
                    style = Stroke(stroke),
                )
            },
    )
}
