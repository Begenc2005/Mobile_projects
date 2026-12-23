package tm.yakyn.ui.chat

import android.Manifest
import android.content.ClipData
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import tm.yakyn.LocalGraph
import tm.yakyn.R
import tm.yakyn.core.Activity
import tm.yakyn.core.MessageKind
import tm.yakyn.core.PeerId
import tm.yakyn.data.Message
import tm.yakyn.service.Share
import tm.yakyn.ui.Go
import tm.yakyn.ui.dayName
import tm.yakyn.ui.lastSeen
import tm.yakyn.ui.notice
import tm.yakyn.ui.parts.ActionTile
import tm.yakyn.ui.parts.Avatar
import tm.yakyn.ui.parts.Badge
import tm.yakyn.ui.parts.Glyph
import tm.yakyn.ui.parts.IconButton
import tm.yakyn.ui.parts.LiftAction
import tm.yakyn.ui.parts.LiftMenu
import tm.yakyn.ui.parts.LightButton
import tm.yakyn.ui.parts.LocalOverlays
import tm.yakyn.ui.parts.PlainButton
import tm.yakyn.ui.parts.Question
import tm.yakyn.ui.parts.Sheet
import tm.yakyn.ui.parts.backdrop
import tm.yakyn.ui.parts.weave
import tm.yakyn.ui.people.ChatPicker
import tm.yakyn.ui.people.ReadersSheet
import tm.yakyn.ui.sameDay
import tm.yakyn.ui.sharedAvatar
import tm.yakyn.ui.theme.Light
import tm.yakyn.ui.theme.Motion
import tm.yakyn.ui.theme.Shapes
import tm.yakyn.ui.theme.Type
import tm.yakyn.ui.theme.Yakyn
import tm.yakyn.ui.theme.glass
import tm.yakyn.ui.theme.lifted
import tm.yakyn.ui.theme.melting

private const val PAGE = 80
private const val TOGETHER = 6 * 60_000L
private val QUICK = listOf("❤️", "👍", "😂", "😮", "😢", "🔥")

