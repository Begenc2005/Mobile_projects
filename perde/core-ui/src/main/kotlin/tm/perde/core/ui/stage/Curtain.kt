package tm.perde.core.ui.stage

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import kotlin.math.sin
import org.intellij.lang.annotations.Language
import tm.perde.core.ui.theme.PerdeColors

/**
 * The backdrop: a stage curtain ("perde") whose folds sway and catch light with the music.
 * A shader where the system has them, painted folds everywhere else.
 */
interface Curtain {
    fun draw(canvas: Canvas, width: Float, height: Float, time: Float, energy: Float)

    companion object {
        fun create(colors: PerdeColors): Curtain =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ShaderCurtain(colors)
            } else {
                PaintedCurtain(colors)
            }
    }
}

@Language("AGSL")
private const val CURTAIN = """
uniform float2 size;
uniform float time;
uniform float energy;
layout(color) uniform half4 shadow;
layout(color) uniform half4 cloth;
layout(color) uniform half4 shine;

half4 main(float2 p) {
    float2 uv = p / size;
    float x = uv.x * clamp(size.x / size.y, 1.2, 3.4);
    float hang = uv.y * uv.y;
    float sway = sin(uv.y * 2.4 + time * 0.35 + x) * (0.018 + 0.05 * energy) * (0.3 + hang)
               + sin(uv.y * 6.0 - time * 0.6 + x * 2.1) * 0.012 * energy;
    float u = x + sway;
    float wide = sin(u * 9.0 + sin(u * 2.7 + time * 0.09) * 1.5);
    float fine = sin(u * 23.0 + wide * 1.4);
    float fold = clamp(0.5 + 0.36 * wide + 0.16 * fine, 0.0, 1.0);
    fold = fold * fold * (3.0 - 2.0 * fold);
    float d = (uv.x - 0.5) * 1.5;
    float lamp = exp(-d * d * 1.6);
    float foot = mix(0.35, 1.0, uv.y);
    half3 c = mix(shadow.rgb, cloth.rgb, fold * (0.22 + 0.78 * lamp * foot));
    c += shine.rgb * pow(fold, 5.0) * lamp * foot * (0.05 + 0.5 * energy);
    c += shine.rgb * energy * 0.16 * smoothstep(0.35, 1.0, uv.y) * lamp;
    float grain = fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453) - 0.5;
    return half4(c + grain * 0.012, 1.0);
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class ShaderCurtain(colors: PerdeColors) : Curtain {
    private val shader = RuntimeShader(CURTAIN).apply {
        setColorUniform("shadow", colors.curtainShadow.toArgb())
        setColorUniform("cloth", colors.curtain.toArgb())
        setColorUniform("shine", colors.curtainLight.toArgb())
    }
    private val paint = Paint().apply { shader = this@ShaderCurtain.shader }

    override fun draw(canvas: Canvas, width: Float, height: Float, time: Float, energy: Float) {
        shader.setFloatUniform("size", width, height)
        shader.setFloatUniform("time", time)
        shader.setFloatUniform("energy", energy)
        paint.shader = shader // picks up the new uniforms
        canvas.drawRect(0f, 0f, width, height, paint)
    }
}

/** Vertical folds as one repeating gradient, with a second, slower one for the light. */
internal class PaintedCurtain(private val colors: PerdeColors) : Curtain {
    private val folds = Paint()
    private val light = Paint()
    private var forWidth = 0f
    private var forHeight = 0f

    private fun prepare(width: Float, height: Float) {
        if (width == forWidth && height == forHeight) return
        forWidth = width
        forHeight = height
        val shadow = colors.curtainShadow
        val cloth = lerp(shadow, colors.curtain, 0.72f)
        val mid = lerp(shadow, cloth, 0.55f)
        folds.shader = LinearGradient(
            0f, 0f, height * 0.62f, 0f,
            argb(listOf(shadow, mid, cloth, mid, shadow, cloth, mid, shadow)),
            floatArrayOf(0f, 0.14f, 0.3f, 0.42f, 0.55f, 0.72f, 0.86f, 1f),
            Shader.TileMode.REPEAT,
        )
        val c = colors.curtainLight
        light.shader = LinearGradient(
            0f, 0f, width, 0f,
            argb(listOf(c.copy(alpha = 0f), c.copy(alpha = 0.6f), c.copy(alpha = 0f))),
            floatArrayOf(0.08f, 0.5f, 0.92f),
            Shader.TileMode.CLAMP,
        )
    }

    private fun argb(c: List<Color>) = IntArray(c.size) { c[it].toArgb() }

    override fun draw(canvas: Canvas, width: Float, height: Float, time: Float, energy: Float) {
        prepare(width, height)
        val sway = sin(time * 0.35f) * height * (0.01f + 0.03f * energy)
        canvas.save()
        canvas.translate(sway, 0f)
        canvas.drawRect(-height, 0f, width + height, height, folds)
        canvas.restore()
        light.alpha = (18 + 80 * energy).toInt()
        canvas.drawRect(0f, 0f, width, height, light)
    }
}
