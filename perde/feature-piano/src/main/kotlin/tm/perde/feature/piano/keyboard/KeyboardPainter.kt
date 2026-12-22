package tm.perde.feature.piano.keyboard

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tm.perde.core.midi.NoteNaming
import tm.perde.core.midi.PianoRange
import tm.perde.core.midi.isBlackKey
import tm.perde.core.midi.octaveOf
import tm.perde.core.midi.pitchName
import tm.perde.core.ui.theme.PerdeColors

internal val FELT_HEIGHT = 5.dp

/** Draws the keys. Brushes, sizes and labels are built once per layout, never per frame. */
internal class KeyboardPainter(
    private val geometry: KeyboardGeometry,
    private val colors: PerdeColors,
    private val feltHeight: Float,
    naming: NoteNaming,
    textMeasurer: TextMeasurer,
    fontFamily: FontFamily,
    density: Density,
) {
    private val notes = (PianoRange.FIRST..PianoRange.LAST).filter(geometry::isVisible)
    private val whites = notes.filterNot(::isBlackKey).toIntArray()
    private val blacks = notes.filter(::isBlackKey).toIntArray()

    private val gap = with(density) { 0.75.dp.toPx() }
    private val whiteTravel = with(density) { 5.dp.toPx() }
    private val whiteLip = with(density) { 9.dp.toPx() }
    private val whiteCorner = CornerRadius(with(density) { 5.dp.toPx() })
    private val blackCorner = CornerRadius(with(density) { 4.dp.toPx() })
    private val blackTopCorner = CornerRadius(with(density) { 3.dp.toPx() })
    private val blackShadow = with(density) { 5.dp.toPx() }
    private val labelGap = with(density) { 9.dp.toPx() }

    private val whiteFace = Brush.verticalGradient(
        0f to colors.ivoryShade,
        0.16f to colors.ivory,
        1f to colors.ivory,
        endY = geometry.height,
    )
    private val whitePressShade = Brush.verticalGradient(
        0f to colors.keyBed.copy(alpha = 0.34f),
        0.35f to colors.keyBed.copy(alpha = 0.10f),
        1f to Color.Transparent,
        endY = geometry.height,
    )
    private val whitePressGlow = Brush.verticalGradient(
        0.25f to Color.Transparent,
        1f to colors.pressed.copy(alpha = 0.62f),
        endY = geometry.height,
    )
    private val blackTop = Brush.verticalGradient(
        0f to colors.ebony,
        0.75f to colors.ebonyTop,
        1f to colors.ebonyTop,
        endY = geometry.blackHeight,
    )
    private val blackPressGlow = Brush.verticalGradient(
        0.3f to Color.Transparent,
        1f to colors.pressed.copy(alpha = 0.75f),
        endY = geometry.blackHeight,
    )
    private val feltShadow = Brush.verticalGradient(
        0f to colors.keyBed.copy(alpha = 0.6f),
        1f to Color.Transparent,
        startY = feltHeight,
        endY = feltHeight * 3.2f,
    )

    private val labels: Array<TextLayoutResult?> = Array(whites.size) { i ->
        val name = pitchName(whites[i], naming)
        if (name.isEmpty()) return@Array null
        val isC = whites[i] % 12 == 0
        textMeasurer.measure(
            text = if (isC) name + octaveOf(whites[i]) else name,
            style = TextStyle(
                fontFamily = fontFamily,
                fontWeight = if (isC) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 12.sp,
                color = colors.ivoryLabel,
            ),
            maxLines = 1,
            softWrap = false,
        ).takeIf { it.size.width <= geometry.whiteWidth - 2 * gap }
    }

    fun DrawScope.drawKeyboard(motion: KeyMotion) {
        clipRect {
            drawRect(colors.keyBed)
            for (i in whites.indices) drawWhite(whites[i], labels[i], motion.depthOf(whites[i]))
            for (note in blacks) drawBlack(note, motion.depthOf(note))
            drawRect(colors.felt, size = Size(size.width, feltHeight))
            drawRect(
                feltShadow,
                topLeft = Offset(0f, feltHeight),
                size = Size(size.width, feltHeight * 2.2f),
            )
        }
    }

    private fun DrawScope.drawWhite(note: Int, label: TextLayoutResult?, depth: Float) {
        val left = geometry.left(note) + gap
        val width = geometry.whiteWidth - 2 * gap
        val alpha = depth.coerceIn(0f, 1f)
        // The front edge sinks: the face gets longer while the visible front lip gets shorter.
        val faceBottom = geometry.height - whiteLip + whiteTravel * depth
        val above = whiteCorner.y * 2
        drawRoundRect(
            colors.ivoryLip,
            topLeft = Offset(left, -above),
            size = Size(width, geometry.height + above - gap),
            cornerRadius = whiteCorner,
        )
        val faceTop = Offset(left, -above)
        val faceSize = Size(width, faceBottom + above)
        drawRoundRect(whiteFace, faceTop, faceSize, whiteCorner)
        if (alpha > 0f) {
            drawRoundRect(whitePressShade, faceTop, faceSize, whiteCorner, alpha = alpha)
            drawRoundRect(whitePressGlow, faceTop, faceSize, whiteCorner, alpha = alpha)
        }
        if (label != null) {
            drawText(
                label,
                topLeft = Offset(
                    left + (width - label.size.width) / 2,
                    faceBottom - labelGap - label.size.height,
                ),
            )
        }
    }

    private fun DrawScope.drawBlack(note: Int, depth: Float) {
        val left = geometry.left(note)
        val width = geometry.blackWidth
        val height = geometry.blackHeight
        val pressed = depth.coerceIn(0f, 1f)
        val above = blackCorner.y * 2
        // The raised key throws a shadow to the right; it shrinks as the key goes down.
        val shadow = blackShadow * (1f - 0.7f * depth)
        drawRoundRect(
            colors.keyBed,
            topLeft = Offset(left + shadow * 0.4f, -above),
            size = Size(width + shadow * 0.3f, height + above + shadow),
            cornerRadius = blackCorner,
            alpha = 0.32f,
        )
        drawRoundRect(
            colors.ebony,
            topLeft = Offset(left, -above),
            size = Size(width, height + above),
            cornerRadius = blackCorner,
        )
        // Lit top surface; the bevel in front of it shortens when the key is down.
        val side = width * 0.13f
        val bevel = height * (0.085f - 0.045f * depth)
        val topLeft = Offset(left + side, -above)
        val topSize = Size(width - 2 * side, height - bevel + above)
        drawRoundRect(blackTop, topLeft, topSize, blackTopCorner)
        if (pressed > 0f) {
            drawRoundRect(blackPressGlow, topLeft, topSize, blackTopCorner, alpha = pressed)
        }
    }
}
