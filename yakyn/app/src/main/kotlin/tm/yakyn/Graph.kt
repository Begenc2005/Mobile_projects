package tm.yakyn

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import java.io.File
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import tm.yakyn.call.Calls
import tm.yakyn.chat.Importer
import tm.yakyn.chat.Messenger
import tm.yakyn.chat.VoicePlayer
import tm.yakyn.chat.VoiceRecorder
import tm.yakyn.core.PeerId
import tm.yakyn.core.Presence
import tm.yakyn.data.Blobs
import tm.yakyn.data.Settings
import tm.yakyn.data.YakynDatabase
import tm.yakyn.service.AndroidLan
import tm.yakyn.service.Notifier

/** The parts of the app and how they fit together. There is one of these per process. */
class Graph(
    val context: Context,
    val scope: CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default +
            CoroutineExceptionHandler { _, error -> android.util.Log.e("Yakyn", "background work failed", error) },
    ),
    val database: YakynDatabase = YakynDatabase.open(context),
    val settings: Settings = Settings(context, scope),
    val blobs: Blobs = Blobs(File(context.filesDir, "files")),
    val lan: AndroidLan = AndroidLan(context),
    val messenger: Messenger = Messenger(Settings.identity(context.filesDir), database, settings, blobs, scope, lan),
    /** Who is here. Replaced in screenshots. */
    val present: StateFlow<Map<PeerId, Presence>> = messenger.mesh.present,
) {
    val calls: Calls = Calls(this)
    val importer: Importer = Importer(context, blobs)
    val recorder: VoiceRecorder = VoiceRecorder(context, blobs, scope)
    val player: VoicePlayer = VoicePlayer(context, scope)
    val notifier: Notifier = Notifier(this)
}

val LocalGraph = staticCompositionLocalOf<Graph> { error("no graph") }
