package id.nexus.shared.signal

import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

enum class SignalKind(val wire: String) {
    OFFER("o"),
    ANSWER("a");

    companion object {
        fun fromWire(value: String?): SignalKind? = entries.firstOrNull { it.wire == value }
    }
}

data class Signal(val kind: SignalKind, val sdp: String)

/**
 * Mengubah SDP menjadi teks pendek (JSON -> GZIP -> Base64 URL-safe) agar muat di QR
 * dan mudah dikirim lewat chat. Format: "NXR1:<base64url>".
 */
object SignalCodec {
    private const val PREFIX = "NXR1:"
    private const val FLAGS = Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING

    fun encode(signal: Signal): String {
        val json = JSONObject()
            .put("k", signal.kind.wire)
            .put("s", signal.sdp)
            .toString()
        val buffer = ByteArrayOutputStream()
        GZIPOutputStream(buffer).use { it.write(json.toByteArray(Charsets.UTF_8)) }
        return PREFIX + Base64.encodeToString(buffer.toByteArray(), FLAGS)
    }

    fun decode(text: String): Signal? {
        val trimmed = text.trim()
        if (!trimmed.startsWith(PREFIX)) return null
        return runCatching {
            val raw = Base64.decode(trimmed.removePrefix(PREFIX), FLAGS)
            val json = GZIPInputStream(raw.inputStream()).use { it.readBytes() }
                .toString(Charsets.UTF_8)
            val obj = JSONObject(json)
            val kind = SignalKind.fromWire(obj.optString("k")) ?: return null
            Signal(kind, obj.getString("s"))
        }.getOrNull()
    }
}
