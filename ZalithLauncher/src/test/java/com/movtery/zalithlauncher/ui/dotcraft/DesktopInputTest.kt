package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.fragments.MainMenuFragment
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
class DesktopInputTest {
    private fun find(view:View, predicate:(View)->Boolean):View?{
        if(predicate(view))return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),predicate)?.let{return it}
        return null
    }
    private fun layout(view:View,w:Int=960,h:Int=435){
        repeat(3){
            view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
            view.layout(0,0,w,h);shadowOf(Looper.getMainLooper()).idle()
        }
    }
    private fun key(code:Int,meta:Int=0,repeat:Int=0):KeyEvent =
        KeyEvent(100L,100L,KeyEvent.ACTION_DOWN,code,repeat,meta)

    @Test fun shortcutsAreExactAndNeverStealEditorOrRepeatingInput(){
        assertEquals("add",DesktopInput.command(key(KeyEvent.KEYCODE_N,KeyEvent.META_CTRL_ON),false))
        assertEquals("rename",DesktopInput.command(key(KeyEvent.KEYCODE_F2),false))
        assertEquals("delete",DesktopInput.command(key(KeyEvent.KEYCODE_FORWARD_DEL),false))
        assertNull(DesktopInput.command(key(KeyEvent.KEYCODE_N,KeyEvent.META_CTRL_ON),true))
        assertNull(DesktopInput.command(key(KeyEvent.KEYCODE_N,KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON),false))
        assertNull(DesktopInput.command(key(KeyEvent.KEYCODE_O,KeyEvent.META_CTRL_ON,1),false))
        assertNull(DesktopInput.command(key(KeyEvent.KEYCODE_N),false))
    }

    @Test fun doubleClickRequiresSameInstanceAndTwoMouseClicks(){
        val clicks=DesktopInput.MouseClicks()
        assertFalse(clicks.register("a",true,100,300))
        assertFalse(clicks.register("b",true,150,300))
        assertTrue(clicks.register("b",true,200,300))
        assertFalse(clicks.register("b",true,250,300))
        assertFalse(clicks.register("b",false,260,300))
        assertFalse(clicks.register("b",true,270,300))
        assertFalse(clicks.register("b",true,700,300))
        assertTrue(clicks.register("b",true,750,300))
    }

    @Test fun classicHomeMenusContextClickAndSplitterUseActualNativeViews(){
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java)
        val a=ctl.get();a.setTheme(R.style.AppTheme);ctl.create().start().resume().visible()
        val calls=mutableListOf<String>()
        var width=0
        val home=PrismHomeView(a,object:PrismHomeView.Listener{
            override fun action(id:String){calls+=id}
            override fun select(id:String){calls+="select:$id"}
            override fun contextEdit(id:String){calls+="context:$id"}
            override fun sidebarWidthChanged(widthDp:Int){width=widthDp}
        })
        try{
            a.setContentView(home)
            home.update(listOf(PrismHomeView.Instance("one","Vanilla","",a.getDrawable(R.drawable.dc_instance_stone))),"one")
            layout(home)
            val file=home.menuAnchor("menu_file")
            assertNotSame(home,file);assertTrue(file.isShown)
            assertTrue(file.performClick());assertEquals("menu_file",calls.last())
            assertTrue(home.dispatchKeyEvent(key(KeyEvent.KEYCODE_E,KeyEvent.META_CTRL_ON)));assertEquals("edit",calls.last())
            val tile=find(home){it.contentDescription=="Vanilla"}!!
            assertTrue(tile.performContextClick());assertEquals("context:one",calls.last())
            // Touch taps remain selection only, including rapid consecutive taps.
            assertTrue(tile.performClick());assertTrue(tile.performClick())
            assertEquals("select:one",calls.last())
            assertFalse("Touch must not launch",calls.contains("launch"))
            // Ctrl+F must focus the actual field, and Delete must edit it, not delete the instance.
            assertTrue(home.dispatchKeyEvent(key(KeyEvent.KEYCODE_F,KeyEvent.META_CTRL_ON)))
            val search=find(home){it is EditText} as EditText
            assertTrue(search.hasFocus())
            search.setText("Vanilla");search.setSelection(0,search.length())
            home.dispatchKeyEvent(key(KeyEvent.KEYCODE_FORWARD_DEL))
            assertFalse(calls.contains("delete"))
            assertTrue(home.dispatchKeyEvent(key(KeyEvent.KEYCODE_ESCAPE)))
            assertFalse(search.isShown)
            assertTrue(find(home){it.contentDescription=="Vanilla"}!!.hasFocus())

            val splitter=find(home){it.contentDescription=="Изменить ширину панели сборки"}!!
            assertTrue(splitter.isShown)
            val t=SystemClock.uptimeMillis()
            fun move(action:Int,x:Float){
                MotionEvent.obtain(t,t+20,action,x,3f,0).also{splitter.dispatchTouchEvent(it);it.recycle()}
            }
            move(MotionEvent.ACTION_DOWN,3f);move(MotionEvent.ACTION_MOVE,-55f);move(MotionEvent.ACTION_UP,-55f)
            assertTrue(width in 200..320)
            home.setBusy(true)
            val old=calls.size
            assertTrue(home.dispatchKeyEvent(key(KeyEvent.KEYCODE_O,KeyEvent.META_CTRL_ON)));assertEquals(old,calls.size)
            home.setBusy(false)
            home.setPresentation(HomePresentation.Options(menuBar=false))
            layout(home);assertSame(home,home.menuAnchor("menu_file"))
            home.setPresentation(HomePresentation.Options())
            // The attached test Activity is landscape; measure an explicit portrait viewport
            // without idling the Activity's landscape layout pass afterward.
            home.measure(View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY))
            home.layout(0,0,360,720)
            assertEquals(View.GONE,splitter.visibility)
        }finally{ctl.pause().stop().destroy()}
    }

    @Test fun desktopLayoutPreferencesPersistWithoutChangingInstanceOptions(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val previous=HomePresentation.read(app)
        try{
            val options=HomePresentation.Options(HomePresentation.Mode.LIST,HomePresentation.Sort.NAME,true,false,242)
            HomePresentation.save(app,options)
            assertEquals(options,HomePresentation.read(app))
        }finally{HomePresentation.save(app,previous)}
    }

    @Test fun actualFileMenuHasWorkingCommandsAndDisabledInstanceActions(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app);app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app);File(PathManager.DIR_ACCOUNT_NEW).mkdirs();File(PathManager.DIR_MULTIRT_HOME).mkdirs()
        Settings.refreshSettings();HomePresentation.save(app,HomePresentation.Options())
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java);val a=ctl.get();a.setTheme(R.style.AppTheme);ctl.create().start().resume().visible()
        ContextExecutor.setActivity(a);Tools.currentDisplayMetrics=a.resources.displayMetrics
        try{
            val holder=FrameLayout(a).apply{id=R.id.container_fragment};a.setContentView(holder)
            val fragment=MainMenuFragment();a.supportFragmentManager.beginTransaction().add(holder.id,fragment).commitNow()
            val home=fragment.requireView() as PrismHomeView;layout(home)
            val file=home.menuAnchor("menu_file")
            assertTrue(file.performClick())
            val menu=PrismMenu.active(file)!!
            val add=find(menu.contentView){it.contentDescription=="Добавить сборку"}!!
            assertTrue(add.isEnabled)
            assertNotNull(find(menu.contentView){it is android.widget.TextView&&it.text=="Ctrl+N"})
            menu.dismiss()
            val instance=home.menuAnchor("menu_instance")
            assertTrue(instance.performClick())
            val entries=PrismMenu.active(instance)!!
            if(!home.menuAnchor("launch").isEnabled)assertFalse(find(entries.contentView){it.contentDescription=="Играть"}!!.isEnabled)
            entries.dismiss()
        }finally{ctl.pause().stop().destroy()}
    }

    @Test fun tableKeyboardSelectsOriginalFilteredIndexAndEscClosesWindow(){
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java);val a=ctl.get();a.setTheme(R.style.AppTheme);ctl.create().start().resume().visible()
        try{
            var selected=-1
            var closed=false
            val window=PrismWindow(a,"Table",false,false){closed=true}
            val table=PrismTable(a,listOf("Name"),listOf(1f)){selected=it}
            table.setRows(listOf(PrismTable.Row(listOf("Alpha")),PrismTable.Row(listOf("Other")),PrismTable.Row(listOf("Alpine"))))
            window.useView(table);a.setContentView(window);layout(window)
            val field=find(table){it is EditText} as EditText;field.setText("Al")
            layout(window)
            val first=find(table){it.contentDescription=="Alpha"}!!
            // A physical keyboard leaves touch mode before dispatching navigation keys.
            assertTrue(first.requestFocusFromTouch());assertTrue(first.hasFocus())
            assertTrue(window.dispatchKeyEvent(key(KeyEvent.KEYCODE_DPAD_DOWN)));assertEquals(2,selected)
            assertTrue(window.dispatchKeyEvent(key(KeyEvent.KEYCODE_ESCAPE)));assertTrue(closed)
        }finally{ctl.pause().stop().destroy()}
    }
}
