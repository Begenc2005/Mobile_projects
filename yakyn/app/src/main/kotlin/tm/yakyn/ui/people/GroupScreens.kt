package tm.yakyn.ui.people

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tm.yakyn.LocalGraph
import tm.yakyn.R
import tm.yakyn.data.MemberRow
import tm.yakyn.ui.Go
import tm.yakyn.ui.parts.ActionTile
import tm.yakyn.ui.parts.Avatar
import tm.yakyn.ui.parts.Dialog
import tm.yakyn.ui.parts.Emptiness
import tm.yakyn.ui.parts.Field
import tm.yakyn.ui.parts.Glyph
import tm.yakyn.ui.parts.LightButton
import tm.yakyn.ui.parts.Line
import tm.yakyn.ui.parts.LocalOverlays
import tm.yakyn.ui.parts.Panel
import tm.yakyn.ui.parts.PlainButton
import tm.yakyn.ui.parts.Question
import tm.yakyn.ui.parts.SectionTitle
import tm.yakyn.ui.parts.Sheet
import tm.yakyn.ui.parts.ToggleLine
import tm.yakyn.ui.sharedAvatar
import tm.yakyn.ui.theme.Light
import tm.yakyn.ui.theme.Shapes
import tm.yakyn.ui.theme.Type
import tm.yakyn.ui.theme.Yakyn

/** Starts a chat with somebody, or a new group. */
@Composable
fun NewChatScreen(go: Go) {
    val choices = rememberChoices(groups = false)
    var query by rememberSaveable { mutableStateOf("") }
    Page(stringResource(R.string.new_chat), go::back, scroll = null) {
        Field(query, { query = it }, stringResource(R.string.search_people), Modifier.padding(horizontal = 18.dp, vertical = 6.dp), icon = R.drawable.ph_magnifying_glass)
        LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
            item {
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = go::newGroup).padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar("", null, LocalGraph.current.settings.current.profile?.accent ?: 0, 50.dp, group = true)
                    Text(stringResource(R.string.new_group), style = Type.name)
                }
            }
            items(choices.filter { it.name.contains(query.trim(), ignoreCase = true) }, key = { it.id }) { choice ->
                ChoiceLine(choice, null, Modifier.animateItem()) { go.chat(choice.id) }
            }
            if (choices.isEmpty()) item { Emptiness(R.drawable.ph_broadcast, stringResource(R.string.nobody_near), stringResource(R.string.nobody_near_text)) }
        }
    }
}

