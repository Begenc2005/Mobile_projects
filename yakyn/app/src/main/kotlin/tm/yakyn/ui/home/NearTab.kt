package tm.yakyn.ui.home

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import java.net.InetAddress
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tm.yakyn.LocalGraph
import tm.yakyn.R
import tm.yakyn.core.Presence
import tm.yakyn.data.Visibility
import tm.yakyn.ui.Go
import tm.yakyn.ui.Section
import tm.yakyn.ui.parts.ActionTile
import tm.yakyn.ui.parts.Avatar
import tm.yakyn.ui.parts.Dialog
import tm.yakyn.ui.parts.Emptiness
import tm.yakyn.ui.parts.Field
import tm.yakyn.ui.parts.Glyph
import tm.yakyn.ui.parts.IconButton
import tm.yakyn.ui.parts.LightButton
import tm.yakyn.ui.parts.LocalOverlays
import tm.yakyn.ui.parts.PlainButton
import tm.yakyn.ui.parts.Sheet
import tm.yakyn.ui.parts.pressable
import tm.yakyn.ui.theme.Light
import tm.yakyn.ui.theme.Motion
import tm.yakyn.ui.theme.Shapes
import tm.yakyn.ui.theme.Type
import tm.yakyn.ui.theme.Yakyn

/** Everybody who is on the same network right now, gathered around oneself. */
@Composable
internal fun NearTab(go: Go) {
    val graph = LocalGraph.current
    val context = LocalContext.current
    val present by graph.present.collectAsState()
    val prefs by graph.settings.state.collectAsState()
    val lanes by graph.messenger.mesh.lanes.collectAsState()
    val vpn by graph.lan.vpn.collectAsState()
    val contacts by remember { graph.database.peers().watchAll().map { all -> all.filter { it.contact }.map { it.id }.toSet() } }
        .collectAsState(emptySet())
    // The ones we talk to stand closest.
    val people = present.values.sortedWith(compareBy({ it.id !in contacts }, { it.id }))
    var chosen by remember { mutableStateOf<Presence?>(null) }
    var asking by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = homePadding()) {
        item("title") {
            HomeTitle(stringResource(R.string.tab_near)) {
                IconButton(R.drawable.ph_plugs_connected, stringResource(R.string.connect_by_address)) { asking = true }
            }
        }
        if (prefs.visibility == Visibility.Contacts) item("hidden") {
            Hint(R.drawable.ph_eye_slash, stringResource(R.string.hidden_hint)) { go.settings(Section.Privacy) }
        }
        if (vpn) item("vpn") { Hint(R.drawable.ph_warning_circle, stringResource(R.string.vpn_hint)) }
        item("field") { Surroundings(people) { chosen = it } }
        if (people.isEmpty()) {
            item("empty") {
                if (lanes.isEmpty()) {
                    Emptiness(R.drawable.ph_wifi_slash, stringResource(R.string.no_network), stringResource(R.string.no_network_text)) {
                        LightButton(stringResource(R.string.open_wifi_settings), icon = R.drawable.ph_wifi_high) {
                            runCatching { context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
                        }
                    }
                } else {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.nobody_near), style = Type.heading)
                        Text(stringResource(R.string.nobody_near_text), style = Type.small, color = Yakyn.palette.soft, textAlign = TextAlign.Center)
                    }
                }
            }
        } else {
            item("count") {
                Text(
                    pluralStringResource(R.plurals.people_near, people.size, people.size),
                    Modifier.padding(start = 22.dp, top = 14.dp, bottom = 6.dp), style = Type.heading,
                )
            }
            items(people.sortedBy { it.profile.name.lowercase() }, key = { it.id }) { person ->
                PersonLine(person, Modifier.animateItem(), go) { chosen = person }
            }
        }
    }
    val person = chosen
    Sheet(person != null, { chosen = null }) { person?.let { PersonCard(it, go) { chosen = null } } }
    AddressDialog(asking) { asking = false }
}

@Composable
private fun Hint(icon: Int, text: String, onClick: (() -> Unit)? = null) = Row(
    Modifier.padding(horizontal = 18.dp, vertical = 5.dp).fillMaxWidth().clip(Shapes.field).background(Yakyn.palette.well)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 14.dp, vertical = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Glyph(icon, Yakyn.light.text(), size = 21.dp)
    Text(text, Modifier.weight(1f), style = Type.small, color = Yakyn.palette.soft)
    if (onClick != null) Glyph(R.drawable.ph_caret_right, Yakyn.palette.faint, size = 17.dp)
}

/** A circle of people around oneself: how far out, how many, and how big they are drawn. */
private class Ring(val reach: Float, val room: Int, val size: Dp)

