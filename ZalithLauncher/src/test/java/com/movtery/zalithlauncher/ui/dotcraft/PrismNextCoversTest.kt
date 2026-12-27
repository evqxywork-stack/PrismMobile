package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismNextCoversTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private fun png(width:Int,height:Int,color:Int):ByteArray {
        val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
        return try{
            bitmap.eraseColor(color)
            ByteArrayOutputStream().use{out->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));out.toByteArray()
            }
        }finally{bitmap.recycle()}
    }

    @Test fun normalizedCoverPersistsAndCacheReflectsReplacement(){
        val id="Сборка 1.21.1"
        try{
            assertTrue(PrismNextCovers.importCover(app,id,ByteArrayInputStream(png(1920,1080,Color.BLUE))))
            val first=PrismNextCovers.load(app,id)!!
            assertEquals(640,first.width);assertEquals(360,first.height)
            assertEquals(Color.BLUE,first.getPixel(320,180))
            assertSame(first,PrismNextCovers.load(app,id))
            PrismNextCovers.clearMemoryCacheForTest()
            val restored=PrismNextCovers.load(app,id)!!
            assertNotSame(first,restored);assertEquals(Color.BLUE,restored.getPixel(320,180))
            assertTrue(PrismNextCovers.importCover(app,id,ByteArrayInputStream(png(640,360,Color.RED))))
            val second=PrismNextCovers.load(app,id)!!
            assertNotSame(first,second);assertEquals(Color.RED,second.getPixel(320,180))
            assertTrue(PrismNextCovers.remove(app,id));assertNull(PrismNextCovers.load(app,id))
        }finally{PrismNextCovers.remove(app,id)}
    }

    @Test fun invalidAndOversizedInputsPreserveOldCoverAndAreClosed(){
        val id="preserve-cover"
        try{
            assertTrue(PrismNextCovers.importCover(app,id,ByteArrayInputStream(png(80,40,Color.GREEN))))
            var closed=false
            val invalid=object:ByteArrayInputStream("not an image".toByteArray()){
                override fun close(){closed=true;super.close()}
            }
            assertFalse(PrismNextCovers.importCover(app,id,invalid));assertTrue(closed)
            assertEquals(Color.GREEN,PrismNextCovers.load(app,id)!!.getPixel(10,10))
            var remaining=PrismNextCovers.MAX_INPUT_BYTES+1
            var largeClosed=false
            val large=object:InputStream(){
                override fun read():Int {if(remaining<=0)return -1;remaining--;return 0}
                override fun read(b:ByteArray,off:Int,len:Int):Int{
                    if(remaining<=0)return -1
                    val count=minOf(remaining,len.toLong()).toInt()
                    java.util.Arrays.fill(b,off,off+count,0.toByte())
                    remaining-=count
                    return count
                }
                override fun close(){largeClosed=true}
            }
            assertFalse(PrismNextCovers.importCover(app,id,large));assertTrue(largeClosed)
            assertEquals(Color.GREEN,PrismNextCovers.load(app,id)!!.getPixel(10,10))
            val folder=File(app.filesDir,"prism-next-assets-v1")
            assertFalse(folder.listFiles().orEmpty().any{it.name.endsWith(".tmp")})
        }finally{PrismNextCovers.remove(app,id)}
    }

    @Test fun backdropHasSeparateNamespaceAndUnsafeIdsAreRejected(){
        val id="backdrop"
        try{
            for(bad in listOf("",".","..","../escape","a/b","a\\b","bad\u0000id","x".repeat(257))){
                assertFalse(PrismNextCovers.importCover(app,bad,ByteArrayInputStream(png(20,20,Color.RED))))
                assertFalse(PrismNextCovers.remove(app,bad))
                assertNull(PrismNextCovers.load(app,bad))
            }
            assertTrue(PrismNextCovers.importCover(app,id,ByteArrayInputStream(png(60,40,Color.RED))))
            assertTrue(PrismNextCovers.importBackdrop(app,ByteArrayInputStream(png(1600,900,Color.BLUE))))
            val background=PrismNextCovers.loadBackdrop(app)!!
            assertEquals(1280,background.width);assertEquals(720,background.height)
            assertEquals(Color.BLUE,background.getPixel(320,200))
            assertEquals(Color.RED,PrismNextCovers.load(app,id)!!.getPixel(20,20))
            assertTrue(PrismNextCovers.removeBackdrop(app));assertNull(PrismNextCovers.loadBackdrop(app))
            assertNotNull(PrismNextCovers.load(app,id))
        }finally{PrismNextCovers.remove(app,id);PrismNextCovers.removeBackdrop(app)}
    }

    @Test fun newestValidScreenshotIsReadOnlyAndLinksAreIgnored(){
        val folder=File(app.cacheDir,"next-preview-test").apply{mkdirs()}
        val outside=File(app.cacheDir,"outside-cover.png")
        val first=File(folder,"one.png")
        val second=File(folder,"two.png")
        val invalid=File(folder,"invalid.png")
        val symlink=File(folder,"linked.png")
        try{
            first.writeBytes(png(80,60,Color.RED));second.writeBytes(png(100,50,Color.BLUE))
            invalid.writeText("not a screenshot")
            outside.writeBytes(png(80,60,Color.GREEN))
            assertTrue(first.setLastModified(1000));assertTrue(second.setLastModified(2000));assertTrue(invalid.setLastModified(3000))
            Files.createSymbolicLink(symlink.toPath(),outside.toPath())
            val before=second.readBytes()
            val preview=PrismNextCovers.recentScreenshot(folder)!!
            assertEquals(Color.BLUE,preview.getPixel(15,15))
            assertSame(preview,PrismNextCovers.recentScreenshot(folder))
            assertArrayEquals(before,second.readBytes())
            assertTrue(Files.isSymbolicLink(symlink.toPath()))
        }finally{
            // Delete the symbolic link itself, never follow it.
            Files.deleteIfExists(symlink.toPath());folder.deleteRecursively();outside.delete()
        }
    }
}
