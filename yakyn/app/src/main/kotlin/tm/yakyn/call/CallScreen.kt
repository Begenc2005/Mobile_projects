package tm.yakyn.call

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tm.yakyn.LocalGraph
import tm.yakyn.R
import tm.yakyn.data.CallResult
import tm.yakyn.ui.duration
import tm.yakyn.ui.parts.Avatar
import tm.yakyn.ui.parts.Glyph
import tm.yakyn.ui.parts.IconButton
import tm.yakyn.ui.parts.Picture
import tm.yakyn.ui.parts.backdrop
import tm.yakyn.ui.parts.pictureGlass
import tm.yakyn.ui.parts.pressable
import tm.yakyn.ui.parts.rememberBlob
import tm.yakyn.ui.theme.Light
import tm.yakyn.ui.theme.Motion
import tm.yakyn.ui.theme.Shapes
import tm.yakyn.ui.theme.Type
import tm.yakyn.ui.theme.Yakyn
import tm.yakyn.ui.theme.glass
import tm.yakyn.ui.theme.glowingAround
import tm.yakyn.ui.theme.lifted

private val red = Color(0xFFE5404A)
private val green = Color(0xFF1FB878)

@Composable
fun CallScreen(small: Boolean, onAnswer: (camera: Boolean) -> Unit, onCamera: (Boolean) -> Unit, onLeaveOpen: () -> Unit) {
    val graph = LocalGraph.current
    val current by graph.calls.state.collectAsState()
    // While the window closes it keeps showing what was there.
    var last by remember { mutableStateOf(current) }
    if (current != null) last = current
    val state = last ?: return
    val videos by graph.calls.videos.collectAsState()
    val haze = rememberHazeState()
    val light = Light.of(state.accent)
    val watching = state.phase == Phase.Talking && (state.camera || state.people.any { it.camera })
    val crowd = state.isGroup && state.phase == Phase.Talking && state.present.size > 1
    var controls by remember { mutableStateOf(true) }
    LaunchedEffect(watching, controls, crowd) {
        if (watching && !crowd && controls) {
            delay(5_000)
            controls = false
        }
        if (!watching) controls = true
    }
    BackHandler(state.phase != Phase.Ringing) { onLeaveOpen() }
    Box(Modifier.fillMaxSize().background(Yakyn.palette.ground)) {
        Box(
            Modifier.fillMaxSize().hazeSource(haze).backdrop(1, light, 1f)
                .clickable(remember { MutableInteractionSource() }, null, enabled = watching && !crowd) { controls = !controls },
        ) {
            Atmosphere(state)
            val other = state.people.firstOrNull { it.camera && it.id in videos }
            when {
                crowd -> Crowd(state, small)
                watching && other != null -> Video(videos[other.id], graph.calls.egl, Modifier.fillMaxSize())
                else -> Voices(state, small)
            }
            if (watching) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x73000000), 0.2f to Color.Transparent, 0.72f to Color.Transparent, 1f to Color(0x80000000))))
            }
        }
        if (small) return@Box
        if (state.camera && !crowd && state.phase != Phase.Ended) OwnPicture(state, Modifier.fillMaxSize(), room = controls)
        AnimatedVisibility(controls, Modifier.align(Alignment.TopCenter), enter = fadeIn() + slideInVertically { -it / 2 }, exit = fadeOut() + slideOutVertically { -it / 2 }) {
            Row(Modifier.statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (state.phase != Phase.Ringing) IconButton(R.drawable.ph_caret_down, stringResource(R.string.minimise), background = pictureGlass, tint = Color.White, size = 46.dp, onClick = onLeaveOpen)
                if (watching) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(state.title, style = Type.heading, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Status(state, Color.White.copy(alpha = 0.8f))
                    }
                    Box(Modifier.size(46.dp)) {
                        if (state.camera) IconButton(R.drawable.ph_camera_rotate, stringResource(R.string.switch_camera), background = pictureGlass, tint = Color.White, size = 46.dp) { graph.calls.switchCamera() }
                    }
                }
            }
        }
        AnimatedVisibility(
            controls && state.phase != Phase.Ended, Modifier.align(Alignment.BottomCenter),
            enter = fadeIn() + slideInVertically(Motion.settle()) { it }, exit = fadeOut() + slideOutVertically(Motion.settle()) { it },
        ) {
            if (state.phase == Phase.Ringing) Ringing(state, onAnswer) else Controls(state, haze, onCamera)
        }
    }
}

