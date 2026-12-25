package tm.perde.feature.piano

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import tm.perde.core.audio.Groove
import tm.perde.core.audio.InstrumentFamily
import tm.perde.core.audio.InstrumentId
import tm.perde.core.audio.Pedal
import tm.perde.core.audio.ReverbSpace
import tm.perde.core.audio.SoundSettings
import tm.perde.core.midi.NoteNaming
import tm.perde.core.midi.OneFingerChord
import tm.perde.core.midi.Scale
import tm.perde.core.midi.pitchName
import tm.perde.core.ui.R as CoreR
import tm.perde.core.ui.components.Chips
import tm.perde.core.ui.components.Choice
import tm.perde.core.ui.components.LabeledSlider
import tm.perde.core.ui.components.OptionRow
import tm.perde.core.ui.components.PanelSection
import tm.perde.core.ui.components.Pill
import tm.perde.core.ui.components.SidePanel
import tm.perde.core.ui.components.Stepper
import tm.perde.core.ui.components.SwitchRow
import tm.perde.core.ui.components.ThemePreview
import tm.perde.core.ui.components.springy
import tm.perde.core.ui.preferences.KeyboardLayout
import tm.perde.core.ui.preferences.PlayerPreferences
import tm.perde.core.ui.theme.LocalPerdeColors
import tm.perde.core.ui.theme.ThemeId
import tm.perde.core.ui.theme.label

internal val InstrumentId.label: Int
    get() = when (this) {
        InstrumentId.ConcertGrand -> R.string.concert_grand
        InstrumentId.GoldenGrand -> R.string.golden_grand
        InstrumentId.VelvetGrand -> R.string.velvet_grand
        InstrumentId.Upright -> R.string.upright
        InstrumentId.Felt -> R.string.felt
        InstrumentId.Saloon -> R.string.saloon
        InstrumentId.ElectricPiano -> R.string.electric_piano
        InstrumentId.DigitalPiano -> R.string.digital_piano
        InstrumentId.Harpsichord -> R.string.harpsichord
        InstrumentId.Celesta -> R.string.celesta
        InstrumentId.JazzOrgan -> R.string.jazz_organ
        InstrumentId.ChurchOrgan -> R.string.church_organ
        InstrumentId.Accordion -> R.string.accordion
        InstrumentId.Strings -> R.string.strings
        InstrumentId.Violin -> R.string.violin
        InstrumentId.Cello -> R.string.cello
        InstrumentId.Pizzicato -> R.string.pizzicato
        InstrumentId.Harp -> R.string.harp
        InstrumentId.NylonGuitar -> R.string.nylon_guitar
        InstrumentId.SteelGuitar -> R.string.steel_guitar
        InstrumentId.Strumstick -> R.string.strumstick
        InstrumentId.Zither -> R.string.zither
        InstrumentId.Dulcimer -> R.string.dulcimer
        InstrumentId.MusicBox -> R.string.music_box
        InstrumentId.Kalimba -> R.string.kalimba
        InstrumentId.Marimba -> R.string.marimba
        InstrumentId.Vibraphone -> R.string.vibraphone
        InstrumentId.Glockenspiel -> R.string.glockenspiel
        InstrumentId.HandChimes -> R.string.hand_chimes
        InstrumentId.Flute -> R.string.flute
        InstrumentId.Clarinet -> R.string.clarinet
        InstrumentId.Horn -> R.string.horn
        InstrumentId.Trumpet -> R.string.trumpet
        InstrumentId.Choir -> R.string.choir
        InstrumentId.WarmPad -> R.string.warm_pad
        InstrumentId.Glass -> R.string.glass
    }

