package tm.perde.core.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The picture on a song. Each motif is a small poster made of paper-cut shapes. */
enum class Motif { Moon, Sun, Stars, Waves, Hills, Snow, Dance, Drops, Fire, Night, Leaves, March }

private class Inks(val ground: Color, val deep: Color, val shape: Color, val light: Color)

private val INKS = listOf(
    Inks(Color(0xFF12304A), Color(0xFF0A1B2C), Color(0xFF3F88B5), Color(0xFFF7E3B0)),
    Inks(Color(0xFFD9503A), Color(0xFF8C2A22), Color(0xFFF5A24B), Color(0xFFFFE9C7)),
    Inks(Color(0xFF0E4B47), Color(0xFF062B2A), Color(0xFF35A28C), Color(0xFFF6D88F)),
    Inks(Color(0xFFE9B44C), Color(0xFFB4702A), Color(0xFFD8572A), Color(0xFFFFF6DF)),
    Inks(Color(0xFF5B1F33), Color(0xFF2E0E1B), Color(0xFFC9485B), Color(0xFFFFD9C2)),
    Inks(Color(0xFF2C5E3F), Color(0xFF16331F), Color(0xFF8DBF5A), Color(0xFFFBEFC4)),
    Inks(Color(0xFFEFE3CE), Color(0xFFC9B48E), Color(0xFF1F4E79), Color(0xFFD6452B)),
    Inks(Color(0xFF17191F), Color(0xFF08090C), Color(0xFFE0A33E), Color(0xFFF6F1E4)),
    Inks(Color(0xFF7CB9C9), Color(0xFF35768C), Color(0xFFF7F1E1), Color(0xFFE8604C)),
    Inks(Color(0xFFF08A8F), Color(0xFFB8475B), Color(0xFFFFD6CC), Color(0xFF3A1B2B)),
)

private val NIGHTLY = setOf(Motif.Moon, Motif.Stars, Motif.Night, Motif.Snow)
private val NIGHT_INKS = listOf(INKS[0], INKS[2], INKS[7], INKS[4], INKS[0])

/**
 * Draws the cover of a song. The same [seed] always gives the same picture; [time] in seconds lets
 * it breathe.
 */
@Composable
fun CoverArt(seed: String, motif: Motif?, modifier: Modifier = Modifier, time: () -> Float = { 0f }) {
    val hash = remember(seed) { seed.fold(17) { h, c -> h * 31 + c.code } and 0x7FFFFFFF }
    val picture = motif ?: Motif.entries[hash % Motif.entries.size]
    // Moons, stars and cities belong to the night.
    val palette = if (picture in NIGHTLY) NIGHT_INKS else INKS
    val inks = palette[(hash / 13) % palette.size]
    Spacer(
        modifier.clipToBounds().drawWithCache {
            val ground = Brush.linearGradient(
                listOf(lerp(inks.ground, inks.light, 0.10f), inks.ground, inks.deep),
                start = Offset.Zero,
                end = Offset(size.width * 0.6f, size.height * 1.25f),
            )
            val path = Path()
            onDrawBehind {
                drawRect(ground)
                poster(picture, inks, hash, time(), path)
                // A breath of shadow at the foot keeps titles readable on top of it.
                drawRect(
                    Brush.verticalGradient(0.55f to Color.Transparent, 1f to inks.deep.copy(alpha = 0.55f)),
                )
            }
        },
    )
}

private fun random(hash: Int, i: Int): Float {
    var x = hash * 31 + i * 374761393
    x = (x xor (x ushr 13)) * 1274126177
    return ((x xor (x ushr 16)) and 0xFFFFFF) / 16777216f
}

