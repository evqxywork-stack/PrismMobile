package com.movtery.zalithlauncher.feature.skins

import android.app.Application
import android.graphics.Bitmap
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SkinFilesTest{
    @get:Rule val folder=TemporaryFolder()
    @Test fun pngRoundTripPreservesRealTextureAndTransparentLayer(){
        val pixels=SkinLayout.blank(SkinModel.CLASSIC)
        val outer=SkinLayout.rect(SkinFaceId(SkinPart.HEAD,SkinFace.FRONT,SkinLayer.OUTER),SkinModel.CLASSIC)
        pixels[outer.y*64+outer.x]=0xffee3737.toInt()
        val out=ByteArrayOutputStream();SkinPng.encode(pixels,out)
        val (decoded,legacy)=SkinPng.decode(ByteArrayInputStream(out.toByteArray()))
        assertFalse(legacy);assertArrayEquals(pixels,decoded)
        assertEquals(0,decoded[outer.y*64+outer.x+1])
    }
    @Test fun legacyPngDecodesAndInvalidInputsAreRejected(){
        val bitmap=Bitmap.createBitmap(64,32,Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xff579acc.toInt());val out=ByteArrayOutputStream();bitmap.compress(Bitmap.CompressFormat.PNG,100,out);bitmap.recycle()
        val (pixels,legacy)=SkinPng.decode(out.toByteArray().inputStream());assertTrue(legacy);assertEquals(4096,pixels.size)
        assertThrows(IllegalArgumentException::class.java){SkinPng.decode(ByteArray(12).inputStream())}
        assertThrows(IllegalArgumentException::class.java){SkinPng.decode(ByteArray(1_048_577).inputStream())}
        val invalid=Bitmap.createBitmap(128,128,Bitmap.Config.ARGB_8888);val data=ByteArrayOutputStream();invalid.compress(Bitmap.CompressFormat.PNG,100,data);invalid.recycle()
        assertThrows(IllegalArgumentException::class.java){SkinPng.decode(data.toByteArray().inputStream())}
    }
    @Test fun savedSkinNamesNeverOverwriteAndDraftRestoresModelAndPixels(){
        val library=SkinLibrary(folder.newFolder("studio"));assertNull(library.loadDraft())
        val classic=SkinLayout.blank(SkinModel.CLASSIC);val slim=SkinLayout.blank(SkinModel.SLIM)
        library.saveDraft(slim,SkinModel.SLIM)
        assertEquals(SkinModel.SLIM,library.loadDraft()!!.model);assertArrayEquals(slim,library.loadDraft()!!.pixels)
        val a=library.save("Мой скин",classic,SkinModel.CLASSIC)
        val b=library.save("Мой скин",slim,SkinModel.SLIM)
        assertNotEquals(a.file,b.file);assertEquals(2,library.list().size)
        assertArrayEquals(classic,library.open(a).pixels);assertEquals(SkinModel.SLIM,library.open(b).model);assertArrayEquals(slim,library.open(b).pixels)
        assertThrows(IllegalArgumentException::class.java){library.save("../account",classic,SkinModel.CLASSIC)}
    }
}
