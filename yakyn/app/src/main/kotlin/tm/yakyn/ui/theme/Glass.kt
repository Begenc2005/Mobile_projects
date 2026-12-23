package tm.yakyn.ui.theme

import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.hazeGlass

/**
 * Lifts something off the page the way real light would: a tight dark shadow where it nearly
 * touches, and a wide faint one further down. For anything one can look through, [hollow] keeps the
 * shadow from showing through from below.
 */
@Composable
fun Modifier.lifted(shape: Shape, height: Dp = 12.dp, strength: Float = 1f, hollow: Boolean = false): Modifier {
    val palette = Yakyn.palette
    val dense = (if (palette.dark) 0.42f else 0.16f) * strength
    val wide = (if (palette.dark) 0.50f else 0.20f) * strength
    val far = Shadow(radius = height * 2.6f, color = palette.shadow, offset = DpOffset(0.dp, height), alpha = wide)
    val near = Shadow(radius = height * 0.4f, color = palette.shadow, offset = DpOffset(0.dp, height * 0.14f), alpha = dense)
    return if (hollow) around(shape, far, near) else dropShadow(shape, far).dropShadow(shape, near)
}

/** Draws shadows only outside of the shape they belong to. */
@Composable
private fun Modifier.around(shape: Shape, vararg shadows: Shadow): Modifier {
    val context = LocalGraphicsContext.current.shadowContext
    val painters = remember(shape, *shadows) { shadows.map { context.createDropShadowPainter(shape, it) } }
    return drawWithCache {
        val outline = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        onDrawBehind {
            clipPath(outline, ClipOp.Difference) { for (painter in painters) with(painter) { draw(size) } }
        }
    }
}

/** The glow of somebody's light. */
fun Modifier.glowing(shape: Shape, light: Light, radius: Dp = 18.dp, strength: Float = 0.7f): Modifier =
    if (strength <= 0f) this else dropShadow(shape, glow(light, radius, strength))

/** The same for something one can look through. */
@Composable
fun Modifier.glowingAround(shape: Shape, light: Light, radius: Dp, strength: Float): Modifier =
    if (strength <= 0f) this else around(shape, glow(light, radius, strength))

private fun glow(light: Light, radius: Dp, strength: Float) =
    Shadow(radius = radius, color = light.deep, spread = 1.dp, alpha = strength.coerceAtMost(1f))

/**
 * A pane of real glass: it blurs and bends what lies behind it and catches light on its rim. Phones
 * without shaders get a simpler blur, very old ones a tinted panel.
 */
@Composable
fun Modifier.glass(
    haze: HazeState,
    shape: RoundedCornerShape,
    tint: Color = Yakyn.palette.glass,
    height: Dp = 12.dp,
    interactionSource: InteractionSource? = null,
): Modifier {
    val palette = Yakyn.palette
    val style = remember(shape, tint, palette) {
        GlassStyle.regular.then {
            shape(shape)
            tint(tint)
            fallbackColor(palette.glassFallback)
            // Text scrolls by behind these panes, so it has to dissolve completely.
            optics { copy(depth = OpticalSizeValue.Fixed(1f), blurRadius = OpticalSizeValue.Fixed(24.dp)) }
            if (!palette.dark) {
                whitePoint(0f)
                edgeOutline(palette.shadow.copy(alpha = 0.16f), 0.7.dp, topAndBottomStrength = 0.5f)
                edgeShadow(Color.Transparent)
                // Ambient light would tint a bright pane grey.
                ambientResponse(0f)
            }
            if (interactionSource != null) pressed { scale(1.04f) }
        }
    }
    return lifted(shape, height, hollow = true).hazeGlass(HazeInput.Sources(haze), style, interactionSource = interactionSource)
}

/** Frosted glass for large areas such as sheets, where bending the light would only distract. */
@Composable
fun Modifier.frosted(haze: HazeState, tint: Color = Yakyn.palette.glass, radius: Dp = 28.dp): Modifier {
    val palette = Yakyn.palette
    val style = remember(tint, radius, palette) {
        HazeBlurStyle {
            blurEnabled(true)
            blurRadius(radius)
            noiseFactor(0.04f)
            backgroundColor(palette.ground)
            colorEffects(listOf(HazeColorEffect.tint(tint)))
            fallbackColorEffect(HazeColorEffect.tint(palette.glassFallback))
        }
    }
    return hazeBlur(HazeInput.Sources(haze), style)
}

/** Lets the content melt away under a bar instead of cutting it off. */
@Composable
fun Modifier.melting(haze: HazeState, fromTop: Boolean = true): Modifier {
    val palette = Yakyn.palette
    val style = remember(palette, fromTop) {
        val solid = listOf(0f to Color.Black, 0.62f to Color.Black, 1f to Color.Transparent)
        val stops = (if (fromTop) solid else solid.map { (1f - it.first) to it.second }.reversed()).toTypedArray()
        HazeBlurStyle {
            blurEnabled(true)
            blurRadius(22.dp)
            noiseFactor(0f)
            backgroundColor(palette.ground)
            colorEffects(listOf(HazeColorEffect.tint(palette.sky.copy(alpha = 0.55f))))
            fallbackColorEffect(HazeColorEffect.tint(palette.sky.copy(alpha = 0.94f)))
            mask(Brush.verticalGradient(*stops))
        }
    }
    return hazeBlur(HazeInput.Sources(haze), style)
}

/** A gradient that runs from top to bottom of whatever it fills. */
fun Light.falling(height: Float): Brush = Brush.linearGradient(listOf(core, deep), Offset.Zero, Offset(0f, height))
