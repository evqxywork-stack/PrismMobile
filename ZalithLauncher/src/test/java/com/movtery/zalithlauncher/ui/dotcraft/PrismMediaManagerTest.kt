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
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionConfig
import com.movtery.zalithlauncher.feature.version.VersionsManager
import com.movtery.zalithlauncher.feature.version.CurrentGameInfo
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
import org.robolectric.shadows.ShadowDialog
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w960dp-h435dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismMediaManagerTest{
    private fun find(view:View,predicate:(View)->Boolean):View?{
        if(view.visibility!=View.VISIBLE)return null
        if(predicate(view))return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),predicate)?.let{return it}
        return null
    }
    private fun label(view:View,text:String)=find(view){it is TextView&&it.text.toString()==text}
    private fun layout(v:View,w:Int,h:Int){
        fun exact(){v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));v.layout(0,0,w,h)}
        exact();shadowOf(Looper.getMainLooper()).idle();exact()
    }
    private fun waitFor(view:View,text:String):View{
        repeat(150){layout(view,940,415);label(view,text)?.let{return it};Thread.sleep(10)}
        throw AssertionError("Missing "+text)
    }
    private fun capture(view:View,w:Int,h:Int,name:String){
        repeat(3){layout(view,w,h)}
        val out=System.getProperty("dotcraft.visual.dir")?:return
        val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b));File(out,name).outputStream().use{assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it))}
    }
    @Test fun instanceScreenshotTabOpensRealManagerPreviewAndConfirmedDelete(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app);app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app)
        File(PathManager.DIR_ACCOUNT_NEW).mkdirs();File(PathManager.DIR_MULTIRT_HOME).mkdirs();Settings.refreshSettings()
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java)
        val activity=ctl.get();activity.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        ContextExecutor.setActivity(activity);Tools.currentDisplayMetrics=activity.resources.displayMetrics
        val folder=File(activity.cacheDir,"MediaTest").apply{mkdirs()}
        val cfg=VersionConfig(folder).apply{setIsolationType(VersionConfig.IsolationType.ENABLE)}
        val version=Version(folder.parent!!,folder.path,cfg,true)
        val screenshots=File(version.getGameDir(),"screenshots").apply{mkdirs()}
        val shot=File(screenshots,"2026-12-23_12.00.00.png")
        val bitmap=Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.rgb(90,160,100))}
        shot.outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        val second=File(screenshots,"2026-12-22_10.00.00.png");shot.copyTo(second)
        @Suppress("UNCHECKED_CAST")
        val versions=VersionsManager::class.java.getDeclaredField("versions").apply{isAccessible=true}.get(VersionsManager) as java.util.concurrent.CopyOnWriteArrayList<Version>
        versions.clear();versions.add(version)
        VersionsManager::class.java.getDeclaredField("currentGameInfo").apply{isAccessible=true}.set(VersionsManager,CurrentGameInfo("MediaTest"))
        try{
            val frame=FrameLayout(activity).apply{id=View.generateViewId()};activity.setContentView(frame)
            val fragment=VersionManagerFragment().apply{arguments=Bundle().apply{putString("dotcraft_page","screenshots")}}
            activity.supportFragmentManager.beginTransaction().add(frame.id,fragment).commitNow()
            val root=fragment.requireView();layout(root,960,435)
            assertNotNull(label(root,shot.name))
            val action=find(root){it.contentDescription=="Медиафайлы"||it is TextView&&it.text.toString()=="Медиафайлы"}!!
            assertTrue(action.performClick())
            activity.supportFragmentManager.executePendingTransactions();shadowOf(Looper.getMainLooper()).idle()
            val manager=activity.supportFragmentManager.findFragmentByTag(PrismMediaManager.TAG) as PrismMediaManager
            val window=manager.requireDialog().window!!.decorView
            val row=waitFor(window,shot.name)
            assertFalse(label(window,"Удалить")!!.isEnabled)
            val clickable=generateSequence(row){it.parent as? View}.first{it.isClickable}
            clickable.performClick()
            assertTrue(label(window,"Экспорт")!!.isEnabled)
            capture(window,940,415,"prism-media-screenshots-ru.png")
            assertNotNull(com.movtery.zalithlauncher.feature.media.PrismMediaLibrary.thumbnail(activity,com.movtery.zalithlauncher.feature.media.PrismMediaLibrary.screenshots(version.getGameDir()).entries.first{it.name==shot.name}))
            capture(window,340,700,"prism-media-screenshots-portrait-ru.png")
            assertNotNull(label(window,"Ещё ▾"))
            assertNull(label(window,"Удалить"))
            layout(window,940,415)
            label(window,"Просмотр")!!.performClick()
            repeat(150){
                shadowOf(Looper.getMainLooper()).idle()
                if(ShadowDialog.getLatestDialog() is AlertDialog)return@repeat
                Thread.sleep(5)
            }
            val preview=ShadowDialog.getLatestDialog()
            assertTrue(preview is AlertDialog);preview.dismiss()
            shadowOf(Looper.getMainLooper()).idle()
            label(window,"Удалить")!!.performClick()
            val confirm=ShadowDialog.getLatestDialog() as AlertDialog
            assertTrue(shot.isFile)
            confirm.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            assertTrue(shot.isFile)
            label(window,"Удалить")!!.performClick()
            (ShadowDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            repeat(150){shadowOf(Looper.getMainLooper()).idle();if(shot.exists())Thread.sleep(10)}
            assertFalse(shot.exists());assertTrue(second.isFile)
        }finally{ctl.pause().stop().destroy();folder.deleteRecursively()}
    }
}
