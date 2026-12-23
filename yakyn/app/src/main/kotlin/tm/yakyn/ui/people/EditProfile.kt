package tm.yakyn.ui.people

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tm.yakyn.LocalGraph
import tm.yakyn.R
import tm.yakyn.core.ProfileCard
import tm.yakyn.core.Wire
import tm.yakyn.ui.Go
import tm.yakyn.ui.parts.Avatar
import tm.yakyn.ui.parts.Cover
import tm.yakyn.ui.parts.Field
import tm.yakyn.ui.parts.Glyph
import tm.yakyn.ui.parts.LightButton
import tm.yakyn.ui.parts.LocalOverlays
import tm.yakyn.ui.parts.PlainButton
import tm.yakyn.ui.parts.SectionTitle
import tm.yakyn.ui.parts.Sheet
import tm.yakyn.ui.parts.pictureGlass
import tm.yakyn.ui.parts.pressable
import tm.yakyn.ui.theme.Light
import tm.yakyn.ui.theme.Motion
import tm.yakyn.ui.theme.Shapes
import tm.yakyn.ui.theme.Yakyn
import tm.yakyn.ui.theme.glowing
import tm.yakyn.ui.theme.lifted

@Composable
fun EditProfileScreen(go: Go) {
    val graph = LocalGraph.current
    val overlays = LocalOverlays.current
    val scope = rememberCoroutineScope()
    val stored = remember { graph.settings.current.profile ?: ProfileCard("") }
    var text by rememberSaveable { mutableStateOf(Wire.json.encodeToString(ProfileCard.serializer(), stored)) }
    val card = remember(text) { Wire.json.decodeFromString(ProfileCard.serializer(), text) }
    fun change(new: ProfileCard) { text = Wire.json.encodeToString(ProfileCard.serializer(), new) }
    val latest = androidx.compose.runtime.rememberUpdatedState(card)
    val pickAvatar = rememberAvatarPicker { change(latest.value.copy(avatar = it)) }
    val pickCover = rememberCoverPicker { change(latest.value.copy(cover = it)) }
    var picture by remember { mutableStateOf<Boolean?>(null) }
    val saved = stringResource(R.string.saved)
    Page(
        stringResource(R.string.edit_profile), go::back,
        bottom = {
            LightButton(stringResource(R.string.save), Modifier.fillMaxWidth(), enabled = card.name.isNotBlank(), light = Light.of(card.accent)) {
                scope.launch {
                    graph.messenger.setProfile(
                        card.copy(name = card.name.trim(), title = card.title.trim(), about = card.about.trim(), place = card.place.trim(), phone = card.phone.trim(), email = card.email.trim(), link = card.link.trim()),
                    )
                    overlays.tell(saved, R.drawable.ph_check)
                    go.back()
                }
            }
        },
    ) {
        Column(Modifier.padding(horizontal = 18.dp)) {
            Box(Modifier.fillMaxWidth().height(196.dp)) {
                Box(Modifier.fillMaxWidth().height(148.dp).lifted(Shapes.panel, 10.dp, 0.6f).clip(Shapes.panel).clickable { if (card.cover == null) pickCover() else picture = false }) {
                    Cover(card.cover, card.accent, Modifier.fillMaxWidth().height(148.dp))
                    Badge(Modifier.align(Alignment.TopEnd).padding(12.dp), stringResource(R.string.change_cover))
                }
                Box(Modifier.align(Alignment.BottomCenter).clickable(null, null) { if (card.avatar == null) pickAvatar() else picture = true }) {
                    Avatar(card.name, card.avatar, card.accent, 118.dp, lit = true)
                    Badge(Modifier.align(Alignment.BottomEnd), stringResource(R.string.change_photo))
                }
            }
            SectionTitle(stringResource(R.string.your_light))
            LightPicker(card.accent) { change(card.copy(accent = it)) }
            SectionTitle(stringResource(R.string.about_you))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val words = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
                Field(card.name, { change(card.copy(name = it)) }, stringResource(R.string.name), icon = R.drawable.ph_user, limit = 60, keyboard = words)
                Field(card.title, { change(card.copy(title = it)) }, stringResource(R.string.job_title), icon = R.drawable.ph_briefcase, limit = 80, keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                Field(card.about, { change(card.copy(about = it)) }, stringResource(R.string.about), icon = R.drawable.ph_smiley, lines = 6, limit = 600, keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            }
            SectionTitle(stringResource(R.string.contact))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Field(card.place, { change(card.copy(place = it)) }, stringResource(R.string.place_hint), icon = R.drawable.ph_map_pin, limit = 80)
                Field(card.phone, { change(card.copy(phone = it)) }, stringResource(R.string.phone), icon = R.drawable.ph_phone, limit = 40, keyboard = KeyboardOptions(keyboardType = KeyboardType.Phone))
                Field(card.email, { change(card.copy(email = it)) }, stringResource(R.string.email), icon = R.drawable.ph_envelope_simple, limit = 80, keyboard = KeyboardOptions(keyboardType = KeyboardType.Email))
                Field(card.link, { change(card.copy(link = it)) }, stringResource(R.string.website), icon = R.drawable.ph_link, limit = 200, keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri))
            }
            SmallNote(stringResource(R.string.profile_visible_to))
        }
    }
    val avatar = picture
    Sheet(avatar != null, { picture = null }) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LightButton(stringResource(R.string.choose_photo), Modifier.fillMaxWidth(), icon = R.drawable.ph_image) {
                picture = null
                if (avatar == true) pickAvatar() else pickCover()
            }
            PlainButton(stringResource(R.string.remove_photo), Modifier.fillMaxWidth(), icon = R.drawable.ph_trash, color = Yakyn.palette.danger) {
                picture = null
                change(if (avatar == true) card.copy(avatar = null) else card.copy(cover = null))
            }
        }
    }
}

@Composable
private fun Badge(modifier: Modifier, description: String) = Box(modifier.size(36.dp).background(pictureGlass, Shapes.person), contentAlignment = Alignment.Center) {
    Glyph(R.drawable.ph_camera_fill, Color.White, size = 18.dp, description = description)
}

/** The colour that glows around one's picture and fills one's messages. */
@Composable
fun LightPicker(value: Int, onChange: (Int) -> Unit) = Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
    val names = stringArrayResource(R.array.lights)
    Light.all.forEachIndexed { index, light ->
        val chosen = index == value
        val lit by animateFloatAsState(if (chosen) 1f else 0f, Motion.lively(), label = "lit")
        val source = remember { MutableInteractionSource() }
        Box(
            Modifier.size(50.dp).pressable(source, 0.85f).glowing(Shapes.person, light, 18.dp, 0.75f * lit.coerceIn(0f, 1f))
                .border(2.5.dp, light.core.copy(alpha = lit.coerceIn(0f, 1f)), Shapes.person).padding((5 * lit).coerceAtLeast(0f).dp)
                .background(light.brush, Shapes.person).clickable(source, null) { onChange(index) }
                .semantics {
                    role = Role.RadioButton
                    selected = chosen
                    contentDescription = names.getOrElse(index) { "" }
                },
        )
    }
}
