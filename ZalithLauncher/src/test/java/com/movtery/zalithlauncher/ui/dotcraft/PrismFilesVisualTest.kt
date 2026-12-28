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
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.ui.fragment.FilesFragment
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w960dp-h435dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismFilesVisualTest {
    @org.junit.Before fun classicFixture(){
        assertTrue(PrismAppearance.previewForTest(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>(),PrismAppearance.Mode.CLASSIC))
    }

    private fun find(view:View,predicate:(View)->Boolean):View?{
        if(view.visibility!=View.VISIBLE)return null
        if(predicate(view))return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),predicate)?.let{return it}
        return null
    }
    private fun label(view:View,text:String)=find(view){it is TextView && it.text.toString()==text}
    private fun layout(view:View,w:Int,h:Int){
        view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
        view.layout(0,0,w,h)
        shadowOf(Looper.getMainLooper()).idle()
        // The visible test activity still has its original 960x435 window.
        // Reapply our requested size after draining parent layout tasks.
        view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
        view.layout(0,0,w,h)
    }
    private fun waitFor(view:View,w:Int,h:Int,text:String) {
        repeat(150){
            layout(view,w,h)
            if(label(view,text)!=null)return
            Thread.sleep(10)
        }
        fail("Missing label: "+text)
    }
    private fun screenshot(view:View,w:Int,h:Int,name:String){
        repeat(3){layout(view,w,h)}
        assertEquals(w,view.width);assertEquals(h,view.height)
        val out=System.getProperty("dotcraft.visual.dir")?:return
        val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b))
        File(out,name).outputStream().use{assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it))}
    }

    @Test fun realFragmentUsesInternalRootAndSearchAndResponsiveList(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app)
        File(PathManager.DIR_ACCOUNT_NEW).mkdirs();File(PathManager.DIR_MULTIRT_HOME).mkdirs()
        Settings.refreshSettings()
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java)
        val activity=ctl.get();activity.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        ContextExecutor.setActivity(activity);Tools.currentDisplayMetrics=activity.resources.displayMetrics
        try {
            val root=File(app.applicationInfo.dataDir,"Prism file fixture").apply{mkdirs()}
            File(root,"mods").mkdir();File(root,"saves").mkdir();File(root,"resourcepacks").mkdir()
            File(root,"options.txt").writeText("version:0")
            File(root,"latest.log").writeText("Minecraft log")
            File(root,"iris.jar").writeText("mod content")
            val fixture=FrameLayout(activity).apply{id=View.generateViewId()}
            activity.setContentView(fixture)
            val fragment=FilesFragment().apply {
                arguments=Bundle().apply{
                    // Explicit internal folder, no lock: runtime-folder entry path.
                    putString(FilesFragment.BUNDLE_LIST_PATH,root.absolutePath)
                    putBoolean(FilesFragment.BUNDLE_QUICK_ACCESS_PATHS,false)
                }
            }
            activity.supportFragmentManager.beginTransaction().add(fixture.id,fragment).commitNow()
            val view=fragment.requireView()
            assertTrue(view is PrismFilesView)
            waitFor(view,960,435,"options.txt")
            assertNotNull(label(view,"Менеджер файлов — Prism Mobile"))
            assertNotNull(label(view,"Имя"))
            assertNotNull(label(view,"Размер"))
            val listing=listOf(
                com.movtery.zalithlauncher.feature.files.PrismFileOperations.Entry(File(root,"tiny.txt"),com.movtery.zalithlauncher.feature.files.PrismFileOperations.Kind.FILE,2L,10L),
                com.movtery.zalithlauncher.feature.files.PrismFileOperations.Entry(File(root,"folder"),com.movtery.zalithlauncher.feature.files.PrismFileOperations.Kind.FOLDER,null,0L),
                com.movtery.zalithlauncher.feature.files.PrismFileOperations.Entry(File(root,"large.txt"),com.movtery.zalithlauncher.feature.files.PrismFileOperations.Kind.FILE,99L,20L)
            )
            assertEquals(listOf("folder","large.txt","tiny.txt"),PrismFilesView.sortEntries(listing,PrismFilesView.SortBy.SIZE,true).map{it.file.name})
            assertNotNull(find(view){it.contentDescription=="Сортировка файлов"})

            assertNotNull(label(view,"Добавить файл"))
            assertNotNull(label(view,"Prism file fixture"))
            assertNull(label(view,root.absolutePath))
            screenshot(view,960,435,"prism-native-files-ru-wide.png")
            screenshot(view,360,720,"prism-native-files-ru-narrow.png")
            assertNotNull(label(view,"Ещё ▾"))
            assertNull(label(view,"Размер"))
            assertNotNull(label(view,"options.txt"))
            repeat(3){layout(view,960,435)}
            val search=label(view,"Поиск")!!
            assertTrue(search.performClick())
            val edit=find(view){it is EditText} as EditText
            edit.setText("options")
            repeat(3){layout(view,960,435)}
            assertNotNull(label(view,"options.txt"))
            assertNull(label(view,"iris.jar"))
        } finally { ctl.pause().stop().destroy() }
    }
}
