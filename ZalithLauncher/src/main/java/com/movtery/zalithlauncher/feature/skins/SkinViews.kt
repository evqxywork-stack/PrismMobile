package com.movtery.zalithlauncher.feature.skins

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import android.view.ScaleGestureDetector
import kotlin.math.*

/** Shared edit session: all brushes, including 3D paint, operate on the exact same atlas. */
class SkinBrush(
    val document:SkinDocument, val state:SkinEditState,
    private val updated:()->Unit
){
    private var last:SkinHit?=null
    private var active=false
    private var single=false
    fun begin(hit:SkinHit){
        end();active=true;single=state.tool==SkinTool.FILL||state.tool==SkinTool.PICKER
        document.begin();apply(hit);last=hit
    }
    fun move(hit:SkinHit?){
        if(!active||single)return
        if(hit==null){last=null;return}
        apply(hit);last=hit
    }
    private fun apply(hit:SkinHit){
        state.select(hit.id);state.atlas=false
        val rect=SkinLayout.rect(hit.id,state.model)
        when(state.tool){
            SkinTool.PICKER->{state.color=document.pixel(hit.x,hit.y);state.tool=SkinTool.BRUSH}
            SkinTool.FILL->document.fill(rect,hit.x,hit.y,state.color,state.mirror)
            else->{
                val color=if(state.tool==SkinTool.ERASER)0 else state.color
                val prev=last
                if(prev!=null&&prev.id==hit.id)document.line(rect,prev.x,prev.y,hit.x,hit.y,color,state.size,state.mirror)
                else document.dab(rect,hit.x,hit.y,color,state.size,state.mirror)
            }
        }
        updated()
    }
    fun end(){ if(active){document.finish();active=false;last=null;updated()} }
}

class SkinPixelView(context:Context,val document:SkinDocument,val state:SkinEditState,private val brush:SkinBrush,private val changed:()->Unit):View(context){
    private val paint=Paint()
    private var rect=RectF()
    private var current=SkinRect(0,0,64,64)
    private var pointer=-1
    init {isFocusable=true;isClickable=true;contentDescription=if(resources.configuration.locales[0].language=="ru")"Пиксельный редактор скина" else "Skin pixel canvas"}
    override fun onDraw(canvas:Canvas){
        super.onDraw(canvas)
        canvas.drawColor(Color.rgb(19,23,27))
        current=if(state.atlas)SkinRect(0,0,64,64)else SkinLayout.rect(state.id(),state.model)
        val pad=10f*resources.displayMetrics.density
        val scale=min((width-2*pad)/current.width,(height-2*pad)/current.height).coerceAtLeast(.1f)
        val cw=current.width*scale;val ch=current.height*scale
        rect.set((width-cw)/2,(height-ch)/2,(width+cw)/2,(height+ch)/2)
        paint.style=Paint.Style.FILL
        for(y in 0 until current.height)for(x in 0 until current.width){
            val l=rect.left+x*scale;val t=rect.top+y*scale
            paint.color=if((x+y)%2==0)0xff4a5056.toInt()else 0xff353b40.toInt()
            canvas.drawRect(l,t,l+scale,t+scale,paint)
            paint.color=document.pixel(current.x+x,current.y+y)
            if(Color.alpha(paint.color)!=0)canvas.drawRect(l,t,l+scale,t+scale,paint)
        }
        if(scale>=4f){
            paint.color=0x66333333;paint.strokeWidth=1f
            for(x in 0..current.width)canvas.drawLine(rect.left+x*scale,rect.top,rect.left+x*scale,rect.bottom,paint)
            for(y in 0..current.height)canvas.drawLine(rect.left,rect.top+y*scale,rect.right,rect.top+y*scale,paint)
        }
        paint.style=Paint.Style.STROKE;paint.color=0xff68bbeb.toInt();paint.strokeWidth=2f
        if(state.atlas){
            val sel=SkinLayout.rect(state.id(),state.model)
            canvas.drawRect(rect.left+sel.x*scale,rect.top+sel.y*scale,rect.left+(sel.x+sel.width)*scale,rect.top+(sel.y+sel.height)*scale,paint)
        }else canvas.drawRect(rect,paint)
        paint.style=Paint.Style.FILL
    }
    private fun location(x:Float,y:Float):SkinHit?{
        if(!rect.contains(x,y)||rect.width()<=0||rect.height()<=0)return null
        val px=current.x+floor((x-rect.left)/rect.width()*current.width).toInt().coerceIn(0,current.width-1)
        val py=current.y+floor((y-rect.top)/rect.height()*current.height).toInt().coerceIn(0,current.height-1)
        val id=if(state.atlas)SkinLayout.at(px,py,state.model)?:return null else state.id()
        return SkinHit(id,px,py,0f)
    }
    override fun onTouchEvent(event:MotionEvent):Boolean{
        if(!isEnabled)return true
        when(event.actionMasked){
            MotionEvent.ACTION_DOWN->{
                val hit=location(event.x,event.y)?:return true
                parent?.requestDisallowInterceptTouchEvent(true)
                if(state.atlas){state.select(hit.id);state.atlas=false;changed();performClick();return true}
                pointer=event.getPointerId(0);brush.begin(hit);return true
            }
            MotionEvent.ACTION_MOVE->{
                val i=event.findPointerIndex(pointer);if(i>=0)brush.move(location(event.getX(i),event.getY(i)));return true
            }
            MotionEvent.ACTION_POINTER_DOWN->{brush.end();pointer=-1;return true}
            MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{brush.end();pointer=-1;parent?.requestDisallowInterceptTouchEvent(false);if(event.actionMasked==MotionEvent.ACTION_UP)performClick();return true}
        }
        return true
    }
    override fun performClick():Boolean{super.performClick();return true}
    override fun onDetachedFromWindow(){brush.end();super.onDetachedFromWindow()}
}

