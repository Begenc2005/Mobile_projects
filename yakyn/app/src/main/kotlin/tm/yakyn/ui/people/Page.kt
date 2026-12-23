package tm.yakyn.ui.people

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import tm.yakyn.R
import tm.yakyn.ui.parts.Cover
import tm.yakyn.ui.parts.IconButton
import tm.yakyn.ui.parts.backdrop
import tm.yakyn.ui.theme.Light
import tm.yakyn.ui.theme.Type
import tm.yakyn.ui.theme.Yakyn
import tm.yakyn.ui.theme.glass
import tm.yakyn.ui.theme.melting

/** Moves something up over what comes before it, and everything below along with it. */
fun Modifier.pulledUp(by: Dp) = layout { measurable, constraints ->
    val item = measurable.measure(constraints)
    val shift = by.roundToPx()
    layout(item.width, (item.height - shift).coerceAtLeast(0)) { item.place(0, -shift) }
}

private val round = RoundedCornerShape(24.dp)

@Composable
fun GlassIcon(icon: Int, description: String, haze: HazeState, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier.size(48.dp).glass(haze, round, height = 8.dp).clip(round), contentAlignment = Alignment.Center) {
        IconButton(icon, description, size = 48.dp, onClick = onClick)
    }

/** A page with a title, like the settings. The title bar melts into what scrolls below it. */
@Composable
fun Page(
    title: String,
    onBack: () -> Unit,
    place: Int = 3,
    actions: @Composable RowScope.() -> Unit = {},
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    scroll: ScrollState? = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val haze = rememberHazeState()
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().hazeSource(haze).backdrop(place).then(if (scroll != null) Modifier.verticalScroll(scroll) else Modifier)
                .imePadding().navigationBarsPadding().statusBarsPadding().padding(top = 74.dp, bottom = if (bottom != null) 96.dp else 28.dp),
            content = content,
        )
        Box(Modifier.fillMaxWidth().melting(haze)) {
            Row(
                Modifier.statusBarsPadding().height(88.dp).padding(start = 10.dp, end = 14.dp, bottom = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(R.drawable.ph_caret_left, stringResource(R.string.back), size = 48.dp, onClick = onBack)
                Text(title, Modifier.weight(1f), style = Type.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                actions()
            }
        }
        if (bottom != null) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().melting(haze, fromTop = false).imePadding().navigationBarsPadding()
                    .padding(start = 18.dp, end = 18.dp, top = 30.dp, bottom = 16.dp),
                content = bottom,
            )
        }
    }
}

/** A profile: a cover that lags behind while scrolling, and everything else on top of it. */
@Composable
fun ProfilePage(
    cover: String?,
    accent: Int,
    warmth: Float,
    onBack: () -> Unit,
    actions: @Composable RowScope.(HazeState) -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val haze = rememberHazeState()
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().hazeSource(haze).backdrop(3, Light.of(accent), warmth).verticalScroll(scroll)) {
            Cover(
                cover, accent,
                Modifier.fillMaxWidth().height(238.dp).graphicsLayer {
                    translationY = scroll.value * 0.45f
                    alpha = (1f - scroll.value / (size.height * 1.15f)).coerceIn(0f, 1f)
                },
            )
            Column(Modifier.fillMaxWidth().pulledUp(66.dp).navigationBarsPadding().padding(bottom = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, content = content)
        }
        Row(Modifier.statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassIcon(R.drawable.ph_caret_left, stringResource(R.string.back), haze, onClick = onBack)
            Box(Modifier.weight(1f))
            actions(haze)
        }
    }
}

@Composable
fun SmallNote(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = Type.small, color = Yakyn.palette.soft)