/** A few people get one roomy circle. The more there are, the closer they stand. */
private fun rings(people: Int): List<Ring> = when {
    people <= 6 -> listOf(Ring(0.82f, 6, 64.dp))
    people <= 14 -> listOf(Ring(0.51f, 5, 52.dp), Ring(0.95f, 9, 50.dp))
    else -> listOf(Ring(0.45f, 5, 44.dp), Ring(0.74f, 8, 42.dp), Ring(1.02f, 11, 42.dp))
}

/** Where somebody stands: which ring, and at which angle. */
private class Spot(val person: Presence, val ring: Int, val angle: Float, val phase: Float)

private fun arrange(people: List<Presence>, rings: List<Ring>): List<Spot> {
    val spots = ArrayList<Spot>()
    var taken = 0
    rings.forEachIndexed { index, ring ->
        val here = people.drop(taken).take(ring.room)
        taken += here.size
        here.forEachIndexed { place, person ->
            val chance = (person.id.hashCode() and 0xffff) / 65536f
            // A bit of disorder, so it looks like people and not like a clock.
            val angle = (place + 0.22f * (chance - 0.5f)) / here.size + index * 0.09f - 0.19f
            spots += Spot(person, index, angle, chance)
        }
    }
    return spots
}

/**
 * Oneself in the middle, the others around. The rings can be turned with a finger, and a wave runs
 * outwards again and again, just like the beacons do on the network.
 */
