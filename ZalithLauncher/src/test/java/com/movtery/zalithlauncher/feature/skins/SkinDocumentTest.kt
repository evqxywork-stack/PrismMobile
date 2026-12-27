package com.movtery.zalithlauncher.feature.skins

import org.junit.Assert.*
import org.junit.Test

class SkinDocumentTest {
    private val id=SkinFaceId(SkinPart.HEAD,SkinFace.FRONT,SkinLayer.BASE)
    private val red=0xffe62030.toInt()
    private val blue=0xff1261de.toInt()

    @Test fun atlasFacesAreNonOverlappingAndInBoundsForBothModels(){
        for(model in SkinModel.entries){
            val occupied=BooleanArray(4096)
            for(face in SkinLayout.ids()){
                val r=SkinLayout.rect(face,model)
                for(y in r.y until r.y+r.height)for(x in r.x until r.x+r.width){
                    assertFalse("Overlapping UV at $face $x,$y",occupied[y*64+x])
                    occupied[y*64+x]=true
                    assertEquals(face,SkinLayout.at(x,y,model))
                }
            }
        }
        assertEquals(SkinRect(8,8,8,8),SkinLayout.rect(id,SkinModel.CLASSIC))
        assertEquals(SkinRect(40,8,8,8),SkinLayout.rect(id.copy(layer=SkinLayer.OUTER),SkinModel.CLASSIC))
        assertEquals(3,SkinLayout.rect(SkinFaceId(SkinPart.LEFT_ARM,SkinFace.FRONT,SkinLayer.BASE),SkinModel.SLIM).width)
    }
    @Test fun legacyImportMirrorsOppositeSidesAndLeavesOuterLimbsTransparent(){
        val legacy=IntArray(2048){0xff000000.toInt() or it}
        val expanded=SkinLayout.convertLegacy(legacy)
        assertArrayEquals(legacy,expanded.copyOfRange(0,2048))
        for((right,left) in listOf(SkinPart.RIGHT_ARM to SkinPart.LEFT_ARM,SkinPart.RIGHT_LEG to SkinPart.LEFT_LEG)){
            for(face in SkinFace.entries){
                val srcFace=when(face){SkinFace.LEFT->SkinFace.RIGHT;SkinFace.RIGHT->SkinFace.LEFT;else->face}
                val r=SkinLayout.rect(SkinFaceId(right,srcFace,SkinLayer.BASE),SkinModel.CLASSIC)
                val l=SkinLayout.rect(SkinFaceId(left,face,SkinLayer.BASE),SkinModel.CLASSIC)
                for(y in 0 until l.height)for(x in 0 until l.width)assertEquals(legacy[(r.y+y)*64+r.x+r.width-1-x],expanded[(l.y+y)*64+l.x+x])
                val outer=SkinLayout.rect(SkinFaceId(left,face,SkinLayer.OUTER),SkinModel.CLASSIC)
                for(y in outer.y until outer.y+outer.height)for(x in outer.x until outer.x+outer.width)assertEquals(0,expanded[y*64+x])
            }
        }
    }
    @Test fun brushClipsToFaceMirrorAndUndoIsOneStroke(){
        val doc=SkinDocument(IntArray(4096));val r=SkinLayout.rect(id,SkinModel.CLASSIC)
        doc.begin();doc.dab(r,r.x,r.y,red,5,true);doc.line(r,r.x,r.y,r.x+r.width-1,r.y+r.height-1,red,1);assertTrue(doc.finish())
        assertEquals(red,doc.pixel(r.x,r.y));assertEquals(red,doc.pixel(r.x+r.width-1,r.y));assertEquals(red,doc.pixel(r.x+4,r.y+4))
        assertEquals(0,doc.pixel(r.x-1,r.y));assertEquals(0,doc.pixel(r.x,r.y-1))
        assertTrue(doc.undo());assertTrue(doc.pixels().all{it==0});assertFalse(doc.canUndo)
        assertTrue(doc.redo());assertEquals(red,doc.pixel(r.x,r.y))
    }
    @Test fun fillIsBoundedByColorAndFaceAndNewStrokeClearsRedo(){
        val doc=SkinDocument(IntArray(4096));val r=SkinLayout.rect(id,SkinModel.CLASSIC)
        doc.begin();doc.line(r,r.x+3,r.y,r.x+3,r.y+r.height-1,blue);doc.finish()
        doc.begin();doc.fill(r,r.x,r.y,red);doc.finish()
        assertEquals(red,doc.pixel(r.x+2,r.y+3));assertEquals(blue,doc.pixel(r.x+3,r.y+3));assertEquals(0,doc.pixel(r.x+4,r.y+3));assertEquals(0,doc.pixel(r.x-1,r.y))
        assertTrue(doc.undo());assertTrue(doc.canRedo)
        doc.begin();doc.dab(r,r.x,r.y,blue);doc.finish();assertFalse(doc.canRedo)
        assertEquals(blue,doc.pixel(r.x,r.y))
        doc.begin();doc.dab(r,r.x,r.y,0);doc.finish();assertEquals(0,doc.pixel(r.x,r.y))
    }
    @Test fun noOpDoesNotCreateUndoAndHistoryIsBounded(){
        val doc=SkinDocument(IntArray(4096));val r=SkinLayout.rect(id,SkinModel.CLASSIC)
        doc.begin();doc.dab(r,r.x,r.y,0);assertFalse(doc.finish());assertFalse(doc.canUndo)
        repeat(50){n->doc.begin();doc.dab(r,r.x,r.y,n+1);doc.finish()}
        var n=0;while(doc.undo())n++;assertEquals(40,n)
    }
    @Test fun projectedModelTexturePickingTracksFrontBackSideAndOuterLayer(){
        fun center(f:SkinProjectedFace)=f.corners.map{it.x}.average().toFloat() to f.corners.map{it.y}.average().toFloat()
        for((yaw,side) in listOf(0f to SkinFace.FRONT,180f to SkinFace.BACK,90f to SkinFace.RIGHT,-90f to SkinFace.LEFT)){
            val projected=SkinMesh.project(SkinModel.CLASSIC,yaw,0f,256f,384f,outer=true)
            val chosen=projected.first{it.id==id.copy(face=side)}
            val (x,y)=center(chosen)
            val pick=SkinMesh.hit(projected,x,y,SkinLayer.BASE)!!
            assertEquals(id.copy(face=side),pick.id);assertTrue(chosen.uv.contains(pick.x,pick.y))
            val outer=SkinMesh.hit(projected,x,y,SkinLayer.OUTER)!!
            assertEquals(SkinLayer.OUTER,outer.id.layer);assertEquals(side,outer.id.face);assertTrue(outer.depth>pick.depth)
        }
        val noOuter=SkinMesh.project(SkinModel.SLIM,20f,-20f,256f,384f,outer=false)
        assertTrue(noOuter.isNotEmpty());assertTrue(noOuter.all{it.id.layer==SkinLayer.BASE})
    }
}
