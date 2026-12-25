package tm.perde.core.ui.stage

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import tm.perde.core.ui.theme.PerdeColors
import tm.perde.core.ui.theme.ThemeId

/**
 * What lives in a scene: petals, snow, bubbles, fish, rain, candles.
 *
 * Every position is worked out from the time alone, so there is nothing to keep, nothing to
 * allocate, and a preview shows the same life as the stage.
 */
internal class SceneLife(private val colors: PerdeColors, private val density: Float) {
    private val soft = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { if (!colors.light) additive(this) }
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val rect = RectF()
    private val path = Path()
    private val light = tint(colors.sceneLight)
    private val warm = tint(colors.glowHigh)
    private val main = tint(colors.glowMid)
    private val white = tint(Color.White)
    private var tree: Bitmap? = null

    private fun tint(c: Color) = PorterDuffColorFilter(c.toArgb(), PorterDuff.Mode.SRC_IN)

    fun draw(canvas: Canvas, width: Float, height: Float, input: SceneInput) {
        val t = input.time
        val lively = 0.55f + 0.45f * input.energy
        when (colors.id) {
            ThemeId.ConcertHall -> motes(canvas, width, height, t, 46, 0.55f * lively, warm)
            ThemeId.ClassicWood -> {
                candles(canvas, width, height, t)
                motes(canvas, width, height, t, 26, 0.4f * lively, warm)
            }
            ThemeId.Aurora -> snow(canvas, width, height, t)
            ThemeId.Cosmic -> shootingStars(canvas, width, height, t)
            ThemeId.Ocean -> {
                weeds(canvas, width, height, t)
                fish(canvas, width, height, t)
                bubbles(canvas, width, height, t)
            }
            ThemeId.Sakura -> {
                blossoms(canvas, width, height, t)
                petals(canvas, width, height, t)
            }
            ThemeId.Ember -> embers(canvas, width, height, t, lively)
            ThemeId.NeonNight -> rain(canvas, width, height, t)
            ThemeId.Karakum -> {
                shootingStars(canvas, width, height * 0.5f, t)
                blownSand(canvas, width, height, t)
            }
            ThemeId.EnchantedForest -> {
                motes(canvas, width, height, t, 30, 0.35f * lively, light)
                fireflies(canvas, width, height, t, lively)
            }
            ThemeId.RainyWindow, ThemeId.MinimalWhite -> Unit
        }
    }

    private fun wrap(x: Float): Float = x - kotlin.math.floor(x)

    private fun sprite(canvas: Canvas, bitmap: Bitmap, x: Float, y: Float, r: Float, alpha: Float, filter: PorterDuffColorFilter, paint: Paint = glow) {
        paint.colorFilter = filter
        paint.alpha = (255 * alpha.coerceIn(0f, 1f)).toInt()
        rect.set(x - r, y - r, x + r, y + r)
        canvas.drawBitmap(bitmap, null, rect, paint)
    }

    /** Dust that drifts through the light. */
    private fun motes(canvas: Canvas, w: Float, h: Float, t: Float, count: Int, alpha: Float, filter: PorterDuffColorFilter) {
        for (i in 0 until count) {
            val depth = 0.35f + 0.65f * noiseOf(i * 3)
            val x = wrap(noiseOf(i * 5 + 1) + t * 0.006f * depth + 0.02f * sin(t * 0.3f + i)) * w
            val y = wrap(noiseOf(i * 7 + 2) - t * 0.011f * depth) * h
            val twinkle = 0.45f + 0.55f * sin(t * (0.5f + depth) + i * 1.7f)
            sprite(canvas, Sprites.spark, x, y, (1.6f + 3.2f * depth) * density, alpha * depth * max(0f, twinkle), filter)
        }
    }

    /** Grains that the wind carries low over the dunes. */
    private fun blownSand(canvas: Canvas, w: Float, h: Float, t: Float) {
        line.strokeWidth = 1f * density
        for (i in 0 until 40) {
            val pace = 0.05f + 0.07f * noiseOf(i * 3 + 1)
            val x = wrap(noiseOf(i * 7) + t * pace) * 1.1f - 0.05f
            val y = 0.70f + 0.21f * noiseOf(i * 5 + 2) + 0.010f * sin(t * 1.7f + i)
            val gust = max(0f, sin(t * 0.5f - x * 5f + i % 3))
            line.color = lerp(colors.glowHigh, colors.sceneLight, noiseOf(i)).copy(alpha = 0.34f * gust).toArgb()
            canvas.drawLine(x * w, y * h, (x - 0.35f * pace) * w, (y + 0.004f) * h, line)
        }
    }

