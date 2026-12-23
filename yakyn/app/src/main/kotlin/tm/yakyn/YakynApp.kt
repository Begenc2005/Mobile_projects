package tm.yakyn

import android.app.Application
import android.content.Context
import android.net.wifi.WifiManager
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tm.yakyn.service.NearService

class YakynApp : Application() {
    lateinit var graph: Graph
        private set

    private val multicast by lazy {
        getSystemService(WifiManager::class.java).createMulticastLock("yakyn").apply { setReferenceCounted(false) }
    }
    private val turn = Mutex()
    private var online = false
    private var goodbye: Job? = null

    /** Whether somebody is looking at the app. */
    @Volatile var visible = false
        private set

    override fun onCreate() {
        super.onCreate()
        graph = Graph(this)
        // Until somebody opens it. The process may as well have been started by the system.
        graph.messenger.mesh.eager = false
        graph.lan.onChange = { graph.messenger.mesh.networkChanged() }
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    visible = true
                    goodbye?.cancel()
                    graph.messenger.mesh.eager = true
                    listen(true)
                    connect()
                    NearService.refresh(this@YakynApp)
                }

                override fun onStop(owner: LifecycleOwner) {
                    visible = false
                    graph.messenger.mesh.eager = false
                    graph.messenger.openChat = null
                    if (!graph.settings.current.background) {
                        goodbye = graph.scope.launch {
                            delay(20_000)
                            while (graph.calls.state.value != null) delay(2_000)
                            disconnect()
                        }
                    }
                }
            },
        )
    }

    /** Hearing everybody's beacons costs energy, so it stops while the screen is off. */
    fun listen(on: Boolean) = runCatching { if (on) multicast.acquire() else multicast.release() }

    /** Goes online, as soon as there is somebody to be. */
    fun connect() {
        if (graph.settings.current.profile == null) return
        graph.scope.launch {
            turn.withLock {
                if (online) return@withLock
                online = true
                graph.messenger.start()
            }
        }
    }

    suspend fun disconnect() = turn.withLock {
        if (!online) return@withLock
        online = false
        graph.messenger.stop()
        listen(false)
        NearService.stop(this)
    }
}

val Context.yakyn: YakynApp get() = applicationContext as YakynApp
