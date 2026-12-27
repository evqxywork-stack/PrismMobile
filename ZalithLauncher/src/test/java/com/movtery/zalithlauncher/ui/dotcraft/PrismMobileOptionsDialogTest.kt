package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.feature.mobile.PrismMobileOptions
import com.movtery.zalithlauncher.utils.path.PathManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w360dp-h720dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismMobileOptionsDialogTest {
    private fun findText(view:View,wanted:String):View?{
        if(view is TextView&&view.text.toString().contains(wanted))return view
        if(view is ViewGroup) for(i in 0 until view.childCount)findText(view.getChildAt(i),wanted)?.let{return it}
        return null
    }
    @Test fun realRussianPortraitEntryShowsHardwareSettingsAndDoesNotInventDisplayModes(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app)
        Settings.refreshSettings()
        val host=Robolectric.buildActivity(FragmentActivity::class.java).let{
            it.get().setTheme(R.style.AppTheme)
            it.create().start().resume().visible().get()
        }
        try{
            PrismMobileOptionsDialog.show(host)
            host.supportFragmentManager.executePendingTransactions()
            shadowOf(Looper.getMainLooper()).idle()
            val modal=host.supportFragmentManager.findFragmentByTag(PrismMobileOptionsDialog.TAG) as PrismMobileOptionsDialog
            val decor=modal.dialog!!.window!!.decorView
            assertNotNull(findText(decor,"Частота обновления экрана"))
            assertNotNull(findText(decor,"Автоматически (система / профиль)"))
            assertNotNull(findText(decor,"Безопасный подбор ОЗУ"))
            assertNotNull(findText(decor,"Питание и нагрев"))
            assertNotNull(findText(decor,"Экономия батареи (до 30 FPS)"))
            assertNotNull(findText(decor,"Импорт / экспорт профиля настроек"))
            val info=PrismMobileOptions.displayInfo(host)
            info?.rates.orEmpty().forEach{assertNotNull(findText(decor,"$it Гц"))}
            if(144 !in info?.rates.orEmpty())assertNull(findText(decor,"144 Гц"))
            modal.dismissNow()
        } finally {host.finish()}
    }
}