/** Texture mapped orthographic model, orbit/zoom or paint directly on visible texels. */
class SkinPreviewView(context:Context,val document:SkinDocument,val state:SkinEditState,private val brush:SkinBrush,private val changed:()->Unit):View(context){
    private val texture=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888)
    private val raw=IntArray(4096)
    private var cached=-1L
    private val paint=Paint().apply{isFilterBitmap=false;isAntiAlias=false}
    private val transform=Matrix()
    private val path=Path()
    private var faces:List<SkinProjectedFace> = emptyList()
    private var pointer=-1
    private var sx=0f;private var sy=0f;private var lx=0f;private var ly=0f
    private var moved=false;private var painting=false
    private val pinch=ScaleGestureDetector(context,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){
        override fun onScaleBegin(detector:ScaleGestureDetector):Boolean{brush.end();painting=false;moved=true;return true}
        override fun onScale(detector:ScaleGestureDetector):Boolean{state.zoom=(state.zoom*detector.scaleFactor).coerceIn(.6f,2.4f);changed();return true}
    })
    init {isClickable=true;isFocusable=true;contentDescription=if(resources.configuration.locales[0].language=="ru")"Вращаемая 3D модель скина" else "Rotatable 3D skin model"}
    private fun project(){faces=SkinMesh.project(state.model,state.yaw,state.pitch,width.toFloat(),height.toFloat(),state.zoom,state.outerVisible)}
    override fun onDraw(canvas:Canvas){
        super.onDraw(canvas)
        canvas.drawColor(Color.rgb(25,29,33))
        if(width<=0||height<=0)return
        // Neutral guide lines make rotations easier to judge, without tinting the texture.
        paint.color=0xff303840.toInt();paint.strokeWidth=1f
        canvas.drawLine(width*.5f,0f,width*.5f,height.toFloat(),paint)
        canvas.drawLine(0f,height*.5f,width.toFloat(),height*.5f,paint)
        if(cached!=document.revision){
            document.copyTo(raw);texture.setPixels(raw,0,64,0,0,64,64);cached=document.revision
        }
        project()
        for(f in faces){
            val p=f.corners;val r=f.uv
            val src=floatArrayOf(r.x.toFloat(),r.y.toFloat(),(r.x+r.width).toFloat(),r.y.toFloat(),(r.x+r.width).toFloat(),(r.y+r.height).toFloat(),r.x.toFloat(),(r.y+r.height).toFloat())
            val dst=floatArrayOf(p[0].x,p[0].y,p[1].x,p[1].y,p[2].x,p[2].y,p[3].x,p[3].y)
            if(!transform.setPolyToPoly(src,0,dst,0,4))continue
            path.reset();path.moveTo(dst[0],dst[1]);for(i in 1..3)path.lineTo(dst[i*2],dst[i*2+1]);path.close()
            canvas.save();canvas.clipPath(path);paint.color=Color.WHITE;paint.alpha=255;paint.style=Paint.Style.FILL
            canvas.drawBitmap(texture,transform,paint);canvas.restore()
        }
        // Selection outline is a UI affordance, not baked into the PNG.
        faces.firstOrNull{it.id==state.id()}?.let{f->
            path.reset();path.moveTo(f.corners[0].x,f.corners[0].y);for(i in 1..3)path.lineTo(f.corners[i].x,f.corners[i].y);path.close()
            paint.style=Paint.Style.STROKE;paint.strokeWidth=2f;paint.color=0xff69c0ef.toInt();canvas.drawPath(path,paint);paint.style=Paint.Style.FILL
        }
    }
    private fun hit(x:Float,y:Float):SkinHit?{project();return SkinMesh.hit(faces,x,y,state.layer)}
    override fun onTouchEvent(event:MotionEvent):Boolean{
        if(!isEnabled)return true
        pinch.onTouchEvent(event)
        when(event.actionMasked){
            MotionEvent.ACTION_DOWN->{
                parent?.requestDisallowInterceptTouchEvent(true)
                pointer=event.getPointerId(0);sx=event.x;sy=event.y;lx=sx;ly=sy;moved=false;painting=state.paint3D
                if(painting){hit(sx,sy)?.let{brush.begin(it)}?:run{painting=false}}
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN->{brush.end();painting=false;moved=true;return true}
            MotionEvent.ACTION_MOVE->{
                if(pinch.isInProgress||event.pointerCount>1)return true
                val i=event.findPointerIndex(pointer);if(i<0)return true
                val x=event.getX(i);val y=event.getY(i)
                if(painting){brush.move(hit(x,y));moved=true}
                else if(!state.paint3D){
                    if(!moved&&hypot(x-sx,y-sy)>4*resources.displayMetrics.density)moved=true
                    if(moved){state.yaw=(state.yaw+(x-lx)*.7f)%360f;state.pitch=(state.pitch+(y-ly)*.55f).coerceIn(-85f,85f);changed()}
                }
                lx=x;ly=y;return true
            }
            MotionEvent.ACTION_POINTER_UP->{
                if(event.getPointerId(event.actionIndex)==pointer)pointer=-1
                return true
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{
                if(painting)brush.end()
                else if(event.actionMasked==MotionEvent.ACTION_UP&&!moved&&!state.paint3D){
                    hit(event.x,event.y)?.let{state.select(it.id);state.atlas=false;changed()}
                }
                painting=false;pointer=-1
                parent?.requestDisallowInterceptTouchEvent(false)
                if(event.actionMasked==MotionEvent.ACTION_UP)performClick()
                return true
            }
        }
        return true
    }
    override fun performClick():Boolean{super.performClick();return true}
    override fun onDetachedFromWindow(){brush.end();super.onDetachedFromWindow()}
}
