package com.movtery.zalithlauncher.feature.recording

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.projection.MediaProjection
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.Surface
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import org.lwjgl.glfw.CallbackBridge
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.ArrayDeque
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Game-only recording. Two reusable buffers allow one capture to overlap encoding while
 * bounding memory/backpressure; no frame queues grow when gameplay or the encoder is slow.
 */
class GameVideoRecorder(
    context: Context,
    private val source: () -> View?,
    private val renderWidth: () -> Int,
    private val renderHeight: () -> Int,
    private val listener: Listener
) {
    enum class State { IDLE, STARTING, RECORDING, SAVING }
    interface Listener {
        fun stateChanged(state: State)
        fun saved(location: String)
        fun failed(reason: String)
    }

    private val appContext = context.applicationContext
    private val ui = Handler(Looper.getMainLooper())
    private var current: Session? = null
    var state = State.IDLE
        private set
    var activeFps = 0
        private set
    var activeWidth = 0
        private set
    var activeHeight = 0
        private set
    var lastSavedFps = 0
        private set
    var lastSavedAudioStatus = AudioStatus.OFF
        private set
    enum class AudioStatus { OFF, RECORDED, SILENT, PARTIAL, UNAVAILABLE, TRACK_PRESENT }
    var activeAudio = false
        private set
    var activeCodec = ""
        private set
    var activeBitrate = 0
        private set
    var lastSavedWidth = 0
        private set
    var lastSavedHeight = 0
        private set
    var lastSavedCodec = ""
        private set

    val replayDurationSeconds: Int get() = current?.replaySeconds ?: 0
    val isReplaySavePending: Boolean get() = current?.replaySavePending ?: false

    private inner class Session(val source: View, val width: Int, val height: Int, val requestedFps: Int,
                                val projection: MediaProjection?, val replaySeconds: Int, val quality: RecordingQuality) {
        var replaySavePending = false // UI thread; only one export at a time
        val thread = HandlerThread("DotCraft gameplay recorder").apply { start() }
        val worker = Handler(thread.looper)
        var initialized = false // UI thread
        var capturing = false // one asynchronous copy at a time
        var pending = 0 // copy + encode ownership, max two
        @Volatile var stop = false
        var finishing = false
        var failure: Exception? = null // UI only
        var workerFailure: Exception? = null // worker only
        var pacer: FramePacer? = null
        var copyFailureSince = 0L
        var lastTextureTimestamp = 0L
        var lastPresentedSerial = 0L
        val free = ArrayDeque<Bitmap>()
        val allBuffers = ArrayList<Bitmap>(2) // created on worker, released only after pending == 0
        var encoder: VideoEncoder? = null
        var firstTime = 0L // worker only
        var complete = false
        val closed = CountDownLatch(1)
        val exitHook = Thread({
            ui.post { if (current === this) this@GameVideoRecorder.stop() }
            runCatching { closed.await(12, TimeUnit.SECONDS) }
        }, "DotCraft video shutdown")
    }

    /** Requested FPS is a ceiling; codec selection can lower it or the recording dimensions. */
    @JvmOverloads fun start(requestedFps: Int = RecordingMode.MAX_FPS, projection: MediaProjection? = null) {
        startSession(requestedFps, projection, 0)
    }

    /** Explicitly start an in-memory replay session. No file is created until Save is pressed. */
    fun startReplay(requestedFps: Int, projection: MediaProjection?, seconds: Int) {
        require(seconds in listOf(15, 30, 60))
        startSession(minOf(30, requestedFps), projection, seconds)
    }

    private fun startSession(requestedFps: Int, projection: MediaProjection?, replaySeconds: Int) {
        if (current != null) return
        val view = source()
        val w = renderWidth()
        val h = renderHeight()
        if (!isReady(view) || w <= 0 || h <= 0) {
            listener.failed("The game has not rendered a frame yet.")
            return
        }
        val session = Session(view!!, w, h, RecordingMode.normalize(requestedFps), projection, replaySeconds, RecordingQuality.from(appContext))
        current = session
        activeFps = 0
        activeWidth = 0
        activeHeight = 0
        activeCodec = ""
        activeBitrate = 0
        lastSavedWidth = 0
        lastSavedHeight = 0
        lastSavedCodec = ""
        lastSavedFps = 0
        lastSavedAudioStatus = AudioStatus.OFF
        activeAudio = projection != null
        runCatching { Runtime.getRuntime().addShutdownHook(session.exitHook) }
        change(State.STARTING)
        session.worker.post {
            try {
                val encoder = VideoEncoder(appContext, session.width, session.height, session.requestedFps, session.projection, session.replaySeconds, session.quality)
                session.encoder = encoder
                repeat(2) { session.allBuffers.add(Bitmap.createBitmap(encoder.width, encoder.height, Bitmap.Config.ARGB_8888)) }
                ui.post {
                    if (current !== session) return@post
                    session.free.addAll(session.allBuffers)
                    session.initialized = true
                    activeFps = encoder.fps
                    activeWidth = encoder.width
                    activeHeight = encoder.height
                    activeCodec = encoder.mimeLabel
                    activeBitrate = encoder.configuredBitrate
                    session.pacer = FramePacer(encoder.fps, System.nanoTime())
                    if (session.stop) finish(session)
                    else {
                        change(State.RECORDING)
                        schedule(session)
                    }
                }
            } catch (e: Exception) {
                complete(session, e)
            } catch (e: OutOfMemoryError) {
                complete(session, IOException("Not enough memory to record gameplay.", e))
            }
        }
    }

    /** Save the most recent decodable window as of the tap, without stopping the ring. */
    fun saveReplay() {
        val session = current ?: return
        if (state != State.RECORDING || session.replaySeconds == 0 || session.replaySavePending || session.stop) return
        val tap = System.nanoTime()
        session.replaySavePending = true
        listener.stateChanged(state)
        session.worker.post {
            try {
                if (session.firstTime == 0L) throw IOException("Replay is still buffering")
                val export = session.encoder!!.prepareReplay((tap - session.firstTime).coerceAtLeast(0) / 1000)
                // Never block AudioRecord/MediaCodec pumping on gallery storage writes. Only one
                // immutable snapshot can be pinned; replay memory budget accounts for both copies.
                Thread({
                    try { replayResult(session, export.save(), null) }
                    catch (e: Exception) { replayResult(session, null, e.message ?: "Couldn't save the replay") }
                    catch (e: OutOfMemoryError) { replayResult(session, null, "Not enough memory to save the replay") }
                }, "Prism instant replay export").start()
            } catch (e: Exception) {
                replayResult(session, null, e.message ?: "Couldn't save the replay")
            } catch (e: OutOfMemoryError) {
                replayResult(session, null, "Not enough memory to save the replay")
            }
        }
    }

    private fun replayResult(session: Session, result: RecordedVideo?, failure: String?) {
        ui.post {
            if (current !== session) return@post
            session.replaySavePending = false
            listener.stateChanged(state)
            if (result != null) {
                lastSavedWidth = activeWidth
                lastSavedHeight = activeHeight
                lastSavedCodec = activeCodec
                lastSavedFps = result.measuredFps
                lastSavedAudioStatus = result.audioStatus
                listener.saved(result.location)
            } else listener.failed(failure ?: "Couldn't save the replay")
            if (session.stop) finish(session)
        }
    }

    fun stop() {
        val session = current ?: return
        session.stop = true
        change(State.SAVING)
        finish(session)
    }

    private fun change(newState: State) {
        state = newState
        listener.stateChanged(newState)
    }

    private fun schedule(session: Session) {
        if (current !== session || session.finishing || session.stop) return
        val delay = session.pacer!!.delayMillis(System.nanoTime())
        ui.postDelayed({ tick(session) }, delay)
    }

    private fun tick(session: Session) {
        if (current !== session || session.finishing || session.stop) return
        val now = System.nanoTime()
        if (session.pacer!!.advance(now) && !session.capturing && session.free.isNotEmpty()) {
            capture(session)
        }
        // Independent cadence permits capture/encoding overlap but drops slots under pressure.
        schedule(session)
    }

    private fun capture(session: Session) {
        val view = session.source
        if (!isReady(view)) {
            noteCopyFailure(session)
            return
        }
        // OpenGL/VirGL/Zink swap notifications distinguish fresh producer frames even when
        // using SurfaceView. A backend without the notification falls back to sampling.
        val serial = runCatching { CallbackBridge.getPresentedFrameSerial() }.getOrDefault(0L)
        if (serial > 0L && serial == session.lastPresentedSerial) return
        if (view is TextureView) {
            // Game texture timestamps prevent duplicate readbacks when the compositor/game is slower.
            val timestamp = runCatching { view.surfaceTexture?.timestamp ?: 0L }.getOrDefault(0L)
            if (timestamp > 0L && timestamp == session.lastTextureTimestamp) return
        }
        val frame = session.free.removeFirst()
        session.pending++
        session.capturing = true
        try {
            when (view) {
                is SurfaceView -> PixelCopy.request(view, frame, { result ->
                    copied(session, frame, result == PixelCopy.SUCCESS, serial)
                }, ui)
                is TextureView -> {
                    view.getBitmap(frame)
                    val copiedTimestamp = runCatching { view.surfaceTexture?.timestamp ?: 0L }.getOrDefault(0L)
                    if (copiedTimestamp > 0L) session.lastTextureTimestamp = copiedTimestamp
                    copied(session, frame, true, serial)
                }
                else -> copied(session, frame, false)
            }
        } catch (_: Exception) {
            copied(session, frame, false)
        }
    }

    private fun noteCopyFailure(session: Session) {
        val now = System.nanoTime()
        if (session.copyFailureSince == 0L) session.copyFailureSince = now
        if (now - session.copyFailureSince >= 4_000_000_000L) {
            session.failure = IOException("The game surface is unavailable.")
            stop()
        }
    }

    private fun copied(session: Session, frame: Bitmap, ok: Boolean, serial: Long = 0L) {
        session.capturing = false
        if (!ok) {
            noteCopyFailure(session)
            releaseFrame(session, frame)
            return
        }
        session.copyFailureSince = 0L
        if (serial > 0L) session.lastPresentedSerial = serial
        // Timestamp at capture completion, not after waiting for the encoder thread.
        val timestamp = System.nanoTime()
        session.worker.post {
            var failure: Exception? = session.workerFailure
            if (failure == null) {
                try {
                    if (session.firstTime == 0L) {
                        session.firstTime = timestamp
                        if (!session.stop) {
                            session.encoder!!.startAudio(timestamp)
                            if (session.projection != null) pumpAudio(session)
                        }
                    }
                    session.encoder!!.frame(frame, timestamp - session.firstTime)
                } catch (e: Exception) {
                    session.workerFailure = e
                    failure = e
                } catch (e: OutOfMemoryError) {
                    val error = IOException("Not enough memory for gameplay capture", e)
                    session.workerFailure = error
                    failure = error
                }
            }
            ui.post {
                if (failure != null && session.failure == null) {
                    session.failure = failure
                    session.stop = true
                    if (current === session) change(State.SAVING)
                }
                releaseFrame(session, frame)
            }
        }
    }

    private fun pumpAudio(session: Session) {
        if (session.stop || session.complete) return
        try {
            if (session.encoder?.pumpAudio() == true)
                session.worker.postDelayed({ pumpAudio(session) }, 10L)
        } catch (e: Exception) {
            session.workerFailure = e
            ui.post {
                if (current === session && session.failure == null) {
                    session.failure = e
                    stop()
                }
            }
        } catch (e: OutOfMemoryError) {
            val error = IOException("Not enough memory for audio capture", e)
            session.workerFailure = error
            ui.post {
                if (current === session && session.failure == null) {
                    session.failure = error
                    stop()
                }
            }
        }
    }

    private fun releaseFrame(session: Session, frame: Bitmap) {
        session.free.addLast(frame)
        session.pending--
        if (session.stop) finish(session)
    }

    private fun finish(session: Session) {
        if (session.finishing || session.pending != 0 || !session.initialized || session.replaySavePending) return
        session.finishing = true
        val failure = session.failure
        session.worker.post { complete(session, failure) }
    }

    /** Worker owns encoder; normal finish waits until both reusable buffers are idle. */
    private fun complete(session: Session, cause: Exception?) {
        if (session.complete) return
        session.complete = true
        var failure = cause
        var result: RecordedVideo? = null
        try {
            if (cause == null && session.replaySeconds == 0) result = session.encoder?.finish()
        } catch (e: Exception) {
            failure = e
        } finally {
            session.encoder?.close()
            session.allBuffers.forEach { it.recycle() }
            session.thread.quitSafely()
            session.closed.countDown()
            runCatching { Runtime.getRuntime().removeShutdownHook(session.exitHook) }
        }
        ui.post {
            if (current !== session) return@post
            current = null
            if (result != null) {
                lastSavedWidth = activeWidth
                lastSavedHeight = activeHeight
                lastSavedCodec = activeCodec
            }
            lastSavedFps = result?.measuredFps ?: 0
            lastSavedAudioStatus = result?.audioStatus ?: AudioStatus.OFF
            activeAudio = false
            change(State.IDLE)
            if (failure == null && result != null) listener.saved(result!!.location)
            else if (failure != null || session.replaySeconds == 0)
                listener.failed(failure?.message ?: "No video frames were recorded.")
        }
    }

    companion object {
        @JvmStatic fun normalizeFps(value: Int): Int = RecordingMode.normalize(value)
        private fun isReady(view: View?): Boolean = when (view) {
            is SurfaceView -> view.isAttachedToWindow && view.holder.surface.isValid
            is TextureView -> view.isAttachedToWindow && view.isAvailable
            else -> false
        }
    }
}

