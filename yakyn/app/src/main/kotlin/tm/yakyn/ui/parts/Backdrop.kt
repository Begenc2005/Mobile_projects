package tm.yakyn.ui.parts

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import tm.yakyn.ui.theme.Light
import tm.yakyn.ui.theme.Motion
import tm.yakyn.ui.theme.Shapes
import tm.yakyn.ui.theme.Yakyn

/**
 * The evening sky behind everything. It stands still, and drifts to another arrangement when the
 * person goes somewhere else in the app. The more people are around, the warmer it gets.
 */
@Composable
fun Modifier.backdrop(place: Int, light: Light = Yakyn.light, warmth: Float = 0.5f): Modifier {
    val palette = Yakyn.palette
    val spots = remember(place) { ARRANGEMENTS[place.mod(ARRANGEMENTS.size)] }
    val first by animateOffsetAsState(spots[0], Motion.calm(), label = "first")
    val second by animateOffsetAsState(spots[1], Motion.calm(), label = "second")
    val third by animateOffsetAsState(spots[2], Motion.calm(), label = "third")
    val glow by animateFloatAsState(0.35f + 0.65f * warmth.coerceIn(0f, 1f), Motion.calm(), label = "warmth")
    return drawWithCache {
        val sky = Brush.verticalGradient(listOf(palette.sky, palette.ground))
        val strength = if (palette.dark) 1f else 1.25f
        val blue = if (palette.dark) Color(0xFF2A6C97) else Color(0xFFA9D4F2)
        val deep = if (palette.dark) Color(0xFF1A4766) else Color(0xFFC9E3F5)
        onDrawBehind {
            drawRect(sky)
            spot(blue, first, 0.95f, 0.50f * strength)
            spot(deep, second, 1.1f, 0.75f * strength)
            spot(light.deep, third, 0.9f, (if (palette.dark) 0.30f else 0.34f) * glow)
        }
    }
}

private fun DrawScope.spot(color: Color, at: Offset, reach: Float, alpha: Float) {
    val center = Offset(at.x * size.width, at.y * size.height)
    val radius = size.width * reach
    drawCircle(
        Brush.radialGradient(
            0f to color.copy(alpha = alpha.coerceIn(0f, 1f)),
            0.45f to color.copy(alpha = (alpha * 0.42f).coerceIn(0f, 1f)),
            1f to color.copy(alpha = 0f),
            center = center,
            radius = radius,
        ),
        radius,
        center,
        blendMode = BlendMode.SrcOver,
    )
}

private val ARRANGEMENTS = listOf(
    listOf(Offset(0.1f, 0.05f), Offset(1.0f, 0.42f), Offset(0.82f, 1.04f)),
    listOf(Offset(0.95f, 0.02f), Offset(0.05f, 0.7f), Offset(0.5f, 0.30f)),
    listOf(Offset(0.5f, -0.05f), Offset(0.0f, 0.45f), Offset(0.1f, 1.02f)),
    listOf(Offset(0.0f, 0.35f), Offset(0.95f, 0.85f), Offset(0.9f, 0.04f)),
    listOf(Offset(0.0f, 0.12f), Offset(1.0f, 0.62f), Offset(0.95f, -0.02f)),
)

/** A faint field of octagons, woven like a carpet. Only used as a wallpaper in chats. */
@Composable
fun Modifier.weave(): Modifier {
    val palette = Yakyn.palette
    return drawWithCache {
        val cell = 58.dp.toPx()
        val shape = Shapes.octagon(Size(cell * 0.8f, cell * 0.8f))
        val small = Shapes.octagon(Size(cell * 0.22f, cell * 0.22f))
        val color = palette.ink.copy(alpha = if (palette.dark) 0.045f else 0.05f)
        val stroke = Stroke(1.2.dp.toPx())
        onDrawBehind {
            val columns = (size.width / cell).toInt() + 2
            val rows = (size.height / cell).toInt() + 2
            for (row in 0 until rows) for (column in 0 until columns) {
                translate(column * cell - cell * 0.4f, row * cell - cell * 0.4f) { drawPath(shape, color, style = stroke) }
                translate(column * cell + cell * 0.39f, row * cell + cell * 0.39f) { drawPath(small, color) }
            }
        }
    }
}
