package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="en-w802dp-h629dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismHomeVisualTest {
    @org.junit.Before fun classicFixture(){
        assertTrue(PrismAppearance.previewForTest(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>(),PrismAppearance.Mode.CLASSIC))
    }

    @Test fun exactReferenceFixtureRendersAndControlsWork() {
        val app=ApplicationProvider.getApplicationContext<Application>()
        val ctx=ContextThemeWrapper(app,R.style.AppTheme)
        val source=File(System.getProperty("dotcraft.fixture"))
        // Reference image is used only as an external test fixture for user-customizable pack icons.
        // No sample instances, account or screenshots are shipped in the APK.
        val reference=BitmapFactory.decodeFile(source.path) ?: Bitmap.createBitmap(802,629,Bitmap.Config.ARGB_8888).apply {
            val canvas=Canvas(this)
            val paint=Paint(Paint.ANTI_ALIAS_FLAG)
            val positions=listOf(32 to 244,137 to 244,242 to 244,347 to 244,452 to 244,32 to 374,137 to 374,242 to 374)
            val colors=listOf(0xff32a9c7,0xffd75a7b,0xff7c64b5,0xffdda93f,0xff7c9864,0xffd46b45,0xff4aab74,0xffc7ba80)
            positions.forEachIndexed { index,(x,y) ->
                paint.color=colors[index].toInt()
                canvas.drawRoundRect(x.toFloat(),y.toFloat(),(x+48).toFloat(),(y+48).toFloat(),7f,7f,paint)
            }
        }
        assertNotNull("Reference fixture expected",reference)
        val strings=PrismHomeView.Strings("Add Instance","Folders","Settings","Help","Accounts","Ungrouped","Launch","Kill","Edit","Change Group","Folder","Export","Copy","Delete","Create Shortcut","Select an instance","No instances. Add Minecraft to get started.","Total playtime","Filter")
        fun item(id:String,title:String,group:String,res:Int)=PrismHomeView.Instance(id,title,group,ctx.getDrawable(res),false,"Minecraft 1.21.11")
        fun custom(id:String,title:String,group:String,x:Int,y:Int,w:Int,h:Int)=PrismHomeView.Instance(id,title,group,BitmapDrawable(ctx.resources,Bitmap.createBitmap(reference,x,y,w,h)),true,"Minecraft 1.21.11")
        val items=listOf(item("fabric","Fabric 1.16.5","",R.drawable.dc_instance_diamond),item("forge","Forge 1.12.2","",R.drawable.dc_instance_tnt),item("neo","NeoForge 1.21.1","",R.drawable.dc_instance_iron),item("quilt","Quilt 1.18.2","",R.drawable.dc_instance_gold),item("snapshot","Snapshot 26.1","",R.drawable.dc_instance_dirt),item("vanilla","Vanilla 1.21.11","",R.drawable.dc_instance_stone),custom("atm","All the Mods 10","Modpack",32,244,48,48),custom("better","Better MC","Modpack",137,244,48,48),custom("cobble","Cobblemon","Modpack",242,244,48,48),custom("sky","SkyFactory 4","Modpack",347,244,48,48),custom("pixel","The Pixelmon Modpack","Modpack",452,244,48,48),custom("additive","Additive","Vanilla-like",32,374,48,48),custom("adrenaline","Adrenaline","Vanilla-like",137,374,48,48),custom("fo","Fabulously Optimized","Vanilla-like",242,374,48,48))
        val actions=mutableListOf<String>();val selections=mutableListOf<String>()
        val home=PrismHomeView(ctx,object:PrismHomeView.Listener{override fun action(id:String){actions.add(id)};override fun select(id:String){selections.add(id)};override fun contextEdit(id:String){actions.add("context:$id")}},strings)
        home.update(items,"vanilla",seconds=0)
        val w=802;val h=629;val ws=View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY);val hs=View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY)
        repeat(3){home.measure(ws,hs);home.layout(0,0,w,h);shadowOf(Looper.getMainLooper()).idle()}
        val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);home.draw(Canvas(bitmap))
        val file=File(System.getProperty("dotcraft.screenshot"));file.outputStream().use{assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))}
        fun find(v:View,desc:String):View? {if(v.contentDescription==desc)return v;if(v is ViewGroup)for(i in 0 until v.childCount){find(v.getChildAt(i),desc)?.let{return it}};return null}
        assertNull(find(home,"Background cat"));assertNull(find(home,"More news"))
        val add=find(home,"Add Instance");assertNotNull(add);assertTrue(add!!.performClick());assertEquals("add",actions.last())
        val launch=find(home,"Launch");assertNotNull(launch);assertTrue(launch!!.performClick());assertEquals("launch",actions.last())
        val kill=find(home,"Kill");assertNotNull(kill);assertFalse(kill!!.isEnabled)
        val tile=find(home,"Fabric 1.16.5");assertNotNull(tile);assertTrue(tile!!.performClick());assertEquals("fabric",selections.last())
        assertEquals(802,bitmap.width);assertEquals(629,bitmap.height)
    }
}
