package tm.yakyn.ui.parts

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.flow.flowOf
import tm.yakyn.LocalGraph
import tm.yakyn.R
import tm.yakyn.ui.theme.Light
import tm.yakyn.ui.theme.Motion
import tm.yakyn.ui.theme.Shapes
import tm.yakyn.ui.theme.Type
import tm.yakyn.ui.theme.glowing

/** The file with this hash, or null until it has arrived. */
@Composable
fun rememberBlob(hash: String?): File? {
    val blobs = LocalGraph.current.blobs
    val flow = remember(hash) { if (hash != null && blobs.valid(hash)) blobs.watch(hash) else flowOf(null) }
    val start = remember(hash) { hash?.takeIf(blobs::has)?.let(blobs::file) }
    return flow.collectAsState(start).value
}

/**
 * Somebody's picture in the shape of this app. While they are here their light is on: a thin ring
 * and a glow in the colour they have chosen. Otherwise the picture loses some of its colour.
 */
@Composable
fun Avatar(
    name: String,
    picture: String?,
    accent: Int,
    size: Dp,
    modifier: Modifier = Modifier,
    lit: Boolean = false,
    group: Boolean = false,
    glow: Float = 1f,
) {
    val light = Light.of(accent)
    val spring by animateFloatAsState(if (lit) 1f else 0f, Motion.settle(), label = "light")
    // The spring swings a little past its goal, but there is no such thing as less than no light.
    val on = spring.coerceIn(0f, 1f)
    val ring = (size * 0.045f).coerceIn(1.5.dp, 4.dp)
    val file = rememberBlob(picture)
    Box(
        modifier
            .size(size)
            .glowing(Shapes.person, light, radius = size * 0.3f, strength = 0.62f * on * glow)
            .border(ring, Brush.linearGradient(listOf(light.core.copy(alpha = on), light.deep.copy(alpha = on))), Shapes.person)
            .padding(ring * 2.1f * on)
            .clip(Shapes.person)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        val saturation = remember(on) { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.45f + 0.55f * on) }) }
        if (file != null) {
            AsyncImage(
                model = file,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = if (group) null else saturation,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            val fade = if (group) 1f else 0.55f + 0.45f * on
            Box(
                Modifier.fillMaxSize().background(light.brush, alpha = fade),
                contentAlignment = Alignment.Center,
            ) {
                if (group || name.isBlank()) {
                    val icon = if (group) R.drawable.ph_users_three else R.drawable.ph_user
                    Icon(painterResource(icon), null, Modifier.size(size * 0.46f), tint = light.on)
                } else {
                    val letters = remember(name) { initials(name) }
                    val font = with(LocalDensity.current) { (size * (if (letters.length > 1) 0.32f else 0.4f)).toSp() }
                    Text(letters, style = Type.hero.copy(fontSize = font, lineHeight = font), color = light.on, maxLines = 1)
                }
            }
        }
    }
}

fun initials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return words.take(2).joinToString("") { word -> String(Character.toChars(word.codePointAt(0))) }
        .uppercase().ifEmpty { "?" }
}

@Composable
fun Glyph(icon: Int, tint: Color, modifier: Modifier = Modifier, size: Dp = 24.dp, description: String? = null) =
    Icon(painterResource(icon), description, modifier.size(size), tint = tint)

@Composable
fun Picture(file: File?, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop, description: String? = null) {
    if (file != null) AsyncImage(model = file, contentDescription = description, contentScale = scale, modifier = modifier) else Box(modifier)
}
