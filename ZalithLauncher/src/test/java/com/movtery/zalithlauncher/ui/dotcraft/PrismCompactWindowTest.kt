package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w360dp-h720dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismCompactWindowTest {
    @org.junit.Before fun classicFixture(){
        assertTrue(PrismAppearance.previewForTest(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>(),PrismAppearance.Mode.CLASSIC))
    }

    @Test fun actionsReflowWithoutLosingCallbacksAndRestoreWide(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val ctx=ContextThemeWrapper(app,R.style.AppTheme)
        val root=PrismWindow(ctx,"Prism Mobile",true,true){}
        root.nav("Версия",R.drawable.dc_prism_minecraft,true){}
        var clicked=0
        repeat(5){i->root.action("Действие ${i+1}"){clicked=i+1}}
        root.bottom({},listOf("Играть" to {}, "Остановить" to {}, "Закрыть" to {}))
        val table=PrismTable(ctx,listOf("Название","Версия"),listOf(4f,1f))
        table.setRows(listOf(PrismTable.Row(listOf("Minecraft","26.3"))))
        root.useView(table)
        fun measure(w:Int,h:Int){
            repeat(3){root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));root.layout(0,0,w,h);shadowOf(Looper.getMainLooper()).idle()}
        }
        measure(360,720)
        assertTrue(root.actions.parent is HorizontalScrollView)
        assertEquals(LinearLayout.HORIZONTAL,root.actions.orientation)
        assertTrue("table should have almost the full screen width",table.width>270)
        assertTrue(root.actions.getChildAt(4).performClick());assertEquals(5,clicked)
        assertTrue(root.footer.parent is HorizontalScrollView)
        measure(960,435)
        assertTrue(root.actions.parent is ScrollView)
        assertEquals(LinearLayout.VERTICAL,root.actions.orientation)
        assertEquals(-1,root.actions.getChildAt(0).layoutParams.width)
        assertTrue(root.actions.getChildAt(0).performClick());assertEquals(1,clicked)
    }
}
