package com.movtery.zalithlauncher.feature.skins

import kotlin.math.*

data class SkinVertex(val x:Float,val y:Float,val z:Float)
data class SkinScreenPoint(val x:Float,val y:Float,val z:Float)
data class SkinHit(val id:SkinFaceId,val x:Int,val y:Int,val depth:Float)
data class SkinProjectedFace(val id:SkinFaceId,val uv:SkinRect,val corners:List<SkinScreenPoint>) {
    val depth=corners.sumOf{it.z.toDouble()}.toFloat()/4f
    private val a=corners[0]
    private val b=corners[1]
    private val d=corners[3]
    val area=(b.x-a.x)*(d.y-a.y)-(b.y-a.y)*(d.x-a.x)
    fun hit(x:Float,y:Float):SkinHit?{
        if(abs(area)<0.0001f)return null
        val vx=x-a.x;val vy=y-a.y
        val u=(vx*(d.y-a.y)-vy*(d.x-a.x))/area
        val v=((b.x-a.x)*vy-(b.y-a.y)*vx)/area
        if(u<0f||u>1f||v<0f||v>1f)return null
        val px=uv.x+floor(u*uv.width).toInt().coerceIn(0,uv.width-1)
        val py=uv.y+floor(v*uv.height).toInt().coerceIn(0,uv.height-1)
        return SkinHit(id,px,py,a.z+u*(b.z-a.z)+v*(d.z-a.z))
    }
}

/** Real orthographic cuboid geometry with Minecraft-face UV coordinates. */
object SkinMesh {
    private data class Box(val x0:Float,val y0:Float,val z0:Float,val x1:Float,val y1:Float,val z1:Float) {
        fun inflate(by:Float)=Box(x0-by,y0-by,z0-by,x1+by,y1+by,z1+by)
        fun face(f:SkinFace):List<SkinVertex>{
            fun v(x:Float,y:Float,z:Float)=SkinVertex(x,y,z)
            return when(f){
                SkinFace.FRONT->listOf(v(x0,y0,z1),v(x1,y0,z1),v(x1,y1,z1),v(x0,y1,z1))
                SkinFace.BACK->listOf(v(x1,y0,z0),v(x0,y0,z0),v(x0,y1,z0),v(x1,y1,z0))
                SkinFace.RIGHT->listOf(v(x0,y0,z0),v(x0,y0,z1),v(x0,y1,z1),v(x0,y1,z0))
                SkinFace.LEFT->listOf(v(x1,y0,z1),v(x1,y0,z0),v(x1,y1,z0),v(x1,y1,z1))
                SkinFace.TOP->listOf(v(x0,y0,z0),v(x1,y0,z0),v(x1,y0,z1),v(x0,y0,z1))
                SkinFace.BOTTOM->listOf(v(x0,y1,z1),v(x1,y1,z1),v(x1,y1,z0),v(x0,y1,z0))
            }
        }
    }
    private fun box(part:SkinPart,model:SkinModel):Box{
        val arm=SkinLayout.dimensions(SkinPart.RIGHT_ARM,model).width.toFloat()
        return when(part){
            SkinPart.HEAD->Box(-4f,0f,-4f,4f,8f,4f)
            SkinPart.BODY->Box(-4f,8f,-2f,4f,20f,2f)
            SkinPart.RIGHT_ARM->Box(-4f-arm,8f,-2f,-4f,20f,2f)
            SkinPart.LEFT_ARM->Box(4f,8f,-2f,4f+arm,20f,2f)
            SkinPart.RIGHT_LEG->Box(-4f,20f,-2f,0f,32f,2f)
            SkinPart.LEFT_LEG->Box(0f,20f,-2f,4f,32f,2f)
        }
    }
    fun project(model:SkinModel,yaw:Float,pitch:Float,w:Float,h:Float,zoom:Float=1f,outer:Boolean=true):List<SkinProjectedFace> {
        if(w<=0f||h<=0f||!w.isFinite()||!h.isFinite())return emptyList()
        val ya=(if(yaw.isFinite())yaw else 0f)*PI.toFloat()/180f
        val pi=(if(pitch.isFinite())pitch.coerceIn(-85f,85f) else 0f)*PI.toFloat()/180f
        val cy=cos(ya);val sy=sin(ya);val cp=cos(pi);val sp=sin(pi)
        val scale=min(w/22f,h/36f)*(if(zoom.isFinite())zoom.coerceIn(.6f,2.4f) else 1f)
        fun point(v:SkinVertex):SkinScreenPoint{
            val y=v.y-16f;val x=cy*v.x+sy*v.z;val z=-sy*v.x+cy*v.z
            return SkinScreenPoint(w/2+x*scale,h/2+(y*cp-z*sp)*scale,y*sp+z*cp)
        }
        val list=ArrayList<SkinProjectedFace>()
        for(id in SkinLayout.ids()){
            if(id.layer==SkinLayer.OUTER&&!outer)continue
            val base=box(id.part,model)
            val bounds=if(id.layer==SkinLayer.OUTER)base.inflate(if(id.part==SkinPart.HEAD).5f else .25f)else base
            val face=SkinProjectedFace(id,SkinLayout.rect(id,model),bounds.face(id.face).map(::point))
            if(face.area>0.001f)list+=face
        }
        return list.sortedWith(compareBy<SkinProjectedFace>{it.depth}.thenBy{it.id.layer.ordinal})
    }
    fun hit(faces:List<SkinProjectedFace>,x:Float,y:Float,layer:SkinLayer):SkinHit?=
        faces.asSequence().filter{it.id.layer==layer}.mapNotNull{it.hit(x,y)}.maxByOrNull{it.depth}
}
