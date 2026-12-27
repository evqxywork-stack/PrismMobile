package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.transfer.InstanceSnapshots
import com.movtery.zalithlauncher.feature.transfer.PortableTransfer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w960dp-h435dp-land-mdpi")
class PrismSnapshotsEntryTest {
    private fun find(view: View, label: String): View? {
        if (view is TextView && view.text.toString() == label) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i), label)?.let { return it }
        return null
    }

    @Test fun archivedInstanceCanBeRecoveredOrExportedWhenNoSourceIsSelected() {
        val ctl = Robolectric.buildActivity(FragmentActivity::class.java)
        val a = ctl.get(); a.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        val v = File(a.filesDir, "snapshot-source/demo").apply { mkdirs() }
        File(v, "demo.json").writeText("""{"id":"demo","inheritsFrom":"1.21.1"}""")
        val root = File(a.filesDir, "instance-snapshots")
        val snap = InstanceSnapshots.create(root, PortableTransfer.Source("demo", v, v, includeWorlds = false))
        v.deleteRecursively()
        val owner = Fragment()
        a.supportFragmentManager.beginTransaction().add(owner, "owner").commitNow()
        try {
            PrismInstanceSnapshotsDialog.show(owner, null)
            a.supportFragmentManager.executePendingTransactions(); shadowOf(Looper.getMainLooper()).idle()
            val dialog = a.supportFragmentManager.findFragmentByTag(PrismInstanceSnapshotsDialog.TAG) as PrismInstanceSnapshotsDialog
            val view = dialog.requireDialog().window!!.decorView
            assertFalse(find(view, "Создать снимок")!!.isEnabled)
            assertTrue(find(view, "Восстановить отдельную сборку")!!.isEnabled)
            assertTrue(find(view, "Удалить выбранный снимок")!!.performClick())
            val confirm = ShadowDialog.getLatestDialog() as AlertDialog
            assertNotNull(find(confirm.window!!.decorView, "Удалить снимок?"))
            confirm.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(File(root, snap.name).isFile)
            assertTrue(find(view, "Экспорт в файл или облако…")!!.performClick())
            val picker = shadowOf(a).nextStartedActivityForResult
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, picker.intent.action)
            assertEquals("application/zip", picker.intent.type)
            assertEquals(snap.name, picker.intent.getStringExtra(Intent.EXTRA_TITLE))
        } finally { ctl.pause().stop().destroy() }
    }
}
