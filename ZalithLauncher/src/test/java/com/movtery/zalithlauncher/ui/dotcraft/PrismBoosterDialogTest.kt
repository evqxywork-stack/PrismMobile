package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.feature.monitor.BenchmarkRecordStore
import com.movtery.zalithlauncher.feature.monitor.BenchmarkRun
import com.movtery.zalithlauncher.feature.monitor.FrameTelemetry
import com.movtery.zalithlauncher.feature.performance.GameBoosterStore
import com.movtery.zalithlauncher.feature.performance.GameBoosterProfile
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionConfig
import com.movtery.zalithlauncher.feature.version.VersionsManager
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.utils.path.PathManager
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="ru-w720dp-h360dp-land-mdpi")
class PrismBoosterDialogTest {
    private fun find(view:View,text:String):Button?{
        if(view is Button&&view.text.toString()==text)return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),text)?.let{return it}
        return null
    }
    private fun press(dialog:AlertDialog,text:String){
        val button=find(dialog.window!!.decorView,text)?:error("No $text")
        assertTrue(button.isEnabled);assertTrue(button.performClick());shadowOf(Looper.getMainLooper()).idle()
    }
    private fun confirm(){
        val d=ShadowDialog.getLatestDialog() as AlertDialog
        assertTrue(d.getButton(AlertDialog.BUTTON_POSITIVE).performClick());shadowOf(Looper.getMainLooper()).idle()
    }
    private fun measured(fps:Int,profile:String="off",revision:String="")=BenchmarkRun.Result(FrameTelemetry.Source.SWAP,
        fps*60,fps*60-1,fps.toDouble(),1000.0/fps,1200.0/fps,
        BenchmarkRun.Context("Zink","System Vulkan","OPEN_GL",1920,1080,profile,revision))
    @Test fun actualGuidedDialogPinsMeasuresAppliesAndRollsBackOnlyInstance(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app);app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app);Settings.refreshSettings()
        val ctl=Robolectric.buildActivity(AppCompatActivity::class.java);val host=ctl.get();host.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        val dir=File(app.cacheDir,"booster-dialog-test").apply{deleteRecursively();mkdirs()}
        val instance=File(dir,"instance").apply{mkdirs()}
        val config=VersionConfig(instance).apply{setIsolationType(VersionConfig.IsolationType.ENABLE);setJavaArgs("-Ddemo=yes");saveWithThrowable()}
        val version=Version(dir.path,instance.path,config,true)
        val metadata=VersionsManager.getZalithVersionPath(version)
        val configFile=File(metadata,"VersionConfig.json")
        val j=JSONObject(configFile.readText()).put("futureField","preserved")
        configFile.writeText(j.toString())
        val options=File(instance,"options.txt").apply{writeText("renderDistance:12\n")}
        val benchmarks=BenchmarkRecordStore(metadata);val comparisons=GameBoosterStore(metadata)
        assertTrue(benchmarks.save(measured(50),100))
        var d:AlertDialog?=null
        try{
            d=PrismBoosterDialog.showInternal(host,version,false,{}, {true},{200L})
            shadowOf(Looper.getMainLooper()).idle()
            press(d,"Закрепить последний замер");confirm()
            assertEquals(50.0,comparisons.read()!!.baseline.result.observedFps,0.001)
            press(d,"Максимальный FPS");confirm()
            val target=comparisons.read()!!.applied!!.target
            assertEquals(target,GameBoosterProfile.current(version))
            assertEquals("preserved",JSONObject(configFile.readText()).getString("futureField"))
            assertEquals("renderDistance:12\n",options.readText())
            assertEquals("-Ddemo=yes",VersionConfig.parseConfig(instance).getJavaArgs())
            val compare=find(d.window!!.decorView,"Сравнить последний завершённый тест")!!
            assertFalse(compare.isEnabled)
            assertTrue(benchmarks.save(measured(80,target.mode,target.decode()!!.revision),300))
            press(d,"Обновить результаты")
            press(d,"Сравнить последний завершённый тест");confirm()
            assertEquals(60.0,GameBoosterStore.delta(comparisons.read()!!)!!.fpsPercent,0.001)
            press(d,"Вернуть прежний профиль");confirm()
            assertEquals("",config.getGraphicsProfile())
            assertEquals("-Ddemo=yes",VersionConfig.parseConfig(instance).getJavaArgs())
            assertEquals("renderDistance:12\n",options.readText())
            assertNotNull(comparisons.read()!!.after)
        }finally{d?.dismiss();ctl.pause().stop().destroy();dir.deleteRecursively()}
    }
}
