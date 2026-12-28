package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.ui.fragment.ControlButtonFragment
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.customcontrols.LayoutConverter
import net.kdt.pojavlaunch.customcontrols.gamepad.Gamepad
import net.kdt.pojavlaunch.customcontrols.gamepad.GamepadButton
import net.kdt.pojavlaunch.customcontrols.gamepad.GamepadEmulatedButton
import net.kdt.pojavlaunch.customcontrols.gamepad.GamepadMap
import net.kdt.pojavlaunch.customcontrols.gamepad.GamepadMapStore
import net.kdt.pojavlaunch.customcontrols.gamepad.InstanceGamepadProfile
import net.kdt.pojavlaunch.customcontrols.gamepad.DefaultDataProvider
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionConfig
import com.movtery.zalithlauncher.feature.version.VersionsManager
import net.kdt.pojavlaunch.customcontrols.gamepad.GamepadProbe
import net.kdt.pojavlaunch.fragments.GamepadMapperFragment
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.ByteArrayInputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="ru-w960dp-h435dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismControlsTest {
    @org.junit.Before fun classicFixture(){
        assertTrue(PrismAppearance.previewForTest(ApplicationProvider.getApplicationContext<Application>(),PrismAppearance.Mode.CLASSIC))
    }

    private fun init():Application {
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app)
        File(PathManager.DIR_ACCOUNT_NEW).mkdirs();File(PathManager.DIR_MULTIRT_HOME).mkdirs()
        Settings.refreshSettings();Tools.currentDisplayMetrics=app.resources.displayMetrics
        return app
    }
    private fun layout(view:View,w:Int=960,h:Int=435){
        fun exact(){view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));view.layout(0,0,w,h)}
        exact();shadowOf(Looper.getMainLooper()).idle();exact()
    }
    private fun label(view:View,text:String):View?{
        if(view.visibility!=View.VISIBLE)return null
        if(view is TextView && view.text.toString()==text)return view
        if(view is ViewGroup)for(i in 0 until view.childCount)label(view.getChildAt(i),text)?.let{return it}
        return null
    }
    private fun waitFor(condition:()->Boolean){
        repeat(250){shadowOf(Looper.getMainLooper()).idle();if(condition())return;Thread.sleep(10)}
        fail("UI operation didn't finish")
    }
    private fun screenshot(view:View,name:String){
        repeat(3){layout(view)}
        val out=System.getProperty("dotcraft.visual.dir")?:return
        val b=Bitmap.createBitmap(960,435,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b));File(out,name).outputStream().use{assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it))}
    }

    @Test fun allPresetsUseRealRuntimeFormatAndImportNeverOverwrites(){
        val app=init();val dir=File(app.cacheDir,"control-preset-test").apply{mkdirs()}
        val counts=mutableMapOf<PrismControlLayouts.Preset,Int>()
        for(preset in PrismControlLayouts.Preset.entries){
            val file=PrismControlLayouts.createPreset(app,dir,preset)
            val layout=LayoutConverter.loadAndConvertIfNecessary(app,file.path)!!
            assertEquals(8,layout.version)
            assertTrue(layout.mControlDataList.any{it.containsKeycode(256)})
            assertTrue(layout.mControlDataList.any{it.containsKeycode(-1)})
            counts[preset]=layout.mControlDataList.size
            if(preset!=PrismControlLayouts.Preset.GAMEPAD){
                for(k in listOf(87,65,83,68,32,69,-3,-4))assertTrue(layout.mControlDataList.any{it.containsKeycode(k)})
            }
        }
        assertTrue(counts.getValue(PrismControlLayouts.Preset.PVP)>counts.getValue(PrismControlLayouts.Preset.MINIMAL))
        assertTrue(counts.getValue(PrismControlLayouts.Preset.GAMEPAD)<counts.getValue(PrismControlLayouts.Preset.MINIMAL))
        val original=File(dir,"Prism-classic.json")
        val bytes=original.readBytes()
        val imported=PrismControlLayouts.importFile(app,dir,"../Prism-classic.json",ByteArrayInputStream(bytes))
        assertEquals(dir.canonicalFile,imported.canonicalFile.parentFile)
        assertFalse(imported==original);assertArrayEquals(bytes,original.readBytes())
        val dup=PrismControlLayouts.importFile(app,dir,original.name,ByteArrayInputStream(bytes))
        assertNotEquals(original,dup)
        assertArrayEquals(dup.readBytes(),PrismControlLayouts.exportBytes(dir,dup))
        val invalid=JSONObject(String(bytes)).apply{getJSONArray("mControlDataList").getJSONObject(0).put("dynamicX","1/0")}
        val before=dir.listFiles()!!.size
        assertTrue(runCatching{PrismControlLayouts.importFile(app,dir,"invalid.json",ByteArrayInputStream(invalid.toString().toByteArray()))}.isFailure)
        assertTrue(runCatching{PrismControlLayouts.importFile(app,dir,"not-layout.json",ByteArrayInputStream("{}".toByteArray()))}.isFailure)
        assertTrue(runCatching{PrismControlLayouts.readBounded(ByteArrayInputStream(ByteArray(PrismControlLayouts.MAX_BYTES+1)))}.isFailure)
        assertEquals(before,dir.listFiles()!!.size)
        val outside=File(app.cacheDir,"outside.json").apply{writeBytes(bytes)}
        assertTrue(runCatching{PrismControlLayouts.exportBytes(dir,outside)}.isFailure)
    }

    @Test fun actualControlsWindowCreatesSelectedPresetAndOpensRealMapper(){
        init()
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java)
        val a=ctl.get();a.setTheme(R.style.AppTheme);ctl.create().start().resume().visible()
        ContextExecutor.setActivity(a);Tools.currentDisplayMetrics=a.resources.displayMetrics
        try{
            val host=FrameLayout(a).apply{id=R.id.container_fragment};a.setContentView(host)
            val f=ControlButtonFragment()
            a.supportFragmentManager.beginTransaction().add(host.id,f).commitNow()
            val root=f.requireView();layout(root);assertTrue(root is PrismWindow)
            label(root,"Готовые раскладки")!!.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val dialog=ShadowDialog.getLatestDialog() as AlertDialog
            assertTrue(dialog.isShowing)
            val entries=dialog.listView
            // Select the real PvP preset via its actual modal list.
            entries.performItemClick(entries.getChildAt(1),1,1L)
            waitFor { AllSettings.defaultCtrl.getValue().contains("Prism-pvp") && File(AllSettings.defaultCtrl.getValue()).exists() }
            val file=File(AllSettings.defaultCtrl.getValue())
            assertTrue(LayoutConverter.loadAndConvertIfNecessary(a,file.path)!!.mControlDataList.any{it.containsKeycode(341)})
            waitFor { layout(root);label(root,"Экспорт JSON")?.isEnabled==true }
            screenshot(root,"prism-control-presets-ru.png")
            label(root,"Геймпад")!!.performClick()
            a.supportFragmentManager.executePendingTransactions()
            val mapper=a.supportFragmentManager.findFragmentByTag(GamepadMapperFragment.TAG)
            assertTrue(mapper is GamepadMapperFragment)
            val mv=mapper!!.requireView();layout(mv)
            assertNotNull(label(mv,"Назначение кнопок геймпада"))
            assertNotNull(label(mv,"Проверить ввод"))
            label(mv,"В игре")!!.performClick();layout(mv)
            screenshot(mv,"prism-gamepad-mapper-ru.png")
        }finally{ctl.pause().stop().destroy()}
    }

    @Test fun hardwareEventRoutingAndMapPersistence(){
        init()
        GamepadMapStore.load()
        val originalMenu=GamepadMapStore.getMenuMap()
        GamepadMapStore.getGameMap().BUTTON_A.keycodes[0]=69
        originalMenu.BUTTON_A.keycodes[0]=70
        GamepadMapStore.save();GamepadMapStore.load()
        assertEquals(69,GamepadMapStore.getGameMap().BUTTON_A.keycodes[0].toInt())
        assertEquals(70,GamepadMapStore.getMenuMap().BUTTON_A.keycodes[0].toInt())
        GamepadMapStore.resetDefaults(true);GamepadMapStore.load()
        assertEquals(32,GamepadMapStore.getGameMap().BUTTON_A.keycodes[0].toInt())
        assertEquals(70,GamepadMapStore.getMenuMap().BUTTON_A.keycodes[0].toInt())
        val hardware=KeyEvent(0,0,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BUTTON_A,0,0,-1,0,0,InputDevice.SOURCE_GAMEPAD)
        val keyboard=KeyEvent(0,0,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_A,0,0,-1,0,0,InputDevice.SOURCE_KEYBOARD)
        assertTrue(Gamepad.isGamepadEvent(hardware));assertFalse(Gamepad.isGamepadEvent(keyboard))
        val motion=MotionEvent.obtain(0,1,MotionEvent.ACTION_MOVE,0f,0f,0)
        motion.source=InputDevice.SOURCE_JOYSTICK;assertTrue(Gamepad.isGamepadEvent(motion));motion.recycle()
        val changes=mutableListOf<String>()
        val map=GamepadMap.createEmptyMap()
        map.BUTTON_A=object:GamepadButton(){override fun onDownStateChanged(isDown:Boolean){changes+="A:"+isDown}}
        map.DIRECTION_FORWARD=object:GamepadEmulatedButton(){override fun onDownStateChanged(isDown:Boolean){changes+="W:"+isDown}}
        val probe=GamepadProbe(map,{true}){_,_->}
        probe.handleGamepadInput(hardware.keyCode,1f)
        probe.handleGamepadInput(hardware.keyCode,0f)
        probe.handleGamepadInput(MotionEvent.AXIS_Y,-1f)
        probe.clear()
        assertEquals(listOf("A:true","A:false","W:true","W:false"),changes)
    }
    @Test fun perInstanceHardwareBindingsAreExplicitAndIndependent() {
        val app=init()
        val a=File(app.cacheDir,"gamepad-profile-a").apply{mkdirs()}
        val b=File(app.cacheDir,"gamepad-profile-b").apply{mkdirs()}
        GamepadMapStore.load()
        GamepadMapStore.getGameMap().BUTTON_A.keycodes[0]=69
        GamepadMapStore.getMenuMap().BUTTON_A.keycodes[0]=70
        GamepadMapStore.save()
        val globalFile=File(PathManager.DIR_DATA,"gamepad_map.json")
        val globalBytes=globalFile.readBytes()
        assertEquals(InstanceGamepadProfile.Status.INHERITED,InstanceGamepadProfile.status(a))
        val draft=InstanceGamepadProfile.edit(a)
        draft.gameMap.BUTTON_A.keycodes[0]=90
        draft.gameMap.THUMBSTICK_RIGHT.isToggleable=false
        draft.menuMap.BUTTON_A.keycodes[0]=88
        assertEquals(InstanceGamepadProfile.Status.INHERITED,InstanceGamepadProfile.status(a))
        assertEquals(69,DefaultDataProvider.forInstance(a).gameMap.BUTTON_A.keycodes[0].toInt())
        draft.save(a)
        assertEquals(InstanceGamepadProfile.Status.CUSTOM,InstanceGamepadProfile.status(a))
        val launched=DefaultDataProvider.forInstance(a)
        assertEquals(90,launched.gameMap.BUTTON_A.keycodes[0].toInt())
        assertFalse(launched.gameMap.THUMBSTICK_RIGHT.isToggleable)
        assertEquals(88,launched.menuMap.BUTTON_A.keycodes[0].toInt())
        assertEquals(69,DefaultDataProvider.forInstance(b).gameMap.BUTTON_A.keycodes[0].toInt())
        assertEquals(70,DefaultDataProvider.forInstance(b).menuMap.BUTTON_A.keycodes[0].toInt())
        launched.gameMap.BUTTON_A.keycodes[0]=82
        assertEquals(90,launched.gameMap.BUTTON_A.keycodes[0].toInt())
        val reopened=InstanceGamepadProfile.edit(a)
        reopened.reset(true)
        assertEquals(32,reopened.gameMap.BUTTON_A.keycodes[0].toInt())
        assertEquals(88,reopened.menuMap.BUTTON_A.keycodes[0].toInt())
        assertEquals(90,DefaultDataProvider.forInstance(a).gameMap.BUTTON_A.keycodes[0].toInt())
        assertEquals(88,InstanceGamepadProfile.decode(reopened.encode()).menuMap.BUTTON_A.keycodes[0].toInt())
        assertArrayEquals(globalBytes,globalFile.readBytes())
        InstanceGamepadProfile.inherit(a)
        assertEquals(InstanceGamepadProfile.Status.INHERITED,InstanceGamepadProfile.status(a))
        assertEquals(69,DefaultDataProvider.forInstance(a).gameMap.BUTTON_A.keycodes[0].toInt())
        assertArrayEquals(globalBytes,globalFile.readBytes())
    }

    @Test fun corruptInstanceProfileFallsBackWithoutOverwriting() {
        val app=init()
        val a=File(app.cacheDir,"broken-gamepad-profile").apply{mkdirs()}
        val meta=VersionsManager.getZalithVersionPath(a).apply{mkdirs()}
        val profile=File(meta,"GamepadProfile-v1.json")
        for(broken in listOf("{", "{}", "x".repeat(65537))){
            profile.writeText(broken)
            assertEquals(InstanceGamepadProfile.Status.UNREADABLE,InstanceGamepadProfile.status(a))
            val provider=DefaultDataProvider.forInstance(a)
            assertArrayEquals(GamepadMapStore.getGameMap().BUTTON_A.keycodes,provider.gameMap.BUTTON_A.keycodes)
            assertEquals(broken,profile.readText())
        }
        profile.delete()
        val victim=File(app.cacheDir,"profile-victim.txt").apply{writeText("unchanged")}
        java.nio.file.Files.createSymbolicLink(profile.toPath(),victim.toPath())
        assertEquals(InstanceGamepadProfile.Status.UNREADABLE,InstanceGamepadProfile.status(a))
        assertTrue(runCatching{InstanceGamepadProfile.edit(a).save(a)}.isFailure)
        assertTrue(runCatching{InstanceGamepadProfile.inherit(a)}.isFailure)
        assertEquals("unchanged",victim.readText())
    }

    @Test fun instanceEditorCanSaveAndReturnToGlobalBindings() {
        val app=init()
        val folder=File(app.cacheDir,"instance-gamepad-ui").apply{mkdirs()}
        val dir=File(folder,"instance").apply{mkdirs()}
        val version=Version(folder.path,dir.path,VersionConfig(dir),true)
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java)
        val host=ctl.get();host.setTheme(R.style.AppTheme);ctl.create().start().resume().visible()
        ContextExecutor.setActivity(host)
        try{
            val frame=FrameLayout(host).apply{id=1234};host.setContentView(frame)
            val fragment=GamepadMapperFragment().apply{arguments=GamepadMapperFragment.instanceArguments(version)}
            host.supportFragmentManager.beginTransaction().add(frame.id,fragment).commitNow()
            val root=fragment.requireView();layout(root)
            assertNotNull(label(root,"Сборка: instance"))
            assertNotNull(label(root,"Общие назначения · сохраните для создания профиля"))
            assertEquals(InstanceGamepadProfile.Status.INHERITED,InstanceGamepadProfile.status(dir))
            label(root,"В игре")!!.performClick();layout(root)
            label(root,"Сохранить профиль")!!.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(InstanceGamepadProfile.Status.CUSTOM,InstanceGamepadProfile.status(dir))
            screenshot(root,"prism-gamepad-instance-ru.png")
            label(root,"Общие")!!.performClick()
            val dialog=ShadowDialog.getLatestDialog() as AlertDialog
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(InstanceGamepadProfile.Status.INHERITED,InstanceGamepadProfile.status(dir))
        }finally{ctl.pause().stop().destroy()}
    }

}
