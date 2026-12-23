package tm.yakyn.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import tm.yakyn.core.Identity
import tm.yakyn.core.ProfileCard
import tm.yakyn.core.Wire

enum class Visibility { Everyone, Contacts }

enum class Appearance { System, Light, Dark }

@Serializable
data class Prefs(
    /** Null until the first steps are done. */
    val profile: ProfileCard? = null,
    val visibility: Visibility = Visibility.Everyone,
    val appearance: Appearance = Appearance.System,
    val readReceipts: Boolean = true,
    val typing: Boolean = true,
    val notifications: Boolean = true,
    /** Whether notifications show what was written. */
    val previews: Boolean = true,
    /** Stay reachable while the app is closed. */
    val background: Boolean = true,
    val textScale: Float = 1f,
    val wallpaper: Int = 0,
    val doors: List<String> = emptyList(),
)

class Settings(context: Context, scope: CoroutineScope, directory: File = context.filesDir) {
    private val store: DataStore<Prefs> = DataStoreFactory.create(
        serializer = PrefsSerializer,
        corruptionHandler = ReplaceFileCorruptionHandler { Prefs() },
        scope = scope,
        produceFile = { File(directory, "settings.json") },
    )

    private val _state = MutableStateFlow(runBlocking { store.data.first() })
    val state: StateFlow<Prefs> = _state
    val current: Prefs get() = _state.value

    /** When this returns, [current] already is the new value. */
    suspend fun update(change: (Prefs) -> Prefs) {
        store.updateData { old -> change(old).also { _state.value = it } }
    }

    private object PrefsSerializer : Serializer<Prefs> {
        override val defaultValue = Prefs()

        override suspend fun readFrom(input: InputStream): Prefs =
            runCatching { Wire.json.decodeFromString(Prefs.serializer(), input.readBytes().decodeToString()) }
                .getOrElse { throw androidx.datastore.core.CorruptionException("settings", it) }

        override suspend fun writeTo(t: Prefs, output: OutputStream) =
            output.write(Wire.json.encodeToString(Prefs.serializer(), t).encodeToByteArray())
    }

    companion object {
        /** The key pair never leaves the phone: the file is excluded from backups like everything else. */
        fun identity(directory: File): Identity {
            val file = File(directory, "identity")
            if (file.exists()) runCatching { return Identity.import(file.readBytes()) }
            return Identity.create().also { identity ->
                val fresh = File(directory, "identity.new")
                fresh.writeBytes(identity.export())
                fresh.renameTo(file)
            }
        }
    }
}