private fun DrawScope.poster(motif: Motif, c: Inks, hash: Int, t: Float, path: Path) {
    val w = size.width
    val h = size.height
    val r = { i: Int -> random(hash, i) }
    when (motif) {
        Motif.Moon -> {
            val o = Offset(w * (0.55f + 0.2f * r(1)), h * 0.40f)
            for (i in 3 downTo 1) drawCircle(c.light, h * (0.25f + 0.075f * i + 0.008f * sin(t + i)), o, alpha = 0.07f)
            drawCircle(c.light, h * 0.25f, o)
            drawCircle(c.shape, h * 0.045f, o + Offset(-h * 0.08f, -h * 0.05f), alpha = 0.22f)
            drawCircle(c.shape, h * 0.065f, o + Offset(h * 0.07f, h * 0.06f), alpha = 0.18f)
            drawRect(c.deep, Offset(0f, h * 0.70f), Size(w, h))
            for (i in 0 until 7) {
                val y = h * (0.73f + 0.038f * i)
                val half = h * (0.24f - 0.026f * i) * (0.8f + 0.25f * sin(t * 1.3f + i * 1.9f))
                drawRoundRect(c.light, Offset(o.x - half, y), Size(half * 2, h * 0.012f), CornerRadius(h * 0.006f), alpha = 0.8f - 0.08f * i)
            }
        }
        Motif.Sun -> {
            val o = Offset(w * 0.5f, h * 0.92f)
            for (i in 0 until 18) {
                rotate(i * 20f + t * 2.5f, o) {
                    path.reset()
                    path.moveTo(o.x, o.y)
                    path.lineTo(o.x - w * 0.10f, o.y - w * 1.2f)
                    path.lineTo(o.x + w * 0.10f, o.y - w * 1.2f)
                    path.close()
                    drawPath(path, c.shape, alpha = 0.55f)
                }
            }
            drawCircle(c.deep, h * 0.46f, o, alpha = 0.35f)
            drawCircle(c.light, h * 0.40f, o)
            drawCircle(c.shape, h * 0.30f, o)
        }
        Motif.Stars -> {
            path.reset()
            val points = List(7) { Offset(w * (0.10f + 0.135f * it), h * (0.20f + 0.50f * r(it + 3))) }
            path.moveTo(points[0].x, points[0].y)
            for (p in points.drop(1)) path.lineTo(p.x, p.y)
            drawPath(path, c.light, alpha = 0.45f, style = Stroke(h * 0.007f))
            for (i in 0 until 34) {
                drawCircle(c.light, h * (0.004f + 0.009f * r(i + 40)), Offset(w * r(i + 80), h * r(i + 120)), alpha = 0.3f + 0.5f * (0.5f + 0.5f * sin(t * 1.7f + i)))
            }
            for ((i, p) in points.withIndex()) star(path, p, h * (0.05f + 0.04f * r(i + 9)), c.light, t * 8f + i * 20f)
        }
        Motif.Waves -> for (band in 0 until 6) {
            path.reset()
            val base = h * (0.34f + 0.125f * band)
            path.moveTo(0f, h)
            path.lineTo(0f, base)
            for (k in 0..24) {
                val x = w * k / 24f
                path.lineTo(x, base + h * 0.055f * sin(k * 0.62f + band * 1.4f + t * (0.8f + 0.12f * band) + r(band) * 6f))
            }
            path.lineTo(w, h)
            path.close()
            if (band == 0) drawCircle(c.light, h * 0.17f, Offset(w * (0.25f + 0.5f * r(2)), h * 0.27f))
            drawPath(path, lerp(c.shape, c.deep, band / 6.5f))
        }
        Motif.Hills -> {
            drawCircle(c.light, h * 0.15f, Offset(w * (0.2f + 0.6f * r(4)), h * (0.27f + 0.012f * sin(t * 0.6f))))
            for (layer in 0 until 4) {
                path.reset()
                path.moveTo(0f, h)
                for (k in 0..6) {
                    val x = w * k / 6f
                    val y = h * (0.42f + 0.14f * layer - 0.17f * r(layer * 9 + k) * (1f - layer * 0.15f))
                    if (k == 0) path.lineTo(0f, y) else path.lineTo(x, y)
                }
                path.lineTo(w, h)
                path.close()
                drawPath(path, lerp(c.shape, c.deep, layer / 3.6f))
            }
        }
        Motif.Snow -> {
            path.reset()
            path.addOval(androidx.compose.ui.geometry.Rect(Offset(w * 0.3f, h * 1.35f), h * 0.85f))
            drawPath(path, c.light, alpha = 0.92f)
            for (i in 0 until 3) {
                val x = w * (0.60f + 0.13f * i)
                val tall = h * (0.44f - 0.07f * i)
                for (k in 0 until 3) {
                    path.reset()
                    val top = h * 0.86f - tall + tall * 0.26f * k
                    path.moveTo(x, top)
                    path.lineTo(x - tall * (0.16f + 0.07f * k), top + tall * 0.42f)
                    path.lineTo(x + tall * (0.16f + 0.07f * k), top + tall * 0.42f)
                    path.close()
                    drawPath(path, lerp(c.shape, c.deep, 0.35f * k))
                }
            }
            for (i in 0 until 40) {
                val y = (r(i + 60) + t * (0.03f + 0.03f * r(i))) % 1f
                drawCircle(c.light, h * (0.006f + 0.013f * r(i + 20)), Offset(w * r(i + 100), h * y), alpha = 0.85f)
            }
        }
        Motif.Dance -> {
            val o = Offset(w * 0.5f, h * 0.46f)
            for (i in 0 until 5) {
                val turn = t * (0.10f + 0.03f * i) + i * 1.25f + r(i)
                val away = h * 0.20f
                drawCircle(
                    if (i % 2 == 0) c.shape else c.light,
                    h * (0.30f - 0.035f * i),
                    o + Offset(cos(turn) * away * 1.7f, sin(turn) * away),
                    alpha = 0.62f,
                )
            }
            drawCircle(c.deep, h * 0.07f, o)
        }
        Motif.Drops -> for (i in 0 until 13) {
            val x = w * (i + 0.5f) / 13f
            val y = h * (0.16f + 0.52f * r(i + 5)) + h * 0.018f * sin(t * 1.5f + i)
            drawLine(c.light, Offset(x, 0f), Offset(x, y), h * 0.006f, alpha = 0.5f)
            drawCircle(if (i % 3 == 0) c.light else c.shape, h * (0.030f + 0.035f * r(i + 31)), Offset(x, y))
        }
        Motif.Fire -> {
            for (layer in 0 until 4) {
                path.reset()
                val tall = h * (0.98f - 0.22f * layer)
                val half = w * (0.36f - 0.075f * layer)
                val lean = w * 0.03f * sin(t * 2.2f + layer)
                path.moveTo(w * 0.5f - half, h * 1.02f)
                path.cubicTo(w * 0.5f - half * 1.2f, h - tall * 0.45f, w * 0.5f - half * 0.1f, h - tall * 0.52f, w * 0.5f + lean, h - tall)
                path.cubicTo(w * 0.5f + half * 0.3f, h - tall * 0.60f, w * 0.5f + half * 1.25f, h - tall * 0.42f, w * 0.5f + half, h * 1.02f)
                path.close()
                drawPath(path, lerp(c.shape, c.light, layer / 3f), alpha = 0.9f)
            }
        }
        Motif.Night -> {
            for (i in 0 until 26) drawCircle(c.light, h * 0.007f, Offset(w * r(i), h * 0.5f * r(i + 50)), alpha = 0.4f + 0.4f * sin(t * 2f + i))
            var x = -w * 0.02f
            var i = 0
            while (x < w) {
                val wide = w * (0.07f + 0.05f * r(i + 7))
                val top = h * (0.72f - 0.42f * r(i + 17))
                drawRect(lerp(c.deep, c.ground, 0.15f + 0.3f * (i % 2)), Offset(x, top), Size(wide * 0.94f, h))
                for (row in 0 until 9) for (col in 0 until 3) {
                    if (r(i * 40 + row * 3 + col) < 0.45f) continue
                    drawRect(
                        if (r(i + row + col) > 0.7f) c.shape else c.light,
                        Offset(x + wide * (0.14f + 0.26f * col), top + h * (0.05f + 0.065f * row)),
                        Size(wide * 0.15f, h * 0.032f),
                        alpha = 0.85f,
                    )
                }
                x += wide
                i++
            }
        }
        Motif.Leaves -> for (i in 0 until 9) {
            val seat = Offset(w * (0.5f + 0.012f * i), h * 1.04f)
            val angle = -78f + 19.5f * i + 1.6f * sin(t * 1.1f + i)
            rotate(angle, seat) {
                val tall = h * (0.98f - 0.05f * kotlin.math.abs(i - 4))
                path.reset()
                path.moveTo(seat.x, seat.y)
                path.cubicTo(seat.x - h * 0.15f, seat.y - tall * 0.4f, seat.x - h * 0.10f, seat.y - tall * 0.8f, seat.x, seat.y - tall)
                path.cubicTo(seat.x + h * 0.10f, seat.y - tall * 0.8f, seat.x + h * 0.15f, seat.y - tall * 0.4f, seat.x, seat.y)
                path.close()
                drawPath(path, lerp(c.shape, if (i % 2 == 0) c.light else c.deep, 0.32f))
                drawLine(c.deep, seat, Offset(seat.x, seat.y - tall * 0.94f), h * 0.006f, alpha = 0.6f)
            }
        }
        Motif.March -> {
            val step = w / 7f
            for (i in -2 until 9) {
                path.reset()
                val x = i * step * 1.4f + (t * step * 0.10f) % (step * 1.4f)
                path.moveTo(x, h)
                path.lineTo(x + step * 0.7f, h)
                path.lineTo(x + step * 0.7f + h * 0.8f, 0f)
                path.lineTo(x + h * 0.8f, 0f)
                path.close()
                drawPath(path, c.shape, alpha = 0.55f)
            }
            star(path, Offset(w * 0.5f, h * 0.46f), h * 0.30f, c.light, t * 4f)
            star(path, Offset(w * 0.5f, h * 0.46f), h * 0.17f, c.shape, t * 4f)
        }
    }
}

private fun DrawScope.star(path: Path, at: Offset, radius: Float, color: Color, degrees: Float) {
    path.reset()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) radius else radius * 0.42f
        val a = (i * 36 - 90 + degrees) / 180f * PI.toFloat()
        val p = Offset(at.x + r * cos(a), at.y + r * sin(a))
        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    path.close()
    drawPath(path, color)
}
