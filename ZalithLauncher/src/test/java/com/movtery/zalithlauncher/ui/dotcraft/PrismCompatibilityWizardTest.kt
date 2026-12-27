package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.utils.path.PathManager
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.feature.graphics.CompatibilityAdvisor
import com.movtery.zalithlauncher.feature.graphics.CompatibilityAdvisorTest
import com.movtery.zalithlauncher.feature.graphics.CompatibilityOverrides
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionConfig
import com.movtery.zalithlauncher.feature.version.VersionsManager
import net.kdt.pojavlaunch.services.GameService
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="ru-w720dp-h360dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismCompatibilityWizardTest {
    private fun views(v:View):List<View> = listOf(v)+if(v is ViewGroup)(0 until v.childCount).flatMap{views(v.getChildAt(it))}else emptyList()
    @Test fun actualWizardShowsReasonAndOnlyChangesOnConfirmThenRestores(){
        val ctl=Robolectric.buildActivity(Activity::class.java)
        val activity=ctl.get();activity.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        val app=activity.application
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app)
        Settings.refreshSettings()
        GameService.setActive(false)
        // The real mutation guard includes VersionsManager’s short refresh cooldown.
        // Robolectric starts wall clock near zero, so advance beyond the cooldown.
        shadowOf(Looper.getMainLooper()).idleFor(600,TimeUnit.MILLISECONDS)
        val home=File(activity.cacheDir,"versions").apply{mkdirs()}
        val folder=File(home,"Fixture26.3").apply{mkdirs()}
        val config=VersionConfig(folder,javaDir="Internal-21",renderer="GL4ES-id",driver="Turnip")
        val v=Version(home.absolutePath,folder.absolutePath,config,true)
        val saved=File(VersionsManager.getZalithVersionPath(v).apply{mkdirs()},"VersionConfig.json")
        saved.writeText("""{"javaDir":"Internal-21","renderer":"GL4ES-id","driver":"Turnip","futureKey":"preserve"}""")
        assertTrue("Fixture must be outside version refresh cooldown", VersionsManager.canRefresh())
        assertTrue("Fixture profile must be writable and idle", CompatibilityOverrides.canMutate(v))
        val fixture=CompatibilityAdvisorTest.fixture()
        val dialog=PrismCompatibilityWizard.show(activity,v,{
            val current=CompatibilityAdvisor.Overrides.from(it)
            CompatibilityAdvisor.recommend(fixture.copy(stored=current,effectiveRenderer=it.getRenderer(),effectiveDriver=it.getDriver()))
        },{it.run()})
        try{
            shadowOf(Looper.getMainLooper()).idle()
            val root=dialog.window!!.decorView
            fun text()=views(root).filterIsInstance<TextView>().joinToString("\n"){it.text.toString()}
            assertTrue(text().contains("Подбор Java"))
            assertTrue(text().contains("Adreno 829"))
            assertTrue(text().contains("экспериментальны"))
            assertEquals("Turnip",config.getDriver())
            val captureWidth=540;val captureHeight=345
            root.measure(View.MeasureSpec.makeMeasureSpec(captureWidth,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(captureHeight,View.MeasureSpec.EXACTLY))
            root.layout(0,0,captureWidth,captureHeight)
            System.getProperty("dotcraft.visual.dir")?.let{dir->
                val bitmap=Bitmap.createBitmap(captureWidth,captureHeight,Bitmap.Config.ARGB_8888)
                root.draw(Canvas(bitmap));File(dir,"prism-compatibility-wizard-ru.png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
            }
            val apply=views(root).filterIsInstance<Button>().first{it.text.toString()=="Применить рекомендацию"}
            assertTrue(apply.isEnabled)
            assertTrue(apply.performClick())
            shadowOf(Looper.getMainLooper()).idle()
            // The profile remains unchanged until the user actually approves.
            assertEquals("Turnip",config.getDriver())
            // AndroidX dialogs have their own Window; the latest Robolectric window contains the confirmation.
            val confirm=org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
            confirm.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("System Vulkan",config.getDriver())
            assertEquals("",config.getJavaDir())
            assertTrue(saved.readText().contains("preserve"))
            val rollback=views(root).filterIsInstance<Button>().first{it.text.toString()=="Вернуть предыдущие параметры"}
            assertTrue(rollback.isEnabled)
            assertTrue(rollback.performClick())
            shadowOf(Looper.getMainLooper()).idle()
            val restore=org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
            restore.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("Turnip",config.getDriver())
            assertEquals("Internal-21",config.getJavaDir())
            assertNull(CompatibilityOverrides.history(activity,v))
        }finally{
            GameService.setActive(false)
            dialog.dismiss();ctl.pause().stop().destroy()
        }
    }
}
