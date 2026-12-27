package com.movtery.zalithlauncher.feature.monitor

import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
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
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w800dp-h400dp-land-mdpi")
class BenchmarkEntryTest {
    private fun find(view:View,predicate:(View)->Boolean):View?{
        if(predicate(view))return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),predicate)?.let{return it}
        return null
    }

    @Test fun actualGameDrawerExposesBenchmarkCallback(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app);Settings.refreshSettings()
        val ctl=Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity=ctl.get();activity.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        try {
            val binding=ViewGameMenuBinding.inflate(activity.layoutInflater)
            var opens=0
            PrismGameMenu.install(binding,{}, {}, {}, {}, {opens++})
            activity.setContentView(binding.root)
            val button=find(binding.root){it is Button&&it.text=="Тест производительности FPS"}!!
            assertTrue(button.performClick())
            assertEquals(1,opens)
        }finally{ctl.pause().stop().destroy()}
    }

    @Test fun localRecordRoundTripsAndCorruptedRecordIsIgnored(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val dir=File(app.cacheDir,"test-benchmark").apply{deleteRecursively();mkdirs()}
        try{
            val store=BenchmarkRecordStore(dir)
            assertNull(store.read())
            val result=BenchmarkRun.Result(FrameTelemetry.Source.TEXTURE,3000,2999,50.0,20.0,20.0,
                BenchmarkRun.Context("Native Vulkan","Android system (plan)","VULKAN",1920,1080,"off"))
            assertTrue(store.save(result,123L))
            assertEquals(BenchmarkRecordStore.Record(123L,result),store.read())
            val file=File(dir,"PrismBenchmark.json")
            file.writeText("{}")
            assertNull(store.read())
        }finally{dir.deleteRecursively()}
    }
}
