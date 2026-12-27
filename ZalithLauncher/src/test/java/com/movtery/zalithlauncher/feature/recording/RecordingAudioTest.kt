package com.movtery.zalithlauncher.feature.recording

import android.app.Activity
import android.app.Application
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.projection.MediaProjection
import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class)
class RecordingAudioTest {
    @Test fun audioFrameClockUsesSharedOriginAndSampleCount() {
        val clock = AudioFrameClock(48_000, 2_000_000_000L, 2_015_000_000L)
        assertEquals(15_000L, clock.ptsUs(0))
        assertEquals(36_333L, clock.ptsUs(1024))
        assertEquals(60_015_000L, clock.ptsUs(48_000L * 60))
        assertEquals(0L, AudioFrameClock(48_000, 1000L, 0).ptsUs(0))
    }

    private class Sink : RecordingMuxer.Sink {
        data class Written(val track: Int, val pts: Long, val values: List<Byte>)
        val results = mutableListOf<Written>()
        var formats = 0
        var started = false
        var released = false
        override fun addTrack(format: MediaFormat): Int { assertFalse(started);return formats++ }
        override fun start() { assertFalse(started);started=true }
        override fun writeSampleData(track: Int, buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
            assertTrue(started)
            val read = buffer.duplicate()
            read.position(info.offset)
            val result = ByteArray(info.size)
            read.get(result)
            results.add(Written(track,info.presentationTimeUs,result.toList()))
        }
        override fun stop() { assertTrue(started);started=false }
        override fun release() { released=true }
    }
    private fun info(offset: Int, size: Int, pts: Long) = MediaCodec.BufferInfo().apply{set(offset,size,pts,0)}
    private val video get() = MediaFormat.createVideoFormat("video/avc",1280,720)
    private val audio get() = MediaFormat.createAudioFormat("audio/mp4a-latm",48000,2)

    @Test fun twoTracksWaitForBothFormatsAndCopyPendingBuffers() {
        val sink = Sink()
        val mux = RecordingMuxer(sink,true)
        mux.format(RecordingMuxer.Track.VIDEO,video)
        val data=ByteBuffer.wrap(byteArrayOf(9,1,2,3,9))
        mux.sample(RecordingMuxer.Track.VIDEO,data,info(1,3,0))
        data.put(1,99)
        assertFalse(sink.started)
        mux.format(RecordingMuxer.Track.AUDIO,audio)
        assertTrue(sink.started)
        assertEquals(listOf<Byte>(1,2,3),sink.results.single().values)
        mux.sample(RecordingMuxer.Track.AUDIO,ByteBuffer.wrap(byteArrayOf(4,5)),info(0,2,12000))
        mux.sample(RecordingMuxer.Track.AUDIO,ByteBuffer.wrap(byteArrayOf(6)),info(0,1,12000))
        assertEquals(listOf(0L,12000L,12001L),sink.results.map{it.pts})
        assertEquals(listOf(0,1,1),sink.results.map{it.track})
        assertEquals(2,mux.audioSamples)
        mux.finish()
        assertTrue(sink.released)
    }

    @Test fun silentFallbackRetainsVideoSamplesWithoutInventingAudio() {
        val sink=Sink();val mux=RecordingMuxer(sink,true)
        mux.format(RecordingMuxer.Track.VIDEO,video)
        mux.sample(RecordingMuxer.Track.VIDEO,ByteBuffer.wrap(byteArrayOf(7)),info(0,1,0))
        mux.abandonAudio()
        assertTrue(sink.started)
        assertEquals(1,sink.formats)
        assertEquals(0,mux.audioSamples)
        assertEquals(listOf<Byte>(7),sink.results.single().values)
        mux.finish()
    }

    @Test fun videoOnlyDoesNotWaitForAudioTrack() {
        val sink=Sink();val mux=RecordingMuxer(sink,false)
        mux.format(RecordingMuxer.Track.VIDEO,video)
        assertTrue(sink.started)
        mux.sample(RecordingMuxer.Track.VIDEO,ByteBuffer.wrap(byteArrayOf(1)),info(0,1,0))
        mux.finish()
        assertEquals(1,sink.formats)
        assertEquals(0,mux.audioSamples)
    }

    @Test fun declinedPermissionDoesNotStartSilentVideo() {
        val host=Robolectric.buildActivity(Activity::class.java).setup()
        val events=mutableListOf<String>()
        val c=GameRecordingAudioController(host.get(),object:GameRecordingAudioController.Listener{
            override fun ready(projection: MediaProjection?) { events.add("ready") }
            override fun waiting(waiting: Boolean) { events.add("waiting:$waiting") }
            override fun failed(reason: String) { events.add("failed") }
            override fun revoked() { events.add("revoked") }
        })
        c.resume()
        c.start(true)
        assertTrue(c.isWaiting())
        assertTrue(c.permissionResult(24701,intArrayOf(android.content.pm.PackageManager.PERMISSION_DENIED)))
        assertFalse(c.isWaiting())
        assertEquals(listOf("waiting:true","waiting:false","failed"),events)
        c.start(false)
        assertEquals("ready",events.last())
        c.destroy();host.pause().stop().destroy()
    }
}
