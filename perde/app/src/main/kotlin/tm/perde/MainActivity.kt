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
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import tm.perde.core.audio.PianoAudio
import tm.perde.core.ui.theme.PerdeTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var audio: PianoAudio

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        volumeControlStream = AudioManager.STREAM_MUSIC
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            PerdeTheme {
                PerdeNavigation()
                ReportDrawn()
            }
        }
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
