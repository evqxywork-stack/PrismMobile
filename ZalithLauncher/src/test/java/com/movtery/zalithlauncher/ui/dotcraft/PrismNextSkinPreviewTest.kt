package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.skins.SkinLayout
import com.movtery.zalithlauncher.feature.skins.SkinLibrary
import com.movtery.zalithlauncher.feature.skins.SkinModel
import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w960dp-h435dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismNextSkinPreviewTest {
    @Test fun draftLoadingNeverMutatesAtomicSidecars() {
        val temp = Files.createTempDirectory("next-skin-readonly").toFile()
        try {
            val root = File(temp, "skin_studio")
            val pixels = SkinLayout.blank(SkinModel.SLIM).also { it[500] = 0xffec6a32.toInt() }
            SkinLibrary(root).saveDraft(pixels, SkinModel.SLIM)
            val draft = File(root, "draft.v1")
            val previous = draft.readBytes()
            assertTrue(draft.renameTo(File(root, "draft.v1.bak")))
            File(root, "draft.v1.new").writeBytes(byteArrayOf(1,2,3))
            val invalid = byteArrayOf(10,20,30)
            draft.writeBytes(invalid)
            val read = PrismNextSkinSource.readDraft(root)!!
            assertEquals(SkinModel.SLIM, read.model)
            assertArrayEquals(pixels, read.pixels)
            assertArrayEquals(invalid, draft.readBytes())
            assertArrayEquals(previous, File(root, "draft.v1.bak").readBytes())
            assertArrayEquals(byteArrayOf(1,2,3), File(root, "draft.v1.new").readBytes())
            File(root, "draft.v1.bak").delete()
            assertNull(PrismNextSkinSource.readDraft(root))
            assertTrue(File(root, "draft.v1.new").exists())
            assertNull(PrismNextSkinSource.readDraft(File(root,"missing")))
        } finally { temp.deleteRecursively() }
    }

    private fun find(view: View, description: String): View? {
        if (view.contentDescription == description) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) {
            find(view.getChildAt(i), description)?.let { return it }
        }
        return null
    }
    private fun touch(v: View, action: Int, x: Float, y: Float, time: Long) {
        val event = MotionEvent.obtain(0, time, action, x, y, 0)
        try { assertTrue(v.dispatchTouchEvent(event)) } finally { event.recycle() }
    }

    @Test fun compactNativePortraitRotatesWithoutPaintingAndOpensStudio() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        activity.setTheme(R.style.AppTheme)
        try {
            var opened = 0
            val widget = PrismNextSkinPreview(activity) { opened++ }
            activity.setContentView(widget)
            shadowOf(Looper.getMainLooper()).idle()
            widget.measure(View.MeasureSpec.makeMeasureSpec(220, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            widget.layout(0, 0, widget.measuredWidth, widget.measuredHeight)
            val model = widget.preview
            assertTrue(model.width > 100 && model.height >= 150)
            assertFalse(model.state.paint3D)
            val bmp = Bitmap.createBitmap(widget.width, widget.height, Bitmap.Config.ARGB_8888)
            widget.draw(Canvas(bmp))
            bmp.recycle()
            val original = model.document.pixels()
            val oldYaw = model.state.yaw
            val x = model.width / 2f
            val y = model.height / 2f
            touch(model, MotionEvent.ACTION_DOWN, x, y, 1)
            touch(model, MotionEvent.ACTION_MOVE, x+35f, y, 2)
            touch(model, MotionEvent.ACTION_UP, x+35f, y, 3)
            assertNotEquals(oldYaw, model.state.yaw)
            assertArrayEquals(original, model.document.pixels())
            assertFalse(model.document.canUndo)
            assertTrue(find(widget,"Сбросить вращение и масштаб скина")!!.performClick())
            assertEquals(25f, model.state.yaw, 0f)
            assertEquals(1f, model.state.zoom, 0f)
            val open = find(widget,"Открыть студию скинов")!!
            assertTrue(open.height >= 44)
            assertTrue(open.performClick())
            assertEquals(1, opened)
        } finally { controller.pause().stop().destroy() }
    }
}
