package id.nexus.shared.rtc

import android.content.Context
import id.nexus.shared.signal.Signal
import id.nexus.shared.signal.SignalCodec
import id.nexus.shared.signal.SignalKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnection.PeerConnectionState
import org.webrtc.PeerConnectionFactory
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.nio.ByteBuffer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class LinkState { IDLE, GATHERING, WAITING, CONNECTING, CONNECTED, FAILED, CLOSED }

private object RtcInit {
    private var done = false

    @Synchronized
    fun ensure(context: Context) {
        if (done) return
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context)
                .createInitializationOptions()
        )
        done = true
    }
}

/**
 * Satu koneksi P2P (WebRTC data channel) antara Controller dan Client.
 * Signaling bersifat manual/non-trickle: SDP lengkap dengan kandidat ICE dipertukarkan
 * lewat QR atau teks, jadi tidak butuh server.
 */
class PeerLink(context: Context) {
    private val appContext = context.applicationContext

    private val _state = MutableStateFlow(LinkState.IDLE)
    val state: StateFlow<LinkState> = _state

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val messages: SharedFlow<String> = _messages

    private var factory: PeerConnectionFactory? = null
    private var connection: PeerConnection? = null
    private var channel: DataChannel? = null
    private var gathered = CompletableDeferred<Unit>()

    @Volatile
    private var generation = 0

    /** Dipanggil oleh Client: membuat kode undangan (offer). */
    suspend fun createOffer(): String {
        val conn = newConnection()
        val dc = conn.createDataChannel("nexus", DataChannel.Init())
            ?: error("Gagal membuat data channel")
        attach(dc)
        _state.value = LinkState.GATHERING

        val offer = createSdp { conn.createOffer(it, MediaConstraints()) }
        setSdp(conn, local = true, description = offer)
        awaitGathering()

        _state.value = LinkState.WAITING
        return SignalCodec.encode(Signal(SignalKind.OFFER, conn.localDescription.description))
    }

    /** Dipanggil oleh Controller: menerima undangan, menghasilkan kode jawaban (answer). */
    suspend fun acceptOffer(payload: String): String {
        val signal = SignalCodec.decode(payload)
        require(signal != null && signal.kind == SignalKind.OFFER) {
            "Kode undangan tidak valid"
        }
        val conn = newConnection()
        _state.value = LinkState.GATHERING

        setSdp(conn, local = false, description = SessionDescription(SessionDescription.Type.OFFER, signal.sdp))
        val answer = createSdp { conn.createAnswer(it, MediaConstraints()) }
        setSdp(conn, local = true, description = answer)
        awaitGathering()

        _state.value = LinkState.WAITING
        return SignalCodec.encode(Signal(SignalKind.ANSWER, conn.localDescription.description))
    }

    /** Dipanggil oleh Client: menerapkan kode jawaban dari Controller. */
    suspend fun acceptAnswer(payload: String) {
        val signal = SignalCodec.decode(payload)
        require(signal != null && signal.kind == SignalKind.ANSWER) {
            "Kode jawaban tidak valid"
        }
        val conn = connection ?: error("Belum ada undangan aktif")
        setSdp(conn, local = false, description = SessionDescription(SessionDescription.Type.ANSWER, signal.sdp))
        _state.value = LinkState.CONNECTING
    }

    fun send(text: String): Boolean {
        val dc = channel ?: return false
        if (dc.state() != DataChannel.State.OPEN) return false
        val buffer = DataChannel.Buffer(ByteBuffer.wrap(text.toByteArray(Charsets.UTF_8)), false)
        return dc.send(buffer)
    }

    /** Menutup koneksi dan kembali ke keadaan awal. */
    fun reset() {
        disposeAll()
        _state.value = LinkState.IDLE
    }

    fun close() {
        disposeAll()
        _state.value = LinkState.CLOSED
    }

    // ---------------------------------------------------------------- internal

