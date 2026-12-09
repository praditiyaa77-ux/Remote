package id.nexus.shared.control

import org.json.JSONObject

enum class GlobalKey(val wire: String) {
    BACK("back"), HOME("home"), RECENTS("recents");
    companion object { fun fromWire(v: String?) = entries.firstOrNull { it.wire == v } }
}

/** Pesan kontrol dikirim lewat data channel yang sama dengan ping/pong, dibedakan lewat awalan "NXC1:". */
sealed class ControlMessage {
    data class Hello(val screenWidth: Int, val screenHeight: Int) : ControlMessage()
    data class Tap(val xNorm: Float, val yNorm: Float) : ControlMessage()
    data class Swipe(
        val x1Norm: Float, val y1Norm: Float,
        val x2Norm: Float, val y2Norm: Float,
        val durationMs: Long,
    ) : ControlMessage()
    data class Key(val key: GlobalKey) : ControlMessage()

    companion object {
        private const val PREFIX = "NXC1:"
        private const val T_HELLO = "hello"
        private const val T_TAP = "tap"
        private const val T_SWIPE = "swipe"
        private const val T_KEY = "key"

        fun encode(msg: ControlMessage): String {
            val obj = JSONObject()
            when (msg) {
                is Hello -> obj.put("t", T_HELLO).put("w", msg.screenWidth).put("h", msg.screenHeight)
                is Tap -> obj.put("t", T_TAP).put("x", msg.xNorm).put("y", msg.yNorm)
                is Swipe -> obj.put("t", T_SWIPE)
                    .put("x1", msg.x1Norm).put("y1", msg.y1Norm)
                    .put("x2", msg.x2Norm).put("y2", msg.y2Norm)
                    .put("d", msg.durationMs)
                is Key -> obj.put("t", T_KEY).put("k", msg.key.wire)
            }
            return PREFIX + obj.toString()
        }

        fun isControl(text: String) = text.startsWith(PREFIX)

        fun decode(text: String): ControlMessage? {
            if (!isControl(text)) return null
            return runCatching {
                val obj = JSONObject(text.removePrefix(PREFIX))
                when (obj.optString("t")) {
                    T_HELLO -> Hello(obj.getInt("w"), obj.getInt("h"))
                    T_TAP -> Tap(obj.getDouble("x").toFloat(), obj.getDouble("y").toFloat())
                    T_SWIPE -> Swipe(
                        obj.getDouble("x1").toFloat(), obj.getDouble("y1").toFloat(),
                        obj.getDouble("x2").toFloat(), obj.getDouble("y2").toFloat(),
                        obj.getLong("d"),
                    )
                    T_KEY -> GlobalKey.fromWire(obj.optString("k"))?.let { Key(it) }
                    else -> null
                }
            }.getOrNull()
        }
    }
}
