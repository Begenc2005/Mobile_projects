package tm.perde.core.audio

import android.content.Context
import android.content.pm.PackageManager
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Handler
import android.os.HandlerThread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Connects every MIDI keyboard that is plugged in while the app is visible. USB devices need no
 * permission. [onNote] and [onPedal] run on the thread of the port the message came through;
 * velocity 0 is a release.
 */
internal class MidiInput(
    context: Context,
    private val scope: CoroutineScope,
    private val onNote: (note: Int, velocity: Float, timeNanos: Long) -> Unit,
    private val onPedal: (pedal: Pedal, down: Boolean, timeNanos: Long) -> Unit,
) {
    private val manager: MidiManager? =
        if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_MIDI)) {
            context.getSystemService(MidiManager::class.java)
        } else {
            null
        }
    private val _devices = MutableStateFlow<List<String>>(emptyList())
    val devices: StateFlow<List<String>> = _devices.asStateFlow()

    private class Connection(val device: MidiDevice, val ports: List<MidiOutputPort>, val parsers: List<Parser>, val name: String)

    private val connections = HashMap<Int, Connection>()
    private var handler: Handler? = null

    private val callback = object : MidiManager.DeviceCallback() {
        override fun onDeviceAdded(device: MidiDeviceInfo) = open(device)
        override fun onDeviceRemoved(device: MidiDeviceInfo) {
            scope.launch {
                connections.remove(device.id)?.let(::close)
                publish()
            }
        }
    }

    @Suppress("DEPRECATION") // The replacements exist from Android 13 on only.
    fun start() {
        val manager = manager ?: return
        if (handler != null) return
        val thread = HandlerThread("midi").apply { start() }
        handler = Handler(thread.looper)
        manager.registerDeviceCallback(callback, handler)
        for (device in manager.devices) open(device)
    }

    fun stop() {
        val handler = handler ?: return
        manager?.unregisterDeviceCallback(callback)
        connections.values.forEach(::close)
        connections.clear()
        handler.looper.quitSafely()
        this.handler = null
        publish()
    }

    private fun open(info: MidiDeviceInfo) {
        // A device's output ports are what it sends, so a keyboard has at least one.
        if (info.outputPortCount == 0) return
        val handler = handler ?: return
        manager?.openDevice(info, { device ->
            if (device == null) return@openDevice
            scope.launch {
                if (this@MidiInput.handler == null || connections.containsKey(info.id)) {
                    device.close()
                    return@launch
                }
                val ports = (0 until info.outputPortCount).mapNotNull(device::openOutputPort)
                val parsers = ports.map { port -> Parser().also(port::connect) }
                val name = info.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "MIDI"
                connections[info.id] = Connection(device, ports, parsers, name)
                publish()
            }
        }, handler)
    }

    private fun close(connection: Connection) {
        connection.ports.forEach { it.close() }
        connection.device.close()
        // Whatever was held when the cable came out would sound forever.
        connection.parsers.forEach { it.letGo() }
    }

    private fun publish() {
        _devices.value = connections.values.map { it.name }
    }

    /** Android already splits the stream into complete messages; one packet may hold several. */
    private inner class Parser : MidiReceiver() {
        private val held = BooleanArray(128)
        private val pedals = BooleanArray(Pedal.entries.size)

        override fun onSend(data: ByteArray, offset: Int, count: Int, timestamp: Long) = synchronized(held) {
            parseMidi(
                data, offset, count,
                onNote = { note, velocity ->
                    held[note] = velocity > 0f
                    onNote(note, velocity, timestamp)
                },
                onControl = { control, value ->
                    val pedal = pedalOf(control)
                    val down = value >= 64
                    if (pedal != null && pedals[pedal.ordinal] != down) {
                        pedals[pedal.ordinal] = down
                        onPedal(pedal, down, timestamp)
                    }
                },
            )
        }

        fun letGo() = synchronized(held) {
            val now = System.nanoTime()
            for (note in held.indices) if (held[note]) onNote(note, 0f, now)
            for (pedal in Pedal.entries) if (pedals[pedal.ordinal]) onPedal(pedal, false, now)
            held.fill(false)
            pedals.fill(false)
        }
    }
}

/** The pedal that a MIDI controller number stands for. */
internal fun pedalOf(control: Int): Pedal? = when (control) {
    64 -> Pedal.Sustain
    66 -> Pedal.Sostenuto
    67 -> Pedal.Soft
    else -> null
}

/**
 * Calls [onNote] for every note message; a velocity of 0 means the key went up. [onControl] hears
 * of pedals and other controllers.
 */
internal inline fun parseMidi(
    data: ByteArray,
    offset: Int,
    count: Int,
    onNote: (note: Int, velocity: Float) -> Unit,
    onControl: (control: Int, value: Int) -> Unit = { _, _ -> },
) {
    var i = offset
    val end = offset + count
    while (i < end) {
        val status = data[i].toInt() and 0xFF
        val length = when (status and 0xF0) {
            0x80, 0x90, 0xA0, 0xB0, 0xE0 -> 3
            0xC0, 0xD0 -> 2
            else -> 1 // clock, sensing, or the inside of a system message: nothing to play
        }
        if (length == 3 && i + 2 < end) {
            val note = data[i + 1].toInt() and 0x7F
            val value = data[i + 2].toInt() and 0x7F
            when (status and 0xF0) {
                0x90 -> onNote(note, value / 127f)
                0x80 -> onNote(note, 0f)
                0xB0 -> onControl(note, value)
            }
        }
        i += length
    }
}
