package tm.yakyn.call

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.webrtc.EglBase
import org.webrtc.EglRenderer
import org.webrtc.GlRectDrawer
import org.webrtc.VideoFrame
import org.webrtc.VideoSink
import org.webrtc.VideoTrack

/** Shows a video track. Unlike the renderer that comes with WebRTC it can be moved, clipped and blurred. */
@SuppressLint("ViewConstructor")
class VideoSurface(context: Context, egl: EglBase.Context) : TextureView(context), VideoSink, TextureView.SurfaceTextureListener {
    private val renderer = EglRenderer("yakyn").apply { init(egl, EglBase.CONFIG_PLAIN, GlRectDrawer()) }
    private var track: VideoTrack? = null

    init {
        surfaceTextureListener = this
    }

    fun show(next: VideoTrack?, mirror: Boolean) {
        renderer.setMirror(mirror)
        if (next === track) return
        // The call may be over already, and its tracks with it.
        runCatching { track?.removeSink(this) }
        track = next
        runCatching { next?.addSink(this) }
    }

    fun close() {
        runCatching { track?.removeSink(this) }
        track = null
        renderer.release()
    }

    override fun onFrame(frame: VideoFrame) = renderer.onFrame(frame)

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (bottom > top) renderer.setLayoutAspectRatio((right - left) / (bottom - top).toFloat())
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) = renderer.createEglSurface(texture)

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        val released = CountDownLatch(1)
        renderer.releaseEglSurface(released::countDown)
        released.await(500, TimeUnit.MILLISECONDS)
        return true
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
}

@Composable
fun Video(track: VideoTrack?, egl: EglBase.Context?, modifier: Modifier = Modifier, mirror: Boolean = false) {
    if (egl == null) return
    key(egl) {
        AndroidView({ VideoSurface(it, egl) }, modifier, onRelease = VideoSurface::close) { it.show(track, mirror) }
    }
}
