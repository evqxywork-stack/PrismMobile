package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.databinding.ViewControlMenuBinding
import com.movtery.zalithlauncher.databinding.ViewGameMenuBinding
import com.movtery.zalithlauncher.feature.recording.RecordingRateControl
import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.utils.path.PathManager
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
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w800dp-h400dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismGameMenuTest {
    @org.junit.Before fun classicFixture(){
        assertTrue(PrismAppearance.previewForTest(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>(),PrismAppearance.Mode.CLASSIC))
    }

    private fun host():org.robolectric.android.controller.ActivityController<AppCompatActivity>{
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app)
        Settings.refreshSettings()
        val ctl=Robolectric.buildActivity(AppCompatActivity::class.java)
        ctl.get().setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        ContextExecutor.setActivity(ctl.get())
        return ctl
    }
    private fun find(view:View,predicate:(View)->Boolean):View?{
        if(predicate(view))return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),predicate)?.let{return it}
        return null
    }
    private fun measure(view:View,w:Int,h:Int){
        repeat(3){view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));view.layout(0,0,w,h);shadowOf(Looper.getMainLooper()).idle()}
    }
    private fun render(name:String,view:View,w:Int,h:Int){
        measure(view,w,h)
        val dir=System.getProperty("dotcraft.visual.dir")?:return
        val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b))
        File(dir,name).outputStream().use{assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it))}
    }
    private fun page(root:View,label:String) {
        val tab=find(root){it is Button&&it.contentDescription==label} ?: error("Missing real tab $label")
        assertTrue(tab.performClick());shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun realBoundMenuKeepsListenersAndRecordingRateAndRendersAllPages(){
        val ctl=host();val activity=ctl.get();val binding=ViewGameMenuBinding.inflate(activity.layoutInflater)
        var recordClicked=false;var originalLogClicked=false;var closeClicked=false
        binding.gameRecordToggle.setOnClickListener{recordClicked=true}
        binding.logOutput.setOnClickListener{originalLogClicked=true}
        AllSettings.gameRecordingFps.put(60).save()
        RecordingRateControl.attach(activity,binding.gameRecordFps)
        PrismGameMenu.install(binding,{closeClicked=true}){}
        activity.setContentView(binding.root)
        try{
            render("prism-game-menu-general-ru.png",binding.root,380,360)
            assertTrue(binding.logOutput.isShown);binding.logOutput.performClick();assertTrue(originalLogClicked)
            page(binding.root,"Видео")
            render("prism-game-menu-video-ru.png",binding.root,380,360)
            assertTrue(binding.gameRecordToggle.isShown);binding.gameRecordToggle.performClick();assertTrue(recordClicked)
            binding.gameRecordFps.performClick();shadowOf(Looper.getMainLooper()).idle()
            val dialog=ShadowDialog.getLatestDialog() as AlertDialog
            assertEquals("120 FPS",dialog.listView.adapter.getItem(5).toString())
            dialog.listView.performItemClick(dialog.listView.getChildAt(5),5,dialog.listView.adapter.getItemId(5))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(120,AllSettings.gameRecordingFps.getValue())
            assertEquals("До 120 FPS",binding.gameRecordFps.text.toString())
            page(binding.root,"Управление")
            render("prism-game-menu-controls-ru.png",binding.root,300,360)
            assertTrue(binding.disableGestures.isShown)
            page(binding.root,"Гироскоп");assertTrue(binding.enableGyro.isShown)
            render("prism-game-menu-gyro-ru.png",binding.root,300,360)
            page(binding.root,"Хотбар");assertTrue(binding.hotbarType.isShown)
            render("prism-game-menu-hotbar-ru.png",binding.root,300,360)
            page(binding.root,"Оверлей");assertTrue(binding.openFpsInfo.isShown)
            render("prism-game-menu-overlay-ru.png",binding.root,300,360)
            val close=find(binding.root){it.contentDescription=="Закрыть настройки"}!!
            close.performClick();assertTrue(closeClicked)
            assertTrue(PrismGameMenu.drawerWidth(360,false)<360)
            assertTrue(PrismGameMenu.drawerWidth(800,true)<=420)
        }finally{ctl.pause().stop().destroy()}
    }

    @Test fun actualOverlayControlUpdatesRealFloatingRootAndPersists(){
        val ctl=host();val activity=ctl.get()
        val binding=ViewGameMenuBinding.inflate(activity.layoutInflater)
        val floating=activity.layoutInflater.inflate(R.layout.view_game_menu_window,null)
        GameOverlayControl.save(GameOverlayControl.Appearance("gear",32,100))
        val positionX=41f;val positionY=73f
        floating.translationX=positionX;floating.translationY=positionY
        PrismGameMenu.install(binding,{}){GameOverlayControl.applyAppearance(floating,it)}
        activity.setContentView(binding.root)
        try{
            page(binding.root,"Оверлей")
            measure(binding.root,320,380)
            assertNull(floating.background)
            val prism=find(binding.root){it is Button&&it.text=="Prism"}!!
            prism.performClick();Settings.refreshSettings()
            assertEquals("prism",GameOverlayControl.current().icon)
            assertNotNull("Prism keeps its optional panel",floating.background)
            val size=find(binding.root){it is SeekBar&&it.contentDescription=="Размер значка"} as SeekBar
            val opacity=find(binding.root){it is SeekBar&&it.contentDescription=="Непрозрачность"} as SeekBar
            val bundle=Bundle().apply{putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE,48f)}
            assertTrue(size.performAccessibilityAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id,bundle))
            val alphaBundle=Bundle().apply{putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE,45f)}
            assertTrue(opacity.performAccessibilityAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id,alphaBundle))
            Settings.refreshSettings()
            assertEquals(72,GameOverlayControl.current().sizeDp)
            assertEquals(60,GameOverlayControl.current().opacity)
            assertEquals(72,floating.findViewById<ImageView>(R.id.settings_button).layoutParams.width)
            assertEquals(.6f,floating.alpha,.01f)
            assertEquals(positionX,floating.translationX,.01f);assertEquals(positionY,floating.translationY,.01f)
            assertTrue(floating.minimumWidth>=48);assertTrue(floating.minimumHeight>=48)
            render("prism-game-overlay-customized-ru.png",binding.root,320,380)
            val gear=find(binding.root){it is Button&&it.text=="Шестерня"}!!
            gear.performClick();Settings.refreshSettings()
            assertEquals(GameOverlayControl.Appearance("gear",72,60),GameOverlayControl.current())
            assertNull("Switching to gear removes the old Prism square",floating.background)
            assertNull(floating.foreground)
            assertNull(floating.findViewById<ImageView>(R.id.settings_button).background)
            assertEquals(positionX,floating.translationX,.01f);assertEquals(positionY,floating.translationY,.01f)
            assertEquals(72,floating.findViewById<ImageView>(R.id.settings_button).layoutParams.width)
            assertEquals(.6f,floating.alpha,.01f)
            render("prism-game-overlay-gear-preview-ru.png",binding.root,320,380)
            assertEquals(GameOverlayControl.Appearance("gear",24,15),GameOverlayControl.normalize("bad",1,0))
        }finally{GameOverlayControl.save(GameOverlayControl.Appearance("gear",32,100));ctl.pause().stop().destroy()}
    }

    @Test fun realFloatingGearRendersNothingOutsideGlyphAndKeepsTouchTarget(){
        val ctl=host();val activity=ctl.get()
        val root=activity.layoutInflater.inflate(R.layout.view_game_menu_window,null)
        try{
            var clicked=false
            root.setOnClickListener{clicked=true}
            GameOverlayControl.applyAppearance(root,GameOverlayControl.Appearance("gear",32,100))
            assertNull(root.background)
            assertNull(root.foreground)
            measure(root,48,48)
            assertTrue(root.minimumWidth>=48);assertTrue(root.minimumHeight>=48)
            assertEquals(48,root.width);assertEquals(48,root.height)
            val bitmap=Bitmap.createBitmap(48,48,Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            // The old visible square intersected this ring. A gear glyph must not.
            for((x,y) in listOf(8 to 24,39 to 24,24 to 8,24 to 39,8 to 8,39 to 39)){
                assertEquals("Unexpected non-glyph pixel at $x,$y",0,android.graphics.Color.alpha(bitmap.getPixel(x,y)))
            }
            assertTrue("Gear is actually visible",(0 until 48).any{x->(0 until 48).any{y->android.graphics.Color.alpha(bitmap.getPixel(x,y))>0}})
            assertTrue(root.performClick());assertTrue(clicked)
            render("prism-game-floating-gear-no-outline.png",root,48,48)
            GameOverlayControl.applyAppearance(root,GameOverlayControl.Appearance("prism",32,100))
            assertNotNull(root.background)
            render("prism-game-floating-prism-panel.png",root,48,48)
            GameOverlayControl.applyAppearance(root,GameOverlayControl.Appearance("gear",24,15))
            assertNull(root.background)
            assertEquals(.15f,root.alpha,.01f)
            assertTrue(root.minimumWidth>=48);assertTrue(root.minimumHeight>=48)
            assertEquals(24,root.findViewById<ImageView>(R.id.settings_button).layoutParams.width)
        }finally{ctl.pause().stop().destroy()}
    }

    @Test fun actualControlEditorKeepsActions(){
        val ctl=host();val activity=ctl.get();val b=ViewControlMenuBinding.inflate(activity.layoutInflater)
        var add=false
        b.addButton.setOnClickListener{add=true}
        PrismGameMenu.installControlEditor(b,{})
        activity.setContentView(b.root)
        try{
            render("prism-game-control-editor-ru.png",b.root,320,360)
            b.addButton.performClick();assertTrue(add)
            assertNotNull(b.root.findViewById<View>(R.id.save_and_exit))
            assertNotNull(b.root.findViewById<View>(R.id.snapping))
        }finally{ctl.pause().stop().destroy()}
    }

    @Test fun memoryDialogGatesActualLaunchWorker(){
        val ctl=host();val activity=ctl.get();val pool=Executors.newSingleThreadExecutor()
        try{
            fun decision(accept:Boolean):Boolean{
                val old=ShadowDialog.getLatestDialog()
                val future=pool.submit<Boolean>{PrismGameDialogs.awaitMemory(activity,2048,4096,false)}
                var shown:AlertDialog?=null
                repeat(100){
                    shadowOf(Looper.getMainLooper()).idle()
                    val latest=ShadowDialog.getLatestDialog()
                    if(latest is AlertDialog && latest!==old && latest.isShowing)shown=latest
                    if(shown==null)Thread.sleep(10)
                }
                val dialog=shown?:error("Actual memory warning did not open")
                if(!accept) {
                    val decor=dialog.window!!.decorView
                    decor.measure(View.MeasureSpec.makeMeasureSpec(480,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.AT_MOST))
                    render("prism-game-memory-warning-ru.png",decor,480,decor.measuredHeight)
                }
                assertFalse(future.isDone)
                dialog.getButton(if(accept)AlertDialog.BUTTON_POSITIVE else AlertDialog.BUTTON_NEGATIVE).performClick()
                shadowOf(Looper.getMainLooper()).idle()
                return future.get(5,TimeUnit.SECONDS)
            }
            assertFalse(decision(false))
            assertTrue(decision(true))
        }finally{pool.shutdownNow();ctl.pause().stop().destroy()}
    }
}
