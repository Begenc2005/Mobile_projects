package tm.yakyn.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath

/**
 * The shape of people in this app: a soft octagon, the göl of the carpets. Groups, buttons and the
 * logo use it as well. Everything else is a plain rounded rectangle.
 */
object Shapes {
    private const val TURN = 22.5f

    val octagon: RoundedPolygon = RoundedPolygon(
        numVertices = 8,
        rounding = CornerRounding(radius = 0.42f, smoothing = 0.6f),
    ).turned(TURN)

    private val circle = RoundedPolygon.circle(numVertices = 8).turned(TURN)

    /** An octagon with a wavy edge, for voices and pulses. */
    private val bloom = RoundedPolygon.star(
        numVerticesPerRadius = 8,
        innerRadius = 0.84f,
        rounding = CornerRounding(0.3f, 0.5f),
        innerRounding = CornerRounding(0.3f, 0.5f),
    ).turned(TURN)

    private val toCircle = Morph(octagon, circle)
    private val toBloom = Morph(octagon, bloom)

    val person: Shape = MorphShape(toCircle, 0f)

    /** The octagon on its way to a circle, 0 to 1. */
    fun rounder(progress: Float): Shape = MorphShape(toCircle, progress.coerceIn(0f, 1f))

    /** A path of the octagon, pushed outwards into a flower by [wave], filling [size]. */
    fun bloom(size: Size, wave: Float): Path = toBloom.toPath(wave.coerceIn(0f, 1f)).asComposePath().fitted(size)

    fun octagon(size: Size): Path = toCircle.toPath(0f).asComposePath().fitted(size)

    val panel = RoundedCornerShape(28.dp)
    val card = RoundedCornerShape(22.dp)
    val field = RoundedCornerShape(16.dp)
    val capsule = RoundedCornerShape(percent = 50)

    private class MorphShape(private val morph: Morph, private val progress: Float) : Shape {
        override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
            Outline.Generic(morph.toPath(progress).asComposePath().fitted(size))

        override fun equals(other: Any?) = other is MorphShape && other.morph === morph && other.progress == progress

        override fun hashCode() = progress.hashCode()
    }

    private fun RoundedPolygon.turned(degrees: Float): RoundedPolygon {
        val matrix = android.graphics.Matrix().apply { setRotate(degrees) }
        val point = FloatArray(2)
        return transformed { x, y ->
            point[0] = x
            point[1] = y
            matrix.mapPoints(point)
            androidx.collection.FloatFloatPair(point[0], point[1])
        }
    }

    /** Scales from the unit octagon, whose flat sides are at ±cos(22.5°), to [size]. */
    private fun Path.fitted(size: Size): Path = apply {
        val reach = 0.9239f
        transform(
            Matrix().apply {
                translate(size.width / 2, size.height / 2)
                scale(size.width / 2 / reach, size.height / 2 / reach)
            },
        )
    }
}
