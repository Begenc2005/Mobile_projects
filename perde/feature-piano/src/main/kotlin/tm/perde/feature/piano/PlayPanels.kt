package tm.perde.feature.piano

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import tm.perde.core.audio.InstrumentId
import tm.perde.core.audio.Pedal
import tm.perde.core.audio.ReverbSpace
import tm.perde.core.audio.SoundSettings
import tm.perde.core.midi.NoteNaming
import tm.perde.core.ui.R as CoreR
import tm.perde.core.ui.components.Choice
import tm.perde.core.ui.components.LabeledSlider
import tm.perde.core.ui.components.OptionRow
import tm.perde.core.ui.components.PanelSection
import tm.perde.core.ui.components.Pill
import tm.perde.core.ui.components.SidePanel
import tm.perde.core.ui.components.Stepper
import tm.perde.core.ui.components.SwitchRow
import tm.perde.core.ui.components.ThemePreview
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
        InstrumentId.Harpsichord -> R.string.harpsichord
        InstrumentId.JazzOrgan -> R.string.jazz_organ
        InstrumentId.ChurchOrgan -> R.string.church_organ
        InstrumentId.Strings -> R.string.strings
        InstrumentId.Choir -> R.string.choir
        InstrumentId.WarmPad -> R.string.warm_pad
        InstrumentId.MusicBox -> R.string.music_box
        InstrumentId.Vibraphone -> R.string.vibraphone
    }

/** One line about each acoustic piano; the other instruments speak for themselves. */
internal val InstrumentId.character: Int?
    get() = when (this) {
        InstrumentId.ConcertGrand -> R.string.concert_grand_hint
        InstrumentId.GoldenGrand -> R.string.golden_grand_hint
        InstrumentId.VelvetGrand -> R.string.velvet_grand_hint
        InstrumentId.Upright -> R.string.upright_hint
        InstrumentId.Felt -> R.string.felt_hint
        InstrumentId.Saloon -> R.string.saloon_hint
        else -> null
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
        Panel.Metronome -> R.string.metronome
    }
    SidePanel(panel != null, stringResource(title), stringResource(R.string.close), onClose) {
        when (shown) {
            Panel.Instruments -> InstrumentPanel(state, actions)
            Panel.Themes -> ThemesPanel(state.preferences, actions)
            Panel.Sound -> SoundPanel(state.preferences.sound, actions)
            Panel.Keyboard -> KeyboardPanel(state, actions)
            Panel.Metronome -> MetronomePanel(state, actions)
        }
    }
}

@Composable
private fun InstrumentPanel(state: PlayUiState, actions: PlayActions) {
    @Composable
    fun options(ids: List<InstrumentId>) {
        for (id in ids) {
            OptionRow(
                title = stringResource(id.label),
                hint = id.character?.let { stringResource(it) },
                selected = id == state.preferences.instrument,
                onSelect = { actions.change { it.copy(instrument = id) } },
            )
        }
    }
    PanelSection(stringResource(R.string.pianos)) { options(InstrumentId.entries.filter { it.character != null }) }
    PanelSection(stringResource(R.string.other_sounds)) { options(InstrumentId.entries.filter { it.character == null }) }
    PanelSection(stringResource(R.string.own_sound), stringResource(R.string.own_sound_hint)) {
        Pill(stringResource(R.string.open_soundfont), actions.pickSoundFont, icon = CoreR.drawable.ic_import)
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
    Pill(stringResource(R.string.reset_sound), { save(SoundSettings()) })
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
private fun MetronomePanel(state: PlayUiState, actions: PlayActions) {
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
    PanelSection(stringResource(R.string.beats_per_bar)) {
        Choice(
            (1..7).toList(),
            preferences.beatsPerBar,
            label = { it.toString() },
            onSelect = { beats -> actions.change { it.copy(beatsPerBar = beats) } },
        )
    }
}
