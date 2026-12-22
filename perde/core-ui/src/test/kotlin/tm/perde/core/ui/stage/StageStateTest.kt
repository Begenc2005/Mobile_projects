package tm.perde.core.ui.stage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tm.perde.core.ui.keyboard.KeyboardGeometry
import tm.perde.core.ui.theme.SparkStyle

class StageStateTest {
    private val stage = StageState()

    private fun run(seconds: Float) {
        var left = seconds
        while (left > 0) {
            stage.step(1 / 60f, 0f)
            left -= 1 / 60f
        }
    }

    private fun ribbons() = stage.ribbonKey.count { it >= 0 }
    private fun particles() = stage.particleKey.count { it >= 0 }

    @Test
    fun `a note lights its key, then everything comes to rest`() {
        stage.noteOn(60, 0.8f)
        assertTrue(stage.isDown(60))
        run(0.3f)
        assertTrue(stage.glow[60 - 21] > 0.5f)
        assertEquals(1, ribbons())
        assertTrue(particles() > 0)
        stage.noteOff(60)
        run(6f)
        assertEquals(0, ribbons() + particles())
        assertTrue("only the scene moves now", stage.idle && stage.step(1 / 60f, 0f))
        run(160f)
        assertFalse("still awake", stage.step(1 / 60f, 0f))
    }

    @Test
    fun `two sources can hold the same key`() {
        stage.noteOn(60, 0.8f)
        stage.noteOn(60, 0.8f)
        stage.noteOff(60)
        assertTrue(stage.isDown(60))
        stage.noteOff(60)
        assertFalse(stage.isDown(60))
        stage.noteOff(60)
        assertFalse(stage.isDown(60))
    }

    @Test
    fun `light lingers while the pedal is down`() {
        fun afterglow(pedal: Boolean): Float {
            val s = StageState()
            s.pedalDown = pedal
            s.noteOn(60, 0.8f)
            s.noteOff(60)
            repeat(30) { s.step(1 / 60f, 0f) }
            return s.glow[60 - 21]
        }
        assertTrue(afterglow(true) > 3 * afterglow(false))
    }

    @Test
    fun `calm mode keeps the light but nothing drifts`() {
        stage.calm = true
        stage.noteOn(60, 1f)
        run(0.2f)
        assertTrue(stage.glow[60 - 21] > 0.5f)
        assertEquals(0, ribbons() + particles())
        stage.noteOff(60)
        run(3f)
        assertFalse("a calm scene sleeps at once", stage.step(1 / 60f, 0f))
    }

    @Test
    fun `sparks of every theme stay finite and die`() {
        for (style in SparkStyle.entries) {
            val s = StageState()
            s.spark = style
            repeat(20) { s.noteOn(40 + it, 1f) }
            repeat(20) { s.noteOff(40 + it) }
            repeat(60) { s.step(1 / 60f, 0f) }
            assertTrue("$style", s.particleY.all { it.isFinite() && it in -3f..3f })
            repeat(500) { s.step(1 / 60f, 0f) }
            assertTrue("$style", s.particleKey.none { it >= 0 })
        }
    }

    @Test
    fun `the scene hears about the last notes`() {
        val keys = KeyboardGeometry(1000f, 400f, 0f, 52f)
        val input = SceneInput()
        stage.noteOn(21, 1f)
        run(0.5f)
        stage.noteOn(108, 0.5f)
        stage.describe(input, keys)
        assertEquals(0.5f, input.hits[1], 0.05f)
        assertEquals(0f, input.hits[4], 0.001f)
        assertTrue(input.hits[0] < 0.05f && input.hits[3] > 0.95f)
        stage.calm = true
        stage.describe(input, keys)
        assertTrue((0 until SceneInput.HITS).all { input.hits[it * 3 + 2] == 0f })
    }

    @Test
    fun `a storm of notes stays inside the pools and leaves no key hanging`() {
        repeat(5000) { i ->
            stage.noteOn(21 + i % 88, 1f)
            if (i % 3 == 0) stage.step(1 / 120f, 1f)
            stage.noteOff(21 + i % 88)
        }
        run(8f)
        assertEquals(0, ribbons() + particles())
        assertTrue((21..108).none(stage::isDown))
    }

    @Test
    fun `slow frames thin out the effects and good ones bring them back`() {
        val dog = FrameWatchdog(stage)
        repeat(120) { dog.frame(8_300_000) }
        repeat(240) { dog.frame(if (it % 3 == 0) 25_000_000 else 8_300_000) }
        val reduced = stage.quality
        assertTrue(reduced < 1f)
        repeat(1200) { dog.frame(8_300_000) }
        assertTrue(stage.quality > reduced)
    }

    @Test
    fun `a crawling phone gets the simple scene within a second or two`() {
        val dog = FrameWatchdog(stage)
        repeat(12) { dog.frame(180_000_000) }
        assertTrue("${stage.quality}", stage.quality < 0.5f)
    }

    @Test
    fun `resting at half the frames is not mistaken for being slow`() {
        val dog = FrameWatchdog(stage)
        repeat(240) { dog.frame(8_300_000) }
        repeat(1000) { dog.frame(33_000_000, resting = true) }
        assertEquals(1f, stage.quality, 0f)
    }
}
