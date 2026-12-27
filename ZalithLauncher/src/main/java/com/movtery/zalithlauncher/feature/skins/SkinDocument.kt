package com.movtery.zalithlauncher.feature.skins

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sign

/** Minecraft Java's 64×64 unfolded player texture, with 64×32 legacy import support. */
enum class SkinModel { CLASSIC, SLIM }
enum class SkinPart { HEAD, BODY, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG }
enum class SkinFace { FRONT, BACK, RIGHT, LEFT, TOP, BOTTOM }
enum class SkinLayer { BASE, OUTER }
enum class SkinTool { BRUSH, ERASER, FILL, PICKER }

data class SkinRect(val x:Int,val y:Int,val width:Int,val height:Int) {
    init { require(width>0 && height>0 && x>=0 && y>=0 && x+width<=64 && y+height<=64) }
    fun contains(px:Int,py:Int)=px in x until x+width && py in y until y+height
}
data class SkinFaceId(val part:SkinPart,val face:SkinFace,val layer:SkinLayer)
data class SkinDimensions(val width:Int,val height:Int,val depth:Int)

object SkinLayout {
    fun dimensions(part:SkinPart,model:SkinModel)=when(part){
        SkinPart.HEAD->SkinDimensions(8,8,8)
        SkinPart.BODY->SkinDimensions(8,12,4)
        SkinPart.RIGHT_ARM,SkinPart.LEFT_ARM->SkinDimensions(if(model==SkinModel.SLIM)3 else 4,12,4)
        SkinPart.RIGHT_LEG,SkinPart.LEFT_LEG->SkinDimensions(4,12,4)
    }
    fun rect(id:SkinFaceId,model:SkinModel):SkinRect {
        val outer=id.layer==SkinLayer.OUTER
        val (u,v)=when(id.part){
            SkinPart.HEAD->if(outer)32 to 0 else 0 to 0
            SkinPart.BODY->if(outer)16 to 32 else 16 to 16
            SkinPart.RIGHT_ARM->if(outer)40 to 32 else 40 to 16
            SkinPart.LEFT_ARM->if(outer)48 to 48 else 32 to 48
            SkinPart.RIGHT_LEG->if(outer)0 to 32 else 0 to 16
            SkinPart.LEFT_LEG->if(outer)0 to 48 else 16 to 48
        }
        val (w,h,d)=dimensions(id.part,model)
        return when(id.face){
            SkinFace.TOP->SkinRect(u+d,v,w,d)
            SkinFace.BOTTOM->SkinRect(u+d+w,v,w,d)
            SkinFace.RIGHT->SkinRect(u,v+d,d,h)
            SkinFace.FRONT->SkinRect(u+d,v+d,w,h)
            SkinFace.LEFT->SkinRect(u+d+w,v+d,d,h)
            SkinFace.BACK->SkinRect(u+2*d+w,v+d,w,h)
        }
    }
    fun ids()=SkinPart.entries.flatMap{p->SkinLayer.entries.flatMap{l->SkinFace.entries.map{SkinFaceId(p,it,l)}}}
    fun at(x:Int,y:Int,model:SkinModel):SkinFaceId?=ids().firstOrNull{rect(it,model).contains(x,y)}

    /** Copy legacy right-limb texture to its mirrored, independently editable left limb. */
    fun convertLegacy(pixels:IntArray):IntArray {
        require(pixels.size==64*32)
        val out=IntArray(4096)
        pixels.copyInto(out)
        for ((right,left) in listOf(SkinPart.RIGHT_ARM to SkinPart.LEFT_ARM,SkinPart.RIGHT_LEG to SkinPart.LEFT_LEG)) {
            for(face in SkinFace.entries){
                val mirrored=when(face){SkinFace.LEFT->SkinFace.RIGHT;SkinFace.RIGHT->SkinFace.LEFT;else->face}
                val a=rect(SkinFaceId(right,mirrored,SkinLayer.BASE),SkinModel.CLASSIC)
                val b=rect(SkinFaceId(left,face,SkinLayer.BASE),SkinModel.CLASSIC)
                for(y in 0 until b.height)for(x in 0 until b.width)
                    out[(b.y+y)*64+b.x+x]=pixels[(a.y+y)*64+a.x+a.width-1-x]
            }
        }
        return out
    }
    fun blank(model:SkinModel):IntArray {
        val pixels=IntArray(4096)
        for(id in ids().filter{it.layer==SkinLayer.BASE}){
            val color=when(id.part){
                SkinPart.HEAD->0xffc7cbd0.toInt()
                SkinPart.BODY->0xff9caab4.toInt()
                SkinPart.RIGHT_ARM,SkinPart.LEFT_ARM->0xffb7c0c7.toInt()
                else->0xff7c8b95.toInt()
            }
            val r=rect(id,model)
            for(y in r.y until r.y+r.height)for(x in r.x until r.x+r.width)pixels[y*64+x]=color
        }
        return pixels
    }
}

