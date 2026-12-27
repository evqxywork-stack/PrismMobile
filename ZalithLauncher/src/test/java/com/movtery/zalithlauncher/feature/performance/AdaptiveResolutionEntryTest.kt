package com.movtery.zalithlauncher.feature.performance

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import androidx.appcompat.app.AppCompatActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.databinding.ViewGameMenuBinding
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.ui.dotcraft.PrismGameMenu
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.GameResolution
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w800dp-h400dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AdaptiveResolutionEntryTest {
    private fun find(view:View,predicate:(View)->Boolean):View?{
        if(predicate(view))return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),predicate)?.let{return it}
        return null
    }
    @Test fun realVideoPageOptInLocksManualSliderAndDisableRestoresBaselineWhenSafe(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app);Settings.refreshSettings()
        val prefs=app.getSharedPreferences("prism_adaptive_resolution",0)
        prefs.edit().clear().commit()
        val previousCustom=AllSettings.customResolutionEnabled.getValue()
        AllSettings.customResolutionEnabled.put(false).save()
        GameResolution.setAdaptivePercent(100)
        val ctl=Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity=ctl.get();activity.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        val b=ViewGameMenuBinding.inflate(activity.layoutInflater)
        var safe=true
        var resizeCalls=0
        val port=object:AdaptiveResolutionController.ResizePort{
            override fun ready()=true
            override fun refresh(){resizeCalls++}
        }
        val adaptive=AdaptiveResolutionController(activity,b,port,{safe},{false})
        PrismGameMenu.install(b,{}){}
        adaptive.installMenu()
        activity.setContentView(b.root)
        try{
            adaptive.resume()
            find(b.root){it is Button&&it.contentDescription=="Видео"}!!.performClick()
            val check=find(b.root){it is CheckBox && it.text.toString().startsWith("Динамическое разрешение")} as CheckBox
            assertTrue(check.isShown);assertFalse(check.isChecked);assertFalse(adaptive.locksManualResolution())
            check.performClick();shadowOf(Looper.getMainLooper()).idle()
            assertTrue(check.isChecked);assertTrue(prefs.getBoolean("enabled",false));assertTrue(adaptive.locksManualResolution())
            assertFalse(b.resolutionScaler.isEnabled)
            assertEquals(0,resizeCalls) // no real swap source, no adjustment
            GameResolution.setAdaptivePercent(75) // simulate an already applied runtime scale
            safe=false;check.performClick();shadowOf(Looper.getMainLooper()).idle()
            assertEquals(75,GameResolution.getAdaptivePercent());assertEquals(0,resizeCalls)
            assertTrue(adaptive.locksManualResolution())
            safe=true;adaptive.pause();adaptive.resume();shadowOf(Looper.getMainLooper()).idle()
            assertEquals("Baseline restored after safe resume",100,GameResolution.getAdaptivePercent())
            assertEquals("Only one actual producer refresh",1,resizeCalls)
            assertFalse(prefs.getBoolean("enabled",true));assertFalse(adaptive.locksManualResolution())
        }finally{
            adaptive.destroy();prefs.edit().clear().commit()
            AllSettings.customResolutionEnabled.put(previousCustom).save()
            ctl.pause().stop().destroy()
        }
    }
}
