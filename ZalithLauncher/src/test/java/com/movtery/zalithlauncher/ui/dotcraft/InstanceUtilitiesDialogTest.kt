package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.widget.ScrollView
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w720dp-h360dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InstanceUtilitiesDialogTest {
    private fun capture(view: View, name: String) {
        val dir = System.getProperty("dotcraft.visual.dir") ?: return
        val w = View.MeasureSpec.makeMeasureSpec(580, View.MeasureSpec.EXACTLY)
        val h = View.MeasureSpec.makeMeasureSpec(350, View.MeasureSpec.AT_MOST)
        repeat(2) {
            view.measure(w, h)
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            shadowOf(Looper.getMainLooper()).idle()
        }
        check(view.measuredWidth > 0 && view.measuredHeight > 0)
        val bitmap = Bitmap.createBitmap(view.measuredWidth, view.measuredHeight, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(dir, name).outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()
    }

    private fun find(view: View, text: String): View? {
        if (view is TextView && view.text.toString() == text) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i), text)?.let { return it }
        return null
    }

    @Test fun productionEntryShowsSelectedWorldAndSafeRestoreActions() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val game = File(app.cacheDir, "utility-test-game").apply { mkdirs() }
        val world = File(game, "saves/Тестовый мир").apply { mkdirs(); File(this, "level.dat").writeText("dummy") }
        val ctl = Robolectric.buildActivity(FragmentActivity::class.java)
        val activity = ctl.get(); activity.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        try {
            val owner = Fragment()
            activity.supportFragmentManager.beginTransaction().add(owner, "utility-owner").commitNow()
            InstanceUtilitiesDialog.show(owner, game, world.name)
            activity.supportFragmentManager.executePendingTransactions()
            shadowOf(Looper.getMainLooper()).idle()
            val dialog = activity.supportFragmentManager.findFragmentByTag(InstanceUtilitiesDialog.TAG) as InstanceUtilitiesDialog
            val decor = dialog.requireDialog().window!!.decorView
            assertNotNull(find(decor, "Тестовый мир"))
            assertNotNull(find(decor, "Хранилище"))
            assertFalse(find(decor, "Восстановить отдельный мир")!!.isEnabled)
            assertFalse(find(decor, "Экспорт ZIP")!!.isEnabled)
            capture(decor, "prism-native-world-backups.png")
            val primary = find(decor, "Создать ZIP-копию")!!
            var ancestor = primary.parent
            while (ancestor != null && ancestor !is ScrollView) ancestor = ancestor.parent
            val scroll = ancestor as ScrollView
            val bounds = Rect(0, 0, primary.width, primary.height)
            scroll.offsetDescendantRectToMyCoords(primary, bounds)
            assertTrue("Primary action must be fully visible in initial landscape: $bounds / ${scroll.height}",
                bounds.top >= scroll.scrollY && bounds.bottom <= scroll.scrollY + scroll.height)
            assertTrue(primary.performClick())
            shadowOf(Looper.getMainLooper()).idle()
            val confirm = ShadowDialog.getLatestDialog().window!!.decorView
            assertNotNull(find(confirm, "Создать копию мира?"))
            assertTrue(File(world, "level.dat").isFile)
            assertTrue(com.movtery.zalithlauncher.feature.world.WorldArchives.listBackups(
                com.movtery.zalithlauncher.feature.world.WorldArchives.backupDirectory(activity, game)).isEmpty())
        } finally {
            ctl.pause().stop().destroy()
            game.deleteRecursively()
        }
    }
}
