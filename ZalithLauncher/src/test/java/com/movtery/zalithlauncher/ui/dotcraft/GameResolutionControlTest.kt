package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.setting.AllSettings as S
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.ui.fragment.SettingsFragment
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.Tools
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
@Config(sdk=[34], application=Application::class, qualifiers="en-w946dp-h750dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GameResolutionControlTest {
    private fun find(view:View, description:String):View? {
        if (view.contentDescription == description) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i), description)?.let{return it}
        return null
    }

    @Test fun customResolutionDialogPersistsExactValuesAndStretchAndRejectsBadInput() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir = app.cacheDir.absolutePath
        PathManager.initContextConstants(app)
        File(PathManager.DIR_ACCOUNT_NEW).mkdirs()
        File(PathManager.DIR_MULTIRT_HOME).mkdirs()
        Settings.refreshSettings()
        Settings.Manager.put(S.customResolutionEnabled.key, false)
            .put(S.customResolutionWidth, 1920).put(S.customResolutionHeight, 1080)
            .put(S.stretchGameResolution, false).save()

        val ctl = Robolectric.buildActivity(FragmentActivity::class.java)
        val host = ctl.get()
        host.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        val frame = FrameLayout(host).apply { id=9876 }
        host.setContentView(frame)
        ContextExecutor.setActivity(host)
        Tools.currentDisplayMetrics = host.resources.displayMetrics
        val fragment = SettingsFragment().apply {
            arguments = Bundle().apply { putInt("dotcraft_settings_page", if(PrismAppearance.isNova(ApplicationProvider.getApplicationContext<Application>())) 4 else 1) }
        }
        host.supportFragmentManager.beginTransaction().replace(9876, fragment).commitNow()
        shadowOf(Looper.getMainLooper()).idle()
        fun open(): AlertDialog {
            assertTrue(find(fragment.requireView(), "Custom game resolution")!!.performClick())
            shadowOf(Looper.getMainLooper()).idle()
            return ShadowDialog.getLatestDialog() as AlertDialog
        }
        fun width(dialog: AlertDialog) = find(dialog.window!!.decorView, "Render width") as EditText
        fun height(dialog: AlertDialog) = find(dialog.window!!.decorView, "Render height") as EditText
        fun stretch(dialog: AlertDialog) = find(dialog.window!!.decorView, "Stretch game") as CheckBox

        try {
            var dialog = open()
            (find(dialog.window!!.decorView, "Enable custom resolution") as CheckBox).isChecked = true
            width(dialog).setText("1920")
            height(dialog).setText("1080")
            stretch(dialog).isChecked = true
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            Settings.refreshSettings()
            assertTrue(S.customResolutionEnabled.getValue())
            assertEquals(1920, S.customResolutionWidth.getValue())
            assertEquals(1080, S.customResolutionHeight.getValue())
            assertTrue(S.stretchGameResolution.getValue())

            dialog = open()
            assertTrue(stretch(dialog).isChecked)
            width(dialog).setText("9999999")
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            assertTrue(dialog.isShowing)
            Settings.refreshSettings()
            assertEquals(1920, S.customResolutionWidth.getValue())
            width(dialog).setText("1600"); height(dialog).setText("900")
            stretch(dialog).isChecked = false
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            Settings.refreshSettings()
            assertEquals(1600, S.customResolutionWidth.getValue())
            assertEquals(900, S.customResolutionHeight.getValue())
            assertFalse(S.stretchGameResolution.getValue())

            dialog = open()
            (find(dialog.window!!.decorView, "Enable custom resolution") as CheckBox).isChecked = false
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            Settings.refreshSettings()
            assertFalse(S.customResolutionEnabled.getValue())
            assertEquals(1600, S.customResolutionWidth.getValue())
        } finally {
            Settings.Manager.put(S.customResolutionEnabled.key, false)
                .put(S.customResolutionWidth, 1920).put(S.customResolutionHeight, 1080)
                .put(S.stretchGameResolution, false).save()
            ctl.pause().stop().destroy()
        }
    }
}
