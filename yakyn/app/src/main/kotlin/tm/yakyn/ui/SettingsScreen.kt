package tm.yakyn.ui

import android.annotation.SuppressLint
import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.LocaleList
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tm.yakyn.BuildConfig
import tm.yakyn.LocalGraph
import tm.yakyn.R
import tm.yakyn.data.Appearance
import tm.yakyn.data.Prefs
import tm.yakyn.service.NearService
import tm.yakyn.ui.home.VisibilityChoice
import tm.yakyn.ui.parts.Avatar
import tm.yakyn.ui.parts.Emptiness
import tm.yakyn.ui.parts.Glyph
import tm.yakyn.ui.parts.Line
import tm.yakyn.ui.parts.Panel
import tm.yakyn.ui.parts.PlainButton
import tm.yakyn.ui.parts.SectionTitle
import tm.yakyn.ui.parts.ToggleLine
import tm.yakyn.ui.parts.weave
import tm.yakyn.ui.people.LightPicker
import tm.yakyn.ui.people.Page
import tm.yakyn.ui.people.SmallNote
import tm.yakyn.ui.theme.Palette
import tm.yakyn.ui.theme.Shapes
import tm.yakyn.ui.theme.Type
import tm.yakyn.ui.theme.Yakyn

@Composable
fun SettingsScreen(section: Section, go: Go) = when (section) {
    Section.Privacy -> Privacy(go)
    Section.Blocked -> Blocked(go)
    Section.Appearance -> Looks(go)
    Section.Notifications -> Reachability(go)
    Section.Network -> Network(go)
    Section.About -> About(go)
}

@Composable
private fun rememberUpdate(): ((Prefs) -> Prefs) -> Unit {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    return { change -> scope.launch { graph.settings.update(change) } }
}

@Composable
private fun Privacy(go: Go) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val prefs by graph.settings.state.collectAsState()
    val update = rememberUpdate()
    Page(stringResource(R.string.privacy), go::back) {
        Column(Modifier.padding(horizontal = 18.dp)) {
            SectionTitle(stringResource(R.string.who_sees_me))
            VisibilityChoice(prefs.visibility) { scope.launch { graph.messenger.setVisibility(it) } }
            SmallNote(stringResource(R.string.visibility_note), Modifier.padding(top = 4.dp))
            SectionTitle(stringResource(R.string.what_others_learn))
            Panel {
                ToggleLine(stringResource(R.string.read_receipts), prefs.readReceipts, R.drawable.ph_checks, stringResource(R.string.read_receipts_text)) { on -> update { it.copy(readReceipts = on) } }
                ToggleLine(stringResource(R.string.typing_setting), prefs.typing, R.drawable.ph_keyboard, stringResource(R.string.typing_setting_text)) { on -> update { it.copy(typing = on) } }
            }
            Panel(Modifier.padding(top = 14.dp)) {
                Line(stringResource(R.string.blocked_people), icon = R.drawable.ph_prohibit, end = { Glyph(R.drawable.ph_caret_right, Yakyn.palette.faint, size = 17.dp) }) { go.settings(Section.Blocked) }
            }
            SectionTitle(stringResource(R.string.encryption))
            Panel { Line(stringResource(R.string.encryption_title), icon = R.drawable.ph_shield_check, iconTint = Yakyn.palette.leaf, text = stringResource(R.string.encryption_text)) }
        }
    }
}

@Composable
private fun Blocked(go: Go) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val blocked by remember { graph.database.peers().watchBlocked() }.collectAsState(null)
    Page(stringResource(R.string.blocked_people), go::back) {
        val people = blocked ?: return@Page
        if (people.isEmpty()) {
            Emptiness(R.drawable.ph_hand_waving, stringResource(R.string.nobody_blocked), stringResource(R.string.nobody_blocked_text), Modifier.padding(top = 60.dp))
        } else {
            Panel(Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
                for (person in people) Row(
                    Modifier.fillMaxWidth().clickable { go.person(person.id) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(person.name, person.avatar, person.accent, 48.dp)
                    Text(person.name, Modifier.weight(1f), style = Type.name)
                    PlainButton(stringResource(R.string.unblock)) { scope.launch { graph.messenger.unblock(person.id) } }
                }
            }
            SmallNote(stringResource(R.string.block_text))
        }
    }
}

