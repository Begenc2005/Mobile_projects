package tm.perde.core.ui.stage

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LightingColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import tm.perde.core.midi.Hand
import tm.perde.core.midi.NoteNaming
import tm.perde.core.midi.PianoRange
import tm.perde.core.midi.SongNote
import tm.perde.core.midi.isBlackKey
import tm.perde.core.midi.pitchName
import tm.perde.core.ui.keyboard.KeyboardGeometry
import tm.perde.core.ui.theme.PerdeColors
import tm.perde.core.ui.theme.SparkStyle
import tm.perde.core.ui.theme.pitchColor

/** What the stage needs to know about a song in progress. Times in microseconds. */
interface FallingNotes {
    val notes: List<SongNote>
    val barLines: List<Long>
    val songTime: Long

    /** How much song time fits between the top of the stage and the keys. */
    val window: Long

    /** Notes the app plays itself. They are drawn fainter when the player has a part as well. */
    fun isAutomatic(hand: Hand): Boolean
    fun isFaint(hand: Hand): Boolean

    /** 0 waiting, 1 played, 2 missed. */
    fun status(index: Int): Int

    /** Index of the first note that may still be visible. */
    fun firstVisible(): Int
}

/**
 * Draws beams, ribbons, falling notes and particles straight onto the native canvas.
 *
 * Glows are soft sprites that are tinted and stretched, with every paint, filter and rectangle
 * prepared up front: a frame allocates nothing, however much is going on.
 */
