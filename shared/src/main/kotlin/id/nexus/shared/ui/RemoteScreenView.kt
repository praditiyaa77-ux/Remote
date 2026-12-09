package id.nexus.shared.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import id.nexus.shared.rtc.NexusEgl
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

/**
 * Menampilkan layar jarak jauh (video track Client) dan mengirim ketukan/geseran
 * yang dilakukan di atasnya sebagai perintah kontrol ternormalisasi (0..1).
 */
@Composable
fun RemoteScreenView(
    videoTrack: VideoTrack?,
    aspect: Float,
    onTap: (Float, Float) -> Unit,
    onSwipe: (Float, Float, Float, Float, Long) -> Unit,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    var renderer by remember { mutableStateOf<SurfaceViewRenderer?>(null) }

    DisposableEffect(videoTrack, renderer) {
        val r = renderer
        if (r != null && videoTrack != null) videoTrack.addSink(r)
        onDispose { if (r != null && videoTrack != null) videoTrack.removeSink(r) }
    }

    AndroidView(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspect)
            .pointerInput(size) {
                var startTime = 0L
                detectTapGestures(onTap = { offset ->
                    if (size.width == 0 || size.height == 0) return@detectTapGestures
                    onTap(offset.x / size.width, offset.y / size.height)
                })
            }
            .pointerInput(size) {
                var startX = 0f; var startY = 0f; var startTime = 0L
                detectDragGestures(
                    onDragStart = { offset ->
                        startX = offset.x; startY = offset.y
                        startTime = System.currentTimeMillis()
                    },
                    onDragEnd = {},
                ) { change, _ ->
                    if (size.width == 0 || size.height == 0) return@detectDragGestures
                    val endX = change.position.x; val endY = change.position.y
                    val duration = (System.currentTimeMillis() - startTime).coerceAtLeast(60)
                    onSwipe(
                        startX / size.width, startY / size.height,
                        endX / size.width, endY / size.height,
                        duration,
                    )
                }
            },
        factory = { ctx ->
            SurfaceViewRenderer(ctx).apply {
                init(NexusEgl.base.eglBaseContext, null)
                setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
                setMirror(false)
                renderer = this
            }
        },
        update = { view -> size = IntSize(view.width, view.height) },
    )
}
