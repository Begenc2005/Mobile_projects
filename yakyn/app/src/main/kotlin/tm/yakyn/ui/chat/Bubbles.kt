package tm.yakyn.ui.chat

import android.util.Base64
import android.util.Patterns
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.BreakIterator
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import tm.yakyn.LocalGraph
import tm.yakyn.R
import tm.yakyn.chat.Messenger
import tm.yakyn.chat.VoiceRecorder
import tm.yakyn.core.MessageKind
import tm.yakyn.data.CallResult
import tm.yakyn.data.Message
import tm.yakyn.data.Reaction
import tm.yakyn.ui.clock
import tm.yakyn.ui.describe
import tm.yakyn.ui.describeCall
import tm.yakyn.ui.duration
import tm.yakyn.ui.home.Ticks
import tm.yakyn.ui.home.callIcon
import tm.yakyn.ui.parts.Glyph
import tm.yakyn.ui.parts.Picture
import tm.yakyn.ui.parts.pictureGlass
import tm.yakyn.ui.parts.rememberBlob
import tm.yakyn.ui.size
import tm.yakyn.ui.theme.Light
import tm.yakyn.ui.theme.Motion
import tm.yakyn.ui.theme.Shapes
import tm.yakyn.ui.theme.Type
import tm.yakyn.ui.theme.Yakyn
import tm.yakyn.ui.theme.lifted

/** What a bubble needs to know about the person who wrote something. */
class Author(val name: String, val accent: Int)

/** What can be done with a message. */
class BubbleActions(
    val hold: (Message, Rect) -> Unit = { _, _ -> },
    val reply: (Message) -> Unit = {},
    val open: (Message) -> Unit = {},
    val jump: (String) -> Unit = {},
    val callBack: (Message) -> Unit = {},
    val react: (Message, String?) -> Unit = { _, _ -> },
)

private val big = 21.dp
private val small = 7.dp

/** Bubbles of one person in a row melt together on their side. */
private fun shape(mine: Boolean, first: Boolean, last: Boolean): RoundedCornerShape = if (mine) {
    RoundedCornerShape(big, if (first) big else small, if (last) small else small, big)
} else {
    RoundedCornerShape(if (first) big else small, big, big, small)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Bubble(
    message: Message,
    author: Author?,
    replyAuthor: String?,
    reactions: List<Reaction>,
    first: Boolean,
    last: Boolean,
    actions: BubbleActions,
    modifier: Modifier = Modifier,
    /** Held bubbles are drawn a second time in the menu, without any gestures. */
    still: Boolean = false,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val mine = message.mine
    val pull = remember { Animatable(0f) }
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val hold = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        place[0]?.takeIf { it.isAttached }?.let { actions.hold(message, it.boundsInRoot()) }
        Unit
    }
    val gestures = if (still || message.kind == MessageKind.Call) {
        Modifier
    } else {
        Modifier.draggable(
            rememberDraggableState { by ->
                val before = pull.value
                // It gets harder the further one pulls.
                val next = (before + by * (1f - before / 260f)).coerceIn(0f, 190f)
                if (before < REPLY_AT && next >= REPLY_AT) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                scope.launch { pull.snapTo(next) }
            },
            Orientation.Horizontal,
            onDragStopped = {
                if (pull.value >= REPLY_AT) actions.reply(message)
                scope.launch { pull.animateTo(0f, Motion.lively()) }
            },
        )
    }
    Box(modifier.fillMaxWidth().then(gestures)) {
        if (!still) {
            Box(
                Modifier.align(Alignment.CenterStart).padding(start = 10.dp).graphicsLayer {
                    val shown = (pull.value / REPLY_AT).coerceIn(0f, 1f)
                    alpha = shown
                    scaleX = 0.5f + 0.5f * shown
                    scaleY = scaleX
                }.size(34.dp).background(Yakyn.palette.well, Shapes.person),
                contentAlignment = Alignment.Center,
            ) { Glyph(R.drawable.ph_arrow_bend_up_left, Yakyn.light.text(), size = 18.dp) }
        }
        Column(
            Modifier.align(if (mine) Alignment.CenterEnd else Alignment.CenterStart).offset { IntOffset(pull.value.roundToInt(), 0) }
                .widthIn(max = 312.dp),
            horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
        ) {
            val emoji = message.kind == MessageKind.Text && !message.deleted && message.replyId == null && isJumbo(message.text)
            val press = if (still) Modifier else Modifier.combinedClickable(
                remember { MutableInteractionSource() }, indication = null, onLongClick = hold, onClick = { actions.open(message) },
            )
            Box(Modifier.onGloballyPositioned { place[0] = it }.then(press)) {
                if (emoji) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(message.text, style = Type.hero.copy(fontSize = 46.sp, lineHeight = 54.sp))
                        Meta(message, Yakyn.palette.faint, Yakyn.light.text(), Modifier.background(Yakyn.palette.well, Shapes.capsule).padding(horizontal = 8.dp, vertical = 2.dp))
                    }
                } else {
                    BubbleBody(message, author.takeIf { first && !mine }, replyAuthor, shape(mine, first, last), actions, still, hold)
                }
            }
            if (reactions.isNotEmpty()) Reactions(message, reactions, actions)
        }
    }
}

