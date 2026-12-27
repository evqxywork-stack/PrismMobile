package com.movtery.zalithlauncher.feature.recording

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.os.Process
import android.os.SystemClock
import androidx.annotation.RequiresApi
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** AAC LC from Android's playback mixer, matching this app UID only. No mic source. */
@RequiresApi(29)
internal class PlaybackAudioEncoder(projection: MediaProjection, private val gainPercent:Int=100) {
    private var record: AudioRecord? = null
    private var codec: MediaCodec? = null
    private var running = false
    private var codecStarted = false
    private val pcm = ByteBuffer.allocateDirect(CHUNK).order(ByteOrder.nativeOrder())
    private var bytesPending = 0
    private var queuedFrames = 0L
    private var clock: AudioFrameClock? = null
    var hasSignal = false
        private set

    init {
        try {
            val configuration = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUid(Process.myUid())
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()
            val minSize = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
            if (minSize <= 0) throw IOException("Stereo playback capture unavailable")
            val audio = AudioRecord.Builder()
                .setAudioPlaybackCaptureConfig(configuration)
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(maxOf(minSize, CHUNK * 8))
                .build()
            record = audio
            if (audio.state != AudioRecord.STATE_INITIALIZED)
                throw IOException("Playback capture failed to initialize")
            val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec = c
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, CHANNELS).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 160_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, CHUNK)
            }
            c.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            c.start()
            codecStarted = true
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    fun start(videoOriginNs: Long) {
        if (running) return
        val audio = record ?: throw IOException("Playback capture closed")
        audio.startRecording()
        if (audio.recordingState != AudioRecord.RECORDSTATE_RECORDING)
            throw IOException("Couldn't start internal audio capture")
        running = true
        clock = AudioFrameClock(RATE, videoOriginNs, System.nanoTime())
    }

    /** Nonblocking audio reads; a single bounded PCM buffer, on the video worker. */
    fun pump(mux: RecordingTrackSink) {
        if (!running) return
        repeat(4) {
            drain(mux, false)
            if (bytesPending == 0) {
                pcm.clear()
                val count = record!!.read(pcm, CHUNK, AudioRecord.READ_NON_BLOCKING)
                if (count < 0) throw IOException("Playback capture returned error $count")
                if (count == 0) return
                if (count % BYTES_PER_FRAME != 0) throw IOException("Unaligned audio capture")
                bytesPending = count
                pcm.position(0)
                pcm.limit(count)
                if (gainPercent != 100) attenuateCapturedPcm(pcm,count,gainPercent)
                if (!hasSignal) {
                    var i = 0
                    while (i + 1 < count) {
                        if (pcm.getShort(i).toInt() != 0) { hasSignal = true; break }
                        i += 2
                    }
                }
            }
            if (!queuePending(0L)) return
        }
        drain(mux, false)
    }

    private fun queuePending(timeoutUs: Long): Boolean {
        if (bytesPending == 0) return true
        val c = codec ?: return false
        val index = c.dequeueInputBuffer(timeoutUs)
        if (index < 0) return false
        val input = c.getInputBuffer(index) ?: throw IOException("Missing AAC input buffer")
        input.clear()
        val count = minOf(bytesPending, input.remaining() / BYTES_PER_FRAME * BYTES_PER_FRAME)
        if (count <= 0) throw IOException("AAC input buffer too small")
        val end = pcm.position() + count
        val oldLimit = pcm.limit()
        pcm.limit(end)
        input.put(pcm)
        pcm.limit(oldLimit)
        c.queueInputBuffer(index, 0, count, clock!!.ptsUs(queuedFrames), 0)
        queuedFrames += count / BYTES_PER_FRAME
        bytesPending -= count
        return true
    }

    fun finish(mux: RecordingTrackSink) {
        if (!running) {
            mux.abandonAudio()
            return
        }
        record?.stop()
        running = false
        val c = codec ?: throw IOException("AAC encoder closed")
        val deadline = SystemClock.elapsedRealtime() + 3000L
        while (bytesPending > 0) {
            drain(mux, false)
            if (!queuePending(10_000) && SystemClock.elapsedRealtime() >= deadline)
                throw IOException("AAC input timed out")
        }
        while (true) {
            drain(mux, false)
            val index = c.dequeueInputBuffer(10_000)
            if (index >= 0) {
                c.queueInputBuffer(index, 0, 0, clock!!.ptsUs(queuedFrames), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                break
            }
            if (SystemClock.elapsedRealtime() >= deadline) throw IOException("AAC input timed out")
        }
        drain(mux, true)
    }

    private fun drain(mux: RecordingTrackSink, eos: Boolean) {
        val c = codec ?: return
        val info = MediaCodec.BufferInfo()
        val deadline = SystemClock.elapsedRealtime() + 3000L
        while (true) {
            when (val index = c.dequeueOutputBuffer(info, if (eos) 10_000L else 0L)) {
                MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!eos) return
                    if (SystemClock.elapsedRealtime() >= deadline) throw IOException("AAC encoder timed out")
                }
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> mux.format(RecordingMuxer.Track.AUDIO, c.outputFormat)
                else -> if (index >= 0) {
                    try {
                        if (info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            val output = c.getOutputBuffer(index) ?: throw IOException("Missing AAC output buffer")
                            mux.sample(RecordingMuxer.Track.AUDIO, output, info)
                        }
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
                    } finally { c.releaseOutputBuffer(index, false) }
                }
            }
        }
    }

    fun close() {
        if (running) runCatching { record?.stop() }
        running = false
        runCatching { record?.release() }; record = null
        if (codecStarted) runCatching { codec?.stop() }
        codecStarted = false
        runCatching { codec?.release() }; codec = null
    }

    companion object {
        const val RATE = 48_000
        private const val CHANNELS = 2
        private const val BYTES_PER_FRAME = CHANNELS * 2
        private const val CHUNK = 4096
    }
}

/** Sample count timestamps avoid frame pacing/worker scheduling jitter. */
internal class AudioFrameClock(private val sampleRate: Int, videoOriginNs: Long, audioStartNs: Long) {
    private val offsetUs = ((audioStartNs - videoOriginNs) / 1000L).coerceAtLeast(0L)
    fun ptsUs(frames: Long): Long = offsetUs + frames * 1_000_000L / sampleRate
}

/** Attenuation of signed 16-bit captured PCM only; no amplification/clipping or device volume change. */
internal fun attenuateCapturedPcm(buffer:ByteBuffer,count:Int,percent:Int) {
    val gain=percent.coerceIn(0,100)
    for(i in 0 until count-1 step 2){
        val sample=buffer.getShort(i).toInt()
        buffer.putShort(i,(sample*gain/100).toShort())
    }
}
