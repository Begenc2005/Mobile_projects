package tm.perde

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.ReportDrawn
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import tm.perde.core.audio.PianoAudio
import tm.perde.core.audio.PracticeDiary
import tm.perde.core.midi.library.MidiImporter
import tm.perde.core.midi.library.MusicLibrary
import tm.perde.core.ui.Languages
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

    @Inject
    lateinit var importer: MidiImporter

    @Inject
    lateinit var diary: PracticeDiary

    /** Songs that another app asked us to open, waiting to be shown. */
    private val arrivals = Channel<String>(Channel.CONFLATED)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        Languages.configurationFor(newBase)?.let(::applyOverrideConfiguration)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        styleBars(light = false)
        volumeControlStream = AudioManager.STREAM_MUSIC
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        askForSmoothMotion()
        // After a rotation or a restart the same intent comes again; it has been dealt with.
        if (savedInstanceState == null) receive(intent)
        setContent {
            val calm by remember { preferences.preferences.map { it.reduceMotion } }.collectAsStateWithLifecycle(false)
            val theme by remember { preferences.preferences.map { it.theme } }
                .collectAsStateWithLifecycle(ThemeId.ConcertHall)
            val colors = colorsOf(theme)
            LaunchedEffect(colors) { styleBars(colors.light) }
            PerdeTheme(colors) {
                PerdeNavigation(arrivals.receiveAsFlow())
                Opening(calm)
                ReportDrawn()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    private fun receive(intent: Intent?) {
        val uri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        } ?: return
        lifecycleScope.launch {
            val item = importer.import(uri)
            if (item == null) {
                Toast.makeText(this@MainActivity, R.string.not_midi, Toast.LENGTH_LONG).show()
            } else {
                arrivals.send(MusicLibrary.songId(item))
            }
        }
    }

    /** Many phones hold back their 90 or 120 pictures a second unless an app asks for them. */
    private fun askForSmoothMotion() {
        @Suppress("DEPRECATION")
        val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else windowManager.defaultDisplay
        val now = display?.mode ?: return
        val best = display.supportedModes
            .filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: return
        if (best.modeId != now.modeId) {
            window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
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
        diary.flush()
        super.onStop()
    }
}
