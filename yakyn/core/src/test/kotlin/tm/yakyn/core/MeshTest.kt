package tm.yakyn.core

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Several complete phones in one process, talking over real sockets. */
class MeshTest {
    private val phones = CopyOnWriteArrayList<Phone>()
    private val port = 40_000 + nextPort.incrementAndGet() + (System.nanoTime() % 5_000).toInt()

    private inner class Phone(
        val name: String,
        val identity: Identity = Identity.create(),
        val policy: FakePolicy = FakePolicy(),
    ) : MeshListener {
        val wires = CopyOnWriteArrayList<Pair<PeerId, Wire>>()
        val bytes = AtomicInteger()
        val ups = AtomicInteger()
        val downs = AtomicInteger()
        var card = ProfileCard(name)
        val mesh = Mesh(identity, policy, loopback, this, { card }, discoveryPort = port)

        init {
            phones += this
            mesh.start()
        }

        override suspend fun onLinkUp(link: Link) { ups.incrementAndGet() }

        override suspend fun onLinkDown(peer: PeerId) { downs.incrementAndGet() }

        override suspend fun onWire(link: Link, wire: Wire) { wires += link.id to wire }

        override suspend fun onBulk(link: Link, transfer: Int, offset: Long, data: ByteArray) { bytes.addAndGet(data.size) }

        fun state() = "$name sees ${mesh.present.value.values.map { it.profile.name to it.linked }}, " +
            "lines to ${mesh.links.value.values.map { it.profile?.name to it.isOpen }}"

        fun sees(other: Phone) = mesh.present.value.containsKey(other.identity.id)

        fun linkedTo(other: Phone) = mesh.link(other.identity.id) != null
    }

    @After
    fun switchOff() = phones.forEach { it.mesh.stop() }

    private fun until(what: String, seconds: Int = 15, condition: () -> Boolean) = runBlocking {
        repeat(seconds * 20) {
            if (condition()) return@runBlocking
            delay(50)
        }
        throw AssertionError("still waiting for: $what\n" + phones.joinToString("\n") { it.state() })
    }

    /** Checks that something stays the way it is. */
    private fun always(what: String, seconds: Int = 4, condition: () -> Boolean) = runBlocking {
        repeat(seconds * 20) {
            assertTrue("not true any more: $what", condition())
            delay(50)
        }
    }

    @Test
    fun `everybody on the network finds everybody, with one line each`() {
        val all = List(6) { Phone("phone $it") }
        until("all lines") { all.all { a -> all.all { b -> a === b || a.linkedTo(b) } } }
        for (a in all) for (b in all) {
            if (a !== b) assertEquals(b.name, a.mesh.present.value[b.identity.id]!!.profile.name)
        }
        always("the lines stay") { all.all { a -> all.all { b -> a === b || a.linkedTo(b) } } }
        val ana = all[0]
        val bek = all[1]
        assertTrue(ana.mesh.send(bek.identity.id, Wire.Typing(activity = Activity.Typing)))
        until("the message") { bek.wires.any { it.first == ana.identity.id && it.second is Wire.Typing } }
        until("a round trip time") { ana.mesh.link(bek.identity.id)!!.roundTrip.value >= 0 }
    }

    @Test
    fun `a blocked person sees nobody, before and after`() {
        val ana = Phone("Ana")
        val bek = Phone("Bek")
        val jan = Phone("Jan")
        until("lines") { ana.linkedTo(bek) && bek.linkedTo(ana) && jan.linkedTo(ana) }

        ana.policy.block(bek.identity)
        ana.mesh.policyChanged()
        until("gone") { !bek.sees(ana) && !ana.sees(bek) }
        always("Bek stays blind", 6) { !bek.sees(ana) && !ana.sees(bek) }
        assertFalse(bek.mesh.send(ana.identity.id, Wire.Typing(activity = Activity.Typing)))
        until("others are not affected") { jan.linkedTo(ana) && ana.linkedTo(jan) && bek.linkedTo(jan) }

        ana.policy.unblock(bek.identity)
        ana.mesh.policyChanged()
        until("back again") { bek.linkedTo(ana) && ana.linkedTo(bek) }
    }

