package tm.yakyn.core

import java.io.EOFException
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Somebody who is here right now. */
data class Presence(
    val id: PeerId,
    val publicKey: ByteArray,
    val profile: ProfileCard,
    val address: InetAddress,
    /** False for people we only see but have not introduced ourselves to. */
    val linked: Boolean,
) {
    override fun equals(other: Any?) =
        other is Presence && id == other.id && profile == other.profile && address == other.address && linked == other.linked

    override fun hashCode() = id.hashCode()
}

/** What the mesh tells the rest of the app. Calls for one link arrive in order. */
interface MeshListener {
    suspend fun onLinkUp(link: Link) {}

    suspend fun onLinkDown(peer: PeerId) {}

    /** We looked at somebody without introducing ourselves. The link closes soon after. */
    suspend fun onPeek(link: Link) {}

    suspend fun onWire(link: Link, wire: Wire) {}

    suspend fun onBulk(link: Link, transfer: Int, offset: Long, data: ByteArray) {}
}

/**
 * Finds the other phones, keeps one line open to each of them and hands messages over.
 *
 * There is no server and no fixed role: every phone shouts beacons, answers the ones it hears and
 * waits for calls. All decisions are taken in [brain], one after the other, so there is nothing to
 * lock.
 */
class Mesh(
    private val identity: Identity,
    private val policy: Policy,
    private val lan: Lan,
    private val listener: MeshListener,
    private val profile: () -> ProfileCard,
    private val lastAddresses: () -> List<InetAddress> = { emptyList() },
    private val discoveryPort: Int = DISCOVERY_PORT,
) {
    private val threads = AtomicInteger()
    private val io = Executors.newCachedThreadPool { task ->
        Thread(null, task, "yakyn-${threads.incrementAndGet()}", 256 * 1024).apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val brain = io.limitedParallelism(1)
    private var scope: CoroutineScope? = null
    private var discovery: Discovery? = null
    private var server: ServerSocket? = null

    /** A beacon we have heard, by its token. */
    private class Seen(val token: Long, @Volatile var address: InetAddress, var port: Int) {
        val since = System.nanoTime()
        var heardAt = since
        var contactsOnly = false
        var recognised: PeerId? = null
        var busy = false
        var failures = 0
        var restUntil = 0L
        var peeked: Presence? = null
        var whisperedAt = 0L
    }

    private val seen = HashMap<Long, Seen>()
    private val secrets = HashMap<PeerId, ByteArray>()
    private val ownTokens = ArrayDeque<Long>()

    @Volatile private var token = Crypto.random.nextLong()

    private val _links = MutableStateFlow<Map<PeerId, Link>>(emptyMap())

    /** The open lines, by peer. */
    val links: StateFlow<Map<PeerId, Link>> = _links

    private val _present = MutableStateFlow<Map<PeerId, Presence>>(emptyMap())

    /** Everybody who is here and may be shown. */
    val present: StateFlow<Map<PeerId, Presence>> = _present

    private val _lanes = MutableStateFlow<List<Lane>>(emptyList())
    val lanes: StateFlow<List<Lane>> = _lanes

    /** True while somebody is looking at the app: look harder, answer faster. */
    @Volatile var eager = true
        set(value) {
            val woken = value && !field
            field = value
            if (woken) hurry()
        }

    private val impatience = Channel<Unit>(Channel.CONFLATED)
    val port: Int get() = server?.localPort ?: 0

    fun start() {
        if (scope != null) return
        val scope = CoroutineScope(SupervisorJob() + io).also { this.scope = it }
        val server = ServerSocket(0, 64).also { this.server = it }
        val discovery = Discovery(lan, discoveryPort, io) { beacon, address ->
            scope.launch(brain) { heard(beacon, address) }
        }.also { this.discovery = it }
        synchronized(ownTokens) { ownTokens.addLast(token) }
        discovery.start(scope)
        scope.launch(io) { acceptCalls(server) }
        scope.launch { shoutForever(discovery) }
        scope.launch { tidyForever() }
    }

    fun stop() {
        val scope = scope ?: return
        this.scope = null
        val discovery = discovery
        val goodbye = beacon(leaving = true)
        _links.value.values.forEach(Link::close)
        runCatching { server?.close() }
        CoroutineScope(io).launch {
            discovery?.shout(goodbye)
            discovery?.stop()
            scope.cancel()
        }
        _links.value = emptyMap()
        _present.value = emptyMap()
        seen.clear()
    }

    // ---- What the app can ask for ----

    fun link(peer: PeerId): Link? = _links.value[peer]?.takeIf { it.isOpen }

    fun send(peer: PeerId, wire: Wire): Boolean = link(peer)?.send(wire) == true

    /** The user changed who may see them: start over with a new token and drop who may no longer. */
    fun policyChanged() {
        val scope = scope ?: return
        scope.launch(brain) {
            token = Crypto.random.nextLong()
            synchronized(ownTokens) {
                ownTokens.addLast(token)
                if (ownTokens.size > 8) ownTokens.removeFirst()
            }
            for ((id, link) in _links.value) {
                if (welcome(id)) link.send(Wire.Token(token)) else link.close()
            }
            _present.update { all -> all.filterKeys { !policy.isBlocked(it) } }
            seen.values.forEach {
                it.restUntil = 0
                if (it.peeked?.let { peer -> policy.isBlocked(peer.id) } == true) it.peeked = null
            }
            hurry()
        }
    }

    private fun welcome(peer: PeerId) =
        !policy.isBlocked(peer) && (policy.visibleToEveryone || policy.isContact(peer))

    fun profileChanged() {
        val card = profile()
        _links.value.values.forEach { it.send(Wire.Profile(card)) }
    }

    /** Networks appeared or went away. */
    fun networkChanged() {
        scope?.launch(brain) {
            refreshLanes()
            hurry()
        }
    }

    /** Knocks on one particular door, for networks where the phones cannot hear each other. */
    fun knock(address: InetAddress) {
        scope?.launch { discovery?.whisper(beacon(), address) }
    }

    /** Introduces us to somebody we have only looked at so far. */
    fun reach(peer: PeerId) {
        scope?.launch(brain) {
            if (link(peer) != null) return@launch
            val door = seen.values.filter { it.peeked?.id == peer }.maxByOrNull { it.heardAt }
            if (door != null) call(door) else hurry()
        }
    }

    fun hurry() {
        impatience.trySend(Unit)
    }

    // ---- Beacons ----

    private fun beacon(leaving: Boolean = false): ByteArray {
        val token = token
        val marks = policy.contacts().shuffled().take(Beacon.MAX_MARKS)
            .mapNotNull { peer -> secret(peer)?.let { Beacon.mark(it, token) } }
        return Beacon(token, port, !policy.visibleToEveryone, leaving, marks).encode()
    }

    private fun secret(peer: KnownPeer): ByteArray? = synchronized(secrets) {
        secrets[peer.id] ?: runCatching { identity.secretWith(peer.publicKey) }.getOrNull()?.also { secrets[peer.id] = it }
    }

    private suspend fun shoutForever(discovery: Discovery) {
        var round = 0
        var sweptAt = 0L
        while (scope != null) {
            if (withContext(brain) { refreshLanes() }) {
                round = 0
                sweptAt = 0
            }
            val beacon = beacon()
            discovery.shout(beacon)
            for (address in lastAddresses()) {
                if (_links.value.values.none { it.address == address }) discovery.whisper(beacon, address)
            }
            val now = System.nanoTime()
            if (eager && (sweptAt == 0L || now - sweptAt > SWEEP_EVERY)) {
                sweptAt = now
                discovery.sweep(beacon)
            }
            val pause = when {
                round < 4 -> 700L
                eager -> 3_000L
                else -> 15_000L
            }
            round++
            if (withTimeoutOrNull(pause) { impatience.receive() } != null) round = 0
        }
    }

    /** Only called from [brain]. Returns whether we are part of other networks than before. */
    private fun refreshLanes(): Boolean {
        val discovery = discovery ?: return false
        discovery.refresh()
        val lanes = discovery.lanes()
        val changed = lanes.map { it.key } != _lanes.value.map { it.key }
        if (changed) _lanes.value = lanes
        // A line over a network we are no longer part of will never say goodbye by itself.
        for (link in _links.value.values) {
            if (lanes.none { it.address == link.localAddress }) link.close()
        }
        return changed
    }

    private fun isOwn(token: Long) = synchronized(ownTokens) { token in ownTokens }

    private suspend fun heard(beacon: Beacon, address: InetAddress) {
        if (isOwn(beacon.token)) return
        if (beacon.leaving) {
            seen.remove(beacon.token)?.peeked?.let { gone -> if (link(gone.id) == null) _present.update { it - gone.id } }
            return
        }
        val now = System.nanoTime()
        val known = seen[beacon.token]
        val entry = known ?: Seen(beacon.token, address, beacon.port).also { seen[beacon.token] = it }
        entry.heardAt = now
        entry.address = address
        entry.port = beacon.port
        entry.contactsOnly = beacon.contactsOnly
        if (known == null || now - entry.whisperedAt > WHISPER_EVERY) {
            // They may not hear our shouting, so answer them directly.
            entry.whisperedAt = now
            discovery?.whisper(beacon(), address)
        }
        if (_links.value.values.any { it.token == beacon.token && it.isOpen }) return
        entry.recognised = recognise(beacon)?.id
        entry.peeked?.let { peer ->
            if (link(peer.id) == null && !policy.isBlocked(peer.id)) _present.update { it + (peer.id to peer) }
        }
        approach(entry)
    }

    private enum class Manner { Introduce, Peek, Stay }

    /**
     * How to meet somebody. This is asked again right before every call, because the user may have
     * hidden in the meantime.
     */
    private fun manner(entry: Seen): Manner {
        val friend = entry.recognised?.takeIf { !policy.isBlocked(it) }
        val introduced = entry.peeked?.id?.let { policy.isContact(it) && !policy.isBlocked(it) } == true
        return when {
            introduced || friend != null && (policy.visibleToEveryone || policy.isContact(friend)) -> Manner.Introduce
            // They only talk to their contacts, and we are not one of them.
            entry.contactsOnly -> Manner.Stay
            policy.visibleToEveryone -> Manner.Introduce
            entry.peeked == null -> Manner.Peek
            else -> Manner.Stay
        }
    }

    private fun recognise(beacon: Beacon): KnownPeer? {
        if (beacon.marks.isEmpty()) return null
        val marks = beacon.marks.toHashSet()
        return policy.known().firstOrNull { peer -> secret(peer)?.let { Beacon.mark(it, beacon.token) in marks } == true }
    }

    /** Both sides hear each other; the one with the smaller token calls, the other one waits a bit. */
    private fun approach(entry: Seen) {
        val now = System.nanoTime()
        val manner = manner(entry)
        if (entry.busy || now < entry.restUntil || manner == Manner.Stay) return
        val patience = entry.since + (if (token < entry.token || manner == Manner.Peek) 0 else POLITE_WAIT) - now
        if (patience <= 0) return call(entry)
        entry.busy = true
        scope?.launch(brain) {
            delay(patience / 1_000_000)
            entry.busy = false
            if (_links.value.values.none { it.token == entry.token && it.isOpen }) call(entry)
        }
    }

    // ---- Lines ----

    private fun call(entry: Seen) {
        val manner = manner(entry)
        if (entry.busy || manner == Manner.Stay) return
        val peek = manner == Manner.Peek
        entry.busy = true
        scope?.launch(io) {
            var rest = 0L
            var failed = false
            try {
                val socket = Socket()
                try {
                    discovery?.laneTo(entry.address)?.let { lane -> runCatching { lane.bindSocket(socket) } }
                    socket.tcpNoDelay = true
                    socket.connect(InetSocketAddress(entry.address, entry.port), CONNECT_TIMEOUT)
                    socket.soTimeout = HANDSHAKE_TIMEOUT
                    val result = Handshake(identity, policy).call(socket.getInputStream(), socket.getOutputStream(), peek)
                    settle(socket, result, called = true, peeking = peek, entry)
                } catch (e: Throwable) {
                    runCatching { socket.close() }
                    throw e
                }
            } catch (_: Handshake.Veiled) {
                rest = Long.MAX_VALUE / 4
            } catch (_: Handshake.Refused) {
                rest = REFUSED_REST
            } catch (_: EOFException) {
                rest = REFUSED_REST
            } catch (_: IOException) {
                failed = true
            } catch (_: java.security.GeneralSecurityException) {
                failed = true
            }
            launch(brain) {
                entry.busy = false
                if (failed) {
                    entry.failures = (entry.failures + 1).coerceAtMost(5)
                    rest = 1_000_000_000L shl entry.failures
                } else {
                    entry.failures = 0
                }
                entry.restUntil = System.nanoTime() + rest
            }
        }
    }

    private fun acceptCalls(server: ServerSocket) {
        while (true) {
            val socket = try {
                server.accept()
            } catch (_: IOException) {
                return
            }
            scope?.launch(io) {
                try {
                    socket.tcpNoDelay = true
                    socket.soTimeout = HANDSHAKE_TIMEOUT
                    val result = Handshake(identity, policy).answer(socket.getInputStream(), socket.getOutputStream())
                    settle(socket, result, called = false, peeking = false, entry = null)
                } catch (_: IOException) {
                    runCatching { socket.close() }
                } catch (_: java.security.GeneralSecurityException) {
                    runCatching { socket.close() }
                }
            } ?: runCatching { socket.close() }
        }
    }

    /** Exchanges names and turns the socket into a [Link]. */
    private fun settle(socket: Socket, result: Handshake.Result, called: Boolean, peeking: Boolean, entry: Seen?) {
        val channel = result.channel
        // Somebody who peeks stays anonymous and says nothing about themselves.
        if (!peeking) {
            val hello: Wire = Wire.Hello(token, System.currentTimeMillis(), profile())
            channel.write(SecureChannel.TEXT, Wire.json.encodeToString(Wire.serializer(), hello).encodeToByteArray())
        }
        val hello = if (result.peer != null) {
            Wire.decode(channel.read().data.decodeToString()) as? Wire.Hello ?: throw IOException("no hello")
        } else {
            null
        }
        socket.soTimeout = 0
        val link = Link(
            peer = result.peer,
            peeking = peeking,
            called = called,
            token = hello?.token ?: 0,
            profile = hello?.profile,
            clockOffset = if (hello != null) System.currentTimeMillis() - hello.now else 0,
            socket = socket,
            channel = channel,
        )
        val scope = scope
        if (scope == null) {
            link.close()
            return
        }
        scope.launch(brain) {
            when {
                peeking -> peeked(link, entry!!)
                link.peer == null -> visited(link)
                else -> settled(link)
            }
        }
    }

    private suspend fun peeked(link: Link, entry: Seen) {
        val peer = link.peer!!
        val presence = Presence(peer.id, peer.publicKey, link.profile!!, link.address, linked = false)
        entry.peeked = presence
        if (this.link(peer.id) == null) _present.update { it + (peer.id to presence) }
        begin(link) {}
        scope?.launch { listener.onPeek(link) }
        closeLater(link)
    }

    /** Somebody looks at our profile without saying who they are. */
    private fun visited(link: Link) {
        begin(link) {}
        closeLater(link)
    }

    private fun closeLater(link: Link) {
        scope?.launch {
            delay(PEEK_TIME)
            link.close()
        }
    }

    private suspend fun settled(link: Link) {
        val id = link.id
        val old = _links.value[id]?.takeIf { it.isOpen }
        if (old != null) {
            val together = link.openedAt - old.openedAt < TOGETHER
            if (together && old.token == link.token) {
                // Both called each other at the same moment. Both keep the line of the smaller id.
                val oldPreferred = old.called == (identity.id < id)
                val newPreferred = link.called == (identity.id < id)
                if (oldPreferred && !newPreferred) {
                    link.close()
                    return
                }
            } else if (old.token == link.token && old.answers()) {
                link.close()
                return
            }
        }
        // The settings may have changed while we were shaking hands.
        if (!welcome(id)) {
            link.close()
            return
        }
        _links.update { it + (id to link) }
        old?.close()
        val presence = Presence(id, link.peer!!.publicKey, link.profile!!, link.address, linked = true)
        _present.update { it + (id to presence) }
        listener.onLinkUp(link)
        begin(link) {
            scope?.launch(brain) {
                if (_links.value[id] === link) {
                    _links.update { it - id }
                    // Without the line we no longer know. Beacons will bring them back if they are here.
                    _present.update { it - id }
                    seen.values.forEach { if (it.token == link.token) it.restUntil = 0 }
                    listener.onLinkDown(id)
                    hurry()
                }
            }
        }
    }

    private fun begin(link: Link, onClosed: () -> Unit) {
        val scope = scope ?: return link.close()
        link.start(
            scope = scope,
            io = io,
            pause = { if (eager) 6_000L else 25_000L },
            onWire = { wire ->
                if (wire is Wire.Profile && link.peer != null) {
                    _present.update { all ->
                        all[link.id]?.let { all + (link.id to it.copy(profile = wire.profile)) } ?: all
                    }
                }
                listener.onWire(link, wire)
            },
            onBulk = { transfer, offset, data -> listener.onBulk(link, transfer, offset, data) },
            onClosed = onClosed,
        )
    }

    private suspend fun tidyForever() {
        while (true) {
            delay(2_000)
            scope?.launch(brain) {
                val now = System.nanoTime()
                val old = seen.values.filter { now - it.heardAt > FORGET_AFTER && !it.busy }
                for (entry in old) {
                    seen.remove(entry.token)
                    val gone = entry.peeked ?: continue
                    if (link(gone.id) == null) _present.update { it - gone.id }
                }
            }
        }
    }

    companion object {
        const val DISCOVERY_PORT = 47_771
        private const val CONNECT_TIMEOUT = 4_000
        private const val HANDSHAKE_TIMEOUT = 6_000
        private const val POLITE_WAIT = 1_200_000_000L
        private const val TOGETHER = 8_000_000_000L
        private const val WHISPER_EVERY = 10_000_000_000L
        private const val SWEEP_EVERY = 45_000_000_000L
        private const val REFUSED_REST = 60_000_000_000L
        private const val FORGET_AFTER = 40_000_000_000L
        private const val PEEK_TIME = 20_000L
    }
}