/** Bounded, per-gesture undo/redo; operations never spill onto adjoining atlas faces. */
class SkinDocument(initial:IntArray) {
    private var data=initial.copyOf().also{require(it.size==4096)}
    private val undo=ArrayDeque<IntArray>()
    private val redo=ArrayDeque<IntArray>()
    private var before:IntArray?=null
    var revision:Long=0;private set
    val canUndo get()=undo.isNotEmpty()
    val canRedo get()=redo.isNotEmpty()
    fun pixels()=data.copyOf()
    fun copyTo(target:IntArray){require(target.size==4096);data.copyInto(target)}
    fun pixel(x:Int,y:Int):Int=if(x in 0..63 && y in 0..63)data[y*64+x] else 0
    fun begin(){if(before==null)before=data.copyOf()}
    fun finish():Boolean {
        val old=before?:return false;before=null
        if(old.contentEquals(data))return false
        undo.addLast(old);if(undo.size>40)undo.removeFirst();redo.clear()
        return true
    }
    fun replace(newPixels:IntArray,record:Boolean=true) {
        require(newPixels.size==4096)
        finish()
        if(record)begin() else {undo.clear();redo.clear();before=null}
        data=newPixels.copyOf();revision++
        if(record)finish()
    }
    fun undo():Boolean {
        finish();val old=undo.removeLastOrNull()?:return false
        redo.addLast(data);data=old;revision++;return true
    }
    fun redo():Boolean {
        finish();val next=redo.removeLastOrNull()?:return false
        undo.addLast(data);data=next;revision++;return true
    }
    private fun set(r:SkinRect,x:Int,y:Int,color:Int,mirror:Boolean){
        if(!r.contains(x,y))return
        fun p(px:Int){val index=y*64+px;if(data[index]!=color){data[index]=color;revision++}}
        p(x);if(mirror)p(r.x+r.width-1-(x-r.x))
    }
    fun dab(r:SkinRect,x:Int,y:Int,color:Int,size:Int=1,mirror:Boolean=false) {
        if(!r.contains(x,y))return
        val s=size.coerceIn(1,5);val offset=(s-1)/2
        for(dy in 0 until s)for(dx in 0 until s)set(r,x+dx-offset,y+dy-offset,color,mirror)
    }
    fun line(r:SkinRect,x0:Int,y0:Int,x1:Int,y1:Int,color:Int,size:Int=1,mirror:Boolean=false) {
        if(!r.contains(x0,y0)||!r.contains(x1,y1))return
        var x=x0;var y=y0;val dx=abs(x1-x0);val sx=(x1-x0).sign;val dy=-abs(y1-y0);val sy=(y1-y0).sign;var err=dx+dy
        while(true){
            dab(r,x,y,color,size,mirror);if(x==x1&&y==y1)break
            val twice=2*err;if(twice>=dy){err+=dy;x+=sx};if(twice<=dx){err+=dx;y+=sy}
        }
    }
    fun fill(r:SkinRect,x:Int,y:Int,color:Int,mirror:Boolean=false){
        if(!r.contains(x,y))return
        fun region(sx:Int,sy:Int){
            val start=pixel(sx,sy);if(start==color)return
            val queue=IntArray(r.width*r.height);var head=0;var tail=0
            fun add(px:Int,py:Int){
                if(!r.contains(px,py)||pixel(px,py)!=start)return
                set(r,px,py,color,false);queue[tail++]=py*64+px
            }
            add(sx,sy)
            while(head<tail){
                val n=queue[head++];val px=n%64;val py=n/64
                add(px-1,py);add(px+1,py);add(px,py-1);add(px,py+1)
            }
        }
        region(x,y);if(mirror)region(r.x+r.width-1-(x-r.x),y)
    }
}

data class SkinEditState(
    var model:SkinModel=SkinModel.CLASSIC,
    var part:SkinPart=SkinPart.HEAD,
    var face:SkinFace=SkinFace.FRONT,
    var layer:SkinLayer=SkinLayer.BASE,
    var tool:SkinTool=SkinTool.BRUSH,
    var color:Int=0xff35b4e4.toInt(),
    var size:Int=1,
    var mirror:Boolean=false,
    var outerVisible:Boolean=true,
    var paint3D:Boolean=false,
    var atlas:Boolean=false,
    var yaw:Float=25f,
    var pitch:Float=-10f,
    var zoom:Float=1f
) {
    fun id()=SkinFaceId(part,face,layer)
    fun select(id:SkinFaceId){part=id.part;face=id.face;layer=id.layer;if(layer==SkinLayer.OUTER)outerVisible=true}
}
