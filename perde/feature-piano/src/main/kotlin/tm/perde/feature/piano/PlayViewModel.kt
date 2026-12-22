package tm.perde.feature.piano

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import tm.perde.core.audio.AudioState
import tm.perde.core.audio.NoteSink
import tm.perde.core.audio.PianoAudio
import tm.perde.core.midi.NoteNaming
import tm.perde.core.midi.PianoRange
import tm.perde.core.ui.preferences.PreferencesRepository
import tm.perde.core.ui.preferences.TouchCurve
import tm.perde.feature.piano.keyboard.KeyboardGeometry

data class PlayUiState(
    val naming: NoteNaming = NoteNaming.Off,
    val touchCurve: TouchCurve = TouchCurve.Balanced,
    val sustain: Boolean = false,
    /** Leftmost visible white key, 0..51, or null until the player has moved the keyboard. */
    val firstWhite: Int? = null,
    val audio: AudioState = AudioState.Starting,
)

internal const val WHITES_PER_OCTAVE = 7

/** Starts where middle C is easy to reach: at the left edge if narrow, near the center if wide. */
internal fun defaultFirstWhite(visibleWhites: Int): Int =
    KeyboardGeometry.whiteIndexOf(if (visibleWhites < 12) 60 else 48)

@HiltViewModel
class PlayViewModel @Inject constructor(
    private val audio: PianoAudio,
    preferences: PreferencesRepository,
) : ViewModel() {

    private data class Local(val sustain: Boolean = false, val firstWhite: Int? = null)

    private val local = MutableStateFlow(Local())

    val state: StateFlow<PlayUiState> =
        combine(local, preferences.preferences, audio.state) { local, player, audioState ->
            PlayUiState(
                naming = player.naming,
                touchCurve = player.touchCurve,
                sustain = local.sustain,
                firstWhite = local.firstWhite,
                audio = audioState,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlayUiState())

    /** The keyboard plays straight into the engine; notes never pass through UI state. */
    val notes: NoteSink = audio

    init {
        preferences.preferences
            .map { it.a4Hz }
            .distinctUntilChanged()
            .onEach(audio::setTuning)
            .launchIn(viewModelScope)
    }

    fun toggleSustain() {
        val down = !local.value.sustain
        audio.setSustain(down)
        local.update { it.copy(sustain = down) }
    }

    /** Moves by octaves so that a C stays at the left edge where the range allows it. */
    fun shiftOctave(octaves: Int, visibleWhites: Int) {
        val last = PianoRange.WHITE_COUNT - visibleWhites
        local.update {
            val from = (it.firstWhite ?: defaultFirstWhite(visibleWhites)).coerceIn(0, last)
            it.copy(firstWhite = nextFirstWhite(from, octaves).coerceIn(0, last))
        }
    }

    override fun onCleared() {
        audio.setSustain(false)
    }
}

/** The next C in the given direction, counted in octaves. C1 is white key 2. */
internal fun nextFirstWhite(from: Int, octaves: Int): Int {
    val fromC = from - KeyboardGeometry.whiteIndexOf(24)
    // Going up counts from the C at or below, going down from the C at or above.
    val octave = if (octaves > 0) {
        Math.floorDiv(fromC, WHITES_PER_OCTAVE)
    } else {
        -Math.floorDiv(-fromC, WHITES_PER_OCTAVE)
    }
    return (octave + octaves) * WHITES_PER_OCTAVE + KeyboardGeometry.whiteIndexOf(24)
}
