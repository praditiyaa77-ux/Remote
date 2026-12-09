package id.nexus.shared.rtc

import id.nexus.shared.BuildConfig
import org.webrtc.PeerConnection

object IceConfig {
    private val stunUrls = listOf(
        "stun:stun.l.google.com:19302",
        "stun:stun1.l.google.com:19302",
    )

    val hasTurn: Boolean get() = BuildConfig.TURN_URL.isNotBlank()

    fun servers(): List<PeerConnection.IceServer> {
        val list = mutableListOf(
            PeerConnection.IceServer.builder(stunUrls).createIceServer()
        )
        if (hasTurn) {
            list += PeerConnection.IceServer.builder(BuildConfig.TURN_URL)
                .setUsername(BuildConfig.TURN_USER)
                .setPassword(BuildConfig.TURN_PASS)
                .createIceServer()
        }
        return list
    }
}
