package tm.perde.core.ui.stage

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Luminous smoke that rises from the played keys and curls the way real smoke does.
 *
 * A small two-dimensional flow: speeds live on a coarse grid and are kept free of sources and
 * sinks, which is what makes them swirl; the colours ride on a grid twice as fine. Everything is
 * allocated once, and nothing is computed while the air is clear. The computing is done by
 * [worker], away from the thread that draws and hears touches; the picture of the last finished
 * step is shown meanwhile.
 */
internal class LightFluid(width: Float, height: Float, private val light: Boolean, private val worker: Executor) {
    // About the same number of cells for every shape of stage, and all of them square.
    private val h = sqrt(CELLS * height / max(1f, width)).toInt().coerceIn(16, 64)
    private val w = (h * width / max(1f, height)).toInt().coerceIn(24, 220)
    private val dw = w * 2
    private val dh = h * 2

    private var vx = FloatArray(w * h)
    private var vy = FloatArray(w * h)
    private var nextVx = FloatArray(w * h)
    private var nextVy = FloatArray(w * h)
    private val pressure = FloatArray(w * h)
    private val source = FloatArray(w * h)
    private val curl = FloatArray(w * h)

    /** Red, green and blue one after the other. */
    private var dye = FloatArray(dw * dh * 3)
    private var nextDye = FloatArray(dw * dh * 3)

    private val pixels = IntArray(dw * dh)

    // The screen may still be reading the last picture while the next one is written.
    private val pictures = Array(3) { Bitmap.createBitmap(dw, dh, Bitmap.Config.ARGB_8888) }
    @Volatile
    private var current = 0
    private var pending = 0f

    @Volatile
    private var clear = true

    /** Belongs to whoever is at work on the grids. */
    private val busy = AtomicBoolean(false)

    // What was blown into the air since the last step: collected here, then handed over.
    private var gusts = FloatArray(GUSTS * 7)
    private var handed = FloatArray(GUSTS * 7)
    private var gustCount = 0
    private val rect = RectF()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { if (!light) additive(this) }

    /** Whether any smoke is left. */
    val active: Boolean get() = !clear || gustCount > 0

    /**
     * Blows into the air at [x] (0..1 across): [up] and [side] in screen heights per second,
     * [amount] of the colour [rgb] per second.
     */
    fun blow(x: Float, reach: Float, up: Float, side: Float, rgb: Int, amount: Float, dt: Float) {
        if (gustCount == GUSTS) return
        val at = 7 * gustCount++
        gusts[at] = x
        gusts[at + 1] = reach
        gusts[at + 2] = up
        gusts[at + 3] = side
        gusts[at + 4] = (rgb and 0xFFFFFF).toFloat() // exact below 2^24
        gusts[at + 5] = amount
        gusts[at + 6] = dt
    }

    private fun blowNow(x: Float, reach: Float, up: Float, side: Float, rgb: Int, amount: Float, dt: Float) {
        val cx = x * w
        val r = max(1.2f, reach * w)
        val force = min(1f, dt * 14f)
        val x0 = max(0, (cx - 2 * r).toInt())
        val x1 = min(w - 1, (cx + 2 * r).toInt() + 1)
        for (j in h - 4 until h) {
            for (i in x0..x1) {
                val d = (i + 0.5f - cx) / r
                val g = exp(-d * d) * force
                val at = j * w + i
                vy[at] += (-up * h - vy[at]) * g
                vx[at] += side * h * d * g
            }
        }
        val red = (rgb shr 16 and 255) / 255f
        val green = (rgb shr 8 and 255) / 255f
        val blue = (rgb and 255) / 255f
        val all = dw * dh
        val dx0 = max(0, ((cx - 1.6f * r) * 2).toInt())
        val dx1 = min(dw - 1, ((cx + 1.6f * r) * 2).toInt() + 1)
        for (j in dh - 5 until dh) {
            for (i in dx0..dx1) {
                val d = ((i + 0.5f) / 2 - cx) / (0.8f * r)
                val g = exp(-d * d) * amount * dt
                val at = j * dw + i
                dye[at] = min(LIMIT, dye[at] + red * g)
                dye[at + all] = min(LIMIT, dye[at + all] + green * g)
                dye[at + 2 * all] = min(LIMIT, dye[at + 2 * all] + blue * g)
            }
        }
        clear = false
    }