/** The other person's picture, far out of focus, fills the room with their colours. */
@Composable
private fun Atmosphere(state: CallState) {
    val file = rememberBlob(state.picture) ?: return
    Picture(file, Modifier.fillMaxSize().graphicsLayer { alpha = 0.55f; scaleX = 1.3f; scaleY = 1.3f }.blur(70.dp))
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x8C0A1824), Color(0x4D0A1824), Color(0xD90A1824)))))
}

@Composable
private fun Status(state: CallState, color: Color, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(state.connectedAt) {
        while (state.connectedAt > 0) {
            now = SystemClock.elapsedRealtime()
            delay(250)
        }
    }
    val broken = state.connectedAt > 0 && state.connected.isEmpty()
    val text = when (state.phase) {
        Phase.Ringing -> stringResource(if (state.isGroup) R.string.incoming_group_call else if (state.video) R.string.incoming_video_call else R.string.incoming_call)
        Phase.Calling -> stringResource(if (state.people.any { it.attendance == Attendance.Ringing }) R.string.ringing else R.string.calling)
        Phase.Talking -> when {
            state.connectedAt == 0L -> stringResource(R.string.connecting)
            broken -> stringResource(R.string.reconnecting)
            else -> duration(now - state.connectedAt)
        }
        Phase.Ended -> stringResource(
            when (state.result) {
                CallResult.Declined -> R.string.call_declined
                CallResult.Busy -> R.string.call_busy
                CallResult.Unanswered -> R.string.call_unanswered
                CallResult.Failed -> R.string.call_failed
                else -> R.string.call_ended
            },
        )
    }
    Text(text, modifier, style = Type.name, color = color, textAlign = TextAlign.Center)
}

