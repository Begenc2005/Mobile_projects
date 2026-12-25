package tm.perde.core.ui.keyboard

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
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
    /** The rounded front of a white key catches the light, its far side does not. */
    private val whiteSheen = Brush.verticalGradient(
        0f to Color.Transparent,
        0.55f to Color.Transparent,
        0.86f to Color.White.copy(alpha = 0.55f),
        1f to colors.ivoryShade.copy(alpha = 0.75f),
        endY = size.height,
    )
    /** The front of a white key turns down and away from the light. */
    private val lipFace = Brush.verticalGradient(
        0f to lerp(colors.ivoryLip, Color.White, 0.30f),
        0.35f to colors.ivoryLip,
        1f to lerp(colors.ivoryLip, colors.keyBed, 0.42f),
        startY = size.height - whiteLip * 1.2f,
        endY = size.height,
    )
    /** Coloured light of the stage on the far ends of the keys. */
    private val stageLight = Brush.verticalGradient(
        0f to colors.sceneLight.copy(alpha = if (colors.light) 0.10f else 0.34f),
        0.4f to colors.sceneLight.copy(alpha = 0.07f),
        1f to Color.Transparent,
        endY = size.height * 0.75f,
    )
    private val ebony = paintEbony()
    private val bevel = blackHeight * 0.085f
    private val shadowPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val keyPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val source = Rect()
    private val target = RectF()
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
        0f to lerp(color, Color.White, 0.25f).copy(alpha = 0.97f),
        0.30f to color.copy(alpha = 0.78f),
        0.72f to color.copy(alpha = 0.50f),
        1f to color.copy(alpha = 0.72f),
        endY = height,
    )

    /**
     * A key of polished ebony, painted once at a fixed width: rounded shoulders, a satin top that
     * is brighter toward the player, a long reflection and a front that slopes down.
     */
    private fun paintEbony(): Bitmap {
        val w = EBONY_WIDTH.toFloat()
        val h = max(24f, blackHeight)
        val bitmap = Bitmap.createBitmap(EBONY_WIDTH, h.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val dark = colors.ebony.toArgb()
        val top = colors.ebonyTop
        fun argb(c: Color, a: Float) = c.copy(alpha = a).toArgb()
        val slope = h * 0.085f
        // Flanks: the left one catches some light, the right one none.
        paint.shader = LinearGradient(
            0f, 0f, w, 0f,
            intArrayOf(lerp(colors.ebony, top, 0.75f).toArgb(), dark, dark, lerp(colors.ebony, Color.Black, 0.5f).toArgb()),
            floatArrayOf(0f, 0.12f, 0.8f, 1f), Shader.TileMode.CLAMP,
        )
        val corner = w * 0.13f
        canvas.drawRoundRect(0f, -corner * 2, w, h, corner, corner, paint)
        // The front slope, lighter at its upper edge.
        paint.shader = LinearGradient(
            0f, h - slope * 1.15f, 0f, h,
            intArrayOf(lerp(top, Color.White, 0.16f).toArgb(), lerp(colors.ebony, top, 0.45f).toArgb(), dark),
            floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(w * 0.06f, h - slope * 1.6f, w * 0.94f, h - h * 0.006f, corner * 0.8f, corner * 0.8f, paint)
        // The top.
        val left = w * 0.12f
        val right = w * 0.88f
        val end = h - slope
        paint.shader = LinearGradient(
            0f, 0f, 0f, end,
            intArrayOf(dark, lerp(colors.ebony, top, 0.55f).toArgb(), top.toArgb(), lerp(top, Color.White, 0.07f).toArgb()),
            floatArrayOf(0f, 0.45f, 0.88f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(left, -corner * 2, right, end, corner * 0.8f, corner * 0.8f, paint)
        paint.shader = LinearGradient(
            left, 0f, right, 0f,
            intArrayOf(argb(Color.White, 0.10f), argb(Color.White, 0.02f), argb(Color.Black, 0f), argb(Color.Black, 0.34f)),
            floatArrayOf(0f, 0.3f, 0.6f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(left, -corner * 2, right, end, corner * 0.8f, corner * 0.8f, paint)
        // A window mirrored in the polish, melting away toward the back.
        val glint = Paint(Paint.ANTI_ALIAS_FLAG)
        glint.maskFilter = BlurMaskFilter(w * 0.022f, BlurMaskFilter.Blur.NORMAL)
        glint.shader = LinearGradient(
            0f, h * 0.10f, 0f, end * 0.96f,
            intArrayOf(argb(Color.White, 0f), argb(Color.White, 0.10f), argb(Color.White, 0.46f), argb(Color.White, 0.10f)),
            floatArrayOf(0f, 0.55f, 0.92f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(w * 0.20f, h * 0.08f, w * 0.335f, end * 0.955f, w * 0.05f, w * 0.05f, glint)
        // Light along the edge where the top breaks down to the slope.
        glint.maskFilter = BlurMaskFilter(w * 0.012f, BlurMaskFilter.Blur.NORMAL)
        glint.shader = LinearGradient(
            left, 0f, right, 0f,
            intArrayOf(argb(Color.White, 0.10f), argb(Color.White, 0.62f), argb(Color.White, 0.20f), argb(Color.White, 0.04f)),
            floatArrayOf(0f, 0.26f, 0.6f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(left + w * 0.03f, end - w * 0.028f, right - w * 0.03f, end + w * 0.004f, w * 0.015f, w * 0.015f, glint)
        return bitmap
    }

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
    private val pitchColors = Array(PianoRange.KEY_COUNT) { colors.pitchColor(it + PianoRange.FIRST) }
    private val whiteEdge = SolidColor(Color.White)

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
            drawRect(stageLight, alpha = 0.55f + 0.45f * stage.energy)
            drawSpill(keys, stage)
            for (note in PianoRange.FIRST..PianoRange.LAST) {
                if (isBlackKey(note) && keys.isVisible(note)) drawShadow(keys, note, stage)
            }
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
            lipFace,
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
        if (depth > 0.02f) {
            // Neighbours that stay up stand like walls beside a key that went down.
            sideShadow(note - 1, note, depth, left, width, faceBottom, stage, true)
            sideShadow(note + 1, note, depth, left, width, faceBottom, stage, false)
            // The case above throws a deeper shadow the lower the key lies.
            drawRect(
                colors.keyBed, Offset(left, faceBottom - gap), Size(width, gap * 1.6f), alpha = 0.30f * alpha,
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

    private fun DrawScope.sideShadow(
        beside: Int, note: Int, depth: Float, left: Float, width: Float, bottom: Float, stage: StageState, onLeft: Boolean,
    ) {
        // The next white key; a black one in between casts its own shadow.
        var next = beside
        if (next in PianoRange.FIRST..PianoRange.LAST && isBlackKey(next)) next += if (onLeft) -1 else 1
        if (next !in PianoRange.FIRST..PianoRange.LAST || next == note) return
        val step = (depth - stage.keys.depthOf(next)).coerceIn(0f, 1f)
        if (step < 0.05f) return
        val reach = width * if (onLeft) 0.20f else 0.11f
        val x = if (onLeft) left else left + width - reach
        val wall = Sprites.wall
        // Drawn from its dark side to its clear one.
        source.set(if (onLeft) 0 else wall.width / 2, 0, if (onLeft) wall.width / 2 else wall.width, wall.height)
        target.set(x, 0f, x + reach, bottom - whiteCorner.y * 0.6f)
        shadowPaint.alpha = (step * if (colors.light) 70f else 135f).toInt()
        drawContext.canvas.nativeCanvas.drawBitmap(wall, source, target, shadowPaint)
    }

    /** What a raised black key keeps the light from: soft, to the right and toward the player. */
    private fun DrawScope.drawShadow(keys: KeyboardGeometry, note: Int, stage: StageState) {
        val canvas = drawContext.canvas.nativeCanvas
        val lift = 1f - 0.72f * stage.keys.depthOf(note).coerceIn(0f, 1f)
        val width = keys.blackWidth
        val reach = width * 0.30f * lift
        val l = keys.left(note) - reach * 0.35f
        val r = keys.left(note) + width + reach * 1.25f
        val b = blackHeight + blackShadow * 2.6f * lift
        val soft = width * 0.42f
        val sprite = Sprites.shadow
        val n = sprite.width
        shadowPaint.alpha = (if (colors.light) 105 else 150)
        source.set(0, n / 2 - 1, n, n / 2 + 1)
        target.set(l, 0f, r, b - soft)
        canvas.drawBitmap(sprite, source, target, shadowPaint)
        source.set(0, n / 2, n, n)
        target.set(l, b - soft, r, b)
        canvas.drawBitmap(sprite, source, target, shadowPaint)
    }

    private fun DrawScope.drawBlack(keys: KeyboardGeometry, note: Int, stage: StageState) {
        val key = note - PianoRange.FIRST
        val depth = stage.keys.depthOf(note)
        val left = keys.left(note)
        val width = keys.blackWidth
        val pressed = depth.coerceIn(0f, 1f)
        val canvas = drawContext.canvas.nativeCanvas
        // The slope in front gets shorter to the eye as the key goes down, and the top longer.
        val slope = bevel * (1f - 0.52f * depth)
        val edge = blackHeight - slope
        val cut = (ebony.height - ebony.height * 0.085f).toInt()
        source.set(0, 0, ebony.width, cut)
        target.set(left, 0f, left + width, edge)
        canvas.drawBitmap(ebony, source, target, keyPaint)
        source.set(0, cut, ebony.width, ebony.height)
        target.set(left, edge, left + width, blackHeight)
        canvas.drawBitmap(ebony, source, target, keyPaint)

        val side = width * 0.12f
        val above = blackCorner.y * 2
        val topLeft = Offset(left + side, -above)
        val topSize = Size(width - 2 * side, edge + above)
        // Light of the notes on either side shows in the polish of the flanks.
        reflect(stage, keys, note, -1, left, edge)
        reflect(stage, keys, note, 1, left + width, edge)
        if (pressed > 0f) {
            drawRoundRect(
                pressBrush(key, stage.color[key]), topLeft, topSize, blackTopCorner, alpha = pressed,
            )
            drawRoundRect(whiteEdge, Offset(left + side, edge - gap * 2.2f), Size(width - 2 * side, gap * 2.2f), blackTopCorner, alpha = 0.55f * pressed)
        }
        val guide = stage.guide
        if (stage.hint[key] != 0) {
            drawHint(stage, key, left + width / 2, edge - hintRadius * 1.5f, width)
        } else if (guide != null && note in guide) {
            drawGuide(note, guide, left + width / 2, edge - hintRadius * 1.5f, width)
        }
    }

    private fun DrawScope.reflect(stage: StageState, keys: KeyboardGeometry, note: Int, way: Int, x: Float, bottom: Float) {
        val beside = note + way
        if (beside !in PianoRange.FIRST..PianoRange.LAST) return
        val key = beside - PianoRange.FIRST
        val glow = stage.glow[key]
        if (glow < 0.05f) return
        val color = if (stage.color[key] == NoteColor.PITCH) pitchColors[key] else handColors[stage.color[key] - 1]
        val wide = keys.blackWidth * 0.085f
        drawRect(color, Offset(if (way < 0) x else x - wide, 0f), Size(wide, bottom), alpha = (glow * 0.62f).coerceIn(0f, 1f))
    }

    /** A breathing dot on a key that is wanted next. */
    private fun DrawScope.drawHint(stage: StageState, key: Int, x: Float, y: Float, width: Float) {
        val color = handColors[stage.hint[key] - 1]
        val pulse = 0.5f + 0.5f * sin(stage.time * 6f)
        val radius = minOf(hintRadius, width * 0.34f)
        drawCircle(color, radius * (1.15f + 0.45f * pulse), Offset(x, y), alpha = 0.30f)
        drawCircle(color, radius, Offset(x, y))
    }

    private companion object {
        const val EBONY_WIDTH = 96
    }
}
