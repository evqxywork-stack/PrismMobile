package com.movtery.zalithlauncher.feature.recording

import android.app.Application
import android.media.MediaCodec
import android.media.MediaFormat
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AlertDialog
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.databinding.ViewGameMenuBinding
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.ui.dotcraft.PrismGameMenu
import com.movtery.zalithlauncher.utils.path.PathManager
import java.io.IOException
import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w800dp-h460dp-land-mdpi")
class InstantReplayTest {
    private val video = RecordingMuxer.Track.VIDEO
    private val audio = RecordingMuxer.Track.AUDIO
    private fun push(ring: InstantReplayBuffer, track: RecordingMuxer.Track, pts: Long,
                     key: Boolean = false, size: Int = 1) {
        ring.push(track, ByteBuffer.wrap(ByteArray(size) { 5 }), 0, size, pts,
            if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
    }

    @Test fun rollingWindowUsesOnlyDecodableFramesAndMatchingAudio() {
        val ring = InstantReplayBuffer(15_000_000L, 100_000)
        push(ring, video, 0, false)
        push(ring, audio, 0)
        assertEquals(0L, ring.usedBytes)
        for (i in 0..40) {
            val pts = i * 500_000L
            push(ring, video, pts, i % 2 == 0)
            push(ring, audio, pts + 200_000L)
        }
        val clip = ring.snapshot(20_100_000)
        // The last 15 seconds begin at 5.1s, so start from the first keyframe at 6s.
        assertEquals(6_000_000L, clip.firstPtsUs)
        assertEquals(20_000_000L, clip.lastPtsUs)
        assertTrue(clip.samples.first().key)
        assertTrue(clip.samples.all { it.ptsUs in clip.firstPtsUs..clip.lastPtsUs })
        assertTrue(clip.samples.any { it.track == audio })
        assertTrue(clip.durationUs <= 15_000_000L)
        assertThrows(IOException::class.java) { ring.snapshot(40_000_000) }
    }

    @Test fun hardLimitNeverStoresAnIncompleteGop() {
        val ring = InstantReplayBuffer(60_000_000, 900)
        for (i in 0..200) {
            push(ring, video, i*100_000L, i % 3 == 0, size=32)
            push(ring, audio, i*100_000L + 10_000, size=8)
            assertTrue(ring.usedBytes <= 900L)
        }
        ring.clearSamples()
        push(ring, video, 30_000_000, key=true, size=1000)
        assertEquals(0L, ring.usedBytes)
        push(ring, video, 31_000_000)
        assertEquals(0L, ring.usedBytes)
        push(ring, video, 32_000_000, key=true, size=80)
        push(ring, video, 32_033_000, size=80)
        assertTrue(ring.snapshot(32_040_000).samples.first().key)
        ring.clearSamples()
        assertEquals(0L, ring.usedBytes)
        assertThrows(IOException::class.java) { ring.snapshot(32_040_000) }
    }

    private class MuxSink: RecordingMuxer.Sink {
        data class Write(val track: Int, val pts: Long, val flags: Int, val byte: Byte)
        val writes = mutableListOf<Write>()
        var formats = 0
        var released = false
        override fun addTrack(format: MediaFormat) = formats++
        override fun start() = Unit
        override fun stop() = Unit
        override fun release() { released = true }
        override fun writeSampleData(track: Int, buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
            writes.add(Write(track, info.presentationTimeUs, info.flags, buffer.get(info.offset)))
        }
    }

    @Test fun immutableSnapshotExportsRebasedVideoAndAudioAndRingCanContinue() {
        val replay = ReplayRecordingSink(15, 50_000)
        replay.format(video, MediaFormat.createVideoFormat("video/avc", 640,360))
        replay.format(audio, MediaFormat.createAudioFormat("audio/mp4a-latm", 48000, 2))
        val data = ByteBuffer.wrap(byteArrayOf(9, 7, 9))
        replay.sample(video, data, MediaCodec.BufferInfo().apply{set(1,1,1_000_000, MediaCodec.BUFFER_FLAG_KEY_FRAME)})
        data.put(1, 3)
        replay.sample(audio, data, MediaCodec.BufferInfo().apply{set(1,1,1_012_000,0)})
        replay.sample(video, data, MediaCodec.BufferInfo().apply{set(1,1,1_033_000,0)})
        val first = replay.snapshot(1_040_000)
        // Eviction and future writes cannot affect the exported snapshot.
        push(replay.ring, video, 18_000_000, key=true)
        push(replay.ring, video, 18_033_000)
        val sink = MuxSink()
        first.write { RecordingMuxer(sink,true) }
        assertEquals(2,sink.formats)
        assertEquals(listOf(0L,12_000L,33_000L), sink.writes.map { it.pts })
        assertEquals(listOf(0,1,0),sink.writes.map{it.track})
        assertEquals(7.toByte(),sink.writes.first().byte)
        assertEquals(MediaCodec.BUFFER_FLAG_KEY_FRAME,sink.writes.first().flags)
        assertTrue(sink.released)
        val second = MuxSink()
        replay.snapshot(18_040_000).write { RecordingMuxer(second,false) }
        assertEquals(1,second.formats)
        assertEquals(listOf(0L,33_000L),second.writes.map{it.pts})
    }

    private fun find(view:View,predicate:(View)->Boolean):View? {
        if(predicate(view)) return view
        if(view is ViewGroup) for(i in 0 until view.childCount) find(view.getChildAt(i),predicate)?.let{return it}
        return null
    }

    @Test fun realVideoPageReplayButtonsRequireOptInAndExportCanRepeat() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir = app.cacheDir.absolutePath
        PathManager.initContextConstants(app)
        Settings.refreshSettings()
        val host = Robolectric.buildActivity(AppCompatActivity::class.java)
        host.get().setTheme(R.style.AppTheme)
        host.create().start().resume().visible()
        val activity = host.get()
        ContextExecutor.setActivity(activity)
        val binding = ViewGameMenuBinding.inflate(activity.layoutInflater)
        PrismGameMenu.install(binding, {}) {}
        val toggles = mutableListOf<Int>()
        var saves = 0
        val control = ReplayControl.attach(activity,binding.gameRecordToggle,{ toggles.add(it) },{ saves++ })
        activity.setContentView(binding.root)
        fun button(label: String) = find(binding.root){ it is Button && it.text.toString()==label } as Button
        try {
            find(binding.root){it is Button && it.contentDescription=="Видео"}!!.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val start = button("Включить мгновенный повтор")
            assertTrue(start.isEnabled)
            assertFalse(button("Сохранить последние секунды").isEnabled)
            assertTrue(toggles.isEmpty())
            button("Последние 30 сек.").performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val dialog = ShadowDialog.getLatestDialog() as AlertDialog
            assertEquals("Последние 60 сек.",dialog.listView.adapter.getItem(2))
            dialog.listView.performItemClick(dialog.listView.getChildAt(2),2,dialog.listView.adapter.getItemId(2))
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(start.performClick())
            assertEquals(listOf(60), toggles)
            control.render(GameVideoRecorder.State.IDLE,0,false,true)
            assertFalse(start.isEnabled)
            control.render(GameVideoRecorder.State.RECORDING,60,false,false)
            val save = button("Сохранить последние секунды")
            assertTrue(save.isEnabled)
            save.performClick()
            assertEquals(1,saves)
            control.render(GameVideoRecorder.State.RECORDING,60,true,false)
            assertFalse(save.isEnabled)
            control.render(GameVideoRecorder.State.RECORDING,60,false,false)
            save.performClick()
            assertEquals(2,saves)
            assertTrue(button("Выключить мгновенный повтор").isEnabled)
            control.render(GameVideoRecorder.State.IDLE,0,false,false)
            assertFalse(save.isEnabled)
        } finally {
            activity.getSharedPreferences("prism_recording",0).edit().remove("replay_seconds").apply()
            host.pause().stop().destroy()
        }
    }
}
