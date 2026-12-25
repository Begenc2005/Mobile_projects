package tm.perde.core.ui.stage

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Keeps a broken graphics driver from taking the app down with it.
 *
 * A driver that cannot digest a shader kills the whole process, and nothing in the app can catch
 * that. So a scene is marked as "being tried" before it is first shown and cleared once it has run
 * for a while. A scene that was still being tried when two processes ended is painted instead.
 */
internal class SceneGuard(private val store: SharedPreferences) {
    private val entered = HashSet<String>()

    /** Whether [scene] may use its shader. Writes to disk once per scene, ever. */
    fun enter(scene: String): Boolean {
        val strikes = store.getInt(scene, 0)
        if (strikes == PROVED || scene in entered) return true
        if (strikes >= MAX_STRIKES) return false
        entered += scene
        // Has to be on disk before the first frame reaches the driver.
        store.edit().putInt(scene, strikes + 1).commit()
        return true
    }

    fun proved(scene: String) {
        if (store.getInt(scene, 0) != PROVED) store.edit().putInt(scene, PROVED).apply()
    }

    companion object {
        private const val PROVED = -1
        private const val MAX_STRIKES = 2

        /** Counts up whenever the shaders change, so that every scene gets a new chance. */
        private const val EDITION = 2

        @Volatile
        private var shared: SceneGuard? = null

        fun of(context: Context): SceneGuard = shared ?: SceneGuard(
            context.applicationContext.getSharedPreferences("scenes-$EDITION", Context.MODE_PRIVATE),
        ).also { shared = it }
    }
}

/** Whether shaders may be used for [scene] on this phone. */
@Composable
internal fun rememberRich(scene: String): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
    val guard = SceneGuard.of(LocalContext.current)
    val rich = remember(scene) { guard.enter(scene) }
    if (rich) {
        LaunchedEffect(scene) {
            repeat(FRAMES_TO_TRUST) { withInfiniteAnimationFrameNanos { } }
            guard.proved(scene)
        }
    }
    return rich
}

private const val FRAMES_TO_TRUST = 45
