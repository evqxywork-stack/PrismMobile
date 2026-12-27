package com.movtery.zalithlauncher.feature.monitor

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.MotionEvent
import android.widget.SeekBar
import android.widget.TextView
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.databinding.ViewGameMenuBinding
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.ui.dotcraft.PrismGameMenu
import com.movtery.zalithlauncher.utils.path.PathManager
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
@Config(sdk=[34], application=Application::class, qualifiers="ru-w800dp-h400dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GameMonitorEntryTest {
    private fun find(view:View,predicate:(View)->Boolean):View?{
        if(predicate(view))return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),predicate)?.let{return it}
        return null
    }
    private fun render(name:String,view:View,w:Int,h:Int){
        repeat(3){view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));view.layout(0,0,w,h);shadowOf(Looper.getMainLooper()).idle()}
        val dir=System.getProperty("dotcraft.visual.dir")?:return
        val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b));File(dir,name).outputStream().use{assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it))}
    }
    @Test fun realGameDrawerToggleCreatesMonitorAndPersistsSettings(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app);Settings.refreshSettings()
        GameMonitorSettings.enabled.put(false).save()
        GameMonitorSettings.scale.reset();GameMonitorSettings.compact.reset();GameMonitorSettings.opacity.reset();GameMonitorSettings.positionX.reset();GameMonitorSettings.positionY.reset()
        GameMonitorSettings.graph.put(true).save()
        GameMonitorSettings.memory.put(false).save()
        GameMonitorSettings.temperature.put(false).save()
        val ctl=Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity=ctl.get();activity.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        val overlayHost=FrameLayout(activity)
        val controller=GameMonitorController(activity,overlayHost)
        controller.resume()
        val monitor=overlayHost.getChildAt(0) as GameMonitorView
        assertEquals(View.GONE,monitor.visibility)
        val binding=ViewGameMenuBinding.inflate(activity.layoutInflater)
        PrismGameMenu.install(binding,{}, {}, {controller.refresh()}, {controller.beginMove()})
        activity.setContentView(binding.root)
        try{
            val tab=find(binding.root){it is Button&&it.contentDescription=="Оверлей"}!!
            tab.performClick();shadowOf(Looper.getMainLooper()).idle()
            val check=find(binding.root){it is CheckBox&&it.contentDescription=="Performance monitor enabled"} as CheckBox
            assertFalse(check.isChecked)
            check.performClick();shadowOf(Looper.getMainLooper()).idle();Settings.refreshSettings()
            assertTrue(GameMonitorSettings.enabled.getValue())
            assertEquals(View.VISIBLE,monitor.visibility)
            assertFalse(monitor.isClickable)
            assertTrue(monitor.contentDescription.toString().contains("нет данных"))
            fun layoutOverlay(){
                overlayHost.measure(View.MeasureSpec.makeMeasureSpec(800,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY))
                overlayHost.layout(0,0,800,400)
                shadowOf(Looper.getMainLooper()).idle()
            }
            layoutOverlay()
            val normalWidth=monitor.width
            val normalText=(monitor.getChildAt(1) as TextView).textSize
            val scale=find(binding.root){it is SeekBar&&it.contentDescription=="Размер монитора"} as SeekBar
            scale.progress=0
            layoutOverlay()
            assertEquals(50,GameMonitorSettings.options().scalePercent)
            assertEquals(normalWidth/2,monitor.width)
            assertEquals(normalText/2,(monitor.getChildAt(1) as TextView).textSize,0.1f)
            assertTrue(monitor.translationX>0)
            render("prism-monitor-size-50-ru.png",monitor,monitor.width,monitor.height)
            scale.progress=10
            layoutOverlay()
            assertEquals(150,GameMonitorSettings.options().scalePercent)
            assertEquals(normalWidth*3/2,monitor.width)
            render("prism-monitor-size-150-ru.png",monitor,monitor.width,monitor.height)
            val transparency=find(binding.root){it is SeekBar&&it.contentDescription=="Непрозрачность монитора"} as SeekBar
            transparency.progress=4
            assertEquals(0.4f,monitor.alpha,0.001f)
            val compact=find(binding.root){it is CheckBox&&it.contentDescription=="Compact FPS monitor"} as CheckBox
            compact.performClick();shadowOf(Looper.getMainLooper()).idle();layoutOverlay()
            assertTrue(GameMonitorSettings.options().compact)
            assertEquals(View.GONE,monitor.getChildAt(0).visibility)
            assertEquals(View.GONE,monitor.getChildAt(3).visibility)
            assertTrue(monitor.width<normalWidth)
            render("prism-monitor-compact-ru.png",monitor,monitor.width,monitor.height)
            val move=find(binding.root){it is Button&&it.text=="Переместить монитор"}!!
            val before=monitor.translationX
            move.performClick()
            assertTrue(monitor.isClickable)
            fun drag(action:Int,x:Float,y:Float){
                val event=MotionEvent.obtain(0L,0L,action,x,y,0)
                try{assertTrue(monitor.dispatchTouchEvent(event))}finally{event.recycle()}
            }
            drag(MotionEvent.ACTION_DOWN,10f,10f)
            drag(MotionEvent.ACTION_MOVE,-90f,60f)
            drag(MotionEvent.ACTION_UP,-90f,60f)
            assertFalse(monitor.isClickable)
            assertTrue(monitor.translationX<before)
            Settings.refreshSettings()
            assertEquals(150,GameMonitorSettings.options().scalePercent)
            assertTrue(GameMonitorSettings.options().x<1000)
            assertTrue(GameMonitorSettings.options().y>0)
            assertEquals(40,GameMonitorSettings.options().opacityPercent)
            controller.pause()
            assertEquals(View.GONE,monitor.visibility)
            controller.resume();shadowOf(Looper.getMainLooper()).idle()
            assertEquals(View.VISIBLE,monitor.visibility)
            check.performClick();shadowOf(Looper.getMainLooper()).idle()
            assertFalse(GameMonitorSettings.enabled.getValue())
            assertEquals(View.GONE,monitor.visibility)
        }finally{
            controller.destroy()
            GameMonitorSettings.enabled.put(false).save()
            GameMonitorSettings.scale.reset();GameMonitorSettings.compact.reset();GameMonitorSettings.opacity.reset();GameMonitorSettings.positionX.reset();GameMonitorSettings.positionY.reset()
            GameMonitorSettings.memory.put(true).save()
            GameMonitorSettings.temperature.put(true).save()
            ctl.pause().stop().destroy()
        }
    }

    @Test fun actualOverlayViewDrawsMeasuredGraphAndLabelsTemperatureSource(){
        val ctl=Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity=ctl.get();activity.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        try{
            val monitor=GameMonitorView(activity)
            // Deterministic test fixture; runtime never generates these measurements.
            monitor.update(FrameTelemetry.Metrics(FrameTelemetry.Source.SWAP,59.7,16.9,
                List(96){ i-> if(i%17==0)48.0 else 16.0+(i%6)*.8}),
                GameMonitorStats.Values(2140,3024,8192,37.4,1),
                GameMonitorSettings.Options(true,true,true,true,500))
            val text=monitor.contentDescription.toString()
            assertTrue(text.contains("60 FPS"));assertTrue(text.contains("37.4 °C"))
            assertTrue(text.contains("Батарея"));assertTrue(text.contains("PSS"))
            assertFalse(text.contains("CPU"));assertFalse(text.contains("GPU"))
            render("prism-game-monitor-demo-ru.png",monitor,222,184)
            monitor.update(FrameTelemetry.Metrics(FrameTelemetry.Source.UNAVAILABLE,null,null,emptyList()),
                GameMonitorStats.Values(),GameMonitorSettings.Options(true,true,true,true,500))
            assertTrue(monitor.contentDescription.toString().contains("нет данных"))
            assertFalse(monitor.contentDescription.toString().contains("0 FPS"))
            render("prism-game-monitor-unavailable-ru.png",monitor,222,184)
        }finally{ctl.pause().stop().destroy()}
    }
}