/** One line about where the sound comes from. */
internal val InstrumentId.character: Int
    get() = when (this) {
        InstrumentId.ConcertGrand -> R.string.concert_grand_hint
        InstrumentId.GoldenGrand -> R.string.golden_grand_hint
        InstrumentId.VelvetGrand -> R.string.velvet_grand_hint
        InstrumentId.Upright -> R.string.upright_hint
        InstrumentId.Felt -> R.string.felt_hint
        InstrumentId.Saloon -> R.string.saloon_hint
        InstrumentId.ElectricPiano -> R.string.electric_piano_hint
        InstrumentId.DigitalPiano -> R.string.digital_piano_hint
        InstrumentId.Harpsichord -> R.string.harpsichord_hint
        InstrumentId.Celesta -> R.string.celesta_hint
        InstrumentId.JazzOrgan -> R.string.jazz_organ_hint
        InstrumentId.ChurchOrgan -> R.string.church_organ_hint
        InstrumentId.Accordion -> R.string.accordion_hint
        InstrumentId.Strings -> R.string.strings_hint
        InstrumentId.Violin -> R.string.violin_hint
        InstrumentId.Cello -> R.string.cello_hint
        InstrumentId.Pizzicato -> R.string.pizzicato_hint
        InstrumentId.Harp -> R.string.harp_hint
        InstrumentId.NylonGuitar -> R.string.nylon_guitar_hint
        InstrumentId.SteelGuitar -> R.string.steel_guitar_hint
        InstrumentId.Strumstick -> R.string.strumstick_hint
        InstrumentId.Zither -> R.string.zither_hint
        InstrumentId.Dulcimer -> R.string.dulcimer_hint
        InstrumentId.MusicBox -> R.string.music_box_hint
        InstrumentId.Kalimba -> R.string.kalimba_hint
        InstrumentId.Marimba -> R.string.marimba_hint
        InstrumentId.Vibraphone -> R.string.vibraphone_hint
        InstrumentId.Glockenspiel -> R.string.glockenspiel_hint
        InstrumentId.HandChimes -> R.string.hand_chimes_hint
        InstrumentId.Flute -> R.string.flute_hint
        InstrumentId.Clarinet -> R.string.clarinet_hint
        InstrumentId.Horn -> R.string.horn_hint
        InstrumentId.Trumpet -> R.string.trumpet_hint
        InstrumentId.Choir -> R.string.choir_hint
        InstrumentId.WarmPad -> R.string.warm_pad_hint
        InstrumentId.Glass -> R.string.glass_hint
    }

private val InstrumentFamily.label: Int
    get() = when (this) {
        InstrumentFamily.Pianos -> R.string.family_pianos
        InstrumentFamily.Keys -> R.string.family_keys
        InstrumentFamily.Strings -> R.string.family_strings
        InstrumentFamily.Plucked -> R.string.family_plucked
        InstrumentFamily.Bells -> R.string.family_bells
        InstrumentFamily.Winds -> R.string.family_winds
        InstrumentFamily.Voices -> R.string.family_voices
    }

internal val Pedal.label: Int
    get() = when (this) {
        Pedal.Sustain -> R.string.sustain
        Pedal.Sostenuto -> R.string.sostenuto
        Pedal.Soft -> R.string.soft
    }

@Composable
internal fun PlayPanel(
    panel: Panel?,
    shown: Panel,
    state: PlayUiState,
    actions: PlayActions,
    onClose: () -> Unit,
) {
    val title = when (shown) {
        Panel.Instruments -> R.string.instruments
        Panel.Themes -> R.string.themes
        Panel.Sound -> R.string.sound
        Panel.Keyboard -> R.string.keyboard
        Panel.Rhythm -> R.string.rhythm
        Panel.Helpers -> R.string.helpers
    }
    SidePanel(panel != null, stringResource(title), stringResource(R.string.close), onClose) {
        when (shown) {
            Panel.Instruments -> InstrumentPanel(state, actions)
            Panel.Themes -> ThemesPanel(state.preferences, actions)
            Panel.Sound -> SoundPanel(state.preferences.sound, actions)
            Panel.Keyboard -> KeyboardPanel(state, actions)
            Panel.Rhythm -> RhythmPanel(state, actions)
            Panel.Helpers -> HelpersPanel(state, actions, onClose)
        }
    }
}

