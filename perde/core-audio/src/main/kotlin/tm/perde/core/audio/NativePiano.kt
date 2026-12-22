package tm.perde.core.audio

/**
 * JNI surface of the C++ engine.
 *
 * Everything that plays goes through a single-producer queue, so [noteOn], [noteOff], [sustain],
 * [allNotesOff], [tuning] and [masterGain] must all be called from the main thread. The stream
 * functions may block and belong on a background thread.
 */
internal object NativePiano {
    const val REPORT_SIZE = 16

    init {
        System.loadLibrary("perde_audio")
    }

    external fun setDeviceDefaults(sampleRate: Int, framesPerBurst: Int)
    external fun start(): Boolean
    external fun stop()
    external fun tune()

    external fun noteOn(note: Int, velocity: Float, timeNanos: Long)
    external fun noteOff(note: Int)
    external fun sustain(down: Boolean)
    external fun allNotesOff()
    external fun tuning(a4Hz: Float)
    external fun masterGain(gain: Float)

    external fun resetStats()

    /**
     * Fills [out] with: running, exclusive, lowLatency, aaudio, sampleRate, framesPerBurst,
     * bufferFrames, underruns, restarts, outputLatencyMs, peakLoad, activeVoices, droppedEvents,
     * measuredNotes, averageInputDelayMs, maxInputDelayMs.
     */
    external fun report(out: DoubleArray)
}
