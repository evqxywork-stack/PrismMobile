package com.movtery.zalithlauncher.feature.recording

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.movtery.zalithlauncher.R

/**
 * Audio-only projection. Runs in the game process; the projection is never used to
 * create a virtual display or acquire the system screen.
 */
class GamePlaybackCaptureService : Service() {
    interface Listener {
        fun ready(projection: MediaProjection)
        fun failed(reason: String)
        fun revoked()
    }
    private var request: Request? = null
    private var projection: MediaProjection? = null
    private val callback = object : MediaProjection.Callback() {
        override fun onStop() {
            val r = request
            if (r != null && pending === r) {
                pending = null
                r.listener.revoked()
            }
            stopSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val r = pending
        if (r == null || intent?.getLongExtra("session", -1L) != r.id ||
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        request = r
        try {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL,
                getString(R.string.dotcraft_record_audio), NotificationManager.IMPORTANCE_LOW))
            val notification = Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.prism_mobile_notification)
                .setContentTitle(getString(R.string.dotcraft_record_audio))
                .setContentText(getString(R.string.dotcraft_record_audio_notification))
                .setOngoing(true).setOnlyAlertOnce(true).build()
            startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            @Suppress("DEPRECATION")
            val data = intent.getParcelableExtra<Intent>("grant")
                ?: throw IllegalStateException("Missing capture consent")
            val p = getSystemService(MediaProjectionManager::class.java)
                .getMediaProjection(Activity.RESULT_OK, data)
                ?: throw IllegalStateException("Audio projection unavailable")
            projection = p
            p.registerCallback(callback, Handler(Looper.getMainLooper()))
            if (pending === r) r.listener.ready(p) else stopSelf()
        } catch (e: Exception) {
            if (pending === r) {
                pending = null
                r.listener.failed(e.message ?: "Audio projection unavailable")
            }
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        val r = request
        val p = projection
        projection = null
        runCatching { p?.unregisterCallback(callback) }
        runCatching { p?.stop() }
        if (r != null && pending === r) {
            pending = null
            r.listener.revoked()
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private data class Request(val id: Long, val listener: Listener)
    companion object {
        private const val CHANNEL = "prism_game_audio_capture"
        private const val NOTIFICATION = 19348
        // All access is on the activity/service main thread in the same process.
        private var pending: Request? = null
        private var nextId = 0L

        fun begin(context: Context, data: Intent, listener: Listener) {
            check(pending == null) { "A capture session is already running" }
            val r = Request(++nextId, listener)
            pending = r
            try {
                context.startForegroundService(Intent(context, GamePlaybackCaptureService::class.java)
                    .putExtra("session", r.id).putExtra("grant", data))
            } catch (e: Exception) {
                pending = null
                throw e
            }
        }

        fun end(context: Context) {
            if (pending == null) return
            pending = null
            context.stopService(Intent(context, GamePlaybackCaptureService::class.java))
        }
    }
}
