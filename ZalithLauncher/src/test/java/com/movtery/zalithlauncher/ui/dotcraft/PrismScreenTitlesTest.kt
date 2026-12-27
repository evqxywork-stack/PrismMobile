package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.widget.FrameLayout
import android.widget.ImageButton
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.ui.subassembly.settingsbutton.ButtonType
import com.movtery.zalithlauncher.ui.subassembly.settingsbutton.SettingsButtonWrapper
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="ru-w960dp-h435dp-land-mdpi")
class PrismScreenTitlesTest {
    @Test fun localizedChromeForRemainingMobileScreens() {
        val ctx=ApplicationProvider.getApplicationContext<Application>()
        assertEquals("Prism Mobile — Раскладки управления",PrismScreenTitles.title(ctx,"ControlButtonFragment"))
        assertEquals("Prism Mobile — Файлы",PrismScreenTitles.title(ctx,"FilesFragment"))
        assertEquals("Prism Mobile — Настройки управления",PrismScreenTitles.title(ctx,"ControlSettingsFragment"))
        assertEquals("Prism Mobile — Вход Microsoft",PrismScreenTitles.title(ctx,"MicrosoftLoginFragment"))
        assertEquals("Prism Mobile — Лаунчер",PrismScreenTitles.title(ctx,"UnknownFragment"))
        val button=ImageButton(ctx)
        val wrapper=SettingsButtonWrapper(button)
        wrapper.setButtonType(ButtonType.HOME)
        assertEquals("Главная",button.contentDescription)
        wrapper.setButtonType(ButtonType.SETTINGS)
        assertEquals("Настройки",button.contentDescription)
    }

    @Test fun onlyTopLevelLauncherScreenOwnsChrome() {
        val controller=Robolectric.buildActivity(FragmentActivity::class.java).setup()
        val activity=controller.get()
        try {
            activity.setContentView(FrameLayout(activity).apply{id=R.id.container_fragment})
            val root=Fragment()
            activity.supportFragmentManager.beginTransaction().add(R.id.container_fragment,root).commitNow()
            assertTrue(PrismScreenTitles.ownsLauncherChrome(root))
            val child=Fragment()
            root.childFragmentManager.beginTransaction().add(child,"child").commitNow()
            assertFalse(PrismScreenTitles.ownsLauncherChrome(child))
            val auxiliary=Fragment()
            activity.supportFragmentManager.beginTransaction().add(auxiliary,"aux").commitNow()
            assertFalse(PrismScreenTitles.ownsLauncherChrome(auxiliary))
        } finally {controller.pause().stop().destroy()}
    }
}
