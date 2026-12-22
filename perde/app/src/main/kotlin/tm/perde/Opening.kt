package tm.perde

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin
import tm.perde.core.ui.theme.BodoniModa

private const val FOLDS = 9

/**
 * "Perde" is Turkish for curtain, and for the key of an instrument. So the app opens like a
 * theater: velvet halves part and show the piano. It lets every touch through, and nobody has to
 * wait for it.
 */
@Composable
fun Opening(calm: Boolean) {
    var over by rememberSaveable { mutableStateOf(false) }
    if (over || calm) return
    val name = remember { Animatable(0f) }
    val apart = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        name.animateTo(1f, tween(420))
        apart.animateTo(1f, tween(1_250, 120, CubicBezierEasing(0.55f, 0f, 0.15f, 1f)))
        over = true
    }
    Box(Modifier.fillMaxSize().clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                val open = apart.value
                val half = size.width / 2
                for (side in 0..1) {
                    // Gathered cloth: the folds get narrower and deeper while the hem trails behind.
                    val width = half * (1f - 0.80f * open)
                    val shift = -half * 0.24f * open * open
                    val fold = width / FOLDS
                    for (i in 0 until FOLDS) {
                        val left = i * fold + shift
                        val lit = 0.42f + 0.58f * sin((i + 1f) / FOLDS * PI.toFloat() * 0.8f)
                        val x = if (side == 0) left else size.width - left - fold
                        drawRect(
                            Brush.horizontalGradient(
                                0f to shade(0.10f),
                                0.38f to shade(0.62f * lit + 0.25f * open),
                                0.52f to shade(0.80f * lit + 0.20f * open),
                                1f to shade(0.08f),
                                startX = x,
                                endX = x + fold,
                            ),
                            Offset(x, 0f),
                            Size(fold + 1f, size.height),
                        )
                    }
                    val edge = if (side == 0) width + shift else size.width - width - shift
                    val trim = 5.dp.toPx()
                    drawRect(
                        Brush.verticalGradient(listOf(Color(0xFFF3D28A), Color(0xFFB8842E), Color(0xFFF3D28A))),
                        Offset(if (side == 0) edge - trim else edge, 0f),
                        Size(trim, size.height),
                    )
                }
            },
        )
        Text(
            stringResource(R.string.app_name),
            style = TextStyle(fontFamily = BodoniModa, fontSize = 72.sp, color = Color(0xFFFFE7B8)),
            modifier = Modifier.graphicsLayer {
                alpha = name.value * (1f - apart.value * 3.2f).coerceIn(0f, 1f)
                val scale = 0.94f + 0.06f * name.value + 0.25f * apart.value
                scaleX = scale
                scaleY = scale
            },
        )
    }
}

private fun shade(light: Float) = Color(
    red = 0.10f + 0.62f * light,
    green = 0.02f + 0.10f * light,
    blue = 0.04f + 0.15f * light,
)
