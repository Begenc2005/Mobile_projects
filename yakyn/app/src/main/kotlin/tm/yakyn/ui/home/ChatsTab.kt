package tm.yakyn.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tm.yakyn.LocalGraph
import tm.yakyn.R
import tm.yakyn.core.Activity
import tm.yakyn.core.MessageKind
import tm.yakyn.core.Presence
import tm.yakyn.data.CallResult
import tm.yakyn.data.ChatRow
import tm.yakyn.data.FoundMessage
import tm.yakyn.data.Message
import tm.yakyn.ui.Go
import tm.yakyn.ui.describe
import tm.yakyn.ui.moment
import tm.yakyn.ui.notice
import tm.yakyn.ui.parts.Avatar
import tm.yakyn.ui.parts.Badge
import tm.yakyn.ui.parts.Emptiness
import tm.yakyn.ui.parts.Field
import tm.yakyn.ui.parts.Glyph
import tm.yakyn.ui.parts.IconButton
import tm.yakyn.ui.parts.LiftAction
import tm.yakyn.ui.parts.LiftMenu
import tm.yakyn.ui.parts.LightButton
import tm.yakyn.ui.parts.Question
import tm.yakyn.ui.parts.pressable
import tm.yakyn.ui.sharedAvatar
import tm.yakyn.ui.theme.Shapes
import tm.yakyn.ui.theme.Type
import tm.yakyn.ui.theme.Yakyn
import tm.yakyn.ui.theme.lifted

/** Space for the bars above and below the lists on the home screen. */
@Composable
internal fun homePadding(): PaddingValues {
    val bars = WindowInsets.systemBars.asPaddingValues()
    return PaddingValues(top = bars.calculateTopPadding() + 14.dp, bottom = bars.calculateBottomPadding() + 112.dp)
}

@Composable
internal fun HomeTitle(text: String, end: @Composable () -> Unit = {}) = Row(
    Modifier.fillMaxWidth().padding(start = 22.dp, end = 14.dp, bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(text, Modifier.weight(1f), style = Type.hero)
    end()
}

@Composable
internal fun ChatsTab(go: Go, onFindPeople: () -> Unit) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val rows by remember { graph.database.chats().watchList() }.collectAsState(null)
    val present by graph.present.collectAsState()
    val activity by graph.messenger.activity.collectAsState()
    val peers by remember { graph.database.peers().watchAll() }.collectAsState(emptyList())
    val names = remember(peers) { peers.associate { it.id to it.name } }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var lifted by remember { mutableStateOf<Pair<ChatRow, Rect>?>(null) }
    var deleting by remember { mutableStateOf<ChatRow?>(null) }
    var found by remember { mutableStateOf<List<FoundMessage>>(emptyList()) }
    LaunchedEffect(query, searching) {
        delay(120)
        val text = query.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        found = if (searching && text.length >= 2) graph.database.messages().search(text) else emptyList()
    }
    val shown = rows?.filter { !searching || it.name.orEmpty().contains(query.trim(), ignoreCase = true) }
    val list = rememberLazyListState()
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = homePadding()) {
        item("title") {
            HomeTitle(stringResource(R.string.tab_chats)) {
                IconButton(if (searching) R.drawable.ph_x else R.drawable.ph_magnifying_glass, stringResource(if (searching) R.string.close else R.string.search)) {
                    searching = !searching
                    query = ""
                }
            }
        }
        item("search") {
            AnimatedVisibility(searching) {
                Field(
                    query, { query = it }, stringResource(R.string.search_hint), Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                    icon = R.drawable.ph_magnifying_glass, keyboard = KeyboardOptions(imeAction = ImeAction.Search),
                )
            }
        }
        if (!searching && present.isNotEmpty()) item("near") { NearStrip(present.values.toList(), go) }
        items(shown.orEmpty(), key = { it.chat.id }) { row ->
            ChatLine(
                row,
                lit = row.chat.id in present,
                doing = activity[row.chat.id].orEmpty(),
                names = names,
                modifier = Modifier.animateItem(),
                onClick = { go.chat(row.chat.id) },
                onHold = { lifted = row to it },
            )
        }
        if (found.isNotEmpty()) {
            item("found title") { Text(stringResource(R.string.messages), Modifier.padding(start = 22.dp, top = 22.dp, bottom = 8.dp), style = Type.heading) }
            items(found, key = { "found " + it.message.id }) { hit -> FoundLine(hit, query.trim()) { go.chat(hit.message.chat) } }
        }
        if (shown != null && shown.isEmpty() && found.isEmpty()) {
            item("empty") {
                if (searching) {
                    if (query.isNotBlank()) Emptiness(R.drawable.ph_magnifying_glass, stringResource(R.string.nothing_found), stringResource(R.string.nothing_found_text))
                } else {
                    Emptiness(R.drawable.ph_chats_teardrop, stringResource(R.string.no_chats), stringResource(R.string.no_chats_text), Modifier.padding(top = 48.dp)) {
                        LightButton(stringResource(R.string.see_who_is_near), icon = R.drawable.ph_broadcast, onClick = onFindPeople)
                    }
                }
            }
        }
    }

    val held = lifted?.first
    LiftMenu(
        lifted?.second, { lifted = null },
        actions = if (held == null) emptyList() else listOf(
            LiftAction(if (held.chat.pinned) R.drawable.ph_push_pin_slash else R.drawable.ph_push_pin, stringResource(if (held.chat.pinned) R.string.unpin else R.string.pin)) {
                scope.launch { graph.messenger.pin(held.chat.id, !held.chat.pinned) }
            },
            LiftAction(if (held.chat.muted) R.drawable.ph_bell else R.drawable.ph_bell_slash, stringResource(if (held.chat.muted) R.string.unmute else R.string.mute)) {
                scope.launch { graph.messenger.mute(held.chat.id, !held.chat.muted) }
            },
            LiftAction(R.drawable.ph_checks, stringResource(R.string.mark_read)) { scope.launch { graph.messenger.markRead(held.chat.id) } },
            LiftAction(R.drawable.ph_trash, stringResource(R.string.delete_chat), dangerous = true) { deleting = held },
        ),
    ) {
        held?.let {
            Box(Modifier.padding(horizontal = 8.dp).lifted(Shapes.card, 18.dp).clip(Shapes.card).background(Yakyn.palette.surface)) {
                ChatLine(it, it.chat.id in present, emptyMap(), names, onClick = {}, onHold = {})
            }
        }
    }
    val victim = deleting
    Question(
        victim != null, stringResource(R.string.delete_chat_title, victim?.name.orEmpty()), stringResource(R.string.delete_chat_text),
        stringResource(R.string.delete), { deleting = null }, dangerous = true,
    ) { victim?.let { graph.scope.launch { graph.messenger.deleteChat(it.chat.id) } } }
}

