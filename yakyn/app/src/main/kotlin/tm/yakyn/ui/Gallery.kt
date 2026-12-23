package tm.yakyn.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tm.yakyn.LocalGraph
import tm.yakyn.R
import tm.yakyn.core.MessageKind
import tm.yakyn.data.Message
import tm.yakyn.service.Share
import tm.yakyn.ui.chat.Wave
import tm.yakyn.ui.parts.Glyph
import tm.yakyn.ui.parts.IconButton
import tm.yakyn.ui.parts.LocalOverlays
import tm.yakyn.ui.parts.Picture
import tm.yakyn.ui.parts.pictureGlass
import tm.yakyn.ui.parts.rememberBlob
import tm.yakyn.ui.theme.Motion
import tm.yakyn.ui.theme.Shapes
import tm.yakyn.ui.theme.Type

/** All pictures and videos of a chat, one at a time. Pulling down puts them away. */
@Composable
fun GalleryScreen(chat: String, message: String, go: Go) {
    val graph = LocalGraph.current
    val context = LocalContext.current
    val overlays = LocalOverlays.current
    val scope = rememberCoroutineScope()
    val media by remember(chat) { graph.database.messages().watchGallery(chat) }.collectAsState(null)
    val shown = media?.reversed() ?: return Box(Modifier.fillMaxSize().background(Color.Black))
    if (shown.isEmpty()) return LaunchedEffect(Unit) { go.back() }
    val pager = rememberPagerState(shown.indexOfFirst { it.id == message }.coerceAtLeast(0)) { shown.size }
    val pull = remember { Animatable(0f) }
    var bars by remember { mutableStateOf(true) }
    val saved = stringResource(R.string.saved_to_gallery)
    val failed = stringResource(R.string.cannot_save)
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = (1f - abs(pull.value) / 1_400f).coerceIn(0f, 1f))).pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragEnd = { if (abs(pull.value) > 260f) go.back() else scope.launch { pull.animateTo(0f, Motion.settle()) } },
                onDragCancel = { scope.launch { pull.animateTo(0f, Motion.settle()) } },
            ) { _, by -> scope.launch { pull.snapTo(pull.value + by) } }
        },
    ) {
        HorizontalPager(
            pager,
            Modifier.fillMaxSize().graphicsLayer {
                translationY = pull.value
                val scale = 1f - abs(pull.value) / 4_200f
                scaleX = scale
                scaleY = scale
            },
            key = { shown[it].id }, beyondViewportPageCount = 1, pageSpacing = 16.dp,
        ) { page ->
            val item = shown[page]
            if (item.kind == MessageKind.Video) {
                VideoPage(item, active = pager.settledPage == page, bars) { bars = !bars }
            } else {
                Zoomable(onTap = { bars = !bars }) { Picture(rememberBlob(item.fileHash), Modifier.fillMaxSize(), ContentScale.Fit) }
            }
        }
        val current = shown.getOrNull(pager.currentPage) ?: return@Box
        AnimatedVisibility(bars && pull.value == 0f, Modifier.fillMaxSize(), enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize()) {
                Row(Modifier.statusBarsPadding().padding(10.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(R.drawable.ph_caret_left, stringResource(R.string.back), tint = Color.White, background = pictureGlass, size = 48.dp, onClick = go::back)
                    val author by remember(current.author) { graph.database.peers().watch(current.author) }.collectAsState(null)
                    Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        Text(if (current.mine) stringResource(R.string.you) else author?.name.orEmpty(), style = Type.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${context.dayName(current.at)}, ${context.clock(current.at)}", style = Type.tiny, color = Color.White.copy(alpha = 0.75f))
                    }
                    IconButton(R.drawable.ph_download_simple, stringResource(R.string.save), tint = Color.White, background = pictureGlass, size = 48.dp) {
                        scope.launch {
                            val done = runCatching { context.saveToGallery(graph.blobs.file(current.fileHash!!), current) }.isSuccess
                            overlays.tell(if (done) saved else failed, if (done) R.drawable.ph_check else R.drawable.ph_warning_circle)
                        }
                    }
                    IconButton(R.drawable.ph_share_network, stringResource(R.string.share), tint = Color.White, background = pictureGlass, size = 48.dp) {
                        Share.send(context, graph.blobs, current)
                    }
                }
                if (current.text.isNotEmpty() && current.kind == MessageKind.Image) {
                    Text(
                        current.text, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(20.dp).background(pictureGlass, RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
                        style = Type.body, color = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun Zoomable(onTap: () -> Unit, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val zoom = remember { Animatable(1f) }
    val shift = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                fun inside(offset: Offset, scale: Float): Offset {
                    val x = size.width * (scale - 1) / 2
                    val y = size.height * (scale - 1) / 2
                    return Offset(offset.x.coerceIn(-x, x), offset.y.coerceIn(-y, y))
                }
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        // One finger on an unzoomed picture belongs to the pager.
                        if (fingers > 1 || zoom.value > 1.01f) {
                            val by = event.calculateZoom()
                            val pan = event.calculatePan()
                            val center = event.calculateCentroid(useCurrent = false).let { if (it == Offset.Unspecified) Offset.Zero else it - Offset(size.width / 2f, size.height / 2f) }
                            val scale = (zoom.value * by).coerceIn(1f, 6f)
                            val real = scale / zoom.value
                            scope.launch {
                                zoom.snapTo(scale)
                                shift.snapTo(inside((shift.value - center) * real + center + pan, scale))
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { at ->
                        val big = zoom.value > 1.2f
                        scope.launch { zoom.animateTo(if (big) 1f else 2.6f, Motion.settle()) }
                        scope.launch { shift.animateTo(if (big) Offset.Zero else (Offset(size.width / 2f, size.height / 2f) - at) * 1.6f, Motion.settle()) }
                    },
                )
            }
            .graphicsLayer {
                scaleX = zoom.value
                scaleY = zoom.value
                translationX = shift.value.x
                translationY = shift.value.y
            },
    ) { content() }
}

@Composable
private fun VideoPage(message: Message, active: Boolean, controls: Boolean, onTap: () -> Unit) {
    val file = rememberBlob(message.fileHash) ?: return
    val player = remember(file) { VideoPlayer(file) }
    var progress by remember { mutableFloatStateOf(0f) }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(active) { if (active) player.play() else player.pause() }
    LaunchedEffect(player.running) {
        while (player.running) {
            progress = player.progress()
            delay(50)
        }
    }
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onTap() } }, contentAlignment = Alignment.Center) {
        val ratio = if (message.width > 0 && message.height > 0) message.width / message.height.toFloat() else 16 / 9f
        AndroidView({ context -> TextureView(context).apply { surfaceTextureListener = player } }, Modifier.aspectRatio(ratio, matchHeightConstraintsFirst = ratio < 0.6f))
        AnimatedVisibility(controls || !player.running, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.size(72.dp).background(pictureGlass, Shapes.person).pointerInput(Unit) { detectTapGestures { player.toggle() } }, contentAlignment = Alignment.Center) {
                Glyph(if (player.running) R.drawable.ph_pause_fill else R.drawable.ph_play_fill, Color.White, size = 31.dp, description = stringResource(if (player.running) R.string.pause else R.string.play))
            }
        }
        if (controls) {
            Row(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(20.dp).fillMaxWidth().background(pictureGlass, Shapes.capsule).padding(horizontal = 18.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(duration((progress * message.durationMs).toLong()), style = Type.tiny, color = Color.White)
                Wave(
                    List(60) { 0.25f }, progress, Color.White,
                    Modifier.weight(1f).height(26.dp).pointerInput(player) { detectTapGestures { at -> player.seek(at.x / size.width); progress = at.x / size.width } },
                )
                Text(duration(message.durationMs), style = Type.tiny, color = Color.White)
            }
        }
    }
}

private class VideoPlayer(file: File) : TextureView.SurfaceTextureListener {
    private val player = MediaPlayer()
    private var ready = false
    private var wanted = false
    private var surface: Surface? = null
    var running by mutableStateOf(false)
        private set

    init {
        player.setOnPreparedListener {
            ready = true
            if (wanted) play()
        }
        player.setOnCompletionListener {
            running = false
            wanted = false
        }
        runCatching {
            player.setDataSource(file.path)
            player.prepareAsync()
        }
    }

    fun play() {
        wanted = true
        if (!ready) return
        player.start()
        running = true
    }

    fun pause() {
        wanted = false
        if (ready && player.isPlaying) player.pause()
        running = false
    }

    fun toggle() = if (running) pause() else play()

    fun progress(): Float = if (ready && player.duration > 0) player.currentPosition / player.duration.toFloat() else 0f

    fun seek(to: Float) {
        if (ready) player.seekTo((player.duration * to.coerceIn(0f, 1f)).toInt())
    }

    fun release() {
        ready = false
        player.release()
        surface?.release()
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        surface = Surface(texture).also { runCatching { player.setSurface(it) } }
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        runCatching { player.setSurface(null) }
        return true
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
}

private suspend fun Context.saveToGallery(file: File, message: Message) = withContext(Dispatchers.IO) {
    val video = message.kind == MessageKind.Video
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, message.fileName?.ifEmpty { null } ?: "yakyn-${message.id}")
        put(MediaStore.MediaColumns.MIME_TYPE, message.mime)
        if (Build.VERSION.SDK_INT >= 29) {
            put(MediaStore.MediaColumns.RELATIVE_PATH, (if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/Yakyn")
        }
    }
    val target = contentResolver.insert(if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
    checkNotNull(target)
    contentResolver.openOutputStream(target)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
}