private data class RecordedVideo(val location: String, val measuredFps: Int, val audioStatus: GameVideoRecorder.AudioStatus)

/** Android encoder/muxer and its EGL producer; all methods run on the recorder worker. */
private class VideoEncoder(private val context: Context, renderWidth: Int, renderHeight: Int, requestedFps: Int,
                           projection: MediaProjection?, private val replaySeconds: Int, private val quality:RecordingQuality) {
    private var codec: MediaCodec? = null
    private var input: Surface? = null
    private var egl: EncoderEgl? = null
    private var output: VideoOutput? = null
    private var muxer: RecordingTrackSink? = null
    private var audio: PlaybackAudioEncoder? = null
    private val isReplay = replaySeconds > 0
    // One encoded ring and one pinned export share at most 30 MiB, plus small mux scratch.
    private val replayBudget = (Runtime.getRuntime().maxMemory() / 24).coerceIn(2L * 1024 * 1024, 15L * 1024 * 1024)
    private val requestedAudio = projection != null
    private var audioFailed = false
    private var audioSignal = false
    private var audioStartMs = 0L
    private var started = false
    private var frames = 0
    private var samples = 0
    private var videoSaved = false
    private var firstPts = -1L
    private var previousPts = -1L
    val width: Int
    val height: Int
    val fps: Int
    val mimeLabel: String
    val configuredBitrate: Int

    private data class Candidate(val name: String, val mime: String, val mode: RecordingMode,
                                 val caps: MediaCodecInfo.VideoCapabilities, val hardware: Boolean)

    init {
        var selected: RecordingMode? = null
        var selectedMime = ""
        var selectedBitrate = 0
        try {
            val pixelLimit = if (isReplay) minOf(quality.pixelLimit,1280L*720) else quality.pixelLimit
            val captureSize = RecordingSize.fromRender(renderWidth, renderHeight, limit = pixelLimit)
            val candidates = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.flatMap { info ->
                if (!info.isEncoder) return@flatMap emptyList()
                MIMES.filter { mime -> info.supportedTypes.any { it.equals(mime, true) } }.flatMap { mime ->
                    runCatching {
                        val capabilities = info.getCapabilitiesForType(mime)
                        if (MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface !in capabilities.colorFormats)
                            return@runCatching emptyList<Candidate>()
                        val caps = capabilities.videoCapabilities
                        val hardware = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) info.isHardwareAccelerated
                            else !info.name.startsWith("OMX.google.", true) && !info.name.startsWith("c2.android.", true)
                        val limit = if (hardware) requestedFps else minOf(requestedFps, 30)
                        RecordingMode.candidates(captureSize.width, captureSize.height, limit, caps.widthAlignment, caps.heightAlignment) { mode ->
                            mode.pixels <= pixelLimit && mode.size.width <= captureSize.width &&
                                mode.size.height <= captureSize.height && supports(caps, mode)
                        }.map { Candidate(info.name, mime, it, caps, hardware) }
                    }.getOrDefault(emptyList())
                }
            }.sortedWith(compareByDescending<Candidate> { it.mode.fps }
                .thenBy { quality.codecPriority(it.mime) }.thenByDescending { it.mode.pixels }.thenByDescending { it.hardware }
                .thenBy { MIMES.indexOf(it.mime) }).distinctBy { listOf(it.name, it.mime, it.mode) }


            // Vendor capabilities sometimes overstate what can actually be configured. Try the
            // next supported profile if creation/configuration/start rejects a candidate.
            var lastFailure: Exception? = null
            for (candidate in candidates) {
                var c: MediaCodec? = null
                var surface: Surface? = null
                try {
                    val mode = candidate.mode
                    c = MediaCodec.createByCodecName(candidate.name)
                    val format = MediaFormat.createVideoFormat(candidate.mime, mode.size.width, mode.size.height).apply {
                        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                        // Encoded data and metadata need headroom; ring trimming is the hard backstop.
                        val replayRate = if (isReplay) ((replayBudget * 6 / replaySeconds) - 160_000L)
                            .coerceIn(250_000L, 6_000_000L).toInt() else Int.MAX_VALUE
                        setInteger(MediaFormat.KEY_BIT_RATE, quality.bitRate(mode.pixels,mode.fps,replayRate,
                            candidate.caps.bitrateRange.lower,candidate.caps.bitrateRange.upper))
                        setInteger(MediaFormat.KEY_FRAME_RATE, mode.fps)
                        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
                    }
                    c.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    surface = c.createInputSurface()
                    c.start()
                    codec = c
                    input = surface
                    started = true
                    selected = mode
                    selectedMime = candidate.mime
                    selectedBitrate = format.getInteger(MediaFormat.KEY_BIT_RATE)
                    break
                } catch (e: Exception) {
                    lastFailure = e
                    runCatching { c?.release() }
                    runCatching { surface?.release() }
                }
            }
            val mode = selected ?: throw IOException("No supported H.264/H.265 recording mode.", lastFailure)
            width = mode.size.width
            height = mode.size.height
            fps = mode.fps
            mimeLabel = if(selectedMime == MediaFormat.MIMETYPE_VIDEO_HEVC) "HEVC" else "AVC"
            configuredBitrate = selectedBitrate
            egl = EncoderEgl(input!!, width, height)
            if (isReplay) muxer = ReplayRecordingSink(replaySeconds, replayBudget)
            else {
                val destination = VideoOutput.create(context)
                output = destination
                muxer = RecordingMuxer(destination.createMuxer(), requestedAudio)
            }
            if (projection != null) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) throw IOException("Internal audio requires Android 10")
                audio = PlaybackAudioEncoder(projection, quality.audioPercent)
            }
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    /** Standard limits plus vendor-reported real-time performance when available. */
    private fun supports(caps: MediaCodecInfo.VideoCapabilities, mode: RecordingMode): Boolean = runCatching {
        val w = mode.size.width
        val h = mode.size.height
        if (!caps.areSizeAndRateSupported(w, h, mode.fps.toDouble())) return@runCatching false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val points = runCatching { caps.supportedPerformancePoints }.getOrNull()
            if (!points.isNullOrEmpty()) {
                val target = MediaCodecInfo.VideoCapabilities.PerformancePoint(w, h, mode.fps)
                return@runCatching points.any { it.covers(target) }
            }
        }
        val achievable = runCatching { caps.getAchievableFrameRatesFor(w, h) }.getOrNull()
        achievable == null || achievable.upper >= mode.fps * 0.99
    }.getOrDefault(false)

    fun startAudio(originNs: Long) {
        // Audio and video share the same monotonic origin. Start on the first captured frame.
        try {
            audio?.start(originNs)
            audioStartMs = SystemClock.elapsedRealtime()
        } catch (_: Exception) { markAudioFailed() }
    }

    fun pumpAudio(): Boolean {
        val encoder = audio ?: return false
        try {
            encoder.pump(muxer!!)
            audioSignal = audioSignal || encoder.hasSignal
            if (!muxer!!.hasAudioFormat() && SystemClock.elapsedRealtime() - audioStartMs > 2000L) {
                markAudioFailed()
                return false
            }
            return true
        } catch (_: Exception) {
            markAudioFailed()
            return false
        }
    }

    private fun markAudioFailed() {
        audioSignal = audioSignal || (audio?.hasSignal == true)
        audioFailed = true
        audio?.close()
        audio = null
        muxer?.abandonAudio()
    }

    fun frame(bitmap: Bitmap, ptsNs: Long) {
        drain(false)
        egl!!.draw(bitmap, ptsNs)
        frames++
        drain(false)
    }

    fun finish(): RecordedVideo {
        if (frames == 0) throw IOException("No video frames were recorded.")
        try {
            audio?.let { it.finish(muxer!!); audioSignal = audioSignal || it.hasSignal }
        } catch (_: Exception) { markAudioFailed() }
        finally { audio?.close(); audio = null }
        codec!!.signalEndOfInputStream()
        drain(true)
        val m = muxer as RecordingMuxer
        if (samples == 0 || !m.started) throw IOException("The encoder produced no video.")
        val status = when {
            !requestedAudio -> GameVideoRecorder.AudioStatus.OFF
            m.audioSamples == 0 -> GameVideoRecorder.AudioStatus.UNAVAILABLE
            audioFailed -> GameVideoRecorder.AudioStatus.PARTIAL
            !audioSignal -> GameVideoRecorder.AudioStatus.SILENT
            else -> GameVideoRecorder.AudioStatus.RECORDED
        }
        m.finish()
        muxer = null
        val location = output!!.publish()
        videoSaved = true
        return RecordedVideo(location, RecordingMode.measuredFps(samples, firstPts, previousPts), status)
    }

    fun prepareReplay(endUs: Long): ReplayExport {
        val sink = muxer as? ReplayRecordingSink ?: throw IOException("Instant replay is not active")
        val export = sink.snapshot(endUs)
        val hasAudio = export.clip.samples.any { it.track == RecordingMuxer.Track.AUDIO }
        // Prior nonzero PCM does not establish that THIS clip contains audible game sound.
        val status = when {
            !requestedAudio -> GameVideoRecorder.AudioStatus.OFF
            !hasAudio -> GameVideoRecorder.AudioStatus.UNAVAILABLE
            audioFailed -> GameVideoRecorder.AudioStatus.PARTIAL
            !audioSignal -> GameVideoRecorder.AudioStatus.SILENT
            else -> GameVideoRecorder.AudioStatus.TRACK_PRESENT
        }
        return ReplayExport(context, export, status, hasAudio)
    }

    private fun drain(eos: Boolean) {
        val c = codec ?: return
        val info = MediaCodec.BufferInfo()
        val deadline = SystemClock.elapsedRealtime() + if (eos) 5_000L else 0
        while (true) {
            val index = c.dequeueOutputBuffer(info, if (eos) 10_000 else 0)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!eos) return
                    if (SystemClock.elapsedRealtime() >= deadline) throw IOException("Video encoder timed out.")
                }
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    muxer!!.format(RecordingMuxer.Track.VIDEO, c.outputFormat)
                }
                index >= 0 -> {
                    try {
                        if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0) {
                            val buffer = c.getOutputBuffer(index) ?: throw IOException("Missing video buffer.")
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            // A muxer track requires monotonically increasing timestamps.
                            info.presentationTimeUs = maxOf(previousPts + 1, info.presentationTimeUs)
                            previousPts = info.presentationTimeUs
                            if (firstPts < 0L) firstPts = previousPts
                            muxer!!.sample(RecordingMuxer.Track.VIDEO, buffer, info)
                            samples++
                        }
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
                    } finally {
                        c.releaseOutputBuffer(index, false)
                    }
                }
            }
        }
    }

    fun close() {
        runCatching { egl?.close() }
        if (started) runCatching { codec?.stop() }
        runCatching { codec?.release() }
        runCatching { input?.release() }
        runCatching { audio?.close() }
        runCatching { (muxer as? RecordingMuxer)?.close() }
        runCatching { (muxer as? ReplayRecordingSink)?.clear() }
        if (!videoSaved) runCatching { output?.discard() }
    }

    companion object { private val MIMES = listOf("video/avc", "video/hevc") }
}