@OptIn(kotlinx.coroutines.FlowPreview::class)
@Composable
fun ChatScreen(id: String, go: Go) {
    val graph = LocalGraph.current
    val messenger = graph.messenger
    val context = LocalContext.current
    val overlays = LocalOverlays.current
    val clipboard = LocalClipboard.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val haze = rememberHazeState()
    val list = rememberLazyListState()

    val chat by remember(id) { graph.database.chats().watch(id) }.collectAsState(null)
    val peer by remember(id) { graph.database.peers().watch(id) }.collectAsState(null)
    val group by remember(id) { graph.database.groups().watch(id) }.collectAsState(null)
    val members by remember(id) { graph.database.groups().watchMembers(id) }.collectAsState(emptyList())
    var limit by remember { mutableIntStateOf(PAGE) }
    val messages by remember(id, limit) { graph.database.messages().watch(id, limit) }.collectAsState(null)
    val reactions by remember(id) { graph.database.messages().watchReactions(id) }.collectAsState(emptyList())
    val present by graph.present.collectAsState()
    val activity by messenger.activity.collectAsState()
    val prefs by graph.settings.state.collectAsState()

    val here = present[id] != null
    val isGroup = group != null
    // Also those who have left the group: their messages are still here.
    val everybody by remember { graph.database.peers().watchAll() }.collectAsState(emptyList())
    val names = remember(members, peer, everybody) {
        val known = HashMap<PeerId, Author>()
        everybody.forEach { known[it.id] = Author(it.name, it.accent) }
        members.forEach { known[it.member.peer] = Author(it.currentName ?: it.member.name, it.accent ?: 0) }
        peer?.let { known[it.id] = Author(it.name, it.accent) }
        known
    }
    val you = stringResource(R.string.you)
    fun nameOf(who: PeerId?) = if (who == messenger.me) you else names[who]?.name ?: "?"

    val draft = remember(id) { Draft() }
    LaunchedEffect(id) {
        val saved = graph.database.chats().get(id)?.draft.orEmpty()
        if (saved.isNotEmpty() && draft.text.text.isEmpty()) draft.text = TextFieldValue(saved, TextRange(saved.length))
        snapshotFlow { if (draft.editing == null) draft.text.text else null }.drop(1).debounce(400).collect { if (it != null) messenger.setDraft(id, it) }
    }
    LaunchedEffect(id) {
        snapshotFlow { draft.text.text }.drop(1).collect {
            if (it.isNotEmpty() && draft.editing == null) messenger.setActivity(id, Activity.Typing)
        }
    }

    // Reading: only while this chat is really being looked at.
    LifecycleResumeEffect(id) {
        messenger.openChat = id
        scope.launch { messenger.markRead(id) }
        onPauseOrDispose {
            if (messenger.openChat == id) messenger.openChat = null
            graph.scope.launch { messenger.setActivity(id, Activity.None) }
        }
    }
    val newest = messages?.firstOrNull()
    val atBottom by remember { derivedStateOf { list.firstVisibleItemIndex <= 1 } }
    var unseen by remember { mutableIntStateOf(0) }
    LaunchedEffect(newest?.id) {
        if (newest == null) return@LaunchedEffect
        if (messenger.openChat == id && !newest.mine) messenger.markRead(id)
        if (newest.mine || atBottom) list.animateScrollToItem(0) else unseen++
    }
    LaunchedEffect(atBottom) { if (atBottom) unseen = 0 }
    val nearEnd by remember { derivedStateOf { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) > list.layoutInfo.totalItemsCount - 12 } }
    LaunchedEffect(nearEnd, messages?.size) { if (nearEnd && (messages?.size ?: 0) >= limit) limit += PAGE }
    DisposableEffect(id) { onDispose { graph.player.stop() } }

    var held by remember { mutableStateOf<Pair<Message, Rect>?>(null) }
    var attaching by remember { mutableStateOf(false) }
    var forwarding by remember { mutableStateOf<Message?>(null) }
    var deleting by remember { mutableStateOf<Message?>(null) }
    var inspecting by remember { mutableStateOf<Message?>(null) }
    var blocking by remember { mutableStateOf(false) }

    val cannotRead = stringResource(R.string.cannot_read_file)
    fun send() {
        val text = draft.text.text.trim()
        val files = draft.files
        val editing = draft.editing
        val reply = draft.replyTo
        if (text.isEmpty() && files.isEmpty()) return
        draft.text = TextFieldValue()
        draft.files = emptyList()
        draft.replyTo = null
        draft.editing = null
        // In the app's scope: big videos go on being prepared when one leaves the chat.
        graph.scope.launch {
            if (editing != null) {
                if (text.isNotEmpty() && text != editing.text) messenger.edit(editing, text)
                return@launch
            }
            if (files.isEmpty()) messenger.send(id, text, reply = reply)
            files.forEachIndexed { index, uri ->
                runCatching { graph.importer.prepare(uri) }
                    .onSuccess { messenger.send(id, if (index == files.lastIndex) text else "", it.kind, it.file, reply.takeIf { index == 0 }) }
                    .onFailure { overlays.tell(cannotRead, R.drawable.ph_warning_circle) }
            }
        }
    }

    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { draft.files = (draft.files + it).distinct() }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { draft.files = (draft.files + it).distinct() }
    var target by remember { mutableStateOf<Uri?>(null) }
    val photograph = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken -> if (taken) target?.let { draft.files += it } }
    val film = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()) { taken -> if (taken) target?.let { draft.files += it } }
    var filming by remember { mutableStateOf(false) }
    fun shoot() {
        target = Share.cameraTarget(context, filming).second
        runCatching { if (filming) film.launch(target!!) else photograph.launch(target!!) }
    }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) shoot() }
    fun camera(video: Boolean) {
        filming = video
        if (context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) shoot() else askCamera.launch(Manifest.permission.CAMERA)
    }

    val actions = BubbleActions(
        hold = { message, bounds ->
            focus.clearFocus()
            held = message to bounds
        },
        reply = {
            draft.editing = null
            draft.replyTo = it
            draft.focusNow()
        },
        open = { message ->
            when {
                message.failed -> scope.launch { messenger.retry(message) }
                message.kind == MessageKind.Image || message.kind == MessageKind.Video ->
                    if (message.fileHash?.let(graph.blobs::has) == true) go.gallery(id, message.id)
                message.kind == MessageKind.File ->
                    if (message.fileHash?.let(graph.blobs::has) == true && !Share.open(context, graph.blobs, message)) Share.send(context, graph.blobs, message)
            }
        },
        jump = { wanted ->
            scope.launch {
                val index = messages.orEmpty().indexOfFirst { it.id == wanted }
                if (index >= 0) list.animateScrollToItem(index + 1, -260)
            }
        },
        callBack = { go.call(id, it.callVideo) },
        react = { message, emoji -> scope.launch { messenger.react(message, emoji) } },
    )

    val byMessage = remember(reactions) { reactions.groupBy { it.message } }
    val light = Light.of(group?.accent ?: peer?.accent ?: 0)
    var barHeight by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    BackHandler(draft.editing != null || draft.replyTo != null) {
        if (draft.editing != null) draft.text = TextFieldValue()
        draft.editing = null
        draft.replyTo = null
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().hazeSource(haze).backdrop(4, light, if (here) 1f else 0.15f)
                .then(if (prefs.wallpaper == 1) Modifier.weave() else Modifier),
        ) {
            LazyColumn(
                Modifier.fillMaxSize().imePadding().navigationBarsPadding(), list, reverseLayout = true,
                contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = with(density) { barHeight.toDp() } + 6.dp, top = 128.dp),
            ) {
                item("doing") {
                    val doing = activity[id].orEmpty()
                    AnimatedVisibility(doing.isNotEmpty(), enter = scaleIn(initialScale = 0.6f) + fadeIn(), exit = scaleOut(targetScale = 0.6f) + fadeOut()) {
                        Doing(if (isGroup) doing.keys.joinToString(", ") { nameOf(it).substringBefore(' ') } else null, Activity.Recording in doing.values)
                    }
                }
                val all = messages.orEmpty()
                itemsIndexed(all, key = { _, it -> it.id }, contentType = { _, it -> it.kind }) { index, message ->
                    val newer = all.getOrNull(index - 1)
                    val older = all.getOrNull(index + 1)
                    fun joins(other: Message?) = other != null && other.author == message.author && other.kind != MessageKind.Notice &&
                        message.kind != MessageKind.Notice && kotlin.math.abs(other.at - message.at) < TOGETHER && sameDay(other.at, message.at)
                    val first = !joins(older)
                    val last = !joins(newer)
                    Column(Modifier.animateItem(fadeInSpec = tween(220), placementSpec = Motion.settle())) {
                        if (older == null || !sameDay(older.at, message.at)) DayLine(context.dayName(message.at))
                        if (message.kind == MessageKind.Notice) {
                            NoticeLine(context.notice(message.text, messenger.me) { nameOf(it) })
                        } else {
                            Row(Modifier.padding(top = if (first) 7.dp else 2.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (isGroup && !message.mine) {
                                    Box(Modifier.width(34.dp)) {
                                        if (last) {
                                            val member = members.firstOrNull { it.member.peer == message.author }
                                            Avatar(
                                                nameOf(message.author), member?.avatar, member?.accent ?: 0, 34.dp,
                                                Modifier.clickable(null, null) { go.person(message.author) }, lit = message.author in present, glow = 0.5f,
                                            )
                                        }
                                    }
                                }
                                Bubble(
                                    message, if (isGroup) names[message.author] else null, message.replyAuthor?.let(::nameOf),
                                    byMessage[message.id].orEmpty(), first, last, actions,
                                )
                            }
                            if (message.failed) {
                                Text(
                                    stringResource(R.string.failed_tap), Modifier.fillMaxWidth().padding(end = 6.dp, top = 3.dp),
                                    style = Type.tiny, color = Yakyn.palette.danger, textAlign = TextAlign.End,
                                )
                            }
                        }
                    }
                }
                if (messages != null && messages!!.isEmpty()) item("hello") {
                    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Avatar(group?.name ?: peer?.name.orEmpty(), if (isGroup) group?.avatar else peer?.avatar, light.let { group?.accent ?: peer?.accent ?: 0 }, 104.dp, lit = here, group = isGroup)
                        Text(stringResource(R.string.say_hello_to, group?.name ?: peer?.name.orEmpty()), style = Type.heading)
                        PlainButton("👋  " + stringResource(R.string.wave_hello)) { scope.launch { messenger.send(id, "👋") } }
                    }
                }
            }
        }

        // Messages melt away behind the clock instead of running into it.
        Box(Modifier.fillMaxWidth().melting(haze)) { Spacer(Modifier.statusBarsPadding().height(34.dp)) }
        TopBar(
            haze, group?.name ?: peer?.name ?: "", if (isGroup) group?.avatar else peer?.avatar, group?.accent ?: peer?.accent ?: 0, id, here, isGroup,
            status = when {
                isGroup -> {
                    val around = members.count { it.member.peer in present }
                    if (around == 0) stringResource(R.string.members_count, members.size) else stringResource(R.string.members_here, members.size, around)
                }
                here -> stringResource(R.string.here_now)
                else -> context.lastSeen(peer?.lastSeen ?: 0)
            },
            onBack = go::back,
            onProfile = { if (isGroup) go.group(id) else go.person(id) },
            onCall = { go.call(id, false) }.takeIf { peer?.blocked != true && group?.member != false },
            onVideo = { go.call(id, true) }.takeIf { peer?.blocked != true && group?.member != false },
        )

        Column(Modifier.align(Alignment.BottomCenter).imePadding().navigationBarsPadding().onSizeChanged { barHeight = it.height }.padding(start = 10.dp, end = 10.dp, bottom = 10.dp, top = 4.dp)) {
            val stranger = !isGroup && chat != null && chat?.accepted == false && peer?.blocked == false && messages.orEmpty().any { !it.mine }
            when {
                group?.member == false -> Notice(haze, stringResource(R.string.not_a_member))
                peer?.blocked == true -> Notice(haze, stringResource(R.string.you_blocked, peer?.name.orEmpty())) {
                    LightButton(stringResource(R.string.unblock)) { scope.launch { messenger.unblock(id) } }
                }
                else -> {
                    if (stranger) Notice(haze, stringResource(R.string.stranger, peer?.name.orEmpty())) {
                        PlainButton(stringResource(R.string.block), color = Yakyn.palette.danger) { blocking = true }
                        PlainButton(stringResource(R.string.fine)) { scope.launch { messenger.accept(id) } }
                    }
                    AnimatedVisibility(!here && !isGroup && peer != null && !stranger) {
                        Text(
                            stringResource(R.string.will_wait, peer?.name.orEmpty().substringBefore(' ')),
                            Modifier.padding(bottom = 8.dp).align(Alignment.CenterHorizontally).glass(haze, RoundedCornerShape(16.dp), height = 4.dp).padding(horizontal = 14.dp, vertical = 7.dp),
                            style = Type.tiny, color = Yakyn.palette.soft,
                        )
                    }
                    Composer(
                        draft, haze, replyAuthor = nameOf(draft.replyTo?.author),
                        onAttach = {
                            focus.clearFocus()
                            attaching = true
                        },
                        onCamera = { camera(false) },
                        onSend = ::send,
                        onVoice = { file ->
                            val reply = draft.replyTo
                            draft.replyTo = null
                            graph.scope.launch { messenger.send(id, kind = MessageKind.Voice, file = file, reply = reply) }
                        },
                        onRecording = { on -> graph.scope.launch { messenger.setActivity(id, if (on) Activity.Recording else Activity.None) } },
                    )
                }
            }
        }

        JumpDown(!atBottom, unseen, haze, Modifier.align(Alignment.BottomEnd).imePadding().navigationBarsPadding().padding(end = 14.dp, bottom = with(density) { barHeight.toDp() } + 10.dp)) {
            scope.launch { list.scrollNear(0) }
        }
    }

    AttachSheet(attaching, { attaching = false }, onMedia = { pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }, onPhoto = { camera(false) }, onVideo = { camera(true) }, onFile = { pickFiles.launch(arrayOf("*/*")) })

    val lifted = held?.first
    val copied = stringResource(R.string.copied)
    val open = messages?.firstOrNull { it.id == lifted?.id } ?: lifted
    LiftMenu(
        held?.second, { held = null }, alignEnd = lifted?.mine == true,
        actions = if (open == null) emptyList() else buildList {
            val writable = group?.member != false && peer?.blocked != true
            if (!open.deleted && open.kind != MessageKind.Call) {
                if (writable) add(LiftAction(R.drawable.ph_arrow_bend_up_left, stringResource(R.string.reply)) { actions.reply(open) })
                if (open.text.isNotEmpty()) add(LiftAction(R.drawable.ph_copy, stringResource(R.string.copy)) {
                    scope.launch { clipboard.setClipEntry(ClipData.newPlainText(null, open.text).toClipEntry()) }
                    overlays.tell(copied, R.drawable.ph_copy)
                })
                val stored = open.fileHash?.let(graph.blobs::has) == true
                if (open.fileHash == null || stored) add(LiftAction(R.drawable.ph_arrow_bend_up_right, stringResource(R.string.forward)) { forwarding = open })
                if (stored && open.kind != MessageKind.Voice) add(LiftAction(R.drawable.ph_share_network, stringResource(R.string.share)) { Share.send(context, graph.blobs, open) })
                if (open.mine && open.kind == MessageKind.Text && writable) add(LiftAction(R.drawable.ph_pencil_simple, stringResource(R.string.edit)) {
                    draft.replyTo = null
                    draft.editing = open
                    draft.text = TextFieldValue(open.text, TextRange(open.text.length))
                    draft.focusNow()
                })
                if (open.mine && isGroup) add(LiftAction(R.drawable.ph_info, stringResource(R.string.who_read)) { inspecting = open })
            }
            add(LiftAction(R.drawable.ph_trash, stringResource(R.string.delete), dangerous = true) { deleting = open })
        },
        above = if (open == null || open.deleted || open.kind == MessageKind.Call) null else { { ReactionBar(byMessage[open.id]?.firstOrNull { it.peer == messenger.me }?.emoji) { actions.react(open, it); held = null } } },
    ) {
        open?.let { Bubble(it, null, it.replyAuthor?.let(::nameOf), emptyList(), first = true, last = true, BubbleActions(), still = true) }
    }

    val victim = deleting
    Sheet(victim != null, { deleting = null }) {
        Text(stringResource(R.string.delete_message), Modifier.padding(start = 24.dp, top = 12.dp, bottom = 8.dp), style = Type.title)
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (victim?.mine == true && !victim.deleted && victim.kind != MessageKind.Call) {
                LightButton(stringResource(R.string.delete_for_everyone), Modifier.fillMaxWidth(), dangerous = true) {
                    graph.scope.launch { messenger.deleteForEveryone(id, listOf(victim.id)) }
                    deleting = null
                }
            }
            PlainButton(stringResource(R.string.delete_for_me), Modifier.fillMaxWidth(), color = Yakyn.palette.danger) {
                graph.scope.launch { messenger.deleteForMe(listOfNotNull(victim?.id)) }
                deleting = null
            }
        }
    }
    val sent = stringResource(R.string.forwarded_done)
    ChatPicker(forwarding != null, stringResource(R.string.forward_to), { forwarding = null }) { targets ->
        val message = forwarding
        if (message != null) {
            graph.scope.launch { targets.forEach { messenger.send(it, message.text, message.kind, message.file, forwarded = true) } }
            overlays.tell(sent, R.drawable.ph_arrow_bend_up_right)
        }
    }
    ReadersSheet(inspecting, ::nameOf, members) { inspecting = null }
    Question(
        blocking, stringResource(R.string.block_title, peer?.name.orEmpty()), stringResource(R.string.block_text),
        stringResource(R.string.block), { blocking = false }, dangerous = true,
    ) { graph.scope.launch { messenger.block(id) } }
}

