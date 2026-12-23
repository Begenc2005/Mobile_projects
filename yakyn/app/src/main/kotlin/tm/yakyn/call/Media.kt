package tm.yakyn.call

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import kotlinx.coroutines.suspendCancellableCoroutine
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpParameters
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Microphone, camera and the connections that carry them. WebRTC takes care of echo, lost packets,
 * changing bandwidth and encryption; there are no servers involved, the phones find each other
 * through their addresses in the local network.
 */
internal class Media(private val context: Context) {
    val egl: EglBase = EglBase.create()
    private val audioDevice = JavaAudioDeviceModule.builder(context)
        .setUseHardwareAcousticEchoCanceler(JavaAudioDeviceModule.isBuiltInAcousticEchoCancelerSupported())
        .setUseHardwareNoiseSuppressor(JavaAudioDeviceModule.isBuiltInNoiseSuppressorSupported())
        .createAudioDeviceModule()
    private val factory: PeerConnectionFactory = PeerConnectionFactory.builder()
        .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
        .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
        .setAudioDeviceModule(audioDevice)
        .createPeerConnectionFactory()

    private val audioSource: AudioSource = factory.createAudioSource(
        MediaConstraints().apply {
            for (name in listOf("googEchoCancellation", "googAutoGainControl", "googNoiseSuppression", "googHighpassFilter")) {
                mandatory.add(MediaConstraints.KeyValuePair(name, "true"))
            }
        },
    )
    private val videoSource: VideoSource = factory.createVideoSource(false)
    val microphone: AudioTrack = factory.createAudioTrack("voice", audioSource)
    val camera: VideoTrack = factory.createVideoTrack("camera", videoSource).apply { setEnabled(false) }

    private var capturer: CameraVideoCapturer? = null
    private var texture: SurfaceTextureHelper? = null

    /** Returns false if there is no camera or the user does not allow it. */
    fun startCamera(front: Boolean, width: Int, height: Int): Boolean {
        if (context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return false
        if (capturer == null) {
            val cameras = Camera2Enumerator(context)
            val names = runCatching { cameras.deviceNames.toList() }.getOrDefault(emptyList())
            val name = names.firstOrNull { cameras.isFrontFacing(it) == front } ?: names.firstOrNull() ?: return false
            val fresh = cameras.createCapturer(name, null) ?: return false
            val helper = SurfaceTextureHelper.create("camera", egl.eglBaseContext) ?: return false
            fresh.initialize(helper, context, videoSource.capturerObserver)
            capturer = fresh
            texture = helper
        }
        capturer?.startCapture(width, height, 30)
        camera.setEnabled(true)
        return true
    }

    fun stopCamera() {
        camera.setEnabled(false)
        runCatching { capturer?.stopCapture() }
        capturer?.dispose()
        texture?.dispose()
        capturer = null
        texture = null
    }

    fun switchCamera(onDone: (front: Boolean) -> Unit) {
        capturer?.switchCamera(
            object : CameraVideoCapturer.CameraSwitchHandler {
                override fun onCameraSwitchDone(isFront: Boolean) = onDone(isFront)

                override fun onCameraSwitchError(error: String?) = Unit
            },
        )
    }

    fun connect(listener: Leg.Listener, maxVideoBitrate: Int): Leg = Leg(factory, microphone, camera, listener, maxVideoBitrate)

    fun close() {
        stopCamera()
        microphone.dispose()
        camera.dispose()
        audioSource.dispose()
        videoSource.dispose()
        factory.dispose()
        audioDevice.release()
        egl.release()
    }

    companion object {
        private var prepared = false

        fun prepare(context: Context) {
            if (prepared) return
            prepared = true
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(context.applicationContext).createInitializationOptions(),
            )
        }
    }
}

