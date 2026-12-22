package tm.perde.feature.studio

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tm.perde.core.audio.PianoAudio
import tm.perde.core.midi.MidiFile
import tm.perde.core.midi.library.ItemKind
import tm.perde.core.midi.library.LibraryItem
import tm.perde.core.midi.library.MidiImporter
import tm.perde.core.midi.library.MusicLibrary

enum class LibraryMessage { ImportFailed, ExportFailed, BackedUp, Restored, RestoreFailed }

data class LibraryUiState(
    val rendering: Boolean = false,
    val toShare: File? = null,
    val message: LibraryMessage? = null,
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val library: MusicLibrary,
    private val audio: PianoAudio,
    private val importer: MidiImporter,
) : ViewModel() {
    val items: StateFlow<List<LibraryItem>> =
        library.items.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    fun import(uris: List<Uri>) {
        viewModelScope.launch {
            for (uri in uris) {
                if (importer.import(uri) == null) _state.update { it.copy(message = LibraryMessage.ImportFailed) }
            }
        }
    }

    fun rename(item: LibraryItem, title: String) {
        viewModelScope.launch { library.rename(item.id, title) }
    }

    fun delete(item: LibraryItem) {
        viewModelScope.launch { library.delete(item) }
    }

    fun share(item: LibraryItem, format: ShareFormat) {
        if (_state.value.rendering) return
        _state.update { it.copy(rendering = true, message = null) }
        viewModelScope.launch {
            val file = export(item, format)
            _state.update {
                LibraryUiState(
                    toShare = file,
                    message = if (file == null) LibraryMessage.ExportFailed else null,
                )
            }
        }
    }

    private suspend fun export(item: LibraryItem, format: ShareFormat): File? {
        val song = runCatching { library.load(item.id) }.getOrNull()?.second ?: return null
        val folder = File(context.cacheDir, "share")
        val name = item.title.map { if (it.isLetterOrDigit() || it in " -_") it else '-' }.joinToString("")
        val file = File(folder, "$name.${if (format == ShareFormat.Wav) "wav" else "mid"}")
        return withContext(Dispatchers.IO) {
            // Earlier exports have been handed over long ago.
            folder.deleteRecursively()
            folder.mkdirs()
            val done = when (format) {
                ShareFormat.Midi -> runCatching { file.writeBytes(MidiFile.write(song)) }.isSuccess
                ShareFormat.Wav -> audio.renderWav(song, file)
            }
            file.takeIf { done }
        }
    }

    fun backUp(to: Uri) {
        if (_state.value.rendering) return
        _state.update { it.copy(rendering = true, message = null) }
        viewModelScope.launch {
            val done = runCatching {
                val out = withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(to, "wt")!! }
                library.backUp(out)
            }.isSuccess
            _state.value = LibraryUiState(message = if (done) LibraryMessage.BackedUp else LibraryMessage.ExportFailed)
        }
    }

    fun restore(from: Uri) {
        if (_state.value.rendering) return
        _state.update { it.copy(rendering = true, message = null) }
        viewModelScope.launch {
            val added = runCatching {
                val input = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(from)!! }
                library.restore(input)
            }.getOrNull()
            _state.value = LibraryUiState(message = if (added == null) LibraryMessage.RestoreFailed else LibraryMessage.Restored)
        }
    }

    fun shared() = _state.update { it.copy(toShare = null) }

    fun messageShown() = _state.update { it.copy(message = null) }

}
