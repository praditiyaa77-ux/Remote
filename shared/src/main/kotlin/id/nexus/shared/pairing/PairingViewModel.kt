package id.nexus.shared.pairing

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import id.nexus.shared.DeviceRole
import id.nexus.shared.accessibility.NexusAccessibilityService
import id.nexus.shared.control.ControlMessage
import id.nexus.shared.control.GlobalKey
import id.nexus.shared.rtc.LinkState
import id.nexus.shared.rtc.PeerLink
import id.nexus.shared.rtc.ScreenShare
import id.nexus.shared.service.ScreenShareService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.webrtc.VideoTrack

enum class Step { IDLE, SHOW_OFFER, SHOW_ANSWER, CONNECTED }

data class PairingUiState(
    val step: Step = Step.IDLE,
    val qr: Bitmap? = null,
    val payload: String? = null,
    val link: LinkState = LinkState.IDLE,
    val busy: Boolean = false,
    val error: String? = null,
    val rttMs: Long? = null,
    val log: List<String> = emptyList(),
    val remoteVideo: VideoTrack? = null,
    val remoteScreenSize: Pair<Int, Int>? = null,
)

class PairingViewModel(app: Application, private val role: DeviceRole) : AndroidViewModel(app) {
    private val link = PeerLink(app)
    private var screenShare: ScreenShare? = null

    private val _ui = MutableStateFlow(PairingUiState())
    val ui: StateFlow<PairingUiState> = _ui.asStateFlow()

    init {
        viewModelScope.launch {
            link.state.collect { state ->
                _ui.update {
                    it.copy(
                        link = state,
                        step = if (state == LinkState.CONNECTED) Step.CONNECTED else it.step,
                    )
                }
            }
        }
        viewModelScope.launch { link.messages.collect { onMessage(it) } }
        viewModelScope.launch { link.remoteVideoTrack.collect { track -> _ui.update { it.copy(remoteVideo = track) } } }
    }

    /** Client: buat kode undangan sederhana (tanpa video), untuk uji koneksi. */
    fun startOffer() = begin(Step.SHOW_OFFER) { link.createOffer() }

    /** Client: setelah izin rekam layar disetujui, mulai berbagi layar dan buat undangan. */
    fun beginScreenShare(context: Context, resultCode: Int, data: Intent) {
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                ScreenShareService.start(context)
                val metrics = context.resources.displayMetrics
                val (payload, share) = link.createOfferWithScreenShare(
                    context, data, metrics.widthPixels, metrics.heightPixels,
                )
                screenShare = share
                val qr = withContext(Dispatchers.Default) {
                    id.nexus.shared.pairing.QrCode.render(payload)
                }
                _ui.update { it.copy(step = Step.SHOW_OFFER, payload = payload, qr = qr) }
            } catch (e: Exception) {
                screenShare?.stop(); screenShare = null
                ScreenShareService.stop(context)
                link.reset()
                showError(e.message ?: "Gagal memulai berbagi layar")
            } finally {
                _ui.update { it.copy(busy = false) }
            }
        }
    }

    /** Controller: terima undangan dari Client, tampilkan kode jawaban + QR. */
    fun acceptOffer(text: String) = begin(Step.SHOW_ANSWER) { link.acceptOffer(text) }

    /** Client: terapkan jawaban dari Controller. */
    fun acceptAnswer(text: String) {
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                link.acceptAnswer(text)
            } catch (e: Exception) {
                showError(e.message ?: "Gagal menerapkan jawaban")
            } finally {
                _ui.update { it.copy(busy = false) }
            }
        }
    }

    fun ping() {
        if (!link.send("ping:${SystemClock.elapsedRealtime()}")) showError("Data channel belum terbuka")
    }

    // ---- dipanggil oleh Controller untuk mengendalikan layar Client ----
    fun sendTap(xNorm: Float, yNorm: Float) {
        link.send(ControlMessage.encode(ControlMessage.Tap(xNorm, yNorm)))
    }

    fun sendSwipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long) {
        link.send(ControlMessage.encode(ControlMessage.Swipe(x1, y1, x2, y2, durationMs)))
    }

    fun sendKey(key: GlobalKey) {
        link.send(ControlMessage.encode(ControlMessage.Key(key)))
    }

    fun showError(message: String) = _ui.update { it.copy(error = message) }

    fun reset() {
        val context = getApplication<Application>()
        screenShare?.stop(); screenShare = null
        ScreenShareService.stop(context)
        link.reset()
        _ui.value = PairingUiState()
    }

    override fun onCleared() {
        screenShare?.stop()
        ScreenShareService.stop(getApplication())
        link.close()
    }

    private fun begin(next: Step, block: suspend () -> String) {
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val payload = block()
                val qr = withContext(Dispatchers.Default) { id.nexus.shared.pairing.QrCode.render(payload) }
                _ui.update { it.copy(step = if (it.step == Step.CONNECTED) it.step else next, payload = payload, qr = qr) }
            } catch (e: Exception) {
                link.reset()
                showError(e.message ?: "Terjadi kesalahan")
            } finally {
                _ui.update { it.copy(busy = false) }
            }
        }
    }

    private fun onMessage(text: String) {
        val control = ControlMessage.decode(text)
        if (control != null) {
            handleControl(control)
            return
        }
        when {
            text.startsWith("ping:") -> link.send("pong:" + text.removePrefix("ping:"))
            text.startsWith("pong:") -> text.removePrefix("pong:").toLongOrNull()?.let { sent ->
                val rtt = SystemClock.elapsedRealtime() - sent
                _ui.update { it.copy(rttMs = rtt, log = (it.log + "pong ${rtt} ms").takeLast(20)) }
            }
            else -> _ui.update { it.copy(log = (it.log + text).takeLast(20)) }
        }
    }

    private fun handleControl(msg: ControlMessage) {
        when (role) {
            DeviceRole.CONTROLLER -> if (msg is ControlMessage.Hello) {
                _ui.update { it.copy(remoteScreenSize = msg.screenWidth to msg.screenHeight) }
            }
            DeviceRole.CLIENT -> {
                val service = NexusAccessibilityService.current() ?: return
                when (msg) {
                    is ControlMessage.Tap -> {
                        val (w, h) = screenPixels()
                        service.tapAt(msg.xNorm * w, msg.yNorm * h)
                    }
                    is ControlMessage.Swipe -> {
                        val (w, h) = screenPixels()
                        service.swipe(msg.x1Norm * w, msg.y1Norm * h, msg.x2Norm * w, msg.y2Norm * h, msg.durationMs)
                    }
                    is ControlMessage.Key -> service.global(msg.key)
                    is ControlMessage.Hello -> Unit
                }
            }
        }
    }

    /** Dipanggil setelah data channel terbuka di Client, agar Controller tahu resolusi layar nyata. */
    fun announceScreenSize() {
        if (role != DeviceRole.CLIENT) return
        val (w, h) = screenPixels()
        link.send(ControlMessage.encode(ControlMessage.Hello(w, h)))
    }

    private fun screenPixels(): Pair<Int, Int> {
        val metrics = getApplication<Application>().resources.displayMetrics
        return metrics.widthPixels to metrics.heightPixels
    }
}

class PairingViewModelFactory(private val app: Application, private val role: DeviceRole) :
    ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        PairingViewModel(app, role) as T
}
