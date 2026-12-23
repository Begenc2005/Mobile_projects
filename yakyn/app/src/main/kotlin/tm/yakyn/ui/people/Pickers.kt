package tm.yakyn.ui.people

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.flowOf
import tm.yakyn.LocalGraph
import tm.yakyn.R
import tm.yakyn.core.PeerId
import tm.yakyn.data.MemberRow
import tm.yakyn.data.Message
import tm.yakyn.ui.clock
import tm.yakyn.ui.parts.Avatar
import tm.yakyn.ui.parts.Field
import tm.yakyn.ui.parts.Glyph
import tm.yakyn.ui.parts.LightButton
import tm.yakyn.ui.parts.Sheet
import tm.yakyn.ui.theme.Type
import tm.yakyn.ui.theme.Yakyn

class Choice(val id: String, val name: String, val picture: String?, val accent: Int, val group: Boolean, val lit: Boolean, val text: String = "")

/** A person or group in a list of choices. */
@Composable
fun ChoiceLine(choice: Choice, chosen: Boolean?, modifier: Modifier = Modifier, onClick: () -> Unit) = Row(
    modifier.fillMaxWidth().clickable(onClick = onClick).semantics {
        if (chosen != null) {
            role = Role.Checkbox
            selected = chosen
        }
    }.padding(horizontal = 20.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Avatar(choice.name, choice.picture, choice.accent, 50.dp, lit = choice.lit, group = choice.group)
    Column(Modifier.weight(1f)) {
        Text(choice.name, style = Type.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (choice.text.isNotEmpty()) Text(choice.text, style = Type.small, color = Yakyn.palette.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (chosen != null) {
        if (chosen) Glyph(R.drawable.ph_check_circle_fill, Yakyn.light.deep, size = 27.dp) else Glyph(R.drawable.ph_check_circle, Yakyn.palette.line, size = 27.dp)
    }
}

/** Everybody one could write to: chats first, then whoever is around. */
@Composable
fun rememberChoices(groups: Boolean): List<Choice> {
    val graph = LocalGraph.current
    val chats by remember { graph.database.chats().watchList() }.collectAsState(emptyList())
    val peers by remember { graph.database.peers().watchAll() }.collectAsState(emptyList())
    val present by graph.present.collectAsState()
    return remember(chats, peers, present, groups) {
        val fromChats = chats.filter { !it.blocked && (groups || !it.chat.isGroup) }
            .map { Choice(it.chat.id, it.name ?: "?", it.avatar, it.accent, it.chat.isGroup, it.chat.id in present) }
        val seen = fromChats.map { it.id }.toSet()
        val others = peers.filter { !it.blocked && it.id !in seen && (it.id in present || it.contact) }
            .map { Choice(it.id, it.name, it.avatar, it.accent, false, it.id in present, it.title) }
            .sortedWith(compareBy({ !it.lit }, { it.name.lowercase() }))
        fromChats + others
    }
}

/** Asks where something should go. */
@Composable
fun ChatPicker(visible: Boolean, title: String, onDismiss: () -> Unit, onPick: (List<String>) -> Unit) = Sheet(visible, onDismiss) {
    val choices = rememberChoices(groups = true)
    var picked by remember { mutableStateOf<List<String>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(visible) { if (visible) picked = emptyList() }
    Text(title, Modifier.padding(start = 24.dp, top = 10.dp, bottom = 12.dp), style = Type.title)
    Field(query, { query = it }, stringResource(R.string.search), Modifier.padding(horizontal = 18.dp), icon = R.drawable.ph_magnifying_glass)
    LazyColumn(Modifier.heightIn(max = 380.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
        items(choices.filter { it.name.contains(query, ignoreCase = true) }, key = { it.id }) { choice ->
            ChoiceLine(choice, choice.id in picked) { picked = if (choice.id in picked) picked - choice.id else picked + choice.id }
        }
        if (choices.isEmpty()) item { Text(stringResource(R.string.nobody_known), Modifier.padding(24.dp), style = Type.small, color = Yakyn.palette.soft) }
    }
    LightButton(stringResource(R.string.send), Modifier.fillMaxWidth().padding(18.dp), icon = R.drawable.ph_paper_plane_tilt_fill, enabled = picked.isNotEmpty()) {
        onDismiss()
        onPick(picked)
    }
}

/** Who in a group has received and read a message. */
@Composable
fun ReadersSheet(message: Message?, name: (PeerId) -> String, members: List<MemberRow>, onDismiss: () -> Unit) = Sheet(message != null, onDismiss) {
    val graph = LocalGraph.current
    val context = LocalContext.current
    val receipts by remember(message?.id) { message?.let { graph.database.messages().watchReceipts(it.id) } ?: flowOf(emptyList()) }.collectAsState(emptyList())
    Text(stringResource(R.string.who_read), Modifier.padding(start = 24.dp, top = 10.dp, bottom = 8.dp), style = Type.title)
    LazyColumn(Modifier.heightIn(max = 440.dp), contentPadding = PaddingValues(bottom = 18.dp)) {
        items(receipts.sortedWith(compareBy({ it.readAt == 0L }, { it.deliveredAt == 0L })), key = { it.peer }) { receipt ->
            val member = members.firstOrNull { it.member.peer == receipt.peer }
            val (text, icon) = when {
                receipt.readAt > 0 -> stringResource(R.string.read_at, context.clock(receipt.readAt)) to R.drawable.ph_eye
                receipt.deliveredAt > 0 -> stringResource(R.string.delivered_at, context.clock(receipt.deliveredAt)) to R.drawable.ph_checks
                else -> stringResource(R.string.status_waiting) to R.drawable.ph_clock
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(name(receipt.peer), member?.avatar, member?.accent ?: 0, 44.dp)
                Column(Modifier.weight(1f)) {
                    Text(name(receipt.peer), style = Type.name)
                    Text(text, style = Type.small, color = Yakyn.palette.soft)
                }
                Box(Modifier.size(24.dp)) { Glyph(icon, if (receipt.readAt > 0) Yakyn.light.text() else Yakyn.palette.faint, size = 21.dp) }
            }
        }
    }
}