/** The people whose light is on right now. */
@Composable
private fun NearStrip(people: List<Presence>, go: Go) = LazyRow(
    Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp),
    contentPadding = PaddingValues(horizontal = 16.dp),
    horizontalArrangement = Arrangement.spacedBy(4.dp),
) {
    items(people.sortedBy { it.profile.name.lowercase() }, key = { it.id }) { person ->
        val source = remember { MutableInteractionSource() }
        Column(
            Modifier.animateItem().width(78.dp).pressable(source)
                .combinedClickable(source, null, onLongClick = { go.person(person.id) }) { go.chat(person.id) }.padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Avatar(person.profile.name, person.profile.avatar, person.profile.accent, 60.dp, lit = true)
            Text(person.profile.name.substringBefore(' '), style = Type.tiny, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatLine(
    row: ChatRow,
    lit: Boolean,
    doing: Map<String, Activity>,
    names: Map<String, String>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onHold: (Rect) -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val palette = Yakyn.palette
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val name = row.name ?: "?"
    Row(
        modifier.fillMaxWidth().onGloballyPositioned { place[0] = it }.combinedClickable(
            onLongClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                place[0]?.takeIf { it.isAttached }?.let { onHold(it.boundsInRoot()) }
            },
            onClick = onClick,
        ).padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(name, row.avatar, row.accent, 58.dp, Modifier.sharedAvatar(row.chat.id), lit = lit, group = row.chat.isGroup)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f, fill = false), style = Type.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (row.chat.muted) Glyph(R.drawable.ph_bell_slash, palette.faint, size = 15.dp)
                    if (row.blocked) Glyph(R.drawable.ph_prohibit, palette.danger, size = 15.dp)
                }
                row.last?.let {
                    Text(context.moment(it.at), style = Type.tiny, color = if (row.unread > 0) Yakyn.light.text() else palette.faint)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Preview(row, doing, names) }
                if (row.chat.pinned) Glyph(R.drawable.ph_push_pin_fill, palette.faint, size = 15.dp)
                if (row.unread > 0) Badge(row.unread, quiet = row.chat.muted)
            }
        }
    }
}

