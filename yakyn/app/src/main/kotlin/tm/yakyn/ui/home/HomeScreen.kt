package tm.yakyn.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import tm.yakyn.LocalGraph
import tm.yakyn.R
import tm.yakyn.ui.Go
import tm.yakyn.ui.parts.Badge
import tm.yakyn.ui.parts.Glyph
import tm.yakyn.ui.parts.backdrop
import tm.yakyn.ui.parts.pressable
import tm.yakyn.ui.theme.Motion
import tm.yakyn.ui.theme.Shapes
import tm.yakyn.ui.theme.Yakyn
import tm.yakyn.ui.theme.glass
import tm.yakyn.ui.theme.glowing

private class Tab(val name: Int, val icon: Int, val chosen: Int)

private val tabs = listOf(
    Tab(R.string.tab_chats, R.drawable.ph_chats_teardrop, R.drawable.ph_chats_teardrop_fill),
    Tab(R.string.tab_near, R.drawable.ph_broadcast, R.drawable.ph_broadcast_fill),
    Tab(R.string.tab_calls, R.drawable.ph_phone, R.drawable.ph_phone_fill),
    Tab(R.string.tab_me, R.drawable.ph_user_circle, R.drawable.ph_user_circle_fill),
)

@Composable
fun HomeScreen(go: Go, start: Int = 0) {
    val graph = LocalGraph.current
    var tab by rememberSaveable { mutableIntStateOf(start) }
    val present by graph.present.collectAsState()
    val unread by remember { graph.database.messages().watchUnread() }.collectAsState(0)
    val haze = rememberHazeState()
    val saved = rememberSaveableStateHolder()
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().hazeSource(haze).backdrop(tab, warmth = present.size / 5f)) {
            AnimatedContent(
                tab,
                transitionSpec = {
                    val direction = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(Motion.settle()) { it / 7 * direction } + fadeIn(tween(210, 50))) togetherWith
                        (slideOutHorizontally(Motion.settle()) { -it / 9 * direction } + fadeOut(tween(130)))
                },
                label = "tab",
            ) { shown ->
                saved.SaveableStateProvider(shown) {
                    when (shown) {
                        0 -> ChatsTab(go, onFindPeople = { tab = 1 })
                        1 -> NearTab(go)
                        2 -> CallsTab(go, onFindPeople = { tab = 1 })
                        else -> MeTab(go)
                    }
                }
            }
        }
        AnimatedVisibility(
            tab == 0,
            Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 22.dp, bottom = 100.dp),
            enter = scaleIn(Motion.lively()) + fadeIn(),
            exit = scaleOut(tween(140)) + fadeOut(tween(120)),
        ) {
            val source = remember { MutableInteractionSource() }
            Box(
                Modifier.padding(4.dp).size(60.dp).pressable(source, 0.88f).glowing(Shapes.person, Yakyn.light, 22.dp, 0.55f)
                    .drawBehindShape().selectable(false, source, null, role = Role.Button) { go.newChat() },
                contentAlignment = Alignment.Center,
            ) { Glyph(R.drawable.ph_note_pencil, Yakyn.light.on, size = 27.dp, description = stringResource(R.string.new_chat)) }
        }
        Dock(tab, unread, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 14.dp).glass(haze, DOCK, height = 16.dp)) { tab = it }
    }
}

@Composable
private fun Modifier.drawBehindShape(): Modifier {
    val light = Yakyn.light
    return drawBehind { drawPath(Shapes.octagon(size), light.brush) }
        .innerShadow(Shapes.person, Shadow(4.dp, Color.White, offset = DpOffset(0.dp, 2.dp), alpha = 0.5f))
}

private val DOCK = RoundedCornerShape(34.dp)

/** Floating navigation. The lit pill stretches towards where it is going, like a drop. */
@Composable
private fun Dock(selected: Int, unread: Int, modifier: Modifier, onSelect: (Int) -> Unit) {
    val light = Yakyn.light
    val before = remember { intArrayOf(selected, selected) }
    if (before[1] != selected) {
        before[0] = before[1]
        before[1] = selected
    }
    val forward = selected >= before[0]
    fun edge(leading: Boolean) = spring<Float>(if (leading) 0.8f else 0.86f, if (leading) 720f else Spring.StiffnessLow + 90f)
    val left by animateFloatAsState(selected.toFloat(), edge(!forward), label = "left")
    val right by animateFloatAsState(selected + 1f, edge(forward), label = "right")
    Row(
        modifier.padding(7.dp).drawBehind {
            val cell = size.width / tabs.size
            val inset = 1.dp.toPx()
            drawRoundRect(
                light.brush,
                Offset(left * cell + inset, 0f),
                Size((right - left) * cell - 2 * inset, size.height),
                CornerRadius(27.dp.toPx()),
            )
        },
    ) {
        tabs.forEachIndexed { index, tab ->
            val chosen = index == selected
            val name = stringResource(tab.name)
            val source = remember { MutableInteractionSource() }
            Box(
                Modifier.size(72.dp, 54.dp).pressable(source, 0.85f)
                    .selectable(chosen, source, null, role = Role.Tab) { onSelect(index) }
                    .semantics { contentDescription = name },
                contentAlignment = Alignment.Center,
            ) {
                Glyph(if (chosen) tab.chosen else tab.icon, if (chosen) light.on else Yakyn.palette.ink, size = 26.dp)
                if (index == 0 && unread > 0 && !chosen) {
                    Badge(unread, Modifier.align(Alignment.TopEnd).offset((-8).dp, 5.dp))
                }
            }
        }
    }
}
