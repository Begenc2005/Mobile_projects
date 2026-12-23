package tm.yakyn.core

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Encrypted frames in both directions. Reading and writing may happen on different threads. */
class SecureChannel internal constructor(
    input: InputStream,
    output: OutputStream,
    sendKey: ByteArray,
    receiveKey: ByteArray,
) {
    class Frame(val type: Byte, val data: ByteArray)

    private val input = DataInputStream(input.buffered(64 * 1024))
    private val output = DataOutputStream(output.buffered(64 * 1024))
    private val sealing = Direction(sendKey, Cipher.ENCRYPT_MODE)
    private val opening = Direction(receiveKey, Cipher.DECRYPT_MODE)

    fun write(type: Byte, data: ByteArray, flush: Boolean = true) {
        val sealed = sealing.run(byteArrayOf(type), data)
        output.writeInt(sealed.size)
        output.write(sealed)
        if (flush) output.flush()
    }

    fun flush() = output.flush()

    fun read(): Frame {
        val size = input.readInt()
        if (size !in 17..MAX_FRAME) throw IOException("frame of $size bytes")
        val sealed = ByteArray(size).also(input::readFully)
        val open = try {
            opening.run(sealed)
        } catch (e: java.security.GeneralSecurityException) {
            throw IOException("damaged frame", e)
        }
        return Frame(open[0], open.copyOfRange(1, open.size))
    }

    private class Direction(key: ByteArray, private val mode: Int) {
        private val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        private val key = SecretKeySpec(key, "AES")
        private var counter = 0L

        fun run(vararg parts: ByteArray): ByteArray {
            // Every frame has its own number, so frames can be neither repeated nor reordered.
            val iv = ByteBuffer.allocate(12).putInt(0).putLong(counter++).array()
            cipher.init(mode, key, GCMParameterSpec(128, iv))
            val out = ByteArray(cipher.getOutputSize(parts.sumOf { it.size }))
            var at = 0
            for (part in parts) at += cipher.update(part, 0, part.size, out, at)
            at += cipher.doFinal(out, at)
            return if (at == out.size) out else out.copyOf(at)
        }
    }

    companion object {
        const val TEXT: Byte = 1
        const val BULK: Byte = 2
        const val MAX_FRAME = 4 * 1024 * 1024
    }
}

/** Who may see and reach us. Asked from several threads, so answers come from memory. */
interface Policy {
    val visibleToEveryone: Boolean

    fun isBlocked(peer: PeerId): Boolean

    /** Somebody we chat with. */
    fun isContact(peer: PeerId): Boolean

    fun blocked(): List<KnownPeer>

    fun contacts(): List<KnownPeer>

    /** Everybody we have ever met and not blocked. */
    fun known(): List<KnownPeer>
}

/**
 * How two phones get to know each other.
 *
 * 1. Both send a fresh key; everything after that is encrypted.
 * 2. Both send their veil: hashes of the people they have blocked. Whoever finds itself in there
 *    leaves without a word, so a blocked person's app never learns whom it has met.
 * 3. The caller introduces itself, or, in the "only my contacts" mode towards strangers, just peeks.
 * 4. The called side answers with its identity, but only if its settings let the caller see it.
 */
internal class Handshake(private val identity: Identity, private val policy: Policy) {
    /** The other side has blocked us, or left at exactly that point. */
    class Veiled : IOException("not for us")

    class Refused(message: String) : IOException(message)

    class Result(
        val channel: SecureChannel,
        /** Null when the caller only peeked. */
        val peer: KnownPeer?,
    )

    fun call(input: InputStream, output: OutputStream, peek: Boolean): Result {
        val session = Session(input, output, caller = true)
        session.exchangeVeils()
        if (peek) {
            session.channel.write(PEEK, ByteArray(0))
        } else {
            session.introduce()
        }
        val peer = try {
            session.meet()
        } catch (e: EOFException) {
            throw Refused("they do not want to be seen")
        }
        if (policy.isBlocked(peer.id)) throw Refused("blocked by us")
        return Result(session.channel, peer)
    }

