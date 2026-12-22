package tm.perde.feature.studio

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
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
import tm.perde.core.midi.library.MusicLibrary

enum class LibraryMessage { ImportFailed, ExportFailed }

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
) : ViewModel() {
    val items: StateFlow<List<LibraryItem>> =
        library.items.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    fun import(uri: Uri) {
        viewModelScope.launch {
            val song = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)!!.use { input ->
                        // No real MIDI file is anywhere near this big.
                        val data = input.readAtMost(MAX_MIDI_BYTES + 1)
                        require(data.size <= MAX_MIDI_BYTES)
                        data
                    }
                    MidiFile.read(bytes, titleOf(uri)).also { require(it.notes.isNotEmpty()) }
                }.getOrNull()
            }
            if (song == null) {
                _state.update { it.copy(message = LibraryMessage.ImportFailed) }
            } else {
                library.add(ItemKind.Import, song, System.currentTimeMillis())
            }
        }
    }

    private fun InputStream.readAtMost(limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16_384)
        while (out.size() < limit) {
            val n = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    private fun titleOf(uri: Uri): String {
        val name = context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?: uri.lastPathSegment ?: "MIDI"
        return name.substringBeforeLast('.').replace('_', ' ').trim().take(80).ifEmpty { "MIDI" }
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

    fun shared() = _state.update { it.copy(toShare = null) }

    fun messageShown() = _state.update { it.copy(message = null) }

    private companion object {
        const val MAX_MIDI_BYTES = 8 * 1024 * 1024
    }
}