@Composable
private fun Looks(go: Go) {
    val graph = LocalGraph.current
    val prefs by graph.settings.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val update = rememberUpdate()
    Page(stringResource(R.string.appearance), go::back) {
        Column(Modifier.padding(horizontal = 18.dp)) {
            SectionTitle(stringResource(R.string.brightness))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((option, name) in listOf(Appearance.System to R.string.appearance_system, Appearance.Light to R.string.appearance_light, Appearance.Dark to R.string.appearance_dark)) {
                    Sample(option, stringResource(name), option == prefs.appearance, Modifier.weight(1f)) { update { it.copy(appearance = option) } }
                }
            }
            SectionTitle(stringResource(R.string.your_light))
            LightPicker(prefs.profile?.accent ?: 0) { accent -> prefs.profile?.let { card -> scope.launch { graph.messenger.setProfile(card.copy(accent = accent)) } } }
            SmallNote(stringResource(R.string.your_light_text), Modifier.padding(top = 6.dp))
            SectionTitle(stringResource(R.string.chat_background))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((index, name) in listOf(R.string.background_glow, R.string.background_weave).withIndex()) {
                    val chosen = prefs.wallpaper == index
                    Box(
                        Modifier.weight(1f).height(96.dp).clip(Shapes.card).background(Yakyn.palette.surface).then(if (index == 1) Modifier.weave() else Modifier)
                            .border(if (chosen) 2.dp else 1.dp, if (chosen) Yakyn.light.deep else Yakyn.palette.line, Shapes.card)
                            .clickable { update { it.copy(wallpaper = index) } }.semantics {
                                role = Role.RadioButton
                                selected = chosen
                            },
                        contentAlignment = Alignment.Center,
                    ) { Text(stringResource(name), style = Type.label) }
                }
            }
            SectionTitle(stringResource(R.string.text_size))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (scale in listOf(0.9f, 1f, 1.12f, 1.25f)) {
                    val chosen = kotlin.math.abs(prefs.textScale - scale) < 0.02f
                    Box(
                        Modifier.weight(1f).height(62.dp).clip(Shapes.card).background(if (chosen) Yakyn.light.core else Yakyn.palette.well)
                            .clickable { update { it.copy(textScale = scale) } }.semantics {
                                role = Role.RadioButton
                                selected = chosen
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        // Shown in its own size, whatever is chosen right now.
                        val size = Type.heading.fontSize * scale / prefs.textScale
                        Text("Aa", style = Type.heading.copy(fontSize = size), color = if (chosen) Yakyn.light.on else Yakyn.palette.ink)
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= 33) {
                SectionTitle(stringResource(R.string.language))
                val locales = context.getSystemService(LocaleManager::class.java)
                var tag by remember { mutableStateOf(locales.applicationLocales.toLanguageTags().take(2)) }
                Panel {
                    for ((value, name) in listOf("" to stringResource(R.string.appearance_system), "tr" to "Türkçe", "en" to "English")) {
                        Line(name, end = { if (tag == value) Glyph(R.drawable.ph_check, Yakyn.light.text(), size = 21.dp) }) {
                            tag = value
                            locales.applicationLocales = if (value.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(value)
                        }
                    }
                }
            }
        }
    }
}

/** A tiny chat in the colours of an option. */
@Composable
private fun Sample(option: Appearance, name: String, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) = Column(
    modifier.clip(Shapes.card).clickable(onClick = onClick).semantics {
        role = Role.RadioButton
        selected = chosen
    },
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    @Composable
    fun Half(palette: Palette, modifier: Modifier) = Column(modifier.background(palette.sky).padding(9.dp), verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Bottom)) {
        val shape = RoundedCornerShape(7.dp)
        Box(Modifier.fillMaxWidth(0.75f).height(15.dp).background(palette.surface, shape))
        Box(Modifier.fillMaxWidth(0.55f).height(15.dp).background(palette.surface, shape))
        Box(Modifier.align(Alignment.End).fillMaxWidth(0.7f).height(19.dp).background(Yakyn.light.brush, shape))
    }
    Row(Modifier.fillMaxWidth().height(112.dp).clip(Shapes.card).border(if (chosen) 2.dp else 1.dp, if (chosen) Yakyn.light.deep else Yakyn.palette.line, Shapes.card)) {
        if (option != Appearance.Dark) Half(Palette.Morning, Modifier.weight(1f).fillMaxSize())
        if (option != Appearance.Light) Half(Palette.Dusk, Modifier.weight(1f).fillMaxSize())
    }
    Text(name, Modifier.padding(bottom = 6.dp), style = Type.label, color = if (chosen) Yakyn.light.text() else Yakyn.palette.soft)
}

fun Context.mayStayAwake(): Boolean = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

/** Asks Android not to put the app to sleep. Without this, messages only arrive while the phone is in use. */
@SuppressLint("BatteryLife")
fun Context.askToStayAwake() {
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:$packageName".toUri())
    runCatching { startActivity(direct) }.onFailure { runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }
}

