package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Activity
import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.graphics.Bitmap
import android.graphics.Canvas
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="ru-w960dp-h435dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismNextHomeTest{
    private fun find(view:View,predicate:(View)->Boolean):View?{
        if(predicate(view))return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),predicate)?.let{return it}
        return null
    }
    private fun measure(v:View,w:Int,h:Int){
        v.layoutParams=v.layoutParams.apply{width=w;height=h}
        repeat(3){
            v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
            v.layout(0,0,w,h);shadowOf(Looper.getMainLooper()).idle()
        }
        v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));v.layout(0,0,w,h)
    }
    @Test fun optionsPersistAndOtherModesDoNotInheritNextStyle(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val mode=PrismAppearance.get(app);val old=PrismNextPreferences.get(app)
        try{
            val next=old.copy(accent=PrismNextPreferences.Accent.MINT,backdrop=PrismNextPreferences.Backdrop.SLATE,navigation=PrismNextPreferences.Navigation.ICONS,transparency=30,imageDim=80,compact=true,motion=false)
            assertTrue(PrismNextPreferences.save(app,next));assertEquals(next,PrismNextPreferences.get(app))
            assertTrue(PrismAppearance.previewForTest(app,PrismAppearance.Mode.NEXT))
            val ui=DesktopUi(app);assertTrue(ui.modern);assertTrue(ui.next)
            assertEquals(next.accent.color,ui.accent)
            assertEquals(next.backdrop.color,ui.canvas)
            val bmp=Bitmap.createBitmap(100,40,Bitmap.Config.ARGB_8888)
            val background=ui.commandBox(true);background.state=intArrayOf(android.R.attr.state_enabled);background.setBounds(0,0,100,40);background.draw(Canvas(bmp))
            assertEquals(next.accent.color,bmp.getPixel(50,20));bmp.recycle()
            assertTrue(PrismAppearance.previewForTest(app,PrismAppearance.Mode.NOVA))
            assertFalse(DesktopUi(app).next);assertEquals(DesktopUi.NOVA_ACCENT,DesktopUi(app).accent)
            assertTrue(PrismAppearance.previewForTest(app,PrismAppearance.Mode.CLASSIC));assertFalse(DesktopUi(app).modern)
        }finally{PrismNextPreferences.save(app,old);PrismAppearance.previewForTest(app,mode)}
    }
    @Test fun dashboardAndInstancesRemainReachableAcrossScreenSizes(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val mode=PrismAppearance.get(app);val settings=PrismNextPreferences.get(app)
        val ctl=Robolectric.buildActivity(Activity::class.java);val host=ctl.get();host.setTheme(R.style.AppTheme)
        try{
            assertTrue(PrismAppearance.previewForTest(app,PrismAppearance.Mode.NEXT))
            assertTrue(PrismNextPreferences.save(app,PrismNextPreferences.Options(covers=false,motion=false)))
            ctl.create().start().resume().visible()
            val calls=mutableListOf<String>()
            val home=PrismHomeView(host,object:PrismHomeView.Listener{
                override fun action(id:String){calls+=id}
                override fun select(id:String){calls+="select:$id"}
                override fun contextEdit(id:String){calls+="context:$id"}
            })
            home.setPresentation(HomePresentation.Options(HomePresentation.Mode.GRID))
            home.update(listOf(PrismHomeView.Instance("one","Vanilla 26.4.1","",host.getDrawable(R.drawable.dc_instance_stone))),"one","Player")
            host.setContentView(home)
            measure(home,960,435)
            val monitor=find(home){it is PrismNextMonitor}!!
            val skin=find(home){it is PrismNextSkinPreview}!!
            assertTrue(monitor.isShown);assertTrue(skin.isShown)
            val tile=find(home){it.contentDescription=="Vanilla 26.4.1"}!!
            assertTrue(tile.performClick());assertEquals("select:one",calls.last())
            measure(home,360,720)
            assertFalse(monitor.isShown)
            val toggle=find(home){it.contentDescription=="Мониторинг"}!!
            assertTrue(toggle.performClick());measure(home,360,720);assertTrue(monitor.isShown)
            val open=find(home){it.contentDescription=="Открыть студию скинов"}!!
            assertTrue(open.performClick());assertEquals("next_skin",calls.last())
            assertTrue(toggle.performClick());measure(home,360,720);assertFalse(monitor.isShown)
            assertTrue(find(home){it.contentDescription=="Vanilla 26.4.1"}!!.isShown)
            assertTrue(home.menuAnchor("add").performClick());assertEquals("add",calls.last())
        }finally{ctl.pause().stop().destroy();PrismNextPreferences.save(app,settings);PrismAppearance.previewForTest(app,mode)}
    }
}
