package id.nexus.shared.pairing

import android.app.Application
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.nexus.shared.rtc.LinkState
import id.nexus.shared.rtc.PeerLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
)

class PairingViewModel(app: Application) : AndroidViewModel(app) {
    private val link = PeerLink(app)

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
    }

    /** Client: buat kode undangan + QR. */
    fun startOffer() = begin(Step.SHOW_OFFER) { link.createOffer() }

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

    fun showError(message: String) = _ui.update { it.copy(error = message) }

    fun reset() {
        link.reset()
        _ui.value = PairingUiState()
    }

    override fun onCleared() {
        link.close()
    }

    private fun begin(next: Step, block: suspend () -> String) {
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val payload = block()
                val qr = withContext(Dispatchers.Default) { QrCode.render(payload) }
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
        when {
            text.startsWith("ping:") -> link.send("pong:" + text.removePrefix("ping:"))
            text.startsWith("pong:") -> text.removePrefix("pong:").toLongOrNull()?.let { sent ->
                val rtt = SystemClock.elapsedRealtime() - sent
                _ui.update { it.copy(rttMs = rtt, log = (it.log + "pong ${rtt} ms").takeLast(20)) }
            }
            else -> _ui.update { it.copy(log = (it.log + text).takeLast(20)) }
        }
    }
}