    private fun newConnection(): PeerConnection {
        disposeAll()
        RtcInit.ensure(appContext)
        val gen = ++generation
        gathered = CompletableDeferred()

        val newFactory = PeerConnectionFactory.builder().createPeerConnectionFactory()
        val config = PeerConnection.RTCConfiguration(IceConfig.servers()).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_ONCE
        }
        val conn = newFactory.createPeerConnection(config, observerFor(gen))
        if (conn == null) {
            newFactory.dispose()
            error("Gagal membuat PeerConnection")
        }
        factory = newFactory
        connection = conn
        return conn
    }

    private fun disposeAll() {
        generation++
        runCatching { channel?.close() }
        runCatching { channel?.dispose() }
        runCatching { connection?.close() }
        runCatching { connection?.dispose() }
        runCatching { factory?.dispose() }
        channel = null
        connection = null
        factory = null
    }

    private suspend fun awaitGathering() {
        // Jika kandidat lambat, pakai yang sudah terkumpul setelah batas waktu.
        withTimeoutOrNull(7_000) { gathered.await() }
    }

    private fun attach(dc: DataChannel) {
        channel = dc
        dc.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) {}
            override fun onStateChange() {}
            override fun onMessage(buffer: DataChannel.Buffer?) {
                if (buffer == null || buffer.binary) return
                val bytes = ByteArray(buffer.data.remaining())
                buffer.data.get(bytes)
                _messages.tryEmit(String(bytes, Charsets.UTF_8))
            }
        })
    }

    private fun observerFor(gen: Int) = object : PeerConnection.Observer {
        override fun onSignalingChange(state: PeerConnection.SignalingState?) {}
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {}
        override fun onIceConnectionReceivingChange(receiving: Boolean) {}
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {
            if (gen == generation && state == PeerConnection.IceGatheringState.COMPLETE) {
                gathered.complete(Unit)
            }
        }
        override fun onIceCandidate(candidate: IceCandidate?) {}
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
        override fun onAddStream(stream: MediaStream?) {}
        override fun onRemoveStream(stream: MediaStream?) {}
        override fun onRenegotiationNeeded() {}
        override fun onDataChannel(dc: DataChannel?) {
            if (gen == generation && dc != null) attach(dc)
        }
        override fun onConnectionChange(newState: PeerConnectionState?) {
            if (gen != generation) return
            when (newState) {
                PeerConnectionState.CONNECTING -> _state.value = LinkState.CONNECTING
                PeerConnectionState.CONNECTED -> _state.value = LinkState.CONNECTED
                PeerConnectionState.DISCONNECTED,
                PeerConnectionState.FAILED -> _state.value = LinkState.FAILED
                PeerConnectionState.CLOSED -> _state.value = LinkState.CLOSED
                else -> Unit
            }
        }
    }

    private suspend fun createSdp(start: (SdpObserver) -> Unit): SessionDescription =
        suspendCancellableCoroutine { cont ->
            start(object : SdpObserver {
                override fun onCreateSuccess(description: SessionDescription?) {
                    if (description != null) cont.resume(description)
                    else cont.resumeWithException(IllegalStateException("SDP kosong"))
                }
                override fun onSetSuccess() {}
                override fun onCreateFailure(error: String?) {
                    cont.resumeWithException(IllegalStateException(error ?: "Gagal membuat SDP"))
                }
                override fun onSetFailure(error: String?) {}
            })
        }

    private suspend fun setSdp(conn: PeerConnection, local: Boolean, description: SessionDescription) =
        suspendCancellableCoroutine<Unit> { cont ->
            val observer = object : SdpObserver {
                override fun onCreateSuccess(description: SessionDescription?) {}
                override fun onCreateFailure(error: String?) {}
                override fun onSetSuccess() { cont.resume(Unit) }
                override fun onSetFailure(error: String?) {
                    cont.resumeWithException(IllegalStateException(error ?: "Gagal menerapkan SDP"))
                }
            }
            if (local) conn.setLocalDescription(observer, description)
            else conn.setRemoteDescription(observer, description)
        }
}
