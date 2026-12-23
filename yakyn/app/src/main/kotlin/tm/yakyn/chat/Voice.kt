package tm.yakyn.chat

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import android.util.Base64
import java.io.File
import kotlin.math.log10
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import tm.yakyn.core.FileRef
import tm.yakyn.data.Blobs

/** Records one voice message at a time. */
class VoiceRecorder(private val context: Context, private val blobs: Blobs, scope: CoroutineScope) {
    private val main = CoroutineScope(scope.coroutineContext + Dispatchers.Main.immediate)
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var ear: Job? = null
    private var startedAt = 0L

    /** The loudness so far, one value every 60 ms, 0 to 1. Null while not recording. */
    private val _levels = MutableStateFlow<List<Float>?>(null)
    val levels: StateFlow<List<Float>?> = _levels
    val elapsed: Long get() = if (startedAt == 0L) 0 else SystemClock.elapsedRealtime() - startedAt

    fun start(): Boolean {
        if (recorder != null) return false
        val target = File(context.cacheDir, "voice.m4a")
        @Suppress("DEPRECATION")
        val fresh = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        try {
            fresh.setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            fresh.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            fresh.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            fresh.setAudioChannels(1)
            fresh.setAudioSamplingRate(44_100)
            fresh.setAudioEncodingBitRate(64_000)
            fresh.setOutputFile(target.path)
            fresh.prepare()
            fresh.start()
        } catch (_: Exception) {
            fresh.release()
            return false
        }
        recorder = fresh
        file = target
        startedAt = SystemClock.elapsedRealtime()
        _levels.value = emptyList()
        ear = main.launch {
            while (true) {
                delay(60)
                val peak = runCatching { fresh.maxAmplitude }.getOrDefault(0)
                // Ears hear loudness logarithmically: -50 dB is silence, 0 dB as loud as it gets.
                val level = if (peak <= 0) 0f else ((20 * log10(peak / 32767f) + 50) / 50).coerceIn(0f, 1f)
                _levels.value = _levels.value.orEmpty() + level
            }
        }
        return true
    }

    /** Returns null when it was too short to say anything. */
    suspend fun finish(): FileRef? {
        val length = elapsed
        val levels = _levels.value.orEmpty()
        val recorded = file
        if (!stop() || recorded == null || length < 700) return null
        val (hash, size) = blobs.add(recorded.inputStream())
        recorded.delete()
        return FileRef(hash, "voice.m4a", "audio/mp4", size, durationMs = length, wave = encodeWave(levels))
    }

    fun cancel() {
        stop()
        file?.delete()
    }

    private fun stop(): Boolean {
        ear?.cancel()
        val old = recorder ?: return false
        recorder = null
        startedAt = 0
        _levels.value = null
        return try {
            old.stop()
            true
        } catch (_: RuntimeException) {
            false // stopped before the first sound was written
        } finally {
            old.release()
        }
    }

    companion object {
        const val BARS = 44

        fun encodeWave(levels: List<Float>): String {
            if (levels.isEmpty()) return ""
            val bars = ByteArray(BARS) { bar ->
                val from = bar * levels.size / BARS
                val to = maxOf(from + 1, (bar + 1) * levels.size / BARS)
                ((levels.subList(from, minOf(to, levels.size)).maxOrNull() ?: 0f) * 255).toInt().toByte()
            }
            return Base64.encodeToString(bars, Base64.NO_WRAP)
        }

        fun decodeWave(wave: String?): List<Float> {
            val bytes = runCatching { Base64.decode(wave.orEmpty(), Base64.DEFAULT) }.getOrDefault(ByteArray(0))
            return if (bytes.isEmpty()) List(BARS) { 0.12f } else bytes.map { (it.toInt() and 0xff) / 255f }
        }
    }
}

data class Playing(val message: String, val running: Boolean, val position: Long, val duration: Long, val speed: Float)

/** Plays voice messages. Starting one stops the other. */
class VoicePlayer(context: Context, scope: CoroutineScope) {
    private val main = CoroutineScope(scope.coroutineContext + Dispatchers.Main.immediate)
    private val audio = context.getSystemService(AudioManager::class.java)
    private var player: MediaPlayer? = null
    private var clock: Job? = null
    private var speed = 1f
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { if (it < 0) main.launch { pause() } }.build()

    private val _state = MutableStateFlow<Playing?>(null)
    val state: StateFlow<Playing?> = _state

    fun toggle(message: String, file: File) {
        val current = _state.value
        when {
            current?.message != message -> open(message, file, 0)
            current.running -> pause()
            else -> resume()
        }
    }

    private fun open(message: String, file: File, from: Int) {
        stop()
        val fresh = MediaPlayer()
        try {
            fresh.setAudioAttributes(attributes)
            fresh.setDataSource(file.path)
            fresh.prepare()
        } catch (_: Exception) {
            fresh.release()
            return
        }
        fresh.setOnCompletionListener { stop() }
        if (from > 0) fresh.seekTo(from)
        player = fresh
        _state.value = Playing(message, false, from.toLong(), fresh.duration.toLong(), speed)
        resume()
    }

    private fun resume() {
        val player = player ?: return
        audio.requestAudioFocus(focus)
        player.start()
        applySpeed()
        _state.value = _state.value?.copy(running = true)
        clock?.cancel()
        clock = main.launch {
            while (true) {
                _state.value = _state.value?.copy(position = runCatching { player.currentPosition.toLong() }.getOrDefault(0))
                delay(33)
            }
        }
    }

    fun pause() {
        clock?.cancel()
        player?.takeIf { it.isPlaying }?.pause()
        audio.abandonAudioFocusRequest(focus)
        _state.value = _state.value?.copy(running = false)
    }

    fun seek(message: String, file: File, fraction: Float) {
        if (_state.value?.message != message) open(message, file, 0)
        val current = _state.value ?: return
        val position = (current.duration * fraction.coerceIn(0f, 1f)).toLong()
        player?.seekTo(position.toInt())
        _state.value = _state.value?.copy(position = position)
    }

    fun nextSpeed() {
        speed = when (speed) {
            1f -> 1.5f
            1.5f -> 2f
            else -> 1f
        }
        _state.value = _state.value?.copy(speed = speed)
        if (_state.value?.running == true) applySpeed()
    }

    private fun applySpeed() {
        runCatching { player?.let { it.playbackParams = it.playbackParams.setSpeed(speed) } }
    }

    fun stop() {
        clock?.cancel()
        player?.release()
        player = null
        if (_state.value != null) audio.abandonAudioFocusRequest(focus)
        _state.value = null
    }
}
