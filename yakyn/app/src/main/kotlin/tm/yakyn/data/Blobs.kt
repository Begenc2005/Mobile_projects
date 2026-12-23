package tm.yakyn.data

import java.io.File
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import tm.yakyn.core.toHex

/** All files, named by the hash of their content. The same picture sent twice is stored once. */
class Blobs(private val directory: File) {
    private val arrivals = MutableSharedFlow<String>(extraBufferCapacity = 64)
    private val parts = File(directory, "parts").apply { mkdirs() }

    fun file(hash: String): File {
        require(hash.length == 64 && hash.all { it in '0'..'9' || it in 'a'..'f' }) { "not a hash" }
        return File(File(directory, hash.take(2)), hash)
    }

    fun has(hash: String): Boolean = valid(hash) && file(hash).exists()

    fun valid(hash: String) = hash.length == 64 && hash.all { it in '0'..'9' || it in 'a'..'f' }

    /** The file as soon as it is there. */
    fun watch(hash: String): Flow<File?> = arrivals.filter { it == hash }
        .onStart { emit(hash) }
        .map { file(hash).takeIf(File::exists) }
        .distinctUntilChanged()

    suspend fun add(input: InputStream): Pair<String, Long> = withContext(Dispatchers.IO) {
        val temporary = File.createTempFile("add", null, parts)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            DigestInputStream(input, digest).use { source -> temporary.outputStream().use(source::copyTo) }
            val hash = digest.digest().toHex()
            keep(temporary, hash)
            hash to file(hash).length()
        } finally {
            temporary.delete()
        }
    }

    suspend fun add(bytes: ByteArray) = add(bytes.inputStream()).first

    /** Where an unfinished download is collected. */
    fun part(hash: String) = File(parts, file(hash).name)

    /** Checks a finished download and puts it in its place. */
    suspend fun finish(hash: String): Boolean = withContext(Dispatchers.IO) {
        val part = part(hash)
        val digest = MessageDigest.getInstance("SHA-256")
        val actual = runCatching {
            DigestInputStream(part.inputStream(), digest).use { source ->
                val buffer = ByteArray(64 * 1024)
                while (source.read(buffer) >= 0) Unit
            }
            digest.digest().toHex()
        }.getOrNull()
        if (actual == hash) keep(part, hash) else part.delete()
        actual == hash
    }

    private fun keep(source: File, hash: String) {
        val target = file(hash)
        target.parentFile?.mkdirs()
        if (!target.exists()) check(source.renameTo(target)) { "cannot store $hash" }
        arrivals.tryEmit(hash)
    }

    fun remove(hash: String) {
        if (valid(hash)) file(hash).delete()
    }

    fun totalSize(): Long = directory.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
}