    /** They wander, and each one lights up in its own time. */
    private fun fireflies(canvas: Canvas, w: Float, h: Float, t: Float, lively: Float) {
        for (i in 0 until 34) {
            val a = noiseOf(i * 5) * 6.28f
            val pace = 0.10f + 0.12f * noiseOf(i * 3 + 2)
            val x = noiseOf(i * 7 + 1) + 0.045f * sin(t * pace + a) + 0.018f * sin(t * pace * 2.7f + a * 3f)
            val y = 0.38f + 0.52f * noiseOf(i * 11 + 4) + 0.07f * cos(t * pace * 1.3f + a) + 0.02f * sin(t * pace * 3.1f + i)
            val blink = max(0f, sin(t * (0.7f + 0.6f * noiseOf(i)) + a * 5f))
            val bright = blink * blink * lively
            if (bright < 0.02f) continue
            val r = (5f + 6f * noiseOf(i * 13)) * density
            sprite(canvas, Sprites.halo, x * w, y * h, r * 2.4f, 0.42f * bright, warm)
            sprite(canvas, Sprites.spark, x * w, y * h, r, bright, if (i % 3 == 0) main else warm)
        }
    }

    private fun snow(canvas: Canvas, w: Float, h: Float, t: Float) {
        for (i in 0 until 64) {
            val depth = 0.25f + 0.75f * noiseOf(i * 3 + 5)
            val y = wrap(noiseOf(i * 7) + t * 0.050f * depth)
            val x = wrap(noiseOf(i * 5) + 0.018f * sin(t * 0.6f + i) - t * 0.008f * depth)
            sprite(canvas, Sprites.spark, x * w, y * h, (1.4f + 3.0f * depth) * density, 0.30f + 0.5f * depth, white, soft)
        }
    }

    private fun shootingStars(canvas: Canvas, w: Float, h: Float, t: Float) {
        for (i in 0 until 2) {
            val beat = 7.5f + 3.1f * i
            val turn = (t / beat + 0.37f * i)
            val at = wrap(turn) * beat / 1.1f // seconds of flight
            if (at > 1f) continue
            val n = turn.toInt() * 13 + i * 71
            val x0 = (0.1f + 0.7f * noiseOf(n)) * w
            val y0 = (0.02f + 0.30f * noiseOf(n + 1)) * h
            val reach = h * 1.15f
            val x = x0 + reach * at
            val y = y0 + reach * 0.42f * at
            val alpha = sin(at * PI.toFloat())
            line.strokeWidth = 1.6f * density
            for (k in 0 until 10) {
                line.color = Color.White.copy(alpha = alpha * (1f - k / 10f) * 0.8f).toArgb()
                val a = k * 0.022f * reach
                canvas.drawLine(x - a, y - a * 0.42f, x - a - 0.024f * reach, y - (a + 0.024f * reach) * 0.42f, line)
            }
            sprite(canvas, Sprites.spark, x, y, 9f * density, alpha, white)
        }
    }

    private fun bubbles(canvas: Canvas, w: Float, h: Float, t: Float) {
        for (i in 0 until 30) {
            val size = noiseOf(i * 3 + 1)
            val y = 1.05f - wrap(noiseOf(i * 7) + t * (0.030f + 0.035f * size)) * 1.12f
            val x = noiseOf(i * 11) + 0.008f * sin(t * 1.4f + i * 2f)
            sprite(canvas, Sprites.bubble, x * w, y * h, (2.5f + 8f * size * size) * density, 0.55f, white)
        }
    }

    /** A small shoal that crosses the water now and then. */
    private fun fish(canvas: Canvas, w: Float, h: Float, t: Float) {
        for (school in 0 until 2) {
            val way = if (school == 0) 1f else -1f
            val along = wrap(t * (0.020f + 0.007f * school) + 0.3f + 0.45f * school) * 1.4f - 0.2f
            for (i in 0 until 9) {
                val size = (5f + 5f * noiseOf(i + school * 40)) * density * (1.25f - 0.45f * school)
                val x = (if (way > 0) along else 1f - along) * w - way * (noiseOf(i * 3 + school) * 0.42f) * h
                val y = h * (0.42f + 0.16f * school) + (noiseOf(i * 5 + school) - 0.5f) * h * 0.26f + sin(t * 1.1f + i) * h * 0.012f
                val wag = sin(t * 7f + i * 1.3f) * 0.35f
                solid.color = lerp(colors.sceneDark, colors.sceneBody, 0.35f + 0.3f * school).copy(alpha = 0.85f).toArgb()
                path.reset()
                path.moveTo(x + way * size * 1.5f, y)
                path.quadTo(x + way * size * 0.3f, y - size * 0.62f, x - way * size * 0.9f, y)
                path.lineTo(x - way * size * 1.7f, y - size * (0.5f - wag))
                path.lineTo(x - way * size * 1.7f, y + size * (0.5f + wag))
                path.lineTo(x - way * size * 0.9f, y)
                path.quadTo(x + way * size * 0.3f, y + size * 0.62f, x + way * size * 1.5f, y)
                path.close()
                canvas.drawPath(path, solid)
            }
        }
    }