@Composable
private fun InstrumentPanel(state: PlayUiState, actions: PlayActions) {
    val preferences = state.preferences
    var second by rememberSaveable { mutableStateOf(false) }
    val chosen = if (second) preferences.layer else preferences.instrument
    var family by rememberSaveable(second) { mutableStateOf((chosen ?: InstrumentId.Strings).family) }

    PanelSection(stringResource(R.string.presets), stringResource(R.string.presets_hint)) {
        PresetRow(preferences, actions)
    }
    PanelSection(stringResource(R.string.own_mix)) {
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoundSlot(
                stringResource(R.string.first_sound),
                stringResource(preferences.instrument.label),
                !second,
                Modifier.weight(1f),
            ) { second = false }
            SoundSlot(
                stringResource(R.string.second_sound),
                stringResource(preferences.layer?.label ?: R.string.none),
                second,
                Modifier.weight(1f),
            ) { second = true }
        }
        AnimatedVisibility(second) {
            Column {
                Text(
                    stringResource(R.string.second_sound_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalPerdeColors.current.textMuted,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (preferences.layer != null) {
                    val sound = preferences.sound
                    LabeledSlider(
                        title = stringResource(R.string.second_level),
                        value = sound.layerLevel,
                        range = 0f..1f,
                        format = { stringResource(R.string.percent, (it * 100).roundToInt()) },
                        onChange = { actions.preview(sound.copy(layerLevel = it)) },
                        onDone = { level -> actions.change { it.copy(sound = it.sound.copy(layerLevel = level)) } },
                    )
                    Pill(stringResource(R.string.remove_second), { actions.change { it.copy(layer = null) } })
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Chips(InstrumentFamily.entries, family, label = { stringResource(it.label) }, onSelect = { family = it })
        Spacer(Modifier.height(8.dp))
        AnimatedContent(
            family,
            transitionSpec = {
                val way = if (targetState > initialState) 1 else -1
                (slideInHorizontally { way * it / 4 } + fadeIn() togetherWith slideOutHorizontally { -way * it / 4 } + fadeOut())
                    .using(SizeTransform(clip = false))
            },
            label = "family",
        ) { shown ->
            Column(Modifier.selectableGroup()) {
                for (id in InstrumentId.entries.filter { it.family == shown }) {
                    OptionRow(
                        title = stringResource(id.label),
                        hint = stringResource(id.character),
                        selected = id == chosen,
                        onSelect = {
                            actions.change {
                                when {
                                    second -> it.copy(layer = id.takeIf { new -> new != it.instrument })
                                    else -> it.copy(instrument = id, layer = it.layer.takeIf { old -> old != id })
                                }
                            }
                        },
                    )
                }
            }
        }
    }
    PanelSection(stringResource(R.string.own_sound), stringResource(R.string.own_sound_hint)) {
        Pill(stringResource(R.string.open_soundfont), actions.pickSoundFont, icon = CoreR.drawable.ic_import)
    }
}

/** One of the two places an instrument can be put in. */
@Composable
private fun SoundSlot(title: String, name: String, selected: Boolean, modifier: Modifier, onSelect: () -> Unit) {
    val colors = LocalPerdeColors.current
    val edge by animateColorAsState(if (selected) colors.accent else colors.panelLine, label = "slot")
    Surface(
        modifier = modifier.selectable(selected, role = Role.Tab, onClick = onSelect),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) colors.accent.copy(alpha = 0.14f) else Color.Transparent,
        contentColor = colors.text,
        border = BorderStroke(if (selected) 2.dp else 1.dp, edge),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = colors.textMuted, maxLines = 1)
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PresetRow(preferences: PlayerPreferences, actions: PlayActions) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (preset in SoundPreset.entries) {
            val on = preset.matches(preferences)
            val source = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .springy(source)
                    .size(width = 146.dp, height = 100.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(listOf(preset.from, preset.to)))
                    .drawBehind { glow(preset) }
                    .then(if (on) Modifier.border(2.5.dp, Color.White, RoundedCornerShape(14.dp)) else Modifier)
                    .selectable(on, source, LocalIndication.current, role = Role.RadioButton) {
                        actions.change { preset.applyTo(it) }
                    }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                contentAlignment = Alignment.BottomStart,
            ) {
                Column {
                    Text(
                        stringResource(preset.label),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        listOfNotNull(preset.instrument, preset.layer).map { stringResource(it.label) }.joinToString(" + "),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, lineHeight = 15.sp),
                        color = Color.White.copy(alpha = 0.88f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Sound waves that run over the card, more of them the wider its room. */
private fun DrawScope.glow(preset: SoundPreset) {
    val waves = 2 + preset.sound.space.ordinal
    for (i in 0 until waves) {
        val path = Path()
        val base = size.height * (0.16f + 0.10f * i)
        for (x in 0..24) {
            val t = x / 24f
            val y = base + sin(t * 9f + i * 1.3f + preset.ordinal) * size.height * 0.09f * sin(t * PI.toFloat())
            if (x == 0) path.moveTo(0f, y) else path.lineTo(t * size.width, y)
        }
        drawPath(path, Color.White.copy(alpha = 0.34f - 0.05f * i), style = Stroke(1.4.dp.toPx()))
    }
}

@Composable
private fun ThemesPanel(preferences: PlayerPreferences, actions: PlayActions) {
    for (id in ThemeId.entries) {
        ThemePreview(
            id,
            stringResource(id.label),
            selected = id == preferences.theme,
            onSelect = { actions.change { it.copy(theme = id) } },
            modifier = Modifier.padding(top = 10.dp),
            moving = !preferences.reduceMotion,
        )
    }
}

@Composable
private fun SoundPanel(sound: SoundSettings, actions: PlayActions) {
    fun save(next: SoundSettings) = actions.change { it.copy(sound = next) }

    @Composable
    fun amount(title: Int, value: Float, with: (Float) -> SoundSettings) = LabeledSlider(
        title = stringResource(title),
        value = value,
        range = 0f..1f,
        format = { stringResource(R.string.percent, (it * 100).roundToInt()) },
        onChange = { actions.preview(with(it)) },
        onDone = { save(with(it)) },
    )

    @Composable
    fun band(title: Int, value: Float, with: (Float) -> SoundSettings) = LabeledSlider(
        title = stringResource(title),
        value = value,
        range = -12f..12f,
        format = { stringResource(R.string.decibels, it.roundToInt()) },
        onChange = { actions.preview(with(it)) },
        onDone = { save(with(it)) },
    )

    PanelSection(stringResource(R.string.sustain), stringResource(R.string.sustain_level_hint)) {
        amount(R.string.sustain_level, sound.sustain) { sound.copy(sustain = it) }
        amount(R.string.resonance, sound.resonance) { sound.copy(resonance = it) }
    }
    PanelSection(stringResource(R.string.room)) {
        Choice(
            ReverbSpace.entries,
            sound.space,
            label = {
                stringResource(
                    when (it) {
                        ReverbSpace.Room -> R.string.space_room
                        ReverbSpace.Hall -> R.string.space_hall
                        ReverbSpace.Cathedral -> R.string.space_cathedral
                        ReverbSpace.Plate -> R.string.space_plate
                    },
                )
            },
            onSelect = { save(sound.copy(space = it)) },
        )
        amount(R.string.reverb, sound.reverb) { sound.copy(reverb = it) }
    }
    PanelSection(stringResource(R.string.effects)) {
        amount(R.string.chorus, sound.chorus) { sound.copy(chorus = it) }
        amount(R.string.shimmer, sound.shimmer) { sound.copy(shimmer = it) }
        amount(R.string.warmth, sound.warmth) { sound.copy(warmth = it) }
        amount(R.string.tremolo, sound.tremolo) { sound.copy(tremolo = it) }
        if (sound.tremolo > 0f) {
            LabeledSlider(
                title = stringResource(R.string.tremolo_rate),
                value = sound.tremoloRate,
                range = 0.5f..10f,
                format = { stringResource(R.string.per_second, it) },
                onChange = { actions.preview(sound.copy(tremoloRate = it)) },
                onDone = { save(sound.copy(tremoloRate = it)) },
            )
        }
        amount(R.string.echo, sound.echo) { sound.copy(echo = it) }
        LabeledSlider(
            title = stringResource(R.string.echo_time),
            value = sound.echoSeconds,
            range = 0.1f..1f,
            format = { stringResource(R.string.seconds, it) },
            onChange = { },
            onDone = { save(sound.copy(echoSeconds = it)) },
        )
    }
    PanelSection(stringResource(R.string.equalizer)) {
        band(R.string.bass, sound.bass) { sound.copy(bass = it) }
        band(R.string.mid, sound.mid) { sound.copy(mid = it) }
        band(R.string.treble, sound.treble) { sound.copy(treble = it) }
    }
    Spacer(Modifier.height(12.dp))
    Pill(stringResource(R.string.reset_sound), { save(SoundSettings(layerLevel = sound.layerLevel)) })
}

@Composable
private fun KeyboardPanel(state: PlayUiState, actions: PlayActions) {
    val preferences = state.preferences
    PanelSection(stringResource(R.string.layout)) {
        Choice(
            KeyboardLayout.entries,
            preferences.layout,
            label = {
                stringResource(
                    when (it) {
                        KeyboardLayout.Single -> R.string.layout_single
                        KeyboardLayout.Double -> R.string.layout_double
                        KeyboardLayout.Duet -> R.string.layout_duet
                    },
                )
            },
            onSelect = { next -> actions.change { it.copy(layout = next) } },
        )
        Text(
            stringResource(R.string.layout_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = LocalPerdeColors.current.textMuted,
        )
    }
    PanelSection(stringResource(R.string.key_labels)) {
        Choice(
            NoteNaming.entries,
            preferences.naming,
            label = {
                stringResource(
                    when (it) {
                        NoteNaming.Solfege -> R.string.naming_solfege
                        NoteNaming.Letters -> R.string.naming_letters
                        NoteNaming.Off -> R.string.naming_off
                    },
                )
            },
            onSelect = { next -> actions.change { it.copy(naming = next) } },
        )
    }
    PanelSection(stringResource(R.string.transpose)) {
        Stepper(
            value = if (preferences.transpose == 0) "0" else stringResource(R.string.semitones, preferences.transpose),
            onMinus = { actions.change { it.copy(transpose = (it.transpose - 1).coerceAtLeast(-12)) } },
            onPlus = { actions.change { it.copy(transpose = (it.transpose + 1).coerceAtMost(12)) } },
            minus = CoreR.drawable.ic_minus,
            plus = CoreR.drawable.ic_plus,
            minusLabel = stringResource(R.string.lower),
            plusLabel = stringResource(R.string.higher),
        )
    }
    PanelSection(stringResource(R.string.pedals)) {
        for (pedal in Pedal.entries) {
            SwitchRow(
                stringResource(pedal.label),
                pedal in state.pedals,
                { actions.setPedal(pedal, it) },
                hint = stringResource(
                    when (pedal) {
                        Pedal.Sustain -> R.string.sustain_hint
                        Pedal.Sostenuto -> R.string.sostenuto_hint
                        Pedal.Soft -> R.string.soft_hint
                    },
                ),
            )
        }
    }
    SwitchRow(
        stringResource(R.string.vibrate),
        preferences.vibrate,
        { on -> actions.change { it.copy(vibrate = on) } },
        hint = stringResource(R.string.vibrate_hint),
    )
    PanelSection(stringResource(R.string.midi_keyboard)) {
        Text(
            if (state.midiDevices.isEmpty()) {
                stringResource(R.string.midi_none)
            } else {
                stringResource(R.string.midi_connected, state.midiDevices.joinToString())
            },
            style = MaterialTheme.typography.bodyMedium,
            color = LocalPerdeColors.current.textMuted,
        )
    }
}

@Composable
private fun RhythmPanel(state: PlayUiState, actions: PlayActions) {
    val preferences = state.preferences
    val taps = remember { mutableStateListOf<Long>() }
    Spacer(Modifier.height(8.dp))
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Pill(
            stringResource(if (state.metronome) R.string.stop else R.string.start),
            actions.toggleMetronome,
            icon = if (state.metronome) CoreR.drawable.ic_stop else CoreR.drawable.ic_play,
            strong = true,
        )
        Pill(
            stringResource(R.string.tap_tempo),
            {
                val now = System.nanoTime()
                if (taps.isNotEmpty() && now - taps.last() > 2_000_000_000) taps.clear()
                taps += now
                if (taps.size > 5) taps.removeAt(0)
                if (taps.size >= 2) {
                    val beat = (taps.last() - taps.first()) / (taps.size - 1)
                    val bpm = (60e9 / beat).roundToInt().coerceIn(30, 260)
                    actions.change { it.copy(bpm = bpm) }
                }
            },
        )
    }
    LabeledSlider(
        title = stringResource(R.string.tempo),
        value = preferences.bpm.toFloat(),
        range = 30f..260f,
        format = { stringResource(R.string.bpm, it.roundToInt()) },
        onChange = { },
        onDone = { bpm -> actions.change { it.copy(bpm = bpm.roundToInt()) } },
    )
    PanelSection(stringResource(R.string.groove), stringResource(R.string.groove_hint)) {
        Chips(
            Groove.entries,
            preferences.groove,
            label = { stringResource(it.label) },
            onSelect = { groove ->
                actions.change { it.copy(groove = groove) }
                if (!state.metronome) actions.toggleMetronome()
            },
        )
    }
    LabeledSlider(
        title = stringResource(R.string.rhythm_level),
        value = preferences.drumLevel,
        range = 0f..1f,
        format = { stringResource(R.string.percent, (it * 100).roundToInt()) },
        onChange = { },
        onDone = { level -> actions.change { it.copy(drumLevel = level) } },
    )
    if (preferences.groove == Groove.Click) {
        PanelSection(stringResource(R.string.beats_per_bar)) {
            Choice(
                (1..7).toList(),
                preferences.beatsPerBar,
                label = { it.toString() },
                onSelect = { beats -> actions.change { it.copy(beatsPerBar = beats) } },
            )
        }
    }
}

private val Groove.label: Int
    get() = when (this) {
        Groove.Click -> R.string.groove_click
        Groove.Pop -> R.string.groove_pop
        Groove.Rock -> R.string.groove_rock
        Groove.Ballad -> R.string.groove_ballad
        Groove.Disco -> R.string.groove_disco
        Groove.HipHop -> R.string.groove_hiphop
        Groove.Funk -> R.string.groove_funk
        Groove.Shuffle -> R.string.groove_shuffle
        Groove.Swing -> R.string.groove_swing
        Groove.Bossa -> R.string.groove_bossa
        Groove.Reggae -> R.string.groove_reggae
        Groove.Waltz -> R.string.groove_waltz
        Groove.SixEight -> R.string.groove_six_eight
        Groove.Maqsum -> R.string.groove_maqsum
        Groove.NineEight -> R.string.groove_nine_eight
    }

private val Scale.label: Int
    get() = when (this) {
        Scale.Major -> R.string.scale_major
        Scale.Minor -> R.string.scale_minor
        Scale.HarmonicMinor -> R.string.scale_harmonic_minor
        Scale.MajorPentatonic -> R.string.scale_major_pentatonic
        Scale.MinorPentatonic -> R.string.scale_minor_pentatonic
        Scale.Blues -> R.string.scale_blues
        Scale.Dorian -> R.string.scale_dorian
        Scale.Mixolydian -> R.string.scale_mixolydian
        Scale.Hijaz -> R.string.scale_hijaz
    }

private val OneFingerChord.label: Int
    get() = when (this) {
        OneFingerChord.Fitting -> R.string.chord_fitting
        OneFingerChord.Major -> R.string.chord_major
        OneFingerChord.Minor -> R.string.chord_minor
        OneFingerChord.Seventh -> R.string.chord_seventh
        OneFingerChord.MajorSeventh -> R.string.chord_major_seventh
        OneFingerChord.MinorSeventh -> R.string.chord_minor_seventh
        OneFingerChord.Fourth -> R.string.chord_fourth
        OneFingerChord.Diminished -> R.string.chord_diminished
        OneFingerChord.Octave -> R.string.chord_octave
    }

/** Things that make playing easier or fuller. */
@Composable
private fun HelpersPanel(state: PlayUiState, actions: PlayActions, onClose: () -> Unit) {
    val preferences = state.preferences
    PanelSection(stringResource(R.string.looper), stringResource(R.string.looper_hint)) {
        Pill(
            stringResource(if (state.loop == null) R.string.loop_open else R.string.loop_off),
            {
                actions.openLooper(state.loop == null)
                if (state.loop == null) onClose()
            },
            icon = CoreR.drawable.ic_loop,
            strong = state.loop == null,
        )
    }
    PanelSection(stringResource(R.string.scale), stringResource(R.string.scale_hint)) {
        Chips(
            listOf(null) + Scale.entries,
            preferences.scale,
            label = { stringResource(it?.label ?: R.string.none) },
            onSelect = { scale -> actions.change { it.copy(scale = scale) } },
        )
        if (preferences.scale != null) {
            Text(
                stringResource(R.string.scale_root),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
            )
            val naming = if (preferences.naming == NoteNaming.Off) NoteNaming.Letters else preferences.naming
            Chips(
                (0..11).toList(),
                preferences.scaleRoot,
                label = { pitchName(it, naming) },
                onSelect = { root -> actions.change { it.copy(scaleRoot = root) } },
                minWidth = 52.dp,
            )
            SwitchRow(
                stringResource(R.string.scale_only),
                preferences.scaleOnly,
                { on -> actions.change { it.copy(scaleOnly = on) } },
                hint = stringResource(R.string.scale_only_hint),
            )
            Pill(stringResource(R.string.hear_scale), actions.hearScale, icon = CoreR.drawable.ic_play)
        }
    }
    PanelSection(stringResource(R.string.one_finger), stringResource(R.string.one_finger_hint)) {
        Chips(
            listOf(null) + OneFingerChord.entries,
            preferences.chord,
            label = { stringResource(it?.label ?: R.string.off) },
            onSelect = { chord -> actions.change { it.copy(chord = chord) } },
        )
    }
    Spacer(Modifier.height(16.dp))
}
