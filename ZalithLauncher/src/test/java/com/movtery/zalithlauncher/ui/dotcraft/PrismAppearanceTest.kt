package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w960dp-h435dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismAppearanceTest {
    private fun find(v:View,predicate:(View)->Boolean):View?{
        if(predicate(v))return v
        if(v is ViewGroup)for(i in 0 until v.childCount)find(v.getChildAt(i),predicate)?.let{return it}
        return null
    }
    private fun render(name:String,v:View,w:Int,h:Int){
        repeat(3){
            v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
            v.layout(0,0,w,h);shadowOf(Looper.getMainLooper()).idle()
        }
        v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));v.layout(0,0,w,h)
        val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bitmap))
        File(System.getProperty("dotcraft.visual.dir"),name).outputStream().use{assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))}
    }
    private fun host():org.robolectric.android.controller.ActivityController<FragmentActivity>{
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app);app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app);File(PathManager.DIR_ACCOUNT_NEW).mkdirs();File(PathManager.DIR_MULTIRT_HOME).mkdirs();Settings.refreshSettings()
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java)
        val a=ctl.get();a.setTheme(R.style.AppTheme);ctl.create().start().resume().visible()
        ContextExecutor.setActivity(a);Tools.currentDisplayMetrics=a.resources.displayMetrics
        return ctl
    }
    @Test fun freshAndPersistedRetiredStylesUseClassicWithoutDestroyingConceptPreferences(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val old=File(app.filesDir,"prism-ui-style-v1")
        val current=File(app.filesDir,"prism-ui-style-v2")
        val next=File(app.filesDir,"prism-next-options-v1.json")
        val original=listOf(old,current,next).associateWith{if(it.exists())it.readBytes()else null}
        PrismAppearance.previewForTest(app,PrismAppearance.Mode.CLASSIC)
        try {
            old.delete();current.delete()
            assertEquals(PrismAppearance.Mode.CLASSIC,PrismAppearance.get(app))
            next.writeText("{\"accent\":\"MINT\"}")
            for (legacy in listOf("MODERN","NOVA","NEXT","CLASSIC","invalid")) {
                old.writeText(legacy);current.delete()
                assertEquals(PrismAppearance.Mode.CLASSIC,PrismAppearance.get(app))
                for (stored in listOf("NOVA","NEXT","CLASSIC","invalid")) {
                    current.writeText(stored)
                    assertEquals(PrismAppearance.Mode.CLASSIC,PrismAppearance.get(app))
                    assertFalse(PrismAppearance.isModern(app))
                    assertFalse(PrismAppearance.isNova(app))
                    assertFalse(PrismAppearance.isNext(app))
                    assertFalse(PrismAppearance.supportsCovers(app))
                    assertEquals(stored,current.readText())
                }
                assertEquals(legacy,old.readText())
            }
            assertEquals("{\"accent\":\"MINT\"}",next.readText())
        } finally {
            original.forEach { (file,bytes) -> if(bytes==null)file.delete()else file.writeBytes(bytes) }
        }
    }

    @Test fun classicRealSettingsHaveNoThemePickerAndKeepScaleAndIcon(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        PrismAppearance.previewForTest(app,PrismAppearance.Mode.CLASSIC)
        val ctl=host();val activity=ctl.get()
        try {
            val frame=FrameLayout(activity).apply{id=1234};activity.setContentView(frame)
            val fragment=SettingsFragment().apply{arguments=Bundle().apply{putInt("dotcraft_settings_page",0);putInt("dotcraft_settings_subtab",1)}}
            activity.supportFragmentManager.beginTransaction().add(frame.id,fragment).commitNow()
            val root=fragment.requireView() as PrismWindow
            assertFalse(root.ui.modern)
            render("prism-classic-only-settings.png",root,960,435)
            assertNull(find(root){it.contentDescription=="Дизайн интерфейса" || (it is TextView && it.text.toString().contains("Nova / Split"))})
            assertNotNull(find(root){it is PrismScaleControl})
            assertNotNull(find(root){it is TextView && it.text.toString()=="Иконка приложения"})
            assertTrue(PrismSettingsSearch.entries.none{it.en=="Interface design"})
        }finally{ctl.pause().stop().destroy()}
    }
    @Test fun novaSettingsSectionsUseFramedGroupsAndDistinctControls(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val previous=PrismAppearance.get(app)
        assertTrue(PrismAppearance.previewForTest(app,PrismAppearance.Mode.NOVA))
        try{
            val ui=DesktopUi(app)
            val root=ui.col()
            val section=ui.group(root,"Graphics")
            assertNotNull(root.getChildAt(0).background)
            val sectionWrapper=root.getChildAt(0) as ViewGroup
            assertEquals(3,sectionWrapper.childCount)
            assertEquals(ui.dp(1),sectionWrapper.getChildAt(1).layoutParams.height)
            assertSame(section,sectionWrapper.getChildAt(2))
            assertEquals(ui.dp(24).toFloat(),ui.modernBox(radius=50).cornerRadius,0f)
            fun centerColor(drawable:android.graphics.drawable.Drawable):Int{
                val image=Bitmap.createBitmap(100,40,Bitmap.Config.ARGB_8888)
                drawable.setBounds(0,0,100,40);drawable.draw(Canvas(image))
                return image.getPixel(50,20).also{image.recycle()}
            }
            assertEquals(android.graphics.Color.TRANSPARENT,centerColor(ui.flatRow()))
            assertEquals(DesktopUi.NOVA_SELECTED,centerColor(ui.flatRow(true)))
            assertEquals(DesktopUi.NOVA_SELECTED,centerColor(ui.novaSelection(true,DesktopUi.NOVA_ROW,true)))
            val picker=ui.button("Automatic ▾"){}
            ui.settingRow(section,"Density",picker)
            assertNotNull(picker.background)
            assertEquals(DesktopUi.NOVA_BG,centerColor(picker.background))
            section.removeAllViews()
            var clicked=false
            ui.choiceRow(section,"System Vulkan","",false){clicked=true}
            assertTrue(section.getChildAt(0).performClick());assertTrue(clicked)
        }finally{PrismAppearance.previewForTest(app,previous)}
    }
    @Test fun realRussianSettingsUseModernNavigationAndDialog(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        assertTrue(PrismAppearance.previewForTest(app,PrismAppearance.Mode.NOVA))
        val ctl=host();val a=ctl.get()
        try {
            val frame=FrameLayout(a).apply{id=1234};a.setContentView(frame)
            val f=SettingsFragment().apply{arguments=Bundle().apply{putInt("dotcraft_settings_page",0);putInt("dotcraft_settings_subtab",1)}}
            a.supportFragmentManager.beginTransaction().add(frame.id,f).commitNow()
            val root=f.requireView() as PrismWindow
            assertTrue(root.ui.modern)
            render("prism-modern-settings-wide-ru.png",root,960,435)
            assertNull(find(root){it.contentDescription=="Дизайн интерфейса"})
            val graphics=find(root){it.contentDescription=="Графика"}!!
            assertTrue(graphics.performClick())
            render("prism-modern-settings-graphics-ru.png",root,960,435)
            render("prism-modern-settings-portrait-ru.png",root,360,720)
            var confirmed=false
            val modal=PrismAlertDialog.Builder(a).setTitle("Проверка оформления").setMessage("Все кнопки работают.")
                .setNegativeButton("Отмена",null).setPositiveButton("Принять"){_,_->confirmed=true}.show()
            shadowOf(Looper.getMainLooper()).idle()
            val confirm=modal.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
            assertEquals(DesktopUi.MODERN_INK,confirm.currentTextColor)
            assertTrue(confirm.performClick());shadowOf(Looper.getMainLooper()).idle();assertTrue(confirmed)
        }finally{PrismAppearance.previewForTest(app,PrismAppearance.Mode.CLASSIC);ctl.pause().stop().destroy()}
    }
}
