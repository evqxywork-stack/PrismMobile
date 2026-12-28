package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.feature.download.Filters
import com.movtery.zalithlauncher.feature.download.InfoViewModel
import com.movtery.zalithlauncher.feature.download.enums.*
import com.movtery.zalithlauncher.feature.download.item.*
import com.movtery.zalithlauncher.feature.download.platform.AbstractPlatformHelper
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.ui.fragment.DownloadModFragment
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.modloaders.modpacks.api.ApiHandler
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
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w960dp-h435dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismDownloadVisualTest {
    private fun find(view:View,predicate:(View)->Boolean):View?{
        if(view.visibility!=View.VISIBLE)return null
        if(predicate(view))return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),predicate)?.let{return it}
        return null
    }
    private fun label(view:View,text:String)=find(view){it is TextView && it.text.toString()==text}
    private fun layout(view:View,w:Int,h:Int){
        fun exact(){view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));view.layout(0,0,w,h)}
        exact();shadowOf(Looper.getMainLooper()).idle();exact()
    }
    private fun waitFor(view:View,w:Int,h:Int,text:String):View{
        repeat(200){layout(view,w,h);label(view,text)?.let{return it};Thread.sleep(10)}
        throw AssertionError("Missing "+text)
    }
    private fun capture(view:View,w:Int,h:Int,name:String){
        repeat(3){layout(view,w,h)}
        assertEquals(w,view.width);assertEquals(h,view.height)
        val out=System.getProperty("dotcraft.visual.dir")?:return
        val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b));File(out,name).outputStream().use{assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it))}
    }
    private fun row(view:View):View = generateSequence(view){it.parent as? View}.first{it is PrismDownloadRow}
    private fun touch(root:View,target:View){
        val a=IntArray(2);val b=IntArray(2);root.getLocationOnScreen(a);target.getLocationOnScreen(b)
        val x=(b[0]-a[0]+target.width/2).toFloat();val y=(b[1]-a[1]+target.height/2).toFloat()
        assertTrue("tap inside resource panel",x>=0f&&x<root.width&&y>=0f&&y<root.height)
        val now=android.os.SystemClock.uptimeMillis()
        for(action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)){
            val event=android.view.MotionEvent.obtain(now,now,action,x,y,0)
            try{assertTrue(root.dispatchTouchEvent(event))}finally{event.recycle()}
        }
        shadowOf(Looper.getMainLooper()).idle()
    }
    @Test fun genuineResourceEntrySelectsMinecraftThenFileAndOpensInstall()=resourceFlow(false)
    @Test fun modernResourceEntrySelectsMinecraftThenFileAndOpensInstall()=resourceFlow(true)
    private fun resourceFlow(modern:Boolean){
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app);app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app)
        File(PathManager.DIR_ACCOUNT_NEW).mkdirs();File(PathManager.DIR_MULTIRT_HOME).mkdirs()
        Settings.refreshSettings()
        PrismAppearance.previewForTest(app,if(modern)PrismAppearance.Mode.NOVA else PrismAppearance.Mode.CLASSIC)
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java)
        val activity=ctl.get();activity.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        ContextExecutor.setActivity(activity);Tools.currentDisplayMetrics=activity.resources.displayMetrics
        try{
            val versions=listOf(
                ModLikeVersionItem("fixture","Stars Optimized 2.3.1",1234,Date(1701000000000),listOf("1.21.1"),VersionType.RELEASE,"stars-2.3.1.mrpack",null,"https://example.invalid/a",listOf(ModLoader.FABRIC)),
                ModLikeVersionItem("fixture","Stars Optimized 2.3.0",987,Date(1700000000000),listOf("1.21.1"),VersionType.RELEASE,"stars-2.3.0.mrpack",null,"https://example.invalid/b",listOf(ModLoader.FABRIC)),
                ModLikeVersionItem("fixture","Stars Optimized 1.8.0",500,Date(1690000000000),listOf("1.20.1"),VersionType.RELEASE,"stars-1.8.0.mrpack",null,"",listOf(ModLoader.FORGE))
            )
            val model=ViewModelProvider(activity)[InfoViewModel::class.java]
            model.infoItem=InfoItem(Classify.MODPACK,Platform.MODRINTH,"fixture","stars-optimized",arrayOf("Fixture"),"Stars Optimized","Оптимизированная сборка Minecraft.",2800,Date(1700000000000),null,emptyList())
            model.platformHelper=Fixture(versions)
            val host=FrameLayout(activity).apply{id=View.generateViewId()};activity.setContentView(host)
            val fragment=DownloadModFragment()
            activity.supportFragmentManager.beginTransaction().add(host.id,fragment).commitNow()
            val view=fragment.requireView();assertTrue(view is PrismWindow)
            val group=waitFor(view,960,435,"1.21.1")
            val next=label(view,"Выбрать файл")!!;assertFalse(next.isEnabled)
            touch(view,group);assertTrue(next.isEnabled)
            capture(view,960,435,if(modern)"modern-download-minecraft-ru.png" else "prism-download-minecraft-ru.png")
            val selectedGroup=row(label(view,"1.21.1")!!)
            assertTrue(selectedGroup.isSelected)
            assertEquals(1f,selectedGroup.alpha,.01f)
            assertTrue(selectedGroup.width>0 && selectedGroup.height>0)
            assertNotNull(label(view,"1.20.1"))
            next.performClick()
            val file=waitFor(view,960,435,"Stars Optimized 2.3.1")
            assertFalse(label(view,"Скачать")!!.isEnabled)
            layout(view,720,360);touch(view,file);assertTrue(label(view,"Скачать")!!.isEnabled)
            capture(view,960,435,if(modern)"modern-download-files-ru.png" else "prism-download-files-ru.png")
            capture(view,360,720,if(modern)"modern-download-files-ru-narrow.png" else "prism-download-files-ru-narrow.png")
            val table=view.findViewById<View>(R.id.mods_layout)
            val details=view.findViewById<View>(R.id.operate_layout)
            assertTrue("Portrait details must stack below the file table",details.top>=table.bottom)
            assertTrue("Portrait details panel should occupy full width",details.width>=table.width-2)
            assertTrue(row(label(view,"Stars Optimized 2.3.1")!!).width>250)
            assertNotNull(label(view,"Скачать"))
            label(view,"Скачать")!!.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            // The real install path opens the validated instance-name dialog.
            val dialog=ShadowDialog.getLatestDialog()
            assertNotNull(dialog);assertTrue(dialog.isShowing);dialog.dismiss()
            label(view,"Назад")!!.performClick()
            waitFor(view,960,435,"1.21.1")
        }finally{ctl.pause().stop().destroy();PrismAppearance.previewForTest(app,PrismAppearance.Mode.CLASSIC)}
    }

    private class Fixture(private val versions:List<VersionItem>):AbstractPlatformHelper(ApiHandler("https://example.invalid")){
        override fun copy()=this
        override fun getWebUrl(infoItem:InfoItem):String?=null
        override fun getScreenshots(projectId:String)=emptyList<ScreenshotItem>()
        override fun searchMod(filters:Filters,lastResult:SearchResult):SearchResult?=null
        override fun searchModPack(filters:Filters,lastResult:SearchResult):SearchResult?=null
        override fun searchResourcePack(filters:Filters,lastResult:SearchResult):SearchResult?=null
        override fun searchWorld(filters:Filters,lastResult:SearchResult):SearchResult?=null
        override fun searchShaderPack(filters:Filters,lastResult:SearchResult):SearchResult?=null
        override fun getModVersions(infoItem:InfoItem,force:Boolean)=versions
        override fun getModPackVersions(infoItem:InfoItem,force:Boolean)=versions
        override fun getResourcePackVersions(infoItem:InfoItem,force:Boolean)=versions
        override fun getWorldVersions(infoItem:InfoItem,force:Boolean)=versions
        override fun getShaderPackVersions(infoItem:InfoItem,force:Boolean)=versions
        override fun installMod(infoItem:InfoItem,version:VersionItem,targetPath:File,progressKey:String)=error("No downloads in visual test")
        override fun installModPack(version:VersionItem,customName:String):ModLoaderWrapper?=error("No downloads in visual test")
        override fun installResourcePack(infoItem:InfoItem,version:VersionItem,targetPath:File,progressKey:String)=error("No downloads in visual test")
        override fun installWorld(infoItem:InfoItem,version:VersionItem,targetPath:File,progressKey:String)=error("No downloads in visual test")
        override fun installShaderPack(infoItem:InfoItem,version:VersionItem,targetPath:File,progressKey:String)=error("No downloads in visual test")
    }
}
