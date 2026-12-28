package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import androidx.appcompat.app.AppCompatActivity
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
@Config(sdk=[34], application=Application::class, qualifiers="en-w720dp-h360dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismUiScaleTest {
    @org.junit.Before fun classicFixture(){
        assertTrue(PrismAppearance.previewForTest(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>(),PrismAppearance.Mode.CLASSIC))
    }

    class ScaleHostActivity : AppCompatActivity() {
        override fun attachBaseContext(newBase: Context) {
            super.attachBaseContext(PrismUiScale.wrap(newBase))
        }
    }

    private fun find(view: View, predicate: (View)->Boolean): View? {
        if(predicate(view))return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),predicate)?.let{return it}
        return null
    }
    private fun measure(view:View,w:Int=720,h:Int=360) {
        val ws=View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY)
        val hs=View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY)
        repeat(3){view.measure(ws,hs);view.layout(0,0,w,h);shadowOf(Looper.getMainLooper()).idle()}
        view.measure(ws,hs);view.layout(0,0,w,h)
    }
    private fun render(name:String,view:View) {
        val bitmap=Bitmap.createBitmap(720,360,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(System.getProperty("dotcraft.visual.dir"),name).outputStream().use{assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))}
    }

    @Test fun persistedScaleIsScopedAndResettable() {
        val app=ApplicationProvider.getApplicationContext<Application>()
        assertTrue(PrismUiScale.save(app,100))
        val original=app.resources.displayMetrics.densityDpi
        val width=app.resources.displayMetrics.widthPixels
        assertEquals(100,PrismUiScale.get(app))
        assertTrue(PrismUiScale.save(app,65))
        assertEquals(65,PrismUiScale.get(app))
        val scaled=PrismUiScale.wrap(app)
        assertEquals((original*.65f).toInt(),scaled.resources.displayMetrics.densityDpi)
        assertEquals(original,app.resources.displayMetrics.densityDpi)
        assertEquals(app.resources.configuration.fontScale,scaled.resources.configuration.fontScale,0.001f)
        assertEquals(width,app.resources.displayMetrics.widthPixels)
        assertEquals(50,PrismUiScale.normalize(-100))
        assertEquals(120,PrismUiScale.normalize(999))
        assertEquals(75,PrismUiScale.normalize(73))
        val controller=Robolectric.buildActivity(ScaleHostActivity::class.java)
        controller.get().setTheme(R.style.AppTheme)
        controller.create().start().resume().visible()
        assertEquals((original*.65f).toInt(),controller.get().resources.displayMetrics.densityDpi)
        assertTrue(PrismUiScale.save(app,100))
        controller.recreate()
        assertEquals(original,controller.get().resources.displayMetrics.densityDpi)
        assertEquals(100,PrismUiScale.get(app))
        controller.pause().stop().destroy()
    }

    @Test fun settingsControlAppliesOnlyOnConfirmationAndResets() {
        val app=ApplicationProvider.getApplicationContext<Application>()
        val ctx=ContextThemeWrapper(app,R.style.AppTheme)
        val selected=mutableListOf<Int>()
        val view=PrismScaleControl(ctx,100){selected.add(it)}
        val seek=find(view){it is SeekBar} as SeekBar
        seek.progress=(70-PrismUiScale.MIN)/PrismUiScale.STEP
        assertTrue(selected.isEmpty())
        val apply=find(view){it.contentDescription=="Apply interface scale"}!!
        assertTrue(apply.isEnabled);assertTrue(apply.performClick())
        assertEquals(listOf(70),selected)
        val reset=PrismScaleControl(ctx,70){selected.add(it)}
        assertTrue(find(reset){it.contentDescription=="Reset interface scale"}!!.performClick())
        assertEquals(listOf(70,100),selected)
    }

    @Test fun compactHomeFitsMoreActionsAndKeepsButtonsWorking() {
        val app=ApplicationProvider.getApplicationContext<Application>()
        val actions=mutableListOf<String>()
        val selections=mutableListOf<String>()
        fun screen(percent:Int):PrismHomeView {
            val ctx=ContextThemeWrapper(PrismUiScale.withScale(app,percent),R.style.AppTheme)
            val home=PrismHomeView(ctx,object:PrismHomeView.Listener {
                override fun action(id:String){actions.add(id)}
                override fun select(id:String){selections.add(id)}
                override fun contextEdit(id:String){}
            })
            val names=listOf("Vanilla 1.21.1","Fabric 1.20.1","Forge 1.12.2","NeoForge","Quilt","Snapshot","Survival","Creative")
            val icons=listOf(R.drawable.dc_instance_stone,R.drawable.dc_instance_diamond,R.drawable.dc_instance_tnt,R.drawable.dc_instance_iron,R.drawable.dc_instance_gold,R.drawable.dc_instance_grass,R.drawable.dc_instance_dirt,R.drawable.dc_instance_gold)
            home.update(names.mapIndexed{i,n->PrismHomeView.Instance(n,n,"",ctx.getDrawable(icons[i]),false,"Minecraft")},names.first(),seconds=0)
            measure(home)
            return home
        }
        val normal=screen(100)
        val compact=screen(65)
        fun bottomInRoot(v:View,root:View):Int {
            var bottom=v.height
            var child=v
            while(child!==root){
                bottom+=child.top
                val parent=child.parent as? View ?: break
                bottom-=parent.scrollY;child=parent
            }
            return bottom
        }
        val normalShortcut=find(normal){it.contentDescription=="Create Shortcut"}!!
        val compactShortcut=find(compact){it.contentDescription=="Create Shortcut"}!!
        val normalLaunch=find(normal){it.contentDescription=="Launch"}!!
        val compactLaunch=find(compact){it.contentDescription=="Launch"}!!
        assertTrue("action rows should become smaller",compactLaunch.height<normalLaunch.height)
        assertTrue("additional actions should fit on a small display",bottomInRoot(compactShortcut,compact)<bottomInRoot(normalShortcut,normal))
        assertTrue("last action fits in the compact viewport",bottomInRoot(compactShortcut,compact)<=360)
        assertTrue(compactLaunch.performClick());assertEquals("launch",actions.last())
        val tile=find(compact){it.contentDescription=="Fabric 1.20.1"}!!
        assertTrue(tile.performClick());assertEquals("Fabric 1.20.1",selections.last())
        render("scale-100.png",normal)
        render("scale-65.png",compact)
    }

    @Test fun smallScreenWizardReflowsAndLoaderSelectionWorks() {
        val app=ApplicationProvider.getApplicationContext<Application>()
        val actions=mutableListOf<String>()
        fun screen(percent:Int):PrismNewInstanceView {
            val ctx=ContextThemeWrapper(PrismUiScale.withScale(app,percent),R.style.AppTheme)
            val wizard=PrismNewInstanceView(ctx,object:PrismNewInstanceView.Callbacks {
                override fun filter(type:String){actions.add("filter:$type")}
                override fun refresh(){}
                override fun select(index:Int){actions.add("row:$index")}
                override fun next(name:String,group:String,loader:String){actions.add("loader:$loader")}
                override fun cancel(){}
                override fun modpacks(){}
                override fun help(){}
            },emptyList())
            wizard.setVersions(listOf(
                PrismTable.Row(listOf("1.21.1","2024-08-08","release")),
                PrismTable.Row(listOf("1.20.1","2023-06-12","release")),
                PrismTable.Row(listOf("1.16.5","2021-01-15","release"))
            ),0)
            wizard.suggest("1.21.1")
            measure(wizard)
            return wizard
        }
        val normal=screen(100)
        val compact=screen(65)
        fun text(v:View,label:String)=find(v){it is android.widget.TextView && it.text.toString()==label}
        assertTrue(compact.name.height<normal.name.height)
        assertTrue(text(compact,"Fabric")!!.performClick())
        assertTrue(text(compact,"OK")!!.performClick())
        assertEquals("loader:Fabric",actions.last())
        render("wizard-scale-100.png",normal)
        render("wizard-scale-65.png",compact)
    }
}