/** Export owns only an immutable encoded snapshot, not any live codec or capture buffers. */
private class ReplayExport(private val context: Context, private val export: ReplayRecordingSink.Export,
                           private val status: GameVideoRecorder.AudioStatus, private val hasAudio: Boolean) {
    fun save(): RecordedVideo {
        var destination: VideoOutput? = null
        try {
            export.write {
                val file = VideoOutput.create(context, true)
                destination = file
                RecordingMuxer(file.createMuxer(), hasAudio)
            }
            val location = destination!!.publish()
            destination = null
            val clip = export.clip
            return RecordedVideo(location, RecordingMode.measuredFps(clip.videoCount, clip.firstPtsUs, clip.lastPtsUs), status)
        } finally { destination?.discard() }
    }
}

/** Draw exactly the producer bitmap onto a recordable codec surface using an isolated EGL context. */
private class EncoderEgl(surface: Surface, private val width: Int, private val height: Int) {
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var target: EGLSurface = EGL14.EGL_NO_SURFACE
    private var program = 0
    private var texture = 0
    private val vertices = ByteBuffer.allocateDirect(16 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        // Bitmap rows are top-down. Match the top row with the top edge of the encoded frame.
        put(floatArrayOf(-1f, 1f, 0f, 0f, -1f,-1f, 0f,1f, 1f,1f, 1f,0f, 1f,-1f, 1f,1f))
        position(0)
    }
    private var pos = 0
    private var tex = 0
    init {
        try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            check(display != EGL14.EGL_NO_DISPLAY)
            check(EGL14.eglInitialize(display, IntArray(2), 0, IntArray(2), 0))
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            val attributes = intArrayOf(
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                0x3142, 1, // EGL_RECORDABLE_ANDROID
                EGL14.EGL_NONE
            )
            check(EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0)
            val config = configs[0]!!
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            check(context != EGL14.EGL_NO_CONTEXT)
            target = EGL14.eglCreateWindowSurface(display, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
            check(target != EGL14.EGL_NO_SURFACE)
            check(EGL14.eglMakeCurrent(display, target, target, context))
            val vs = shader(GLES20.GL_VERTEX_SHADER, "attribute vec2 aPos; attribute vec2 aTex; varying vec2 uv; void main(){gl_Position=vec4(aPos,0.,1.);uv=aTex;}")
            val fs = shader(GLES20.GL_FRAGMENT_SHADER, "precision mediump float; varying vec2 uv; uniform sampler2D frame; void main(){gl_FragColor=texture2D(frame,uv);}")
            program = GLES20.glCreateProgram()
            GLES20.glAttachShader(program, vs)
            GLES20.glAttachShader(program, fs)
            GLES20.glLinkProgram(program)
            val linked = IntArray(1)
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linked, 0)
            GLES20.glDeleteShader(vs)
            GLES20.glDeleteShader(fs)
            check(linked[0] != 0) { GLES20.glGetProgramInfoLog(program) }
            GLES20.glUseProgram(program)
            pos = GLES20.glGetAttribLocation(program, "aPos")
            tex = GLES20.glGetAttribLocation(program, "aTex")
            val textures = IntArray(1)
            GLES20.glGenTextures(1, textures, 0)
            texture = textures[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, width, height, 0,
                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
            GLES20.glViewport(0,0,width,height)
            GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "frame"), 0)
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    private fun shader(type: Int, source: String): Int {
        val id = GLES20.glCreateShader(type)
        GLES20.glShaderSource(id, source)
        GLES20.glCompileShader(id)
        val success = IntArray(1)
        GLES20.glGetShaderiv(id, GLES20.GL_COMPILE_STATUS, success, 0)
        check(success[0] != 0) { GLES20.glGetShaderInfoLog(id) }
        return id
    }

