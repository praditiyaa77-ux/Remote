package id.nexus.shared.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import id.nexus.shared.control.GlobalKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Menjalankan perintah dari Controller: ketuk, geser, dan tombol navigasi global.
 * Harus diaktifkan manual oleh pengguna di Pengaturan > Aksesibilitas; Android tidak
 * mengizinkan aplikasi mengaktifkan ini sendiri.
 */
class NexusAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _ready.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        _ready.value = false
        return super.onUnbind(intent)
    }

    fun tapAt(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 80)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long) {
        val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs.coerceIn(50, 5_000))
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun global(key: GlobalKey) {
        val action = when (key) {
            GlobalKey.BACK -> GLOBAL_ACTION_BACK
            GlobalKey.HOME -> GLOBAL_ACTION_HOME
            GlobalKey.RECENTS -> GLOBAL_ACTION_RECENTS
        }
        performGlobalAction(action)
    }

    companion object {
        @Volatile private var instance: NexusAccessibilityService? = null
        private val _ready = MutableStateFlow(false)
        val ready: StateFlow<Boolean> = _ready

        fun current(): NexusAccessibilityService? = instance

        /** Cek apakah pengguna sudah mengaktifkan layanan ini lewat Pengaturan sistem. */
        fun isEnabledInSettings(context: Context): Boolean {
            val expected = "${context.packageName}/${NexusAccessibilityService::class.java.name}"
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabled)
            return splitter.any { it.equals(expected, ignoreCase = true) }
        }
    }
}