    /** Moves the air on. Works in steps of a sixtieth, however fast the screen is. */
    fun step(seconds: Float) {
        if (clear && gustCount == 0) return
        pending = min(pending + seconds, 3 * STEP)
        if (pending < STEP * 0.75f || !busy.compareAndSet(false, true)) return
        val steps = if (pending >= STEP * 1.75f) 2 else 1
        pending = max(0f, pending - steps * STEP)
        val count = gustCount
        gustCount = 0
        gusts = handed.also { handed = gusts }
        worker.execute {
            try {
                for (i in 0 until count) {
                    val at = 7 * i
                    blowNow(
                        handed[at], handed[at + 1], handed[at + 2], handed[at + 3],
                        handed[at + 4].toInt(), handed[at + 5], handed[at + 6],
                    )
                }
                repeat(steps) { if (!clear) advance(STEP) }
                paintPicture()
            } finally {
                busy.set(false)
            }
        }
    }

    private fun advance(dt: Float) {
        swirl(dt)
        // The speeds carry themselves along, and lose a little on the way.
        val keep = exp(-dt * 0.55f)
        for (j in 1 until h - 1) {
            for (i in 1 until w - 1) {
                val at = j * w + i
                val x = (i - dt * vx[at]).coerceIn(0.5f, w - 1.5f)
                val y = (j - dt * vy[at]).coerceIn(0.5f, h - 1.5f)
                val i0 = x.toInt()
                val j0 = y.toInt()
                val fx = x - i0
                val fy = y - j0
                val a = (1 - fx) * (1 - fy)
                val b = fx * (1 - fy)
                val c = (1 - fx) * fy
                val d = fx * fy
                val from = j0 * w + i0
                nextVx[at] = keep * (a * vx[from] + b * vx[from + 1] + c * vx[from + w] + d * vx[from + w + 1])
                nextVy[at] = keep * (a * vy[from] + b * vy[from + 1] + c * vy[from + w] + d * vy[from + w + 1])
            }
        }
        vx = nextVx.also { nextVx = vx }
        vy = nextVy.also { nextVy = vy }
        project()
        carry(dt)
    }

    /** Gives back the small whirls that the coarse grid would smooth away. */
    private fun swirl(dt: Float) {
        for (j in 1 until h - 1) {
            for (i in 1 until w - 1) {
                val at = j * w + i
                curl[at] = 0.5f * (vy[at + 1] - vy[at - 1] - vx[at + w] + vx[at - w])
            }
        }
        for (j in 2 until h - 2) {
            for (i in 2 until w - 2) {
                val at = j * w + i
                val gx = abs(curl[at + 1]) - abs(curl[at - 1])
                val gy = abs(curl[at + w]) - abs(curl[at - w])
                val size = sqrt(gx * gx + gy * gy) + 1e-4f
                val push = SWIRL * dt * curl[at] / size
                vx[at] += push * gy
                vy[at] -= push * gx
            }
        }
    }

    /** Takes out whatever would pile up or tear apart. */
    private fun project() {
        for (j in 1 until h - 1) {
            for (i in 1 until w - 1) {
                val at = j * w + i
                source[at] = 0.5f * (vx[at + 1] - vx[at - 1] + vy[at + w] - vy[at - w])
                pressure[at] *= 0.6f // last time's answer is a good first guess
            }
        }
        repeat(ROUNDS) {
            for (j in 1 until h - 1) {
                val row = j * w
                for (i in 1 until w - 1) {
                    val at = row + i
                    pressure[at] = 0.25f * (pressure[at - 1] + pressure[at + 1] + pressure[at - w] + pressure[at + w] - source[at])
                }
            }
        }
        for (j in 1 until h - 1) {
            for (i in 1 until w - 1) {
                val at = j * w + i
                vx[at] -= 0.5f * (pressure[at + 1] - pressure[at - 1])
                vy[at] -= 0.5f * (pressure[at + w] - pressure[at - w])
            }
        }
    }

