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
    private fun callbacks()=object:SkinStudioView.Actions{
        override fun createNew(){}
        override fun importPng(){}
        override fun library(){}
        override fun save(){}
        override fun export(){}
        override fun account(){}
        override fun help(){}
        override fun close(){}
    }
    private fun touch(v:View,action:Int,x:Float,y:Float){
        val event=MotionEvent.obtain(0,10,action,x,y,0)
        try{assertTrue(v.dispatchTouchEvent(event))}finally{event.recycle()}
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
