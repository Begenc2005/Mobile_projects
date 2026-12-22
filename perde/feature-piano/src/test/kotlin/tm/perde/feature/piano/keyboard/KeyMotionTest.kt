package tm.perde.feature.piano.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyMotionTest {
    private val motion = KeyMotion()

    private fun settle(frame: Float): Int {
        var frames = 0
        while (motion.step(frame)) check(++frames < 1000) { "never settles" }
        return frames
    }

    @Test
    fun `a pressed key goes down fast and stays there`() {
        motion.press(60)
        repeat(4) { motion.step(1 / 120f) }
        assertTrue("only at ${motion.depthOf(60)} after 33 ms", motion.depthOf(60) > 0.75f)
        settle(1 / 120f)
        assertEquals(1f, motion.depthOf(60), 0f)
        assertEquals(0f, motion.depthOf(61), 0f)
    }

    @Test
    fun `it comes back to rest within half a second at any frame rate`() {
        for (fps in listOf(30, 60, 90, 120)) {
            motion.press(60)
            settle(1f / fps)
            motion.release(60)
            assertTrue(settle(1f / fps) < fps / 2)
            assertEquals(0f, motion.depthOf(60), 0f)
        }
    }

    @Test
    fun `a long stall does not blow up the springs`() {
        motion.press(40)
        motion.step(5f)
        assertTrue(motion.depthOf(40) in -0.2f..1.3f)
    }

    @Test
    fun `it asks for frames only when something starts to move`() {
        var wakeUps = 0
        motion.wake = { wakeUps++ }
        motion.press(60)
        motion.release(60)
        assertEquals(2, wakeUps)
    }
}