    fun draw(bitmap: Bitmap, ptsNs: Long) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bitmap)
        vertices.position(0)
        GLES20.glVertexAttribPointer(pos, 2, GLES20.GL_FLOAT, false, 16, vertices)
        GLES20.glEnableVertexAttribArray(pos)
        vertices.position(2)
        GLES20.glVertexAttribPointer(tex, 2, GLES20.GL_FLOAT, false, 16, vertices)
        GLES20.glEnableVertexAttribArray(tex)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        check(GLES20.glGetError() == GLES20.GL_NO_ERROR) { "Video frame upload failed." }
        check(EGLExt.eglPresentationTimeANDROID(display, target, ptsNs))
        check(EGL14.eglSwapBuffers(display, target)) { "Video encoder surface stopped." }
    }

    fun close() {
        if (display != EGL14.EGL_NO_DISPLAY) {
            if (context != EGL14.EGL_NO_CONTEXT && target != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(display, target, target, context)
                if (texture != 0) GLES20.glDeleteTextures(1, intArrayOf(texture), 0)
                if (program != 0) GLES20.glDeleteProgram(program)
            }
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (target != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, target)
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
            EGL14.eglReleaseThread()
            // This process may already be using the default EGL display for Minecraft
            // and Android UI rendering. Do not terminate that shared display.
        }
    }
}

