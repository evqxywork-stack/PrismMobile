package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.appearance.LauncherIconManager
import com.movtery.zalithlauncher.feature.appearance.LauncherIconManager.Mode
import com.movtery.zalithlauncher.ui.activity.SplashActivity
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
@Config(sdk=[34], application=Application::class, qualifiers="ru-w960dp-h435dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LauncherIconControlTest {
    private fun reset(app:Application) {
        Mode.entries.forEach { app.packageManager.setComponentEnabledSetting(LauncherIconManager.component(app,it),PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,PackageManager.DONT_KILL_APP) }
    }
    private fun find(view:View,predicate:(View)->Boolean):View? {
        if(predicate(view))return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),predicate)?.let{return it}
        return null
    }

    @Test fun manifestAliasesSelectRealComponentsWithoutDisablingSplash() {
        val app=ApplicationProvider.getApplicationContext<Application>()
        val pm=app.packageManager
        val splash=ComponentName(app,SplashActivity::class.java)
        reset(app)
        try {
            assertEquals(Mode.MOBILE,LauncherIconManager.current(app))
            // Every icon is supplied by its real manifest alias and targets the same enabled activity.
            Mode.entries.forEach { mode ->
                val info=pm.getActivityInfo(LauncherIconManager.component(app,mode),PackageManager.MATCH_DISABLED_COMPONENTS)
                assertEquals(SplashActivity::class.java.name,info.targetActivity)
                assertEquals(mode.icon,info.iconResource)
                assertTrue(info.exported)
                assertEquals("Prism Mobile",info.loadLabel(pm).toString())
                assertTrue(LauncherIconManager.select(app,mode))
                assertEquals(listOf(mode),LauncherIconManager.enabledModes(app))
                val enabledState=pm.getComponentEnabledSetting(LauncherIconManager.component(app,mode))
                assertTrue(enabledState==PackageManager.COMPONENT_ENABLED_STATE_ENABLED || (mode==Mode.MOBILE && enabledState==PackageManager.COMPONENT_ENABLED_STATE_DEFAULT))
                assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,pm.getComponentEnabledSetting(splash))
                assertNotNull(pm.resolveActivity(Intent(app,SplashActivity::class.java),0))
            }
        }finally{reset(app)}
    }

    @Test fun settingsControlPreviewsAndAppliesActualIcon() {
        val app=ApplicationProvider.getApplicationContext<Application>();reset(app)
        val ctl=Robolectric.buildActivity(Activity::class.java)
        val activity=ctl.get();activity.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        var dialog:AlertDialog?=null
        try {
            val ui=DesktopUi(activity);val host=ui.col();var changed=0
            LauncherIconControl.add(ui,host){changed++};activity.setContentView(host)
            find(host){it is TextView && it.text.toString()=="Выбрать иконку приложения"}!!.performClick()
            val open=ShadowDialog.getLatestDialog() as AlertDialog;dialog=open
            val root=open.window!!.decorView
            val classic=find(root){it.contentDescription?.toString()=="Оригинальная иконка Prism"}!!
            assertFalse(classic.isSelected)
            classic.performClick();assertTrue(classic.isSelected)
            assertEquals(Mode.MOBILE,LauncherIconManager.current(activity)) // Preview does not apply.
            shadowOf(Looper.getMainLooper()).idle()
            val width=540;val height=380
            root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));root.layout(0,0,width,height)
            System.getProperty("dotcraft.visual.dir")?.let { output ->
                val b=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);root.draw(Canvas(b))
                File(output,"prism-launcher-icon-ru.png").outputStream().use{assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it))}
            }
            open.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            assertEquals(Mode.CLASSIC,LauncherIconManager.current(activity));assertEquals(1,changed)
            assertFalse(open.isShowing)
        }finally{dialog?.dismiss();ctl.pause().stop().destroy();reset(app)}
    }
}
