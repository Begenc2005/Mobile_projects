package tm.perde.core.audio

import android.content.Context
import android.media.AudioManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Singleton
internal class OboePianoAudio @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : PianoAudio {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Opening and closing a stream can block for tens of milliseconds, and must not overlap. */
    private val control = Dispatchers.IO.limitedParallelism(1)

    private val _state = MutableStateFlow(AudioState.Stopped)
    override val state: StateFlow<AudioState> = _state.asStateFlow()

    private val focus = AudioFocus(
        context = context,
        onGranted = { if (resumed) openStream() },
        onLost = {
            closeStream(AudioState.Interrupted)
        },
        onDuck = { duck -> NativePiano.masterGain(if (duck) DUCKED_GAIN else 1f) },
        onBecomingNoisy = { NativePiano.allNotesOff() },
    )
    private var resumed = false
    private var streamJob: Job? = null

    override fun resume() {
        resumed = true
        if (focus.acquire()) openStream() else _state.value = AudioState.Interrupted
    }

    override fun pause() {
        resumed = false
        focus.release()
        closeStream(AudioState.Stopped)
    }

    private fun openStream() {
        if (streamJob?.isActive == true) return
        _state.value = AudioState.Starting
        streamJob = scope.launch {
            withContext(control) { applyDeviceDefaults() }
            while (isActive) {
                // tune() also reopens a stream that was lost to a device change.
                val running = withContext(control) {
                    if (_state.value == AudioState.Running) {
                        NativePiano.tune()
                        isStreamOpen()
                    } else {
                        NativePiano.start()
                    }
                }
                _state.value = if (running) AudioState.Running else AudioState.Unavailable
                delay(TUNE_INTERVAL_MS)
            }
        }
    }

    private fun closeStream(next: AudioState) {
        streamJob?.cancel()
        streamJob = null
        _state.value = next
        NativePiano.allNotesOff()
        scope.launch(control) {
            delay(FADE_OUT_MS) // let the notes fade instead of cutting them off
            if (_state.value == next) NativePiano.stop()
        }
    }

    private fun isStreamOpen(): Boolean {
        val values = DoubleArray(NativePiano.REPORT_SIZE)
        NativePiano.report(values)
        return values[0] > 0.5
    }

    private fun applyDeviceDefaults() {
        val manager = context.getSystemService(AudioManager::class.java)
        NativePiano.setDeviceDefaults(
            sampleRate = manager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
                ?.toIntOrNull() ?: 0,
            framesPerBurst = manager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)
                ?.toIntOrNull() ?: 0,
        )
    }

    override fun noteOn(note: Int, velocity: Float, eventTimeNanos: Long) {
        // Touching a key is a request to play, so take back a focus that was lost for good.
        if (resumed && !focus.held) resume()
        if (_state.value == AudioState.Running) NativePiano.noteOn(note, velocity, eventTimeNanos)
    }

    override fun noteOff(note: Int) {
        if (_state.value == AudioState.Running) NativePiano.noteOff(note)
    }

    override fun setSustain(down: Boolean) = NativePiano.sustain(down)

    override fun allNotesOff() = NativePiano.allNotesOff()

    override fun setTuning(a4Hz: Int) = NativePiano.tuning(a4Hz.toFloat())

    override fun resetMeasurements() = NativePiano.resetStats()

    override suspend fun report(): AudioReport = withContext(control) {
        val v = DoubleArray(NativePiano.REPORT_SIZE)
        NativePiano.report(v)
        AudioReport(
            running = v[0] > 0.5,
            exclusive = v[1] > 0.5,
            lowLatency = v[2] > 0.5,
            aaudio = v[3] > 0.5,
            sampleRate = v[4].toInt(),
            framesPerBurst = v[5].toInt(),
            bufferFrames = v[6].toInt(),
            underruns = v[7].toInt(),
            restarts = v[8].toInt(),
            outputLatencyMs = v[9].takeIf { it >= 0.0 },
            peakLoad = v[10],
            activeVoices = v[11].toInt(),
            droppedEvents = v[12].toLong(),
            measuredNotes = v[13].toLong(),
            averageInputDelayMs = v[14],
            maxInputDelayMs = v[15],
        )
    }

    private companion object {
        const val TUNE_INTERVAL_MS = 500L
        const val FADE_OUT_MS = 40L
        const val DUCKED_GAIN = 0.25f
    }
}
