package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.databinding.ViewGameMenuBinding
import com.movtery.zalithlauncher.feature.diagnostics.ResourceReloadShortcut
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.LwjglGlfwKeycode.GLFW_KEY_F3
import net.kdt.pojavlaunch.LwjglGlfwKeycode.GLFW_KEY_T
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="ru-w800dp-h400dp-land-mdpi")
class ResourceReloadShortcutTest {
    @Test fun realGameDrawerButtonSendsOneOrderedChordAndCancelsSafely(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app);Settings.refreshSettings()
        val ctl=Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity=ctl.get();activity.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        ContextExecutor.setActivity(activity)
        val binding=ViewGameMenuBinding.inflate(activity.layoutInflater)
        val file=File(app.cacheDir,"test-reload-options.txt").apply{writeText("key_key.debug.modifier:key.keyboard.f3\nkey_key.debug.reloadResourcePacks:key.keyboard.t\n")}
        val before=file.readText()
        var ready=true
        var closes=0
        val events=mutableListOf<Pair<Int,Boolean>>()
        val controller=ResourceReloadShortcut(binding.reloadResources,file,{closes++},{ready},
            ResourceReloadShortcut.KeySender{key,down->events.add(key to down)})
        PrismGameMenu.install(binding,{}){}
        activity.setContentView(binding.root)
        val looper=shadowOf(Looper.getMainLooper())
        looper.idle()
        try{
            assertTrue(binding.reloadResources.isShown)
            assertTrue(binding.reloadResourcesHint.isShown)
            assertTrue(binding.reloadResources.performClick())
            assertEquals(1,closes);assertTrue(events.isEmpty())
            // Duplicate clicks while a chord is pending do not schedule another reload.
            binding.reloadResources.performClick()
            assertEquals(1,closes)
            looper.idleFor(Duration.ofMillis(ResourceReloadShortcut.AFTER_CLOSE_MS))
            assertEquals(listOf(GLFW_KEY_F3.toInt() to true, GLFW_KEY_T.toInt() to true),events)
            looper.idleFor(Duration.ofMillis(ResourceReloadShortcut.HOLD_MS-1))
            assertEquals(2,events.size)
            looper.idleFor(Duration.ofMillis(1))
            assertEquals(listOf(GLFW_KEY_F3.toInt() to true, GLFW_KEY_T.toInt() to true, GLFW_KEY_T.toInt() to false, GLFW_KEY_F3.toInt() to false),events)
            assertEquals(before,file.readText()) // launcher never edits key bindings or resources

            events.clear()
            binding.reloadResources.performClick()
            looper.idleFor(Duration.ofMillis(ResourceReloadShortcut.AFTER_CLOSE_MS))
            controller.cancel() // the same method called by Activity pause/destroy
            assertEquals(listOf(GLFW_KEY_F3.toInt() to true, GLFW_KEY_T.toInt() to true, GLFW_KEY_T.toInt() to false, GLFW_KEY_F3.toInt() to false),events)
            looper.idleFor(Duration.ofSeconds(1));assertEquals(4,events.size)

            events.clear();ready=false
            binding.reloadResources.performClick();looper.idleFor(Duration.ofSeconds(1))
            assertTrue(events.isEmpty())
            ready=true
            file.writeText("key_key.debug.reloadResourcePacks:key.keyboard.c\n")
            binding.reloadResources.performClick();looper.idleFor(Duration.ofSeconds(1))
            assertTrue(events.isEmpty()) // never send default keys into a remapped game
        }finally{
            controller.cancel();file.delete();ctl.pause().stop().destroy()
        }
    }

    @Test fun vanillaDefaultAndModifiedOptionsAreDifferentiatedWithoutWriting(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val file=File(app.cacheDir,"reload-binding-test.txt")
        try{
            assertEquals(ResourceReloadShortcut.Bindings.DEFAULT,ResourceReloadShortcut.checkBindings(file))
            file.writeText("guiScale:2\nkey_key.debug.modifier:key.keyboard.f3\nkey_key.debug.reloadResourcePacks:key.keyboard.t\n")
            val original=file.readText()
            assertEquals(ResourceReloadShortcut.Bindings.DEFAULT,ResourceReloadShortcut.checkBindings(file))
            assertEquals(original,file.readText())
            file.appendText("key_key.debug.modifier:key.keyboard.unknown\n")
            assertEquals(ResourceReloadShortcut.Bindings.REMAPPED,ResourceReloadShortcut.checkBindings(file))
            assertEquals(ResourceReloadShortcut.Bindings.UNREADABLE,ResourceReloadShortcut.checkBindings(app.cacheDir))
        }finally{file.delete()}
    }
}