/** One person, or a small circle of people, without pictures. The voice makes the light bloom. */
@Composable
private fun Voices(state: CallState, small: Boolean) {
    val graph = LocalGraph.current
    val levels by graph.calls.levels.collectAsState()
    val loudest = state.people.maxOfOrNull { levels[it.id] ?: 0f } ?: 0f
    val waiting = state.phase == Phase.Calling || state.phase == Phase.Ringing
    Column(Modifier.fillMaxSize().padding(bottom = if (small) 0.dp else 150.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Blossom(state.title, state.picture, state.accent, if (small) 84.dp else 164.dp, loudest, waiting, state.phase != Phase.Ended, state.isGroup)
        if (small) return@Column
        Text(state.title, Modifier.padding(start = 28.dp, end = 28.dp, top = 40.dp), style = Type.hero, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        AnimatedContent(state.phase to (state.connectedAt > 0), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "status", modifier = Modifier.padding(top = 8.dp)) {
            it.first
            Status(state, Yakyn.palette.soft)
        }
        if (state.isGroup) {
            // Who is asked, and once people talk, who is still there.
            val who = if (state.phase == Phase.Talking && state.present.isNotEmpty()) state.present else state.people
            Text(
                pluralStringResource(R.plurals.people, who.size, who.size) + ": " + who.joinToString(", ") { it.name.substringBefore(' ') },
                Modifier.padding(horizontal = 40.dp, vertical = 10.dp), style = Type.small, color = Yakyn.palette.faint, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Blossom(name: String, picture: String?, accent: Int, size: Dp, level: Float, waiting: Boolean, lit: Boolean, group: Boolean = false) {
    val light = Light.of(accent)
    // Voices are quiet most of the time; the root makes small movements visible.
    val loud by animateFloatAsState(sqrt(level.coerceIn(0f, 1f)), spring(0.7f, 260f), label = "voice")
    val time = rememberInfiniteTransition(label = "call").animateFloat(0f, 1f, infiniteRepeatable(tween(2_600, easing = LinearEasing)), label = "ring")
    Box(
        Modifier.size(size).drawBehind {
            fun petal(scale: Float, wave: Float, alpha: Float) {
                val side = this.size.width * scale
                translate((this.size.width - side) / 2, (this.size.height - side) / 2) { drawPath(Shapes.bloom(Size(side, side), wave), light.brush, alpha = alpha.coerceIn(0f, 1f)) }
            }
            if (waiting) {
                for (i in 0..2) {
                    val at = (time.value + i / 3f) % 1f
                    petal(1f + at * 1.15f, 0f, (1f - at) * (1f - at) * 0.34f)
                }
            } else if (lit) {
                petal(1.2f + loud * 0.75f, loud, 0.12f + loud * 0.10f)
                petal(1.1f + loud * 0.42f, loud * 0.8f, 0.18f + loud * 0.16f)
            }
        },
    ) { Avatar(name, picture, accent, size, lit = lit, group = group) }
}

// ---- Group calls ----

private class Tile(val id: String, val name: String, val label: String, val picture: String?, val accent: Int, val video: org.webrtc.VideoTrack?, val muted: Boolean, val connecting: Boolean, val own: Boolean)

@Composable
private fun Crowd(state: CallState, small: Boolean) {
    val graph = LocalGraph.current
    val videos by graph.calls.videos.collectAsState()
    val levels by graph.calls.levels.collectAsState()
    val prefs by graph.settings.state.collectAsState()
    val me = prefs.profile
    val tiles = state.present.map { Tile(it.id, it.name, it.name, it.picture, it.accent, videos[it.id].takeIf { _ -> it.camera }, !it.microphone, it.attendance == Attendance.Connecting, false) } +
        Tile(graph.messenger.me, me?.name.orEmpty(), stringResource(R.string.you), me?.avatar, me?.accent ?: 0, graph.calls.ownVideo.takeIf { state.camera }, !state.microphone, false, true)
    val shown = if (small) tiles.sortedByDescending { levels[it.id] ?: 0f }.take(1) else tiles
    val columns = if (shown.size <= 2) 1 else 2
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(start = 10.dp, end = 10.dp, top = if (small) 0.dp else 66.dp, bottom = if (small) 0.dp else 124.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (row in 0 until ceil(shown.size / columns.toFloat()).toInt()) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (tile in shown.drop(row * columns).take(columns)) androidx.compose.runtime.key(tile.id) {
                    TileView(tile, levels[tile.id] ?: 0f, state.front, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun TileView(tile: Tile, level: Float, front: Boolean, modifier: Modifier) {
    val light = Light.of(tile.accent)
    val speaking by animateFloatAsState(if (level > 0.04f && !tile.muted) 1f else 0f, tween(180), label = "speaking")
    val shape = RoundedCornerShape(28.dp)
    BoxWithConstraints(
        modifier.fillMaxSize().glowingAround(shape, light, 22.dp, 0.6f * speaking).clip(shape).background(Color(0x66173044)).border(2.5.dp, light.core.copy(alpha = speaking), shape),
        contentAlignment = Alignment.Center,
    ) {
        val size = minOf(maxWidth, maxHeight) * 0.42f
        if (tile.video != null) {
            Video(tile.video, LocalGraph.current.calls.egl, Modifier.fillMaxSize(), mirror = tile.own && front)
        } else {
            Blossom(tile.name, tile.picture, tile.accent, size.coerceAtMost(120.dp), level, waiting = false, lit = !tile.connecting)
        }
        Row(
            Modifier.align(Alignment.BottomStart).padding(10.dp).background(pictureGlass, Shapes.capsule).padding(horizontal = 11.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (tile.muted) Glyph(R.drawable.ph_microphone_slash_fill, Color.White, size = 14.dp, description = stringResource(R.string.muted))
            Text(if (tile.connecting) stringResource(R.string.connecting) else tile.label, style = Type.tiny, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Oneself, small, in whichever corner one likes. */
@Composable
private fun OwnPicture(state: CallState, modifier: Modifier, room: Boolean) {
    val graph = LocalGraph.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val at = remember { Animatable(Offset.Unspecified.let { Offset(-1f, -1f) }, Offset.VectorConverter) }
    var area by remember { mutableStateOf(IntSize.Zero) }
    val width = with(density) { 112.dp.toPx() }
    val height = with(density) { 164.dp.toPx() }
    val edge = with(density) { 14.dp.toPx() }
    val top = with(density) { 96.dp.toPx() }
    val bottom = with(density) { (if (room) 156.dp else 40.dp).toPx() }
    fun corner(from: Offset): Offset {
        val x = if (from.x + width / 2 < area.width / 2f) edge else area.width - width - edge
        val y = if (from.y + height / 2 < area.height / 2f) top else area.height - height - bottom
        return Offset(x, y)
    }
    LaunchedEffect(area, bottom) {
        if (area == IntSize.Zero) return@LaunchedEffect
        if (at.value.x < 0) at.snapTo(corner(Offset(area.width.toFloat(), area.height.toFloat()))) else at.animateTo(corner(at.value), Motion.settle())
    }
    Box(modifier.onSizeChanged { area = it }) {
        if (at.value.x < 0) return@Box
        val shape = RoundedCornerShape(26.dp)
        Box(
            Modifier.offset { IntOffset(at.value.x.roundToInt(), at.value.y.roundToInt()) }.size(112.dp, 164.dp).lifted(shape, 14.dp).clip(shape)
                .background(Color(0xFF173044)).border(1.5.dp, Color(0x40FFFFFF), shape).pointerInput(Unit) {
                    detectDragGestures(onDragEnd = { scope.launch { at.animateTo(corner(at.value), Motion.lively()) } }) { change, by ->
                        change.consume()
                        scope.launch { at.snapTo(at.value + by) }
                    }
                },
        ) { Video(graph.calls.ownVideo, graph.calls.egl, Modifier.fillMaxSize(), mirror = state.front) }
    }
}

// ---- Buttons ----

@Composable
private fun RoundButton(
    icon: Int, text: String, color: Color, modifier: Modifier = Modifier, tint: Color = Color.White, size: Dp = 76.dp, pulse: Boolean = false, onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val beat = if (pulse) rememberInfiniteTransition(label = "beat").animateFloat(1f, 1.09f, infiniteRepeatable(tween(620), RepeatMode.Reverse), label = "beat").value else 1f
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.size(size).graphicsLayer { scaleX = beat; scaleY = beat }.pressable(source, 0.88f).lifted(Shapes.person, 12.dp).background(color, Shapes.person)
                .clickable(source, null, role = Role.Button, onClick = onClick).semantics { contentDescription = text },
            contentAlignment = Alignment.Center,
        ) { Glyph(icon, tint, size = size * 0.42f) }
        Text(text, style = Type.label, color = Color.White.copy(alpha = 0.85f))
    }
}

@Composable
private fun Ringing(state: CallState, onAnswer: (Boolean) -> Unit) {
    val graph = LocalGraph.current
    Column(Modifier.navigationBarsPadding().padding(bottom = 40.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (state.video) {
            Row(
                Modifier.padding(bottom = 30.dp).clip(Shapes.capsule).background(Color(0x26FFFFFF)).clickable { onAnswer(false) }.padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(R.drawable.ph_video_camera_slash_fill, Color.White, size = 19.dp)
                Text(stringResource(R.string.answer_without_camera), style = Type.label, color = Color.White)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RoundButton(R.drawable.ph_phone_disconnect_fill, stringResource(R.string.decline), red) { graph.calls.decline() }
            RoundButton(if (state.video) R.drawable.ph_video_camera_fill else R.drawable.ph_phone_fill, stringResource(R.string.answer), green, pulse = true) { onAnswer(state.video) }
        }
    }
}

private fun icon(route: AudioRoute) = when (route) {
    AudioRoute.Earpiece -> R.drawable.ph_speaker_high
    AudioRoute.Speaker -> R.drawable.ph_speaker_high_fill
    AudioRoute.Headset -> R.drawable.ph_headphones
    AudioRoute.Bluetooth -> R.drawable.ph_bluetooth
}

private val bar = RoundedCornerShape(40.dp)

@Composable
private fun Controls(state: CallState, haze: HazeState, onCamera: (Boolean) -> Unit) {
    val graph = LocalGraph.current
    val audio by graph.calls.audio.collectAsState()
    var choosing by remember { mutableStateOf(false) }
    Column(Modifier.navigationBarsPadding().padding(bottom = 22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AnimatedVisibility(choosing, enter = fadeIn() + scaleIn(Motion.lively(), 0.8f), exit = fadeOut()) {
            Row(Modifier.glass(haze, bar).padding(7.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (route in audio.available) Control(icon(route), stringResource(name(route)), route == audio.current) {
                    graph.calls.choose(route)
                    choosing = false
                }
            }
        }
        Row(Modifier.glass(haze, bar, height = 18.dp).padding(9.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Control(
                if (state.microphone) R.drawable.ph_microphone else R.drawable.ph_microphone_slash_fill,
                stringResource(if (state.microphone) R.string.mute_microphone else R.string.unmute_microphone), !state.microphone,
            ) { graph.calls.setMicrophone(!state.microphone) }
            Control(
                if (state.camera) R.drawable.ph_video_camera_fill else R.drawable.ph_video_camera_slash,
                stringResource(if (state.camera) R.string.camera_off else R.string.camera_on), state.camera,
            ) { onCamera(!state.camera) }
            Control(icon(audio.current), stringResource(name(audio.current)), audio.current != AudioRoute.Earpiece) {
                when {
                    audio.available.size > 2 -> choosing = !choosing
                    audio.available.size == 2 -> graph.calls.choose(audio.available.first { it != audio.current })
                }
            }
            val source = remember { MutableInteractionSource() }
            val hangUp = stringResource(R.string.hang_up)
            Box(
                Modifier.size(74.dp, 62.dp).pressable(source, 0.9f).background(red, Shapes.capsule).clickable(source, null, role = Role.Button) { graph.calls.hangUp() }.semantics { contentDescription = hangUp },
                contentAlignment = Alignment.Center,
            ) { Glyph(R.drawable.ph_phone_disconnect_fill, Color.White, size = 28.dp) }
        }
    }
}

private fun name(route: AudioRoute) = when (route) {
    AudioRoute.Earpiece -> R.string.route_earpiece
    AudioRoute.Speaker -> R.string.route_speaker
    AudioRoute.Headset -> R.string.route_headset
    AudioRoute.Bluetooth -> R.string.route_bluetooth
}

@Composable
private fun Control(icon: Int, description: String, on: Boolean, onClick: () -> Unit) {
    val background by animateColorAsState(if (on) Color.White else Color(0x1FFFFFFF), label = "background")
    val tint by animateColorAsState(if (on) Color(0xFF0F2231) else Color.White, label = "tint")
    val source = remember { MutableInteractionSource() }
    Box(
        Modifier.size(62.dp).pressable(source, 0.88f).background(background, Shapes.capsule).clickable(source, null, role = Role.Button, onClick = onClick).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Glyph(icon, tint, size = 26.dp) }
}
