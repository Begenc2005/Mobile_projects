package tm.yakyn.call

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import tm.yakyn.LocalGraph
import tm.yakyn.MainActivity
import tm.yakyn.data.Appearance
import tm.yakyn.ui.theme.YakynTheme
import tm.yakyn.yakyn

/** A call has a window of its own: it opens over the lock screen and shrinks into a corner. */
class CallActivity : ComponentActivity() {
    private var small by mutableStateOf(false)
    private val calls get() = yakyn.graph.calls
    private var answering: Boolean? = null

    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val camera = answering ?: return@registerForActivityResult
        answering = null
        if (allowed(Manifest.permission.RECORD_AUDIO)) calls.answer(camera && allowed(Manifest.permission.CAMERA)) else calls.decline()
    }
    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) calls.setCamera(true) }

    private fun allowed(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val none = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(SystemBarStyle.dark(none), SystemBarStyle.dark(none))
        if (Build.VERSION.SDK_INT < 27) {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        val graph = yakyn.graph
        lifecycleScope.launch {
            graph.calls.state.collect { state ->
                if (state == null) {
                    finishAndRemoveTask()
                    return@collect
                }
                if (state.video) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                if (Build.VERSION.SDK_INT >= 31) setPictureInPictureParams(pictureParams(state))
            }
        }
        setContent {
            val prefs by graph.settings.state.collectAsState()
            CompositionLocalProvider(LocalGraph provides graph) {
                // Calls are always dark: faces and lights look best that way, and so does the night.
                YakynTheme(Appearance.Dark, prefs.profile?.accent ?: 0) {
                    CallScreen(
                        small,
                        onAnswer = ::answer,
                        onCamera = { on -> if (!on || allowed(Manifest.permission.CAMERA)) calls.setCamera(on) else askCamera.launch(Manifest.permission.CAMERA) },
                        onLeaveOpen = {
                            if (!shrink()) startActivity(Intent(this, MainActivity::class.java))
                        },
                    )
                }
            }
        }
        if (savedInstanceState == null && intent.action == ANSWER) answer(calls.state.value?.video == true)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ANSWER) answer(calls.state.value?.video == true)
    }

    private fun answer(camera: Boolean) {
        val needed = listOfNotNull(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA.takeIf { camera }).filterNot(::allowed)
        if (needed.isEmpty()) {
            calls.answer(camera)
        } else {
            answering = camera
            ask.launch(needed.toTypedArray())
        }
    }

    private fun pictureParams(state: CallState) = PictureInPictureParams.Builder().setAspectRatio(Rational(9, 16)).apply {
        if (Build.VERSION.SDK_INT >= 31) {
            setAutoEnterEnabled(worthWatching(state))
            setSeamlessResizeEnabled(false)
        }
    }.build()

    private fun worthWatching(state: CallState?) = state?.phase == Phase.Talking && state.people.any { it.camera }

    private fun shrink(): Boolean {
        val state = calls.state.value ?: return false
        if (!worthWatching(state) || !packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return false
        return runCatching { enterPictureInPictureMode(pictureParams(state)) }.getOrDefault(false)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < 31) shrink()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        small = isInPictureInPictureMode
    }

    companion object {
        const val ANSWER = "tm.yakyn.ANSWER"

        fun intent(context: Context) = Intent(context, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
