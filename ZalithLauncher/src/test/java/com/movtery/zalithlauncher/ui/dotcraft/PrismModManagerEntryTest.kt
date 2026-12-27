package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.feature.version.*
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.ui.fragment.VersionManagerFragment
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
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="ru-w960dp-h435dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismModManagerEntryTest{
    private fun find(view:View,text:String):View?{
        if(view.contentDescription==text||(view is TextView&&view.text.toString()==text))return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),text)?.let{return it}
        return null
    }
    private fun capture(view:View,name:String,w:Int,h:Int){
        val out=System.getProperty("dotcraft.visual.dir")?:return
        repeat(3){view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));view.layout(0,0,w,h);shadowOf(Looper.getMainLooper()).idle()}
        val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b));File(out,name).outputStream().use{assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it))};b.recycle()
    }
    @Test fun instanceModsEntryScansAndOpensUpdatesWithoutNetwork(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app);app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath;PathManager.initContextConstants(app)
        File(PathManager.DIR_ACCOUNT_NEW).mkdirs();File(PathManager.DIR_MULTIRT_HOME).mkdirs();Settings.refreshSettings()
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java);val host=ctl.get();host.setTheme(R.style.AppTheme);ctl.create().start().resume().visible()
        ContextExecutor.setActivity(host);Tools.currentDisplayMetrics=host.resources.displayMetrics
        val folder=File(app.cacheDir,"ModAuditFixture").apply{mkdirs()}
        val config=VersionConfig(folder).apply{setIsolationType(VersionConfig.IsolationType.ENABLE)}
        val version=Version(folder.parent!!,folder.path,config,true)
        VersionInfo("1.21.1",arrayOf(VersionInfo.LoaderInfo("Fabric","0.16.0"))).save(folder)
        val mods=File(version.getGameDir(),"mods").apply{mkdirs()}
        ZipOutputStream(File(mods,"fixture.jar").outputStream()).use{zip->zip.putNextEntry(ZipEntry("fabric.mod.json"));zip.write("""{"id":"fixture","version":"1","depends":{"missingmod":"*"}}""".toByteArray());zip.closeEntry()}
        val registryField=VersionsManager::class.java.getDeclaredField("versions").apply{isAccessible=true}
        @Suppress("UNCHECKED_CAST") val registry=registryField.get(VersionsManager) as CopyOnWriteArrayList<Version>
        val old=registry.toList()
        val gameField=VersionsManager::class.java.getDeclaredField("currentGameInfo").apply{isAccessible=true}
        val oldGame=gameField.get(VersionsManager)
        registry.clear();registry.add(version);gameField.set(VersionsManager,CurrentGameInfo(folder.name))
        try{
            val frame=FrameLayout(host).apply{id=1234};host.setContentView(frame)
            val fragment=VersionManagerFragment().apply{arguments=Bundle().apply{putString("dotcraft_page","mods")}}
            host.supportFragmentManager.beginTransaction().add(frame.id,fragment).commitNow()
            val root=fragment.requireView()
            assertTrue(find(root,"Выключить")!!.performClick())
            assertTrue(File(mods,"fixture.jar.disabled").exists())
            assertTrue(find(root,"Включить")!!.performClick())
            assertTrue(File(mods,"fixture.jar").exists())
            assertTrue(find(root,"Проверить конфликты")!!.performClick())
            host.supportFragmentManager.executePendingTransactions();shadowOf(Looper.getMainLooper()).idle()
            val modal=host.supportFragmentManager.findFragmentByTag(PrismModDialog.TAG) as PrismModDialog
            val decor=modal.requireDialog().window!!.decorView
            repeat(150){
                shadowOf(Looper.getMainLooper()).idle()
                if(find(decor,"Не найдена обязательная зависимость")!=null)return@repeat
                Thread.sleep(10)
            }
            assertNotNull(find(decor,"Не найдена обязательная зависимость"))
            assertNotNull(find(decor,"fixture → missingmod\nfixture.jar"))
            capture(decor,"prism-native-mod-audit-ru.png",540,385)
            assertTrue(find(decor,"Обновления Modrinth")!!.performClick())
            assertNotNull(find(decor,"Проверить Modrinth"))
            assertTrue(find(decor,"Проверить Modrinth")!!.isEnabled)
            capture(decor,"prism-native-mod-updates-ru.png",540,385)
            assertTrue(File(mods,"fixture.jar").isFile)
            modal.dismissNow()
            assertTrue(find(root,"Мастерская модпаков")!!.performClick())
            host.supportFragmentManager.executePendingTransactions();shadowOf(Looper.getMainLooper()).idle()
            val workshop=host.supportFragmentManager.findFragmentByTag(PrismPackWorkshopDialog.TAG) as PrismPackWorkshopDialog
            val workshopDecor=workshop.requireDialog().window!!.decorView
            repeat(150){
                shadowOf(Looper.getMainLooper()).idle()
                if(find(workshopDecor,"Закрепить точную версию")==null)Thread.sleep(10)
            }
            assertNotNull(find(workshopDecor,"Карта обязательных зависимостей"))
            assertTrue(find(workshopDecor,"Закрепить точную версию")!!.performClick())
            val confirm=org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
            assertTrue(confirm.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).performClick())
            repeat(150){
                shadowOf(Looper.getMainLooper()).idle()
                if(find(workshopDecor,"Снять закрепление")==null)Thread.sleep(10)
            }
            assertNotNull(find(workshopDecor,"Снять закрепление"))
            val pinFile=File(VersionsManager.getZalithVersionPath(version),"PrismModPins.json")
            assertEquals(setOf("fixture.jar"),com.movtery.zalithlauncher.feature.mod.PrismPackWorkshop.readPins(pinFile).keys)
            assertTrue(find(workshopDecor,"Экспорт .mrpack")!!.performClick())
            assertNotNull(find(workshopDecor,"Проверить и подготовить рецепт"))
            capture(workshopDecor,"prism-native-modpack-workshop-ru.png",540,385)
            workshop.dismissNow()
        } finally{
            registry.clear();registry.addAll(old);gameField.set(VersionsManager,oldGame)
            ctl.pause().stop().destroy();folder.deleteRecursively()
        }
    }
}