private suspend fun LazyListState.scrollNear(index: Int) {
    if (firstVisibleItemIndex > 30) scrollToItem(20)
    animateScrollToItem(index)
}

private val barShape = RoundedCornerShape(30.dp)

@Composable
private fun TopBar(
    haze: HazeState, name: String, picture: String?, accent: Int, id: String, here: Boolean, isGroup: Boolean, status: String,
    onBack: () -> Unit, onProfile: () -> Unit, onCall: (() -> Unit)?, onVideo: (() -> Unit)?,
) = Row(
    Modifier.statusBarsPadding().padding(horizontal = 10.dp, vertical = 8.dp).fillMaxWidth().glass(haze, barShape, height = 10.dp).padding(6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    IconButton(R.drawable.ph_caret_left, stringResource(R.string.back), onClick = onBack)
    Row(
        Modifier.weight(1f).clip(Shapes.capsule).clickable(onClick = onProfile).padding(end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(name, picture, accent, 46.dp, Modifier.sharedAvatar(id), lit = here, group = isGroup, glow = 0.8f)
        Column {
            Text(name, style = Type.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            AnimatedContent(status, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "status") {
                Text(it, style = Type.tiny, color = if (here) Light.of(accent).text() else Yakyn.palette.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    if (onCall != null) IconButton(R.drawable.ph_phone, stringResource(R.string.voice_call), onClick = onCall)
    if (onVideo != null) IconButton(R.drawable.ph_video_camera, stringResource(R.string.video_call), onClick = onVideo)
}

@Composable
private fun DayLine(text: String) = Box(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
    Text(text, Modifier.background(Yakyn.palette.well, Shapes.capsule).padding(horizontal = 14.dp, vertical = 5.dp), style = Type.tiny, color = Yakyn.palette.soft)
}

@Composable
private fun JumpDown(visible: Boolean, unseen: Int, haze: HazeState, modifier: Modifier, onClick: () -> Unit) =
    AnimatedVisibility(visible, modifier, enter = scaleIn(Motion.lively()) + fadeIn(), exit = scaleOut() + fadeOut()) {
        Box(Modifier.padding(6.dp)) {
            Box(Modifier.size(46.dp).glass(haze, RoundedCornerShape(23.dp), height = 8.dp).clip(Shapes.capsule).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
                Glyph(R.drawable.ph_arrow_down, Yakyn.palette.ink, size = 21.dp, description = stringResource(R.string.jump_down))
            }
            if (unseen > 0) Badge(unseen, Modifier.align(Alignment.TopEnd))
        }
    }

/** Three small octagons that take turns, or a wave while somebody speaks. */
@Composable
private fun Doing(names: String?, recording: Boolean) {
    val palette = Yakyn.palette
    val time = rememberInfiniteTransition(label = "doing").animateFloat(0f, 1f, infiniteRepeatable(tween(1_100, easing = LinearEasing)), label = "time")
    val shape = RoundedCornerShape(21.dp, 21.dp, 21.dp, 7.dp)
    Row(
        Modifier.padding(top = 8.dp).lifted(shape, 3.dp, 0.4f).clip(shape).background(if (palette.dark) Color(0xFF1B384E) else Color.White).padding(horizontal = 15.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (names != null) Text(names, Modifier.widthIn(max = 180.dp), style = Type.tiny, color = palette.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (recording) Glyph(R.drawable.ph_microphone_fill, Yakyn.light.text(), size = 16.dp, description = stringResource(R.string.recording))
        Box(
            Modifier.size(38.dp, 14.dp).drawBehind {
                val dot = Shapes.octagon(Size(8.dp.toPx(), 8.dp.toPx()))
                for (i in 0..2) {
                    val height = sin((time.value - i * 0.16f) * 2 * PI.toFloat()).coerceAtLeast(0f)
                    translate(i * 14.dp.toPx() + 1.dp.toPx(), (size.height - 8.dp.toPx()) - height * 6.dp.toPx()) { drawPath(dot, palette.soft, alpha = 0.45f + 0.55f * height) }
                }
            },
        )
    }
}

@Composable
private fun Notice(haze: HazeState, text: String, buttons: @Composable () -> Unit = {}) = Column(
    Modifier.padding(bottom = 8.dp).fillMaxWidth().glass(haze, RoundedCornerShape(26.dp), height = 10.dp).padding(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    Text(text, style = Type.small, color = Yakyn.palette.soft, textAlign = TextAlign.Center)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { buttons() }
}

@Composable
private fun AttachSheet(visible: Boolean, onDismiss: () -> Unit, onMedia: () -> Unit, onPhoto: () -> Unit, onVideo: () -> Unit, onFile: () -> Unit) = Sheet(visible, onDismiss) {
    fun then(action: () -> Unit) = {
        onDismiss()
        action()
    }
    Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionTile(R.drawable.ph_image, stringResource(R.string.photos_videos), Modifier.weight(1f), light = Yakyn.light, onClick = then(onMedia))
            ActionTile(R.drawable.ph_file, stringResource(R.string.file), Modifier.weight(1f), onClick = then(onFile))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionTile(R.drawable.ph_camera, stringResource(R.string.take_photo), Modifier.weight(1f), onClick = then(onPhoto))
            ActionTile(R.drawable.ph_film_strip, stringResource(R.string.record_video), Modifier.weight(1f), onClick = then(onVideo))
        }
    }
}

@Composable
private fun ReactionBar(current: String?, onReact: (String?) -> Unit) = Row(
    Modifier.lifted(Shapes.capsule, 14.dp).clip(Shapes.capsule).background(Yakyn.palette.surface).padding(5.dp),
    horizontalArrangement = Arrangement.spacedBy(1.dp),
) {
    QUICK.forEachIndexed { index, emoji ->
        val born = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            delay(30L + index * 28)
            born.animateTo(1f, Motion.lively())
        }
        Box(
            Modifier.size(45.dp).clip(Shapes.capsule).background(if (emoji == current) Yakyn.light.core.copy(alpha = 0.5f) else Color.Transparent)
                .clickable { onReact(if (emoji == current) null else emoji) },
            contentAlignment = Alignment.Center,
        ) {
            Text(emoji, Modifier.graphicsLayerScale { born.value }, fontSize = 25.sp, lineHeight = 30.sp)
        }
    }
}

private fun Modifier.graphicsLayerScale(scale: () -> Float) = this.then(
    Modifier.graphicsLayer {
        scaleX = scale()
        scaleY = scale()
    },
)
