package tm.yakyn.chat

import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tm.yakyn.core.Link
import tm.yakyn.core.PeerId
import tm.yakyn.core.Wire
import tm.yakyn.data.Blobs

/**
 * Moves files between the phones. Whoever needs a file asks somebody who has it, and picks up where
 * it stopped when the line broke. In a group anybody who already has the file can hand it on.
 */
class Transfers(
    private val blobs: Blobs,
    private val scope: CoroutineScope,
    private val linkTo: (PeerId) -> Link?,
) {
    private class Wanted(val hash: String, val size: Long, val from: LinkedHashSet<PeerId>) {
        val refusedBy = HashSet<PeerId>()
    }

    private class Download(val wanted: Wanted, val link: Link, val file: RandomAccessFile, var offset: Long)

    private val lock = Mutex()
    private val wanted = LinkedHashMap<String, Wanted>()
    private val downloads = HashMap<Pair<Link, Int>, Download>()
    private val uploads = ConcurrentHashMap<Pair<Link, Int>, Job>()
    private val numbers = AtomicInteger()

    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())

    /** How much of each file on its way has arrived, 0 to 1. */
    val progress: StateFlow<Map<String, Float>> = _progress

    fun want(hash: String?, size: Long, from: Collection<PeerId>) {
        if (hash == null || !blobs.valid(hash) || blobs.has(hash) || from.isEmpty()) return
        scope.launch {
            lock.withLock {
                val entry = wanted.getOrPut(hash) { Wanted(hash, size, LinkedHashSet()) }
                entry.from += from
                entry.refusedBy -= from.toSet()
                startNext()
            }
        }
    }

    /** Fetches something over a line that is only open for this. */
    fun wantOver(link: Link, hash: String?) {
        if (hash == null || !blobs.valid(hash) || blobs.has(hash)) return
        scope.launch {
            lock.withLock {
                if (downloads.values.none { it.wanted.hash == hash }) start(Wanted(hash, 0, linkedSetOf(link.id)), link)
            }
        }
    }

    fun forget(hash: String) {
        scope.launch {
            lock.withLock {
                wanted -= hash
                downloads.entries.filter { it.value.wanted.hash == hash }.forEach { (key, download) ->
                    download.link.send(Wire.BlobStop(key.second))
                    download.file.close()
                    downloads -= key
                }
                blobs.part(hash).delete()
                _progress.update { it - hash }
            }
        }
    }

    suspend fun linkUp() = lock.withLock {
        wanted.values.forEach { it.refusedBy.clear() }
        startNext()
    }

    suspend fun linkDown() = lock.withLock {
        for ((key, download) in downloads.toMap()) if (!download.link.isOpen) abandon(key, download)
        uploads.entries.removeAll { (key, job) -> (!key.first.isOpen).also { if (it) job.cancel() } }
        startNext()
    }

    private fun abandon(key: Pair<Link, Int>, download: Download) {
        runCatching { download.file.close() }
        downloads -= key
        _progress.update { it - download.wanted.hash }
    }

    private fun startNext() {
        for (entry in wanted.values.toList()) {
            if (downloads.size >= AT_ONCE) return
            if (downloads.values.any { it.wanted.hash == entry.hash }) continue
            val link = entry.from.filter { it !in entry.refusedBy }.firstNotNullOfOrNull(linkTo) ?: continue
            start(entry, link)
        }
    }

    private fun start(entry: Wanted, link: Link) {
        val number = numbers.incrementAndGet()
        val part = blobs.part(entry.hash)
        val offset = part.length()
        val file = RandomAccessFile(part, "rw").apply { seek(offset) }
        downloads[link to number] = Download(entry, link, file, offset)
        if (!link.send(Wire.BlobGet(number, entry.hash, offset))) abandon(link to number, downloads.getValue(link to number))
    }

    suspend fun onBulk(link: Link, number: Int, offset: Long, data: ByteArray) {
        val key = link to number
        val finished = lock.withLock {
            val download = downloads[key] ?: return
            if (offset != download.offset) {
                link.send(Wire.BlobStop(number))
                abandon(key, download)
                return
            }
            if (data.isNotEmpty()) {
                download.file.write(data)
                download.offset += data.size
                val size = download.wanted.size
                if (size > 0) {
                    val done = (download.offset.toFloat() / size).coerceIn(0f, 1f)
                    // The interface does not need to hear about every piece.
                    if (done - (_progress.value[download.wanted.hash] ?: -1f) > 0.01f) {
                        _progress.update { it + (download.wanted.hash to done) }
                    }
                }
                return
            }
            abandon(key, download)
            download.wanted.hash
        }
        val good = blobs.finish(finished)
        lock.withLock {
            if (good) wanted -= finished else wanted[finished]?.refusedBy?.add(link.id)
            startNext()
        }
    }

    suspend fun onMissing(link: Link, number: Int) = lock.withLock {
        val key = link to number
        val download = downloads[key] ?: return@withLock
        abandon(key, download)
        download.wanted.refusedBy += link.id
        startNext()
    }

    fun onStop(link: Link, number: Int) {
        uploads.remove(link to number)?.cancel()
    }

    fun onGet(link: Link, wire: Wire.BlobGet, allowed: Boolean) {
        if (!allowed || !blobs.has(wire.hash)) {
            link.send(Wire.BlobMissing(wire.transfer))
            return
        }
        val key = link to wire.transfer
        uploads[key] = scope.launch(Dispatchers.IO) {
            try {
                RandomAccessFile(blobs.file(wire.hash), "r").use { file ->
                    val buffer = ByteArray(PIECE)
                    var offset = wire.offset.coerceIn(0, file.length())
                    file.seek(offset)
                    while (isActive) {
                        val count = file.read(buffer)
                        if (count <= 0) break
                        link.sendBulk(wire.transfer, offset, buffer, count)
                        offset += count
                    }
                    link.sendBulk(wire.transfer, offset, buffer, 0)
                }
            } catch (_: IOException) {
                // The line broke. They will ask again.
            } finally {
                uploads -= key
            }
        }
    }

    private companion object {
        const val PIECE = 64 * 1024
        const val AT_ONCE = 4
    }
}
