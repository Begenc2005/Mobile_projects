package tm.perde.core.ui.stage

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import tm.perde.core.ui.theme.PerdeColors
import tm.perde.core.ui.theme.ThemeId

/** What a scene is told about the music. Reused from frame to frame. */
class SceneInput {
    /** Seconds; stands still when the player wants calm. */
    var time = 0f

    /** Loudness, 0..1. */
    var energy = 0f

    /** Share of the full resolution a shader is worth on this phone right now. */
    var detail = 0.6f

    /** Position across the stage 0..1, seconds since the strike and strength of the last notes. */
    val hits = FloatArray(HITS * 3)

    companion object {
        const val HITS = 8
    }
}

/** The world behind the notes. */
interface Scene {
    fun draw(canvas: Canvas, width: Float, height: Float, input: SceneInput)

    companion object {
        /** [rich] scenes need a shader; the painted ones look alike and run on anything. */
        fun create(colors: PerdeColors, density: Float, rich: Boolean = true): Scene {
            val backdrop = if (rich && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ShaderBackdrop(colors)
            } else {
                PaintedBackdrop(colors)
            }
            return SceneWithLife(backdrop, SceneLife(colors, density))
        }
    }
}

private class SceneWithLife(private val backdrop: Scene, private val life: SceneLife) : Scene {
    override fun draw(canvas: Canvas, width: Float, height: Float, input: SceneInput) {
        backdrop.draw(canvas, width, height, input)
        life.draw(canvas, width, height, input)
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class ShaderBackdrop(colors: PerdeColors) : Scene {
    private val shader = RuntimeShader(shaderOf(colors.id)).apply {
        setColorUniform("dark", colors.sceneDark.toArgb())
        setColorUniform("body", colors.sceneBody.toArgb())
        setColorUniform("shine", colors.sceneLight.toArgb())
        setColorUniform("low", colors.glowLow.toArgb())
        setColorUniform("mid", colors.glowMid.toArgb())
        setColorUniform("high", (colors.sceneAccent ?: colors.glowHigh).toArgb())
    }
    private val paint = Paint()
    private val layer = RenderNode("scene").apply { setUseCompositingLayer(true, null) }

    /**
     * Skies and curtains are soft by nature, so they are worked out on a coarser grid and stretched
     * by the compositor. That is worth a factor of three or four on every frame.
     */
    override fun draw(canvas: Canvas, width: Float, height: Float, input: SceneInput) {
        val w = max(1, (width * input.detail).toInt())
        val h = max(1, (height * input.detail).toInt())
        if (!canvas.isHardwareAccelerated || input.detail >= 1f) {
            paint(canvas, width, height, input)
            return
        }
        layer.setPosition(0, 0, w, h)
        val small = layer.beginRecording()
        try {
            paint(small, w.toFloat(), h.toFloat(), input)
        } finally {
            layer.endRecording()
        }
        canvas.save()
        canvas.scale(width / w, height / h)
        canvas.drawRenderNode(layer)
        canvas.restore()
    }

    private fun paint(canvas: Canvas, width: Float, height: Float, input: SceneInput) {
        shader.setFloatUniform("size", width, height)
        shader.setFloatUniform("time", input.time)
        shader.setFloatUniform("energy", input.energy)
        shader.setFloatUniform("hits", input.hits)
        paint.shader = shader // picks up the new uniforms
        canvas.drawRect(0f, 0f, width, height, paint)
    }
}

/** The same places for phones without shaders: gradients, silhouettes and soft lights. */
internal class PaintedBackdrop(private val colors: PerdeColors) : Scene {
    private val sky = Paint()
    private val folds = Paint()
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.FILTER_BITMAP_FLAG).apply { if (!colors.light) additive(this) }
    private val rect = RectF()
    private val shapes = ArrayList<Pair<Path, Int>>()
    private var forWidth = 0f
    private var forHeight = 0f
    private val filters = arrayOf(colors.glowLow, colors.glowMid, colors.glowHigh, colors.sceneLight)
        .map { PorterDuffColorFilter(it.toArgb(), PorterDuff.Mode.SRC_IN) }

    private fun argb(c: List<Color>) = IntArray(c.size) { c[it].toArgb() }

    private fun prepare(width: Float, height: Float) {
        if (width == forWidth && height == forHeight) return
        forWidth = width
        forHeight = height
        val (dark, body, light) = Triple(colors.sceneDark, colors.sceneBody, colors.sceneLight)
        val stops = when (colors.id) {
            ThemeId.Sakura -> argb(listOf(dark, body, lerp(body, light, 0.8f)))
            ThemeId.Karakum -> argb(listOf(dark, body, lerp(colors.glowLow, light, 0.5f)))
            ThemeId.EnchantedForest -> argb(listOf(lerp(dark, body, 0.6f), lerp(body, light, 0.25f), dark))
            ThemeId.Ocean -> argb(listOf(lerp(body, light, 0.6f), body, dark))
            ThemeId.Ember -> argb(listOf(dark, lerp(dark, body, 0.8f), colors.glowLow))
            ThemeId.MinimalWhite -> argb(listOf(body, body, dark))
            ThemeId.ClassicWood -> argb(listOf(dark, lerp(dark, body, 0.8f), lerp(dark, body, 0.55f)))
            else -> argb(listOf(dark, lerp(dark, body, 0.55f), body))
        }
        sky.shader = LinearGradient(0f, 0f, 0f, height, stops, floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        folds.shader = if (colors.id == ThemeId.ConcertHall || colors.id == ThemeId.ClassicWood) {
            val cloth = lerp(dark, body, 0.85f)
            val between = lerp(dark, cloth, 0.55f)
            LinearGradient(
                0f, 0f, height * if (colors.id == ThemeId.ConcertHall) 0.62f else 0.38f, 0f,
                argb(listOf(dark, between, cloth, between, dark, cloth, between, dark)),
                floatArrayOf(0f, 0.14f, 0.3f, 0.42f, 0.55f, 0.72f, 0.86f, 1f),
                Shader.TileMode.REPEAT,
            )
        } else {
            null
        }
        shapes.clear()
        when (colors.id) {
            ThemeId.Aurora, ThemeId.Sakura -> for (i in 0 until 3) {
                val far = lerp(lerp(body, light, 0.25f), dark, 0.35f + 0.3f * i)
                shapes += hills(width, height, 0.66f + 0.10f * i, 0.13f - 0.02f * i, i * 7f + 1f) to far.toArgb()
            }
            ThemeId.Karakum -> for (i in 0 until 3) {
                val sand = lerp(lerp(light, body, 0.45f), dark, 0.20f + 0.18f * i)
                shapes += hills(width, height, 0.78f + 0.07f * i, 0.10f - 0.015f * i, i * 5f + 2f) to sand.toArgb()
            }
            ThemeId.EnchantedForest -> for (i in 0 until 2) {
                shapes += trunks(width, height, i) to lerp(body, dark, 0.45f + 0.35f * i).toArgb()
            }
            ThemeId.NeonNight, ThemeId.RainyWindow -> for (i in 0 until 2) {
                shapes += towers(width, height, i) to lerp(body, dark, 0.45f + 0.35f * i).toArgb()
            }
            else -> Unit
        }
    }

    private fun hills(width: Float, height: Float, base: Float, swing: Float, seed: Float) = Path().apply {
        moveTo(0f, height)
        val steps = 48
        for (i in 0..steps) {
            val x = i / steps.toFloat()
            val wave = 0.55f * sin(x * 5.1f + seed) + 0.3f * sin(x * 11.7f + seed * 2.3f) + 0.15f * sin(x * 27f + seed)
            lineTo(x * width, height * (base - swing * wave))
        }
        lineTo(width, height)
        close()
    }

    private fun trunks(width: Float, height: Float, row: Int) = Path().apply {
        val gap = height * (0.42f + 0.25f * row)
        var x = gap * (0.3f + 0.4f * row)
        var i = 0
        while (x < width) {
            val w = height * (0.022f + 0.02f * row) * (0.7f + 0.8f * noiseOf(i * 3 + row * 50))
            val lean = height * 0.05f * (noiseOf(i * 5 + row) - 0.5f)
            moveTo(x + lean - w * 0.7f, 0f)
            lineTo(x - w, height * 0.8f)
            lineTo(x - w * 1.9f, height)
            lineTo(x + w * 1.9f, height)
            lineTo(x + w, height * 0.8f)
            lineTo(x + lean + w * 0.7f, 0f)
            close()
            x += gap * (0.6f + 0.8f * noiseOf(i * 7 + row * 13))
            i++
        }
        addRect(0f, height * (0.93f + 0.02f * row), width, height, Path.Direction.CW)
    }

    private fun towers(width: Float, height: Float, row: Int) = Path().apply {
        val w = height * (0.10f + 0.04f * row)
        var x = -w * 0.3f
        var i = 0
        while (x < width) {
            val tall = 0.16f + 0.34f * noiseOf(i * 7 + row * 91)
            addRect(x, height * (0.86f - tall * (1f - 0.25f * row)), x + w * 0.94f, height, Path.Direction.CW)
            x += w
            i++
        }
    }

    override fun draw(canvas: Canvas, width: Float, height: Float, input: SceneInput) {
        prepare(width, height)
        canvas.drawRect(0f, 0f, width, height, sky)
        if (folds.shader != null) {
            val sway = if (colors.id == ThemeId.ConcertHall) sin(input.time * 0.35f) * height * 0.02f else 0f
            canvas.save()
            canvas.translate(sway, 0f)
            canvas.drawRect(-height, 0f, width + height, height, folds)
            canvas.restore()
        }
        when (colors.id) {
            ThemeId.Sakura -> {
                light(canvas, width * 0.70f, height * 0.57f, height * 0.75f, 2, 0.45f)
                solid.color = lerp(Color.White, colors.glowHigh, 0.25f).toArgb()
                canvas.drawCircle(width * 0.70f, height * 0.57f, height * 0.27f, solid)
            }
            ThemeId.Aurora -> for (i in 0 until 4) {
                val x = width * (0.14f + 0.24f * i + 0.05f * sin(input.time * 0.2f + i))
                rect.set(x - height * 0.7f, height * 0.02f, x + height * 0.7f, height * 0.62f)
                glow.colorFilter = filters[1 + i % 2]
                glow.alpha = (60 + 70 * input.energy).toInt()
                canvas.drawBitmap(Sprites.beam, null, rect, glow)
            }
            ThemeId.Cosmic -> {
                light(canvas, width * 0.3f, height * 0.5f, height * 1.1f, 0, 0.30f)
                light(canvas, width * 0.62f, height * 0.25f, height * 0.9f, 1, 0.18f)
            }
            ThemeId.Karakum -> {
                light(canvas, width * 0.36f, height * 0.72f, height * 0.8f, 2, 0.5f)
                solid.color = lerp(Color.White, colors.glowHigh, 0.3f).toArgb()
                canvas.drawCircle(width * 0.74f, height * 0.23f, height * 0.075f, solid)
            }
            ThemeId.EnchantedForest -> light(canvas, width * 0.42f, -height * 0.1f, height * 1.3f, 3, 0.55f)
            ThemeId.Ocean -> light(canvas, width * 0.42f, 0f, height * 1.2f, 3, 0.45f)
            ThemeId.Ember -> light(canvas, width * 0.5f, height * 1.1f, width * 0.6f, 1, 0.5f)
            else -> light(canvas, width * 0.5f, height * 0.6f, height * 1.1f, 3, 0.16f + 0.2f * input.energy)
        }
        for ((path, color) in shapes) {
            solid.color = color
            canvas.drawPath(path, solid)
        }
        for (i in 0 until SceneInput.HITS) {
            val strength = input.hits[i * 3 + 2] * exp(-input.hits[i * 3 + 1] * 1.8f)
            if (strength > 0.02f) {
                light(canvas, input.hits[i * 3] * width, height, height * 0.7f, min(2, (input.hits[i * 3] * 3).toInt()), 0.6f * strength)
            }
        }
    }

    private fun light(canvas: Canvas, x: Float, y: Float, r: Float, filter: Int, alpha: Float) {
        glow.colorFilter = filters[filter]
        glow.alpha = (255 * alpha.coerceIn(0f, 1f)).toInt()
        rect.set(x - r, y - r, x + r, y + r)
        canvas.drawBitmap(Sprites.halo, null, rect, glow)
    }
}

/** A repeatable random number, 0..1. */
internal fun noiseOf(i: Int): Float {
    var x = i * 374761393 + 668265263
    x = (x xor (x ushr 13)) * 1274126177
    return ((x xor (x ushr 16)) and 0xFFFFFF) / 16777216f
}

internal fun additive(paint: Paint) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        paint.blendMode = android.graphics.BlendMode.PLUS
    } else {
        paint.xfermode = android.graphics.PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
}
