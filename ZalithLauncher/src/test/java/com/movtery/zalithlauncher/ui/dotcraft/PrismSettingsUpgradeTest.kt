package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.feature.monitor.GameMonitorSettings
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.ui.fragment.SettingsFragment
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.multirt.Runtime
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
@Config(sdk=[34],application=Application::class,qualifiers="ru-w800dp-h400dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismSettingsUpgradeTest {
    private fun find(v:View,predicate:(View)->Boolean):View?{
        if(predicate(v))return v
        if(v is ViewGroup)for(i in 0 until v.childCount)find(v.getChildAt(i),predicate)?.let{return it}
        return null
    }
    private fun label(v:View,s:String)=find(v){it is TextView&&it.text.toString()==s}
    private fun render(name:String,v:View,w:Int,h:Int){
        repeat(3){v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));v.layout(0,0,w,h);shadowOf(Looper.getMainLooper()).idle()}
        val dir=System.getProperty("dotcraft.visual.dir")?:return
        val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b));File(dir,name).outputStream().use{assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it))}
    }
    @Test fun searchNavigatesRealSettingsAndGlobalMonitorCanBeResized(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app);app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app);File(PathManager.DIR_MULTIRT_HOME).mkdirs();Settings.refreshSettings()
        val previous=GameMonitorSettings.scale.getValue()
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java)
        val a=ctl.get();a.setTheme(R.style.AppTheme);ctl.create().start().resume().visible()
        a.setContentView(FrameLayout(a).apply{id=1735});ContextExecutor.setActivity(a);Tools.currentDisplayMetrics=a.resources.displayMetrics
        val f=SettingsFragment();a.supportFragmentManager.beginTransaction().replace(1735,f).commitNow()
        val root=f.requireView()
        fun search(text:String):AlertDialog{
            assertTrue(label(root,"Поиск")!!.performClick());shadowOf(Looper.getMainLooper()).idle()
            val dialog=ShadowDialog.getLatestDialog() as AlertDialog
            val v=dialog.window!!.decorView
            (find(v){it is EditText} as EditText).setText(text)
            shadowOf(Looper.getMainLooper()).idle()
            return dialog
        }
        try{
            var d=search("озу")
            val v=d.window!!.decorView
            render("prism-settings-search-ru.png",v,500,330)
            assertTrue(find(v){it.contentDescription=="Максимальная память"}!!.performClick())
            shadowOf(Looper.getMainLooper()).idle()
            assertNotNull(label(root,"Максимальная память"))
            d=search("готовность java")
            assertTrue(find(d.window!!.decorView){it.contentDescription=="Готовность Java"}!!.performClick())
            shadowOf(Looper.getMainLooper()).idle()
            assertNotNull(label(root,"Готовность Java"));assertNotNull(label(root,"Java 25"))
            render("prism-java-status-ru.png",root,800,400)
            d=search("мониторинг производительности")
            assertTrue(find(d.window!!.decorView){it.contentDescription=="Мониторинг производительности"}!!.performClick())
            shadowOf(Looper.getMainLooper()).idle()
            val plus=find(root){it.contentDescription=="Увеличить Размер монитора"}!!
            GameMonitorSettings.scale.put(100).save()
            assertTrue(plus.performClick())
            Settings.refreshSettings();assertEquals(110,GameMonitorSettings.scale.getValue())
            render("prism-global-monitor-settings-ru.png",root,800,400)
        } finally {GameMonitorSettings.scale.put(previous).save();ctl.pause().stop().destroy()}
    }
    @Test fun novaSettingsIndexMatchesLogicalGroups(){
        fun target(name:String)=PrismSettingsSearch.destination(PrismSettingsSearch.match(name,true).first(),true)
        assertEquals(9 to 0,target("Мониторинг производительности"))
        assertEquals(4 to 0,target("Разрешение рендера"))
        assertEquals(8 to 0,target("Проверка библиотек"))
        assertEquals(8 to 1,target("Папки"))
        assertEquals(5 to 0,target("Вибрация контроллера"))
        assertEquals(0 to 0,target("Закрывать лаунчер после запуска"))
    }
    @Test fun searchIndexIsBilingualAndJavaInventoryDoesNotInventInstallations(){
        assertEquals("Renderer",PrismSettingsSearch.match("vulkan zink").first().en)
        assertTrue(PrismSettingsSearch.match("мертвая зона").any{it.en=="Gamepad dead zone"})
        assertTrue(PrismSettingsSearch.match("not-a-real-setting").isEmpty())
        val rows=PrismJavaStatus.rows(listOf(Runtime("Internal-8")),usable={false},canInstall={it==25},size={64})
        assertEquals(PrismJavaStatus.State.BROKEN,rows.first{it.major==8}.state)
        assertEquals(PrismJavaStatus.State.DOWNLOADABLE,rows.first{it.major==25}.state)
        assertEquals(64L,rows.first{it.major==25}.bytes)
        assertEquals(PrismJavaStatus.State.MISSING,rows.first{it.major==17}.state)
    }
}
