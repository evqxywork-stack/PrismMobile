package com.movtery.zalithlauncher.feature.recording

import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.IOException
import java.nio.ByteBuffer

/** Common encoded-track destination for streaming MP4 and the replay ring. */
internal interface RecordingTrackSink {
    fun hasAudioFormat(): Boolean
    fun format(track: RecordingMuxer.Track, format: MediaFormat)
    fun sample(track: RecordingMuxer.Track, source: ByteBuffer, info: MediaCodec.BufferInfo)
    fun abandonAudio()
}

/** Single recorder worker owns both tracks. Never retain a MediaCodec-owned buffer. */
internal class RecordingMuxer(private val mux: Sink, withAudio: Boolean) : RecordingTrackSink {
    interface Sink {
        fun addTrack(format: MediaFormat): Int
        fun start()
        fun writeSampleData(track: Int, buffer: ByteBuffer, info: MediaCodec.BufferInfo)
        fun stop()
        fun release()
    }
    constructor(mux: MediaMuxer, withAudio: Boolean) : this(object: Sink {
        override fun addTrack(format: MediaFormat) = mux.addTrack(format)
        override fun start() = mux.start()
        override fun writeSampleData(track: Int, buffer: ByteBuffer, info: MediaCodec.BufferInfo) =
            mux.writeSampleData(track, buffer, info)
        override fun stop() = mux.stop()
        override fun release() = mux.release()
    }, withAudio)
    override fun hasAudioFormat() = tracks.containsKey(Track.AUDIO)
    enum class Track { VIDEO, AUDIO }
    private data class Sample(val track: Track, val buffer: ByteBuffer, val info: MediaCodec.BufferInfo)
    private var needAudio = withAudio
    private val tracks = mutableMapOf<Track, Int>()
    private val previous = mutableMapOf<Track, Long>()
    private val pending = ArrayList<Sample>()
    private var pendingBytes = 0L
    var started = false
        private set
    var audioSamples = 0
        private set
    private var closed = false

    override fun format(track: Track, format: MediaFormat) {
        if (track == Track.AUDIO && !needAudio) return
        if (started || tracks.containsKey(track)) throw IOException("Recording encoder changed format twice")
        tracks[track] = mux.addTrack(format)
        startIfReady()
    }

    override fun sample(track: Track, source: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (track == Track.AUDIO && !needAudio) return
        if (info.size <= 0) return
        if (!tracks.containsKey(track)) throw IOException("Sample before recording track format")
        val buffer = source.duplicate().apply { position(info.offset); limit(info.offset + info.size) }
        val pts = maxOf(previous.getOrDefault(track, -1L) + 1, info.presentationTimeUs)
        previous[track] = pts
        if (started) {
            write(track, buffer, MediaCodec.BufferInfo().apply { set(info.offset, info.size, pts, info.flags) })
        } else {
            // A vendor codec may delay the second output format; bounded, never an unbounded queue.
            if (pendingBytes + info.size > MAX_PENDING_BYTES || pending.size >= MAX_PENDING_SAMPLES)
                throw IOException("Recording tracks did not become ready in time")
            val copy = ByteBuffer.allocateDirect(info.size).apply { put(buffer); flip() }
            val copied = MediaCodec.BufferInfo().apply { set(0, info.size, pts, info.flags) }
            pending.add(Sample(track, copy, copied))
            pendingBytes += info.size
        }
    }

    /** Explicitly finish silent if audio never produced a format; already-started track remains. */
    override fun abandonAudio() {
        if (!needAudio || started) return
        needAudio = false
        // If the audio format was added, MediaMuxer cannot remove its track. Keep that
        // track but do not claim audio; if there are samples, they are preserved.
        startIfReady()
    }

    private fun startIfReady() {
        if (started || !tracks.containsKey(Track.VIDEO) || (needAudio && !tracks.containsKey(Track.AUDIO))) return
        mux.start()
        started = true
        // No cross-track timestamp requirement, but interleave queued startup samples.
        pending.sortedBy { it.info.presentationTimeUs }.forEach { write(it.track, it.buffer, it.info) }
        pending.clear()
        pendingBytes = 0
    }

    private fun write(track: Track, buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        mux.writeSampleData(tracks.getValue(track), buffer, info)
        if (track == Track.AUDIO) audioSamples++
    }

    fun finish() {
        if (!started) throw IOException("Recording muxer never started")
        mux.stop()
        started = false
        mux.release()
        closed = true
    }

    fun close() {
        if (!closed) {
            if (started) runCatching { mux.stop() }
            runCatching { mux.release() }
        }
        closed = true
        pending.clear()
    }

    companion object {
        private const val MAX_PENDING_BYTES = 16L * 1024L * 1024L
        private const val MAX_PENDING_SAMPLES = 512
    }
}
