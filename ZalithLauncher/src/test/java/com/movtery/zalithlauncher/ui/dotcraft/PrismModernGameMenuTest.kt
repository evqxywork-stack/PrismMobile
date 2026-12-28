package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.databinding.ViewControlMenuBinding
import com.movtery.zalithlauncher.databinding.ViewGameMenuBinding
import com.movtery.zalithlauncher.feature.recording.RecordingQualityControl
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.ui.dialog.KeyboardDialog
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
@Config(sdk=[34],application=Application::class,qualifiers="ru-w720dp-h360dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismModernGameMenuTest {
    private fun find(view:View,predicate:(View)->Boolean):View?{
        if(predicate(view))return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),predicate)?.let{return it}
        return null
    }
    private fun rect(root:ViewGroup,v:View):Rect=Rect().apply{
        v.getDrawingRect(this);root.offsetDescendantRectToMyCoords(v,this)
    }
    private fun measure(root:View,w:Int,h:Int){
        repeat(3){
            root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
            root.layout(0,0,w,h);shadowOf(Looper.getMainLooper()).idle()
        }
        // Keep the requested test viewport after draining any Activity-wide relayout.
        root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
        root.layout(0,0,w,h)
    }
    private fun capture(root:View,name:String){
        val dir=System.getProperty("dotcraft.visual.dir")?:return
        val b=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
        root.draw(Canvas(b));File(dir,name).outputStream().use{assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it))};b.recycle()
    }
    private fun tap(root:ViewGroup,button:View){
        val r=rect(root,button)
        assertTrue("Real touch width ${r.width()}",r.width()>=48)
        assertTrue("Real touch height ${r.height()}",r.height()>=48)
        for(action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)){
            val event=MotionEvent.obtain(0,0,action,r.exactCenterX(),r.exactCenterY(),0)
            try{assertTrue(root.dispatchTouchEvent(event))}finally{event.recycle()}
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun withModern(block:(AppCompatActivity)->Unit){
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app);Settings.refreshSettings()
        val previous=PrismAppearance.get(app)
        assertTrue(PrismAppearance.previewForTest(app,PrismAppearance.Mode.NOVA))
        val ctl=Robolectric.buildActivity(AppCompatActivity::class.java);val host=ctl.get();host.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        ContextExecutor.setActivity(host)
        try{block(host)}
        finally{PrismAppearance.previewForTest(app,previous);ctl.pause().stop().destroy()}
    }

    @Test fun sixRealGamePagesReflowBetweenRailAndMobileTabsWithoutLosingCallbacks()=withModern{activity->
        val binding=ViewGameMenuBinding.inflate(activity.layoutInflater)
        var record=0;var close=0
        binding.gameRecordToggle.setOnClickListener{record++}
        PrismGameMenu.install(binding,{close++},{})
        RecordingQualityControl.attach(activity,binding.gameRecordToggle)
        val root=binding.root as ViewGroup
        val width=PrismGameMenu.drawerWidth(activity,720,true)
        assertTrue(width in 440..560)
        // The real DrawerLayout owns its child width. Put the same menu in a fixed-size
        // host too, rather than manually narrowing a MATCH_PARENT Activity content view
        // that is immediately expanded by the next framework traversal during a click.
        val host=FrameLayout(activity)
        host.addView(root,FrameLayout.LayoutParams(width,360))
        activity.setContentView(host)
        fun measureDrawer(w:Int,h:Int){
            root.layoutParams=FrameLayout.LayoutParams(w,h)
            measure(host,w,h)
            measure(root,w,h)
        }
        measureDrawer(width,360)
        fun tab(name:String)=find(root){it is Button&&it.contentDescription==name} as Button
        val general=tab("Общие");val video=tab("Видео");val control=tab("Управление")
        val gyro=tab("Гироскоп");val hotbar=tab("Хотбар");val overlay=tab("Оверлей")
        assertEquals(rect(root,general).left,rect(root,video).left)
        assertTrue(rect(root,general).bottom<=rect(root,video).top)
        tap(root,video);measureDrawer(width,360)
        assertTrue(video.isSelected);assertFalse(general.isSelected)
        assertTrue(binding.gameRecordToggle.isShown)
        assertTrue(rect(root,video).right<rect(root,binding.gameRecordToggle).left)
        assertTrue(binding.gameRecordToggle.performClick());assertEquals(1,record)
        capture(root,"prism-modern-game-video-land-ru.png")
        tap(root,control);measureDrawer(width,360)
        assertTrue(binding.disableGestures.isShown)
        tap(root,gyro);measureDrawer(width,360)
        assertTrue(binding.enableGyro.isShown)
        // Actual same view is remeasured at a narrow width, preserving selected page/callbacks.
        measureDrawer(336,640)
        assertTrue(gyro.isSelected);assertTrue(binding.enableGyro.isShown)
        assertEquals(rect(root,general).top,rect(root,video).top)
        assertTrue(rect(root,general).right<=rect(root,video).left)
        capture(root,"prism-modern-game-reflow-port-ru.png")
        tap(root,hotbar);measureDrawer(336,640)
        assertTrue("Hotbar tab must receive coordinate tap after reflow",hotbar.isSelected)
        assertTrue("Actual hotbar controls must be visible after selection",binding.hotbarType.isShown)
        tap(root,overlay);measureDrawer(336,640)
        assertTrue(binding.openFpsInfo.isShown)
        capture(root,"prism-modern-game-overlay-port-ru.png")
        tap(root,find(root){it.contentDescription=="Закрыть настройки"}!!)
        assertEquals(1,close)
        assertTrue(PrismAppearance.previewForTest(activity,PrismAppearance.Mode.CLASSIC))
        assertEquals(PrismGameMenu.drawerWidth(720,true),PrismGameMenu.drawerWidth(activity,720,true))
    }

    @Test fun modernControlEditorAndMemoryPanelRetainOriginalCommandsAndGearGeometry()=withModern{activity->
        val b=ViewControlMenuBinding.inflate(activity.layoutInflater)
        var add=0;b.addButton.setOnClickListener{add++}
        PrismGameMenu.installControlEditor(b,{})
        activity.setContentView(b.root)
        measure(b.root,336,560)
        assertTrue(b.addButton.performClick());assertEquals(1,add)
        assertSame(b.saveAndExit,b.root.findViewById<View>(R.id.save_and_exit))
        assertSame(b.snapping,b.root.findViewById<View>(R.id.snapping))
        capture(b.root,"prism-modern-control-editor-ru.png")
        val warning=PrismGameDialogs.memoryContent(DesktopUi(activity),2048,4096,false)
        activity.setContentView(warning)
        measure(warning,420,310)
        capture(warning,"prism-modern-memory-ru.png")
        val gear=activity.layoutInflater.inflate(R.layout.view_game_menu_window,FrameLayout(activity),false)
        GameOverlayControl.applyAppearance(gear,GameOverlayControl.Appearance("gear",32,100))
        assertNull(gear.background);assertNull(gear.foreground)
        assertTrue(gear.minimumWidth>=48);assertTrue(gear.minimumHeight>=48)
        assertEquals(32,gear.findViewById<View>(R.id.settings_button).layoutParams.width)
    }

    @Test fun modernKeyboardSelectionStillSendsRealKeyIndexAndUsesSelectedBackground()=withModern{activity->
        val old=Tools.currentDisplayMetrics
        Tools.currentDisplayMetrics=activity.resources.displayMetrics
        try{
            var sent:List<Int>?=null
            val dialog=KeyboardDialog(activity).setShowSpecialButtons(false)
                .setOnMultiKeycodeSelectListener{sent=it.toList()}
            dialog.show();shadowOf(Looper.getMainLooper()).idle()
            try {
                val key=dialog.findViewById<Button>(R.id.keyboard_a)!!
                assertTrue(key.tag is Int)
                assertTrue(key.performClick());assertTrue(key.isSelected)
                val bg=key.background as StateListDrawable
                assertEquals(DesktopUi.NOVA_SELECTED,(bg.current as GradientDrawable).color!!.defaultColor)
                dialog.findViewById<View>(R.id.send)!!.performClick()
                assertEquals(listOf(key.tag as Int),sent)
                assertFalse(dialog.isShowing)
            }finally{dialog.dismiss()}
        }finally{Tools.currentDisplayMetrics=old}
    }
}
