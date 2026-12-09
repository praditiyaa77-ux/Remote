package id.nexus.shared.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CompletableDeferred

/**
 * Foreground service "mediaProjection". Android mewajibkan service jenis ini berjalan
 * (dan notifikasinya tampil) SEBELUM MediaProjection dibuat. Notifikasi ini tidak bisa
 * disembunyikan — itu proteksi sistem agar pengguna tahu layarnya sedang dibagikan.
 */
class ScreenShareService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat()
        ready?.complete(Unit)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        ready = null
        super.onDestroy()
    }

    private fun startForegroundCompat() {
        val channelId = "nexus_screen_share"
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(channelId) == null) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "Berbagi layar NEXUS", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("NEXUS sedang membagikan layar")
            .setContentText("Perangkat ini dapat dikendalikan dari Controller yang terhubung.")
            .setSmallIcon(android.R.drawable.presence_video_online)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, notification)
        }
    }

    companion object {
        @Volatile private var ready: CompletableDeferred<Unit>? = null

        suspend fun start(context: Context) {
            val deferred = CompletableDeferred<Unit>()
            ready = deferred
            context.startForegroundService(Intent(context, ScreenShareService::class.java))
            deferred.await()
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ScreenShareService::class.java))
        }
    }
}
