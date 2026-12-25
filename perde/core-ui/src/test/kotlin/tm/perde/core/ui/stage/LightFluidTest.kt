package tm.perde.core.ui.stage

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LightFluidTest {

    private val width = 1300f
    private val height = 420f

    private fun picture(fluid: LightFluid, name: String): Bitmap {
        val bitmap = Bitmap.createBitmap(width.toInt(), height.toInt(), Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLACK)
        fluid.draw(Canvas(bitmap), width, height, 1f)
        val directory = File(System.getProperty("perde.screenshots") ?: "build/screenshots").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    private fun brightness(bitmap: Bitmap, y0: Float, y1: Float): Double {
        var sum = 0.0
        var n = 0
        for (y in (y0 * height).toInt() until (y1 * height).toInt() step 6) {
            for (x in 0 until bitmap.width step 6) {
                val c = bitmap.getPixel(x, y)
                sum += Color.red(c) + Color.green(c) + Color.blue(c)
                n++
            }
        }
        return sum / n
    }

    @Test
    fun `smoke rises from a held key and clears up afterwards`() {
        val fluid = LightFluid(width, height, light = false, Runnable::run)
        val dt = 1 / 60f
        repeat(8) {
            fluid.blow(0.3f, 0.02f, 1.1f, 0.9f, 0xFFFF8030.toInt(), 10f, dt)
            fluid.step(dt)
        }
        repeat(80) {
            fluid.blow(0.3f, 0.012f, 0.7f, 0.05f, 0xFFFF8030.toInt(), 3f, dt)
            fluid.blow(0.62f, 0.012f, 0.6f, -0.05f, 0xFF40A0FF.toInt(), 3f, dt)
            fluid.step(dt)
        }
        val risen = picture(fluid, "fluid")
        assertTrue("it stays at the keys", brightness(risen, 0.4f, 0.6f) > 1.0)
        assertTrue("it is brightest at the keys", brightness(risen, 0.8f, 1f) > brightness(risen, 0f, 0.2f))
        repeat(60 * 12) { fluid.step(dt) }
        assertEquals("the air clears", false, fluid.active)
    }

    @Test
    fun `it costs little`() {
        val fluid = LightFluid(width, height, light = false, Runnable::run)
        val begin = System.nanoTime()
        repeat(300) {
            for (i in 0 until 10) fluid.blow(0.05f + i * 0.1f, 0.02f, 0.8f, 0.1f, -1, 3f, 1 / 60f)
            fluid.step(1 / 60f)
        }
        val millis = (System.nanoTime() - begin) / 300 / 1e6
        println("fluid: %.2f ms a frame".format(millis))
        assertTrue("$millis ms", millis < 8)
    }
}