private const val REPLY_AT = 130f

@Composable
private fun BubbleBody(
    message: Message, author: Author?, replyAuthor: String?, shape: RoundedCornerShape, actions: BubbleActions, still: Boolean, hold: () -> Unit,
) {
    val palette = Yakyn.palette
    val light = Yakyn.light
    val mine = message.mine
    val ink = if (mine) light.on else palette.ink
    val faint = if (mine) light.on.copy(alpha = 0.62f) else palette.faint
    val seen = if (mine) light.on else light.text()
    val media = !message.deleted && (message.kind == MessageKind.Image || message.kind == MessageKind.Video)
    val body = Modifier.bubble(shape, mine)
    Column(if (media) body.width(mediaWidth(message)) else body.width(IntrinsicSize.Max)) {
        if (author != null) {
            Text(author.name, Modifier.padding(start = 13.dp, end = 13.dp, top = 8.dp), style = Type.label, color = Light.of(author.accent).text(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (message.forwarded && !message.deleted) {
            Row(Modifier.padding(start = 13.dp, end = 13.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(R.drawable.ph_arrow_bend_up_right, faint, size = 14.dp)
                Text(stringResource(R.string.forwarded), style = Type.tiny, color = faint)
            }
        }
        if (message.replyId != null && !message.deleted) {
            Quote(replyAuthor.orEmpty(), message.replyKind ?: MessageKind.Text, message.replyPreview.orEmpty(), ink, Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 6.dp).clip(RoundedCornerShape(15.dp)).clickable(enabled = !still) { actions.jump(message.replyId) })
        }
        when {
            message.deleted -> WithMeta(message, faint, seen, Modifier.padding(horizontal = 13.dp, vertical = 8.dp)) { layout ->
                Text(stringResource(R.string.message_deleted), style = Type.body.copy(fontStyle = FontStyle.Italic), color = faint, onTextLayout = layout)
            }
            media -> MediaBody(message, actions, still, hold)
            message.kind == MessageKind.Voice -> VoiceBody(message, ink, faint, seen)
            message.kind == MessageKind.File -> FileBody(message, ink, faint, seen)
            message.kind == MessageKind.Call -> CallBody(message, ink, faint, actions, still)
            else -> WithMeta(message, faint, seen, Modifier.padding(horizontal = 13.dp, vertical = 8.dp)) { layout ->
                Text(linked(message.text, ink), style = Type.body, color = ink, onTextLayout = layout)
            }
        }
    }
}

/**
 * Own bubbles are windows onto one light that fills the whole screen from top to bottom, so their
 * colour changes while they scroll. The others are plain glass.
 */
@Composable
private fun Modifier.bubble(shape: Shape, mine: Boolean): Modifier {
    val palette = Yakyn.palette
    if (!mine) {
        return lifted(shape, 3.dp, 0.42f).clip(shape).background(if (palette.dark) Color(0xFF1B384E) else Color.White)
    }
    val light = Yakyn.light
    val screen = LocalWindowInfo.current.containerSize.height.toFloat()
    var top by remember { mutableFloatStateOf(0f) }
    return onGloballyPositioned { top = it.positionInRoot().y }
        .lifted(shape, 3.dp, 0.42f)
        .drawBehind {
            val brush = Brush.verticalGradient(listOf(light.core, light.deep), startY = -top, endY = screen - top)
            drawOutline(shape.createOutline(size, layoutDirection, this), brush)
        }
        .clip(shape)
}

@Composable
private fun Meta(message: Message, color: Color, seen: Color, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (message.editedAt > 0 && !message.deleted) Text(stringResource(R.string.edited), style = Type.tiny, color = color)
        Text(context.clock(message.at), style = Type.tiny, color = color)
        if (message.mine && !message.deleted && message.kind != MessageKind.Call) Ticks(message, color, seen)
    }
}

/** Puts the time into the last line of the text if there is room, below it otherwise. */
@Composable
private fun WithMeta(
    message: Message, color: Color, seen: Color, modifier: Modifier = Modifier, content: @Composable ((TextLayoutResult) -> Unit) -> Unit,
) {
    val lines = remember { arrayOfNulls<TextLayoutResult>(1) }
    Layout(
        content = {
            Box { content { lines[0] = it } }
            Meta(message, color, seen)
        },
        modifier = modifier,
    ) { (text, meta), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val words = text.measure(loose)
        val time = meta.measure(loose)
        val gap = 10.dp.roundToPx()
        val result = lines[0]
        val end = if (result == null) words.width else result.getLineRight(result.lineCount - 1).roundToInt()
        val beside = end + gap + time.width
        val fits = beside <= constraints.maxWidth
        val width = maxOf(words.width, if (fits) beside else time.width, constraints.minWidth)
        val height = if (fits) words.height + 2.dp.roundToPx() else words.height + time.height
        layout(width, height) {
            words.place(0, 0)
            time.place(width - time.width, height - time.height)
        }
    }
}

@Composable
fun Quote(author: String, kind: MessageKind, preview: String, ink: Color, modifier: Modifier = Modifier) = Row(
    modifier.background(ink.copy(alpha = 0.09f)).height(IntrinsicSize.Min),
) {
    Box(Modifier.width(3.5.dp).fillMaxHeight().background(ink.copy(alpha = 0.55f)))
    Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
        val context = LocalContext.current
        Text(author, style = Type.label, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(preview.ifEmpty { context.describe(kind) }, style = Type.small, color = ink.copy(alpha = 0.72f), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Reactions(message: Message, reactions: List<Reaction>, actions: BubbleActions) {
    val me = LocalGraph.current.messenger.me
    val palette = Yakyn.palette
    Row(Modifier.offset(y = (-7).dp).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((emoji, some) in reactions.groupBy { it.emoji }.entries.sortedByDescending { it.value.size }.take(5)) {
            val own = some.any { it.peer == me }
            Row(
                Modifier.lifted(Shapes.capsule, 3.dp, 0.6f).clip(Shapes.capsule)
                    .background(if (own) Yakyn.light.core else palette.surface)
                    .clickable { actions.react(message, if (own) null else emoji) }.padding(horizontal = 8.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(emoji, style = Type.small)
                if (some.size > 1) Text("${some.size}", style = Type.tiny, color = if (own) Yakyn.light.on else palette.soft)
            }
        }
    }
}

// ---- Pictures and videos ----

private fun ratio(message: Message) =
    if (message.width > 0 && message.height > 0) (message.width / message.height.toFloat()).coerceIn(0.62f, 1.9f) else 1.2f

private fun mediaWidth(message: Message) = (if (ratio(message) < 0.85f) 226 else 286).dp

@Composable
fun rememberThumb(message: Message) = remember(message.thumb) {
    message.thumb?.let {
        runCatching {
            val bytes = Base64.decode(it, Base64.DEFAULT)
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
}

@Composable
private fun MediaBody(message: Message, actions: BubbleActions, still: Boolean, hold: () -> Unit) {
    val file = rememberBlob(message.fileHash)
    val thumb = rememberThumb(message)
    val video = message.kind == MessageKind.Video
    val arrived by animateFloatAsState(if (file != null) 1f else 0f, label = "arrived")
    val ink = if (message.mine) Yakyn.light.on else Yakyn.palette.ink
    Box(Modifier.padding(3.5.dp).fillMaxWidth().aspectRatio(ratio(message)).clip(RoundedCornerShape(18.dp))) {
        if (thumb != null) {
            Image(thumb, null, Modifier.fillMaxSize().then(if (video) Modifier else Modifier.blur(12.dp)), contentScale = ContentScale.Crop)
        } else {
            Box(Modifier.fillMaxSize().background(ink.copy(alpha = 0.1f)))
        }
        if (!video) Picture(file, Modifier.fillMaxSize().graphicsLayer { alpha = arrived }, description = stringResource(R.string.photo))
        if (video && file != null) {
            Box(Modifier.align(Alignment.Center).size(56.dp).background(pictureGlass, Shapes.person), contentAlignment = Alignment.Center) {
                Glyph(R.drawable.ph_play_fill, Color.White, size = 24.dp, description = stringResource(R.string.play))
            }
        }
        if (file == null) Progress(message, Modifier.align(Alignment.Center), Color.White, pictureGlass)
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            if (video && message.durationMs > 0) {
                Text(duration(message.durationMs), Modifier.background(pictureGlass, Shapes.capsule).padding(horizontal = 9.dp, vertical = 3.dp), style = Type.tiny, color = Color.White)
            } else {
                Box(Modifier)
            }
            if (message.text.isEmpty()) {
                Meta(message, Color.White, Light.of(0).core, Modifier.background(pictureGlass, Shapes.capsule).padding(horizontal = 9.dp, vertical = 3.dp))
            }
        }
    }
    if (message.text.isNotEmpty()) {
        val faint = if (message.mine) Yakyn.light.on.copy(alpha = 0.62f) else Yakyn.palette.faint
        WithMeta(message, faint, if (message.mine) Yakyn.light.on else Yakyn.light.text(), Modifier.fillMaxWidth().padding(start = 13.dp, end = 13.dp, top = 4.dp, bottom = 8.dp)) { layout ->
            Text(linked(message.text, ink), style = Type.body, color = ink, onTextLayout = layout)
        }
    }
}

/** How far a file is, or the button to fetch a big one. */
@Composable
private fun Progress(message: Message, modifier: Modifier, color: Color, background: Color, size: androidx.compose.ui.unit.Dp = 54.dp) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val all by graph.messenger.transfers.progress.collectAsState()
    val progress = all[message.fileHash]
    val shown by animateFloatAsState(progress ?: 0f, label = "progress")
    Box(
        modifier.size(size).background(background, Shapes.person).clip(Shapes.person)
            .clickable(enabled = progress == null && !message.mine) { scope.launch { graph.messenger.download(message) } }
            .drawBehind {
                if (progress != null) {
                    val stroke = 3.dp.toPx()
                    val inset = stroke * 2
                    drawArc(color, -90f, 360f * shown.coerceAtLeast(0.03f), false, Offset(inset, inset), Size(this.size.width - 2 * inset, this.size.height - 2 * inset), style = Stroke(stroke, cap = StrokeCap.Round))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val waiting = message.size <= Messenger.AUTOMATIC_SIZE && progress == null
        Glyph(if (waiting) R.drawable.ph_clock else R.drawable.ph_download_simple, color, size = size * 0.42f, description = stringResource(R.string.download))
    }
}

// ---- Voice, files, calls ----

@Composable
private fun VoiceBody(message: Message, ink: Color, faint: Color, seen: Color) {
    val graph = LocalGraph.current
    val file = rememberBlob(message.fileHash)
    val playing by graph.player.state.collectAsState()
    val current = playing?.takeIf { it.message == message.id }
    val wave = remember(message.wave) { VoiceRecorder.decodeWave(message.wave) }
    val done = current?.let { if (it.duration > 0) it.position / it.duration.toFloat() else 0f } ?: 0f
    Row(
        Modifier.width(264.dp).padding(start = 9.dp, end = 13.dp, top = 9.dp, bottom = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (file == null) {
            Progress(message, Modifier, ink, ink.copy(alpha = 0.12f), 46.dp)
        } else {
            Box(
                Modifier.size(46.dp).clip(Shapes.person).background(ink.copy(alpha = 0.12f)).clickable { graph.player.toggle(message.id, file) },
                contentAlignment = Alignment.Center,
            ) {
                val running = current?.running == true
                Glyph(if (running) R.drawable.ph_pause_fill else R.drawable.ph_play_fill, ink, size = 21.dp, description = stringResource(if (running) R.string.pause else R.string.play))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Wave(wave, done, ink, Modifier.fillMaxWidth().height(28.dp).pointerInput(file) {
                detectTapGestures { at -> file?.let { graph.player.seek(message.id, it, at.x / size.width) } }
            })
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(duration(if (current != null) current.position else message.durationMs), style = Type.tiny, color = faint)
                if (current != null) {
                    Text(
                        "${if (current.speed % 1f == 0f) current.speed.toInt().toString() else current.speed.toString()}×",
                        Modifier.clip(Shapes.capsule).background(ink.copy(alpha = 0.12f)).clickable { graph.player.nextSpeed() }.padding(horizontal = 8.dp, vertical = 1.dp),
                        style = Type.tiny, color = ink,
                    )
                }
                Box(Modifier.weight(1f))
                Meta(message, faint, seen)
            }
        }
    }
}

@Composable
fun Wave(levels: List<Float>, done: Float, color: Color, modifier: Modifier = Modifier) = Box(
    modifier.drawBehind {
        if (levels.isEmpty()) return@drawBehind
        val step = size.width / levels.size
        val bar = (step * 0.58f).coerceAtMost(4.dp.toPx())
        levels.forEachIndexed { index, level ->
            val height = (0.1f + 0.9f * level) * size.height
            val x = index * step + (step - bar) / 2
            // The bar being played fills up instead of jumping.
            val filled = ((done * levels.size) - index).coerceIn(0f, 1f)
            drawRoundRect(color.copy(alpha = color.alpha * (0.3f + 0.7f * filled)), Offset(x, (size.height - height) / 2), Size(bar, height), CornerRadius(bar / 2))
        }
    },
)

private fun fileIcon(name: String, mime: String): Int = when {
    mime.contains("pdf") -> R.drawable.ph_file_pdf
    mime.startsWith("audio/") -> R.drawable.ph_music_notes
    mime.contains("zip") || mime.contains("compressed") || name.endsWith(".rar") || name.endsWith(".7z") -> R.drawable.ph_file_zip
    mime.startsWith("text/") || mime.contains("document") || mime.contains("msword") -> R.drawable.ph_file_text
    else -> R.drawable.ph_file
}

@Composable
private fun FileBody(message: Message, ink: Color, faint: Color, seen: Color) {
    val context = LocalContext.current
    val file = rememberBlob(message.fileHash)
    Column(Modifier.widthIn(min = 210.dp, max = 290.dp).padding(start = 9.dp, end = 13.dp, top = 9.dp, bottom = 7.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
            if (file == null) {
                Progress(message, Modifier, ink, ink.copy(alpha = 0.12f), 46.dp)
            } else {
                Box(Modifier.size(46.dp).background(ink.copy(alpha = 0.12f), Shapes.person), contentAlignment = Alignment.Center) {
                    Glyph(fileIcon(message.fileName.orEmpty(), message.mime.orEmpty()), ink, size = 23.dp)
                }
            }
            Column(Modifier.weight(1f, fill = false)) {
                Text(message.fileName.orEmpty(), style = Type.name, color = ink, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                Text(context.size(message.size), style = Type.tiny, color = faint)
            }
        }
        if (message.text.isNotEmpty()) Text(linked(message.text, ink), Modifier.padding(start = 4.dp, top = 8.dp), style = Type.body, color = ink)
        Meta(message, faint, seen, Modifier.align(Alignment.End).padding(top = 2.dp))
    }
}

@Composable
private fun CallBody(message: Message, ink: Color, faint: Color, actions: BubbleActions, still: Boolean) {
    val context = LocalContext.current
    val missed = message.callResult == CallResult.Missed
    Row(
        Modifier.clickable(enabled = !still) { actions.callBack(message) }.padding(start = 9.dp, end = 15.dp, top = 9.dp, bottom = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).background(ink.copy(alpha = 0.12f), Shapes.person), contentAlignment = Alignment.Center) {
            Glyph(callIcon(message), if (missed) Yakyn.palette.danger else ink, size = 22.dp)
        }
        Column {
            Text(context.describeCall(message), style = Type.name, color = ink)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(context.clock(message.at), style = Type.tiny, color = faint)
                if (message.durationMs > 0) Text(duration(message.durationMs), style = Type.tiny, color = faint)
            }
        }
    }
}

// ---- Text ----

@Composable
fun linked(text: String, color: Color): AnnotatedString = remember(text, color) {
    if ('.' !in text && '@' !in text) return@remember AnnotatedString(text)
    val finds = (Patterns.WEB_URL.toRegex().findAll(text) + Patterns.EMAIL_ADDRESS.toRegex().findAll(text))
        .sortedWith(compareBy({ it.range.first }, { -it.range.last })).toList()
    buildAnnotatedString {
        var at = 0
        for (find in finds) {
            if (find.range.first < at) continue
            append(text, at, find.range.first)
            val address = when {
                Patterns.EMAIL_ADDRESS.matcher(find.value).matches() -> "mailto:${find.value}"
                find.value.contains("://") -> find.value
                else -> "http://${find.value}"
            }
            withLink(LinkAnnotation.Url(address, TextLinkStyles(SpanStyle(color = color, textDecoration = TextDecoration.Underline)))) { append(find.value) }
            at = find.range.last + 1
        }
        append(text, at, text.length)
    }
}

/** One to three emoji and nothing else. */
fun isJumbo(text: String): Boolean {
    if (text.isBlank() || text.length > 42) return false
    val breaks = BreakIterator.getCharacterInstance().apply { setText(text) }
    var count = 0
    var start = breaks.first()
    var end = breaks.next()
    while (end != BreakIterator.DONE) {
        val code = text.codePointAt(start)
        val emoji = code in 0x1F000..0x1FAFF || code in 0x2600..0x27BF || code in 0x2B00..0x2BFF || code == 0x200D || code == 0xFE0F
        if (!emoji) return false
        if (code != 0x200D && code != 0xFE0F) count++
        start = end
        end = breaks.next()
    }
    return count in 1..3
}

/** A line in the middle of the chat, about the chat. */
@Composable
fun NoticeLine(text: String, modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 5.dp), contentAlignment = Alignment.Center) {
    Text(text, Modifier.background(Yakyn.palette.well, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 5.dp), style = Type.tiny, color = Yakyn.palette.soft, textAlign = TextAlign.Center)
}
