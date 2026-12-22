package tm.perde.core.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardViewportTest {
    private val view = KeyboardViewport(20f, 14f)

    @Test
    fun `it never leaves the keyboard`() {
        view.scrollBy(-100f)
        assertEquals(0f, view.firstWhite, 0f)
        view.scrollBy(100f)
        assertEquals(38f, view.firstWhite, 0f)
        view.zoomBy(0.01f, 0.5f)
        assertEquals(0f, view.firstWhite, 0f)
        assertEquals(52f, view.visibleWhites, 0f)
        view.zoomBy(100f, 1f)
        assertEquals(7f, view.visibleWhites, 0f)
        assertEquals(45f, view.firstWhite, 0f)
    }

    @Test
    fun `zooming keeps the point under the fingers in place`() {
        view.zoomBy(1.4f, 0.25f)
        assertEquals(23.5f, view.firstWhite + 0.25f * view.visibleWhites, 1e-3f)
        assertEquals(10f, view.visibleWhites, 1e-3f)
    }

    @Test
    fun `fitting a song shows all of its keys`() {
        for ((low, high) in listOf(60 to 64, 21 to 108, 33 to 88, 106 to 108, 61 to 61)) {
            view.fit(low, high, atLeast = 12f)
            val keys = KeyboardGeometry(1000f, 100f, view.firstWhite, view.visibleWhites)
            assertTrue("$low", keys.left(low) >= -0.01f)
            assertTrue("$high", keys.left(high) + keys.widthOf(high) <= 1000.01f)
            assertTrue(view.visibleWhites >= 12f)
        }
    }
}
