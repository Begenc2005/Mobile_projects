package tm.perde.core.ui.stage

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.ui.graphics.toArgb
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReferenceArray
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min
import tm.perde.core.ui.theme.PerdeColors
import tm.perde.core.ui.theme.ThemeId

/**
 * The scenes for phones that cannot run their shaders, or not fast enough: a few moments of each,
 * painted beforehand by the same shaders (tools/scenes/render.py), that melt into one another.
 */
internal class ScenePictures(private val colors: PerdeColors, private val assets: AssetManager) : Scene {

    private class Shape(val key: Char, val aspect: Float)

    private val moments = momentsOf(colors.id)
    private var shape: Shape? = null
    private var small = false
    private var pictures = AtomicReferenceArray<Bitmap?>(moments.count)

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val glow = Paint(Paint.FILTER_BITMAP_FLAG).apply { if (!colors.light) additive(this) }
    private val filters = arrayOf(colors.glowLow, colors.glowMid, colors.glowHigh)
        .map { PorterDuffColorFilter(it.toArgb(), PorterDuff.Mode.SRC_IN) }
    private val source = Rect()
    private val target = RectF()

    private fun prepare(width: Float, height: Float) {
        val aspect = width / height
        val best = SHAPES.minBy { abs(it.aspect / aspect + aspect / it.aspect) }
        val tiny = height < 160
        if (best === shape && tiny == small) return
        shape = best
        small = tiny
        val fresh = AtomicReferenceArray<Bitmap?>(moments.count)
        pictures = fresh
        // The first one at once, so that there is never a hole; the others when there is time.
        fresh.set(0, load(best, 0, tiny))
        if (!tiny) for (i in 1 until moments.count) LOADER.execute { fresh.set(i, load(best, i, false)) }
    }

    private fun load(shape: Shape, moment: Int, small: Boolean): Bitmap? = runCatching {
        assets.open("scenes/${colors.id.name}-${shape.key}$moment.webp").use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { if (small) inSampleSize = 2 })
        }
    }.getOrNull()

    override fun draw(canvas: Canvas, width: Float, height: Float, input: SceneInput) {
        prepare(width, height)
        val turn = input.time / moments.seconds
        val now = floor(turn)
        val part = turn - now
        val first = Math.floorMod(now.toInt(), moments.count)
        if (!picture(canvas, pictures.get(first) ?: pictures.get(0), width, height, 1f)) {
            canvas.drawColor(colors.sceneBody.toArgb())
        }
        val next = pictures.get((first + 1) % moments.count)
        if (next != null && moments.count > 1 && part > 0.004f) picture(canvas, next, width, height, part * part * (3 - 2 * part))
        for (i in 0 until SceneInput.HITS) {
            val strength = input.hits[i * 3 + 2] * exp(-input.hits[i * 3 + 1] * 1.8f)
            if (strength > 0.02f) {
                val at = input.hits[i * 3]
                light(canvas, at * width, height, height * 0.7f, min(2, (at * 3).toInt()), 0.6f * strength)
            }
        }
    }

    private fun picture(canvas: Canvas, bitmap: Bitmap?, width: Float, height: Float, alpha: Float): Boolean {
        if (bitmap == null) return false
        paint.alpha = (255 * alpha).toInt().coerceIn(0, 255)
        // A little stretching goes unnoticed; what is missing beyond that is cut off.
        val have = bitmap.width / bitmap.height.toFloat()
        val stretch = (width / height / have).coerceIn(0.8f, 1.25f)
        val scale = maxOf(width / (bitmap.width * stretch), height / bitmap.height)
        val w = min(bitmap.width, (width / (scale * stretch)).toInt())
        val h = min(bitmap.height, (height / scale).toInt())
        val left = (bitmap.width - w) / 2
        val top = bitmap.height - h
        source.set(left, top, left + w, top + h)
        target.set(0f, 0f, width, height)
        canvas.drawBitmap(bitmap, source, target, paint)
        return true
    }

    private fun light(canvas: Canvas, x: Float, y: Float, r: Float, filter: Int, alpha: Float) {
        glow.colorFilter = filters[filter]
        glow.alpha = (255 * alpha.coerceIn(0f, 1f)).toInt()
        target.set(x - r, y - r, x + r, y + r)
        canvas.drawBitmap(Sprites.halo, null, target, glow)
    }

    private class Moments(val count: Int, val seconds: Float)

    private companion object {
        val SHAPES = listOf(Shape('a', 2.0f), Shape('b', 3.5f), Shape('c', 5.4f))

        val LOADER = Executors.newSingleThreadExecutor { work ->
            Thread(work, "scene-pictures").apply {
                isDaemon = true
                priority = Thread.MIN_PRIORITY
            }
        }!!

        /** How many there are, and how long one takes to become the next. As in render.py. */
        fun momentsOf(id: ThemeId): Moments = when (id) {
            ThemeId.ConcertHall -> Moments(3, 2.5f)
            ThemeId.Aurora -> Moments(5, 2.5f)
            ThemeId.Karakum -> Moments(1, 6f)
            ThemeId.Sakura -> Moments(3, 3f)
            ThemeId.Ocean -> Moments(5, 1.2f)
            ThemeId.EnchantedForest -> Moments(3, 4f)
            ThemeId.RainyWindow -> Moments(4, 1.6f)
            ThemeId.Cosmic -> Moments(2, 6f)
            ThemeId.Ember -> Moments(6, 0.24f)
            ThemeId.NeonNight -> Moments(4, 1.5f)
            ThemeId.ClassicWood -> Moments(3, 0.7f)
            ThemeId.MinimalWhite -> Moments(2, 8f)
        }
    }
}
