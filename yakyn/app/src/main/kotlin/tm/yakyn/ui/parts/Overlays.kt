package tm.yakyn.ui.parts

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tm.yakyn.ui.theme.Motion
import tm.yakyn.ui.theme.Shapes
import tm.yakyn.ui.theme.Type
import tm.yakyn.ui.theme.Yakyn
import tm.yakyn.ui.theme.frosted
import tm.yakyn.ui.theme.glass
import tm.yakyn.ui.theme.lifted

/**
 * Sheets, dialogs and menus live in the same window as the screens, not in windows of their own.
 * Only that way can their glass blur what is really behind them.
 */
@Stable
class Overlays {
    internal enum class Kind { Sheet, Dialog, Full }

    internal class Entry(val kind: Kind) {
        var visible by mutableStateOf(false)
        var dismiss by mutableStateOf<() -> Unit>({})
        var content by mutableStateOf<@Composable ColumnScope.() -> Unit>({})
    }

    internal val entries = mutableStateListOf<Entry>()
    internal var message by mutableStateOf<Pair<Int?, String>?>(null)

    /** Shows a short message at the top for a moment. */
    fun tell(text: String, icon: Int? = null) {
        message = icon to text
    }
}

val LocalOverlays = staticCompositionLocalOf<Overlays> { error("no overlay host") }

/** For full overlays: the screen behind, and how far the overlay has opened. */
val LocalOverlayHaze = staticCompositionLocalOf<HazeState> { error("not in an overlay") }
val LocalOverlayProgress = staticCompositionLocalOf<State<Float>> { error("not in an overlay") }

@Composable
fun OverlayHost(content: @Composable () -> Unit) {
    val overlays = remember { Overlays() }
    val haze = rememberHazeState()
    CompositionLocalProvider(LocalOverlays provides overlays) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().hazeSource(haze)) { content() }
            for (entry in overlays.entries.toList()) key(entry) { Layer(entry, haze) { overlays.entries -= entry } }
            Message(overlays, haze)
        }
    }
}

@Composable
private fun Layer(entry: Overlays.Entry, haze: HazeState, remove: () -> Unit) {
    val state = remember { MutableTransitionState(false) }
    state.targetState = entry.visible
    if (state.isIdle && !state.currentState && !state.targetState) LaunchedEffect(Unit) { remove() }
    BackHandler(entry.visible) { entry.dismiss() }
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(state, enter = fadeIn(tween(220)), exit = fadeOut(tween(200))) {
            Box(
                Modifier.fillMaxSize()
                    .background(if (entry.kind == Overlays.Kind.Full) Color.Transparent else Color.Black.copy(alpha = if (Yakyn.palette.dark) 0.46f else 0.26f))
                    .clickable(remember { MutableInteractionSource() }, indication = null) { entry.dismiss() },
            )
        }
        when (entry.kind) {
            Overlays.Kind.Sheet -> AnimatedVisibility(
                state,
                Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(Motion.settle()) { it },
                exit = slideOutVertically(tween(230, easing = androidx.compose.animation.core.FastOutLinearInEasing)) { it },
            ) { SheetPanel(entry, haze) }
            Overlays.Kind.Dialog -> AnimatedVisibility(
                state,
                Modifier.align(Alignment.Center),
                enter = fadeIn(tween(160)) + scaleIn(Motion.settle(), 0.86f),
                exit = fadeOut(tween(140)) + scaleOut(tween(140), 0.94f),
            ) {
                Column(
                    Modifier.padding(28.dp).imePadding().widthIn(max = 420.dp).fillMaxWidth()
                        .lifted(Shapes.panel, 24.dp).clip(Shapes.panel).frosted(haze)
                        .border(1.dp, Yakyn.palette.line, Shapes.panel).swallowTaps().padding(24.dp),
                    content = entry.content,
                )
            }
            Overlays.Kind.Full -> AnimatedVisibility(state, enter = fadeIn(tween(160)), exit = fadeOut(tween(190))) {
                val progress = transition.animateFloat({ Motion.settle() }, label = "progress") {
                    if (it == EnterExitState.Visible) 1f else 0f
                }
                CompositionLocalProvider(LocalOverlayHaze provides haze, LocalOverlayProgress provides progress) {
                    Column(Modifier.fillMaxSize(), content = entry.content)
                }
            }
        }
    }
}

private val sheetShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)