    private fun carry(dt: Float) {
        val all = dw * dh
        val keep = exp(-dt * if (light) 1.1f else 1.35f)
        var most = 0f
        for (j in 0 until dh) {
            // The air's speed between the points of its own grid, or the smoke would show the squares.
            val vyAt = ((j + 0.5f) / 2 - 0.5f).coerceIn(0f, h - 1.001f)
            val vj = vyAt.toInt()
            val gy = vyAt - vj
            // Thins out toward the top of the stage.
            val here = keep * (1f - dt * 1.3f * (1f - j / dh.toFloat()))
            for (i in 0 until dw) {
                val at = j * dw + i
                val vxAt = ((i + 0.5f) / 2 - 0.5f).coerceIn(0f, w - 1.001f)
                val vi = vxAt.toInt()
                val gx = vxAt - vi
                val v = vj * w + vi
                val g0 = (1 - gx) * (1 - gy)
                val g1 = gx * (1 - gy)
                val g2 = (1 - gx) * gy
                val g3 = gx * gy
                val u1 = g0 * vx[v] + g1 * vx[v + 1] + g2 * vx[v + w] + g3 * vx[v + w + 1]
                val u2 = g0 * vy[v] + g1 * vy[v + 1] + g2 * vy[v + w] + g3 * vy[v + w + 1]
                val x = (i - 2 * dt * u1).coerceIn(0f, dw - 1.01f)
                val y = (j - 2 * dt * u2).coerceIn(0f, dh - 1.01f)
                val i0 = x.toInt()
                val j0 = y.toInt()
                val from = j0 * dw + i0
                val fx = x - i0
                val fy = y - j0
                val a = (1 - fx) * (1 - fy) * here
                val b = fx * (1 - fy) * here
                val c = (1 - fx) * fy * here
                val d = fx * fy * here
                var o = 0
                while (o <= 2 * all) {
                    val f = from + o
                    val value = a * dye[f] + b * dye[f + 1] + c * dye[f + dw] + d * dye[f + dw + 1]
                    nextDye[at + o] = value
                    if (value > most) most = value
                    o += all
                }
            }
        }
        dye = nextDye.also { nextDye = dye }
        if (most < 0.006f) reset()
    }

    private fun reset() {
        clear = true
        dye.fill(0f)
        vx.fill(0f)
        vy.fill(0f)
        pressure.fill(0f)
    }

    private fun paintPicture() {
        val all = dw * dh
        for (at in 0 until all) {
            // Thick smoke saturates instead of burning out.
            val r = dye[at]
            val g = dye[at + all]
            val b = dye[at + 2 * all]
            val most = max(r, max(g, b))
            if (most < 0.004f) {
                pixels[at] = 0
                continue
            }
            val alpha = most / (0.62f + most)
            val scale = 255f / most
            pixels[at] = ((alpha * 255f).toInt() shl 24) or ((r * scale).toInt() shl 16) or
                ((g * scale).toInt() shl 8) or (b * scale).toInt()
        }
        val next = (current + 1) % pictures.size
        pictures[next].setPixels(pixels, 0, dw, 0, 0, dw, dh)
        current = next
    }

    fun draw(canvas: Canvas, width: Float, height: Float, strength: Float) {
        if (clear) return
        paint.alpha = (255 * strength).toInt().coerceIn(0, 255)
        rect.set(0f, 0f, width, height)
        canvas.drawBitmap(pictures[current], null, rect, paint)
    }

    private companion object {
        const val CELLS = 4000f
        const val ROUNDS = 12
        const val STEP = 1f / 60f
        const val SWIRL = 16f
        const val LIMIT = 2.4f

        /** More than ten fingers and their strikes ever cause in the time of a step. */
        const val GUSTS = 96
    }
}
