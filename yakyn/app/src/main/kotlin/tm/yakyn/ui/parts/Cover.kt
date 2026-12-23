package tm.yakyn.ui.parts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import tm.yakyn.ui.theme.Light
import tm.yakyn.ui.theme.Shapes

/** The picture at the top of a profile, or octagons in somebody's light that overlap like the logo. */
@Composable
fun Cover(picture: String?, accent: Int, modifier: Modifier = Modifier) {
    val file = rememberBlob(picture)
    val light = Light.of(accent)
    Box(
        modifier.drawWithCache {
            val ground = Brush.linearGradient(listOf(light.deep, light.core), Offset(0f, size.height), Offset(size.width, 0f))
            val side = size.maxDimension * 0.62f
            val shape = Shapes.octagon(Size(side, side))
            onDrawBehind {
                drawRect(ground)
                clipRect {
                    for ((x, y, alpha) in listOf(Triple(0.78f, 0.12f, 0.26f), Triple(0.42f, 0.55f, 0.20f), Triple(0.02f, 0.0f, 0.16f), Triple(1.02f, 0.95f, 0.18f))) {
                        translate(size.width * x - side / 2, size.height * y - side / 2) { drawPath(shape, Color.White, alpha = alpha) }
                    }
                }
            }
        },
    ) { if (file != null) Picture(file, Modifier.fillMaxSize()) }
}
