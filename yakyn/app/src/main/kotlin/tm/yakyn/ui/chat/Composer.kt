package tm.yakyn.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tm.yakyn.Graph
import tm.yakyn.LocalGraph
import tm.yakyn.R
import tm.yakyn.core.FileRef
import tm.yakyn.data.Message
import tm.yakyn.ui.describe
import tm.yakyn.ui.duration
import tm.yakyn.ui.parts.Glyph
import tm.yakyn.ui.parts.IconButton
import tm.yakyn.ui.parts.LocalOverlays
import tm.yakyn.ui.theme.Motion
import tm.yakyn.ui.theme.Shapes
import tm.yakyn.ui.theme.Type
import tm.yakyn.ui.theme.Yakyn
import tm.yakyn.ui.theme.glass
import tm.yakyn.ui.theme.glowing

/** What is about to be sent. */
class Draft {
    var text by mutableStateOf(TextFieldValue())
    var replyTo by mutableStateOf<Message?>(null)
    var editing by mutableStateOf<Message?>(null)
    var files by mutableStateOf<List<Uri>>(emptyList())
    val focus = FocusRequester()

    /** There may be nothing to focus, for example when the other person is blocked. */
    fun focusNow() {
        runCatching { focus.requestFocus() }
    }
}

private val panel = RoundedCornerShape(29.dp)

@Composable
fun Composer(
    draft: Draft,
    haze: HazeState,
    modifier: Modifier = Modifier,
    replyAuthor: String,
    onAttach: () -> Unit,
    onCamera: () -> Unit,
    onSend: () -> Unit,
    onVoice: (FileRef) -> Unit,
    onRecording: (Boolean) -> Unit,
) {
    val graph = LocalGraph.current
    val context = LocalContext.current
    val palette = Yakyn.palette
    val light = Yakyn.light
    val levels by graph.recorder.levels.collectAsState()
    var locked by remember { mutableStateOf(false) }
    var pull by remember { mutableFloatStateOf(0f) }
    val recording = levels != null
    LaunchedEffect(recording) { onRecording(recording) }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f).glass(haze, panel, height = 10.dp).clip(panel).animateContentSize(Motion.settle())) {
            val quoted = draft.editing ?: draft.replyTo
            AnimatedVisibility(quoted != null && !recording, enter = expandVertically(Motion.settle()) + fadeIn(), exit = shrinkVertically(Motion.settle()) + fadeOut()) {
                val shown = remember { mutableStateOf(quoted) }
                if (quoted != null) shown.value = quoted
                Row(Modifier.padding(start = 9.dp, end = 5.dp, top = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    shown.value?.let {
                        Quote(
                            if (draft.editing != null) stringResource(R.string.editing) else replyAuthor, it.kind, context.describe(it),
                            light.text(), Modifier.weight(1f).clip(RoundedCornerShape(20.dp)),
                        )
                    }
                    IconButton(R.drawable.ph_x, stringResource(R.string.cancel), tint = palette.soft, size = 40.dp, iconSize = 18.dp) {
                        if (draft.editing != null) draft.text = TextFieldValue()
                        draft.editing = null
                        draft.replyTo = null
                    }
                }
            }
            if (draft.files.isNotEmpty() && !recording) PendingFiles(draft)
            AnimatedContent(recording, transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) }, label = "mode") { voice ->
                if (voice) {
                    RecordingBar(levels.orEmpty(), locked, pull) {
                        graph.recorder.cancel()
                        locked = false
                    }
                } else {
                    Row(Modifier.padding(5.dp), verticalAlignment = Alignment.Bottom) {
                        IconButton(R.drawable.ph_plus, stringResource(R.string.attach), tint = palette.soft, size = 48.dp, onClick = onAttach)
                        Box(Modifier.weight(1f).heightIn(min = 48.dp).padding(vertical = 13.dp), contentAlignment = Alignment.CenterStart) {
                            val hint = stringResource(R.string.write_message)
                            if (draft.text.text.isEmpty()) Text(hint, style = Type.body, color = palette.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            BasicTextField(
                                draft.text, { draft.text = it },
                                Modifier.fillMaxWidth().focusRequester(draft.focus).semantics { contentDescription = hint },
                                textStyle = Type.body.copy(color = palette.ink), cursorBrush = SolidColor(light.deep), maxLines = 6,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            )
                        }
                        AnimatedVisibility(draft.text.text.isEmpty() && draft.files.isEmpty(), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                            IconButton(R.drawable.ph_camera, stringResource(R.string.camera), tint = palette.soft, size = 48.dp, onClick = onCamera)
                        }
                    }
                }
            }
        }
        val ready = draft.text.text.isNotBlank() || draft.files.isNotEmpty()
        SendButton(
            ready = ready || locked,
            editing = draft.editing != null,
            onPull = { pull = it },
            onLock = { locked = true },
            onSend = {
                if (locked) {
                    locked = false
                    onFinish(graph, onVoice)
                } else {
                    onSend()
                }
            },
            onVoice = onVoice,
        )
    }
}

/** Finishes the recording even if the screen goes away in the meantime. */
private fun onFinish(graph: Graph, onVoice: (FileRef) -> Unit) {
    graph.scope.launch(Dispatchers.Main.immediate) { graph.recorder.finish()?.let(onVoice) }
}

