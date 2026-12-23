package tm.yakyn.core

import java.io.IOException
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Shouts and hears beacons on every local network this phone is part of. */
internal class Discovery(
    private val lan: Lan,
    private val port: Int,
    private val io: CoroutineDispatcher,
    private val onBeacon: (Beacon, InetAddress) -> Unit,
) {
    private val group: InetAddress = InetAddress.getByName(GROUP)
    private val mouths = ConcurrentHashMap<String, Pair<Lane, MulticastSocket>>()

    @Volatile private var ear: MulticastSocket? = null
    private val joined = HashSet<String>()

    fun start(scope: CoroutineScope) {
        scope.launch(io) {
            while (isActive) {
                try {
                    listen()
                } catch (_: IOException) {
                    // The port is taken or the network went away.
                }
                if (isActive) delay(2_000)
            }
        }
    }

    private fun listen() {
        MulticastSocket(null).use { socket ->
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(port))
            synchronized(joined) {
                joined.clear()
                ear = socket
            }
            refresh()
            val packet = DatagramPacket(ByteArray(Beacon.MAX_SIZE), Beacon.MAX_SIZE)
            while (true) {
                packet.length = Beacon.MAX_SIZE
                socket.receive(packet)
                Beacon.decode(packet.data, packet.length)?.let { onBeacon(it, packet.address) }
            }
        }
    }

    /** Looks at which networks there are now. Returns whether anything changed. */
    fun refresh(): Boolean {
        val lanes = lan.lanes().associateBy { it.key }
        var changed = false
        for (gone in mouths.keys - lanes.keys) {
            mouths.remove(gone)?.second?.close()
            changed = true
        }
        for ((key, lane) in lanes) {
            if (!mouths.containsKey(key)) {
                val socket = runCatching {
                    MulticastSocket(InetSocketAddress(lane.address, 0)).apply {
                        broadcast = true
                        timeToLive = 4
                        runCatching { networkInterface = lane.network }
                        lane.bindDatagram(this)
                    }
                }.getOrNull() ?: continue
                mouths[key] = lane to socket
                changed = true
            }
        }
        synchronized(joined) {
            val socket = ear
            if (socket != null && !socket.isClosed) {
                joined.retainAll(lanes.keys)
                for ((key, lane) in lanes) {
                    if (key in joined) continue
                    // Joining twice through the same interface fails, which is as good as joined.
                    runCatching { socket.joinGroup(InetSocketAddress(group, port), lane.network) }
                    joined += key
                }
            }
        }
        return changed
    }

    fun lanes(): List<Lane> = mouths.values.map { it.first }

    fun laneTo(address: InetAddress): Lane? = lanes().firstOrNull { address in it }

    suspend fun shout(beacon: ByteArray) = withContext(io) {
        for ((key, mouth) in mouths) {
            val (lane, socket) = mouth
            // Some routers swallow multicast, others broadcast; hardly any swallows both.
            val sent = send(socket, beacon, group) or send(socket, beacon, lane.broadcast)
            if (!sent) mouths.remove(key)?.second?.close()
        }
    }

    suspend fun whisper(beacon: ByteArray, to: InetAddress) = withContext(io) {
        val mouth = mouths.values.firstOrNull { to in it.first } ?: mouths.values.firstOrNull() ?: return@withContext
        send(mouth.second, beacon, to)
    }

    /** Knocks on every door of the network, for routers that swallow multicast and broadcast. */
    suspend fun sweep(beacon: ByteArray) = withContext(io) {
        for ((lane, socket) in mouths.values.toList()) {
            lane.neighbours().chunked(16).forEach { some ->
                some.forEach { send(socket, beacon, it) }
                delay(20)
            }
        }
    }

    private fun send(socket: MulticastSocket, bytes: ByteArray, to: InetAddress): Boolean = try {
        socket.send(DatagramPacket(bytes, bytes.size, to, port))
        true
    } catch (_: IOException) {
        false
    }

    fun stop() {
        ear?.close()
        mouths.values.forEach { it.second.close() }
        mouths.clear()
    }

    companion object {
        const val GROUP = "239.77.21.14"
    }
}
