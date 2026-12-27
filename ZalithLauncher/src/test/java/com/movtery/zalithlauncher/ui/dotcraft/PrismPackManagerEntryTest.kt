package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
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
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="ru-w960dp-h435dp-land-mdpi")
class PrismPackManagerEntryTest {
    private fun find(view:View,text:String):View?{
        if(view.contentDescription==text||(view is TextView&&view.text.toString()==text))return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),text)?.let{return it}
        return null
    }
    @Test fun actualResourceTabOpensManagerAndShowsLocalArchive(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app);app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath;PathManager.initContextConstants(app)
        File(PathManager.DIR_ACCOUNT_NEW).mkdirs();File(PathManager.DIR_MULTIRT_HOME).mkdirs();Settings.refreshSettings()
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java);val host=ctl.get();host.setTheme(R.style.AppTheme);ctl.create().start().resume().visible()
        ContextExecutor.setActivity(host);Tools.currentDisplayMetrics=host.resources.displayMetrics
        val folder=File(app.cacheDir,"PackManagerFixture").apply{mkdirs()}
        val config=VersionConfig(folder).apply{setIsolationType(VersionConfig.IsolationType.ENABLE)}
        val version=Version(folder.parent!!,folder.path,config,true)
        VersionInfo("1.21.1",arrayOf(VersionInfo.LoaderInfo("Fabric","0.16.0"))).save(folder)
        val packDir=File(version.getGameDir(),"resourcepacks").apply{mkdirs()}
        val archive=File(packDir,"fixture-resource.zip")
        ZipOutputStream(archive.outputStream()).use{zip->zip.putNextEntry(ZipEntry("pack.mcmeta"));zip.write("""{"pack":{"pack_format":34,"description":"Fixture"}}""".toByteArray());zip.closeEntry()}
        val registryField=VersionsManager::class.java.getDeclaredField("versions").apply{isAccessible=true}
        @Suppress("UNCHECKED_CAST") val registry=registryField.get(VersionsManager) as CopyOnWriteArrayList<Version>
        val old=registry.toList();val gameField=VersionsManager::class.java.getDeclaredField("currentGameInfo").apply{isAccessible=true};val oldGame=gameField.get(VersionsManager)
        registry.clear();registry.add(version);gameField.set(VersionsManager,CurrentGameInfo(folder.name))
        try{
            val frame=FrameLayout(host).apply{id=1234};host.setContentView(frame)
            val fragment=VersionManagerFragment().apply{arguments=Bundle().apply{putString("dotcraft_page","resourcepacks")}}
            host.supportFragmentManager.beginTransaction().add(frame.id,fragment).commitNow()
            assertTrue(find(fragment.requireView(),"Менеджер пакетов")!!.performClick())
            host.supportFragmentManager.executePendingTransactions();shadowOf(Looper.getMainLooper()).idle()
            val modal=host.supportFragmentManager.findFragmentByTag(PrismPackManagerDialog.TAG) as PrismPackManagerDialog
            val decor=modal.requireDialog().window!!.decorView
            repeat(150){shadowOf(Looper.getMainLooper()).idle();if(find(decor,"fixture-resource.zip")==null)Thread.sleep(10)}
            assertNotNull(find(decor,"fixture-resource.zip"));assertNotNull(find(decor,"pack.mcmeta: 34"));assertNotNull(find(decor,"Совместимость неизвестна"))
            assertTrue(find(decor,"Проверить совместимость и обновления")!!.isEnabled)
            assertTrue(find(decor,"Каталог Modrinth")!!.performClick());assertTrue(find(decor,"Поиск Modrinth")!!.isEnabled)
            assertTrue(archive.exists());modal.dismissNow()
        }finally{registry.clear();registry.addAll(old);gameField.set(VersionsManager,oldGame);ctl.pause().stop().destroy();folder.deleteRecursively()}
    }
}