@Composable
private fun Surroundings(people: List<Presence>, onChoose: (Presence) -> Unit) {
    val graph = LocalGraph.current
    val prefs by graph.settings.state.collectAsState()
    val light = Yakyn.light
    val palette = Yakyn.palette
    val rings = remember(people.size) { rings(people.size) }
    val spots = remember(people, rings) { arrange(people, rings) }
    val scope = rememberCoroutineScope()
    val turn = remember { Animatable(0f) }
    val clock = rememberInfiniteTransition(label = "time")
    val time = clock.animateFloat(0f, 1f, infiniteRepeatable(tween(4_200, easing = LinearEasing)), label = "wave")
    val sway = clock.animateFloat(0f, 1f, infiniteRepeatable(tween(9_000, easing = LinearEasing), RepeatMode.Restart), label = "sway")
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(396.dp).draggable(
            rememberDraggableState { by -> scope.launch { turn.snapTo(turn.value + by) } },
            Orientation.Horizontal,
            onDragStopped = { velocity -> scope.launch { turn.animateDecay(velocity, exponentialDecay(1.1f)) } },
        ),
        contentAlignment = Alignment.Center,
    ) {
        val density = LocalDensity.current
        // Room for the pictures of the outermost people and their names.
        val reach = with(density) { minOf(maxWidth.toPx() / 2 - 42.dp.toPx(), (maxHeight.toPx() / 2 - 48.dp.toPx()) / FLAT) }
        val radii = rings.map { it.reach * reach }
        Box(
            Modifier.fillMaxSize().drawBehind {
                fun ring(radius: Float, alpha: Float, width: Float) {
                    val box = Size(radius * 2, radius * 2 * FLAT)
                    translate(center.x - box.width / 2, center.y - box.height / 2) {
                        drawPath(Shapes.octagon(box), light.core, alpha = alpha, style = Stroke(width))
                    }
                }
                radii.forEachIndexed { index, radius -> ring(radius, (if (palette.dark) 0.15f else 0.34f) - index * 0.035f, 1.dp.toPx()) }
                for (wave in 0..1) {
                    val at = (time.value + wave * 0.5f) % 1f
                    ring(reach * (0.2f + 1.1f * at), (1f - at) * (1f - at) * 0.55f, (3f - 2f * at).dp.toPx())
                }
            },
        )
        for (spot in spots) key(spot.person.id) {
            val radius = radii[spot.ring]
            val size = rings[spot.ring].size
            val born = remember { Animatable(0f) }
            LaunchedEffect(Unit) { born.animateTo(1f, Motion.lively()) }
            Box(
                Modifier.offset {
                    val angle = (spot.angle + turn.value / (reach * 6f) * (1f - spot.ring * 0.22f)) * 2 * PI.toFloat()
                    val drift = sin((sway.value + spot.phase) * 2 * PI.toFloat()) * 5.dp.toPx()
                    IntOffset((cos(angle) * radius).roundToInt(), (sin(angle) * radius * FLAT + drift + 10.dp.toPx()).roundToInt())
                }.graphicsLayer {
                    scaleX = born.value
                    scaleY = born.value
                    alpha = born.value.coerceIn(0f, 1f)
                },
            ) {
                val source = remember { MutableInteractionSource() }
                Column(
                    Modifier.width(92.dp).pressable(source).clickable(source, null, role = Role.Button) { onChoose(spot.person) }
                        .semantics { contentDescription = spot.person.profile.name },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Avatar(spot.person.profile.name, spot.person.profile.avatar, spot.person.profile.accent, size, lit = true)
                    Text(spot.person.profile.name.substringBefore(' '), style = Type.tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        val me = prefs.profile
        Avatar(me?.name.orEmpty(), me?.avatar, me?.accent ?: 0, if (people.size > 6) 66.dp else 88.dp, lit = true)
    }
}

/** The rings are a little flat, as if seen from above at an angle. */
private const val FLAT = 0.92f

@Composable
private fun PersonLine(person: Presence, modifier: Modifier, go: Go, onClick: () -> Unit) = Row(
    modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 18.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val card = person.profile
    Avatar(card.name, card.avatar, card.accent, 54.dp, lit = true)
    Column(Modifier.weight(1f)) {
        Text(card.name, style = Type.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val more = card.title.ifEmpty { card.about }.ifEmpty { card.place }
        if (more.isNotEmpty()) Text(more, style = Type.small, color = Yakyn.palette.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    IconButton(R.drawable.ph_phone, stringResource(R.string.voice_call), tint = Yakyn.palette.soft) { go.call(person.id, false) }
    IconButton(R.drawable.ph_chat_teardrop_dots, stringResource(R.string.write_message), tint = Yakyn.light.text()) { go.chat(person.id) }
}

/** A first look at somebody, before opening the whole profile. */
@Composable
fun ColumnScope.PersonCard(person: Presence, go: Go, close: () -> Unit) {
    val card = person.profile
    Row(
        Modifier.fillMaxWidth().clickable(null, null) {
            close()
            go.person(person.id)
        }.padding(start = 24.dp, end = 20.dp, top = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(card.name, card.avatar, card.accent, 86.dp, lit = true)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(card.name, style = Type.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (card.title.isNotEmpty()) Text(card.title, style = Type.small, color = Light.of(card.accent).text())
            if (card.place.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(R.drawable.ph_map_pin, Yakyn.palette.faint, size = 15.dp)
                Text(card.place, style = Type.small, color = Yakyn.palette.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Glyph(R.drawable.ph_caret_right, Yakyn.palette.faint, size = 18.dp)
    }
    if (card.about.isNotEmpty()) {
        Text(card.about, Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp), style = Type.body, maxLines = 5, overflow = TextOverflow.Ellipsis)
    }
    Row(Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ActionTile(R.drawable.ph_chat_teardrop_dots, stringResource(R.string.message), Modifier.weight(1f), light = Light.of(card.accent)) {
            close()
            go.chat(person.id)
        }
        ActionTile(R.drawable.ph_phone, stringResource(R.string.call), Modifier.weight(1f)) {
            close()
            go.call(person.id, false)
        }
        ActionTile(R.drawable.ph_video_camera, stringResource(R.string.video), Modifier.weight(1f)) {
            close()
            go.call(person.id, true)
        }
    }
}

/** For networks that keep the phones from finding each other, like some guest networks. */
@Composable
private fun AddressDialog(visible: Boolean, onDismiss: () -> Unit) {
    val graph = LocalGraph.current
    val overlays = LocalOverlays.current
    val scope = rememberCoroutineScope()
    val lanes by graph.messenger.mesh.lanes.collectAsState()
    var text by remember { mutableStateOf("") }
    val searching = stringResource(R.string.knocking)
    Dialog(visible, onDismiss) {
        Text(stringResource(R.string.connect_by_address), style = Type.title)
        Text(stringResource(R.string.connect_by_address_text), Modifier.padding(top = 8.dp, bottom = 16.dp), style = Type.small, color = Yakyn.palette.soft)
        val own = lanes.joinToString(", ") { it.address.hostAddress.orEmpty() }
        if (own.isNotEmpty()) Text(stringResource(R.string.your_address, own), Modifier.padding(bottom = 12.dp), style = Type.label, color = Yakyn.light.text())
        Field(text, { text = it.trim() }, "192.168.1.20", keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal), limit = 15)
        val valid = Regex("(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})").matchEntire(text)?.groupValues?.drop(1)?.all { it.toInt() < 256 } == true
        Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PlainButton(stringResource(R.string.cancel), Modifier.weight(1f), onClick = onDismiss)
            LightButton(stringResource(R.string.connect), Modifier.weight(1f), enabled = valid) {
                onDismiss()
                overlays.tell(searching, R.drawable.ph_broadcast)
                scope.launch {
                    withContext(Dispatchers.IO) { graph.messenger.knock(InetAddress.getByName(text)) }
                }
            }
        }
    }
}
