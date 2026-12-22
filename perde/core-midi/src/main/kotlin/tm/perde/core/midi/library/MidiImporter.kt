package tm.perde.core.midi.library

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tm.perde.core.midi.MidiFile

/** Takes a MIDI file from anywhere on the device into the library. */
class MidiImporter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val library: MusicLibrary,
) {
    /** Returns null when the file is not a MIDI file with notes a piano has. */
    suspend fun import(uri: Uri): LibraryItem? {
        val song = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readAtMost(MAX_BYTES + 1) }
                require(bytes.size <= MAX_BYTES)
                MidiFile.read(bytes, titleOf(uri)).also { require(it.notes.isNotEmpty()) }
            }.getOrNull()
        } ?: return null
        return library.add(ItemKind.Import, song, System.currentTimeMillis())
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
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment ?: "MIDI"
        return name.substringAfterLast('/').substringBeforeLast('.').replace('_', ' ').trim().take(80)
            .ifEmpty { "MIDI" }
    }

    private companion object {
        /** No real MIDI file is anywhere near this big. */
        const val MAX_BYTES = 8 * 1024 * 1024
    }
}
