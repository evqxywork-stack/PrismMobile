package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.test.core.app.ApplicationProvider
import com.kdt.mcgui.ProgressLayout
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.databinding.FragmentDownloadResourceBinding
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.ui.dialog.ProgressDialog
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w800dp-h400dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismTaskAndBrowserTest {
    private fun host():org.robolectric.android.controller.ActivityController<AppCompatActivity>{
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app);Settings.refreshSettings()
        val ctl=Robolectric.buildActivity(AppCompatActivity::class.java)
        ctl.get().setTheme(R.style.AppTheme);ctl.create().start().resume().visible()
        ContextExecutor.setActivity(ctl.get())
        return ctl
    }
    private fun settle(){shadowOf(Looper.getMainLooper()).idleFor(100,TimeUnit.MILLISECONDS)}
    private fun lay(view:View,w:Int,h:Int,exact:Boolean=true){
        fun measureAndLayout(){
            view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h,if(exact)View.MeasureSpec.EXACTLY else View.MeasureSpec.AT_MOST))
            view.layout(0,0,view.measuredWidth,view.measuredHeight)
        }
        repeat(3){measureAndLayout();shadowOf(Looper.getMainLooper()).idle()}
        // The attached Activity may schedule a traversal at its own landscape dimensions.
        // Leave the actual test target measured at the requested portrait/wide dimensions.
        measureAndLayout()
        assertEquals(w,view.width)
        if(exact)assertEquals(h,view.height)
    }
    private fun capture(view:View,name:String){
        val dir=System.getProperty("dotcraft.visual.dir")?:return
        val b=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b));File(dir,name).outputStream().use{assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it))}
    }
    private fun text(view:View,value:String):TextView?{
        if(view is TextView&&view.text.toString()==value)return view
        if(view is ViewGroup)for(i in 0 until view.childCount)text(view.getChildAt(i),value)?.let{return it}
        return null
    }
    @Test fun liveTaskRegistryShowsInitialUpdateAndUnannouncedTasksThenCleansUp(){
        val ctl=host();val activity=ctl.get();val root=FrameLayout(activity)
        val view=ProgressLayout(activity)
        root.addView(view,FrameLayout.LayoutParams(-1,-2));activity.setContentView(root)
        val key="prism-portable-transfer"
        try{
            ProgressLayout.setProgress(ProgressLayout.DOWNLOAD_MINECRAFT,37,-1,"Модели и текстуры")
            ProgressLayout.setProgress(key,0,-1,"Перенос файлов")
            settle();lay(view,420,360,false)
            assertEquals(View.VISIBLE,view.visibility)
            val summary=view.findViewById<TextView>(R.id.progress_textview)
            assertEquals(activity.getString(R.string.progresslayout_tasks_in_progress,2),summary.text.toString())
            // The status strip itself opens actual rows, not a hard-coded list of known task keys.
            assertTrue(((summary.parent as View).parent as View).performClick())
            lay(view,420,360,false)
            val list=view.findViewById<LinearLayout>(R.id.progress_linear_layout)
            assertEquals(2,list.childCount)
            assertNotNull(text(list,"37%"));assertNotNull(text(list,"Перенос файлов"))
            assertNotNull(text(list,"В работе"))
            assertTrue(view.height<=230)
            capture(view,"prism-live-tasks-ru.png")
            ProgressLayout.setProgress(ProgressLayout.DOWNLOAD_MINECRAFT,83,-1,"Проверка хешей")
            settle();assertNotNull(text(list,"83%"));assertEquals(2,list.childCount)
            assertNotNull(text(list,"Проверка хешей"))
            val snapshot=ProgressKeeper.snapshot().first{it.key==key}
            val args=snapshot.arguments();args[0]="tampered"
            assertEquals("Перенос файлов",snapshot.arguments()[0])
            ProgressLayout.clearProgress(key);settle();assertEquals(1,list.childCount)
            ProgressLayout.clearProgress(ProgressLayout.DOWNLOAD_MINECRAFT);settle()
            assertEquals(View.GONE,view.visibility);assertEquals(0,list.childCount)
        }finally{
            ProgressLayout.clearProgress(key);ProgressLayout.clearProgress(ProgressLayout.DOWNLOAD_MINECRAFT)
            ctl.pause().stop().destroy()
        }
    }
    @Test fun realProgressDialogHandlesUnknownKnownZeroAndCancellation(){
        val ctl=host();val activity=ctl.get();var cancelled=false
        val dialog=ProgressDialog(activity){cancelled=true;true}
        try{
            dialog.show();settle()
            dialog.updateText("Проверка файлов")
            dialog.updateProgress(0.0,0.0)
            val bar=dialog.findViewById<ProgressBar>(R.id.progressBar)
            assertTrue(bar.isIndeterminate)
            dialog.updateProgress(0.0,100.0)
            assertFalse(bar.isIndeterminate)
            assertEquals("0%",dialog.findViewById<TextView>(R.id.progress_percent).text.toString())
            dialog.updateProgress(56.0,100.0);dialog.updateRate(2048)
            settle()
            assertEquals("56%",dialog.findViewById<TextView>(R.id.progress_percent).text.toString())
            assertEquals(View.VISIBLE,dialog.findViewById<View>(R.id.upload_rate).visibility)
            val decor=dialog.window!!.decorView
            if(decor.width>0&&decor.height>0)capture(decor,"prism-progress-dialog-ru.png")
            dialog.updateRate(0);assertEquals(View.GONE,dialog.findViewById<View>(R.id.upload_rate).visibility)
            assertTrue(dialog.findViewById<View>(R.id.cancel_button).performClick())
            assertTrue(cancelled);assertFalse(dialog.isShowing)
        }finally{dialog.dismiss();ctl.pause().stop().destroy()}
    }
    @Test fun realDownloadResourceLayoutAdaptsToNarrowAndBack(){
        val ctl=host();val activity=ctl.get()
        val binding=FragmentDownloadResourceBinding.inflate(activity.layoutInflater)
        val preview=PrismResourcePreview.install(binding)
        PrismSkin.apply(binding.root);activity.setContentView(binding.root)
        try{
            lay(binding.root,760,390)
            if(DesktopUi(activity).nova){
                assertEquals(View.GONE,binding.operateLayout.visibility)
                assertTrue(binding.downloadLayout.width>=750)
                assertTrue(binding.filterToggle.performClick());lay(binding.root,760,390)
                assertEquals(View.VISIBLE,binding.operateLayout.visibility)
                assertTrue(binding.operateLayout.left>=binding.downloadLayout.right)
                lay(binding.root,320,620)
                assertTrue(binding.operateLayout.top>=binding.downloadLayout.bottom)
                assertTrue(binding.downloadLayout.width>=300&&binding.operateLayout.width>=300)
                assertTrue(binding.applyBrowserFilters.isShown)
                assertTrue(binding.applyBrowserFilters.height>0)
                capture(binding.root,"prism-browser-filters-portrait-ru.png")
                // No project was chosen: dismissing filters restores the full-width catalog.
                assertTrue(binding.filterToggle.performClick());lay(binding.root,320,620)
                assertEquals(View.GONE,binding.operateLayout.visibility)
                assertTrue(binding.downloadLayout.height>450)
                lay(binding.root,760,390)
                assertTrue(binding.downloadLayout.width>=750)
                assertTrue(binding.filterToggle.performClick());lay(binding.root,760,390)
                assertTrue(binding.operateLayout.left>=binding.downloadLayout.right)
                assertEquals(View.VISIBLE,binding.operateMainLayout.visibility)
                return
            }
            assertTrue(binding.operateLayout.left>=binding.downloadLayout.right)
            lay(binding.root,320,620)
            assertTrue("Portrait panel must be below list; root=${binding.root.width}x${binding.root.height}, results=${binding.downloadLayout.top}..${binding.downloadLayout.bottom}, details=${binding.operateLayout.top}..${binding.operateLayout.bottom}",binding.operateLayout.top>=binding.downloadLayout.bottom)
            assertTrue(binding.downloadLayout.width>=300)
            assertTrue(binding.operateLayout.width>=300)
            assertTrue(binding.nameEdit.width>100)
            assertTrue(binding.filterToggle.performClick())
            lay(binding.root,320,620)
            assertEquals(View.VISIBLE,binding.operateMainLayout.visibility)
            assertEquals(View.GONE,preview.visibility)
            assertTrue(binding.applyBrowserFilters.isShown)
            assertTrue(binding.applyBrowserFilters.height>0)
            capture(binding.root,"prism-browser-filters-portrait-ru.png")
            assertTrue(binding.filterToggle.performClick());lay(binding.root,760,390)
            assertTrue(binding.operateLayout.left>=binding.downloadLayout.right)
            assertEquals(View.VISIBLE,preview.visibility)
        }finally{ctl.pause().stop().destroy()}
    }
}