    @Test
    fun `somebody hidden is only seen by contacts, and still sees everybody`() {
        val friend = Identity.create()
        val hidden = Phone("Hidden", policy = FakePolicy(visibleToEveryone = false).apply { befriend(friend) })
        val bek = Phone("Friend", friend, FakePolicy().apply { befriend(hidden.identity) })
        val stranger = Phone("Stranger")
        until("the friend") { bek.linkedTo(hidden) && hidden.linkedTo(bek) }
        until("the stranger is visible") { hidden.sees(stranger) }
        assertFalse(hidden.mesh.present.value[stranger.identity.id]!!.linked)
        always("the stranger sees nothing") { !stranger.sees(hidden) && hidden.sees(stranger) }

        // Writing to somebody makes them a contact, and contacts may see us.
        hidden.policy.befriend(stranger.identity)
        hidden.mesh.policyChanged()
        hidden.mesh.reach(stranger.identity.id)
        until("introduced") { stranger.linkedTo(hidden) && hidden.linkedTo(stranger) }
    }

    @Test
    fun `hiding makes one disappear for strangers`() {
        val ana = Phone("Ana")
        val bek = Phone("Bek")
        until("lines") { ana.linkedTo(bek) && bek.linkedTo(ana) }
        ana.policy.visibleToEveryone = false
        ana.mesh.policyChanged()
        until("gone for Bek, Bek still visible for Ana") { !bek.sees(ana) && ana.sees(bek) }
        always("still gone") { !bek.sees(ana) }
        ana.policy.visibleToEveryone = true
        ana.mesh.policyChanged()
        until("back") { bek.linkedTo(ana) }
    }

    @Test
    fun `somebody who restarts is found again`() {
        val ana = Phone("Ana")
        val bek = Phone("Bek")
        until("lines") { ana.linkedTo(bek) && bek.linkedTo(ana) }
        bek.mesh.stop()
        until("gone") { !ana.sees(bek) }
        assertEquals(1, ana.downs.get())
        val again = Phone("Bek again", bek.identity)
        until("found") { ana.linkedTo(again) && again.linkedTo(ana) }
        assertEquals("Bek again", ana.mesh.present.value[bek.identity.id]!!.profile.name)
        assertEquals(2, ana.ups.get())
    }

    @Test
    fun `words overtake files and profiles travel`() = runBlocking {
        val ana = Phone("Ana")
        val bek = Phone("Bek")
        until("lines") { ana.linkedTo(bek) && bek.linkedTo(ana) }
        val link = ana.mesh.link(bek.identity.id)!!
        val piece = ByteArray(64 * 1024)
        repeat(320) {
            link.sendBulk(1, it * 65536L, piece)
            if (it == 100) link.send(Wire.Got("in between"))
        }
        until("the file") { bek.bytes.get() == 320 * 65536 }
        assertTrue(bek.wires.any { (it.second as? Wire.Got)?.id == "in between" })
        ana.card = ana.card.copy(name = "Ana Maria", rev = 2)
        ana.mesh.profileChanged()
        until("the new name") { bek.mesh.present.value[ana.identity.id]?.profile?.name == "Ana Maria" }
        assertNotNull(bek.mesh.link(ana.identity.id))
        Unit
    }

    @Test
    fun `every phone knows its networks right after the start`() {
        repeat(12) { Phone("phone $it") }
        until("the networks", 5) { phones.all { it.mesh.lanes.value.isNotEmpty() } }
        always("they stay known", 2) { phones.all { it.mesh.lanes.value.isNotEmpty() } }
    }

    @Test
    fun `lanes know their neighbours`() {
        val address = InetAddress.getByName("192.168.1.20") as Inet4Address
        val lane = Lane(NetworkInterface.getByName("lo"), address, 24)
        assertEquals("192.168.1.255", lane.broadcast.hostAddress)
        assertTrue(InetAddress.getByName("192.168.1.77") in lane)
        assertFalse(InetAddress.getByName("192.168.2.77") in lane)
        val neighbours = lane.neighbours().toList()
        assertEquals(253, neighbours.size)
        assertFalse(address in neighbours)
        assertEquals(0, Lane(lane.network, address, 16).neighbours().count())
    }

    private companion object {
        val nextPort = AtomicInteger()
        val loopback = Lan {
            listOf(Lane(NetworkInterface.getByName("lo"), InetAddress.getByName("127.0.0.1") as Inet4Address, 8))
        }
    }
}
