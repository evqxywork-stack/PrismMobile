package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.appearance.LauncherIconManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismBrandingTest {
    private val app=ApplicationProvider.getApplicationContext<Application>()
    private fun image(resource:Int):Bitmap {
        val out=Bitmap.createBitmap(128,128,Bitmap.Config.ARGB_8888)
        app.getDrawable(resource)!!.apply {
            setBounds(0,0,out.width,out.height)
            draw(Canvas(out))
        }
        return out
    }

    @Test fun splitMarkHasTwoFlatSilverFacetsAndTransparentBackground() {
        val bitmap=image(R.drawable.prism_mobile_mark)
        val pixels=IntArray(bitmap.width*bitmap.height)
        bitmap.getPixels(pixels,0,bitmap.width,0,0,bitmap.width,bitmap.height)
        assertTrue(pixels.count { it==Color.rgb(238,240,242) }>100)
        assertTrue(pixels.count { it==Color.rgb(166,176,186) }>100)
        assertEquals(0,Color.alpha(bitmap.getPixel(0,0)))
        assertEquals(0,Color.alpha(bitmap.getPixel(64,64)))
    }

    @Test fun notificationIconHasOnlyWhiteSilhouetteAndTransparency() {
        val bitmap=image(R.drawable.prism_mobile_notification)
        val pixels=IntArray(bitmap.width*bitmap.height)
        bitmap.getPixels(pixels,0,bitmap.width,0,0,bitmap.width,bitmap.height)
        assertTrue(pixels.count { it==Color.WHITE }>100)
        assertTrue(pixels.count { Color.alpha(it)==0 }>40)
        assertTrue(pixels.filter { Color.alpha(it)==255 }.all { it==Color.WHITE })
    }

    @Test fun adaptiveAndAlternateLauncherIconsRemainDistinctAndReal() {
        val standard=app.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val round=app.getDrawable(R.mipmap.ic_launcher_round) as AdaptiveIconDrawable
        assertNotNull(standard.foreground)
        assertNotNull(round.foreground)
        assertEquals(4,LauncherIconManager.Mode.entries.map { it.icon }.distinct().size)
        assertEquals(R.mipmap.ic_launcher,LauncherIconManager.Mode.MOBILE.icon)
        LauncherIconManager.Mode.entries.forEach { assertNotNull(app.getDrawable(it.icon)) }
    }
}