    fun answer(input: InputStream, output: OutputStream): Result {
        val session = Session(input, output, caller = false)
        session.exchangeVeils()
        val peer = session.meet(peekAllowed = true)
        val welcome = when {
            peer == null -> policy.visibleToEveryone
            policy.isBlocked(peer.id) -> false
            else -> policy.visibleToEveryone || policy.isContact(peer.id)
        }
        if (!welcome) throw Refused("not visible for them")
        session.introduce()
        return Result(session.channel, peer)
    }

    private inner class Session(input: InputStream, output: OutputStream, private val caller: Boolean) {
        private val transcript: ByteArray
        private val veilKey: ByteArray
        val channel: SecureChannel

        init {
            val fresh = Crypto.newKeyPair()
            val ours = MAGIC + Crypto.encode(fresh.public) + Crypto.randomBytes(16)
            output.write(ours)
            output.flush()
            val theirs = ByteArray(ours.size).also { DataInputStream(input).readFully(it) }
            if (!theirs.copyOf(MAGIC.size).contentEquals(MAGIC)) throw IOException("somebody else's protocol")
            transcript = if (caller) Crypto.sha256(ours, theirs) else Crypto.sha256(theirs, ours)
            val theirKey = theirs.copyOfRange(MAGIC.size, MAGIC.size + Crypto.PUBLIC_KEY_SIZE)
            val secret = try {
                Crypto.agree(fresh.private, theirKey)
            } catch (e: Exception) {
                throw IOException("bad key", e)
            }
            val keys = Crypto.hkdf(secret, transcript, "yakyn channel", 96)
            val callerKey = keys.copyOfRange(0, 32)
            val answerKey = keys.copyOfRange(32, 64)
            veilKey = keys.copyOfRange(64, 96)
            channel = SecureChannel(
                input,
                output,
                sendKey = if (caller) callerKey else answerKey,
                receiveKey = if (caller) answerKey else callerKey,
            )
        }

        /**
         * The caller goes first. The other side sends its own veil only after looking at the
         * caller's, so receiving one also means "I am not on your list".
         */
        fun exchangeVeils() {
            if (caller) {
                channel.write(VEIL, veil())
                look(channel.read())
            } else {
                look(channel.read())
                channel.write(VEIL, veil())
            }
        }

        private fun hash(publicKey: ByteArray) = Crypto.hmac(veilKey, publicKey).copyOf(HASH_SIZE)

        private fun veil(): ByteArray {
            val hashes = policy.blocked().map { hash(it.publicKey) }
            val slots = hashes.size / 16 * 16 + 16
            return (hashes + List(slots - hashes.size) { Crypto.randomBytes(HASH_SIZE) })
                .shuffled(Crypto.random)
                .fold(ByteArray(0), ByteArray::plus)
        }

        private fun look(frame: SecureChannel.Frame) {
            if (frame.type != VEIL) throw IOException("expected a veil")
            val own = hash(identity.publicKey)
            val hit = (0 until frame.data.size / HASH_SIZE).any { slot ->
                (0 until HASH_SIZE).all { frame.data[slot * HASH_SIZE + it] == own[it] }
            }
            if (hit) throw Veiled()
        }

        private fun statement(byCaller: Boolean) =
            (if (byCaller) "yakyn caller" else "yakyn answer").encodeToByteArray() + transcript

        fun introduce() =
            channel.write(INTRODUCTION, identity.publicKey + identity.sign(statement(caller)))

        fun meet(): KnownPeer = meet(peekAllowed = false)!!

        fun meet(peekAllowed: Boolean): KnownPeer? {
            val frame = channel.read()
            if (peekAllowed && frame.type == PEEK) return null
            if (frame.type != INTRODUCTION || frame.data.size <= Crypto.PUBLIC_KEY_SIZE) {
                throw IOException("expected an introduction")
            }
            val key = frame.data.copyOf(Crypto.PUBLIC_KEY_SIZE)
            val signature = frame.data.copyOfRange(Crypto.PUBLIC_KEY_SIZE, frame.data.size)
            if (!Crypto.verify(key, statement(!caller), signature)) throw IOException("wrong signature")
            if (key.contentEquals(identity.publicKey)) throw Refused("that is me")
            return KnownPeer(Crypto.peerId(key), key)
        }
    }

    private companion object {
        val MAGIC = "YAKYN1".encodeToByteArray()
        const val HASH_SIZE = 8
        const val VEIL: Byte = 10
        const val PEEK: Byte = 11
        const val INTRODUCTION: Byte = 12
    }
}