@Composable
private fun Reachability(go: Go) {
    val graph = LocalGraph.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by graph.settings.state.collectAsState()
    val update = rememberUpdate()
    var awake by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        awake = context.mayStayAwake()
        onPauseOrDispose {}
    }
    Page(stringResource(R.string.notifications), go::back) {
        Column(Modifier.padding(horizontal = 18.dp)) {
            SectionTitle(stringResource(R.string.reachable))
            Panel {
                ToggleLine(stringResource(R.string.stay_reachable), prefs.background, R.drawable.ph_broadcast, stringResource(R.string.stay_reachable_text)) { on ->
                    scope.launch {
                        graph.settings.update { it.copy(background = on) }
                        NearService.refresh(context)
                    }
                }
                if (prefs.background) {
                    if (awake) {
                        Line(stringResource(R.string.battery_ok), icon = R.drawable.ph_battery_charging, iconTint = Yakyn.palette.leaf, text = stringResource(R.string.battery_ok_text))
                    } else {
                        Line(stringResource(R.string.battery_ask), icon = R.drawable.ph_battery_charging, iconTint = Yakyn.light.text(), color = Yakyn.light.text(), text = stringResource(R.string.battery_ask_text)) { context.askToStayAwake() }
                    }
                }
            }
            SectionTitle(stringResource(R.string.notifications))
            Panel {
                ToggleLine(stringResource(R.string.show_notifications), prefs.notifications, R.drawable.ph_bell) { on -> update { it.copy(notifications = on) } }
                ToggleLine(stringResource(R.string.show_previews), prefs.previews, R.drawable.ph_eye, stringResource(R.string.show_previews_text)) { on -> update { it.copy(previews = on) } }
                Line(stringResource(R.string.sounds), icon = R.drawable.ph_speaker_high, text = stringResource(R.string.sounds_text), end = { Glyph(R.drawable.ph_caret_right, Yakyn.palette.faint, size = 17.dp) }) {
                    runCatching { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }
                }
            }
        }
    }
}

@Composable
private fun Network(go: Go) {
    val graph = LocalGraph.current
    val lanes by graph.messenger.mesh.lanes.collectAsState()
    val present by graph.present.collectAsState()
    val vpn by graph.lan.vpn.collectAsState()
    val prefs by graph.settings.state.collectAsState()
    var used by remember { mutableLongStateOf(0L) }
    val context = LocalContext.current
    val update = rememberUpdate()
    LaunchedEffect(Unit) { used = withContext(Dispatchers.IO) { graph.blobs.totalSize() } }
    Page(stringResource(R.string.network), go::back) {
        Column(Modifier.padding(horizontal = 18.dp)) {
            SectionTitle(stringResource(R.string.this_phone))
            Panel {
                if (lanes.isEmpty()) Line(stringResource(R.string.no_network), icon = R.drawable.ph_wifi_slash, text = stringResource(R.string.no_network_text))
                for (lane in lanes) Line(lane.address.hostAddress.orEmpty(), icon = R.drawable.ph_wifi_high, text = lane.network.name)
                if (vpn) Line(stringResource(R.string.vpn_on), icon = R.drawable.ph_warning_circle, iconTint = Yakyn.palette.danger, text = stringResource(R.string.vpn_hint))
            }
            if (present.isNotEmpty()) {
                SectionTitle(stringResource(R.string.connected_people))
                Panel {
                    for (person in present.values.sortedBy { it.profile.name }) {
                        val delay by (graph.messenger.mesh.link(person.id)?.roundTrip ?: remember { kotlinx.coroutines.flow.MutableStateFlow(-1) }).collectAsState()
                        Line(
                            person.profile.name, icon = R.drawable.ph_user, text = person.address.hostAddress,
                            end = { Text(if (delay >= 0) stringResource(R.string.milliseconds, delay) else if (person.linked) "" else stringResource(R.string.seen_only), style = Type.small, color = Yakyn.palette.soft) },
                        ) { go.person(person.id) }
                    }
                }
            }
            if (prefs.doors.isNotEmpty()) {
                SectionTitle(stringResource(R.string.added_addresses))
                Panel {
                    for (door in prefs.doors) Line(door, icon = R.drawable.ph_plugs_connected, end = { Glyph(R.drawable.ph_x, Yakyn.palette.faint, size = 18.dp, description = stringResource(R.string.remove)) }) {
                        update { it.copy(doors = it.doors - door) }
                    }
                }
            }
            SectionTitle(stringResource(R.string.storage))
            Panel { Line(context.size(used), icon = R.drawable.ph_hard_drives, text = stringResource(R.string.storage_text)) }
            SmallNote(stringResource(R.string.network_note))
        }
    }
}

@Composable
private fun About(go: Go) {
    Page(stringResource(R.string.about_app), go::back) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            androidx.compose.foundation.Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(180.dp))
            Text(stringResource(R.string.app_name), style = Type.hero)
            Text(stringResource(R.string.version, BuildConfig.VERSION_NAME), style = Type.small, color = Yakyn.palette.soft)
            Text(stringResource(R.string.about_text), Modifier.padding(vertical = 20.dp, horizontal = 8.dp), style = Type.body, color = Yakyn.palette.soft, textAlign = TextAlign.Center)
            Panel {
                Line("Wix Madefor", icon = R.drawable.ph_text_aa, text = "SIL Open Font License 1.1")
                Line("Phosphor Icons", icon = R.drawable.ph_palette, text = "MIT")
                Line("WebRTC", icon = R.drawable.ph_video_camera, text = "BSD 3-Clause")
                Line("Haze, Coil, AndroidX", icon = R.drawable.ph_info, text = "Apache License 2.0")
            }
        }
    }

}
