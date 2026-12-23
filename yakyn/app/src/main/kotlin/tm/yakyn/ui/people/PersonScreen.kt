package tm.yakyn.ui.people

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import kotlinx.coroutines.launch
import tm.yakyn.LocalGraph
import tm.yakyn.R
import tm.yakyn.core.Crypto
import tm.yakyn.core.MessageKind
import tm.yakyn.core.PeerId
import tm.yakyn.data.Message
import tm.yakyn.data.Settings
import tm.yakyn.service.Share
import tm.yakyn.ui.Go
import tm.yakyn.ui.chat.rememberThumb
import tm.yakyn.ui.lastSeen
import tm.yakyn.ui.parts.ActionTile
import tm.yakyn.ui.parts.Avatar
import tm.yakyn.ui.parts.Glyph
import tm.yakyn.ui.parts.Line
import tm.yakyn.ui.parts.LocalOverlays
import tm.yakyn.ui.parts.Panel
import tm.yakyn.ui.parts.Picture
import tm.yakyn.ui.parts.Question
import tm.yakyn.ui.parts.SectionTitle
import tm.yakyn.ui.parts.ToggleLine
import tm.yakyn.ui.parts.rememberBlob
import tm.yakyn.ui.sharedAvatar
import tm.yakyn.ui.theme.Light
import tm.yakyn.ui.theme.Type
import tm.yakyn.ui.theme.Yakyn

