package tm.yakyn.service

import android.Manifest
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import tm.yakyn.call.Phase
import tm.yakyn.yakyn

/**
 * Keeps the phone reachable while the app is not on the screen. There is no server that could wake
 * it up, so the app itself has to stay.
 */
class NearService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wifi: WifiManager.WifiLock? = null
    private var awake: PowerManager.WakeLock? = null

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            yakyn.listen(intent.action == Intent.ACTION_SCREEN_ON)
            if (intent.action == Intent.ACTION_SCREEN_ON) yakyn.graph.messenger.mesh.hurry()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ContextCompat.registerReceiver(
            this, screen,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        yakyn.listen(getSystemService(PowerManager::class.java).isInteractive)
        val graph = yakyn.graph
        scope.launch {
            graph.present.map { it.size }.distinctUntilChanged().collectLatest {
                if (graph.calls.state.value == null) graph.notifier.updateNear(it)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val graph = yakyn.graph
        val call = graph.calls.state.value?.takeIf { it.phase == Phase.Calling || it.phase == Phase.Talking }
        try {
            if (call != null) {
                val notification = graph.notifier.ongoingCall(call)
                // Android only hands out the microphone while the app can be seen.
                runCatching { ServiceCompat.startForeground(this, Notifier.CALL, notification, callTypes()) }
                    .recoverCatching { ServiceCompat.startForeground(this, Notifier.CALL, notification, nearType()) }.getOrThrow()
                // Two foreground notifications at once would be one too many.
                graph.notifier.cancel(Notifier.NEAR)
            } else {
                ServiceCompat.startForeground(this, Notifier.NEAR, graph.notifier.near(graph.present.value.size), nearType())
                graph.notifier.cancel(Notifier.CALL)
            }
        } catch (e: RuntimeException) {
            // Android can refuse, for example right after a restart of the process in the background.
            Log.w("Yakyn", "cannot stay in the foreground", e)
            stopSelf()
            return START_NOT_STICKY
        }
        hold(call != null)
        yakyn.connect()
        return START_STICKY
    }

    private fun nearType() = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0

    private fun callTypes(): Int {
        if (Build.VERSION.SDK_INT < 30) return nearType()
        fun allowed(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        var types = nearType()
        if (allowed(Manifest.permission.RECORD_AUDIO)) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (allowed(Manifest.permission.CAMERA)) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        return types
    }

    /** During a call neither the processor nor the Wi-Fi may doze off. */
    @Suppress("DEPRECATION")
    private fun hold(calling: Boolean) {
        if (calling && awake == null) {
            awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "yakyn:call")
                .apply { acquire(6 * 60 * 60 * 1000L) }
            val mode = if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF
            wifi = applicationContext.getSystemService(WifiManager::class.java).createWifiLock(mode, "yakyn:call").apply { acquire() }
        } else if (!calling) {
            awake?.takeIf { it.isHeld }?.release()
            wifi?.takeIf { it.isHeld }?.release()
            awake = null
            wifi = null
        }
    }

    override fun onDestroy() {
        hold(false)
        unregisterReceiver(screen)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /** Starts the service, or lets it look again at what there is to do. */
        fun refresh(context: Context) {
            val app = context.yakyn
            val prefs = app.graph.settings.current
            if (prefs.profile == null) return
            val calling = app.graph.calls.state.value != null
            if (!prefs.background && !calling && !app.visible) return stop(context)
            try {
                context.startForegroundService(Intent(context, NearService::class.java))
            } catch (e: RuntimeException) {
                Log.w("Yakyn", "cannot start the service from here", e)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, NearService::class.java))
        }
    }
}

/** Comes back after a restart of the phone or an update of the app. */
class WakeUp : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (context.yakyn.graph.settings.current.background) NearService.refresh(context)
    }
}
