package tm.yakyn

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import tm.yakyn.ui.Navigation
import tm.yakyn.ui.Onboarding
import tm.yakyn.ui.Wish
import tm.yakyn.ui.parts.OverlayHost
import tm.yakyn.ui.theme.Yakyn
import tm.yakyn.ui.theme.YakynTheme

class MainActivity : ComponentActivity() {
    private var wish by mutableStateOf<Wish?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) wish = read(intent)
        setContent {
            val graph = yakyn.graph
            val prefs by graph.settings.state.collectAsState()
            CompositionLocalProvider(LocalGraph provides graph) {
                YakynTheme(prefs.appearance, prefs.profile?.accent ?: 0, prefs.textScale) {
                    BarColors(Yakyn.palette.dark)
                    OverlayHost {
                        Crossfade(prefs.profile != null, animationSpec = tween(500), label = "start") { ready ->
                            if (ready) Navigation(wish) { wish = null } else Onboarding()
                        }
                    }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun BarColors(dark: Boolean) = LaunchedEffect(dark) {
        val none = android.graphics.Color.TRANSPARENT
        val style = if (dark) androidx.activity.SystemBarStyle.dark(none) else androidx.activity.SystemBarStyle.light(none, none)
        enableEdgeToEdge(style, style)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        read(intent)?.let { wish = it }
    }

    private fun read(intent: Intent): Wish? {
        intent.getStringExtra(CHAT)?.let { return Wish.OpenChat(it) }
        val files = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> return null
        }.filter { it.scheme == "content" && it.authority?.startsWith(packageName) == false } // Nobody gets to send our own files in our name.
        val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        return if (files.isEmpty() && text.isEmpty()) null else Wish.SendFiles(files, text)
    }

    companion object {
        private const val CHAT = "chat"

        fun chatIntent(context: Context, chat: String): Intent =
            Intent(context, MainActivity::class.java).putExtra(CHAT, chat).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
