package com.movtery.zalithlauncher.feature.recording

import android.app.Application
import android.view.View
import androidx.appcompat.app.AlertDialog
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.utils.path.PathManager
import org.robolectric.shadows.ShadowDialog
import org.robolectric.Shadows.shadowOf
import android.os.Looper
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.databinding.ViewGameMenuBinding
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w800dp-h460dp-land-mdpi")
class GameRecordingEntryTest {
    @Test fun gameMenuIncludesRussianRecordingControl() {
        val controller = Robolectric.buildActivity(FragmentActivity::class.java)
        val activity = controller.get()
        activity.setTheme(R.style.AppTheme)
        controller.create().start().resume().visible()
        val binding = ViewGameMenuBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        assertEquals(activity.getString(R.string.dotcraft_record_start), binding.gameRecordToggle.text.toString())
        assertEquals("Начать запись игры", binding.gameRecordToggle.text.toString())
        assertTrue(binding.gameRecordToggle.isEnabled)
        assertTrue(binding.gameRecordAudio.isChecked)
        assertEquals("Записывать звук игры",binding.gameRecordAudio.text.toString())
        assertTrue(activity.getString(R.string.dotcraft_record_info).contains("микрофон"))
        assertTrue(activity.getString(R.string.dotcraft_record_info).contains("MP4"))
        controller.pause().stop().destroy()
    }

    @Test fun actualGameMenuRateChoicePersists120And60() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir = app.cacheDir.absolutePath
        PathManager.initContextConstants(app)
        Settings.refreshSettings()
        val controller = Robolectric.buildActivity(FragmentActivity::class.java)
        val activity = controller.get()
        activity.setTheme(R.style.AppTheme)
        controller.create().start().resume().visible()
        val binding = ViewGameMenuBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        try {
            AllSettings.gameRecordingFps.put(60).save()
            RecordingRateControl.attach(activity, binding.gameRecordFps)
            assertEquals("До 60 FPS", binding.gameRecordFps.text.toString())
            assertTrue(binding.gameRecordFps.performClick())
            shadowOf(Looper.getMainLooper()).idle()
            val dialog = ShadowDialog.getLatestDialog() as AlertDialog
            assertEquals("120 FPS", dialog.listView.adapter.getItem(5).toString())
            dialog.listView.performItemClick(dialog.listView.getChildAt(5), 5, dialog.listView.adapter.getItemId(5))
            shadowOf(Looper.getMainLooper()).idle()
            Settings.refreshSettings()
            assertEquals(120, AllSettings.gameRecordingFps.getValue())
            assertEquals("До 120 FPS", binding.gameRecordFps.text.toString())
        } finally {
            AllSettings.gameRecordingFps.put(120).save()
            controller.pause().stop().destroy()
        }
    }

    @Test fun recorderRejectsOrdinaryViewAndMissingGameSurface() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val states = mutableListOf<GameVideoRecorder.State>()
        val failures = mutableListOf<String>()
        val listener = object : GameVideoRecorder.Listener {
            override fun stateChanged(state: GameVideoRecorder.State) { states.add(state) }
            override fun saved(location: String) { fail("Unexpected video output") }
            override fun failed(reason: String) { failures.add(reason) }
        }
        for (source in listOf<View?>(null, View(app))) {
            val recorder = GameVideoRecorder(app, { source }, { 1920 }, { 1080 }, listener)
            recorder.start()
            assertEquals(GameVideoRecorder.State.IDLE, recorder.state)
            recorder.stop()
        }
        assertEquals(2, failures.size)
        assertTrue(states.isEmpty())
    }
}
