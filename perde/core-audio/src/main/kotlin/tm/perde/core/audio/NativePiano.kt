package tm.perde.core.audio

import android.content.res.AssetManager

/**
 * JNI surface of the C++ engine.
 *
 * Everything that plays goes through single-producer queues: [post] belongs to the main thread and
 * [postMidi] to the MIDI thread. The stream, loading and rendering functions block and belong on
 * background threads.
 */
internal object NativePiano {
    const val REPORT_SIZE = 16

    // Order of perde::EventType.
    const val NOTE_ON = 0
    const val NOTE_OFF = 1
    const val SUSTAIN = 2
    const val SOSTENUTO = 3
    const val SOFT = 4
    const val ALL_NOTES_OFF = 5
    const val STOP_CHANNEL = 6
    const val TUNING = 7
    const val MASTER_GAIN = 8
    const val CHANNEL_GAIN = 9
    const val REVERB_SPACE = 10
    const val REVERB_AMOUNT = 11
    const val CHORUS_AMOUNT = 12
    const val ECHO_AMOUNT = 13
    const val ECHO_TIME = 14
    const val EQ_BAND = 15
    const val METRONOME = 16
    const val SUSTAIN_LEVEL = 17
    const val RESONANCE_AMOUNT = 18
    const val GROOVE = 19
    const val DRUM_LEVEL = 20
    const val LAYER_LEVEL = 21
    const val WARMTH = 22
    const val TREMOLO = 23
    const val TREMOLO_RATE = 24
    const val SHIMMER = 25

    const val PLAYER = 0
    const val SONG = 1

    init {
        System.loadLibrary("perde_audio")
    }

    external fun setDeviceDefaults(sampleRate: Int, framesPerBurst: Int)
    external fun start(): Boolean
    external fun stop()
    external fun tune()

    external fun post(type: Int, note: Int, value: Float, channel: Int, timeNanos: Long, dueNanos: Long)
    external fun postMidi(type: Int, note: Int, value: Float, timeNanos: Long)

    /** Both return null on success and a reason otherwise. */
    external fun loadAsset(assets: AssetManager, path: String, gain: Float, layer: Boolean): String?
    external fun loadFile(path: String, gain: Float): String?
    external fun loadProgress(): Float
    external fun clearLayer()

    /** Before the first [start]: the drums can only be exchanged while nothing sounds. */
    external fun loadDrums(assets: AssetManager, path: String)

    external fun renderWav(
        path: String,
        settingTypes: IntArray,
        settingNotes: IntArray,
        settingValues: FloatArray,
        settingTimes: LongArray,
        types: IntArray,
        notes: IntArray,
        values: FloatArray,
        times: LongArray,
    ): Boolean

    external fun loudness(): Float
    external fun metronomeBeat(): Int
    external fun barNanos(): Long
    external fun resetStats()

    /**
     * Fills [out] with: running, exclusive, lowLatency, aaudio, sampleRate, framesPerBurst,
     * bufferFrames, underruns, restarts, outputLatencyMs, peakLoad, activeVoices, droppedEvents,
     * measuredNotes, averageInputDelayMs, maxInputDelayMs.
     */
    external fun report(out: DoubleArray)
}
