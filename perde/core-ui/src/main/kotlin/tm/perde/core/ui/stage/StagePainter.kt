package tm.perde.core.ui.stage

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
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
import java.util.concurrent.Executor
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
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
    worker: Executor = StageState.WORKER,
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
    private val petal = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val accentFilter = tint(colors.accent.toArgb())
    private val sprite = when (colors.spark) {
        SparkStyle.Bubble -> Sprites.bubble
        SparkStyle.Petal -> Sprites.petal
        SparkStyle.Star -> Sprites.star
        SparkStyle.Ink -> Sprites.drop
        SparkStyle.Drop -> Sprites.bead
        else -> Sprites.spark
    }
    private val rect = RectF()
    private var keys2 = 0f
    private val source = Rect()

    private val pitchColors =
        IntArray(PianoRange.KEY_COUNT) { colors.pitchColor(it + PianoRange.FIRST).toArgb() }
    private val pitchFilters = Array(PianoRange.KEY_COUNT) { tint(pitchColors[it]) }
    private val handColors = intArrayOf(colors.rightHand.toArgb(), colors.leftHand.toArgb())

    /** Glass bars by hand, and for black keys two more in a deeper shade. */
    private val skins = arrayOfNulls<NoteSkin>(4)
    private val skinColors = arrayOf(colors.rightHand, colors.leftHand, shade(colors.rightHand), shade(colors.leftHand))
    private val skinPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val fluid = LightFluid(width, height, colors.light, worker)
    private var lastKeys: KeyboardGeometry? = null
    private val handFilters = Array(2) { tint(handColors[it]) }

    private fun shade(c: Color) = lerp(c, if (colors.light) Color.White else Color.Black, 0.30f)

    private fun colorOf(key: Int, source: Int): Int =
        if (source == NoteColor.PITCH) pitchColors[key] else handColors[source - 1]

    private fun filterOf(key: Int, source: Int): ColorFilter =
        if (source == NoteColor.PITCH) pitchFilters[key] else handFilters[source - 1]

    private fun skin(hand: Int, black: Boolean, width: Float): NoteSkin {
        val i = if (black) hand + 2 else hand
        skins[i]?.let { if (it.fits(width)) return it }
        return NoteSkin(skinColors[i], width, density, colors.light).also { skins[i] = it }
    }

    /** Smoke rises from whatever sounds and is blown aside by every new strike. */
    private val stir = Stirring { stage, dt ->
        val keys = lastKeys
        if (keys != null && !stage.calm && stage.quality >= FLUID_ABOVE) {
            for (key in stage.glow.indices) {
                if (!stage.isHeld(key) || stage.glow[key] < 0.05f) continue
                val note = key + PianoRange.FIRST
                if (!keys.isVisible(note)) continue
                val x = (keys.left(note) + keys.widthOf(note) / 2) / width
                val force = 0.35f + 0.65f * stage.strengthOf(key)
                // Real plumes waver.
                val lean = 0.10f * sin(stage.time * 2.3f + key) + 0.06f * sin(stage.time * 5.1f + key * 2f)
                fluid.blow(x, keys.whiteWidth * 0.32f / width, 0.75f + 0.55f * force, lean, colorOf(key, stage.color[key]), 2.3f * force * stage.glow[key], dt)
            }
            for (i in stage.hitKey.indices) {
                val key = stage.hitKey[i]
                val age = stage.time - stage.hitTime[i]
                if (key < 0 || age > 0.14f) continue
                val note = key + PianoRange.FIRST
                if (!keys.isVisible(note)) continue
                val x = (keys.left(note) + keys.widthOf(note) / 2) / width
                val force = stage.hitStrength[i]
                fluid.blow(x, keys.whiteWidth * 0.52f / width, 1.9f * force, 1.0f * force, colorOf(key, stage.color[key]), 6.5f * force, dt)
            }
            fluid.step(dt)
        }
        fluid.active
    }

    private fun drawFluid(canvas: Canvas, stage: StageState, keys: KeyboardGeometry) {
        lastKeys = keys
        stage.stirring = stir
        if (stage.calm || stage.quality < FLUID_ABOVE) return
        fluid.draw(canvas, width, height, if (colors.light) 0.55f else 0.75f)
    }

    fun draw(canvas: Canvas, stage: StageState, keys: KeyboardGeometry, falling: FallingNotes?) {
        stage.frame // subscribes the drawing to the animation
        drawBeams(canvas, stage, keys)
        drawFluid(canvas, stage, keys)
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
        keys2 = keys.whiteWidth
        for (i in stage.ribbonKey.indices) {
            val key = stage.ribbonKey[i]
            if (key < 0) continue
            val note = key + PianoRange.FIRST
            if (!keys.isVisible(note)) continue
            val open = stage.ribbonEnd[i] == StageState.OPEN
            val top = height - (stage.time - stage.ribbonStart[i]) * speed
            val bottom = if (open) height else height - (stage.time - stage.ribbonEnd[i]) * speed
            if (bottom < 0f) continue
            val inset = keys.widthOf(note) * if (isBlackKey(note)) 0.16f else 0.25f
            val left = keys.left(note) + inset
            val right = keys.left(note) + keys.widthOf(note) - inset
            val end = max(bottom, top + (right - left) * 1.8f)
            // Ribbons thin out toward the top of the stage as well as over time.
            val rise = (end / height).coerceIn(0f, 1f)
            val alpha = stage.ribbonFade[i].coerceIn(0f, 1f) * (0.25f + 0.75f * rise)
            val strength = 0.45f + 0.55f * stage.ribbonStrength[i]
            glowPaint.colorFilter = pitchFilters[key]
            glowPaint.alpha = (alpha * strength * if (colors.light) 60f else 120f).toInt()
            trail(canvas, Sprites.trailGlow, left - (right - left) * 0.9f, top, right + (right - left) * 0.9f, end, glowPaint)
            // Colour on the outside, white heat along its middle, and a point that runs ahead.
            petal.colorFilter = pitchFilters[key]
            petal.alpha = (alpha * strength * 235f).toInt()
            trail(canvas, Sprites.trail, left, top, right, end, petal)
            if (!colors.light) {
                val slim = (right - left) * 0.27f
                glowPaint.colorFilter = null
                glowPaint.alpha = (alpha * strength * (if (open) 235f else 70f)).toInt()
                trail(canvas, Sprites.trail, left + slim, top + (end - top) * 0.06f, right - slim, end, glowPaint)
            }
            pulses(canvas, stage, i, left, top, right, end, alpha * strength)
        }
    }

    /** The upper half of [sprite] is its point, which grows with the trail; the rest is stretched. */
    private fun trail(canvas: Canvas, sprite: Bitmap, left: Float, top: Float, right: Float, bottom: Float, paint: Paint) {
        val w = sprite.width
        val h = sprite.height
        val point = min((right - left) * 4.2f, (bottom - top) * 0.8f)
        source.set(0, 0, w, h * 3 / 4)
        rect.set(left, top, right, top + point)
        canvas.drawBitmap(sprite, source, rect, paint)
        val foot = min((right - left) * 0.5f, (bottom - top) * 0.2f)
        source.set(0, h * 3 / 4 - 1, w, h * 3 / 4 + 1)
        rect.set(left, top + point, right, bottom - foot)
        canvas.drawBitmap(sprite, source, rect, paint)
        source.set(0, h * 3 / 4, w, h)
        rect.set(left, bottom - foot, right, bottom)
        canvas.drawBitmap(sprite, source, rect, paint)
    }

    /** Brighter packets of light that overtake the ribbon on its way up. */
    private fun pulses(canvas: Canvas, stage: StageState, ribbon: Int, left: Float, top: Float, right: Float, bottom: Float, alpha: Float) {
        val long = keys2 * 1.5f
        if (bottom - top < long) return
        glowPaint.colorFilter = null
        val pace = height * 0.62f
        val gap = height * 0.55f
        var y = height - ((stage.time - stage.ribbonStart[ribbon]) * pace) % gap
        while (y > top) {
            if (y < bottom) {
                val inside = min((y - top) / long, (bottom - y) / long).coerceIn(0f, 1f)
                glowPaint.alpha = (alpha * inside * 150f).toInt()
                rect.set(left, y - long / 2, right, y + long / 2)
                canvas.drawBitmap(Sprites.spark, null, rect, glowPaint)
            }
            y -= gap
        }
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
        skinPaint.alpha = (alpha * 255f).toInt()
        skin(h, black, right - left).draw(canvas, left, top, right, bottom, skinPaint)
        if (sounding && status != 2) {
            // White heat where the glass melts into the key.
            val reach = min(bottom - top, keys.whiteWidth * 1.7f)
            glowPaint.colorFilter = null
            glowPaint.alpha = (alpha * if (status == 1 || automatic) 230f else 60f).toInt()
            rect.set(left, height - reach, right, height)
            canvas.drawBitmap(Sprites.foot, null, rect, glowPaint)
        }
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
                SparkStyle.Glitter, SparkStyle.Flame, SparkStyle.Sand, SparkStyle.Dust -> {
                    // Points of light draw a streak as long as they are fast.
                    val vx = stage.particleVx[i] * keys.whiteWidth
                    val vy = -stage.particleVy[i] * height
                    val speed = hypot(vx, vy)
                    val tail = min(speed * STREAK, 9f * r)
                    if (tail < 0.6f * r) {
                        rect.set(x - r, y - r, x + r, y + r)
                        canvas.drawBitmap(sprite, null, rect, glowPaint)
                    } else {
                        canvas.save()
                        canvas.translate(x, y)
                        canvas.rotate(atan2(vy, vx) * 57.29578f)
                        rect.set(-r - tail, -r * 0.72f, r, r * 0.72f)
                        canvas.drawBitmap(Sprites.comet, null, rect, glowPaint)
                        canvas.restore()
                    }
                }
                SparkStyle.Drop -> {
                    val stretch = 1f + min(1.2f, abs(stage.particleVy[i]) * 1.6f)
                    rect.set(x - r * 0.8f, y - r * stretch, x + r * 0.8f, y + r * stretch)
                    canvas.drawBitmap(sprite, null, rect, glowPaint)
                }
                SparkStyle.Firefly -> {
                    val blink = 0.55f + 0.45f * sin(stage.time * 5f + stage.particleSpin[i] * 3f)
                    glowPaint.alpha = (min(1f, life * 1.6f) * blink * 255f).toInt()
                    rect.set(x - r * 1.5f, y - r * 1.5f, x + r * 1.5f, y + r * 1.5f)
                    canvas.drawBitmap(sprite, null, rect, glowPaint)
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
            // The flash of the strike itself: white, wide and very short.
            val flash = ((glow - 0.72f) / 0.28f).coerceIn(0f, 1f)
            if (flash > 0f && !stage.calm) {
                glowPaint.colorFilter = null
                glowPaint.alpha = (flash * flash * 235f * (0.4f + 0.6f * stage.strengthOf(key))).toInt()
                val wide = keys.whiteWidth * (1.0f + 1.6f * (1f - flash))
                rect.set(center - wide, height - tall * 0.42f, center + wide, height + tall * 0.42f)
                canvas.drawBitmap(Sprites.spark, null, rect, glowPaint)
            }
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

        /** Seconds of flight that a spark leaves glowing behind it. */
        const val STREAK = 0.045f

        /** Below this quality the phone has better things to do than to stir smoke. */
        const val FLUID_ABOVE = 0.6f

        /** Bigger shapes for things, smaller ones for points of light. In the order of SparkStyle. */
        val SIZES = floatArrayOf(1f, 0.9f, 1.7f, 1.15f, 1.6f, 1.15f, 1.2f, 0.95f, 0.95f, 1.0f, 0.75f, 0.8f)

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

    /** A tongue of light: pointed and faint above, full and round below. */
    private fun tongue(w: Int, h: Int, soft: Float): Bitmap {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val t = (y + 0.5f) / h
            val rise = min(1f, t / 0.75f)
            val half = 0.12f + 0.88f * sin(rise * 1.5708f)
            val alpha = rise * rise * (3 - 2 * rise)
            val foot = if (t > 0.75f) ((t - 0.75f) / 0.25f).let { sqrt(max(0f, 1 - it * it * 0.98f)) } else 1f
            for (x in 0 until w) {
                val d = abs((x + 0.5f) / w * 2 - 1) / (half * max(0.05f, foot))
                val edge = ((1 - d) / soft).coerceIn(0f, 1f)
                pixels[y * w + x] = white(alpha * edge * edge * (3 - 2 * edge))
            }
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
        return bitmap
    }

    val trail = tongue(48, 128, 0.42f)
    val trailGlow = tongue(48, 128, 1f)

    /** Light that is strongest at the bottom and gone at the top. */
    val foot = shape(32) { canvas, paint, s ->
        paint.shader = LinearGradient(
            0f, 0f, 0f, s, intArrayOf(white(0f), white(0.10f), white(0.45f), white(1f)), floatArrayOf(0f, 0.4f, 0.75f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, s, s, paint)
    }

    /** A head with a tail that fades to the left. */
    val comet: Bitmap = run {
        val bitmap = Bitmap.createBitmap(96, 32, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val path = Path()
        for ((half, alpha) in listOf(14f to 0.18f, 9f to 0.30f, 4.5f to 0.85f)) {
            path.reset()
            path.moveTo(0f, 16f)
            path.quadTo(60f, 16f - half * 0.35f, 80f, 16f - half)
            path.quadTo(80f + half * 1.05f, 16f, 80f, 16f + half)
            path.quadTo(60f, 16f + half * 0.35f, 0f, 16f)
            paint.shader = LinearGradient(0f, 0f, 84f, 0f, white(0f), white(alpha), Shader.TileMode.CLAMP)
            canvas.drawPath(path, paint)
        }
        bitmap
    }

    /** A drop of water: a dark side, a bright one and a glint. */
    val bead = shape(48) { canvas, paint, s ->
        val r = s / 2
        paint.shader = RadialGradient(
            r * 0.8f, r * 1.25f, r * 1.1f,
            intArrayOf(white(0.85f), white(0.42f), white(0.30f), white(0f)), floatArrayOf(0f, 0.45f, 0.82f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(r, r, r * 0.92f, paint)
        paint.shader = null
        paint.alpha = 240
        canvas.drawOval(s * 0.28f, s * 0.20f, s * 0.44f, s * 0.36f, paint)
    }

    /** Shade beside a wall: its left half runs out to the right, its right half to the left. */
    val wall: Bitmap = run {
        val bitmap = Bitmap.createBitmap(64, 4, Bitmap.Config.ARGB_8888)
        val paint = Paint()
        paint.shader = LinearGradient(
            0f, 0f, 64f, 0f, intArrayOf(0xFF000000.toInt(), 0x50000000, 0, 0, 0x50000000, 0xFF000000.toInt()),
            floatArrayOf(0f, 0.18f, 0.5f, 0.5f, 0.82f, 1f), Shader.TileMode.CLAMP,
        )
        Canvas(bitmap).drawRect(0f, 0f, 64f, 4f, paint)
        bitmap
    }

    /** The blurred shadow of a rounded bar, for stretching. */
    val shadow: Bitmap = run {
        val bitmap = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0xFF000000.toInt()
        paint.maskFilter = BlurMaskFilter(7f, BlurMaskFilter.Blur.NORMAL)
        Canvas(bitmap).drawRoundRect(9f, 9f, 39f, 39f, 8f, 8f, paint)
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
