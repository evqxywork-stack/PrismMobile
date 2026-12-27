package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.graphics.GraphicsCheck
import com.movtery.zalithlauncher.feature.monitor.BenchmarkRun
import com.movtery.zalithlauncher.feature.monitor.BenchmarkRecordStore
import com.movtery.zalithlauncher.feature.monitor.FrameTelemetry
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
@Config(sdk=[34],application=Application::class,qualifiers="ru-w960dp-h435dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GraphicsCheckDialogTest {
    private fun views(v:View):List<View> = listOf(v)+if(v is ViewGroup)(0 until v.childCount).flatMap{views(v.getChildAt(it))}else emptyList()
    private fun click(view:View,label:String){
        val b=views(view).filterIsInstance<Button>().first{it.text.toString()==label}
        assertTrue(b.performClick())
        shadowOf(Looper.getMainLooper()).idle()
    }
    private fun capture(view:View,name:String){
        val width=540;val height=375
        view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY))
        view.layout(0,0,width,height)
        System.getProperty("dotcraft.visual.dir")?.let{dir->
            val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File(dir,name).outputStream().use{assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))}
        }
    }
    @Test fun realDialogShowsUnknownWithoutRunAndStoresExplicitObservation(){
        val ctl=Robolectric.buildActivity(Activity::class.java)
        val activity=ctl.get();activity.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        val d=GraphicsCheck.Device("Fixture device",34,"arm64-v8a",(1 shl 22) or (2 shl 12),true,"3.2",null,
            listOf("Native Vulkan (26.2+) / Zink fallback"),listOf("System Vulkan"),true)
        val p=GraphicsCheck.Profile("26.3",true,"LWJGL 3.4.3 / SDL3",true,true,25,true,false,
            "Native Vulkan","System Vulkan",true,"default",false,null)
        val r=GraphicsCheck.Run(1234L,"a".repeat(64),"VULKAN","Vulkan Zink","Android system","VULKAN",
            "Internal-25",true,listOf("VK_ERROR_DEVICE_LOST"),1)
        var fixture=GraphicsCheck.Check(d,p,null,GraphicsCheck.Verdict.UNKNOWN)
        val opened=GraphicsCheckDialog.show(activity,null,{fixture},{it.run()})
        try{
            shadowOf(Looper.getMainLooper()).idle()
            val root=opened.window!!.decorView
            fun text()=views(root).filterIsInstance<TextView>().joinToString("\n"){it.text.toString()}
            assertTrue(text().contains("Возможности устройства"))
            assertTrue(text().contains("Неизвестно / недоступно"))
            capture(root,"prism-graphics-compatibility-ru.png")
            click(root,"Последний запуск")
            assertTrue(text().contains("Нет подходящего заголовка"))
            assertFalse(text().contains("Блоки и мир видны"))
            val benchmark=BenchmarkRecordStore.Record(1234L,BenchmarkRun.Result(FrameTelemetry.Source.TEXTURE,3600,3599,60.0,16.7,21.0,
                BenchmarkRun.Context("Vulkan Zink","Android system","VULKAN",1920,1080,"off")))
            fixture=fixture.copy(run=r,benchmark=benchmark)
            opened.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(text().contains("VK_ERROR_DEVICE_LOST"))
            assertTrue(text().contains("Обновления TextureView (оценка)"))
            assertTrue(text().contains("60.00"))
            click(root,"Блоки и мир видны")
            assertEquals(GraphicsCheck.Verdict.VISIBLE,GraphicsCheck.verdict(activity,r))
            assertTrue(text().contains("✓ Блоки и мир видны"))
            capture(root,"prism-graphics-run-ru.png")
            click(root,"Тестовая сборка")
            assertTrue(text().contains("Создать тест: 26.3"))
            assertTrue(text().contains("Создать тест: 26.4.1"))
            capture(root,"prism-graphics-test-ru.png")
            assertNull(shadowOf(activity).nextStartedActivity)
        }finally{
            GraphicsCheck.setVerdict(activity,r,GraphicsCheck.Verdict.UNKNOWN)
            opened.dismiss();ctl.pause().stop().destroy()
        }
    }
}
