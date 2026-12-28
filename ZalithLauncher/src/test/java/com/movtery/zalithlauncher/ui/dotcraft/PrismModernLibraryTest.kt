package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.feature.accounts.AccountsManager
import com.movtery.zalithlauncher.feature.accounts.AccountType
import com.movtery.zalithlauncher.feature.files.PrismFileOperations
import com.movtery.zalithlauncher.feature.files.PrismFileOperations.Entry
import com.movtery.zalithlauncher.feature.files.PrismFileOperations.Kind
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.ui.fragment.AccountFragment
import com.movtery.zalithlauncher.ui.fragment.ControlButtonFragment
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.value.MinecraftAccount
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
class PrismModernLibraryTest {
    private fun initialize():Application{
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app)
        File(PathManager.DIR_ACCOUNT_NEW).mkdirs();File(PathManager.DIR_MULTIRT_HOME).mkdirs()
        Settings.refreshSettings();assertTrue(PrismAppearance.previewForTest(app,PrismAppearance.Mode.NOVA))
        return app
    }
    private fun host()=Robolectric.buildActivity(FragmentActivity::class.java).apply{
        get().setTheme(R.style.AppTheme);create().start().resume().visible()
        ContextExecutor.setActivity(get());Tools.currentDisplayMetrics=get().resources.displayMetrics
    }
    private fun find(view:View,predicate:(View)->Boolean):View?{
        if(view.visibility!=View.VISIBLE)return null
        if(predicate(view))return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),predicate)?.let{return it}
        return null
    }
    private fun text(view:View,value:String)=find(view){it is TextView&&it.text.toString()==value}
    private fun desc(view:View,value:String)=find(view){it.contentDescription==value}
    private fun layout(v:View,w:Int,h:Int){
        fun exact(){v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));v.layout(0,0,w,h)}
        exact();shadowOf(Looper.getMainLooper()).idle();exact()
    }
    private fun await(v:View,w:Int,h:Int,predicate:()->Boolean){
        repeat(200){layout(v,w,h);if(predicate())return;Thread.sleep(10)}
        fail("UI content not ready")
    }
    private fun screenshot(v:View,w:Int,h:Int,name:String){
        layout(v,w,h)
        val out=System.getProperty("dotcraft.visual.dir")?:return
        val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b));File(out,name).outputStream().use{assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it))}
    }
    private fun tap(root:ViewGroup,target:View){
        val rect=Rect(0,0,target.width,target.height);root.offsetDescendantRectToMyCoords(target,rect)
        assertTrue(rect.width()>0&&rect.height()>0)
        val time=SystemClock.uptimeMillis()
        MotionEvent.obtain(time,time,MotionEvent.ACTION_DOWN,rect.exactCenterX(),rect.exactCenterY(),0).also{root.dispatchTouchEvent(it);it.recycle()}
        MotionEvent.obtain(time,time+40,MotionEvent.ACTION_UP,rect.exactCenterX(),rect.exactCenterY(),0).also{root.dispatchTouchEvent(it);it.recycle()}
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun modernFilesRailCardsAndSeparateActionsRespondToTouch(){
        val app=initialize();val ctl=host();val activity=ctl.get()
        val path=File(app.cacheDir,"ModernFiles").apply{mkdirs()}
        val folder=File(path,"mods").apply{mkdirs()}
        val file=File(path,"options.txt").apply{writeText("version:0")}
        var opened:File?=null;var details:File?=null
        val view=PrismFilesView(activity,false,true,object:PrismFilesView.Commands{
            override fun action(id:String){}
            override fun open(entry:Entry){opened=entry.file}
            override fun details(entry:Entry){details=entry.file}
            override fun openFolder(folder:File){}
            override fun filter(query:String,caseSensitive:Boolean){}
        })
        try{
            activity.setContentView(view)
            view.setLocation(listOf("ModernFiles" to path))
            view.update(listOf(Entry(folder,Kind.FOLDER,null,0),Entry(file,Kind.FILE,9,0)),emptySet(),false,false,null,true,false,true,true,false)
            layout(view,960,435)
            assertNotNull(text(view,"Навигация"));assertNull(text(view,"Размер"));assertNotNull(text(view,"Файлы и папки"))
            val row=(text(view,"mods")!!.parent as View).parent as View
            assertTrue(row.height>=64)
            tap(view,text(view,"mods")!!);assertEquals(folder,opened)
            tap(view,desc(view,"Действия для options.txt")!!);assertEquals(file,details);assertEquals(folder,opened)
            screenshot(view,960,435,"prism-modern-files-wide-ru.png")
            screenshot(view,360,720,"prism-modern-files-portrait-ru.png")
            assertNull(text(view,"Навигация"));assertNotNull(text(view,"Ещё ▾"))
        }finally{
            ctl.pause().stop().destroy();path.deleteRecursively();PrismAppearance.previewForTest(app,PrismAppearance.Mode.CLASSIC)
        }
    }

    @Test fun modernControlCardsAndPresetPanelUseRealLayouts(){
        val app=initialize();val ctl=host();val activity=ctl.get()
        val dir=File(PathManager.DIR_CTRLMAP_PATH).apply{mkdirs()}
        val preset=PrismControlLayouts.createPreset(app,dir,PrismControlLayouts.Preset.PVP)
        try{
            val holder=FrameLayout(activity).apply{id=R.id.container_fragment};activity.setContentView(holder)
            val fragment=ControlButtonFragment();activity.supportFragmentManager.beginTransaction().add(holder.id,fragment).commitNow()
            val root=fragment.requireView() as PrismWindow
            await(root,960,435){text(root,"Prism · PvP")!=null}
            val layoutRow=generateSequence(text(root,"Prism · PvP")!!){it.parent as? View}.first{it.isClickable}
            assertTrue(layoutRow.height>=64)
            tap(root,text(root,"Prism · PvP")!!);assertNotNull(text(root,"Экспорт JSON"))
            assertTrue(text(root,"Экспорт JSON")!!.isEnabled)
            screenshot(root,960,435,"prism-modern-controls-ru.png")
            tap(root,desc(root,"Готовые раскладки")!!)
            val dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
            assertNotNull(text(dialog.window!!.decorView,"PvP"))
            dialog.dismiss()
        }finally{
            ctl.pause().stop().destroy();preset.delete();PrismAppearance.previewForTest(app,PrismAppearance.Mode.CLASSIC)
        }
    }

    @Test fun modernMediaGridSelectsScreenshotAndKeepsRealOperations(){
        val app=initialize();val ctl=host();val activity=ctl.get()
        val dir=File(app.cacheDir,"ModernMedia").apply{mkdirs()}
        val shots=File(dir,"screenshots").apply{mkdirs()}
        val one=File(shots,"mountain.png")
        val two=File(shots,"ocean.png")
        val bitmap=Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.rgb(90,160,100))}
        one.outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};one.copyTo(two)
        try{
            val owner=Fragment();activity.supportFragmentManager.beginTransaction().add(owner,"media-owner").commitNow()
            PrismMediaManager.show(owner,dir)
            activity.supportFragmentManager.executePendingTransactions();shadowOf(Looper.getMainLooper()).idle()
            val manager=activity.supportFragmentManager.findFragmentByTag(PrismMediaManager.TAG) as PrismMediaManager
            val window=manager.requireDialog().window!!.decorView as ViewGroup
            await(window,940,415){text(window,"mountain.png")!=null}
            val list=find(window){it is RecyclerView} as RecyclerView
            assertTrue(list.layoutManager is GridLayoutManager)
            assertFalse(text(window,"Просмотр")!!.isEnabled)
            tap(window,text(window,"mountain.png")!!);assertTrue(text(window,"Просмотр")!!.isEnabled)
            screenshot(window,940,415,"prism-modern-media-ru.png")
            screenshot(window,360,720,"prism-modern-media-portrait-ru.png")
            assertNotNull(text(window,"Ещё ▾"))
            manager.dismissNow()
        }finally{
            ctl.pause().stop().destroy();dir.deleteRecursively();PrismAppearance.previewForTest(app,PrismAppearance.Mode.CLASSIC)
        }
    }

    @Test fun modernAccountsCardsPreserveDefaultSelection(){
        val app=initialize();val ctl=host();val activity=ctl.get()
        val first=MinecraftAccount().apply{username="PrismOne";accountType=AccountType.LOCAL.type;save()}
        val second=MinecraftAccount().apply{username="PrismTwo";accountType=AccountType.LOCAL.type;save()}
        try{
            AccountsManager.reload();AccountsManager.currentAccount=first
            val holder=FrameLayout(activity).apply{id=R.id.container_fragment};activity.setContentView(holder)
            val fragment=AccountFragment();activity.supportFragmentManager.beginTransaction().add(holder.id,fragment).commitNow()
            val root=fragment.requireView() as PrismWindow
            layout(root,960,435)
            val card=desc(root,"PrismTwo")!!
            assertTrue(card.height>=72)
            tap(root,card);assertEquals(first.uniqueUUID,AccountsManager.currentAccount!!.uniqueUUID)
            layout(root,960,435)
            text(root,"Выбрать основным")!!.performClick()
            assertEquals(second.uniqueUUID,AccountsManager.currentAccount!!.uniqueUUID)
            screenshot(root,960,435,"prism-modern-accounts-ru.png")
        }finally{
            ctl.pause().stop().destroy();File(PathManager.DIR_ACCOUNT_NEW,first.uniqueUUID).delete();File(PathManager.DIR_ACCOUNT_NEW,second.uniqueUUID).delete()
            AccountsManager.reload();AllSettings.currentAccount.reset();PrismAppearance.previewForTest(app,PrismAppearance.Mode.CLASSIC)
        }
    }
}