@Composable
fun PersonScreen(id: PeerId, go: Go) {
    val graph = LocalGraph.current
    val context = LocalContext.current
    val overlays = LocalOverlays.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val peer by remember(id) { graph.database.peers().watch(id) }.collectAsState(null)
    val chat by remember(id) { graph.database.chats().watch(id) }.collectAsState(null)
    val shared by remember(id) { graph.database.groups().watchShared(id) }.collectAsState(emptyList())
    val present by graph.present.collectAsState()
    var blocking by remember { mutableStateOf(false) }
    val person = peer ?: return
    val here = id in present
    val light = Light.of(person.accent)
    val copied = stringResource(R.string.copied)
    fun open(uri: String) = Share.start(context, Intent(Intent.ACTION_VIEW, uri.toUri()))
    ProfilePage(person.cover, person.accent, if (here) 1f else 0.2f, go::back) {
        Avatar(person.name, person.avatar, person.accent, 132.dp, Modifier.sharedAvatar(id), lit = here)
        Text(person.name, Modifier.padding(top = 14.dp, start = 24.dp, end = 24.dp), style = Type.title, textAlign = TextAlign.Center)
        if (person.title.isNotEmpty()) Text(person.title, Modifier.padding(top = 3.dp, start = 24.dp, end = 24.dp), style = Type.name, color = light.text(), textAlign = TextAlign.Center)
        Text(
            if (person.blocked) stringResource(R.string.blocked) else if (here) stringResource(R.string.here_now) else context.lastSeen(person.lastSeen),
            Modifier.padding(top = 3.dp), style = Type.small, color = if (person.blocked) Yakyn.palette.danger else Yakyn.palette.soft,
        )
        Column(Modifier.padding(horizontal = 18.dp)) {
            Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile(R.drawable.ph_chat_teardrop_dots, stringResource(R.string.message), Modifier.weight(1f), light) { go.chat(id) }
                ActionTile(R.drawable.ph_phone, stringResource(R.string.call), Modifier.weight(1f), enabled = !person.blocked) { go.call(id, false) }
                ActionTile(R.drawable.ph_video_camera, stringResource(R.string.video), Modifier.weight(1f), enabled = !person.blocked) { go.call(id, true) }
            }
            if (person.about.isNotEmpty()) {
                SectionTitle(stringResource(R.string.about))
                Panel { Text(person.about, Modifier.padding(18.dp), style = Type.body) }
            }
            val details = listOf(person.place, person.phone, person.email, person.link)
            if (details.any { it.isNotEmpty() }) {
                SectionTitle(stringResource(R.string.contact))
                Panel {
                    if (person.place.isNotEmpty()) Line(person.place, icon = R.drawable.ph_map_pin, text = stringResource(R.string.place))
                    if (person.phone.isNotEmpty()) Line(person.phone, icon = R.drawable.ph_phone, text = stringResource(R.string.phone)) { open("tel:${person.phone}") }
                    if (person.email.isNotEmpty()) Line(person.email, icon = R.drawable.ph_envelope_simple, text = stringResource(R.string.email)) { open("mailto:${person.email}") }
                    if (person.link.isNotEmpty()) Line(person.link, icon = R.drawable.ph_link, text = stringResource(R.string.website)) {
                        open(if (person.link.contains("://")) person.link else "https://${person.link}")
                    }
                }
            }
            MediaStrip(id, go)
            if (shared.isNotEmpty()) {
                SectionTitle(stringResource(R.string.shared_groups))
                Panel {
                    for (group in shared) Line(
                        group.name, icon = R.drawable.ph_users_three, end = { Glyph(R.drawable.ph_caret_right, Yakyn.palette.faint, size = 17.dp) },
                    ) { go.chat(group.id) }
                }
            }
            SectionTitle(stringResource(R.string.settings))
            Panel {
                ToggleLine(stringResource(R.string.mute), chat?.muted == true, R.drawable.ph_bell_slash) { scope.launch { graph.messenger.mute(id, it) } }
                val number = remember(person.id) {
                    runCatching { Crypto.safetyNumber(Settings.identity(context.filesDir).publicKey, person.publicKey) }.getOrDefault("")
                }
                Line(stringResource(R.string.safety_number), icon = R.drawable.ph_shield_check, text = number + "\n" + stringResource(R.string.safety_number_text)) {
                    scope.launch { clipboard.setClipEntry(ClipData.newPlainText(null, number).toClipEntry()) }
                    overlays.tell(copied, R.drawable.ph_copy)
                }
                val danger = Yakyn.palette.danger
                if (person.blocked) {
                    Line(stringResource(R.string.unblock), icon = R.drawable.ph_hand_waving, text = stringResource(R.string.unblock_text)) { scope.launch { graph.messenger.unblock(id) } }
                } else {
                    Line(stringResource(R.string.block), icon = R.drawable.ph_prohibit, color = danger, iconTint = danger, text = stringResource(R.string.block_short)) { blocking = true }
                }
            }
        }
    }
    Question(blocking, stringResource(R.string.block_title, person.name), stringResource(R.string.block_text), stringResource(R.string.block), { blocking = false }, dangerous = true) {
        graph.scope.launch { graph.messenger.block(id) }
    }
}

/** The pictures and videos of a chat, newest first. */
@Composable
fun MediaStrip(chat: String, go: Go) {
    val graph = LocalGraph.current
    val media by remember(chat) { graph.database.messages().watchGallery(chat) }.collectAsState(emptyList())
    if (media.isEmpty()) return
    SectionTitle(stringResource(R.string.photos_videos))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
        items(media.take(40), key = { it.id }) { message ->
            Box(Modifier.size(104.dp).clip(RoundedCornerShape(20.dp)).background(Yakyn.palette.well).clickable { go.gallery(chat, message.id) }, contentAlignment = Alignment.Center) {
                Still(message, Modifier.fillMaxSize())
                if (message.kind == MessageKind.Video) Glyph(R.drawable.ph_play_fill, Color.White, size = 26.dp)
            }
        }
    }
}

/** A picture, or the first frame of a video. */
@Composable
fun Still(message: Message, modifier: Modifier) {
    val thumb = rememberThumb(message)
    if (thumb != null) androidx.compose.foundation.Image(thumb, null, modifier, contentScale = androidx.compose.ui.layout.ContentScale.Crop)
    if (message.kind == MessageKind.Image) Picture(rememberBlob(message.fileHash), modifier)
}