@Composable
private fun rememberPicturePicker(wide: Boolean = false, onPicked: (String) -> Unit): () -> Unit {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val overlays = LocalOverlays.current
    val failed = stringResource(R.string.cannot_read_file)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            runCatching { graph.importer.profilePicture(uri, wide) }.onSuccess(onPicked).onFailure { overlays.tell(failed, R.drawable.ph_warning_circle) }
        }
    }
    return { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

@Composable
fun rememberAvatarPicker(onPicked: (String) -> Unit) = rememberPicturePicker(false, onPicked)

@Composable
fun rememberCoverPicker(onPicked: (String) -> Unit) = rememberPicturePicker(true, onPicked)

@Composable
fun NewGroupScreen(go: Go, onCreated: (String) -> Unit) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val choices = rememberChoices(groups = false)
    var name by rememberSaveable { mutableStateOf("") }
    var picture by rememberSaveable { mutableStateOf<String?>(null) }
    var picked by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var creating by remember { mutableStateOf(false) }
    val pick = rememberAvatarPicker { picture = it }
    Page(
        stringResource(R.string.new_group), go::back, scroll = null,
        bottom = {
            LightButton(
                if (picked.isEmpty()) stringResource(R.string.create_group) else stringResource(R.string.create_group_with, picked.size + 1),
                Modifier.fillMaxWidth(), enabled = name.isNotBlank() && picked.isNotEmpty() && !creating,
            ) {
                creating = true
                scope.launch { onCreated(graph.messenger.createGroup(name, picture, picked)) }
            }
        },
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.clip(Shapes.person).clickable(onClick = pick)) {
                Avatar(name, picture, graph.settings.current.profile?.accent ?: 0, 72.dp, group = true)
                if (picture == null) Glyph(R.drawable.ph_camera_fill, Yakyn.light.on, Modifier.align(Alignment.BottomEnd).padding(9.dp), size = 18.dp, description = stringResource(R.string.choose_photo))
            }
            Field(name, { name = it }, stringResource(R.string.group_name), Modifier.weight(1f), limit = 60)
        }
        AnimatedVisibility(picked.isNotEmpty()) {
            LazyRow(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                items(picked, key = { it }) { id ->
                    val choice = choices.firstOrNull { it.id == id } ?: return@items
                    Column(
                        Modifier.animateItem().width(68.dp).clickable(null, null) { picked -= id }.padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Avatar(choice.name, choice.picture, choice.accent, 48.dp, lit = choice.lit)
                        Text(choice.name.substringBefore(' '), style = Type.tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Text(stringResource(R.string.choose_people), Modifier.padding(start = 24.dp, top = 14.dp, bottom = 6.dp), style = Type.heading)
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(choices, key = { it.id }) { choice ->
                ChoiceLine(choice, choice.id in picked) { picked = if (choice.id in picked) picked - choice.id else picked + choice.id }
            }
            if (choices.isEmpty()) item { Emptiness(R.drawable.ph_broadcast, stringResource(R.string.nobody_near), stringResource(R.string.nobody_near_text)) }
        }
    }
}

@Composable
fun GroupScreen(id: String, go: Go) {
    val graph = LocalGraph.current
    val messenger = graph.messenger
    val scope = rememberCoroutineScope()
    val group by remember(id) { graph.database.groups().watch(id) }.collectAsState(null)
    val members by remember(id) { graph.database.groups().watchMembers(id) }.collectAsState(emptyList())
    val chat by remember(id) { graph.database.chats().watch(id) }.collectAsState(null)
    val present by graph.present.collectAsState()
    var editing by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<MemberRow?>(null) }
    val row = group ?: return
    val admin = row.member && members.any { it.member.peer == messenger.me && it.member.admin }
    val here = members.count { it.member.peer in present }
    val pick = rememberAvatarPicker { hash -> graph.scope.launch { messenger.changeGroup(id) { it.copy(avatar = hash) } } }
    ProfilePage(row.avatar, row.accent, if (here > 0) 0.9f else 0.2f, go::back, actions = { haze ->
        if (admin) GlassIcon(R.drawable.ph_pencil_simple, stringResource(R.string.edit), haze) { editing = true }
    }) {
        Box(if (admin) Modifier.clip(Shapes.person).clickable(onClick = pick) else Modifier) {
            Avatar(row.name, row.avatar, row.accent, 132.dp, Modifier.sharedAvatar(id), lit = here > 0, group = true)
        }
        Text(row.name, Modifier.padding(top = 14.dp, start = 24.dp, end = 24.dp), style = Type.title, textAlign = TextAlign.Center)
        Text(
            if (here > 0) stringResource(R.string.members_here, members.size, here) else stringResource(R.string.members_count, members.size),
            Modifier.padding(top = 3.dp), style = Type.small, color = Yakyn.palette.soft,
        )
        Column(Modifier.padding(horizontal = 18.dp)) {
            if (row.member) Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile(R.drawable.ph_chat_teardrop_dots, stringResource(R.string.message), Modifier.weight(1f), Light.of(row.accent)) { go.chat(id) }
                ActionTile(R.drawable.ph_phone, stringResource(R.string.call), Modifier.weight(1f)) { go.call(id, false) }
                ActionTile(R.drawable.ph_video_camera, stringResource(R.string.video), Modifier.weight(1f)) { go.call(id, true) }
            }
            if (row.about.isNotEmpty()) {
                SectionTitle(stringResource(R.string.about))
                Panel { Text(row.about, Modifier.padding(18.dp), style = Type.body) }
            }
            SectionTitle(stringResource(R.string.members))
            Panel {
                if (admin) Line(stringResource(R.string.add_people), icon = R.drawable.ph_user_plus, color = Yakyn.light.text(), iconTint = Yakyn.light.text()) { adding = true }
                for (member in members) {
                    val own = member.member.peer == messenger.me
                    val name = if (own) stringResource(R.string.you) else member.currentName ?: member.member.name
                    val mine = graph.settings.current.profile
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = !own) { if (admin) chosen = member else go.person(member.member.peer) }.padding(horizontal = 16.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(name, if (own) mine?.avatar else member.avatar, (if (own) mine?.accent else member.accent) ?: 0, 44.dp, lit = own || member.member.peer in present, glow = 0.7f)
                        Column(Modifier.weight(1f)) {
                            Text(name, style = Type.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (!member.title.isNullOrEmpty()) Text(member.title, style = Type.small, color = Yakyn.palette.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (member.member.admin) Glyph(R.drawable.ph_crown_simple_fill, Yakyn.light.deep, size = 19.dp, description = stringResource(R.string.admin))
                    }
                }
            }
            MediaStrip(id, go)
            SectionTitle(stringResource(R.string.settings))
            Panel {
                ToggleLine(stringResource(R.string.mute), chat?.muted == true, R.drawable.ph_bell_slash) { scope.launch { messenger.mute(id, it) } }
                val danger = Yakyn.palette.danger
                if (row.member) Line(stringResource(R.string.leave_group), icon = R.drawable.ph_sign_out, color = danger, iconTint = danger) { leaving = true }
            }
        }
    }
    Question(leaving, stringResource(R.string.leave_title, row.name), stringResource(R.string.leave_text), stringResource(R.string.leave), { leaving = false }, dangerous = true) {
        graph.scope.launch { messenger.leaveGroup(id) }
        go.back()
    }
    EditGroup(editing, row.name, row.about, { editing = false }) { name, about ->
        graph.scope.launch { messenger.changeGroup(id) { it.copy(name = name, about = about) } }
    }
    PeoplePicker(adding, members.map { it.member.peer }, { adding = false }) { graph.scope.launch { messenger.addMembers(id, it) } }
    val person = chosen
    Sheet(person != null, { chosen = null }) {
        if (person == null) return@Sheet
        val peer = person.member.peer
        Text(person.currentName ?: person.member.name, Modifier.padding(start = 24.dp, top = 12.dp, bottom = 6.dp), style = Type.title)
        Column(Modifier.padding(bottom = 14.dp)) {
            fun then(action: suspend () -> Unit) {
                chosen = null
                graph.scope.launch { action() }
            }
            Line(stringResource(R.string.show_profile), icon = R.drawable.ph_user) {
                chosen = null
                go.person(peer)
            }
            Line(stringResource(if (person.member.admin) R.string.take_admin else R.string.make_admin), icon = R.drawable.ph_crown_simple_fill) {
                then { messenger.setAdmin(id, peer, !person.member.admin) }
            }
            Line(stringResource(R.string.remove_from_group), icon = R.drawable.ph_user_minus, color = Yakyn.palette.danger, iconTint = Yakyn.palette.danger) {
                then { messenger.removeMember(id, peer) }
            }
        }
    }
}

@Composable
private fun EditGroup(visible: Boolean, name: String, about: String, onDismiss: () -> Unit, onSave: (String, String) -> Unit) = Dialog(visible, onDismiss) {
    var newName by remember { mutableStateOf(name) }
    var newAbout by remember { mutableStateOf(about) }
    Text(stringResource(R.string.edit_group), Modifier.padding(bottom = 16.dp), style = Type.title)
    Field(newName, { newName = it }, stringResource(R.string.group_name), limit = 60)
    Field(newAbout, { newAbout = it }, stringResource(R.string.about), Modifier.padding(top = 10.dp).heightIn(min = 90.dp), lines = 4, limit = 400)
    Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PlainButton(stringResource(R.string.cancel), Modifier.weight(1f), onClick = onDismiss)
        LightButton(stringResource(R.string.save), Modifier.weight(1f), enabled = newName.isNotBlank()) {
            onDismiss()
            onSave(newName.trim(), newAbout.trim())
        }
    }
}

@Composable
private fun PeoplePicker(visible: Boolean, without: List<String>, onDismiss: () -> Unit, onPick: (List<String>) -> Unit) = Sheet(visible, onDismiss) {
    val choices = rememberChoices(groups = false).filter { it.id !in without }
    var picked by remember { mutableStateOf<List<String>>(emptyList()) }
    Text(stringResource(R.string.add_people), Modifier.padding(start = 24.dp, top = 10.dp, bottom = 8.dp), style = Type.title)
    LazyColumn(Modifier.heightIn(max = 420.dp)) {
        items(choices, key = { it.id }) { choice -> ChoiceLine(choice, choice.id in picked) { picked = if (choice.id in picked) picked - choice.id else picked + choice.id } }
        if (choices.isEmpty()) item { Text(stringResource(R.string.nobody_known), Modifier.padding(24.dp), style = Type.small, color = Yakyn.palette.soft) }
    }
    LightButton(stringResource(R.string.add), Modifier.fillMaxWidth().padding(18.dp), enabled = picked.isNotEmpty()) {
        onDismiss()
        onPick(picked)
    }
}
