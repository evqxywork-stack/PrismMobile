package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.os.Bundle
import android.os.Looper
import android.os.Parcel
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.feature.performance.PerformanceOptions
import com.movtery.zalithlauncher.feature.performance.PerformancePreset
import com.movtery.zalithlauncher.feature.performance.SmartPerformanceAdvisor
import com.movtery.zalithlauncher.feature.version.*
import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.ui.fragment.VersionManagerFragment
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.customcontrols.LayoutConverter
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="ru-w960dp-h435dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InstanceProfileTest {
    private fun init():Application {
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app)
        File(PathManager.DIR_ACCOUNT_NEW).mkdirs()
        File(PathManager.DIR_MULTIRT_HOME).mkdirs()
        Settings.refreshSettings()
        return app
    }
    private fun find(view:View,predicate:(View)->Boolean):View?{
        if(predicate(view))return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),predicate)?.let{return it}
        return null
    }
    private fun click(view:View,text:String){
        val button=find(view){it is Button&&it.text.toString()==text}!!
        assertTrue(button.performClick());shadowOf(Looper.getMainLooper()).idle()
    }
    private fun select(view:View,desc:String,item:String){
        val anchor=find(view){it is Button&&it.contentDescription==desc}!!
        assertTrue(anchor.performClick());shadowOf(Looper.getMainLooper()).idle()
        val menu=PrismMenu.active(anchor)!!
        val row=find(menu.contentView){it.contentDescription==item}!!
        assertTrue(row.performClick());shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun actualInstanceEditorSavesIndependentProfilesAndRealControlLayout(){
        val app=init();val globalMode=AllSettings.performancePreset.getValue()
        val globalCtrl=AllSettings.defaultCtrl.getValue()
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java)
        val host=ctl.get();host.setTheme(R.style.AppTheme);ctl.create().start().resume().visible()
        ContextExecutor.setActivity(host);Tools.currentDisplayMetrics=host.resources.displayMetrics
        val dir=File(app.cacheDir,"instance-profiles").apply{mkdirs()}
        val a=File(dir,"first").apply{mkdirs()}
        val b=File(dir,"second").apply{mkdirs()}
        val cfg=VersionConfig(a).apply{setIsolationType(VersionConfig.IsolationType.ENABLE)}
        val other=VersionConfig(b).apply{setIsolationType(VersionConfig.IsolationType.ENABLE);saveWithThrowable()}
        val version=Version(dir.path,a.path,cfg,true)
        val registryField=VersionsManager::class.java.getDeclaredField("versions").apply{isAccessible=true}
        @Suppress("UNCHECKED_CAST") val registry=registryField.get(VersionsManager) as CopyOnWriteArrayList<Version>
        val old=registry.toList()
        val gameField=VersionsManager::class.java.getDeclaredField("currentGameInfo").apply{isAccessible=true}
        val oldGame=gameField.get(VersionsManager)
        registry.clear();registry.add(version);gameField.set(VersionsManager,CurrentGameInfo(a.name))
        var newControl:File?=null
        try{
            val frame=FrameLayout(host).apply{id=1234};host.setContentView(frame)
            val fragment=VersionManagerFragment().apply{arguments=Bundle().apply{putString("dotcraft_page","settings")}}
            host.supportFragmentManager.beginTransaction().add(frame.id,fragment).commitNow()
            val root=fragment.requireView()
            click(root,"Графика")
            select(root,"Оптимизация","Максимальный FPS")
            click(root,"Управление")
            select(root,"Раскладка","Новая: PvP")
            assertEquals("",cfg.getGraphicsProfile());assertEquals("",cfg.getControl())
            click(root,"Сохранить")
            val restored=VersionConfig.parseConfig(a)
            assertEquals("maximum",restored.getGraphicsProfile())
            assertEquals("maximum",SmartPerformanceAdvisor.Plan.decode(restored.getGraphicsPlan())!!.mode.id)
            assertTrue(restored.getControl().startsWith("Prism-pvp"))
            newControl=File(PathManager.DIR_CTRLMAP_PATH,restored.getControl())
            assertTrue(newControl.isFile)
            val played=Version(dir.path,a.path,restored,true)
            assertEquals(newControl.path,played.getControl())
            assertTrue(LayoutConverter.loadAndConvertIfNecessary(app,played.getControl())!!.mControlDataList.any{it.containsKeycode(341)})
            assertEquals("",VersionConfig.parseConfig(b).getGraphicsProfile())
            assertEquals("",other.getControl())
            assertEquals(globalMode,AllSettings.performancePreset.getValue())
            assertEquals(globalCtrl,AllSettings.defaultCtrl.getValue())
            assertEquals(restored.getGraphicsProfile(),cfg.getGraphicsProfile())
            assertEquals(restored.getControl(),cfg.getControl())
        }finally{
            newControl?.delete();registry.clear();registry.addAll(old);gameField.set(VersionsManager,oldGame)
            ctl.pause().stop().destroy();dir.deleteRecursively()
        }
    }

    @Test fun configParcelAndActualSessionRouteUseEachInstanceAndFreezeRunningGame(){
        val app=init()
        val dir=File(app.cacheDir,"profile-route").apply{mkdirs()}
        val a=File(dir,"first").apply{mkdirs()};val b=File(dir,"second").apply{mkdirs()}
        val before=PerformancePreset.selected()
        val manual=AllSettings.ramAllocation.value.getValue()
        val plan=SmartPerformanceAdvisor.suggest(SmartPerformanceAdvisor.Device(4096,1280L*720,false,false),PerformancePreset.Mode.MAXIMUM,manual,"first")
        val first=VersionConfig(a).apply{setGraphicsProfile(plan.mode.id,plan.encode());setControl("Prism-pvp.json");saveWithThrowable()}
        val second=VersionConfig(b).apply{setGraphicsProfile("off");saveWithThrowable()}
        val parcel=Parcel.obtain()
        try{
            first.writeToParcel(parcel,0);parcel.setDataPosition(0)
            val restored=VersionConfig.createFromParcel(parcel)
            assertFalse(first.checkDifferent(restored))
            assertFalse(first.checkDifferent(first.copy()))
            val oa=File(a,"options.txt").apply{writeText("renderDistance:16\nsimulationDistance:12\n")}
            val ob=File(b,"options.txt").apply{writeText("renderDistance:14\nsimulationDistance:12\n")}
            PerformancePreset.beginGameSession(false,restored,app)
            assertEquals(PerformancePreset.Mode.MAXIMUM,PerformancePreset.sessionMode())
            assertEquals(plan,PerformancePreset.sessionPlan())
            assertEquals(plan.heapMiB,PerformancePreset.effectiveRam(manual))
            PerformanceOptions.apply(oa,PerformancePreset.sessionMode(),PerformancePreset.sessionPlan())
            assertTrue(oa.readText().contains("renderDistance:${plan.renderChunks}"))
            PerformancePreset.beginGameSession(true,second,app)
            assertEquals(PerformancePreset.Mode.MAXIMUM,PerformancePreset.sessionMode())
            PerformancePreset.beginGameSession(false,second,app)
            assertEquals(PerformancePreset.Mode.OFF,PerformancePreset.sessionMode())
            PerformanceOptions.apply(ob,PerformancePreset.sessionMode(),PerformancePreset.sessionPlan())
            assertTrue(ob.readText().contains("renderDistance:14"))
            assertTrue(oa.readText().contains("renderDistance:${plan.renderChunks}"))
            PerformancePreset.beginGameSession(false,VersionConfig(b),app)
            assertEquals(before,PerformancePreset.sessionMode())
            assertEquals(before,PerformancePreset.selected())
        }finally{
            parcel.recycle();PerformancePreset.beginGameSession(false);dir.deleteRecursively()
        }
    }
}
