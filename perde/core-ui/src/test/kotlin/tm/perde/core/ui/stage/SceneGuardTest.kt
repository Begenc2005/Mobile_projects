package tm.perde.core.ui.stage

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SceneGuardTest {
    private val store: SharedPreferences = ApplicationProvider.getApplicationContext<Context>()
        .getSharedPreferences("guard-test", Context.MODE_PRIVATE)

    /** A new guard on the old store is a new start of the app. */
    private fun restart() = SceneGuard(store)

    @Test
    fun `a scene that ends the process twice is painted from then on`() {
        assertTrue(restart().enter("Ocean"))
        assertTrue(restart().enter("Ocean"))
        assertFalse(restart().enter("Ocean"))
        assertTrue("the others are not to blame", restart().enter("Cosmic"))
    }

    @Test
    fun `a scene that has run is trusted for good`() {
        restart().apply {
            assertTrue(enter("Ember"))
            assertTrue("coming back to it is no second strike", enter("Ember"))
            proved("Ember")
        }
        repeat(5) { assertTrue(restart().enter("Ember")) }
    }
}
