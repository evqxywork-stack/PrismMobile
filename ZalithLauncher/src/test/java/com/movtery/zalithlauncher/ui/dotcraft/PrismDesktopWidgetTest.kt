package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.view.ContextThemeWrapper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="ru-w960dp-h435dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismDesktopWidgetTest {
    @org.junit.Before fun classicFixture(){
        assertTrue(PrismAppearance.previewForTest(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>(),PrismAppearance.Mode.CLASSIC))
    }

    private val ui by lazy{DesktopUi(ContextThemeWrapper(ApplicationProvider.getApplicationContext<Application>(),R.style.AppTheme))}
    private fun pixel(drawable:Drawable,x:Int,y:Int):Int{
        val bitmap=Bitmap.createBitmap(100,40,Bitmap.Config.ARGB_8888)
        drawable.setBounds(0,0,100,40)
        drawable.draw(Canvas(bitmap))
        return bitmap.getPixel(x,y)
    }
    @Test fun primaryCommandIsNeutralAndPressedStateIsVisible(){
        val regular=ui.commandBox(false)
        val primary=ui.commandBox(true)
        val enabled=intArrayOf(android.R.attr.state_enabled)
        regular.state=enabled
        primary.state=enabled
        assertEquals(DesktopUi.HEADER,pixel(regular,50,20))
        assertEquals(DesktopUi.HEADER,pixel(primary,50,20))
        primary.state=intArrayOf(android.R.attr.state_enabled,android.R.attr.state_pressed)
        assertEquals(DesktopUi.SELECT,pixel(primary,50,20))
        primary.state=intArrayOf()
        assertEquals(DesktopUi.TABLE,pixel(primary,50,20))
    }
    @Test fun activeTabHasAnAccentLineInsteadOfAColoredCard(){
        assertEquals(DesktopUi.HEADER,pixel(ui.tabBox(true),50,15))
        assertEquals(DesktopUi.BLUE,pixel(ui.tabBox(true),50,39))
        assertEquals(DesktopUi.SETTINGS_TAB,pixel(ui.tabBox(false),50,15))
    }
    @Test fun wrappingCommandsStayReachableInNarrowGroups(){
        val root=ui.col()
        val group=ui.group(root,"Настройки")
        var count=0
        val short=ui.addButton(group,"Проверить"){count++}
        val long=ui.addButton(group,"Использовать выбранный файл как канал обновлений"){count++}
        val spec=View.MeasureSpec.makeMeasureSpec(280,View.MeasureSpec.EXACTLY)
        root.measure(spec,View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
        root.layout(0,0,280,root.measuredHeight)
        assertTrue(short.width<group.width)
        assertTrue(long.width<=group.width)
        assertTrue(long.layout.lineCount in 1..3)
        for(i in 0 until long.layout.lineCount) assertEquals(0,long.layout.getEllipsisCount(i))
        assertTrue(short.performClick())
        assertTrue(long.performClick())
        assertEquals(2,count)
    }
    @Test fun adjacentChoiceRowsReceiveTheirOwnTouchAtLargeFontScale(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val c=android.content.res.Configuration(app.resources.configuration).apply{
            fontScale=1.3f;screenWidthDp=720;screenHeightDp=360
            orientation=android.content.res.Configuration.ORIENTATION_LANDSCAPE
        }
        val controller=org.robolectric.Robolectric.buildActivity(androidx.fragment.app.FragmentActivity::class.java)
        val activity=controller.get();activity.setTheme(R.style.AppTheme)
        controller.create().start().resume().visible()
        val larger=DesktopUi(ContextThemeWrapper(activity.createConfigurationContext(c),R.style.AppTheme))
        val root=larger.col()
        activity.setContentView(root)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(root.isAttachedToWindow)
        var selected=0
        larger.choiceRow(root,"Системный Vulkan","Системный драйвер для Minecraft",true){selected=1}
        larger.choiceRow(root,"Встроенный Turnip","Ручной выбор драйвера",false){selected=2}
        val spec=View.MeasureSpec.makeMeasureSpec(300,View.MeasureSpec.EXACTLY)
        root.measure(spec,View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
        root.layout(0,0,300,root.measuredHeight)
        assertTrue(root.getChildAt(0).height>=larger.dp(44))
        assertTrue(root.getChildAt(1).height>=larger.dp(44))
        fun tap(y:Float){
            val now=android.os.SystemClock.uptimeMillis()
            for(action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)){
                val e=android.view.MotionEvent.obtain(now,now,action,100f,y,0)
                try{assertTrue(root.dispatchTouchEvent(e))}finally{e.recycle()}
            }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        tap(root.getChildAt(0).bottom-2f);assertEquals(1,selected)
        tap(root.getChildAt(1).top+2f);assertEquals(2,selected)
        controller.pause().stop().destroy()
    }
}
