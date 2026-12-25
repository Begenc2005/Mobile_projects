package tm.perde.feature.piano

import androidx.compose.ui.graphics.Color
import tm.perde.core.audio.InstrumentId
import tm.perde.core.audio.ReverbSpace
import tm.perde.core.audio.SoundSettings
import tm.perde.core.ui.preferences.PlayerPreferences

/** One tap for a whole sound: up to two instruments, their room and the effects. */
enum class SoundPreset(
    internal val label: Int,
    internal val from: Color,
    internal val to: Color,
    val instrument: InstrumentId,
    val layer: InstrumentId?,
    val sound: SoundSettings,
) {
    Concert(
        R.string.preset_concert, Color(0xFF7A3B12), Color(0xFFC98A2B), InstrumentId.ConcertGrand, null,
        SoundSettings(ReverbSpace.Hall, reverb = 0.32f),
    ),
    Film(
        R.string.preset_film, Color(0xFF14233F), Color(0xFF3F6E9E), InstrumentId.GoldenGrand, InstrumentId.Strings,
        SoundSettings(ReverbSpace.Hall, reverb = 0.46f, bass = 1.5f, layerLevel = 0.5f),
    ),
    Dream(
        R.string.preset_dream, Color(0xFF274060), Color(0xFF63A6A0), InstrumentId.Felt, InstrumentId.WarmPad,
        SoundSettings(ReverbSpace.Cathedral, reverb = 0.42f, shimmer = 0.45f, layerLevel = 0.45f),
    ),
    Cathedral(
        R.string.preset_cathedral, Color(0xFF3A2A1E), Color(0xFFA8794A), InstrumentId.VelvetGrand, InstrumentId.Choir,
        SoundSettings(ReverbSpace.Cathedral, reverb = 0.6f, treble = -1.5f, layerLevel = 0.42f),
    ),
    LoFi(
        R.string.preset_lofi, Color(0xFF4B3240), Color(0xFFB46A55), InstrumentId.Upright, null,
        SoundSettings(ReverbSpace.Room, reverb = 0.25f, chorus = 0.3f, warmth = 0.6f, bass = 2.5f, treble = -6f),
    ),
    Seventies(
        R.string.preset_seventies, Color(0xFF7B2F14), Color(0xFFE08A1E), InstrumentId.ElectricPiano, null,
        SoundSettings(ReverbSpace.Plate, reverb = 0.24f, chorus = 0.25f, warmth = 0.25f, tremolo = 0.55f, tremoloRate = 4.8f),
    ),
    Space(
        R.string.preset_space, Color(0xFF0B1430), Color(0xFF2B5FA8), InstrumentId.DigitalPiano, InstrumentId.WarmPad,
        SoundSettings(
            ReverbSpace.Cathedral, reverb = 0.5f, echo = 0.42f, echoSeconds = 0.5f, shimmer = 0.75f, layerLevel = 0.5f,
        ),
    ),
    Winter(
        R.string.preset_winter, Color(0xFF3B6E8F), Color(0xFFA9D3E3), InstrumentId.Celesta, InstrumentId.Glass,
        SoundSettings(ReverbSpace.Hall, reverb = 0.45f, shimmer = 0.35f, layerLevel = 0.5f),
    ),
    SilkRoad(
        R.string.preset_silk_road, Color(0xFF7A2E1F), Color(0xFFD9A441), InstrumentId.Strumstick, InstrumentId.Zither,
        SoundSettings(ReverbSpace.Hall, reverb = 0.3f, warmth = 0.12f, layerLevel = 0.5f),
    ),
    Island(
        R.string.preset_island, Color(0xFF0F6B62), Color(0xFF7CC26B), InstrumentId.Kalimba, InstrumentId.Marimba,
        SoundSettings(ReverbSpace.Room, reverb = 0.35f, echo = 0.2f, echoSeconds = 0.3f, layerLevel = 0.55f),
    ),
    Campfire(
        R.string.preset_campfire, Color(0xFF5A2A12), Color(0xFFD9692B), InstrumentId.NylonGuitar, InstrumentId.Flute,
        SoundSettings(ReverbSpace.Room, reverb = 0.38f, layerLevel = 0.35f),
    ),
    Baroque(
        R.string.preset_baroque, Color(0xFF54301F), Color(0xFFB98E52), InstrumentId.Harpsichord, InstrumentId.Violin,
        SoundSettings(ReverbSpace.Hall, reverb = 0.36f, layerLevel = 0.4f),
    );

    /** How long notes ring is the player's own and stays as it is. */
    private fun soundFor(current: SoundSettings) = sound.copy(sustain = current.sustain, resonance = current.resonance)

    fun applyTo(p: PlayerPreferences): PlayerPreferences =
        p.copy(instrument = instrument, layer = layer, sound = soundFor(p.sound))

    fun matches(p: PlayerPreferences): Boolean =
        p.instrument == instrument && p.layer == layer && p.sound == soundFor(p.sound)
}
