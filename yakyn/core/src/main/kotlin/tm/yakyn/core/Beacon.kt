package tm.yakyn.core

import java.nio.ByteBuffer

/** Somebody whose public key we know. */
class KnownPeer(val id: PeerId, val publicKey: ByteArray)

/**
 * The small packet every phone shouts into the network: "somebody is here, knock on this port".
 *
 * It deliberately carries no name and no identity, because everybody hears it, also the people one
 * has blocked. [token] is random and changes with every start and every change of the block list.
 * The [marks] let exactly the people we chat with recognise us: each one is a hash of the token
 * with a secret only the two of us share.
 */
class Beacon(
    val token: Long,
    val port: Int,
    val contactsOnly: Boolean,
    val leaving: Boolean = false,
    val marks: List<Long> = emptyList(),
) {
    fun encode(): ByteArray {
        val shown = marks.take(MAX_MARKS)
        // Rounded up with noise, so the size does not tell how many people one talks to.
        val slots = (shown.size + 7) / 8 * 8
        val padded = (shown + List(slots - shown.size) { Crypto.random.nextLong() and MARK_MASK }).shuffled(Crypto.random)
        val buffer = ByteBuffer.allocate(HEADER + slots * MARK_SIZE)
        buffer.put(MAGIC).put(VERSION)
        buffer.put(((if (contactsOnly) 1 else 0) or (if (leaving) 2 else 0)).toByte())
        buffer.putShort(port.toShort()).putLong(token).put(slots.toByte())
        for (mark in padded) {
            buffer.putShort((mark ushr 32).toShort()).putInt(mark.toInt())
        }
        return buffer.array()
    }

    companion object {
        private val MAGIC = "YKN".encodeToByteArray()
        private const val VERSION: Byte = 1
        private const val HEADER = 3 + 1 + 1 + 2 + 8 + 1
        private const val MARK_SIZE = 6
        private const val MARK_MASK = 0xffff_ffff_ffffL
        const val MAX_MARKS = 200
        const val MAX_SIZE = HEADER + MAX_MARKS * MARK_SIZE

        fun mark(secret: ByteArray, token: Long): Long {
            val hash = Crypto.hmac(secret, ByteBuffer.allocate(8).putLong(token).array())
            return ByteBuffer.wrap(hash).long and MARK_MASK
        }

        fun decode(bytes: ByteArray, length: Int): Beacon? {
            if (length < HEADER || !bytes.copyOf(3).contentEquals(MAGIC) || bytes[3] != VERSION) return null
            val buffer = ByteBuffer.wrap(bytes, 4, length - 4)
            val flags = buffer.get().toInt()
            val port = buffer.short.toInt() and 0xffff
            val token = buffer.long
            val slots = buffer.get().toInt() and 0xff
            if (port == 0 || buffer.remaining() < slots * MARK_SIZE) return null
            val marks = List(slots) {
                ((buffer.short.toLong() and 0xffff) shl 32) or (buffer.int.toLong() and 0xffff_ffffL)
            }
            return Beacon(token, port, flags and 1 != 0, flags and 2 != 0, marks)
        }
    }
}
