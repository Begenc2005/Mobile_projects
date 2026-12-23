package tm.yakyn.core

import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.Socket

/**
 * One way into a local network: Wi-Fi, a cable or this phone's own hotspot.
 *
 * Android sends everything through mobile data when a Wi-Fi has no internet. [bindSocket] and
 * [bindDatagram] pin a socket to this network, so the app also works on a router that leads nowhere.
 */
class Lane(
    val network: NetworkInterface,
    val address: Inet4Address,
    val prefix: Int,
    /** Changes when the sockets have to be bound differently from now on. */
    val route: String = "",
    val bindSocket: (Socket) -> Unit = {},
    val bindDatagram: (DatagramSocket) -> Unit = {},
) {
    val key: String get() = "${network.name}/${address.hostAddress}/$prefix/$route"

    private val mask = if (prefix == 0) 0 else -1 shl (32 - prefix)
    private val base = address.address.toInt() and mask

    val broadcast: InetAddress get() = address(base or mask.inv())

    operator fun contains(other: InetAddress): Boolean =
        other is Inet4Address && (other.address.toInt() and mask) == base

    /** Every other address in this network, or nothing when it is too big to knock on every door. */
    fun neighbours(): Sequence<InetAddress> {
        if (prefix < 22 || prefix > 30) return emptySequence()
        val own = address.address.toInt()
        return ((base + 1) until (base or mask.inv())).asSequence().filter { it != own }.map(::address)
    }

    private fun address(value: Int): InetAddress = InetAddress.getByAddress(
        byteArrayOf((value ushr 24).toByte(), (value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte()),
    )

    private fun ByteArray.toInt() = fold(0) { sum, byte -> (sum shl 8) or (byte.toInt() and 0xff) }
}

fun interface Lan {
    fun lanes(): List<Lane>

    companion object {
        /** What a plain computer sees. */
        val system = Lan { interfaces { true } }

        fun interfaces(accept: (NetworkInterface) -> Boolean): List<Lane> =
            runCatching { NetworkInterface.getNetworkInterfaces()?.toList().orEmpty() }.getOrDefault(emptyList())
                .filter { runCatching { it.isUp && !it.isLoopback && !it.isPointToPoint && accept(it) }.getOrDefault(false) }
                .flatMap { network ->
                    network.interfaceAddresses.mapNotNull { entry ->
                        (entry.address as? Inet4Address)?.let { Lane(network, it, entry.networkPrefixLength.toInt()) }
                    }
                }
    }
}
