package com.movtery.zalithlauncher.feature.recording

import android.app.Application
import android.media.MediaFormat
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.databinding.ViewGameMenuBinding
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.ui.dotcraft.PrismGameMenu
import com.movtery.zalithlauncher.utils.path.PathManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w720dp-h360dp-land-mdpi")
class ReviewRecordingQualityTest {
    @Test fun requestedQualityIsFiniteAndDoesNotExceedReplayBudgetWhenSupported(){
        val quality=RecordingQuality(720,12,"hevc",50)
        val cap=RecordingSize.fromRender(2560,1440,limit=quality.pixelLimit)
        assertEquals(RecordingSize(1280,720),cap)
        assertTrue(quality.codecPriority(MediaFormat.MIMETYPE_VIDEO_HEVC)<quality.codecPriority(MediaFormat.MIMETYPE_VIDEO_AVC))
        assertEquals(3_000_000,quality.bitRate(1280L*720,60,3_000_000,100_000,30_000_000))
        assertEquals(6_000_000,quality.bitRate(1280L*720,60,Int.MAX_VALUE,100_000,6_000_000))
        assertEquals(12_000_000,quality.bitRate(1280L*720,60,Int.MAX_VALUE,100_000,20_000_000))
    }

    @Test fun capturedPcmVolumeAttenuatesOnlyTheSamplesWithoutChangingTheirOrder(){
        val pcm=ByteBuffer.allocate(8).order(ByteOrder.nativeOrder())
        pcm.putShort(0,Short.MIN_VALUE);pcm.putShort(2,Short.MAX_VALUE);pcm.putShort(4,1000);pcm.putShort(6,-1000)
        pcm.position(2)
        attenuateCapturedPcm(pcm,8,50)
        assertEquals(-16384,pcm.getShort(0).toInt())
        assertEquals(16383,pcm.getShort(2).toInt())
        assertEquals(500,pcm.getShort(4).toInt())
        assertEquals(-500,pcm.getShort(6).toInt())
        assertEquals(2,pcm.position())
        attenuateCapturedPcm(pcm,8,0)
        assertEquals(0,pcm.getShort(0).toInt());assertEquals(0,pcm.getShort(6).toInt())
    }

    private fun find(view:View,description:String):View?{
        if(view.contentDescription==description)return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),description)?.let{return it}
        return null
    }

    @Test fun nativeVideoMenuPersistsUserChoiceAndDisablesSettingsDuringCapture(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app);Settings.refreshSettings()
        val p=app.getSharedPreferences("prism_recording",0)
        p.edit().remove("quality_resolution").remove("quality_codec").apply()
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java)
        val activity=ctl.get();activity.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        try {
            val b=ViewGameMenuBinding.inflate(activity.layoutInflater)
            PrismGameMenu.install(b,{}, {})
            val quality=RecordingQualityControl.attach(activity,b.gameRecordToggle)
            activity.setContentView(b.root)
            assertTrue(find(b.root,"Видео")!!.performClick())
            val resolution=find(b.root,"Разрешение записи (предел)") as Button
            assertTrue(resolution.text.contains("1080p"))
            assertTrue(resolution.performClick())
            shadowOf(Looper.getMainLooper()).idle()
            val dlg=ShadowDialog.getLatestDialog() as AlertDialog
            assertEquals("720p",dlg.listView.adapter.getItem(2))
            dlg.listView.performItemClick(dlg.listView.getChildAt(2),2,dlg.listView.adapter.getItemId(2))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(720,RecordingQuality.from(activity).resolution)
            assertTrue(resolution.text.contains("720p"))
            quality.setEnabled(false)
            assertFalse(resolution.isEnabled)
            assertFalse((find(b.root,"Предпочитаемый кодек") as Button).isEnabled)
            quality.setEnabled(true)
            assertTrue(resolution.isEnabled)
        } finally {
            p.edit().remove("quality_resolution").remove("quality_codec").apply()
            ctl.pause().stop().destroy()
        }
    }
}