    private fun weeds(canvas: Canvas, w: Float, h: Float, t: Float) {
        line.strokeCap = Paint.Cap.ROUND
        for (i in 0 until 26) {
            // Thickest toward the edges, so that the middle stays free for the notes.
            val seat = noiseOf(i * 9 + 4)
            val x = (if (i % 2 == 0) 0.26f * seat * seat else 1f - 0.26f * seat * seat) * w
            val tall = h * (0.12f + 0.24f * noiseOf(i * 5 + 1))
            line.color = lerp(colors.sceneDark, colors.sceneBody, 0.12f + 0.40f * noiseOf(i)).toArgb()
            line.strokeWidth = (3f + 3f * noiseOf(i + 60)) * density
            path.reset()
            path.moveTo(x, h)
            val bend = sin(t * 0.8f + i * 0.7f) * tall * 0.20f
            path.cubicTo(x - bend * 0.5f, h - tall * 0.35f, x + bend, h - tall * 0.65f, x + bend * 1.6f, h - tall)
            canvas.drawPath(path, line)
        }
    }

    private fun petals(canvas: Canvas, w: Float, h: Float, t: Float) {
        for (i in 0 until 38) {
            val depth = 0.35f + 0.65f * noiseOf(i * 3 + 9)
            val fall = noiseOf(i * 7 + 3) + t * 0.036f * depth
            val y = wrap(fall) * 1.1f - 0.05f
            val x = wrap(noiseOf(i * 5 + 8) + t * 0.021f * depth + 0.022f * sin(t * 0.9f * depth + i))
            canvas.save()
            canvas.translate(x * w, y * h)
            canvas.rotate(57f * sin(t * 0.7f + i * 2f) + t * 24f * (noiseOf(i) - 0.5f) + i * 40f)
            canvas.scale(1f, 0.35f + 0.65f * abs(cos(t * 1.1f * depth + i)))
            val r = (3.5f + 6f * depth) * density
            sprite(canvas, Sprites.petal, 0f, 0f, r, 0.55f + 0.4f * depth, if (i % 3 == 0) warm else main, soft)
            canvas.restore()
        }
    }

    /** A blossoming branch that reaches in from the corner. Painted once. */
    private fun blossoms(canvas: Canvas, w: Float, h: Float, t: Float) {
        val side = h * 1.5f
        val bitmap = tree?.takeIf { abs(it.width - side / 2) < 2 } ?: paintTree(side).also { tree = it }
        canvas.save()
        canvas.rotate(sin(t * 0.45f) * 0.9f, 0f, 0f)
        rect.set(-0.06f * h, -0.10f * h, side - 0.06f * h, side - 0.10f * h)
        soft.colorFilter = null
        soft.alpha = 255
        canvas.drawBitmap(bitmap, null, rect, soft)
        canvas.restore()
    }

    private fun paintTree(side: Float): Bitmap {
        val size = max(8, (side / 2).toInt())
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val bark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            color = lerp(colors.sceneDark, Color(0xFF2A1518), 0.6f).toArgb()
        }
        val flower = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val shades = listOf(colors.glowMid, lerp(colors.glowMid, Color.White, 0.45f), colors.glowLow).map(::tint)
        var n = 0
        val tips = ArrayList<FloatArray>()

