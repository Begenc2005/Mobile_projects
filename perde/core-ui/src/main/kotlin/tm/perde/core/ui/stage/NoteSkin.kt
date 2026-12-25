package tm.perde.core.ui.stage

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import kotlin.math.max
import kotlin.math.min

/**
 * A bar of coloured glass, painted once for its width and then stretched to any length.
 *
 * Light enters from the upper left: the left rim is bright, the body darkens to the right, and a
 * long soft reflection runs down one side. The lower end, which meets the key, glows from within.
 */
internal class NoteSkin(color: Color, width: Float, private val density: Float, light: Boolean) {
    private val w = max(6, width.toInt())
    private val radius = min(6.5f * density, w / 2f)

    /** Height of the two ends, which keep their shape. */
    val cap = (radius * 2.6f).toInt()
    private val bitmap = Bitmap.createBitmap(w, 2 * cap + MIDDLE, Bitmap.Config.ARGB_8888)
    private val from = Rect()
    private val to = RectF()

    init {
        val canvas = Canvas(bitmap)
        val h = bitmap.height.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rim = max(1f, 1.25f * density)
        val deep = lerp(color, Color.Black, if (light) 0.22f else 0.42f)
        val pale = lerp(color, Color.White, 0.55f)
        val bar = RectF(0.5f, 0.5f, w - 0.5f, h - 0.5f)
        // The rim, lit on one side.
        paint.shader = LinearGradient(
            0f, 0f, w.toFloat(), 0f,
            intArrayOf(pale.toArgb(), color.toArgb(), deep.toArgb()), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(bar, radius, radius, paint)
        // The body inside it.
        bar.inset(rim, rim)
        val inner = max(1f, radius - rim)
        paint.shader = LinearGradient(
            0f, 0f, w.toFloat(), 0f,
            intArrayOf(
                lerp(color, Color.White, 0.10f).toArgb(),
                lerp(color, Color.White, 0.22f).toArgb(),
                color.toArgb(),
                lerp(color, deep, 0.62f).toArgb(),
            ),
            floatArrayOf(0f, 0.24f, 0.56f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(bar, inner, inner, paint)
        // Glow from within at the lower end, and a little shade at the upper one.
        paint.shader = LinearGradient(
            0f, h - cap, 0f, h,
            intArrayOf(0x00FFFFFF, 0x73FFFFFF), null, Shader.TileMode.CLAMP,
        )
        canvas.save()
        canvas.clipRect(0f, h - cap, w.toFloat(), h)
        canvas.drawRoundRect(bar, inner, inner, paint)
        canvas.restore()
        paint.shader = LinearGradient(0f, 0f, 0f, cap.toFloat(), 0x38000000, 0x00000000, Shader.TileMode.CLAMP)
        canvas.save()
        canvas.clipRect(0f, 0f, w.toFloat(), cap.toFloat())
        canvas.drawRoundRect(bar, inner, inner, paint)
        canvas.restore()
        // The reflection of a tall window.
        val left = w * 0.16f
        val right = w * 0.40f
        paint.shader = LinearGradient(
            left, 0f, right, 0f, intArrayOf(0x00FFFFFF, 0x8CFFFFFF.toInt(), 0x14FFFFFF), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(left, radius * 0.9f, right, h - radius * 0.9f, (right - left) / 2, (right - left) / 2, paint)
    }

    fun draw(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, paint: Paint) {
        val end = min(cap.toFloat(), (bottom - top) / 2)
        val total = bitmap.height
        from.set(0, 0, w, cap)
        to.set(left, top, right, top + end)
        canvas.drawBitmap(bitmap, from, to, paint)
        if (bottom - top > 2 * end) {
            from.set(0, cap + 1, w, cap + MIDDLE - 1)
            to.set(left, top + end, right, bottom - end)
            canvas.drawBitmap(bitmap, from, to, paint)
        }
        from.set(0, total - cap, w, total)
        to.set(left, bottom - end, right, bottom)
        canvas.drawBitmap(bitmap, from, to, paint)
    }

    fun fits(width: Float): Boolean = max(6, width.toInt()) == w

    private companion object {
        const val MIDDLE = 8
    }
}
