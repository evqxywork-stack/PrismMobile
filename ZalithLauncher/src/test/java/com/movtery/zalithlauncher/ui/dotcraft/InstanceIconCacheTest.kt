package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InstanceIconCacheTest {
    @Test fun repeatUsesExistingBitmapAndChangedFileIsDecodedAgain(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val dir=File(app.cacheDir,"instance-icon-cache-test").apply{mkdirs()}
        val file=File(dir,"icon.png").apply{writeText("one")}
        var calls=0
        val cache=InstanceIconCache(64*1024){calls++;Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888)}
        try{
            val first=cache.get(file)
            assertNotNull(first);assertSame(first,cache.get(file));assertEquals(1,calls)
            file.writeText("a different length")
            assertNotSame(first,cache.get(file));assertEquals(2,calls)
            file.delete()
            assertNull(cache.get(file))
            assertEquals(2,calls)
            cache.clear();assertEquals(0,cache.bytesForTest())
        }finally{dir.deleteRecursively()}
    }
    @Test fun realDecodeScalesLargeIconAndCacheRemainsBounded(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val dir=File(app.cacheDir,"instance-icon-scaled-test").apply{mkdirs()}
        val file=File(dir,"icon.png")
        val cache=InstanceIconCache(256*1024)
        try{
            Bitmap.createBitmap(1200,600,Bitmap.Config.ARGB_8888).let{bmp->
                file.outputStream().use{assertTrue(bmp.compress(Bitmap.CompressFormat.PNG,100,it))};bmp.recycle()
            }
            val decoded=cache.get(file)!!
            assertTrue(maxOf(decoded.width,decoded.height)<=256)
            assertTrue(cache.bytesForTest()<=256*1024)
            assertSame(decoded,cache.get(file))
        }finally{dir.deleteRecursively()}
    }
}
