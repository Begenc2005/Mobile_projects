package tm.yakyn.ui.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import tm.yakyn.ui.theme.Shapes
import tm.yakyn.ui.theme.Type
import tm.yakyn.ui.theme.Yakyn
import tm.yakyn.ui.theme.frosted
import tm.yakyn.ui.theme.lifted

class LiftAction(val icon: Int, val text: String, val dangerous: Boolean = false, val onClick: () -> Unit)

/**
 * The menu for something that was held down: the thing itself rises from the page, everything else
 * goes out of focus, and the choices unfold next to it.
 */
@Composable
fun LiftMenu(
    /** Where it was on the screen, or null when nothing is lifted. */
    bounds: Rect?,
    onDismiss: () -> Unit,
    actions: List<LiftAction>,
    alignEnd: Boolean = false,
    above: (@Composable () -> Unit)? = null,
    preview: @Composable () -> Unit,
) = FullOverlay(bounds != null, onDismiss) {
    val from = remember { bounds ?: Rect.Zero }
    val progress = LocalOverlayProgress.current
    val insets = WindowInsets.safeDrawing
    val palette = Yakyn.palette
    Box(
        Modifier.fillMaxSize().frosted(LocalOverlayHaze.current, tint = palette.ground.copy(alpha = 0.42f), radius = 18.dp)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
    ) {
        Layout(
            content = {
                Box(Modifier.clickable(null, null) {}) { preview() }
                Box { above?.invoke() }
                Column(
                    Modifier
                        .graphicsLayer {
                            val shown = progress.value
                            alpha = shown
                            scaleX = 0.8f + 0.2f * shown
                            scaleY = 0.8f + 0.2f * shown
                            transformOrigin = TransformOrigin(if (alignEnd) 1f else 0f, 0f)
                        }
                        .widthIn(min = 210.dp, max = 270.dp).lifted(Shapes.card, 18.dp).clip(Shapes.card)
                        .background(palette.surface.copy(alpha = 0.94f)).border(1.dp, palette.line, Shapes.card),
                ) {
                    for (action in actions) {
                        val color = if (action.dangerous) palette.danger else palette.ink
                        Row(
                            Modifier.fillMaxWidth().clickable(role = Role.Button) {
                                onDismiss()
                                action.onClick()
                            }.heightIn(min = 50.dp).padding(horizontal = 18.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Glyph(action.icon, color, size = 21.dp)
                            Text(action.text, style = Type.name, color = color)
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val gap = 10.dp.roundToPx()
            val edge = 14.dp.roundToPx()
            val top = insets.getTop(this) + edge
            val bottom = constraints.maxHeight - insets.getBottom(this) - edge
            val loose = Constraints(maxWidth = constraints.maxWidth - 2 * edge, maxHeight = bottom - top)
            val menu = measurables[2].measure(loose)
            val reactions = measurables[1].measure(loose)
            val room = bottom - top - menu.height - reactions.height - 2 * gap
            val item = measurables[0].measure(
                Constraints(
                    minWidth = from.width.roundToInt(), maxWidth = from.width.roundToInt().coerceAtLeast(1),
                    maxHeight = minOf(from.height.roundToInt(), room).coerceAtLeast(1),
                ),
            )
            val highest = top + reactions.height + gap
            val lowest = bottom - menu.height - gap - item.height
            val target = from.top.roundToInt().coerceIn(highest, maxOf(highest, lowest))
            layout(constraints.maxWidth, constraints.maxHeight) {
                val y = lerp(from.top, target.toFloat(), progress.value).roundToInt()
                fun x(width: Int) = (if (alignEnd) from.right.roundToInt() - width else from.left.roundToInt())
                    .coerceIn(edge, maxOf(edge, constraints.maxWidth - edge - width))
                item.place(from.left.roundToInt(), y)
                reactions.place(x(reactions.width), y - gap - reactions.height)
                menu.place(x(menu.width), y + item.height + gap)
            }
        }
    }
}

private fun lerp(start: Float, stop: Float, fraction: Float) = start + (stop - start) * fraction

/** Dark glass for things on top of pictures. */
val pictureGlass = Color(0x66081420)