/** Public gallery on Android 10+, app-specific Movies directory on Android 8/9. */
private class VideoOutput(
    private val context: Context, private val uri: Uri?, private val descriptor: ParcelFileDescriptor?,
    private val file: File?, private val name: String
) {
    fun createMuxer(): MediaMuxer = if (descriptor != null)
        MediaMuxer(descriptor.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    else MediaMuxer(file!!.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

    fun publish(): String {
        descriptor?.close()
        if (uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            check(context.contentResolver.update(uri, values, null, null) > 0) { "Couldn't publish video." }
            return "Movies/DotCraft/$name"
        }
        // On Android 8/9 the app-specific file is kept hidden while the muxer writes.
        // Publish only the finalized recording; never overwrite another video.
        val partial=file!!
        return LegacyRecordingOutput.publish(partial,name).absolutePath
    }

    fun discard() {
        runCatching { descriptor?.close() }
        if (uri != null) context.contentResolver.delete(uri, null, null)
        else file?.delete()
    }

    companion object {
        fun create(context: Context, replay: Boolean = false): VideoOutput {
            val time = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
            val kind = if (replay) "Replay_" else ""
            val name = "DotCraft_${kind}${time}_${UUID.randomUUID().toString().take(6)}.mp4"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, name)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/DotCraft")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("Couldn't create a recording in Movies/DotCraft.")
                try {
                    val pfd = resolver.openFileDescriptor(uri, "rw") ?: throw IOException("Couldn't open video file.")
                    return VideoOutput(context, uri, pfd, null, name)
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw e
                }
            }
            val parent = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
                ?: throw IOException("External storage unavailable.")
            val folder = File(parent, "DotCraft")
            if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Couldn't create video folder.")
            return VideoOutput(context, null, null, LegacyRecordingOutput.partial(folder,name), name)
        }
    }
}
