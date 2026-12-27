package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.LinearLayout
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w960dp-h480dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismLayoutDensityTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun ctx() = ContextThemeWrapper(app, R.style.AppTheme)
    private fun measure(v: View, w: Int, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0,0,w,h)
    }
    @Test fun modePersistsWithoutChangingScaleAndPortraitRespectsTouchTargets() {
        val scale = PrismUiScale.get(ctx())
        val old = PrismLayoutDensity.get(ctx())
        try {
            assertTrue(PrismLayoutDensity.save(ctx(), PrismLayoutDensity.Mode.DESKTOP))
            assertEquals(PrismLayoutDensity.Mode.DESKTOP, PrismLayoutDensity.get(ctx()))
            assertTrue(PrismLayoutDensity.compact(ctx()))
            assertEquals(scale, PrismUiScale.get(ctx()))
            RuntimeEnvironment.setQualifiers("ru-w360dp-h720dp-port-mdpi")
            assertFalse(PrismLayoutDensity.compact(ctx()))
            val portrait = PrismWindow(ctx(),"Настройки"){}
            portrait.nav("Minecraft",R.drawable.dc_prism_minecraft,true){}
            measure(portrait,360,720)
            assertTrue(portrait.navigation.getChildAt(0).height >= portrait.ui.dp(40))
        } finally { PrismLayoutDensity.save(ctx(), old) }
    }
    @Test fun nativeDesktopSpacingShowsMoreAndRetainsControls() {
        val old = PrismLayoutDensity.get(ctx())
        try {
            fun render(mode: PrismLayoutDensity.Mode): Pair<Int, Int> {
                assertTrue(PrismLayoutDensity.save(ctx(), mode))
                val window = PrismWindow(ctx(),"Настройки — Prism Mobile"){}
                val ui = window.ui
                window.nav("Лаунчер",R.mipmap.ic_launcher,true){}
                window.nav("Minecraft",R.drawable.dc_prism_minecraft,false){}
                window.heading("Лаунчер",R.mipmap.ic_launcher)
                window.settingsBody()
                val tabs = ui.row()
                tabs.addView(ui.tab("Функции",true){},LinearLayout.LayoutParams(ui.dp(130),ui.dp(38)))
                tabs.addView(ui.tab("Интерфейс",false){},LinearLayout.LayoutParams(ui.dp(130),ui.dp(38)))
                window.installHeader(tabs)
                var clicked = 0
                val group = ui.group(window.content,"Папки")
                val button = ui.button("instances  ›"){clicked++}.apply { minimumHeight = ui.dp(38) }
                ui.settingRow(group,"Сборки",button,230)
                ui.settingRow(group,"Java",ui.button("runtimes  ›"){}.apply{minimumHeight=ui.dp(38)},230)
                ui.group(window.content,"Загрузки").also { ui.line(it,"Загрузка Java автоматически") }
                window.bottom({},listOf("Закрыть" to {}))
                measure(window,960,480)
                assertTrue(button.height >= ui.dp(38))
                assertTrue(button.performClick())
                assertEquals(1,clicked)
                System.getProperty("dotcraft.visual.dir")?.let { dir ->
                    val bitmap = Bitmap.createBitmap(960,480,Bitmap.Config.ARGB_8888)
                    window.draw(Canvas(bitmap))
                    File(dir,"actual-window-density-${mode.name.lowercase()}.png").outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
                }
                return (group.parent as View).height to button.width
            }
            val comfortable = render(PrismLayoutDensity.Mode.COMFORTABLE)
            val desktop = render(PrismLayoutDensity.Mode.DESKTOP)
            assertTrue("desktop group saves vertical space",desktop.first < comfortable.first)
            assertTrue("desktop field uses more width",desktop.second > comfortable.second)
        } finally { PrismLayoutDensity.save(ctx(),old) }
    }
}
