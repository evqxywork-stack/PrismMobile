package com.movtery.zalithlauncher.feature.recording

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import com.movtery.zalithlauncher.R

/** Single-use consent per recording. Never requests a microphone input source. */
class GameRecordingAudioController(private val activity: Activity, private val listener: Listener) {
    interface Listener {
        fun ready(projection: MediaProjection?)
        fun waiting(waiting: Boolean)
        fun failed(reason: String)
        fun revoked()
    }

    private var waiting = false
    private var resumed = false
    private var serviceRequested = false
    private var grant: Intent? = null
    private var closed = false

    fun start(withAudio: Boolean) {
        if (waiting || closed || serviceRequested) return
        if (!withAudio) {
            listener.ready(null)
            return
        }
        if (!supported()) {
            listener.failed(activity.getString(R.string.dotcraft_record_audio_unsupported))
            return
        }
        setWaiting(true)
        try {
            if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                activity.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), PERMISSION)
            else requestProjection()
        } catch (e: Exception) {
            fail(e.message)
        }
    }

    private fun requestProjection() {
        val manager = activity.getSystemService(MediaProjectionManager::class.java)
        // Android's dialog is named screen capture, but no virtual display is created.
        activity.startActivityForResult(manager.createScreenCaptureIntent(), CONSENT)
    }

    fun permissionResult(code: Int, results: IntArray): Boolean {
        if (code != PERMISSION) return false
        if (!waiting || closed) return true
        if (results.firstOrNull() != PackageManager.PERMISSION_GRANTED) fail(null)
        else try { requestProjection() } catch (e: Exception) { fail(e.message) }
        return true
    }

    fun activityResult(code: Int, result: Int, data: Intent?): Boolean {
        if (code != CONSENT) return false
        if (!waiting || closed) return true
        if (result != Activity.RESULT_OK || data == null) fail(null)
        else {
            grant = data
            tryStart()
        }
        return true
    }

    fun resume() { resumed = true; tryStart() }
    fun pause() { resumed = false }
    fun isWaiting() = waiting

    private fun tryStart() {
        val data = grant ?: return
        if (!resumed || !waiting || closed) return
        grant = null
        serviceRequested = true
        try {
            GamePlaybackCaptureService.begin(activity, data, object : GamePlaybackCaptureService.Listener {
                override fun ready(projection: MediaProjection) {
                    if (!waiting || closed || !resumed) {
                        finish()
                        return
                    }
                    setWaiting(false)
                    listener.ready(projection)
                }
                override fun failed(reason: String) { fail(reason) }
                override fun revoked() {
                    serviceRequested = false
                    if (waiting) fail(null)
                    else if (!closed) listener.revoked()
                }
            })
        } catch (e: Exception) {
            fail(e.message)
        }
    }

    private fun setWaiting(value: Boolean) {
        waiting = value
        listener.waiting(value)
    }

    private fun fail(reason: String?) {
        finish()
        if (!closed) listener.failed(reason ?: activity.getString(R.string.dotcraft_record_audio_denied))
    }

    fun finish() {
        grant = null
        if (serviceRequested) {
            serviceRequested = false
            GamePlaybackCaptureService.end(activity)
        }
        if (waiting) setWaiting(false)
    }

    fun destroy() { closed = true; finish() }

    companion object {
        private const val PERMISSION = 24701
        private const val CONSENT = 24702
        @JvmStatic fun supported() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    }
}
