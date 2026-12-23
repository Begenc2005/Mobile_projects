package tm.yakyn.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import kotlin.math.hypot
import kotlin.math.max
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * A light that spreads from under the fingertip.
 *
 * It takes the place of the system's ripple, which ends the whole app on Android 8 ("Trying to start
 * new animators … without an animation handle") when the pressed thing leaves the screen in that moment.
 */
data class TouchLight(private val color: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = TouchNode(interactionSource, color)
}

private class TouchNode(private val source: InteractionSource, private val color: Color) : Modifier.Node(), DrawModifierNode {
    private var at by mutableStateOf(Offset.Unspecified)
    private val spread = Animatable(0f)
    private val pressed = Animatable(0f)
    private val focused = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            // A list uses the same line again for somebody else.
            pressed.snapTo(0f)
            focused.snapTo(0f)
            var growing: Job? = null
            var fading: Job? = null
            // What holds the steady tint: a keyboard's focus or a mouse above it.
            var held = 0
            fun hold(change: Int) {
                held = max(0, held + change)
                launch { focused.animateTo(if (held > 0) 1f else 0f, tween(150)) }
            }
            source.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        fading?.cancel()
                        growing?.cancel()
                        at = interaction.pressPosition
                        growing = launch {
                            spread.snapTo(0f)
                            launch { pressed.animateTo(1f, tween(90)) }
                            spread.animateTo(1f, tween(340, easing = LinearOutSlowInEasing))
                        }
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        val grown = growing
                        fading?.cancel()
                        fading = launch {
                            // Even the shortest tap is seen to arrive.
                            if (interaction is PressInteraction.Release) grown?.join() else grown?.cancel()
                            pressed.animateTo(0f, tween(260))
                        }
                    }
                    is FocusInteraction.Focus, is HoverInteraction.Enter -> hold(1)
                    is FocusInteraction.Unfocus, is HoverInteraction.Exit -> hold(-1)
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (focused.value > 0f) drawRect(color, alpha = 0.08f * focused.value)
        val strength = pressed.value
        if (strength <= 0f || size.isEmpty()) return
        val center = if (at.isSpecified) at else size.run { Offset(width / 2, height / 2) }
        val farthest = hypot(max(center.x, size.width - center.x), max(center.y, size.height - center.y))
        val radius = max(1f, farthest * (0.25f + 1.25f * spread.value))
        drawRect(
            Brush.radialGradient(
                0f to color.copy(alpha = 0.13f), 0.55f to color.copy(alpha = 0.09f), 1f to color.copy(alpha = 0f),
                center = center, radius = radius,
            ),
            alpha = strength,
        )
    }
}