@Composable
private fun Preview(row: ChatRow, doing: Map<String, Activity>, names: Map<String, String>) {
    val context = LocalContext.current
    val graph = LocalGraph.current
    val palette = Yakyn.palette
    val last = row.last
    val color = if (row.unread > 0) palette.ink else palette.soft
    when {
        doing.isNotEmpty() -> Text(
            stringResource(if (Activity.Recording in doing.values) R.string.recording else R.string.typing),
            style = Type.small, color = Yakyn.light.text(), maxLines = 1,
        )
        row.chat.draft.isNotBlank() -> Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = palette.danger)) { append(stringResource(R.string.draft)) }
                append(" ${row.chat.draft}")
            },
            style = Type.small, color = palette.soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        last == null -> Text(stringResource(if (row.chat.isGroup) R.string.new_group_chat else R.string.say_hello), style = Type.small, color = palette.soft)
        else -> Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            if (last.mine && last.kind != MessageKind.Call) Ticks(last, palette.faint, Yakyn.light.text())
            kindIcon(last)?.let { Glyph(it, if (last.callResult == CallResult.Missed) palette.danger else palette.soft, size = 16.dp) }
            val author = row.lastAuthor.takeIf { row.chat.isGroup && !last.mine && last.kind != MessageKind.Notice }
            val text = if (last.kind == MessageKind.Notice) {
                context.notice(last.text, graph.messenger.me) { names[it] ?: "?" }
            } else {
                context.describe(last)
            }
            Text(
                if (author != null) "${author.substringBefore(' ')}: $text" else text,
                style = Type.small, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun kindIcon(message: Message): Int? = when {
    message.deleted -> R.drawable.ph_prohibit
    message.kind == MessageKind.Image -> R.drawable.ph_image
    message.kind == MessageKind.Video -> R.drawable.ph_film_strip
    message.kind == MessageKind.Voice -> R.drawable.ph_microphone
    message.kind == MessageKind.File -> R.drawable.ph_file
    message.kind == MessageKind.Call -> callIcon(message)
    else -> null
}

internal fun callIcon(message: Message): Int = when {
    message.callResult == CallResult.Missed -> R.drawable.ph_phone_x
    message.callVideo -> R.drawable.ph_video_camera
    message.mine -> R.drawable.ph_phone_outgoing
    else -> R.drawable.ph_phone_incoming
}

/** Waiting, received by some, received by all, read by all. */
@Composable
fun Ticks(message: Message, color: androidx.compose.ui.graphics.Color, lit: androidx.compose.ui.graphics.Color) {
    val (icon, text) = when {
        message.failed -> R.drawable.ph_warning_circle to R.string.status_failed
        message.recipients == 0 || message.delivered == 0 -> R.drawable.ph_clock to R.string.status_waiting
        message.seen >= message.recipients -> R.drawable.ph_checks to R.string.status_read
        message.delivered >= message.recipients -> R.drawable.ph_checks to R.string.status_delivered
        else -> R.drawable.ph_check to R.string.status_some
    }
    val tint = when {
        message.failed -> Yakyn.palette.danger
        message.recipients in 1..message.seen -> lit
        else -> color
    }
    Glyph(icon, tint, size = 16.dp, description = stringResource(text))
}

@Composable
private fun FoundLine(hit: FoundMessage, query: String, onClick: () -> Unit) {
    val context = LocalContext.current
    val light = Yakyn.light.text()
    val text = context.describe(hit.message)
    val at = text.indexOf(query, ignoreCase = true)
    val start = (at - 24).coerceAtLeast(0)
    val excerpt = buildAnnotatedString {
        if (start > 0) append("…")
        if (at >= 0) {
            append(text.substring(start, at))
            withStyle(SpanStyle(color = light, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)) { append(text.substring(at, at + query.length)) }
            append(text.substring(at + query.length))
        } else {
            append(text)
        }
    }
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(hit.name ?: "?", hit.avatar, hit.accent, 44.dp, group = hit.isGroup)
        Column(Modifier.weight(1f)) {
            Row {
                Text(hit.name ?: "?", Modifier.weight(1f), style = Type.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(context.moment(hit.message.at), style = Type.tiny, color = Yakyn.palette.faint)
            }
            Text(excerpt, style = Type.small, color = Yakyn.palette.soft, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
