package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Looper
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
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
class PrismModernHomeTest {
    private fun find(view:View,desc:String):View?{
        if(view.contentDescription==desc&&view.visibility==View.VISIBLE)return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),desc)?.let{return it}
        return null
    }
    private fun measure(home:PrismHomeView,w:Int,h:Int){
        val ws=View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY);val hs=View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY)
        // Keep the requested child dimensions even when the host activity schedules another traversal.
        home.layoutParams=home.layoutParams.apply{width=w;height=h}
        fun exact(){home.measure(ws,hs);home.layout(0,0,w,h)}
        repeat(3){exact();shadowOf(Looper.getMainLooper()).idle()};exact()
    }
    private fun capture(home:PrismHomeView,name:String){
        val b=Bitmap.createBitmap(home.width,home.height,Bitmap.Config.ARGB_8888)
        home.draw(Canvas(b));File(System.getProperty("dotcraft.visual.dir"),name).outputStream().use{assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it))}
        b.recycle()
    }
    /** Real points in the rendered hierarchy, not just performClick on stored callbacks. */
    private fun tap(home:PrismHomeView,target:View,fraction:Float=.5f){
        val rect=Rect(0,0,target.width,target.height);home.offsetDescendantRectToMyCoords(target,rect)
        assertTrue("Unmeasured or clipped target: $rect",rect.width()>0&&rect.height()>0&&rect.left>=0&&rect.top>=0&&rect.right<=home.width&&rect.bottom<=home.height)
        val x=rect.left+rect.width()*fraction;val y=rect.exactCenterY();val t=SystemClock.uptimeMillis()
        for(action in intArrayOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)){
            val event=MotionEvent.obtain(t,t,action,x,y,0)
            try{assertTrue("Touch action $action at ($x,$y) handled",home.dispatchTouchEvent(event))}finally{event.recycle()}
        }
        shadowOf(Looper.getMainLooper()).idle()
    }
    @Test fun modernSidebarListSearchAndActionsWorkAcrossLandscapePortrait(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val oldAppearance=PrismAppearance.get(app)
        assertTrue(PrismAppearance.previewForTest(app,PrismAppearance.Mode.NOVA))
        val ctl=Robolectric.buildActivity(Activity::class.java)
        val host=ctl.get();host.setTheme(R.style.AppTheme);ctl.create().start().resume().visible()
        try{
            val context=ContextThemeWrapper(host,R.style.AppTheme)
            val actions=mutableListOf<String>();val selections=mutableListOf<String>()
            val home=PrismHomeView(context,object:PrismHomeView.Listener{
                override fun action(id:String){actions.add(id)}
                override fun select(id:String){selections.add(id)}
                override fun contextEdit(id:String){actions.add("context:$id")}
            })
            val items=listOf(
                PrismHomeView.Instance("fabric","Fabric 1.21.11","",context.getDrawable(R.drawable.dc_instance_diamond),false,"Minecraft 1.21.11 · Fabric",true,7300,1),
                PrismHomeView.Instance("forge","Forge 1.20.1","",context.getDrawable(R.drawable.dc_instance_tnt),false,"Minecraft 1.20.1 · Forge",false,0,2),
                PrismHomeView.Instance("vanilla","Vanilla 26.4.1","Тестовые сборки",context.getDrawable(R.drawable.dc_instance_stone),false,"Minecraft 26.4.1",false,8,3),
                PrismHomeView.Instance("snapshot","Snapshot 26.3","Тестовые сборки",context.getDrawable(R.drawable.dc_instance_dirt),false,"Minecraft 26.3",true,0,4)
            )
            home.setPresentation(HomePresentation.Options(HomePresentation.Mode.LIST))
            home.update(items,"fabric","Player",7400)
            host.setContentView(home);shadowOf(Looper.getMainLooper()).idle()
            assertTrue("Actual tap targets must be attached",home.isAttachedToWindow)
            measure(home,960,435);capture(home,"prism-modern-home-ru-landscape.png");assertNull(find(home,"Background cat"));assertNull(find(home,"Другие новости"))
            tap(home,home.menuAnchor("add"));assertEquals("add",actions.last())
            tap(home,home.menuAnchor("settings"));assertEquals("settings",actions.last())
            tap(home,home.menuAnchor("catalog"));assertEquals("catalog",actions.last())
            assertNull(find(home,"Изменить обложку"))
            assertNotNull(find(home,"Играть: Forge 1.20.1"))
            tap(home,home.menuAnchor("accounts"));assertEquals("accounts",actions.last())
            tap(home,home.menuAnchor("view"));assertEquals("view",actions.last())
            tap(home,find(home,"Fabric 1.21.11")!!,.12f);assertEquals("fabric",selections.last())
            tap(home,find(home,"Играть: Fabric 1.21.11")!!);assertEquals("launch",actions.last())
            tap(home,find(home,"Действия: Fabric 1.21.11")!!);assertEquals("context:fabric",actions.last())
            tap(home,home.menuAnchor("instance_more"));assertEquals("context:fabric",actions.last())
            assertSame(home.menuAnchor("instance_more"),home.menuAnchor("launch_options"));assertSame(home.menuAnchor("instance_more"),home.menuAnchor("export_options"))
            tap(home,find(home,"Играть: Forge 1.20.1")!!);assertEquals("launch",actions.last());assertEquals("forge",selections.last())
            val search=find(home,"Поиск сборок…") as EditText
            search.setText("Forge");measure(home,960,435)
            assertNull(find(home,"Fabric 1.21.11"));assertNotNull(find(home,"Forge 1.20.1"))
            tap(home,find(home,"Очистить поиск")!!);measure(home,960,435);assertNotNull(find(home,"Fabric 1.21.11"))
            home.setPresentation(HomePresentation.Options(HomePresentation.Mode.LIST,favoritesOnly=true));measure(home,960,435)
            assertNull(find(home,"Forge 1.20.1"));assertNotNull(find(home,"Fabric 1.21.11"))
            home.setPresentation(HomePresentation.Options(HomePresentation.Mode.LIST));measure(home,360,720)
            capture(home,"prism-modern-home-ru-portrait.png")
            tap(home,home.menuAnchor("help"));assertEquals("help",actions.last())
            tap(home,home.menuAnchor("more_tools"));assertEquals("more_tools",actions.last())
            tap(home,home.menuAnchor("launch"));assertEquals("launch",actions.last())
            home.setPresentation(HomePresentation.Options(HomePresentation.Mode.GRID));measure(home,960,435)
            capture(home,"prism-modern-home-ru-grid.png")
            tap(home,find(home,"Fabric 1.21.11")!!);assertEquals("fabric",selections.last())
            home.setBusy(true);measure(home,960,435);assertFalse(home.menuAnchor("launch").isEnabled)
        }finally{ctl.pause().stop().destroy();assertTrue(PrismAppearance.previewForTest(app,oldAppearance))}
    }
}
