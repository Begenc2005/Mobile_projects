package tm.yakyn.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import tm.yakyn.core.Lan
import tm.yakyn.core.Lane

/** The local networks of this phone: Wi-Fi, cable, and its own hotspot. Never mobile data. */
class AndroidLan(context: Context) : Lan {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val networks = ConcurrentHashMap<Network, String>()

    private val _vpn = MutableStateFlow(false)

    /** A VPN usually swallows the local network as well. */
    val vpn: StateFlow<Boolean> = _vpn

    var onChange: () -> Unit = {}

    private val local = object : ConnectivityManager.NetworkCallback() {
        override fun onLinkPropertiesChanged(network: Network, properties: LinkProperties) {
            networks[network] = properties.interfaceName ?: return
            onChange()
        }

        override fun onLost(network: Network) {
            networks -= network
            onChange()
        }
    }

    private val tunnels = object : ConnectivityManager.NetworkCallback() {
        private val open = HashSet<Network>()

        override fun onAvailable(network: Network) {
            open += network
            _vpn.value = true
        }

        override fun onLost(network: Network) {
            open -= network
            _vpn.value = open.isNotEmpty()
        }
    }

    init {
        // Not asking for internet: a router without a connection is as good as any other here.
        val localRequest = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .build()
        val tunnelRequest = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        runCatching { connectivity.registerNetworkCallback(localRequest, local) }
        runCatching { connectivity.registerNetworkCallback(tunnelRequest, tunnels) }
    }

    override fun lanes(): List<Lane> {
        val byName = networks.entries.associate { it.value to it.key }
        val far = farInterfaces()
        return Lan.interfaces { it.name in byName || it.name !in far && FAR.none(it.name::startsWith) }
            .map { lane ->
                val network = byName[lane.network.name] ?: return@map lane
                Lane(lane.network, lane.address, lane.prefix, network.toString(), network::bindSocket, network::bindSocket)
            }
    }

    /** Interfaces that lead to the internet or into a tunnel. */
    @Suppress("DEPRECATION")
    private fun farInterfaces(): Set<String> = runCatching {
        connectivity.allNetworks.filter { network ->
            val capabilities = connectivity.getNetworkCapabilities(network)
            capabilities != null && (
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                )
        }.mapNotNull { connectivity.getLinkProperties(it)?.interfaceName }.toSet()
    }.getOrDefault(emptySet())

    private companion object {
        val FAR = listOf("rmnet", "ccmni", "pdp", "tun", "ppp", "clat", "v4-", "dummy", "ipsec", "seth")
    }
}
