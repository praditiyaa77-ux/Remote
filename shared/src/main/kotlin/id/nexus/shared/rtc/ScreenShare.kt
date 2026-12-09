package id.nexus.shared.rtc

import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjection
import org.webrtc.EglBase
import org.webrtc.PeerConnectionFactory
import org.webrtc.ScreenCapturerAndroid
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack

/** EGL context tunggal dipakai bersama untuk encode (Client) dan render (Controller). */
object NexusEgl {
    val base: EglBase by lazy { EglBase.create() }
}

/**
 * Menangkap layar perangkat ini (dipanggil di sisi Client setelah pengguna menyetujui
 * izin rekam layar) dan membungkusnya sebagai VideoTrack WebRTC.
 */
class ScreenShare(
    private val factory: PeerConnectionFactory,
    private val context: Context,
    private val projectionData: Intent,
) {
    private var capturer: ScreenCapturerAndroid? = null
    private var source: VideoSource? = null
    private var helper: SurfaceTextureHelper? = null

    var track: VideoTrack? = null
        private set

    fun start(widthPx: Int, heightPx: Int, fps: Int = 20) {
        val surfaceHelper = SurfaceTextureHelper.create("nexus-capture", NexusEgl.base.eglBaseContext)
        val videoSource = factory.createVideoSource(true)
        val screenCapturer = ScreenCapturerAndroid(
            projectionData,
            object : MediaProjection.Callback() {
                override fun onStop() { stop() }
            },
        )
        screenCapturer.initialize(surfaceHelper, context.applicationContext, videoSource.capturerObserver)
        screenCapturer.startCapture(widthPx, heightPx, fps)

        helper = surfaceHelper
        capturer = screenCapturer
        source = videoSource
        track = factory.createVideoTrack("nexus-screen", videoSource)
    }

    fun stop() {
        runCatching { capturer?.stopCapture() }
        runCatching { capturer?.dispose() }
        runCatching { track?.dispose() }
        runCatching { source?.dispose() }
        runCatching { helper?.dispose() }
        capturer = null; source = null; track = null; helper = null
    }
}
