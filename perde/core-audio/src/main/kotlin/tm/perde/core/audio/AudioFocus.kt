package tm.perde.core.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat

/**
 * Audio focus plus the "headphones were pulled out" broadcast. All callbacks arrive on the main
 * thread. Incoming calls show up here as a focus loss, so no phone permission is needed.
 */
internal class AudioFocus(
    private val context: Context,
    private val onGranted: () -> Unit,
    private val onLost: () -> Unit,
    private val onDuck: (Boolean) -> Unit,
    private val onBecomingNoisy: () -> Unit,
) {
    private val manager = context.getSystemService(AudioManager::class.java)

    var held = false
        private set

    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build(),
        )
        .setOnAudioFocusChangeListener({ change ->
            when (change) {
                AudioManager.AUDIOFOCUS_GAIN -> {
                    held = true
                    onDuck(false)
                    onGranted()
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> onDuck(true)
                AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    held = false
                    onLost()
                }
            }
        }, Handler(Looper.getMainLooper()))
        .build()

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) onBecomingNoisy()
        }
    }
    private var listening = false

    fun acquire(): Boolean {
        if (!listening) {
            ContextCompat.registerReceiver(
                context,
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            listening = true
        }
        held = manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        return held
    }

    fun release() {
        if (listening) {
            context.unregisterReceiver(noisyReceiver)
            listening = false
        }
        manager.abandonAudioFocusRequest(request)
        held = false
    }
}
