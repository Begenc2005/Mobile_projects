package tm.perde.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioReportTest {
    private val report = AudioReport(
        running = true, exclusive = true, lowLatency = true, aaudio = true, sampleRate = 48_000,
        framesPerBurst = 96, bufferFrames = 192, underruns = 0, restarts = 0,
        outputLatencyMs = 9.0, peakLoad = 0.1, activeVoices = 0, droppedEvents = 0,
        measuredNotes = 3, averageInputDelayMs = 4.5, maxInputDelayMs = 8.0,
    )

    @Test
    fun `total latency adds both halves of the path`() {
        assertEquals(13.5, report.totalLatencyMs!!, 1e-9)
    }

    @Test
    fun `no total is claimed before both halves were measured`() {
        assertNull(report.copy(measuredNotes = 0).totalLatencyMs)
        assertNull(report.copy(outputLatencyMs = null).totalLatencyMs)
    }
}
