package com.movtery.zalithlauncher.feature.recording

import android.media.MediaCodec
import android.media.MediaFormat
import java.io.IOException
import java.nio.ByteBuffer
import java.util.ArrayDeque

/** Worker-only encoded ring; never stores uncompressed frames, never writes unrequested clips. */
internal class InstantReplayBuffer(
    private val durationUs: Long,
    private val byteBudget: Long
) {
    init { require(durationUs > 0 && byteBudget > 0) }

    data class Sample(val track: RecordingMuxer.Track, val ptsUs: Long, val key: Boolean, val data: ByteArray)
    data class Clip(val samples: List<Sample>, val videoCount: Int, val firstPtsUs: Long, val lastPtsUs: Long) {
        val durationUs get() = lastPtsUs - firstPtsUs
    }

    private val video = ArrayDeque<Sample>()
    private val audio = ArrayDeque<Sample>()
    private val latest = mutableMapOf<RecordingMuxer.Track, Long>()
    var usedBytes = 0L
        private set

    fun push(track: RecordingMuxer.Track, source: ByteBuffer, offset: Int, size: Int, ptsUs: Long, flags: Int) {
        if (size <= 0 || flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) return
        val isVideo = track == RecordingMuxer.Track.VIDEO
        val key = isVideo && (flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0)
        // Do not store an undecodable video tail or sound recorded before a usable video start.
        if (video.isEmpty() && !key) return
        if (size.toLong() + OVERHEAD > byteBudget) {
            if (isVideo) clearSamples()
            return
        }
        val pts = maxOf(0, ptsUs, latest.getOrDefault(track, -1) + 1)
        if (!isVideo && (pts < video.first.ptsUs || pts > video.last.ptsUs + 2_000_000L)) return
        latest[track] = pts
        // Discard old whole GOPs before allocation. If no new keyframe is available, wait
        // for the next one rather than saving a broken clip or exceeding the memory limit.
        val projectedEnd = if (isVideo) pts else video.peekLast()?.ptsUs ?: pts
        val cutoff = (projectedEnd - durationUs).coerceAtLeast(0)
        trimTime(cutoff)
        while (usedBytes + size + OVERHEAD > byteBudget && video.isNotEmpty()) {
            if (!dropFirstGop()) {
                clearSamples()
                break
            }
        }
        if (video.isEmpty() && !key) return
        if (!isVideo && pts < video.first.ptsUs) return
        require(offset >= 0 && size <= source.limit() - offset)
        val data = ByteArray(size)
        source.duplicate().apply { position(offset); limit(offset + size) }.get(data)
        val sample = Sample(track, pts, key, data)
        if (isVideo) video.addLast(sample) else audio.addLast(sample)
        usedBytes += cost(sample)
        trimAudioBeforeVideo()
        // Once the new keyframe arrives, old GOPs outside the requested window are removable.
        if (isVideo) trimTime(cutoff)
    }

    private fun trimTime(cutoffUs: Long) {
        while (video.isNotEmpty()) {
            val nextKey = video.asSequence().drop(1).firstOrNull { it.key } ?: break
            // Keep at most one preceding GOP for a cut; the saved clip chooses a keyframe >= cutoff.
            if (nextKey.ptsUs > cutoffUs) break
            dropFirstGop()
        }
        trimAudioBeforeVideo()
    }

    private fun dropFirstGop(): Boolean {
        if (video.asSequence().drop(1).none { it.key }) return false
        removeVideo()
        while (video.isNotEmpty() && !video.first.key) removeVideo()
        trimAudioBeforeVideo()
        return true
    }

    private fun removeVideo() { usedBytes -= cost(video.removeFirst()) }
    private fun trimAudioBeforeVideo() {
        val start = video.peekFirst()?.ptsUs ?: Long.MAX_VALUE
        while (audio.isNotEmpty() && audio.first.ptsUs < start) usedBytes -= cost(audio.removeFirst())
    }

    /** At the button event time, rebase to first decodable keyframe. A short warm-up is allowed. */
    fun snapshot(endUs: Long): Clip {
        val endVideo = video.lastOrNull { it.ptsUs <= endUs } ?: throw IOException("Replay is still buffering")
        val cutoff = (endUs - durationUs).coerceAtLeast(0)
        val frames = video.filter { it.ptsUs >= cutoff && it.ptsUs <= endVideo.ptsUs }.dropWhile { !it.key }
        if (frames.size < 2) throw IOException("Replay is still buffering; wait for more game frames")
        val start = frames.first().ptsUs
        val end = frames.last().ptsUs
        val sound = audio.filter { it.ptsUs in start..end }
        return Clip((frames + sound).sortedBy { it.ptsUs }, frames.size, start, end)
    }

    fun clearSamples() { video.clear(); audio.clear(); usedBytes = 0 }
    private fun cost(sample: Sample) = sample.data.size.toLong() + OVERHEAD

    private companion object { const val OVERHEAD = 128L }
}

/** Receives the same MediaCodec output as the ordinary recorder. No MediaMuxer until requested. */
internal class ReplayRecordingSink(seconds: Int, budget: Long) : RecordingTrackSink {
    val ring = InstantReplayBuffer(seconds * 1_000_000L, budget)
    private val formats = mutableMapOf<RecordingMuxer.Track, MediaFormat>()
    private var audioAbandoned = false

    override fun hasAudioFormat() = formats.containsKey(RecordingMuxer.Track.AUDIO)
    override fun format(track: RecordingMuxer.Track, format: MediaFormat) {
        if (track == RecordingMuxer.Track.AUDIO && audioAbandoned) return
        if (formats.containsKey(track)) throw IOException("Replay encoder changed format twice")
        formats[track] = format
    }
    override fun abandonAudio() { audioAbandoned = true }
    override fun sample(track: RecordingMuxer.Track, source: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (track == RecordingMuxer.Track.AUDIO && audioAbandoned) return
        if (!formats.containsKey(track)) throw IOException("Replay sample before track format")
        ring.push(track, source, info.offset, info.size, info.presentationTimeUs, info.flags)
    }

    /** The clip holds immutable encoded byte arrays. Export can run off the capture worker. */
    class Export(val clip: InstantReplayBuffer.Clip, private val formats: Map<RecordingMuxer.Track, MediaFormat>) {
        fun write(destination: () -> RecordingMuxer) {
            val mux = destination()
            try {
                mux.format(RecordingMuxer.Track.VIDEO, formats.getValue(RecordingMuxer.Track.VIDEO))
                if (clip.samples.any { it.track == RecordingMuxer.Track.AUDIO }) {
                    mux.format(RecordingMuxer.Track.AUDIO, formats.getValue(RecordingMuxer.Track.AUDIO))
                } else mux.abandonAudio()
                val scratch = ByteBuffer.allocateDirect(clip.samples.maxOf { it.data.size })
                clip.samples.forEach { sample ->
                    val info = MediaCodec.BufferInfo().apply {
                        set(0, sample.data.size, sample.ptsUs - clip.firstPtsUs,
                            if (sample.key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    }
                    scratch.clear()
                    scratch.put(sample.data).flip()
                    mux.sample(sample.track, scratch, info)
                }
                mux.finish()
            } finally { mux.close() }
        }
    }

    fun snapshot(endUs: Long) = Export(ring.snapshot(endUs), formats.toMap())

    fun clear() { ring.clearSamples(); formats.clear() }
}