class StagePainter(
    private val colors: PerdeColors,
    private val width: Float,
    private val height: Float,
    private val density: Float,
    naming: NoteNaming = NoteNaming.Off,
) {
    private val glowPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
        if (!colors.light) additive(this)
    }
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
    }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val names = Array(PianoRange.KEY_COUNT) { pitchName(it + PianoRange.FIRST, naming) }
    private val shine = Paint(Paint.FILTER_BITMAP_FLAG)
    private val petal = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val accentFilter = tint(colors.accent.toArgb())
    private val sprite = when (colors.spark) {
        SparkStyle.Bubble -> Sprites.bubble
        SparkStyle.Petal -> Sprites.petal
        SparkStyle.Star -> Sprites.star
        SparkStyle.Ink -> Sprites.drop
        else -> Sprites.spark
    }
    private val rect = RectF()
    private val source = Rect()

    private val pitchColors =
        IntArray(PianoRange.KEY_COUNT) { colors.pitchColor(it + PianoRange.FIRST).toArgb() }
    private val pitchFilters = Array(PianoRange.KEY_COUNT) { tint(pitchColors[it]) }
    private val handColors = intArrayOf(colors.rightHand.toArgb(), colors.leftHand.toArgb())
    private val handDark = intArrayOf(shade(colors.rightHand), shade(colors.leftHand))
    private val handFilters = Array(2) { tint(handColors[it]) }

    private fun shade(c: Color) = lerp(c, if (colors.light) Color.White else Color.Black, 0.34f).toArgb()

    private fun colorOf(key: Int, source: Int): Int =
        if (source == NoteColor.PITCH) pitchColors[key] else handColors[source - 1]

    private fun filterOf(key: Int, source: Int): ColorFilter =
        if (source == NoteColor.PITCH) pitchFilters[key] else handFilters[source - 1]

    fun draw(canvas: Canvas, stage: StageState, keys: KeyboardGeometry, falling: FallingNotes?) {
        stage.frame // subscribes the drawing to the animation
        drawBeams(canvas, stage, keys)
        if (falling != null) drawFalling(canvas, keys, falling) else drawRibbons(canvas, stage, keys)
        drawParticles(canvas, stage, keys)
        drawRings(canvas, stage, keys)
        drawHitLine(canvas, stage, keys)
        if (stage.heat > 0f) drawHeat(canvas, stage)
    }

    /** The front of the stage catches fire while a run of good notes lasts. */
    private fun drawHeat(canvas: Canvas, stage: StageState) {
        val pulse = 0.82f + 0.18f * sin(stage.time * 5f)
        glowPaint.colorFilter = accentFilter
        glowPaint.alpha = (stage.heat * pulse * 235f).toInt()
        val reach = height * (0.10f + 0.20f * stage.heat)
        source.set(Sprites.halo.width / 2 - 2, 0, Sprites.halo.width / 2 + 2, Sprites.halo.height)
        rect.set(0f, height - reach, width, height + reach)
        canvas.drawBitmap(Sprites.halo, source, rect, glowPaint)
    }

    /** A ring of light that runs out from every struck key. */
    private fun drawRings(canvas: Canvas, stage: StageState, keys: KeyboardGeometry) {
        for (i in stage.hitKey.indices) {
            val key = stage.hitKey[i]
            val age = stage.time - stage.hitTime[i]
            if (key < 0 || age > RING_SECONDS) continue
            val note = key + PianoRange.FIRST
            if (!keys.isVisible(note)) continue
            val t = age / RING_SECONDS
            val ease = 1f - (1f - t) * (1f - t) * (1f - t)
            val x = keys.left(note) + keys.widthOf(note) / 2
            val r = keys.whiteWidth * (0.4f + 2.6f * ease * stage.hitStrength[i])
            line.color = colorOf(key, stage.color[key])
            line.alpha = ((1f - t) * (1f - t) * 210f * stage.hitStrength[i]).toInt()
            line.strokeWidth = (0.6f + 3.2f * (1f - t)) * density
            rect.set(x - r, height - r * 0.52f, x + r, height + r * 0.52f)
            canvas.drawOval(rect, line)
        }
        line.strokeWidth = 1.4f * density
    }

    private fun drawBeams(canvas: Canvas, stage: StageState, keys: KeyboardGeometry) {
        for (key in stage.glow.indices) {
            val glow = stage.glow[key]
            if (glow <= 0f) continue
            val note = key + PianoRange.FIRST
            if (!keys.isVisible(note)) continue
            val center = keys.left(note) + keys.widthOf(note) / 2
            val strength = 0.35f + 0.65f * stage.strengthOf(key)
            val half = keys.whiteWidth * (1.0f + 0.5f * strength)
            glowPaint.colorFilter = filterOf(key, stage.color[key])
            glowPaint.alpha = (glow * strength * if (colors.light) 90f else 175f).toInt()
            rect.set(center - half, height * (1f - 0.55f - 0.4f * strength), center + half, height)
            canvas.drawBitmap(Sprites.beam, null, rect, glowPaint)
        }
    }

    private fun drawRibbons(canvas: Canvas, stage: StageState, keys: KeyboardGeometry) {
        val speed = StageState.RISE_SPEED * height
        val radius = 5f * density
        for (i in stage.ribbonKey.indices) {
            val key = stage.ribbonKey[i]
            if (key < 0) continue
            val note = key + PianoRange.FIRST
            if (!keys.isVisible(note)) continue
            val open = stage.ribbonEnd[i] == StageState.OPEN
            val top = height - (stage.time - stage.ribbonStart[i]) * speed
            val bottom = if (open) height else height - (stage.time - stage.ribbonEnd[i]) * speed
            if (bottom < 0f) continue
            val inset = keys.widthOf(note) * 0.16f
            val left = keys.left(note) + inset
            val right = keys.left(note) + keys.widthOf(note) - inset
            val end = max(bottom, top + 2 * radius)
            // Ribbons thin out toward the top of the stage as well as over time.
            val rise = (end / height).coerceIn(0f, 1f)
            val alpha = stage.ribbonFade[i].coerceIn(0f, 1f) * (0.25f + 0.75f * rise)
            val strength = 0.45f + 0.55f * stage.ribbonStrength[i]
            glowPaint.colorFilter = pitchFilters[key]
            glowPaint.alpha = (alpha * strength * 120f).toInt()
            drawGlow(canvas, left, top, right, end, keys.whiteWidth * 0.5f)
            solid.color = pitchColors[key]
            solid.alpha = (alpha * strength * 235f).toInt()
            rect.set(left, top, right, end)
            canvas.drawRoundRect(rect, radius, radius, solid)
            gloss(canvas, alpha * strength * 0.8f, radius)
        }
    }

    /** Turns the flat bar in [rect] into a lit tube. */
    private fun gloss(canvas: Canvas, alpha: Float, radius: Float) {
        if (rect.height() < radius) return
        shine.alpha = (alpha * if (colors.light) 130f else 150f).toInt().coerceIn(0, 255)
        rect.inset(0.6f * density, min(radius * 0.55f, rect.height() * 0.25f))
        canvas.drawBitmap(Sprites.gloss, null, rect, shine)
    }

    private fun drawFalling(canvas: Canvas, keys: KeyboardGeometry, song: FallingNotes) {
        val now = song.songTime
        val perMicro = height / song.window
        line.color = colors.text.toArgb()
        line.alpha = 26
        for (bar in song.barLines) {
            val y = height - (bar - now) * perMicro
            if (y < 0f) break
            if (y <= height) canvas.drawLine(0f, y, width, y, line)
        }
        val notes = song.notes
        // Whites first, so that the narrower black-key notes lie on top of them.
        for (pass in 0..1) {
            var i = song.firstVisible()
            while (i < notes.size) {
                val n = notes[i]
                if (n.start - now > song.window) break
                if (isBlackKey(n.note) == (pass == 1) && n.end > now - TAIL) {
                    drawFallingNote(canvas, keys, song, i, n, now, perMicro)
                }
                i++
            }
        }
    }

    private fun drawFallingNote(
        canvas: Canvas,
        keys: KeyboardGeometry,
        song: FallingNotes,
        index: Int,
        n: SongNote,
        now: Long,
        perMicro: Float,
    ) {
        if (!keys.isVisible(n.note)) return
        val black = isBlackKey(n.note)
        val status = song.status(index)
        val automatic = song.isAutomatic(n.hand)
        val inset = keys.widthOf(n.note) * if (black) 0.04f else 0.1f
        val left = keys.left(n.note) + inset
        val right = keys.left(n.note) + keys.widthOf(n.note) - inset
        val radius = min(6f * density, (right - left) / 2)
        val bottom = height - (n.start - now) * perMicro
        val top = min(height - (n.end - now) * perMicro, bottom - 2.2f * radius)
        val h = n.hand.ordinal.let { if (it == Hand.Right.ordinal) 0 else 1 }
        val sounding = now in n.start..n.end
        val alpha = when {
            status == 2 -> 0.28f
            song.isFaint(n.hand) -> 0.42f
            else -> 1f
        }
        if (status != 2) {
            glowPaint.colorFilter = handFilters[h]
            val hot = if (sounding && (status == 1 || automatic)) 200f else 70f
            glowPaint.alpha = (alpha * hot).toInt()
            drawGlow(canvas, left, top, right, bottom, keys.whiteWidth * 0.42f)
        }
        solid.color = if (black) handDark[h] else handColors[h]
        solid.alpha = (alpha * 255f).toInt()
        rect.set(left, top, right, bottom)
        canvas.drawRoundRect(rect, radius, radius, solid)
        gloss(canvas, alpha, radius)
        // A lighter edge at the front makes the moment of impact easy to read.
        solid.color = android.graphics.Color.WHITE
        solid.alpha = (alpha * if (sounding && status == 1) 235f else if (colors.light) 130f else 115f).toInt()
        rect.set(left, max(top, bottom - 1.5f * radius), right, bottom)
        canvas.drawRoundRect(rect, radius * 0.75f, radius * 0.75f, solid)
        val name = names[n.note - PianoRange.FIRST]
        val room = right - left
        if (name.isNotEmpty() && status == 0 && room > 13f * density) {
            label.textSize = min(room * 0.52f, 17f * density)
            val fits = bottom - top > label.textSize + 2.6f * radius
            if (fits && label.measureText(name) < room * 0.94f) {
                label.color = if (colors.light) android.graphics.Color.WHITE else 0xFF17120D.toInt()
                label.alpha = (alpha * 225f).toInt()
                canvas.drawText(name, (left + right) / 2, bottom - 2.1f * radius - 1.5f * density, label)
            }
        }
    }

    private fun drawParticles(canvas: Canvas, stage: StageState, keys: KeyboardGeometry) {
        for (i in stage.particleKey.indices) {
            val key = stage.particleKey[i]
            if (key < 0) continue
            val note = key + PianoRange.FIRST
            val x = keys.left(note) + keys.widthOf(note) / 2 + stage.particleX[i] * keys.whiteWidth
            val y = height * (1f - stage.particleY[i])
            if (y < 0f || x < 0f || x > width) continue
            val life = stage.particleLife[i]
            val grown = if (colors.spark == SparkStyle.Bubble) 1.25f - 0.5f * life else 0.45f + 0.55f * life
            val r = (2.2f + 6f * stage.particleSize[i]) * density * grown * SIZES[colors.spark.ordinal]
            glowPaint.colorFilter = filterOf(key, stage.color[key])
            glowPaint.alpha = (min(1f, life * 1.6f) * 255f).toInt()
            when (colors.spark) {
                SparkStyle.Petal, SparkStyle.Star -> {
                    val spin = stage.particleSpin[i]
                    canvas.save()
                    canvas.translate(x, y)
                    canvas.rotate(spin * 57f + stage.time * 90f * (spin - 3.1f) * 0.5f)
                    if (colors.spark == SparkStyle.Petal) canvas.scale(1f, 0.4f + 0.6f * abs(cos(stage.time * 3f + spin)))
                    rect.set(-r, -r, r, r)
                    canvas.drawBitmap(sprite, null, rect, if (colors.spark == SparkStyle.Petal) tinted(key, life) else glowPaint)
                    canvas.restore()
                }
                SparkStyle.Neon -> {
                    rect.set(x - r * 0.32f, y - r * 3.4f, x + r * 0.32f, y + r * 1.2f)
                    canvas.drawBitmap(sprite, null, rect, glowPaint)
                }
                else -> {
                    rect.set(x - r, y - r, x + r, y + r)
                    canvas.drawBitmap(sprite, null, rect, glowPaint)
                }
            }
        }
    }

    /** Petals are things, not lights: they cover what is behind them. */
    private fun tinted(key: Int, life: Float): Paint {
        return petal.apply {
            colorFilter = pitchFilters[key]
            alpha = (min(1f, life * 2f) * 245f).toInt()
        }
    }

    private fun drawHitLine(canvas: Canvas, stage: StageState, keys: KeyboardGeometry) {
        for (key in stage.glow.indices) {
            val glow = stage.glow[key]
            if (glow <= 0f) continue
            val note = key + PianoRange.FIRST
            if (!keys.isVisible(note)) continue
            val center = keys.left(note) + keys.widthOf(note) / 2
            val half = keys.whiteWidth * 0.95f
            val tall = keys.whiteWidth * 0.55f
            glowPaint.colorFilter = filterOf(key, stage.color[key])
            glowPaint.alpha = (glow * 255f).toInt()
            rect.set(center - half, height - tall, center + half, height + tall)
            canvas.drawBitmap(Sprites.spark, null, rect, glowPaint)
        }
    }

    /** A soft halo around a rectangle, stretched from one round sprite in three slices. */
    private fun drawGlow(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, reach: Float) {
        val sprite = Sprites.halo
        val size = sprite.width
        val left = l - reach
        val right = r + reach
        val cap = reach + (r - l) / 2
        val top = t - reach
        val bottom = b + reach
        val capHeight = min(cap, (bottom - top) / 2)
        source.set(0, 0, size, size / 2)
        rect.set(left, top, right, top + capHeight)
        canvas.drawBitmap(sprite, source, rect, glowPaint)
        if (bottom - top > 2 * capHeight) {
            source.set(0, size / 2 - 1, size, size / 2 + 1)
            rect.set(left, top + capHeight, right, bottom - capHeight)
            canvas.drawBitmap(sprite, source, rect, glowPaint)
        }
        source.set(0, size / 2, size, size)
        rect.set(left, bottom - capHeight, right, bottom)
        canvas.drawBitmap(sprite, source, rect, glowPaint)
    }

    private companion object {
        /** Notes stay visible this long after they end, so that a miss can be seen. */
        const val TAIL = 400_000L

        const val RING_SECONDS = 0.75f

        /** Bigger shapes for things, smaller ones for points of light. In the order of SparkStyle. */
        val SIZES = floatArrayOf(1f, 0.9f, 1.7f, 1.15f, 1.6f, 1.15f, 1.2f, 0.95f, 0.95f)

        fun tint(color: Int): ColorFilter =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
            } else {
                LightingColorFilter(color, 0)
            }
    }
}

