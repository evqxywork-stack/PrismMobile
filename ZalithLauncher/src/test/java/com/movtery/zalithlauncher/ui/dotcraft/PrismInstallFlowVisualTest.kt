package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.databinding.FragmentInstallGameBinding
import com.movtery.zalithlauncher.databinding.FragmentMicrosoftLoginBinding
import com.movtery.zalithlauncher.databinding.FragmentModDownloadBinding
import com.movtery.zalithlauncher.databinding.ViewModActionBarBinding
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.ui.fragment.InstallGameFragment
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w960dp-h435dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismInstallFlowVisualTest {
    @org.junit.Before fun classicFixture(){
        assertTrue(PrismAppearance.previewForTest(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>(),PrismAppearance.Mode.CLASSIC))
    }

    private fun screenshot(view:View,w:Int,h:Int,name:String){
        repeat(2){
            view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
            view.layout(0,0,w,h)
        }
        val dir=System.getProperty("dotcraft.visual.dir")?:return
        val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b))
        File(dir,name).outputStream().use{assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it))}
    }
    @Test fun installationShowsRealComponentChoicesAndPreservesCustomName(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app)
        File(PathManager.DIR_ACCOUNT_NEW).mkdirs();File(PathManager.DIR_MULTIRT_HOME).mkdirs()
        Settings.refreshSettings()
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java)
        val activity=ctl.get();activity.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        ContextExecutor.setActivity(activity);Tools.currentDisplayMetrics=activity.resources.displayMetrics
        try{
            val holder=FrameLayout(activity).apply{id=View.generateViewId()}
            activity.setContentView(holder)
            val fragment=InstallGameFragment().apply{arguments=Bundle().apply{
                putString(InstallGameFragment.BUNDLE_MC_VERSION,"1.21.11")
                putString("dotcraft_name","My instance")
            }}
            activity.supportFragmentManager.beginTransaction().add(holder.id,fragment).commitNow()
            shadowOf(Looper.getMainLooper()).idle()
            val b=FragmentInstallGameBinding.bind(fragment.requireView())
            assertEquals("Minecraft 1.21.11",b.installMcVersion.text.toString())
            assertEquals("My instance",b.nameEdit.text.toString())
            assertTrue(b.fabricLayout.isEnabled)
            assertFalse(b.fabricDelete.isEnabled)
            assertTrue(b.install.isClickable)
            screenshot(b.root,960,435,"prism-install-components-ru.png")
            screenshot(b.root,360,720,"prism-install-components-narrow-ru.png")
        }finally{ctl.pause().stop().destroy()}
    }
    @Test fun modDetailAndLoginUseNativeHeadersWithoutOverlayingContent(){
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java);val a=ctl.get();a.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        try{
            val login=FragmentMicrosoftLoginBinding.inflate(a.layoutInflater)
            login.root.measure(View.MeasureSpec.makeMeasureSpec(960,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(435,View.MeasureSpec.EXACTLY))
            login.root.layout(0,0,960,435)
            // The test SDK shadows WebView layout internals; verify its real
            // parent, ordered sibling placement and remaining-space contract.
            val shell=login.root
            assertEquals(android.widget.LinearLayout.VERTICAL,shell.orientation)
            assertEquals(2,shell.indexOfChild(login.webView))
            assertTrue(shell.getChildAt(0).height>0)
            val webParams=login.webView.layoutParams as android.widget.LinearLayout.LayoutParams
            assertEquals(0,webParams.height)
            assertEquals(1f,webParams.weight,0.001f)
            assertTrue(login.webView.url.isNullOrEmpty() || login.webView.url=="about:blank")
            val mod=FragmentModDownloadBinding.inflate(a.layoutInflater)
            mod.title.text="Sodium"
            mod.description.visibility=View.VISIBLE
            mod.description.text="Оптимизация рендеринга Minecraft"
            mod.launchLink.visibility=View.VISIBLE
            PrismSkin.apply(mod.root)
            assertTrue(mod.launchLink.text.isNotBlank())
            val actions=ViewModActionBarBinding.inflate(a.layoutInflater)
            assertEquals(a.getString(R.string.profile_mods_add_mod),actions.addFileButton.text.toString())
            assertEquals(a.getString(R.string.profile_mods_download_mod),actions.createFolderButton.text.toString())
            screenshot(mod.root,960,435,"prism-mod-details-ru.png")
        }finally{ctl.pause().stop().destroy()}
    }
}
