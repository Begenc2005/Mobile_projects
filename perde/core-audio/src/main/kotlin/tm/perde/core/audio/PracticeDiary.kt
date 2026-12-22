package tm.perde.core.audio

import java.util.Calendar
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import tm.perde.core.midi.library.MusicLibrary

/**
 * Notes down how long the player really plays. Only what comes from the player's own fingers
 * counts, and a break longer than [PAUSE] is a break. Main thread only.
 */
class PracticeClock(private val save: (seconds: Long) -> Unit) : PlayerListener {
    private var last = 0L
    private var unsaved = 0L

    override fun onNoteOn(note: Int, velocity: Float, timeNanos: Long) = heard(timeNanos)
    override fun onNoteOff(note: Int, timeNanos: Long) = heard(timeNanos)

    private fun heard(now: Long) {
        val passed = now - last
        if (last != 0L && passed in 1..PAUSE) unsaved += passed
        if (passed > 0) last = now
        if (unsaved >= CHUNK) flush()
    }

    /** Whole seconds only; the rest is kept for the next time. */
    fun flush() {
        val seconds = unsaved / SECOND
        if (seconds == 0L) return
        unsaved -= seconds * SECOND
        save(seconds)
    }

    companion object {
        private const val SECOND = 1_000_000_000L
        const val PAUSE = 8 * SECOND
        private const val CHUNK = 20 * SECOND
    }
}

@Singleton
class PracticeDiary @Inject constructor(audio: PianoAudio, private val library: MusicLibrary) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val clock = PracticeClock { seconds -> scope.launch { library.addPractice(today(), seconds) } }

    init {
        audio.addListener(clock)
    }

    fun flush() = clock.flush()

    companion object {
        /** Days since 1970 where the player is. */
        fun today(now: Long = System.currentTimeMillis(), zone: TimeZone = TimeZone.getDefault()): Long =
            Math.floorDiv(now + zone.getOffset(now), 86_400_000L)

        /** 0 = Monday .. 6 = Sunday. */
        fun weekday(day: Long): Int = Math.floorMod(day + 3, 7L).toInt()

        fun toCalendarDay(day: Long): Int = (weekday(day) + 1) % 7 + Calendar.SUNDAY
    }
}