@Composable
private fun SheetPanel(entry: Overlays.Entry, haze: HazeState) {
    val scope = rememberCoroutineScope()
    val pulled = remember { Animatable(0f) }
    var height by remember { mutableStateOf(1) }
    fun pull(by: Float) {
        scope.launch { pulled.snapTo((pulled.value + by).coerceAtLeast(0f)) }
    }
    fun letGo(velocity: Float) {
        if (pulled.value > height * 0.28f || velocity > 1_600f) entry.dismiss() else scope.launch { pulled.animateTo(0f, Motion.settle()) }
    }
    // A list inside the sheet scrolls first, then the sheet itself moves.
    val nested = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y >= 0 || pulled.value <= 0f) return Offset.Zero
                val used = maxOf(available.y, -pulled.value)
                pull(used)
                return Offset(0f, used)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y <= 0 || source != NestedScrollSource.UserInput) return Offset.Zero
                pull(available.y)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pulled.value <= 0f) return Velocity.Zero
                letGo(available.y)
                return available
            }
        }
    }
    Column(
        Modifier
            .widthIn(max = 640.dp)
            .fillMaxWidth()
            .onSizeChanged { height = it.height.coerceAtLeast(1) }
            .offset { IntOffset(0, pulled.value.roundToInt()) }
            .lifted(sheetShape, 28.dp)
            .clip(sheetShape)
            .frosted(haze)
            .background(Brush.verticalGradient(0f to Yakyn.palette.line, 0.12f to Color.Transparent))
            .swallowTaps()
            .nestedScroll(nested)
            .draggable(rememberDraggableState(::pull), Orientation.Vertical, onDragStopped = { letGo(it) })
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp, bottom = 6.dp).size(38.dp, 4.dp).background(Yakyn.palette.faint.copy(alpha = 0.5f), Shapes.capsule))
        entry.content(this)
    }
}

private fun Modifier.swallowTaps() = clickable(null, indication = null) {}

@Composable
private fun Message(overlays: Overlays, haze: HazeState) {
    val current = overlays.message
    var shown by remember { mutableStateOf<Pair<Int?, String>?>(null) }
    LaunchedEffect(current) {
        if (current != null) {
            shown = current
            delay(2_600)
            overlays.message = null
        }
    }
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = 10.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(
            current != null,
            enter = slideInVertically(Motion.settle()) { -it * 2 } + fadeIn(),
            exit = slideOutVertically(tween(220)) { -it * 2 } + fadeOut(),
        ) {
            Row(
                Modifier.padding(horizontal = 24.dp, vertical = 16.dp).glass(haze, RoundedCornerShape(22.dp))
                    .padding(horizontal = 18.dp, vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                shown?.first?.let { Glyph(it, Yakyn.light.text(), size = 20.dp) }
                Text(shown?.second.orEmpty(), style = Type.label, textAlign = TextAlign.Start)
            }
        }
    }
}

@Composable
private fun Overlay(kind: Overlays.Kind, visible: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val overlays = LocalOverlays.current
    val entry = remember { Overlays.Entry(kind) }
    SideEffect {
        entry.dismiss = onDismiss
        if (visible) entry.content = content
    }
    LaunchedEffect(visible) {
        if (visible && entry !in overlays.entries) overlays.entries += entry
        entry.visible = visible
    }
    DisposableEffect(Unit) { onDispose { entry.visible = false } }
}

/** A panel that slides up from the bottom. */
@Composable
fun Sheet(visible: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    Overlay(Overlays.Kind.Sheet, visible, onDismiss, content)

/** Covers everything. The content draws its own background and animates itself in and out. */
@Composable
fun FullOverlay(visible: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    Overlay(Overlays.Kind.Full, visible, onDismiss, content)

@Composable
fun Question(
    visible: Boolean,
    title: String,
    text: String,
    action: String,
    onDismiss: () -> Unit,
    dangerous: Boolean = false,
    onAction: () -> Unit,
) = Overlay(Overlays.Kind.Dialog, visible, onDismiss) {
    Text(title, style = Type.title)
    Text(text, Modifier.padding(top = 10.dp, bottom = 22.dp), style = Type.body, color = Yakyn.palette.soft)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PlainButton(androidx.compose.ui.res.stringResource(tm.yakyn.R.string.cancel), Modifier.weight(1f), onClick = onDismiss)
        LightButton(action, Modifier.weight(1f), dangerous = dangerous) {
            onDismiss()
            onAction()
        }
    }
}

@Composable
fun Dialog(visible: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    Overlay(Overlays.Kind.Dialog, visible, onDismiss, content)