/** The connection to one person in a call. */
internal class Leg(
    factory: PeerConnectionFactory,
    microphone: AudioTrack,
    camera: VideoTrack,
    private val listener: Listener,
    private val maxVideoBitrate: Int,
) {
    interface Listener {
        fun onCandidate(candidate: IceCandidate)

        fun onState(state: PeerConnection.IceConnectionState)

        fun onVideo(track: VideoTrack)
    }

    private val waiting = ArrayList<IceCandidate>()
    private var described = false
    private var closed = false

    private val connection: PeerConnection = checkNotNull(
        factory.createPeerConnection(
            PeerConnection.RTCConfiguration(emptyList()).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
                rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
                continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
                tcpCandidatePolicy = PeerConnection.TcpCandidatePolicy.ENABLED
            },
            object : PeerConnection.Observer {
                override fun onIceCandidate(candidate: IceCandidate) = listener.onCandidate(candidate)

                override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) = listener.onState(state)

                override fun onTrack(transceiver: RtpTransceiver) {
                    (transceiver.receiver.track() as? VideoTrack)?.let(listener::onVideo)
                }

                override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
                override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
                override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) = Unit
                override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) = Unit
                override fun onAddStream(stream: MediaStream) = Unit
                override fun onRemoveStream(stream: MediaStream) = Unit
                override fun onDataChannel(channel: DataChannel) = Unit
                override fun onRenegotiationNeeded() = Unit
            },
        ),
    )

    init {
        // Both tracks are there from the start. A camera that is switched on in the middle of a call
        // then only has to start filming, nothing needs to be negotiated again.
        connection.addTrack(microphone, listOf(STREAM))
        connection.addTrack(camera, listOf(STREAM))
    }

    suspend fun offer(restart: Boolean = false): String {
        val constraints = MediaConstraints()
        if (restart) constraints.mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
        val offer = describe { connection.createOffer(it, constraints) }
        apply { connection.setLocalDescription(it, offer) }
        return offer.description
    }

    suspend fun answer(sdp: String): String {
        apply { connection.setRemoteDescription(it, SessionDescription(SessionDescription.Type.OFFER, sdp)) }
        onDescribed()
        val answer = describe { connection.createAnswer(it, MediaConstraints()) }
        apply { connection.setLocalDescription(it, answer) }
        tune()
        return answer.description
    }

    suspend fun accept(sdp: String) {
        apply { connection.setRemoteDescription(it, SessionDescription(SessionDescription.Type.ANSWER, sdp)) }
        onDescribed()
        tune()
    }

    private fun onDescribed() {
        described = true
        waiting.forEach(connection::addIceCandidate)
        waiting.clear()
    }

    /** Candidates may arrive before the description they belong to. */
    fun add(candidate: IceCandidate) {
        if (closed) return
        if (described) connection.addIceCandidate(candidate) else waiting += candidate
    }

    /** A local network has room for a sharp picture, and WebRTC starts out far too modest for one. */
    private fun tune() {
        for (sender in connection.senders) {
            if (sender.track()?.kind() != "video") continue
            val parameters = sender.parameters
            parameters.degradationPreference = RtpParameters.DegradationPreference.BALANCED
            for (encoding in parameters.encodings) {
                encoding.maxBitrateBps = maxVideoBitrate
                encoding.maxFramerate = 30
            }
            sender.parameters = parameters
        }
        connection.setBitrate(300_000, (maxVideoBitrate * 0.6).toInt(), maxVideoBitrate + 128_000)
    }

    /** How loud the other side and we ourselves are right now, 0 to 1. */
    fun levels(onResult: (theirs: Float, ours: Float) -> Unit) {
        if (closed) return
        connection.getStats { report ->
            var theirs = 0f
            var ours = 0f
            for (stats in report.statsMap.values) {
                val level = (stats.members["audioLevel"] as? Double)?.toFloat() ?: continue
                when (stats.type) {
                    "inbound-rtp" -> theirs = maxOf(theirs, level)
                    "media-source" -> ours = maxOf(ours, level)
                }
            }
            onResult(theirs, ours)
        }
    }

    fun close() {
        if (closed) return
        closed = true
        connection.dispose()
    }

    private suspend fun describe(start: (SdpObserver) -> Unit): SessionDescription = suspendCancellableCoroutine { waiter ->
        start(
            object : Observer() {
                override fun onCreateSuccess(description: SessionDescription) = waiter.resume(description)

                override fun onCreateFailure(error: String?) = waiter.resumeWithException(IllegalStateException(error))
            },
        )
    }

    private suspend fun apply(start: (SdpObserver) -> Unit): Unit = suspendCancellableCoroutine { waiter ->
        start(
            object : Observer() {
                override fun onSetSuccess() = waiter.resume(Unit)

                override fun onSetFailure(error: String?) = waiter.resumeWithException(IllegalStateException(error))
            },
        )
    }

    private open class Observer : SdpObserver {
        override fun onCreateSuccess(description: SessionDescription) = Unit
        override fun onSetSuccess() = Unit
        override fun onCreateFailure(error: String?) { Log.w("Yakyn", "sdp: $error") }
        override fun onSetFailure(error: String?) { Log.w("Yakyn", "sdp: $error") }
    }

    private companion object {
        const val STREAM = "yakyn"
    }
}
