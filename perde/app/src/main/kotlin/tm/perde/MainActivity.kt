package tm.perde

import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.ReportDrawn
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.map
import tm.perde.core.audio.PianoAudio
import tm.perde.core.ui.preferences.PreferencesRepository
import tm.perde.core.ui.theme.PerdeTheme
import tm.perde.core.ui.theme.ThemeId
import tm.perde.core.ui.theme.colorsOf

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var audio: PianoAudio

    @Inject
    lateinit var preferences: PreferencesRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        styleBars(light = false)
        volumeControlStream = AudioManager.STREAM_MUSIC
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val theme by remember { preferences.preferences.map { it.theme } }
                .collectAsStateWithLifecycle(ThemeId.ConcertHall)
            val colors = colorsOf(theme)
            LaunchedEffect(colors) { styleBars(colors.light) }
            PerdeTheme(colors) {
                PerdeNavigation()
                ReportDrawn()
            }
        }
    }

    private fun styleBars(light: Boolean) {
        // auto() keeps the system's own scrim behind three-button navigation.
        val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { !light }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    // Started/stopped rather than resumed/paused, so the piano keeps sounding in split screen.
    override fun onStart() {
        super.onStart()
        audio.resume()
    }

    override fun onStop() {
        audio.pause()
        super.onStop()
    }
}
