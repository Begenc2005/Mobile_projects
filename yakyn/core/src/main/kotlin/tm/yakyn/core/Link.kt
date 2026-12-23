package tm.yakyn.core

import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select

/** An open, encrypted line to one phone. */
class Link internal constructor(
    /** Null for somebody who only peeks at our profile. */
    val peer: KnownPeer?,
    /** Whether we are the one who only peeks. */
    val peeking: Boolean,
    internal val called: Boolean,
    @Volatile internal var token: Long,
    val profile: ProfileCard?,
    /** Add this to a time from the other phone to get ours. */
    val clockOffset: Long,
    private val socket: Socket,
    private val channel: SecureChannel,
) {
    val id: PeerId get() = peer?.id.orEmpty()
    val address: InetAddress get() = socket.inetAddress
    internal val localAddress: InetAddress get() = socket.localAddress
    internal val openedAt = System.nanoTime()

    @Volatile internal var heardAt = System.nanoTime()
    private val _roundTrip = MutableStateFlow(-1)

    /** Milliseconds there and back, -1 while unknown. */
    val roundTrip: StateFlow<Int> = _roundTrip

    // Words overtake files: the writer always empties this one first.
    private val words = Channel<ByteArray>(Channel.UNLIMITED)
    private val bulk = Channel<ByteArray>(4)
    private val open = AtomicBoolean(true)
    private var jobs: List<Job> = emptyList()
    val isOpen: Boolean get() = open.get()

    /** Returns false when the line is already gone. */
    fun send(wire: Wire): Boolean =
        open.get() && words.trySend(Wire.json.encodeToString(Wire.serializer(), wire).encodeToByteArray()).isSuccess

    /** Sends a piece of a file, waiting while the network is busy. An empty piece means the end. */
    suspend fun sendBulk(transfer: Int, offset: Long, data: ByteArray, size: Int = data.size) {
        val packet = ByteBuffer.allocate(BULK_HEADER + size).putInt(transfer).putLong(offset).put(data, 0, size).array()
        try {
            bulk.send(packet)
        } catch (e: kotlinx.coroutines.channels.ClosedSendChannelException) {
            throw IOException("line closed", e)
        }
    }

    internal fun start(
        scope: CoroutineScope,
        io: CoroutineDispatcher,
        pause: () -> Long,
        onWire: suspend (Wire) -> Unit,
        onBulk: suspend (transfer: Int, offset: Long, data: ByteArray) -> Unit,
        onClosed: () -> Unit,
    ) {
        val writer = scope.launch(io) {
            guard(onClosed) {
                while (true) {
                    select {
                        words.onReceive { channel.write(SecureChannel.TEXT, it) }
                        bulk.onReceive { channel.write(SecureChannel.BULK, it) }
                    }
                }
            }
        }
        val reader = scope.launch(io) {
            guard(onClosed) {
                while (true) {
                    val frame = channel.read()
                    heardAt = System.nanoTime()
                    when (frame.type) {
                        SecureChannel.TEXT -> when (val wire = Wire.decode(frame.data.decodeToString())) {
                            null -> Unit // from a newer version
                            is Wire.Ping -> send(Wire.Pong(wire.at))
                            is Wire.Pong -> _roundTrip.value = ((System.nanoTime() - wire.at) / 1_000_000).toInt().coerceAtLeast(0)
                            is Wire.Token -> token = wire.token
                            else -> onWire(wire)
                        }
                        SecureChannel.BULK -> if (frame.data.size >= BULK_HEADER) {
                            val buffer = ByteBuffer.wrap(frame.data)
                            onBulk(buffer.int, buffer.long, frame.data.copyOfRange(BULK_HEADER, frame.data.size))
                        }
                    }
                }
            }
        }
        val pulse = scope.launch {
            send(Wire.Ping(System.nanoTime()))
            while (true) {
                val interval = pause()
                delay(interval)
                val asked = System.nanoTime()
                send(Wire.Ping(asked))
                delay(ANSWER_WITHIN)
                // Anything at all counts as a sign of life, a file being sent for example.
                if (heardAt < asked) close()
            }
        }
        jobs = listOf(writer, reader, pulse)
    }

    private suspend fun guard(onClosed: () -> Unit, block: suspend () -> Unit) {
        try {
            block()
        } catch (_: IOException) {
        } catch (_: ClosedReceiveChannelException) {
        } finally {
            close()
            onClosed()
        }
    }

    /** Checks right now whether the other side is still there. */
    internal suspend fun answers(): Boolean {
        val asked = System.nanoTime()
        if (!send(Wire.Ping(asked))) return false
        repeat(20) {
            delay(100)
            if (heardAt >= asked) return true
        }
        return false
    }

    fun close() {
        if (!open.compareAndSet(true, false)) return
        words.close()
        bulk.close()
        runCatching { socket.close() }
        jobs.lastOrNull()?.cancel()
    }

    internal companion object {
        const val BULK_HEADER = 12
        const val ANSWER_WITHIN = 8_000L
    }
}
