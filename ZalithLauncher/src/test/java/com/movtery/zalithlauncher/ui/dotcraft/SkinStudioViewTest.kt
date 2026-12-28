package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.skins.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.min

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="ru-w960dp-h435dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SkinStudioViewTest{
    private fun callbacks(events:MutableList<String> = mutableListOf())=object:SkinStudioView.Actions{
        override fun createNew(){events.add("createNew")}
        override fun importPng(){events.add("importPng")}
        override fun library(){events.add("library")}
        override fun save(){events.add("save")}
        override fun export(){events.add("export")}
        override fun account(){events.add("account")}
        override fun help(){events.add("help")}
        override fun close(){events.add("close")}
    }
    private fun touch(v:View,action:Int,x:Float,y:Float){
        val event=MotionEvent.obtain(0,10,action,x,y,0)
        try{assertTrue(v.dispatchTouchEvent(event))}finally{event.recycle()}
    }
    @Test fun fileMenuRetainsEveryFileActionAndDirectSaveExport(){
        val controller=Robolectric.buildActivity(Activity::class.java).setup()
        val activity=controller.get();activity.setTheme(R.style.AppTheme)
        try{
            val state=SkinEditState();val calls=mutableListOf<String>()
            val view=SkinStudioView(activity,SkinDocument(SkinLayout.blank(state.model)),state,callbacks(calls))
            activity.setContentView(view);shadowOf(Looper.getMainLooper()).idle()
            fun find(root:View,desc:String):View?{
                if(root.contentDescription==desc)return root
                if(root is android.view.ViewGroup)for(i in 0 until root.childCount)find(root.getChildAt(i),desc)?.let{return it}
                return null
            }
            val file=find(view,"Файл ▾")!!
            for((label,expected) in listOf("Новый" to "createNew","Импорт PNG" to "importPng","Мои скины" to "library","Скин аккаунта" to "account","Справка" to "help")){
                assertTrue(file.performClick())
                val menu=PrismMenu.active(file)!!
                assertTrue(find(menu.contentView,label)!!.performClick())
                assertEquals(expected,calls.last())
            }
            for((label,expected) in listOf("Сохранить копию" to "save","Экспорт PNG" to "export")){
                assertTrue(find(view,label)!!.performClick())
                assertEquals(expected,calls.last())
            }
            view.setBusy(true);assertFalse(file.isEnabled)
            assertEquals(7,calls.size)
        }finally{controller.pause().stop().destroy()}
    }
    @Test fun novaEditorDocksToolsAndBodyPartSelectionWithoutLosingNarrowControls(){
        val controller=Robolectric.buildActivity(Activity::class.java).setup()
        val activity=controller.get();activity.setTheme(R.style.AppTheme)
        val old=PrismAppearance.get(activity)
        PrismAppearance.previewForTest(activity,PrismAppearance.Mode.NOVA)
        try{
            val state=SkinEditState();val view=SkinStudioView(activity,SkinDocument(SkinLayout.blank(state.model)),state,callbacks())
            activity.setContentView(view)
            fun layout(w:Int,h:Int){
                repeat(3){view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));view.layout(0,0,w,h);shadowOf(Looper.getMainLooper()).idle()}
            }
            fun find(root:View,desc:String):View?{
                if(root.visibility!=View.VISIBLE)return null
                if(root.contentDescription==desc)return root
                if(root is android.view.ViewGroup)for(i in 0 until root.childCount)find(root.getChildAt(i),desc)?.let{return it}
                return null
            }
            layout(960,435)
            assertTrue(view.pixels.width>100&&view.preview.width>100)
            val brush=find(view,"Кисть")!!;assertTrue(brush.width>=40)
            assertTrue(find(view,"Левая рука")!!.performClick());assertEquals(SkinPart.LEFT_ARM,state.part)
            assertTrue(find(view,"Ластик")!!.performClick());assertEquals(SkinTool.ERASER,state.tool)
            layout(360,720)
            assertTrue(view.pixels.width>100)
            assertTrue(find(view,"Ластик")!!.performClick())
            assertNotNull(find(view,"Экспорт PNG"))
        }finally{PrismAppearance.previewForTest(activity,old);controller.pause().stop().destroy()}
    }
    @Test fun realNativeCanvasesPaintPixelsAndRotateAndPaintOnModel(){
        val controller=Robolectric.buildActivity(Activity::class.java).setup()
        val activity=controller.get();activity.setTheme(R.style.AppTheme)
        try{
            val state=SkinEditState();val doc=SkinDocument(SkinLayout.blank(state.model))
            val view=SkinStudioView(activity,doc,state,callbacks());activity.setContentView(view)
            val ws=View.MeasureSpec.makeMeasureSpec(960,View.MeasureSpec.EXACTLY)
            val hs=View.MeasureSpec.makeMeasureSpec(435,View.MeasureSpec.EXACTLY)
            repeat(3){view.measure(ws,hs);view.layout(0,0,960,435);shadowOf(Looper.getMainLooper()).idle()}
            assertTrue(view.pixels.width>100&&view.pixels.height>60);assertTrue(view.preview.width>100&&view.preview.height>60)
            val bmp=Bitmap.createBitmap(960,435,Bitmap.Config.ARGB_8888);view.draw(Canvas(bmp))
            val px=view.pixels.width/2f+.1f;val py=view.pixels.height/2f+.1f
            val r=SkinLayout.rect(state.id(),state.model)
            touch(view.pixels,MotionEvent.ACTION_DOWN,px,py);touch(view.pixels,MotionEvent.ACTION_UP,px,py)
            assertEquals(state.color,doc.pixel(r.x+4,r.y+4));assertTrue(doc.canUndo)
            val oldYaw=state.yaw
            touch(view.preview,MotionEvent.ACTION_DOWN,view.preview.width/2f,view.preview.height/2f)
            touch(view.preview,MotionEvent.ACTION_MOVE,view.preview.width/2f+32,view.preview.height/2f)
            touch(view.preview,MotionEvent.ACTION_UP,view.preview.width/2f+32,view.preview.height/2f)
            assertNotEquals(oldYaw,state.yaw)
            state.yaw=0f;state.pitch=0f;state.paint3D=true;state.color=0xffd91d80.toInt()
            val chosen=SkinMesh.project(state.model,0f,0f,view.preview.width.toFloat(),view.preview.height.toFloat()).first{it.id==SkinFaceId(SkinPart.HEAD,SkinFace.FRONT,SkinLayer.BASE)}
            val x=chosen.corners.map{it.x}.average().toFloat()+.1f
            val y=chosen.corners.map{it.y}.average().toFloat()+.1f
            val hit=chosen.hit(x,y)!!
            touch(view.preview,MotionEvent.ACTION_DOWN,x,y);touch(view.preview,MotionEvent.ACTION_UP,x,y)
            assertEquals(state.color,doc.pixel(hit.x,hit.y));assertTrue(doc.undo());assertNotEquals(state.color,doc.pixel(hit.x,hit.y))
            bmp.recycle()
        }finally{controller.pause().stop().destroy()}
    }
}
