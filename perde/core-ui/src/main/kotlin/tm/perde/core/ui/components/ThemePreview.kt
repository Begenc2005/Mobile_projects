package tm.perde.core.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tm.perde.core.ui.stage.Scene
import tm.perde.core.ui.stage.SceneInput
import tm.perde.core.ui.stage.rememberRich
import tm.perde.core.ui.theme.LocalPerdeColors
import tm.perde.core.ui.theme.ThemeId
import tm.perde.core.ui.theme.colorsOf

/** A window into the world of a theme: the real scene, small and alive, over a strip of its keys. */
@Composable
fun ThemePreview(
    id: ThemeId,
    name: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 92.dp,
    moving: Boolean = true,
) {
    val here = LocalPerdeColors.current
    val colors = remember(id) { colorsOf(id) }
    val density = LocalDensity.current.density
    val assets = LocalContext.current.assets
    val trusted = rememberRich("previews")
    val scene = remember(id, trusted) { Scene.create(colors, density * 0.55f, assets, trusted) }
    val input = remember { SceneInput() }
    val clock = sceneClock(moving)
    var place by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .selectable(selected, role = Role.RadioButton, onClick = onSelect)
            .border(if (selected) 3.dp else 1.dp, if (selected) here.accent else here.panelLine, shape),
    ) {
        Spacer(
            Modifier.matchParentSize().onPlaced { place = it }.drawBehind {
                // Scrolled out of sight: the next frame looks again.
                if (moving && place?.takeIf { it.isAttached }?.boundsInWindow()?.isEmpty == true) {
                    clock()
                    return@drawBehind
                }
                val time = 18f + clock()
                input.time = time
                input.energy = 0.25f
                input.detail = 0.6f
                for (i in 0 until 3) {
                    // Three notes that keep coming back, each at its own place.
                    input.hits[i * 3] = 0.24f + 0.27f * i
                    input.hits[i * 3 + 1] = (time * 0.8f + i * 0.9f) % 2.7f
                    input.hits[i * 3 + 2] = 0.8f
                }
                val stage = size.height * 0.76f
                drawIntoCanvas {
                    val canvas = it.nativeCanvas
                    canvas.save()
                    canvas.clipRect(0f, 0f, size.width, stage)
                    scene.draw(canvas, size.width, stage, input)
                    canvas.restore()
                }
                drawRect(colors.keyBed, Offset(0f, stage), Size(size.width, size.height - stage))
                val keys = 14
                val w = size.width / keys
                for (i in 0 until keys) {
                    drawRect(colors.ivory, Offset(i * w + 0.5f, stage), Size(w - 1f, size.height))
                }
                for (i in 0 until keys) {
                    if (i % 7 == 2 || i % 7 == 6) continue
                    drawRect(colors.ebony, Offset((i + 0.68f) * w, stage), Size(w * 0.62f, (size.height - stage) * 0.6f))
                }
                drawRect(colors.felt, Offset(0f, stage), Size(size.width, 1.5.dp.toPx()))
            },
        )
        Text(
            name,
            style = MaterialTheme.typography.labelLarge.copy(
                color = colors.text,
                shadow = Shadow(if (colors.light) Color.White else Color.Black, blurRadius = 10f),
            ),
            maxLines = 1,
            modifier = Modifier.align(Alignment.TopStart).padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}
