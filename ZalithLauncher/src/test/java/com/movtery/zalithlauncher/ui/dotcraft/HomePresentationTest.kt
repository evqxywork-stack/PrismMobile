package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w800dp-h400dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomePresentationTest {
    @org.junit.Before fun classicFixture(){
        assertTrue(PrismAppearance.previewForTest(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>(),PrismAppearance.Mode.CLASSIC))
    }

    private fun find(v:View,f:(View)->Boolean):View?{
        if(f(v))return v
        if(v is ViewGroup)for(i in 0 until v.childCount)find(v.getChildAt(i),f)?.let{return it}
        return null
    }
    private fun measure(v:View){
        repeat(3){v.measure(View.MeasureSpec.makeMeasureSpec(800,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY));v.layout(0,0,800,400);shadowOf(Looper.getMainLooper()).idle()}
    }
    @Test fun listGridSortFavoriteAndSearchAreRealControls(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val ctx=ContextThemeWrapper(app,R.style.AppTheme)
        val items=listOf(
            PrismHomeView.Instance("a","Alpha","Survival",ctx.getDrawable(R.drawable.dc_instance_stone),status="Minecraft 1.21",seconds=30,lastPlayed=1),
            PrismHomeView.Instance("z","Zulu","Survival",ctx.getDrawable(R.drawable.dc_instance_gold),status="Minecraft 26.3",favorite=true,seconds=300,lastPlayed=3),
            PrismHomeView.Instance("b","Beta","Creative",ctx.getDrawable(R.drawable.dc_instance_diamond),status="Minecraft 1.20",favorite=true,seconds=100,lastPlayed=2)
        )
        assertEquals(listOf("a","b","z"),HomePresentation.filtered(items,HomePresentation.Options(sort=HomePresentation.Sort.NAME),"").map{it.id})
        assertEquals(listOf("z","b","a"),HomePresentation.filtered(items,HomePresentation.Options(sort=HomePresentation.Sort.RECENT),"").map{it.id})
        assertEquals(listOf("z","b"),HomePresentation.filtered(items,HomePresentation.Options(sort=HomePresentation.Sort.PLAYTIME,favoritesOnly=true),"").map{it.id})
        assertEquals(listOf("a","z"),HomePresentation.filtered(items,HomePresentation.Options(),"Survival").map{it.id})
        val actions=mutableListOf<String>();val selections=mutableListOf<String>()
        val view=PrismHomeView(ctx,object:PrismHomeView.Listener{
            override fun action(id:String){actions+=id}
            override fun select(id:String){selections+=id}
            override fun contextEdit(id:String){actions+="context:$id"}
        })
        view.update(items,"z",seconds=430)
        view.setPresentation(HomePresentation.Options(HomePresentation.Mode.LIST,HomePresentation.Sort.PLAYTIME))
        measure(view)
        assertTrue(view.menuAnchor("view").performClick());assertEquals("view",actions.last())
        assertTrue(view.menuAnchor("launch_options").performClick());assertEquals("launch_options",actions.last())
        assertTrue(view.menuAnchor("export_options").performClick());assertEquals("export_options",actions.last())
        view.setBusy(true);measure(view);assertFalse(view.menuAnchor("launch").isEnabled);assertFalse(view.menuAnchor("export").isEnabled)
        view.setBusy(false);measure(view);assertTrue(view.menuAnchor("launch").isEnabled)
        val z=find(view){it.contentDescription=="Zulu"}!!
        assertTrue(z.performClick());assertEquals("z",selections.last())
        assertTrue(z.performLongClick());assertEquals("context:z",actions.last())
        val out=System.getProperty("dotcraft.visual.dir")
        if(out!=null){val b=Bitmap.createBitmap(800,400,Bitmap.Config.ARGB_8888);view.draw(Canvas(b));File(out,"prism-home-list-ru.png").outputStream().use{assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it))}}
        view.setPresentation(HomePresentation.Options(HomePresentation.Mode.GRID,HomePresentation.Sort.PLAYTIME,true))
        measure(view);assertNull(find(view){it.contentDescription=="Alpha"})
        assertNotNull(find(view){it.contentDescription=="Zulu"})
        view.showSearch()
        val field=find(view){it is EditText} as EditText
        field.setText("26.3")
        measure(view);assertNull(find(view){it.contentDescription=="Beta"});assertNotNull(find(view){it.contentDescription=="Zulu"})
        field.setText("No result")
        measure(view);assertNull(find(view){it.contentDescription=="Zulu"})
        assertNotNull(find(view){it is android.widget.TextView&&it.text=="Сбросить фильтры"})
    }
    @Test fun portraitHomeUsesFullGridWidthAndScrollableActions(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val ctx=ContextThemeWrapper(app,R.style.AppTheme)
        val actions=mutableListOf<String>()
        val view=PrismHomeView(ctx,object:PrismHomeView.Listener{
            override fun action(id:String){actions+=id}
            override fun select(id:String){}
            override fun contextEdit(id:String){}
        })
        view.update((1..6).map{PrismHomeView.Instance("i$it","Instance $it","",ctx.getDrawable(R.drawable.dc_instance_stone))},"i1")
        fun layout(w:Int,h:Int){
            repeat(3){view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));view.layout(0,0,w,h);shadowOf(Looper.getMainLooper()).idle()}
        }
        layout(360,720)
        val first=find(view){it.contentDescription=="Instance 1"}!!
        val second=find(view){it.contentDescription=="Instance 2"}!!
        assertSame("first two tiles should fit in portrait",first.parent,second.parent)
        val third=find(view){it.contentDescription=="Instance 3"}!!
        assertSame("three full tiles fit in portrait",first.parent,third.parent)
        assertEquals(3,(first.parent as ViewGroup).childCount)
        val fourth=find(view){it.contentDescription=="Instance 4"}!!
        assertNotSame(first.parent,fourth.parent)
        val launchView=view.menuAnchor("launch")
        fun visibleInRoot(v:View):Boolean{
            var node:View?=v
            while(node!=null){if(node.visibility!=View.VISIBLE)return false;if(node===view)return true;node=node.parent as? View}
            return false
        }
        assertTrue("portrait launch action is measured and visible",visibleInRoot(launchView)&&launchView.height>=40)
        assertTrue("portrait export action is measured and visible",visibleInRoot(view.menuAnchor("export_options"))&&view.menuAnchor("export_options").height>=40)
        assertTrue(view.menuAnchor("launch").performClick());assertEquals("launch",actions.last())
        assertTrue(view.menuAnchor("export_options").performClick());assertEquals("export_options",actions.last())
        assertTrue(view.menuAnchor("shortcut").performClick());assertEquals("shortcut",actions.last())
        val dir=System.getProperty("dotcraft.visual.dir")
        if(dir!=null){val b=Bitmap.createBitmap(360,720,Bitmap.Config.ARGB_8888);view.draw(Canvas(b));File(dir,"prism-home-portrait-ru.png").outputStream().use{assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it))}}
        layout(960,435)
        assertTrue(view.menuAnchor("launch").performClick());assertEquals("launch",actions.last())
        assertTrue(view.menuAnchor("export").performClick());assertEquals("export",actions.last())
    }

    @Test fun persistentFavoritesDisplayOptionsAndForegroundTime(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val a=File(app.cacheDir,"home-instance-a").apply{mkdirs()}
        val b=File(app.cacheDir,"home-instance-b").apply{mkdirs()}
        try{
            val pref=HomePresentation.Options(HomePresentation.Mode.LIST,HomePresentation.Sort.RECENT,true)
            HomePresentation.save(app,pref);assertEquals(pref,HomePresentation.read(app))
            assertTrue(HomePresentation.setFavorite(a,true));assertTrue(HomePresentation.favorite(a));assertFalse(HomePresentation.favorite(b))
            assertTrue(HomePresentation.setFavorite(a,false));assertFalse(HomePresentation.favorite(a))
            DotCraftPlaytime.resume(app,a);shadowOf(Looper.getMainLooper()).idleFor(3,TimeUnit.SECONDS);DotCraftPlaytime.pause(app)
            assertTrue(DotCraftPlaytime.instanceStats(a).seconds>=3)
            assertTrue(DotCraftPlaytime.instanceStats(a).lastPlayed>0)
            assertEquals(0L,DotCraftPlaytime.instanceStats(b).seconds)
        }finally{HomePresentation.save(app,HomePresentation.Options());a.deleteRecursively();b.deleteRecursively()}
    }
}
