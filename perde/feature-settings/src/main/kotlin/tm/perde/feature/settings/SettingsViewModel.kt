package tm.perde.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tm.perde.core.audio.AudioReport
import tm.perde.core.audio.PianoAudio
import tm.perde.core.midi.NoteNaming
import tm.perde.core.ui.preferences.PlayerPreferences
import tm.perde.core.ui.preferences.PreferencesRepository
import tm.perde.core.ui.preferences.TouchCurve

data class SettingsUiState(
    val preferences: PlayerPreferences = PlayerPreferences(),
    val report: AudioReport? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val audio: PianoAudio,
    private val repository: PreferencesRepository,
) : ViewModel() {

    /** Polled only while the screen is visible. */
    private val reports = flow {
        while (true) {
            emit(audio.report())
            delay(REPORT_INTERVAL_MS)
        }
    }

    val state: StateFlow<SettingsUiState> =
        combine(repository.preferences, reports, ::SettingsUiState)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), SettingsUiState())

    fun setNaming(value: NoteNaming) {
        viewModelScope.launch { repository.setNaming(value) }
    }

    fun setTouchCurve(value: TouchCurve) {
        viewModelScope.launch { repository.setTouchCurve(value) }
    }

    /** Heard immediately by the next note; the Play screen restores it after a restart. */
    fun setA4(value: Int) {
        audio.setTuning(value)
        viewModelScope.launch { repository.setA4(value) }
    }

    fun playReferenceTone() {
        audio.noteOn(REFERENCE_NOTE, velocity = 0.6f, eventTimeNanos = 0)
        viewModelScope.launch {
            delay(REFERENCE_MS)
            audio.noteOff(REFERENCE_NOTE)
        }
    }

    fun resetMeasurements() = audio.resetMeasurements()

    private companion object {
        const val REPORT_INTERVAL_MS = 1_000L
        const val REFERENCE_NOTE = 69 // A4
        const val REFERENCE_MS = 1_500L
    }
}
