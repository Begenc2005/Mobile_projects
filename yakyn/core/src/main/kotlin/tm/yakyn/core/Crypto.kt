package tm.yakyn.core

import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Somebody's identity: a short fingerprint of their public key. */
typealias PeerId = String

/** The few primitives everything else is built from. All of them exist on every Android since 8. */
object Crypto {
    const val PUBLIC_KEY_SIZE = 65
    private const val CURVE = "secp256r1"

    /** What an X.509 encoded P-256 key starts with; the 65 bytes of the point follow. */
    private val header = "3059301306072a8648ce3d020106082a8648ce3d030107034200".hexToBytes()
    private const val BASE32 = "abcdefghijklmnopqrstuvwxyz234567"

    val random = SecureRandom()

    fun randomBytes(size: Int) = ByteArray(size).also(random::nextBytes)

    fun newKeyPair(): KeyPair =
        KeyPairGenerator.getInstance("EC").run {
            initialize(ECGenParameterSpec(CURVE))
            generateKeyPair()
        }

    fun encode(key: PublicKey): ByteArray {
        val encoded = key.encoded
        require(encoded.size == header.size + PUBLIC_KEY_SIZE) { "not a P-256 key" }
        return encoded.copyOfRange(header.size, encoded.size)
    }

    fun decodePublic(point: ByteArray): PublicKey {
        require(point.size == PUBLIC_KEY_SIZE && point[0] == 4.toByte()) { "not a P-256 point" }
        return KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(header + point))
    }

    fun decodePrivate(encoded: ByteArray): PrivateKey =
        KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(encoded))

    fun agree(own: PrivateKey, other: ByteArray): ByteArray =
        KeyAgreement.getInstance("ECDH").run {
            init(own)
            doPhase(decodePublic(other), true)
            generateSecret()
        }

    fun sign(key: PrivateKey, data: ByteArray): ByteArray =
        Signature.getInstance("SHA256withECDSA").run {
            initSign(key)
            update(data)
            sign()
        }

    fun verify(publicKey: ByteArray, data: ByteArray, signature: ByteArray): Boolean =
        runCatching {
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(decodePublic(publicKey))
                update(data)
                verify(signature)
            }
        }.getOrDefault(false)

    fun sha256(vararg parts: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").run {
            parts.forEach(::update)
            digest()
        }

    fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            parts.forEach(::update)
            doFinal()
        }

    /** HKDF (RFC 5869) with SHA-256. */
    fun hkdf(secret: ByteArray, salt: ByteArray, info: String, size: Int): ByteArray {
        val key = hmac(salt, secret)
        val out = ByteArray(size)
        var block = ByteArray(0)
        var filled = 0
        var counter = 1
        while (filled < size) {
            block = hmac(key, block, info.encodeToByteArray(), byteArrayOf(counter++.toByte()))
            val count = minOf(block.size, size - filled)
            block.copyInto(out, filled, 0, count)
            filled += count
        }
        return out
    }

    fun peerId(publicKey: ByteArray): PeerId = base32(sha256(publicKey).copyOf(15))

    private fun base32(bytes: ByteArray): String = buildString {
        var buffer = 0
        var bits = 0
        for (byte in bytes) {
            buffer = (buffer shl 8) or (byte.toInt() and 0xff)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                append(BASE32[(buffer shr bits) and 31])
            }
        }
    }

    /** Sixteen characters that are unlikely to ever repeat, for messages, groups and calls. */
    fun newId(): String = base32(randomBytes(10))

    /**
     * A number both people can read to each other. It is the same on both phones only if nobody
     * sits between them.
     */
    fun safetyNumber(first: ByteArray, second: ByteArray): String {
        val (low, high) = listOf(first, second).sortedBy { it.toHex() }
        val hash = sha256("yakyn safety".encodeToByteArray(), low, high)
        return (0 until 6).joinToString(" ") { group ->
            val value = (0 until 4).fold(0L) { sum, i -> (sum shl 8) or (hash[group * 4 + i].toLong() and 0xff) }
            (value % 100_000).toString().padStart(5, '0')
        }
    }
}

fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

fun String.hexToBytes(): ByteArray = ByteArray(length / 2) { substring(it * 2, it * 2 + 2).toInt(16).toByte() }

/** The key pair that makes this installation who it is. */
class Identity private constructor(private val privateKey: PrivateKey, val publicKey: ByteArray) {
    val id: PeerId = Crypto.peerId(publicKey)

    fun sign(data: ByteArray): ByteArray = Crypto.sign(privateKey, data)

    /** A secret only the two of us can compute, used to recognise each other's beacons. */
    fun secretWith(otherPublicKey: ByteArray): ByteArray =
        Crypto.hkdf(Crypto.agree(privateKey, otherPublicKey), "yakyn".encodeToByteArray(), "beacon", 32)

    fun export(): ByteArray = publicKey + privateKey.encoded

    companion object {
        fun create(): Identity = Crypto.newKeyPair().let { Identity(it.private, Crypto.encode(it.public)) }

        fun import(bytes: ByteArray): Identity = Identity(
            Crypto.decodePrivate(bytes.copyOfRange(Crypto.PUBLIC_KEY_SIZE, bytes.size)),
            bytes.copyOf(Crypto.PUBLIC_KEY_SIZE),
        )
    }
}
