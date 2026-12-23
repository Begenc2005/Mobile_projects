package tm.yakyn.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tm.yakyn.BuildConfig
import tm.yakyn.LocalGraph
import tm.yakyn.R
import tm.yakyn.core.ProfileCard
import tm.yakyn.data.Appearance
import tm.yakyn.data.Visibility
import tm.yakyn.ui.Go
import tm.yakyn.ui.Section
import tm.yakyn.ui.parts.Avatar
import tm.yakyn.ui.parts.Cover
import tm.yakyn.ui.parts.Glyph
import tm.yakyn.ui.parts.Line
import tm.yakyn.ui.parts.Panel
import tm.yakyn.ui.parts.PlainButton
import tm.yakyn.ui.people.pulledUp
import tm.yakyn.ui.theme.Shapes
import tm.yakyn.ui.theme.Type
import tm.yakyn.ui.theme.Yakyn
import tm.yakyn.ui.theme.lifted

@Composable
internal fun MeTab(go: Go) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val prefs by graph.settings.state.collectAsState()
    val blocked by remember { graph.database.peers().watchBlocked() }.collectAsState(emptyList())
    val lanes by graph.messenger.mesh.lanes.collectAsState()
    val card = prefs.profile ?: ProfileCard("")
    LazyColumn(Modifier.fillMaxSize(), contentPadding = homePadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item("me") { ProfileHero(card) { go.editProfile() } }
        item("visibility") {
            Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.who_sees_me), Modifier.padding(start = 6.dp, top = 6.dp), style = Type.heading)
                VisibilityChoice(prefs.visibility) { scope.launch { graph.messenger.setVisibility(it) } }
            }
        }
        item("settings") {
            Panel(Modifier.padding(horizontal = 18.dp)) {
                Line(stringResource(R.string.privacy), icon = R.drawable.ph_lock_key, text = stringResource(R.string.privacy_text)) { go.settings(Section.Privacy) }
                Line(
                    stringResource(R.string.blocked_people), icon = R.drawable.ph_prohibit,
                    text = if (blocked.isEmpty()) stringResource(R.string.nobody_blocked) else blocked.joinToString(", ") { it.name },
                ) { go.settings(Section.Blocked) }
                Line(
                    stringResource(R.string.appearance), icon = R.drawable.ph_palette,
                    text = stringResource(
                        when (prefs.appearance) {
                            Appearance.System -> R.string.appearance_system
                            Appearance.Light -> R.string.appearance_light
                            Appearance.Dark -> R.string.appearance_dark
                        },
                    ),
                ) { go.settings(Section.Appearance) }
                Line(
                    stringResource(R.string.notifications), icon = R.drawable.ph_bell,
                    text = stringResource(if (prefs.background) R.string.reachable_always else R.string.reachable_open),
                ) { go.settings(Section.Notifications) }
                Line(
                    stringResource(R.string.network), icon = R.drawable.ph_wifi_high,
                    text = lanes.firstOrNull()?.address?.hostAddress ?: stringResource(R.string.no_network),
                ) { go.settings(Section.Network) }
                Line(stringResource(R.string.about_app), icon = R.drawable.ph_info, text = stringResource(R.string.version, BuildConfig.VERSION_NAME)) {
                    go.settings(Section.About)
                }
            }
        }
    }
}

@Composable
private fun ProfileHero(card: ProfileCard, onEdit: () -> Unit) = Box(Modifier.padding(horizontal = 18.dp)) {
    Column(
        Modifier.fillMaxWidth().lifted(Shapes.panel, 14.dp, 0.7f, hollow = true).clip(Shapes.panel)
            .background(Yakyn.palette.surface.copy(alpha = if (Yakyn.palette.dark) 0.82f else 0.9f)),
    ) {
        Cover(card.cover, card.accent, Modifier.fillMaxWidth().height(128.dp))
        Column(Modifier.pulledUp(44.dp).padding(start = 20.dp, end = 20.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Avatar(card.name, card.avatar, card.accent, 98.dp, Modifier.weight(1f, fill = false), lit = true)
                Box(Modifier.weight(1f))
                PlainButton(stringResource(R.string.edit), icon = R.drawable.ph_pencil_simple, onClick = onEdit)
            }
            Text(card.name, Modifier.padding(top = 8.dp), style = Type.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (card.title.isNotEmpty()) Text(card.title, style = Type.name, color = Yakyn.light.text())
            Text(
                card.about.ifEmpty { stringResource(R.string.about_empty) }, Modifier.padding(top = 4.dp),
                style = Type.body, color = if (card.about.isEmpty()) Yakyn.palette.faint else Yakyn.palette.soft,
            )
        }
    }
}

/** The most important setting, so it is not hidden behind a menu. */
@Composable
fun VisibilityChoice(value: Visibility, onChange: (Visibility) -> Unit) = Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    for (option in Visibility.entries) {
        val chosen = option == value
        val everyone = option == Visibility.Everyone
        val palette = Yakyn.palette
        val light = Yakyn.light
        Column(
            Modifier.weight(1f).fillMaxHeight().lifted(Shapes.card, 8.dp, 0.5f, hollow = true).clip(Shapes.card)
                .background(palette.surface.copy(alpha = if (palette.dark) 0.78f else 0.86f))
                .border(if (chosen) 2.dp else 1.dp, if (chosen) light.deep else palette.line, Shapes.card)
                .clickable { onChange(option) }.semantics {
                    role = Role.RadioButton
                    selected = chosen
                }.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Glyph(if (everyone) R.drawable.ph_eye else R.drawable.ph_eye_slash, if (chosen) light.text() else palette.soft)
                if (chosen) Glyph(R.drawable.ph_check_circle_fill, light.deep, size = 22.dp)
            }
            Text(stringResource(if (everyone) R.string.visible_everyone else R.string.visible_contacts), style = Type.name)
            Text(stringResource(if (everyone) R.string.visible_everyone_text else R.string.visible_contacts_text), style = Type.small, color = palette.soft)
        }
    }
}
