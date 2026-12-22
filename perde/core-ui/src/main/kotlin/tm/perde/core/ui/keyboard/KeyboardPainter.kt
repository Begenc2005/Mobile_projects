package tm.perde.core.ui.keyboard

import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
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
import kotlin.math.sin
import tm.perde.core.midi.NoteNaming
import tm.perde.core.midi.PianoRange
import tm.perde.core.midi.Tonality
import tm.perde.core.midi.isBlackKey
import tm.perde.core.midi.octaveOf
import tm.perde.core.midi.pitchName
import tm.perde.core.ui.stage.NoteColor
import tm.perde.core.ui.stage.Sprites
import tm.perde.core.ui.stage.StageState
import tm.perde.core.ui.theme.PerdeColors
import tm.perde.core.ui.theme.pitchColor

/**
 * Draws the keys. Brushes and labels depend on the size only and are built once, so scrolling and
 * zooming are as cheap as a key press.
 */
internal class KeyboardPainter(
    private val size: Size,
    private val colors: PerdeColors,
    naming: NoteNaming,
    textMeasurer: TextMeasurer,
    fontFamily: FontFamily,
    density: Density,
) {
    private val felt = with(density) { 4.dp.toPx() }
    private val gap = with(density) { 0.75.dp.toPx() }
    private val whiteTravel = with(density) { 5.dp.toPx() }
    private val whiteLip = with(density) { 9.dp.toPx() }
    private val whiteCorner = CornerRadius(with(density) { 5.dp.toPx() })
    private val blackCorner = CornerRadius(with(density) { 4.dp.toPx() })
    private val blackTopCorner = CornerRadius(with(density) { 3.dp.toPx() })
    private val blackShadow = with(density) { 5.dp.toPx() }
    private val labelGap = with(density) { 7.dp.toPx() }
    private val hintRadius = with(density) { 9.dp.toPx() }
    private val blackHeight = KeyboardGeometry(size.width, size.height, 0f, 7f).blackHeight

    private val whiteFace = Brush.verticalGradient(
        0f to colors.ivoryShade,
        0.16f to colors.ivory,
        1f to colors.ivory,
        endY = size.height,
    )
    private val whitePressShade = Brush.verticalGradient(
        0f to colors.keyBed.copy(alpha = 0.34f),
        0.35f to colors.keyBed.copy(alpha = 0.10f),
        1f to Color.Transparent,
        endY = size.height,
    )
    private val blackTop = Brush.verticalGradient(
        0f to colors.ebony,
        0.75f to colors.ebonyTop,
        1f to colors.ebonyTop,
        endY = blackHeight,
    )
    /** Polish: a narrow window of light along the left of every black key. */
    private val blackGloss = Brush.verticalGradient(
        0f to Color.White.copy(alpha = 0.03f),
        0.55f to Color.White.copy(alpha = 0.10f),
        0.93f to Color.White.copy(alpha = 0.34f),
        1f to Color.White.copy(alpha = 0.05f),
        endY = blackHeight * 0.9f,
    )
    /** The rounded front of a white key catches the light, its far side does not. */
    private val whiteSheen = Brush.verticalGradient(
        0f to Color.Transparent,
        0.55f to Color.Transparent,
        0.86f to Color.White.copy(alpha = 0.55f),
        1f to colors.ivoryShade.copy(alpha = 0.75f),
        endY = size.height,
    )
    private val spill = Paint(Paint.FILTER_BITMAP_FLAG)
    private val spillFilters = Array(PianoRange.KEY_COUNT) {
        PorterDuffColorFilter(colors.pitchColor(it + PianoRange.FIRST).toArgb(), PorterDuff.Mode.SRC_IN)
    }
    private val spillRect = RectF()
    private val feltShadow = Brush.verticalGradient(
        0f to colors.keyBed.copy(alpha = 0.6f),
        1f to Color.Transparent,
        startY = felt,
        endY = felt * 3.4f,
    )

    /** Light from the stage falls onto the held key: strongest at the back, warm all the way. */
    private fun press(color: Color, height: Float) = Brush.verticalGradient(
        0f to color.copy(alpha = 0.95f),
        0.45f to color.copy(alpha = 0.62f),
        1f to color.copy(alpha = 0.78f),
        endY = height,
    )

    private fun heightOf(key: Int) =
        if (isBlackKey(key + PianoRange.FIRST)) blackHeight else size.height

    private val pitchPress = Array(PianoRange.KEY_COUNT) { press(colors.pitchColor(it + PianoRange.FIRST), heightOf(it)) }
    private val whiteHandPress =
        arrayOf(press(colors.rightHand, size.height), press(colors.leftHand, size.height))
    private val blackHandPress =
        arrayOf(press(colors.rightHand, blackHeight), press(colors.leftHand, blackHeight))
    private val handSpill = arrayOf(colors.rightHand, colors.leftHand)
        .map { PorterDuffColorFilter(it.toArgb(), PorterDuff.Mode.SRC_IN) }
    private val handColors = arrayOf(colors.rightHand, colors.leftHand)

    private fun pressBrush(key: Int, source: Int): Brush = when {
        source == NoteColor.PITCH -> pitchPress[key]
        isBlackKey(key + PianoRange.FIRST) -> blackHandPress[source - 1]
        else -> whiteHandPress[source - 1]
    }

    private val labels: Array<TextLayoutResult?> = Array(PianoRange.KEY_COUNT) { key ->
        val note = key + PianoRange.FIRST
        val name = pitchName(note, naming)
        if (name.isEmpty() || isBlackKey(note)) return@Array null
        val isC = note % 12 == 0
        textMeasurer.measure(
            text = if (isC) name + octaveOf(note) else name,
            style = TextStyle(
                fontFamily = fontFamily,
                fontWeight = if (isC) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 12.sp,
                color = colors.ivoryLabel,
            ),
            maxLines = 1,
            softWrap = false,
        )
    }

    fun DrawScope.drawKeyboard(keys: KeyboardGeometry, stage: StageState) {
        clipRect {
            drawRect(colors.keyBed)
            for (note in PianoRange.FIRST..PianoRange.LAST) {
                if (!isBlackKey(note) && keys.isVisible(note)) drawWhite(keys, note, stage)
            }
            drawSpill(keys, stage)
            for (note in PianoRange.FIRST..PianoRange.LAST) {
                if (isBlackKey(note) && keys.isVisible(note)) drawBlack(keys, note, stage)
            }
            drawRect(colors.felt, size = Size(size.width, felt))
            drawRect(feltShadow, Offset(0f, felt), Size(size.width, felt * 2.4f))
        }
    }

    /** The light of a struck key falls on its neighbours too. */
    private fun DrawScope.drawSpill(keys: KeyboardGeometry, stage: StageState) {
        val canvas = drawContext.canvas.nativeCanvas
        for (key in stage.glow.indices) {
            val glow = stage.glow[key]
            val note = key + PianoRange.FIRST
            if (glow < 0.03f || !keys.isVisible(note)) continue
            val x = keys.left(note) + keys.widthOf(note) / 2
            val r = keys.whiteWidth * (1.5f + 0.6f * stage.strengthOf(key))
            spill.colorFilter = if (stage.color[key] == NoteColor.PITCH) spillFilters[key] else handSpill[stage.color[key] - 1]
            spill.alpha = (glow * 130f).toInt().coerceIn(0, 255)
            spillRect.set(x - r, -r * 1.1f, x + r, r * 1.7f)
            canvas.drawBitmap(Sprites.halo, null, spillRect, spill)
        }
    }

    private fun DrawScope.drawWhite(keys: KeyboardGeometry, note: Int, stage: StageState) {
        val key = note - PianoRange.FIRST
        val depth = stage.keys.depthOf(note)
        val left = keys.left(note) + gap
        val width = keys.whiteWidth - 2 * gap
        val alpha = depth.coerceIn(0f, 1f)
        // The front edge sinks: the face gets longer while the visible front lip gets shorter.
        val faceBottom = size.height - whiteLip + whiteTravel * depth
        val above = whiteCorner.y * 2
        drawRoundRect(
            colors.ivoryLip,
            topLeft = Offset(left, -above),
            size = Size(width, size.height + above - gap),
            cornerRadius = whiteCorner,
        )
        val faceTop = Offset(left, -above)
        val faceSize = Size(width, faceBottom + above)
        drawRoundRect(whiteFace, faceTop, faceSize, whiteCorner)
        drawRoundRect(whiteSheen, faceTop, faceSize, whiteCorner)
        drawRect(colors.ivoryLip.copy(alpha = 0.45f), Offset(left + width - gap * 1.6f, 0f), Size(gap * 1.6f, faceBottom - whiteCorner.y))
        drawRect(Color.White.copy(alpha = 0.7f), Offset(left, 0f), Size(gap, faceBottom - whiteCorner.y))
        if (alpha > 0f) {
            drawRoundRect(whitePressShade, faceTop, faceSize, whiteCorner, alpha = alpha)
            drawRoundRect(
                pressBrush(key, stage.color[key]), faceTop, faceSize, whiteCorner, alpha = alpha,
            )
        }
        val label = labels[key]
        val labelTop = faceBottom - labelGap - (label?.size?.height ?: 0)
        if (label != null && label.size.width <= width) {
            drawText(label, topLeft = Offset(left + (width - label.size.width) / 2, labelTop))
        }
        val guide = stage.guide
        when {
            stage.hint[key] != 0 -> drawHint(stage, key, left + width / 2, labelTop - hintRadius * 1.6f, width)
            guide == null -> Unit
            note in guide -> drawGuide(note, guide, left + width / 2, labelTop - hintRadius * 1.6f, width)
            // Notes that do not belong step back into the shade.
            else -> drawRoundRect(colors.keyBed, faceTop, faceSize, whiteCorner, alpha = 0.42f * (1f - alpha))
        }
    }

    /** A full dot on the root of the scale, a lighter one on its other notes. */
    private fun DrawScope.drawGuide(note: Int, guide: Tonality, x: Float, y: Float, width: Float) {
        val root = Math.floorMod(note - guide.root, 12) == 0
        val radius = minOf(hintRadius * 0.82f, width * 0.27f) * if (root) 1f else 0.66f
        drawCircle(colors.keyBed, radius + gap * 1.6f, Offset(x, y), alpha = 0.55f)
        drawCircle(colors.pitchColor(note), radius, Offset(x, y))
        if (root) drawCircle(Color.White, radius * 0.38f, Offset(x, y))
    }

    private fun DrawScope.drawBlack(keys: KeyboardGeometry, note: Int, stage: StageState) {
        val key = note - PianoRange.FIRST
        val depth = stage.keys.depthOf(note)
        val left = keys.left(note)
        val width = keys.blackWidth
        val pressed = depth.coerceIn(0f, 1f)
        val above = blackCorner.y * 2
        // The raised key throws a shadow to the right; it shrinks as the key goes down.
        val shadow = blackShadow * (1f - 0.7f * depth)
        drawRoundRect(
            colors.keyBed,
            topLeft = Offset(left + shadow * 0.4f, -above),
            size = Size(width + shadow * 0.3f, blackHeight + above + shadow),
            cornerRadius = blackCorner,
            alpha = 0.32f,
        )
        drawRoundRect(
            colors.ebony,
            topLeft = Offset(left, -above),
            size = Size(width, blackHeight + above),
            cornerRadius = blackCorner,
        )
        // Lit top surface; the bevel in front of it shortens when the key is down.
        val side = width * 0.13f
        val bevel = blackHeight * (0.085f - 0.045f * depth)
        val topLeft = Offset(left + side, -above)
        val topSize = Size(width - 2 * side, blackHeight - bevel + above)
        drawRoundRect(blackTop, topLeft, topSize, blackTopCorner)
        drawRoundRect(
            blackGloss,
            Offset(topLeft.x + topSize.width * 0.10f, -above),
            Size(topSize.width * 0.20f, topSize.height - blackHeight * 0.02f),
            blackTopCorner,
        )
        if (pressed > 0f) {
            drawRoundRect(
                pressBrush(key, stage.color[key]), topLeft, topSize, blackTopCorner, alpha = pressed,
            )
        }
        val guide = stage.guide
        if (stage.hint[key] != 0) {
            drawHint(stage, key, left + width / 2, blackHeight - bevel - hintRadius * 1.5f, width)
        } else if (guide != null && note in guide) {
            drawGuide(note, guide, left + width / 2, blackHeight - bevel - hintRadius * 1.5f, width)
        }
    }

    /** A breathing dot on a key that is wanted next. */
    private fun DrawScope.drawHint(stage: StageState, key: Int, x: Float, y: Float, width: Float) {
        val color = handColors[stage.hint[key] - 1]
        val pulse = 0.5f + 0.5f * sin(stage.time * 6f)
        val radius = minOf(hintRadius, width * 0.34f)
        drawCircle(color, radius * (1.15f + 0.45f * pulse), Offset(x, y), alpha = 0.30f)
        drawCircle(color, radius, Offset(x, y))
    }
}