/** White shapes that are tinted while drawing. Made once per process. */
internal object Sprites {
    private const val WHITE = android.graphics.Color.WHITE

    private fun white(alpha: Float) = (((alpha * 255).toInt() and 0xFF) shl 24) or 0xFFFFFF

    private fun round(size: Int, stops: FloatArray, alphas: FloatArray): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val r = size / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = RadialGradient(
            r, r, r, IntArray(alphas.size) { white(alphas[it]) }, stops, Shader.TileMode.CLAMP,
        )
        Canvas(bitmap).drawCircle(r, r, r, paint)
        return bitmap
    }

    /** A bright core in a soft halo. */
    val spark = round(
        64,
        floatArrayOf(0f, 0.16f, 0.32f, 0.62f, 1f),
        floatArrayOf(1f, 0.85f, 0.32f, 0.08f, 0f),
    )

    val halo = round(96, floatArrayOf(0f, 0.35f, 0.65f, 1f), floatArrayOf(0.8f, 0.42f, 0.12f, 0f))

    private fun shape(size: Int, draw: (Canvas, Paint, Float) -> Unit): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        draw(Canvas(bitmap), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = WHITE }, size.toFloat())
        return bitmap
    }

    /** A soap-thin sphere: bright rim, clear middle, one highlight. */
    val bubble = shape(64) { canvas, paint, s ->
        val r = s / 2
        paint.shader = RadialGradient(
            r, r, r * 0.96f,
            intArrayOf(white(0.05f), white(0.10f), white(0.62f), white(0f)),
            floatArrayOf(0f, 0.66f, 0.92f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(r, r, r, paint)
        paint.shader = null
        paint.alpha = 225
        canvas.drawOval(s * 0.26f, s * 0.20f, s * 0.44f, s * 0.33f, paint)
        paint.alpha = 90
        canvas.drawOval(s * 0.62f, s * 0.70f, s * 0.74f, s * 0.78f, paint)
    }

    /** A cherry petal, notched at the tip. */
    val petal = shape(64) { canvas, paint, s ->
        paint.shader = LinearGradient(0f, 0f, 0f, s, white(1f), white(0.72f), Shader.TileMode.CLAMP)
        val path = Path()
        path.moveTo(s * 0.5f, s * 0.97f)
        path.cubicTo(s * 0.10f, s * 0.70f, s * 0.08f, s * 0.22f, s * 0.38f, s * 0.05f)
        path.lineTo(s * 0.5f, s * 0.17f)
        path.lineTo(s * 0.62f, s * 0.05f)
        path.cubicTo(s * 0.92f, s * 0.22f, s * 0.90f, s * 0.70f, s * 0.5f, s * 0.97f)
        canvas.drawPath(path, paint)
    }

    /** A four-pointed star in a small halo. */
    val star = shape(64) { canvas, paint, s ->
        val c = s / 2
        paint.shader = RadialGradient(
            c, c, c, intArrayOf(white(0.7f), white(0.16f), white(0f)), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(c, c, c, paint)
        paint.shader = null
        val path = Path()
        for (i in 0 until 8) {
            val r = if (i % 2 == 0) c * 0.96f else c * 0.13f
            val a = i * Math.PI / 4
            val x = c + r * cos(a).toFloat()
            val y = c + r * sin(a).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        canvas.drawPath(path, paint)
    }

    /** A drop of ink with a firm edge. */
    val drop = round(48, floatArrayOf(0f, 0.62f, 0.78f, 1f), floatArrayOf(0.92f, 0.86f, 0.18f, 0f))

    /** Light on a tube: bright along the left, shaded to the right. */
    val gloss: Bitmap = run {
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        val shade = { a: Float -> ((a * 255).toInt() and 0xFF) shl 24 }
        paint.shader = LinearGradient(
            0f, 0f, 32f, 0f,
            intArrayOf(white(0.10f), white(0.62f), white(0.14f), shade(0f), shade(0.30f)),
            floatArrayOf(0f, 0.20f, 0.44f, 0.62f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, 32f, 32f, paint)
        bitmap
    }

    /** A shaft of light: strong at the foot, gone at the top, soft to the sides. */
    val beam: Bitmap = run {
        val w = 64
        val h = 128
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        paint.shader = LinearGradient(
            0f, 0f, w.toFloat(), 0f,
            intArrayOf(white(0f), white(0.28f), WHITE, white(0.28f), white(0f)),
            floatArrayOf(0f, 0.28f, 0.5f, 0.72f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(white(0f), white(0.12f), white(0.42f), white(0.9f)),
            floatArrayOf(0f, 0.4f, 0.75f, 1f),
            Shader.TileMode.CLAMP,
        )
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        bitmap
    }
}
