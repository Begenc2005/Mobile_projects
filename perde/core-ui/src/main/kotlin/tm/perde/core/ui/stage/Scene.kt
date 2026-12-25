package tm.perde.core.ui.stage

import android.content.res.AssetManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.toArgb
import kotlin.math.max
import tm.perde.core.ui.theme.PerdeColors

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
        /** [rich] scenes need a shader; pictures of the same places run on anything. */
        fun create(colors: PerdeColors, density: Float, assets: AssetManager, rich: Boolean = true): Scene {
            val backdrop = if (rich && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ShaderBackdrop(colors)
            } else {
                ScenePictures(colors, assets)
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
