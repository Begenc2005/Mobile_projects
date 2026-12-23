package tm.yakyn.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring

/** Things here have weight: they start at once, arrive softly and hardly ever bounce. */
object Motion {
    val arrive = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

    fun <T> settle(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.86f, stiffness = 380f)

    fun <T> lively(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.62f, stiffness = 520f)

    fun <T> calm(): FiniteAnimationSpec<T> = spring(dampingRatio = 1f, stiffness = 90f)
}
