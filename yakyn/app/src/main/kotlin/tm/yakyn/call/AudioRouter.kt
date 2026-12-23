package tm.yakyn.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class AudioRoute { Earpiece, Speaker, Headset, Bluetooth }

data class AudioChoice(val current: AudioRoute, val available: List<AudioRoute>)

/** Decides where the voices come out, and lets the user decide otherwise. */
internal class AudioRouter(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private val _state = MutableStateFlow(AudioChoice(AudioRoute.Earpiece, listOf(AudioRoute.Earpiece, AudioRoute.Speaker)))
    val state: StateFlow<AudioChoice> = _state

    private var preferSpeaker = false
    private var chosen: AudioRoute? = null
    private var focus: AudioFocusRequest? = null
    private var previousMode = AudioManager.MODE_NORMAL
    private var running = false

    /** Switches the screen off while the phone is held to the ear. */
    private val proximity: PowerManager.WakeLock? =
        if (power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
            power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "yakyn:ear")
        } else {
            null
        }

    private val watcher = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = refresh(plugged = true)

        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = refresh(plugged = false)
    }

    fun start(speaker: Boolean) {
        if (running) return
        running = true
        preferSpeaker = speaker
        chosen = null
        previousMode = audio.mode
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            ).setOnAudioFocusChangeListener {}.build()
        runCatching { audio.requestAudioFocus(request) }
        focus = request
        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        audio.registerAudioDeviceCallback(watcher, Handler(Looper.getMainLooper()))
        refresh(plugged = true)
    }

    fun preferSpeaker(speaker: Boolean) {
        preferSpeaker = speaker
        if (running) refresh(plugged = false)
    }

    fun choose(route: AudioRoute) {
        chosen = route
        refresh(plugged = false)
    }

    private fun refresh(plugged: Boolean) {
        if (!running) return
        val devices = devices()
        val available = AudioRoute.entries.filter { it in devices }.toMutableList()
        // With a headset plugged in the earpiece is not a choice.
        if (AudioRoute.Headset in available) available -= AudioRoute.Earpiece
        if (available.isEmpty()) available += AudioRoute.Speaker
        val wanted = chosen?.takeIf { it in available && !(plugged && it == AudioRoute.Earpiece) }
        val route = wanted ?: when {
            AudioRoute.Bluetooth in available -> AudioRoute.Bluetooth
            AudioRoute.Headset in available -> AudioRoute.Headset
            preferSpeaker || AudioRoute.Earpiece !in available -> AudioRoute.Speaker
            else -> AudioRoute.Earpiece
        }
        apply(route, devices[route])
        _state.value = AudioChoice(route, available)
        updateProximity(route == AudioRoute.Earpiece)
    }

    private fun updateProximity(near: Boolean) {
        val lock = proximity ?: return
        if (near && !lock.isHeld) lock.acquire(4 * 60 * 60 * 1000L)
        if (!near && lock.isHeld) lock.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
    }

    private fun devices(): Map<AudioRoute, AudioDeviceInfo> {
        val list = if (Build.VERSION.SDK_INT >= 31) {
            audio.availableCommunicationDevices
        } else {
            audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
        }
        val byRoute = LinkedHashMap<AudioRoute, AudioDeviceInfo>()
        for (device in list) route(device.type)?.let { byRoute.putIfAbsent(it, device) }
        return byRoute
    }

    private fun route(type: Int): AudioRoute? = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> AudioRoute.Earpiece
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AudioRoute.Speaker
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET -> AudioRoute.Headset
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID -> AudioRoute.Bluetooth
        else -> null
    }

    @Suppress("DEPRECATION")
    private fun apply(route: AudioRoute, device: AudioDeviceInfo?) {
        if (Build.VERSION.SDK_INT >= 31) {
            if (device != null) runCatching { audio.setCommunicationDevice(device) }
            return
        }
        if (route == AudioRoute.Bluetooth) {
            audio.startBluetoothSco()
            audio.isBluetoothScoOn = true
        } else if (audio.isBluetoothScoOn) {
            audio.isBluetoothScoOn = false
            audio.stopBluetoothSco()
        }
        audio.isSpeakerphoneOn = route == AudioRoute.Speaker
    }

    @Suppress("DEPRECATION")
    fun stop() {
        if (!running) return
        running = false
        audio.unregisterAudioDeviceCallback(watcher)
        updateProximity(false)
        if (Build.VERSION.SDK_INT >= 31) {
            audio.clearCommunicationDevice()
        } else {
            if (audio.isBluetoothScoOn) audio.stopBluetoothSco()
            audio.isSpeakerphoneOn = false
        }
        audio.mode = previousMode
        focus?.let(audio::abandonAudioFocusRequest)
        focus = null
    }
}
