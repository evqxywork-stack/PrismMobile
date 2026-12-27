package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionConfig
import com.movtery.zalithlauncher.feature.version.VersionsManager
import com.movtery.zalithlauncher.feature.world.ModpackWorldProtection
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.utils.path.PathManager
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
@Config(sdk=[34], application=Application::class, qualifiers="ru-w720dp-h360dp-land-mdpi")
class ModpackInstallDialogTest {
    private fun find(view: View, predicate: (View) -> Boolean): View? {
        if (predicate(view)) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i), predicate)?.let { return it }
        return null
    }

    @Test fun explicitSourceEnablesBackupAndRequiresNewDestination() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir = app.cacheDir.absolutePath
        PathManager.initContextConstants(app)
        Settings.refreshSettings()
        val old = VersionsManager.getVersionPath("Old pack")
        old.mkdirs()
        val source = Version(old.parent!!, old.absolutePath, VersionConfig.createIsolation(old), true)
        val ctl = Robolectric.buildActivity(FragmentActivity::class.java)
        val activity = ctl.get(); activity.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        try {
            var result: ModpackWorldProtection.Plan? = null
            val dialog = ModpackInstallDialog.show(activity, old.name, listOf(source)) { result = it; true }
            shadowOf(Looper.getMainLooper()).idle()
            val decor = dialog.window!!.decorView
            val pick = find(decor) { it.contentDescription == "Исходная сборка" }!!
            val backup = find(decor) { it is CheckBox && it.contentDescription == "Автоматические копии миров" } as CheckBox
            assertEquals(View.GONE, backup.visibility)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            assertNull(result)
            assertTrue(dialog.isShowing)
            val name = find(decor) { it is EditText && it.contentDescription == "Имя новой сборки" } as EditText
            name.setText("New pack")
            pick.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val chooser = ShadowDialog.getLatestDialog() as AlertDialog
            chooser.listView.performItemClick(View(chooser.context), 1, 1)
            assertEquals(View.VISIBLE, backup.visibility)
            assertTrue(backup.isChecked)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            assertEquals("New pack", result!!.name)
            assertEquals(old, result!!.source)
            assertTrue(result!!.backup)
            assertFalse(result!!.destination.exists())
            assertTrue(old.isDirectory)
        } finally { ctl.pause().stop().destroy() }
    }
}
