package tm.perde.core.midi

/** Receives notes as they are played. */
interface NoteSink {
    /** [eventTimeNanos] is the CLOCK_MONOTONIC time of the touch or key press, or 0 if unknown. */
    fun noteOn(note: Int, velocity: Float, eventTimeNanos: Long)
    fun noteOff(note: Int)
}