/** Sends, or records while it is held. Pulling to the side throws the recording away, pulling up keeps it running. */
@Composable
private fun SendButton(
    ready: Boolean,
    editing: Boolean,
    onPull: (Float) -> Unit,
    onLock: () -> Unit,
    onSend: () -> Unit,
    onVoice: (FileRef) -> Unit,
) {
    val graph = LocalGraph.current
    val context = LocalContext.current
    val overlays = LocalOverlays.current
    val haptics = LocalHapticFeedback.current
    val light = Yakyn.light
    val hint = stringResource(R.string.hold_to_record)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) overlays.tell(hint, R.drawable.ph_microphone)
    }
    var held by remember { mutableStateOf(false) }
    val size by animateFloatAsState(if (held) 1.42f else 1f, Motion.lively(), label = "held")
    val isReady by rememberUpdatedState(ready)
    val send by rememberUpdatedState(onSend)
    val voice by rememberUpdatedState(onVoice)
    val description = stringResource(if (ready) R.string.send else R.string.record_voice)
    Box(
        Modifier.size(58.dp).graphicsLayer {
            scaleX = size
            scaleY = size
        }.glowing(Shapes.person, light, 18.dp, 0.5f).clip(Shapes.person).background(light.brush)
            .semantics {
                contentDescription = description
                role = Role.Button
                onClick {
                    if (isReady) send() else overlays.tell(hint, R.drawable.ph_microphone)
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    if (isReady) {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (change.changedToUp()) {
                                val inside = change.position.x in 0f..this.size.width.toFloat() && change.position.y in 0f..this.size.height.toFloat()
                                if (inside) send()
                                break
                            }
                        }
                        return@awaitEachGesture
                    }
                    if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                        ask.launch(Manifest.permission.RECORD_AUDIO)
                        return@awaitEachGesture
                    }
                    graph.player.pause()
                    if (!graph.recorder.start()) return@awaitEachGesture
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    held = true
                    var side = 0f
                    var up = 0f
                    var decided = false
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            side += change.positionChange().x
                            up += change.positionChange().y
                            change.consume()
                            onPull(side.coerceAtMost(0f))
                            if (side < -120.dp.toPx()) {
                                decided = true
                                graph.recorder.cancel()
                                haptics.performHapticFeedback(HapticFeedbackType.Reject)
                                break
                            }
                            if (up < -84.dp.toPx() && side > -50.dp.toPx()) {
                                decided = true
                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                onLock()
                                break
                            }
                            if (change.changedToUp()) {
                                decided = true
                                if (graph.recorder.elapsed < 700) {
                                    graph.recorder.cancel()
                                    overlays.tell(hint, R.drawable.ph_microphone)
                                } else {
                                    onFinish(graph, voice)
                                }
                                break
                            }
                        }
                    } finally {
                        if (!decided) graph.recorder.cancel()
                        held = false
                        onPull(0f)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            if (editing) 2 else if (ready) 1 else 0,
            transitionSpec = { (scaleIn(Motion.lively(), 0.4f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.4f) + fadeOut()) },
            label = "icon",
        ) { icon ->
            Glyph(listOf(R.drawable.ph_microphone_fill, R.drawable.ph_paper_plane_tilt_fill, R.drawable.ph_check)[icon], light.on, size = 25.dp)
        }
    }
}

@Composable
private fun RecordingBar(levels: List<Float>, locked: Boolean, pull: Float, onCancel: () -> Unit) {
    val graph = LocalGraph.current
    val palette = Yakyn.palette
    var elapsed by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            elapsed = graph.recorder.elapsed
            delay(100)
        }
    }
    val pulse by rememberInfiniteTransition(label = "rec").animateFloat(1f, 0.25f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse")
    Row(
        Modifier.fillMaxWidth().height(58.dp).padding(start = if (locked) 5.dp else 20.dp, end = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (locked) {
            IconButton(R.drawable.ph_trash, stringResource(R.string.discard), tint = palette.danger, size = 48.dp, onClick = onCancel)
        } else {
            Box(Modifier.size(11.dp).graphicsLayer { alpha = pulse }.background(palette.danger, Shapes.person))
        }
        Text(duration(elapsed), style = Type.name)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            val recent = levels.takeLast(34)
            Wave(List(34 - recent.size) { 0f } + recent, 1f, Yakyn.light.text(), Modifier.fillMaxWidth().height(26.dp).graphicsLayer { alpha = if (locked) 1f else (1f + pull / 260f).coerceIn(0.15f, 1f) })
        }
        if (!locked) {
            Row(Modifier.offset { IntOffset((pull * 0.45f).toInt(), 0) }, verticalAlignment = Alignment.CenterVertically) {
                Glyph(R.drawable.ph_caret_left, palette.faint, size = 15.dp)
                Text(stringResource(R.string.slide_to_cancel), style = Type.tiny, color = palette.soft)
            }
        }
    }
}

/** Pictures and files that go out with the next message. */
@Composable
private fun PendingFiles(draft: Draft) {
    val context = LocalContext.current
    LazyRow(contentPadding = PaddingValues(start = 11.dp, end = 11.dp, top = 11.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(draft.files, key = { it.toString() }) { uri ->
            val picture = remember(uri) { context.contentResolver.getType(uri).orEmpty().let { it.startsWith("image/") || uri.path.orEmpty().endsWith(".jpg") } }
            Box(Modifier.animateItem().size(76.dp).clip(RoundedCornerShape(18.dp)).background(Yakyn.palette.well)) {
                if (picture) {
                    AsyncImage(uri, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    val video = remember(uri) { context.contentResolver.getType(uri).orEmpty().startsWith("video/") }
                    Glyph(if (video) R.drawable.ph_film_strip else R.drawable.ph_file, Yakyn.palette.soft, Modifier.align(Alignment.Center), size = 30.dp)
                }
                Box(
                    Modifier.align(Alignment.TopEnd).padding(4.dp).size(24.dp).clip(Shapes.capsule).background(Color(0x99081420))
                        .clickable { draft.files -= uri },
                    contentAlignment = Alignment.Center,
                ) { Glyph(R.drawable.ph_x, Color.White, size = 13.dp, description = stringResource(R.string.remove)) }
            }
        }
    }
}