        fun grow(x: Float, y: Float, angle: Float, length: Float, thick: Float, level: Int) {
            var px = x
            var py = y
            var a = angle
            val steps = 5
            for (i in 0 until steps) {
                a += (noiseOf(++n) - 0.5f) * 0.55f
                val qx = px + cos(a) * length / steps
                val qy = py + sin(a) * length / steps
                bark.strokeWidth = thick * (1f - 0.5f * i / steps)
                canvas.drawLine(px, py, qx, qy, bark)
                px = qx
                py = qy
                if (level > 0) tips += floatArrayOf(px, py)
                if (level < 3 && i > 0) {
                    val turn = (0.45f + 0.5f * noiseOf(++n)) * if ((i + level) % 2 == 0) 1f else -1f
                    grow(px, py, a + turn, length * (0.42f + 0.12f * noiseOf(++n)), thick * 0.5f, level + 1)
                }
            }
        }
        grow(0f, size * 0.12f, 0.34f, size * 0.60f, size * 0.020f, 0)
        for ((i, tip) in tips.withIndex()) {
            for (k in 0 until 2) {
                val x = tip[0] + (noiseOf(i * 9 + k) - 0.5f) * size * 0.055f
                val y = tip[1] + (noiseOf(i * 9 + k + 4) - 0.5f) * size * 0.055f
                val r = size * (0.008f + 0.011f * noiseOf(i * 5 + k))
                for (leaf in 0 until 5) {
                    canvas.save()
                    canvas.translate(x, y)
                    canvas.rotate(72f * leaf + 40f * noiseOf(i))
                    flower.colorFilter = shades[(i + k) % 3]
                    flower.alpha = 235
                    rect.set(-r * 0.62f, -r * 1.55f, r * 0.62f, 0f)
                    canvas.drawBitmap(Sprites.petal, null, rect, flower)
                    canvas.restore()
                }
            }
        }
        return bitmap
    }

    private fun embers(canvas: Canvas, w: Float, h: Float, t: Float, lively: Float) {
        for (i in 0 until 60) {
            val pace = 0.10f + 0.16f * noiseOf(i * 3 + 7)
            val life = wrap(noiseOf(i * 7 + 1) + t * pace)
            val x = noiseOf(i * 11 + (t * pace + noiseOf(i * 7 + 1)).toInt() * 31) +
                0.012f * sin(t * 1.9f + i) * (0.4f + life)
            val y = 1f - life
            sprite(canvas, Sprites.spark, x * w, y * h, (1.6f + 3f * noiseOf(i + 3)) * density, (1f - life) * lively, if (i % 3 == 0) warm else main)
        }
    }

    private fun rain(canvas: Canvas, w: Float, h: Float, t: Float) {
        line.strokeWidth = 1.1f * density
        for (i in 0 until 54) {
            val depth = 0.4f + 0.6f * noiseOf(i * 3 + 2)
            val y = wrap(noiseOf(i * 7) + t * 0.95f * depth) * 1.2f - 0.1f
            val x = noiseOf(i * 5) * w
            line.color = lerp(colors.sceneLight, Color.White, 0.5f).copy(alpha = 0.05f + 0.13f * depth).toArgb()
            canvas.drawLine(x, y * h, x - 0.02f * h, (y + 0.085f * depth) * h, line)
        }
    }

    /** Three candles where the shader puts its pools of light. */
    private fun candles(canvas: Canvas, w: Float, h: Float, t: Float) {
        for (i in 0 until 3) {
            val x = w * (0.14f + 0.36f * i)
            val top = h * (0.60f - 0.10f * (if (i == 1) 0 else 1) + 0.02f)
            val wide = h * 0.030f
            solid.shader = LinearGradient(
                x - wide, 0f, x + wide, 0f,
                intArrayOf(0xFF8A6A44.toInt(), 0xFFFFF1D2.toInt(), 0xFFB48C5C.toInt()), floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP,
            )
            rect.set(x - wide, top, x + wide, h * 1.1f)
            canvas.drawRoundRect(rect, wide * 0.5f, wide * 0.5f, solid)
            solid.shader = null
            val lean = sin(t * 2.3f + i * 2f) * 0.10f + sin(t * 5.9f + i) * 0.05f
            val tall = h * (0.105f + 0.012f * sin(t * 7.3f + i * 3f))
            solid.color = 0xFF3A2416.toInt()
            rect.set(x - 0.8f * density, top - tall * 0.16f, x + 0.8f * density, top)
            canvas.drawRect(rect, solid)
            sprite(canvas, Sprites.halo, x, top - tall * 0.55f, h * 0.42f, 0.42f + 0.05f * sin(t * 6f + i), warm)
            flame(canvas, x, top - tall * 0.08f, tall, lean, colors.glowLow, 0.85f)
            flame(canvas, x, top - tall * 0.12f, tall * 0.72f, lean, colors.glowMid, 0.95f)
            flame(canvas, x, top - tall * 0.14f, tall * 0.44f, lean, Color(0xFFFFF7DF), 1f)
        }
    }

    private fun flame(canvas: Canvas, x: Float, y: Float, tall: Float, lean: Float, color: Color, alpha: Float) {
        val wide = tall * 0.20f
        val tip = x + lean * tall
        path.reset()
        path.moveTo(x, y)
        path.cubicTo(x - wide * 1.5f, y - tall * 0.18f, x - wide * 0.7f, y - tall * 0.55f, tip, y - tall)
        path.cubicTo(x + wide * 0.9f, y - tall * 0.55f, x + wide * 1.5f, y - tall * 0.18f, x, y)
        path.close()
        solid.color = color.copy(alpha = alpha).toArgb()
        canvas.drawPath(path, solid)
    }
}
