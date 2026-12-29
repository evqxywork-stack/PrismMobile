package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.databinding.ActivityErrorBinding
import com.movtery.zalithlauncher.databinding.ViewControlMenuBinding
import com.movtery.zalithlauncher.databinding.ViewGameMenuBinding
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.ui.dialog.TipDialog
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
@Config(sdk=[34], application=Application::class, qualifiers="ru-w720dp-h360dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismNativeMobileUiTest {
    @org.junit.Before fun classicFixture(){
        assertTrue(PrismAppearance.previewForTest(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>(),PrismAppearance.Mode.CLASSIC))
    }

    private fun find(view:View,predicate:(View)->Boolean):View?{
        if(predicate(view))return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),predicate)?.let{return it}
        return null
    }
    private fun render(name:String,view:View,w:Int,h:Int){
        val ws=View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY)
        val hs=View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY)
        repeat(3){view.measure(ws,hs);view.layout(0,0,w,h);shadowOf(Looper.getMainLooper()).idle()}
        view.measure(ws,hs);view.layout(0,0,w,h)
        val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b))
        File(System.getProperty("dotcraft.visual.dir"),name).outputStream().use{assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it))}
    }
    private fun host():org.robolectric.android.controller.ActivityController<FragmentActivity>{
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
        return ctl
    }

    @Test fun realCrashDialogUsesCompactThemeAndShowsTrace() {
        val ctl=host();val activity=ctl.get()
        try {
            // Call the genuine shared launcher/game error path, not a stand-in.
            Tools.showError(activity,IllegalStateException("Не удалось запустить Minecraft: тестовая ошибка"))
            shadowOf(Looper.getMainLooper()).idle()
            var dialog=ShadowDialog.getLatestDialog() as AlertDialog
            assertTrue(dialog.isShowing)
            val title=dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)!!
            val message=dialog.findViewById<TextView>(android.R.id.message)!!
            // Dialog titles use the same compact desktop typography as the launcher.
            assertEquals(14f,title.textSize/activity.resources.displayMetrics.scaledDensity,.01f)
            assertFalse(title.typeface.isBold)
            assertEquals(13f,message.textSize/activity.resources.displayMetrics.scaledDensity,.01f)
            assertTrue(message.text.toString().contains("Minecraft"))
            assertFalse(dialog.getButton(AlertDialog.BUTTON_POSITIVE).isAllCaps)
            assertTrue(dialog.window!!.attributes.width<=720)
            val decor=dialog.window!!.decorView
            decor.measure(View.MeasureSpec.makeMeasureSpec(560,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.AT_MOST))
            render("prism-native-error-dialog.png",decor,560,decor.measuredHeight)
            assertTrue(dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick())
            shadowOf(Looper.getMainLooper()).idle()
            dialog=ShadowDialog.getLatestDialog() as AlertDialog
            assertTrue(dialog.findViewById<TextView>(android.R.id.message)!!.text.toString().contains("IllegalStateException"))
            assertTrue(dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick())
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(dialog.isShowing)
        }finally{ctl.pause().stop().destroy()}
    }

    @Test fun customWarningRetainsActualConfirmationHandler() {
        val ctl=host();val activity=ctl.get()
        try {
            var accepted=false
            val dialog=TipDialog.Builder(activity)
                .setTitle("Предупреждение")
                .setMessage("Проверка компактного окна с длинной русской надписью.")
                .setWarning()
                .setConfirmClickListener{accepted=true}
                .buildDialog()
            dialog.show()
            shadowOf(Looper.getMainLooper()).idle()
            val confirm=dialog.findViewById<View>(R.id.confirm_button)!!
            assertTrue(confirm.performClick())
            assertTrue(accepted)
            assertFalse(dialog.isShowing)
        }finally{ctl.pause().stop().destroy()}
    }

    @Test fun gameAndControlMenusKeepNativeInputsAndScrollableContent() {
        val ctl=host();val activity=ctl.get()
        try {
            val game=ViewGameMenuBinding.inflate(activity.layoutInflater)
            var recordAction=false
            game.gameRecordToggle.setOnClickListener{recordAction=true}
            val oldMax=game.resolutionScaler.max
            PrismSkin.apply(game.root)
            render("prism-native-game-menu.png",game.root,320,344)
            assertEquals(oldMax,game.resolutionScaler.max)
            assertNotNull(game.resolutionScaler.thumbTintList)
            assertTrue(game.gameRecordToggle.performClick());assertTrue(recordAction)
            assertNotNull(find(game.root){it is ScrollView})
            val scroll=find(game.root){it is ScrollView} as ScrollView
            assertTrue(scroll.getChildAt(0).height>scroll.height)
            val controls=ViewControlMenuBinding.inflate(activity.layoutInflater)
            var exited=false
            controls.exit.setOnClickListener{exited=true}
            PrismSkin.apply(controls.root)
            render("prism-native-control-menu.png",controls.root,320,344)
            assertTrue(controls.exit.performClick());assertTrue(exited)
            val error=ActivityErrorBinding.inflate(activity.layoutInflater)
            error.errorTitle.text="Ошибка запуска"
            error.errorText.text="java.lang.IllegalStateException: пример подробностей ошибки"
            var closed=false
            error.errorConfirm.setOnClickListener{closed=true}
            PrismSkin.apply(error.root)
            render("prism-native-crash-screen.png",error.root,720,360)
            assertTrue(error.errorText.isTextSelectable)
            assertTrue(error.errorConfirm.performClick());assertTrue(closed)
        }finally{ctl.pause().stop().destroy()}
    }

    @Test fun floatingGameMenuHasSmallIconAndFullTouchTarget() {
        val ctl=host();val activity=ctl.get()
        try {
            // GameMenuViewWrapper inflates this exact layout and installs its click handler.
            val floating=activity.layoutInflater.inflate(R.layout.view_game_menu_window,null)
            PrismSkin.apply(floating)
            GameOverlayControl.applyAppearance(floating,GameOverlayControl.Appearance("gear",32,100))
            assertNull(floating.background)
            assertNull(floating.foreground)
            val density=activity.resources.displayMetrics.density
            fun dp(value:Int)=(value*density+.5f).toInt()
            fun measure(){
                floating.measure(View.MeasureSpec.makeMeasureSpec(dp(720),View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(dp(360),View.MeasureSpec.AT_MOST))
                floating.layout(0,0,floating.measuredWidth,floating.measuredHeight)
            }
            measure()
            assertEquals(dp(48),floating.width)
            assertEquals(dp(48),floating.height)
            val settings=floating.findViewById<View>(R.id.settings_button)!!
            assertEquals(dp(32),settings.width-settings.paddingLeft-settings.paddingRight)
            assertEquals(dp(32),settings.height-settings.paddingTop-settings.paddingBottom)
            assertEquals(activity.getString(R.string.setting_category_game_menu),floating.contentDescription)
            var clicked=false
            floating.setOnClickListener{clicked=true}
            assertTrue(floating.performClick());assertTrue(clicked)
            render("prism-native-floating-menu.png",floating,dp(48),dp(48))
            // Counters still expand the same small panel without growing the icon.
            floating.findViewById<TextView>(R.id.fps_text).visibility=View.VISIBLE
            floating.findViewById<TextView>(R.id.memory_text).visibility=View.VISIBLE
            measure()
            assertTrue(floating.width>dp(48))
            assertEquals(dp(48),floating.height)
            assertEquals(dp(32),settings.width)
        }finally{ctl.pause().stop().destroy()}
    }

    @Test fun russianToolbarAndActionsKeepCompleteLabels() {
        val app=ApplicationProvider.getApplicationContext<Application>()
        val ctx=ContextThemeWrapper(app,R.style.AppTheme)
        val actions=mutableListOf<String>()
        val home=PrismHomeView(ctx,object:PrismHomeView.Listener{
            override fun action(id:String){actions.add(id)}
            override fun select(id:String){}
            override fun contextEdit(id:String){}
        })
        home.update(listOf(PrismHomeView.Instance("test","Minecraft 1.21.1","",ctx.getDrawable(R.drawable.dc_instance_stone))),"test")
        render("prism-native-russian-home.png",home,560,360)
        val labels=listOf("Добавить сборку","Папки","Настройки","Справка","Редактировать","Сменить группу","Создать ярлык")
        labels.forEach{label->
            val text=find(home){it is TextView&&it.text.toString()==label} as TextView
            if(text.visibility==View.VISIBLE){
                assertNotNull("label layout: $label",text.layout)
                assertTrue("unclipped label: $label", (0 until text.layout.lineCount).all{text.layout.getEllipsisCount(it)==0})
            }else{
                assertEquals("icon-only label accessible: $label",label,(text.parent as View).contentDescription)
            }
        }
        val toolbar=find(home){it is android.widget.HorizontalScrollView} as android.widget.HorizontalScrollView
        assertTrue("all toolbar controls fit without clipping",toolbar.getChildAt(0).width<=toolbar.width)
        // The new menu bar also contains Help; check the original toolbar action specifically.
        val help=home.menuAnchor("help")
        assertEquals("Справка",help.contentDescription)
        assertTrue(help.performClick());assertEquals("help",actions.last())
        val menuHelp=find(home){it.contentDescription=="Справка"&&it!==help}!!
        assertTrue(menuHelp.performClick());assertEquals("menu_help",actions.last())
        val add=find(home){it.contentDescription=="Добавить сборку"}!!
        assertTrue(add.performClick());assertEquals("add",actions.last())
        val edit=find(home){it.contentDescription=="Редактировать"}!!
        assertTrue(edit.performClick());assertEquals("edit",actions.last())
    }
}
