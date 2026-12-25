package tm.perde.feature.learn

import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import tm.perde.core.audio.AudioReport
import tm.perde.core.audio.AudioState
import tm.perde.core.audio.Groove
import tm.perde.core.audio.InstrumentId
import tm.perde.core.audio.Pedal
import tm.perde.core.audio.PianoAudio
import tm.perde.core.audio.PlayerListener
import tm.perde.core.audio.SoundSettings
import tm.perde.core.midi.Song

/** Remembers what it was asked to play and when. */
class FakeAudio : PianoAudio {
    data class Scheduled(val note: Int, val due: Long, val on: Boolean)

    val scheduled = mutableListOf<Scheduled>()
    val listeners = mutableListOf<PlayerListener>()
    var stops = 0

    override val state = MutableStateFlow(AudioState.Running)
    override val loading = MutableStateFlow(1f)
    override val midiDevices = MutableStateFlow(emptyList<String>())
    override var outputLatencyNanos = 0L

    override fun noteOn(note: Int, velocity: Float, eventTimeNanos: Long) =
        listeners.forEach { it.onNoteOn(note, velocity, eventTimeNanos) }

    override fun noteOff(note: Int) = listeners.forEach { it.onNoteOff(note, 0) }
    override fun addListener(listener: PlayerListener) = listeners.plusAssign(listener)
    override fun removeListener(listener: PlayerListener) = listeners.minusAssign(listener)
    override fun scheduleNoteOn(note: Int, velocity: Float, dueNanos: Long) {
        scheduled += Scheduled(note, dueNanos, true)
    }

    override fun scheduleNoteOff(note: Int, dueNanos: Long) {
        scheduled += Scheduled(note, dueNanos, false)
    }

    override fun stopSong() {
        stops++
    }

    override fun resume() = Unit
    override fun pause() = Unit
    override fun setPedal(pedal: Pedal, down: Boolean) = Unit
    override fun allNotesOff() = Unit
    override fun setTuning(a4Hz: Int) = Unit
    override fun setTranspose(semitones: Int) = Unit
    override fun setInstrument(id: InstrumentId) = Unit
    override fun setLayer(id: InstrumentId?) = Unit
    override suspend fun loadSoundFont(file: File): String? = null
    override fun setSound(settings: SoundSettings) = Unit
    override fun setMetronome(bpm: Int, beatsPerBar: Int) = Unit
    override fun metronomeBeat() = -1
    override fun setGroove(groove: Groove, level: Float) = Unit
    override fun barNanos() = 0L
    override fun loudness() = 0f
    override fun schedulePedal(down: Boolean, dueNanos: Long) = Unit
    override suspend fun renderWav(song: Song, file: File) = false
    override suspend fun report(): AudioReport = error("not used")
    override fun resetMeasurements() = Unit
}
