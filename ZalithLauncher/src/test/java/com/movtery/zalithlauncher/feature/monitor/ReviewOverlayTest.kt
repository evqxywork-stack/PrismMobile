package com.movtery.zalithlauncher.feature.monitor

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.recording.GameVideoRecorder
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
class ReviewOverlayTest {
    private fun find(view:View,label:String):Button?{
        if(view is Button&&view.text==label)return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),label)?.let{return it}
        return null
    }
    @Test fun actualCoordinatesRouteExclusiveReviewCommandsAndPreservePassThrough(){
        val ctl=Robolectric.buildActivity(AppCompatActivity::class.java)
        val a=ctl.get();a.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        try {
            val monitor=GameMonitorView(a)
            a.setContentView(monitor)
            var rec=0;var replay=0;var save=0
            monitor.bindMediaActions({rec++},{replay++},{save++})
            monitor.setMediaAvailable(true)
            // Deterministic test fixtures; production metrics are sampled, not synthesized.
            val metrics=FrameTelemetry.Metrics(FrameTelemetry.Source.UNAVAILABLE,null,null,emptyList())
            val stats=GameMonitorStats.Values()
            val defaults=GameMonitorSettings.Options(true,true,true,true,500)
            monitor.update(metrics,stats,defaults)
            assertFalse(find(monitor,"Запись")!!.isShown)
            monitor.update(metrics,stats,defaults.copy(reviewTools=true))
            fun layout(){
                repeat(3){
                    monitor.measure(View.MeasureSpec.makeMeasureSpec(222,View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.AT_MOST))
                    monitor.layout(0,0,222,monitor.measuredHeight)
                    shadowOf(Looper.getMainLooper()).idle()
                }
            }
            fun tap(button:Button){
                layout()
                val r=Rect();button.getDrawingRect(r);monitor.offsetDescendantRectToMyCoords(button,r)
                assertTrue(r.height()>=48);assertTrue(r.width()>=48)
                for(action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)){
                    val event=MotionEvent.obtain(0,0,action,r.exactCenterX(),r.exactCenterY(),0)
                    try{monitor.dispatchTouchEvent(event)}finally{event.recycle()}
                }
                shadowOf(Looper.getMainLooper()).idle()
            }
            val record=find(monitor,"Запись")!!
            val repeat=find(monitor,"Повтор")!!
            tap(record);assertEquals(1,rec);assertEquals(0,replay)
            tap(repeat);assertEquals(1,replay);assertEquals(0,save)
            monitor.mediaState(GameVideoRecorder.State.IDLE,0,true,false,"")
            assertFalse(record.isEnabled);assertFalse(repeat.isEnabled)
            tap(record);assertEquals(1,rec)
            monitor.mediaState(GameVideoRecorder.State.RECORDING,30,false,false,"1280×720 · 30 FPS")
            assertFalse(record.isEnabled)
            val saveButton=find(monitor,"Сохранить повтор")!!
            tap(saveButton);assertEquals(1,save)
            monitor.mediaState(GameVideoRecorder.State.RECORDING,30,false,true,"")
            assertFalse(saveButton.isEnabled)
            monitor.mediaState(GameVideoRecorder.State.RECORDING,30,false,false,"")
            tap(repeat);assertEquals(2,replay)
            monitor.setMoveInProgress(true)
            assertFalse(repeat.isClickable)
            monitor.setMoveInProgress(false)
            monitor.setMediaAvailable(false)
            assertFalse(saveButton.isShown)
            monitor.setMediaAvailable(true)
            monitor.update(metrics,stats,defaults.copy(reviewTools=true,compact=true))
            assertFalse(record.isShown)
            assertFalse(monitor.isClickable)
            assertTrue(monitor.contentDescription.toString().contains("нет данных"))
            monitor.update(metrics,stats,defaults.copy(reviewTools=true))
            monitor.mediaState(GameVideoRecorder.State.RECORDING,30,false,false,"1280×720 · 30 FPS · AVC")
            layout()
            val dir=System.getProperty("dotcraft.visual.dir")
            if(dir!=null){
                val bitmap=Bitmap.createBitmap(monitor.width,monitor.height,Bitmap.Config.ARGB_8888)
                monitor.draw(Canvas(bitmap))
                File(dir,"prism-review-panel-ru.png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
                bitmap.recycle()
            }
        }finally{ctl.pause().stop().destroy()}
    }
}
