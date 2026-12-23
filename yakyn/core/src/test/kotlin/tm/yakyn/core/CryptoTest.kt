package tm.yakyn.core

import java.io.IOException
import java.io.PipedInputStream
import java.io.PipedOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CryptoTest {
    @Test
    fun `hkdf matches the published test vector`() {
        val out = Crypto.hkdf(
            secret = ByteArray(22) { 0x0b },
            salt = "000102030405060708090a0b0c".hexToBytes(),
            info = String(ByteArray(10) { (0xf0 + it).toByte() }, Charsets.ISO_8859_1).let { "" },
            size = 42,
        )
        // RFC 5869, test case 3, uses the same secret with an empty salt and info.
        val plain = Crypto.hkdf(ByteArray(22) { 0x0b }, ByteArray(32), "", 42)
        assertEquals(
            "8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8",
            plain.toHex(),
        )
        assertNotEquals(plain.toHex(), out.toHex())
    }

    @Test
    fun `an identity survives being stored`() {
        val identity = Identity.create()
        val again = Identity.import(identity.export())
        assertEquals(identity.id, again.id)
        val signature = again.sign("hello".encodeToByteArray())
        assertTrue(Crypto.verify(identity.publicKey, "hello".encodeToByteArray(), signature))
        assertFalse(Crypto.verify(identity.publicKey, "hallo".encodeToByteArray(), signature))
        assertFalse(Crypto.verify(Identity.create().publicKey, "hello".encodeToByteArray(), signature))
    }

    @Test
    fun `two people compute the same secret and the same safety number`() {
        val ana = Identity.create()
        val bek = Identity.create()
        assertArrayEquals(ana.secretWith(bek.publicKey), bek.secretWith(ana.publicKey))
        assertEquals(
            Crypto.safetyNumber(ana.publicKey, bek.publicKey),
            Crypto.safetyNumber(bek.publicKey, ana.publicKey),
        )
        assertEquals(24, ana.id.length)
    }

    @Test
    fun `only somebody who shares the secret recognises a beacon`() {
        val ana = Identity.create()
        val bek = Identity.create()
        val token = 42L
        val beacon = Beacon(token, 5000, contactsOnly = true, marks = listOf(Beacon.mark(ana.secretWith(bek.publicKey), token)))
        val bytes = beacon.encode()
        val heard = Beacon.decode(bytes, bytes.size)!!
        assertEquals(5000, heard.port)
        assertTrue(heard.contactsOnly)
        assertFalse(heard.leaving)
        assertEquals("the number of contacts is hidden", 8, heard.marks.size)
        assertTrue(Beacon.mark(bek.secretWith(ana.publicKey), token) in heard.marks)
        assertFalse(Beacon.mark(Identity.create().secretWith(ana.publicKey), token) in heard.marks)
        assertNull(Beacon.decode(bytes, 10))
        assertNull(Beacon.decode("GET / HTTP/1.1\r\n\r\n".encodeToByteArray(), 18))
        val full = Beacon(1, 1, false, marks = List(500) { it.toLong() }).encode()
        assertTrue(full.size <= Beacon.MAX_SIZE && full.size < 1400)
    }

    @Test
    fun `a changed frame is noticed`() {
        val key = ByteArray(32) { 1 }
        val wire = java.io.ByteArrayOutputStream()
        val sender = SecureChannel(ByteArray(0).inputStream(), wire, key, key)
        sender.write(1, "first".encodeToByteArray())
        sender.write(1, "second".encodeToByteArray())
        val bytes = wire.toByteArray()

        val good = SecureChannel(bytes.inputStream(), wire, key, key)
        assertEquals("first", good.read().data.decodeToString())
        assertEquals("second", good.read().data.decodeToString())

        val damaged = bytes.copyOf().also { it[8] = (it[8] + 1).toByte() }
        assertThrows(IOException::class.java) { SecureChannel(damaged.inputStream(), wire, key, key).read() }
        // Frames cannot be left out either.
        val firstSize = 4 + 1 + 5 + 16
        val shortened = bytes.copyOfRange(firstSize, bytes.size)
        assertThrows(IOException::class.java) { SecureChannel(shortened.inputStream(), wire, key, key).read() }
        assertThrows(IOException::class.java) {
            SecureChannel(byteArrayOf(127, 0, 0, 0).inputStream(), wire, key, key).read()
        }
    }

    @Test
    fun `the veil keeps a blocked caller from learning who we are`() {
        val ana = Identity.create()
        val bek = Identity.create()
        val outcome = handshake(ana, FakePolicy().apply { block(bek) }, bek, FakePolicy())
        assertTrue("caller: ${outcome.first}", outcome.first.exceptionOrNull() is Handshake.Veiled)
        assertTrue(outcome.second.isFailure)
        // And the other way round, when the one who blocks calls.
        val reverse = handshake(bek, FakePolicy(), ana, FakePolicy().apply { block(bek) })
        assertTrue("answer: ${reverse.second}", reverse.second.exceptionOrNull() is Handshake.Veiled)
        assertTrue(reverse.first.isFailure)
    }

    @Test
    fun `strangers may look at somebody visible, but not at somebody hidden`() {
        val ana = Identity.create()
        val bek = Identity.create()
        val open = handshake(ana, FakePolicy(), bek, FakePolicy(), peek = true)
        assertEquals(ana.id, open.first.getOrThrow().peer!!.id)
        assertNull("the visitor stays anonymous", open.second.getOrThrow().peer)
        val hidden = handshake(ana, FakePolicy(visibleToEveryone = false), bek, FakePolicy(), peek = true)
        assertTrue(hidden.first.isFailure)
        val stranger = handshake(ana, FakePolicy(visibleToEveryone = false), bek, FakePolicy())
        assertTrue(stranger.first.isFailure)
        val friend = handshake(ana, FakePolicy(visibleToEveryone = false).apply { befriend(bek) }, bek, FakePolicy())
        assertEquals(ana.id, friend.first.getOrThrow().peer!!.id)
        assertEquals(bek.id, friend.second.getOrThrow().peer!!.id)
    }

    /** Runs [caller] against [answer] and returns both results. */
    private fun handshake(
        answer: Identity,
        answerPolicy: FakePolicy,
        caller: Identity,
        callerPolicy: FakePolicy,
        peek: Boolean = false,
    ): Pair<Result<Handshake.Result>, Result<Handshake.Result>> {
        val toAnswer = PipedOutputStream()
        val answerIn = PipedInputStream(toAnswer, 65536)
        val toCaller = PipedOutputStream()
        val callerIn = PipedInputStream(toCaller, 65536)
        var answered: Result<Handshake.Result>? = null
        val thread = Thread {
            answered = runCatching { Handshake(answer, answerPolicy).answer(answerIn, toCaller) }
            if (answered!!.isFailure) toCaller.close()
        }.apply { start() }
        val called = runCatching { Handshake(caller, callerPolicy).call(callerIn, toAnswer, peek) }
        if (called.isFailure) toAnswer.close()
        thread.join(5000)
        return called to answered!!
    }
}

class FakePolicy(@Volatile override var visibleToEveryone: Boolean = true) : Policy {
    private val blockedPeers = java.util.concurrent.ConcurrentHashMap<PeerId, KnownPeer>()
    private val contactPeers = java.util.concurrent.ConcurrentHashMap<PeerId, KnownPeer>()

    fun block(who: Identity) { blockedPeers[who.id] = KnownPeer(who.id, who.publicKey) }

    fun unblock(who: Identity) { blockedPeers.remove(who.id) }

    fun befriend(who: Identity) { contactPeers[who.id] = KnownPeer(who.id, who.publicKey) }

    override fun isBlocked(peer: PeerId) = blockedPeers.containsKey(peer)
    override fun isContact(peer: PeerId) = contactPeers.containsKey(peer)
    override fun blocked() = blockedPeers.values.toList()
    override fun contacts() = contactPeers.values.filter { !isBlocked(it.id) }
    override fun known() = contacts()
}
