package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.ui.fragment.SettingsFragment
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.Tools
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="en-w946dp-h750dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PerformancePresetControlTest {
    private fun find(view:View, desc:String):View? {
        if(view.contentDescription==desc)return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),desc)?.let{return it}
        return null
    }
    @Test fun minecraftSettingsProvidesPersistentPerformanceChoice(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app)
        File(PathManager.DIR_ACCOUNT_NEW).mkdirs();File(PathManager.DIR_MULTIRT_HOME).mkdirs()
        Settings.refreshSettings();com.movtery.zalithlauncher.feature.performance.PerformancePreset.select(null)
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java)
        val host=ctl.get();host.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        val frame=FrameLayout(host).apply{id=9877}
        host.setContentView(frame);ContextExecutor.setActivity(host)
        Tools.currentDisplayMetrics=host.resources.displayMetrics
        val fragment=SettingsFragment().apply{arguments=Bundle().apply{putInt("dotcraft_settings_page",1)}}
        host.supportFragmentManager.beginTransaction().replace(9877,fragment).commitNow()
        shadowOf(Looper.getMainLooper()).idle()
        try {
            val originalHeap=AllSettings.ramAllocation.value.getValue()
            fun select(label:String,mode:String){
                val control=find(fragment.requireView(),"Performance preset")
                assertNotNull(control);assertTrue(control!!.performClick())
                shadowOf(Looper.getMainLooper()).idle()
                val menu=PrismMenu.active(control)!!
                assertTrue(menu.isShowing)
                val oldMode=AllSettings.performancePreset.getValue()
                val row=find(menu.contentView,label)!!
                assertTrue(row.performClick())
                shadowOf(Looper.getMainLooper()).idle()
                assertEquals(oldMode,AllSettings.performancePreset.getValue()) // preview is not an implicit apply
                val dialog=ShadowDialog.getLatestDialog() as AlertDialog
                assertTrue(dialog.isShowing)
                assertTrue(dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick())
                shadowOf(Looper.getMainLooper()).idle()
                Settings.refreshSettings()
                assertEquals(mode,AllSettings.performancePreset.getValue())
            }
            select("Maximum FPS","maximum")
            val fps=com.movtery.zalithlauncher.feature.performance.PerformancePreset.selectedPlan()!!
            assertEquals("maximum",fps.mode.id)
            assertEquals(originalHeap,AllSettings.ramAllocation.value.getValue())
            com.movtery.zalithlauncher.feature.performance.PerformancePreset.beginGameSession(false)
            assertEquals(fps.heapMiB,com.movtery.zalithlauncher.feature.performance.PerformancePreset.effectiveRam(originalHeap))
            assertEquals(minOf(100,fps.resolutionCap),com.movtery.zalithlauncher.feature.performance.PerformancePreset.effectiveRatio(100))
            val options=File(app.cacheDir,"smart-settings-options.txt").apply{writeText("renderDistance:16\nsimulationDistance:12\nmaxFps:60\nenableVsync:true\nfancyGraphics:true\n")}
            try{
                com.movtery.zalithlauncher.feature.performance.PerformanceOptions.apply(options,fps.mode,fps)
                assertTrue(options.readText().contains("renderDistance:${fps.renderChunks}"))
                assertTrue(options.readText().contains("simulationDistance:${fps.simulationChunks}"))
                select("Balanced","balanced")
                val balanced=com.movtery.zalithlauncher.feature.performance.PerformancePreset.selectedPlan()!!
                assertEquals("balanced",balanced.mode.id)
                select("Quality","quality")
                val quality=com.movtery.zalithlauncher.feature.performance.PerformancePreset.selectedPlan()!!
                assertTrue(quality.renderChunks>=balanced.renderChunks)
                val current=AllSettings.ramAllocation.value.getValue()
                assertEquals(originalHeap,current)
                select("Off / manual","off")
                assertNull(com.movtery.zalithlauncher.feature.performance.PerformancePreset.selectedPlan())
                com.movtery.zalithlauncher.feature.performance.PerformancePreset.beginGameSession(false)
                assertEquals(originalHeap,com.movtery.zalithlauncher.feature.performance.PerformancePreset.effectiveRam(originalHeap))
                com.movtery.zalithlauncher.feature.performance.PerformanceOptions.apply(options,com.movtery.zalithlauncher.feature.performance.PerformancePreset.Mode.OFF)
                assertTrue(options.readText().contains("renderDistance:16"))
            }finally{options.delete();File(app.cacheDir,".dotcraft-fps-options.properties").delete()}
        } finally {
            com.movtery.zalithlauncher.feature.performance.PerformancePreset.select(null)
            com.movtery.zalithlauncher.feature.performance.PerformancePreset.beginGameSession(false)
            ctl.pause().stop().destroy()
        }
    }
}
