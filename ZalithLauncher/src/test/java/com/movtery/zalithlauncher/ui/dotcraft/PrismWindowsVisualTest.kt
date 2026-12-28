package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionConfig
import com.movtery.zalithlauncher.feature.version.VersionsManager
import com.movtery.zalithlauncher.feature.version.CurrentGameInfo
import com.movtery.zalithlauncher.ui.fragment.*
import com.movtery.zalithlauncher.utils.path.PathManager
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
@Config(sdk=[34],application=Application::class,qualifiers="en-w1045dp-h750dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismWindowsVisualTest {
    private val dir=File(System.getProperty("dotcraft.visual.dir")!!)
    private fun setup(w:Int=946,h:Int=750,language:String="en"):FragmentActivity{
        org.robolectric.RuntimeEnvironment.setQualifiers("$language-w${w}dp-h${h}dp-${if(w>=h)"land" else "port"}-mdpi")
        val app=ApplicationProvider.getApplicationContext<Application>();ContextExecutor.setApplication(app);app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath;PathManager.initContextConstants(app)
        File(PathManager.DIR_ACCOUNT_NEW).mkdirs();File(PathManager.DIR_MULTIRT_HOME).mkdirs();com.movtery.zalithlauncher.setting.Settings.refreshSettings();com.movtery.zalithlauncher.setting.AllSettings.maxDownloadThreads.put(10).save();com.movtery.zalithlauncher.setting.AllSettings.ramAllocation.value.put(4096).save()
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java);val host=ctl.get();host.setTheme(R.style.AppTheme);ctl.create().start().resume().visible()
        val frame=FrameLayout(host).apply{id=1234};host.setContentView(frame);ContextExecutor.setActivity(host);net.kdt.pojavlaunch.Tools.currentDisplayMetrics=host.resources.displayMetrics;return host
    }
    private fun attach(a:FragmentActivity,f:Fragment):View {
        a.supportFragmentManager.beginTransaction().replace(1234,f).commitNow()
        shadowOf(Looper.getMainLooper()).idle()
        return f.requireView()
    }
    private fun render(name:String,v:View,w:Int,h:Int){
        val ws=View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY)
        val hs=View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY)
        repeat(3){v.measure(ws,hs);v.layout(0,0,w,h);shadowOf(Looper.getMainLooper()).idle()}
        // Final direct measure/layout after queued Android window transactions; do not detach a live fragment.
        v.measure(ws,hs);v.layout(0,0,w,h)
        assertEquals(w,v.width);assertEquals(h,v.height)
        val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b));File(dir,"actual-$name.png").outputStream().use{assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it))}
    }
    private fun find(v:View,desc:String):View? {if(v.contentDescription==desc)return v;if(v is ViewGroup)for(i in 0 until v.childCount){find(v.getChildAt(i),desc)?.let{return it}};return null}
    private fun settings(page:Int,name:String){
        val a=setup()
        val f=SettingsFragment().apply{arguments=Bundle().apply{putInt("dotcraft_settings_page",page)}}
        val v=attach(a,f);render(name,v,946,750)
    }
    @Test fun launcherUpdateCenterIsReachableInSettings() {
        val a=setup(960,435,"ru")
        val settings=SettingsFragment()
        val view=attach(a,settings)
        fun textNode(v:View,text:String):View?{
            if(v is android.widget.TextView&&v.text.toString()==text)return v
            if(v is ViewGroup)for(i in 0 until v.childCount){textNode(v.getChildAt(i),text)?.let{return it}}
            return null
        }
        assertFalse(PrismAppearance.isModern(a))
        assertTrue(textNode(view,"Центр обновлений Prism Mobile")!!.performClick())
        a.supportFragmentManager.executePendingTransactions()
        shadowOf(Looper.getMainLooper()).idle()
        val dialog=a.supportFragmentManager.findFragmentByTag(PrismUpdateDialog.TAG) as PrismUpdateDialog
        val decor=dialog.requireDialog().window!!.decorView
        assertNotNull(textNode(decor,"Проверить обновления"))
        assertNotNull(textNode(decor,"Открыть JSON релиза из Диска / файлов"))
        assertFalse(textNode(decor,"Установить проверенное обновление")!!.isEnabled)
        render("launcher-update-center-ru",decor,540,435)
        dialog.dismissAllowingStateLoss()
    }
    @Test fun gameToolsHubIsReachableFromRussianSettings() {
        val a=setup(720,360,"ru")
        val f=SettingsFragment()
        val root=attach(a,f)
        fun textNode(v:View,text:String):View?{
            if(v is android.widget.TextView&&v.text.toString()==text)return v
            if(v is ViewGroup)for(i in 0 until v.childCount)textNode(v.getChildAt(i),text)?.let{return it}
            return null
        }
        val tool=textNode(root,"Производительность, совместимость и восстановление")!!
        assertTrue(tool.performClick())
        shadowOf(Looper.getMainLooper()).idle()
        val dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        assertTrue(dialog.isShowing)
        val decor=dialog.window!!.decorView
        for(label in listOf("Game Booster","Мастер совместимости","Оптимизированные сборки","Центр восстановления","Мобильные настройки","Скриншоты и записи")){
            assertNotNull(label,textNode(decor,label))
        }
        render("game-tools-hub-ru",decor,540,360)
        dialog.dismiss()
    }
    @Test fun settingsGeneral(){settings(0,"settings-general")}
    @Test fun settingsMinecraft(){settings(1,"settings-minecraft")}
    @Test fun settingsJava(){settings(2,"settings-java")}
    @Test fun accounts(){val a=setup();val v=attach(a,AccountFragment());render("settings-accounts",v,946,750)}
    @Test fun interfaceScaleIsAccessibleInActualSettings() {
        val a=setup(800,460)
        val f=SettingsFragment().apply{arguments=Bundle().apply{putInt("dotcraft_settings_page",0);putInt("dotcraft_settings_subtab",1)}}
        val v=attach(a,f)
        assertNotNull(find(v,"Launcher interface scale"))
        if(PrismAppearance.isNova(a)){
            assertTrue(find(v,"Launcher interface scale")!!.performClick())
            shadowOf(Looper.getMainLooper()).idle()
            val dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
            assertNotNull(find(dialog.window!!.decorView,"Apply interface scale"))
            dialog.dismiss()
        }else assertNotNull(find(v,"Apply interface scale"))
        assertNotNull(find(v,"Window spacing"))
        render("settings-scale-control",v,800,460)
    }
    @Test fun russianSettingsUseNativeResponsiveControls() {
        val a=setup(960,435,"ru")
        val f=SettingsFragment()
        val v=attach(a,f)
        render("settings-modern-russian-wide",v,960,435)
        assertNotNull(find(v,"Графика"))
        assertNotNull(find(v,"Управление"))
        assertNotNull(find(v,"Экспериментальные"))
        assertTrue(find(v,"Minecraft")!!.performClick())
        render("settings-modern-russian-minecraft",v,960,435)
        val before=com.movtery.zalithlauncher.setting.AllSettings.resolutionRatio.getValue()
        val increase=find(v,"Увеличить Разрешение рендера")
        if(increase!=null){
            assertTrue(increase.performClick())
            assertEquals((before+5).coerceIn(25,100),com.movtery.zalithlauncher.setting.AllSettings.resolutionRatio.getValue())
            com.movtery.zalithlauncher.setting.AllSettings.resolutionRatio.put(before).save()
        }
        assertTrue(find(v,"Java")!!.performClick())
        render("settings-modern-russian-java",v,960,435)
        render("settings-modern-russian-narrow",v,560,360)
        render("settings-modern-russian-portrait",v,360,720)
        fun labels(root:View):List<android.widget.TextView>{
            val own=if(root is android.widget.TextView&&root.visibility==View.VISIBLE)listOf(root)else emptyList()
            return own+if(root is ViewGroup&&root.visibility==View.VISIBLE)(0 until root.childCount).flatMap{labels(root.getChildAt(it))}else emptyList()
        }
        (if(PrismAppearance.isNova(a))listOf("Авто ▾","Управление Java")else listOf("Авто ▾","Автопоиск","Управление Java")).forEach{expected->
            val button=labels(v).first{it.text.toString()==expected}
            assertEquals("compact button does not break words: $expected",1,button.layout.lineCount)
            assertEquals(0,button.layout.getEllipsisCount(0))
            assertTrue(button.paint.measureText(expected)<=button.width-button.paddingLeft-button.paddingRight+1)
        }
        // Verify legacy stored renderer aliases resolve visibly without silently changing storage.
        val setting=com.movtery.zalithlauncher.setting.AllSettings.renderer
        val oldRenderer=setting.getValue()
        setting.put("opengles2").save()
        if(PrismAppearance.isNova(a)){
            val categories=find(v,"Разделы настроек")!!
            assertTrue(categories.isShown);assertTrue(categories.performClick());shadowOf(Looper.getMainLooper()).idle()
            val menu=PrismMenu.active(categories)!!
            assertTrue(find(menu.contentView,"Графика")!!.performClick())
        }else{
            val graphics=find(v,"Графика")!!
            assertTrue(graphics.isShown);assertTrue(graphics.performClick())
        }
        render("settings-modern-russian-graphics",v,560,360)
        render("settings-modern-russian-graphics-wide",v,960,435)
        val field=labels(v).first{it.text.toString()=="GL4ES ▾"}
        assertEquals("opengles2",setting.getValue())
        assertTrue(field.performClick())
        shadowOf(Looper.getMainLooper()).idle()
        val chooser=PrismMenu.active(field)!!
        assertTrue(chooser.isShowing)
        val choice=find(chooser.contentView,"GL4ES")!!
        assertTrue(choice.isSelected)
        render("settings-renderer-dropdown",chooser.contentView,chooser.width,chooser.height)
        assertTrue(choice.performClick())
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(chooser.isShowing)
        assertEquals(com.movtery.zalithlauncher.renderer.renderers.GL4ESRenderer().getUniqueIdentifier(),setting.getValue())
        setting.put(oldRenderer).save()
        render("settings-modern-russian-graphics-portrait",v,360,720)
        val renderer=labels(v).firstOrNull{it.text.toString()=="Рендерер"}!!
        assertTrue(renderer.width>0)
        assertTrue((0 until renderer.layout.lineCount).all{renderer.layout.getEllipsisCount(it)==0})
        render("settings-modern-russian-graphics",v,560,360)
        val scrolls=mutableListOf<android.widget.ScrollView>()
        fun scrollsOf(root:View){if(root is android.widget.ScrollView)scrolls.add(root);if(root is ViewGroup)for(i in 0 until root.childCount)scrollsOf(root.getChildAt(i))}
        scrollsOf(v)
        val body=scrolls.first{it.getChildAt(0)==(v as PrismWindow).content}
        assertTrue(body.getChildAt(0).height>body.height)
        body.fullScroll(View.FOCUS_DOWN)
    }
    @Test fun realLauncherFoldersAndHelpOpenAnchoredMenusAndNavigate() {
        val a=setup(960,435,"ru")
        // Another instance-page test populates the singleton registry. Explicitly
        // exercise the empty-launcher state so disabled folder actions are real.
        val registryField=VersionsManager::class.java.getDeclaredField("versions").apply{isAccessible=true}
        @Suppress("UNCHECKED_CAST") val registry=registryField.get(VersionsManager) as java.util.concurrent.CopyOnWriteArrayList<Version>
        val previous=registry.toList()
        registry.clear()
        // The JVM has no Android StorageManager volumes / all-files-access.
        // Set the launcher root to a controlled internal fixture for the actual
        // folder-navigation entry path (the device permission flow remains unchanged).
        val priorGameHome=PathManager.DIR_GAME_HOME
        val fixtureHome=File(a.applicationInfo.dataDir,"launcher-menu-fixture").apply{mkdirs()}
        PathManager.DIR_GAME_HOME=fixtureHome.absolutePath
        try {
        a.setContentView(FrameLayout(a).apply{id=R.id.container_fragment})
        val main=net.kdt.pojavlaunch.fragments.MainMenuFragment()
        a.supportFragmentManager.beginTransaction().add(R.id.container_fragment,main).commitNow()
        shadowOf(Looper.getMainLooper()).idle()
        val home=main.requireView() as PrismHomeView
        render("launcher-menu-home",home,960,435)
        val files=home.menuAnchor("folders")
        assertTrue(files.performClick())
        shadowOf(Looper.getMainLooper()).idle()
        val folders=PrismMenu.active(files)!!
        assertTrue(folders.isShowing)
        assertTrue(folders.width<home.width/2)
        assertTrue(find(folders.contentView,"Корень лаунчера")!!.isEnabled)
        val disabled=find(folders.contentView,"Папка сборки")!!
        assertFalse(disabled.isEnabled)
        assertFalse(disabled.performClick())
        assertTrue(folders.isShowing)
        assertSame(main,a.supportFragmentManager.findFragmentById(R.id.container_fragment))
        render("launcher-folders-menu-ru",folders.contentView,folders.width,folders.height)
        folders.dismiss()
        val help=home.menuAnchor("help")
        fun openHelp():PrismMenu{
            assertTrue(help.performClick());shadowOf(Looper.getMainLooper()).idle()
            val first=PrismMenu.active(help)!!
            if(PrismAppearance.isNova(a)&&help===home.menuAnchor("more_tools")){
                assertTrue(find(first.contentView,"Справка")!!.performClick());shadowOf(Looper.getMainLooper()).idle()
                return PrismMenu.active(help)!!
            }
            return first
        }
        val first=openHelp()
        assertTrue(first.isShowing)
        render("launcher-help-menu-ru",first.contentView,first.width,first.height)
        assertTrue(find(first.contentView,"Быстрые инструменты и диагностика")!!.performClick())
        shadowOf(Looper.getMainLooper()).idle()
        val quick=PrismMenu.active(help)!!
        assertTrue(quick.isShowing)
        assertNotNull(find(quick.contentView,"Копировать сведения об устройстве"))
        render("launcher-quick-tools-menu-ru",quick.contentView,quick.width,quick.height)
        quick.dismiss()
        val portable=openHelp()
        assertTrue(find(portable.contentView,"Перенос между устройствами")!!.performClick())
        a.supportFragmentManager.executePendingTransactions()
        shadowOf(Looper.getMainLooper()).idle()
        val transfer=a.supportFragmentManager.findFragmentByTag(PortableTransferDialog.TAG) as PortableTransferDialog
        val transferDecor=transfer.requireDialog().window!!.decorView
        fun byText(v:View,text:String):View?{
            if(v is android.widget.TextView && v.text.toString()==text)return v
            if(v is ViewGroup)for(i in 0 until v.childCount)byText(v.getChildAt(i),text)?.let{return it}
            return null
        }
        assertFalse(byText(transferDecor,"Экспортировать сборку…")!!.isEnabled)
        assertTrue(byText(transferDecor,"Импортировать сборку из файла…")!!.isEnabled)
        assertTrue(byText(transferDecor,"Экспортировать настройки…")!!.isEnabled)
        assertTrue(byText(transferDecor,"Импортировать настройки из файла…")!!.isEnabled)
        render("portable-transfer-ru",transferDecor,540,350)
        assertTrue(byText(transferDecor,"Экспортировать настройки…")!!.performClick())
        val picker=shadowOf(a).nextStartedActivityForResult
        assertEquals(android.content.Intent.ACTION_CREATE_DOCUMENT,picker.intent.action)
        assertEquals("application/json",picker.intent.type)
        transfer.dismiss()
        a.supportFragmentManager.executePendingTransactions()
        assertTrue(files.performClick())
        shadowOf(Looper.getMainLooper()).idle()
        val open=PrismMenu.active(files)!!
        assertTrue(find(open.contentView,"Корень лаунчера")!!.performClick())
        shadowOf(Looper.getMainLooper()).idle()
        a.supportFragmentManager.executePendingTransactions()
        assertTrue(a.supportFragmentManager.findFragmentById(R.id.container_fragment) is FilesFragment)
        assertFalse(open.isShowing)
        }finally{PathManager.DIR_GAME_HOME=priorGameHome;registry.clear();registry.addAll(previous)}
    }

    @Test fun narrowLauncherHelpKeepsAllLocalizedActionsScrollable() {
        val a=setup(560,360,"ru")
        a.setContentView(FrameLayout(a).apply{id=R.id.container_fragment})
        val main=net.kdt.pojavlaunch.fragments.MainMenuFragment()
        a.supportFragmentManager.beginTransaction().add(R.id.container_fragment,main).commitNow()
        shadowOf(Looper.getMainLooper()).idle()
        val home=main.requireView() as PrismHomeView
        render("launcher-menu-home-narrow",home,560,360)
        val anchor=home.menuAnchor("help")
        assertTrue(anchor.performClick())
        shadowOf(Looper.getMainLooper()).idle()
        var menu=PrismMenu.active(anchor)!!
        if(PrismAppearance.isNova(a)&&anchor===home.menuAnchor("more_tools")){
            assertTrue(find(menu.contentView,"Справка")!!.performClick());shadowOf(Looper.getMainLooper()).idle()
            menu=PrismMenu.active(anchor)!!
        }
        assertTrue(menu.width<560)
        assertTrue(menu.height<360)
        render("launcher-help-menu-ru-narrow",menu.contentView,menu.width,menu.height)
        val item=find(menu.contentView,"Масштаб интерфейса")!!
        assertTrue(item.performClick())
        shadowOf(Looper.getMainLooper()).idle()
        a.supportFragmentManager.executePendingTransactions()
        val settings=a.supportFragmentManager.findFragmentById(R.id.container_fragment)
        assertTrue(settings is SettingsFragment)
        assertEquals(1,settings!!.arguments!!.getInt("dotcraft_settings_subtab"))
        assertFalse(menu.isShowing)
    }

    @Test fun novaTopLevelNavigationReturnsToRootWithoutSiblingBackStack(){
        val a=setup(960,435,"ru")
        val previous=PrismAppearance.get(a);PrismAppearance.previewForTest(a,PrismAppearance.Mode.NOVA)
        try{
            a.setContentView(FrameLayout(a).apply{id=R.id.container_fragment})
            val fm=a.supportFragmentManager
            val main=net.kdt.pojavlaunch.fragments.MainMenuFragment()
            fm.beginTransaction().add(R.id.container_fragment,main,net.kdt.pojavlaunch.fragments.MainMenuFragment.TAG)
                .addToBackStack(net.kdt.pojavlaunch.fragments.MainMenuFragment.TAG).commit()
            fm.executePendingTransactions();shadowOf(Looper.getMainLooper()).idle()
            val home=main.requireView() as PrismHomeView
            render("nova-workspace-home-ru",home,960,435)
            assertTrue(home.menuAnchor("settings").performClick());fm.executePendingTransactions()
            val settings=fm.findFragmentById(R.id.container_fragment) as SettingsFragment
            val view=settings.requireView()
            render("nova-workspace-settings-ru",view,960,435)
            assertTrue(find(view,"Играть")!!.isShown)
            assertTrue(find(view,"Играть")!!.performClick());fm.executePendingTransactions()
            assertSame(main,fm.findFragmentById(R.id.container_fragment))
            assertEquals(1,fm.backStackEntryCount)
        }finally{PrismAppearance.previewForTest(a,previous)}
    }

    @Test fun controlManagerRussianUsesRealLayoutsSearchAndActions() {
        assertTrue(PrismAppearance.previewForTest(ApplicationProvider.getApplicationContext<Application>(),PrismAppearance.Mode.CLASSIC))
        val a=setup(960,435,"ru")
        val dir=File(PathManager.DIR_CTRLMAP_PATH).apply{mkdirs()}
        val first=File(dir,"alpha.json")
        val second=File(dir,"beta.json")
        val default=com.movtery.zalithlauncher.setting.AllSettings.defaultCtrl
        val oldDefault=default.getValue()
        fun create(file:File,title:String){
            val info=com.movtery.zalithlauncher.ui.subassembly.customcontrols.ControlInfoData().apply{name=title;author="QA";version="1.0"}
            com.movtery.zalithlauncher.ui.subassembly.customcontrols.EditControlData.createNewControlFile(a,file,info)
            assertTrue(file.isFile)
        }
        create(first,"Тестовая раскладка")
        create(second,"Вторая раскладка")
        default.put(first.absolutePath).save()
        try {
            val view=attach(a,ControlButtonFragment())
            val list=view.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.recycler_view)
            fun awaitCount(expected:Int){
                repeat(100){
                    shadowOf(Looper.getMainLooper()).idle()
                    if(list.adapter?.itemCount==expected)return
                    Thread.sleep(15)
                }
                assertEquals(expected,list.adapter?.itemCount)
            }
            awaitCount(2)
            render("controls-manager-russian-wide",view,960,435)
            assertNotNull(find(view,"Тестовая раскладка · По умолчанию"))
            assertTrue(find(view,"Вторая раскладка")!!.performClick())
            assertTrue(find(view,"По умолчанию")!!.performClick())
            shadowOf(Looper.getMainLooper()).idle()
            val confirm=org.robolectric.shadows.ShadowDialog.getLatestDialog()
            assertTrue(confirm.findViewById<View>(R.id.confirm_button)!!.performClick())
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(second.absolutePath,default.getValue())
            render("controls-manager-russian-selected",view,960,435)
            assertNotNull(find(view,"Вторая раскладка · По умолчанию"))
            val search=find(view,"Поиск раскладок…") as android.widget.EditText
            search.setText("alpha")
            awaitCount(1)
            assertFalse(find(view,"Редактор")!!.isEnabled)
            assertTrue(find(view,"Обновить")!!.performClick())
            awaitCount(1)
            render("controls-manager-russian-search",view,560,360)
            search.setText("")
            awaitCount(2)
            render("controls-manager-russian-narrow",view,560,360)
            assertTrue(find(view,"Вторая раскладка · По умолчанию")!!.performClick())
            assertTrue(find(view,"Сведения")!!.performClick())
            shadowOf(Looper.getMainLooper()).idle()
            val details=org.robolectric.shadows.ShadowDialog.getLatestDialog()
            assertEquals("Вторая раскладка",details.findViewById<android.widget.TextView>(R.id.name_text)!!.text.toString())
            assertTrue(details.findViewById<View>(R.id.close_button)!!.performClick())
            assertTrue(find(view,"Создать")!!.performClick())
            shadowOf(Looper.getMainLooper()).idle()
            val create=org.robolectric.shadows.ShadowDialog.getLatestDialog()
            create.findViewById<android.widget.EditText>(R.id.file_name_edit)!!.setText("created")
            create.findViewById<android.widget.EditText>(R.id.name_edit)!!.setText("Новая раскладка")
            assertTrue(create.findViewById<View>(R.id.confirm_button)!!.performClick())
            awaitCount(3)
            assertTrue(File(dir,"created.json").isFile)
            render("controls-manager-russian-created",view,960,435)
            assertTrue(find(view,"Новая раскладка")!!.performClick())
            assertTrue(find(view,"Редактор")!!.performClick())
            val intent=shadowOf(a).nextStartedActivity
            assertEquals(net.kdt.pojavlaunch.CustomControlsActivity::class.java.name,intent.component?.className)
            assertEquals(File(dir,"created.json").absolutePath,intent.getStringExtra(net.kdt.pojavlaunch.CustomControlsActivity.BUNDLE_CONTROL_PATH))
        }finally{
            default.put(oldDefault).save()
            first.delete();second.delete();File(dir,"created.json").delete()
        }
    }

    @Test fun createInstance(){
        val a=setup(1045,750);val actions=mutableListOf<String>()
        val v=PrismNewInstanceView(a,object:PrismNewInstanceView.Callbacks{
            override fun filter(type:String){actions.add(type)};override fun refresh(){};override fun select(index:Int){actions.add("row:$index")}
            override fun next(name:String,group:String,loader:String){actions.add("next:$loader")};override fun cancel(){};override fun modpacks(){};override fun help(){}
        },emptyList());v.setVersions(emptyList());render("new-instance-empty",v,1045,750)
        val versions=listOf("26.4.1" to "12/17/26","26.4" to "12/8/26","26.3" to "9/15/26","26.2" to "6/16/26","26.1.2" to "4/9/26","26.1.1" to "4/1/26","26.1" to "3/24/26","1.21.11" to "12/9/25","1.21.10" to "10/7/25","1.21.9" to "9/30/25")
        v.setVersions(versions.map{PrismTable.Row(listOf(it.first,it.second,"release"))},0);v.suggest("26.4.1");render("new-instance-populated",v,1045,750)
        assertTrue(find(v,"26.4.1 12/17/26 release")!!.performClick());assertEquals("row:0",actions.last())
        fun textView(root:View,predicate:(android.widget.TextView)->Boolean):android.widget.TextView?{
            if(root is android.widget.TextView&&predicate(root))return root
            if(root is ViewGroup)for(i in 0 until root.childCount)textView(root.getChildAt(i),predicate)?.let{return it}
            return null
        }
        val fabric=textView(v){it is android.widget.RadioButton&&it.text.toString()=="Fabric"}!!
        assertTrue(fabric.performClick())
        assertNotNull(textView(v){it.text.toString().startsWith("Create a modded instance with Fabric")})
        render("new-instance-fabric",v,1045,750)
        assertTrue(textView(v){it is android.widget.Button&&it.text.toString()=="OK"}!!.performClick())
        assertEquals("next:Fabric",actions.last())
    }
    // Dispatch touch through the actual fragment, not View.performClick(), which bypasses
    // descendant touch handling and missed the regression in 0.10.8.
    @Test fun newInstanceVersionCellTouchesSelectAndInstallCorrectVersion() = checkVersionCellTouch(1045,750,"wide")
    @Test fun versionSelectorWorksWithCompactPhoneCoordinates() = checkVersionCellTouch(720,360,"phone")
    @Test fun modernVersionSelectorAtShortLandscapeUsesRealRowsAndLoader() = checkVersionCellTouch(720,360,"modern-phone",true)
    @Test fun modernVersionSelectorPortraitRetainsDateAndSelection() = checkVersionCellTouch(360,720,"modern-portrait",true)
    private fun checkVersionCellTouch(w:Int,h:Int,suffix:String,modern:Boolean=false) {
        val a=setup(w,h,"ru")
        val previousAppearance=PrismAppearance.get(a)
        assertTrue(PrismAppearance.previewForTest(a,if(modern)PrismAppearance.Mode.NOVA else PrismAppearance.Mode.CLASSIC))
        a.findViewById<View>(1234).id=R.id.container_fragment
        val bus=org.greenrobot.eventbus.EventBus.getDefault()
        val previous=bus.getStickyEvent(com.movtery.zalithlauncher.event.sticky.MinecraftVersionValueEvent::class.java)
        val manifest=net.kdt.pojavlaunch.JMinecraftVersionList().apply {
            versions=arrayOf("26.4.1","1.21.11","1.20.1").map { id ->
                net.kdt.pojavlaunch.JMinecraftVersionList.Version().apply {
                    this.id=id;type="release";releaseTime="2026-01-01"
                }
            }.toTypedArray()
        }
        val manager=a.supportFragmentManager
        // Capture the real next navigation arguments without starting network installation.
        manager.fragmentFactory=object:androidx.fragment.app.FragmentFactory(){
            override fun instantiate(classLoader:ClassLoader,className:String):Fragment =
                if(className==InstallGameFragment::class.java.name) Fragment() else super.instantiate(classLoader,className)
        }
        bus.postSticky(com.movtery.zalithlauncher.event.sticky.MinecraftVersionValueEvent(manifest))
        val f=VersionSelectorFragment()
        try {
            manager.beginTransaction().replace(R.id.container_fragment,f).commitNow()
            val v=f.requireView() as PrismNewInstanceView
            render("version-selector-before-"+suffix,v,w,h)
            fun cell(root:View,value:String):View?{
                if(root is android.widget.TextView&&root.text.toString()==value)return root
                if(root is ViewGroup)for(i in 0 until root.childCount)cell(root.getChildAt(i),value)?.let{return it}
                return null
            }
            fun tap(target:View){
                // Modern portrait uses multi-line rows and short landscape may need normal vertical
                // scrolling. Request the exact cell in view, then send real touch coordinates.
                if(modern){target.requestRectangleOnScreen(android.graphics.Rect(0,0,target.width,target.height),true);shadowOf(Looper.getMainLooper()).idle()}
                val p=IntArray(2);val origin=IntArray(2)
                target.getLocationOnScreen(p);v.getLocationOnScreen(origin)
                val x=(p[0]-origin[0]+target.width/2).toFloat()
                val y=(p[1]-origin[1]+target.height/2).toFloat()
                assertTrue("tap is inside the wizard",x>=0f&&x<v.width&&y>=0f&&y<v.height)
                val now=android.os.SystemClock.uptimeMillis()
                for(action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)){
                    val event=android.view.MotionEvent.obtain(now,now,action,x,y,0)
                    try{assertTrue("action "+action+" was handled",v.dispatchTouchEvent(event))}finally{event.recycle()}
                }
                shadowOf(Looper.getMainLooper()).idle()
            }
            assertEquals("26.4.1",v.name.text.toString())
            val second=find(v,"1.21.11 2026-01-01 release")!!
            tap(cell(second,"1.21.11")!!)
            assertEquals(1,v.table.selected)
            assertTrue(second.isSelected)
            assertSame(second,find(v,"1.21.11 2026-01-01 release"))
            assertEquals("1.21.11",v.name.text.toString())
            // Filtering retains original indices; tap a date column instead of version label.
            val filter=if(modern){
                fun input(root:View):android.widget.EditText? {
                    if(root is android.widget.EditText)return root
                    if(root is ViewGroup)for(i in 0 until root.childCount)input(root.getChildAt(i))?.let{return it}
                    return null
                }
                input(v.table)!!
            }else((v.table.getChildAt(1) as ViewGroup).getChildAt(1) as android.widget.EditText)
            filter.setText("1.20.1")
            render("version-selector-filtered-"+suffix,v,w,h)
            tap(cell(find(v,"1.20.1 2026-01-01 release")!!,"2026-01-01")!!)
            assertEquals(2,v.table.selected)
            assertEquals("1.20.1",v.name.text.toString())
            if(modern){
                val anchor=cell(v,"Загрузчик: Нет ▾")!!
                assertTrue(anchor.performClick())
                shadowOf(Looper.getMainLooper()).idle()
                val menu=PrismMenu.active(anchor)!!
                assertTrue(find(menu.contentView,"Fabric")!!.performClick())
                assertNotNull(cell(v,"Загрузчик: Fabric ▾"))
                render("version-selector-loader-"+suffix,v,w,h)
            }
            assertTrue(cell(v,"OK")!!.performClick())
            manager.executePendingTransactions()
            val destination=manager.findFragmentByTag(InstallGameFragment.TAG)!!
            assertEquals("1.20.1",destination.requireArguments().getString(InstallGameFragment.BUNDLE_MC_VERSION))
            assertEquals("1.20.1",destination.requireArguments().getString("dotcraft_name"))
            if(modern)assertEquals("Fabric",destination.requireArguments().getString("dotcraft_loader"))
        } finally {
            manager.popBackStackImmediate()
            if(f.isAdded)manager.beginTransaction().remove(f).commitNow()
            bus.removeStickyEvent(com.movtery.zalithlauncher.event.sticky.MinecraftVersionValueEvent::class.java)
            previous?.let{bus.postSticky(it)}
            PrismAppearance.previewForTest(a,previousAppearance)
        }
    }

    @Test fun downloadBrowser(){
        val a=setup(876,529)
        val binding=com.movtery.zalithlauncher.databinding.FragmentDownloadResourceBinding.inflate(a.layoutInflater)
        val preview=PrismResourcePreview.install(binding);PrismSkin.apply(binding.root)
        binding.loadingLayout.visibility=View.GONE;binding.statusText.visibility=View.GONE;binding.recyclerView.visibility=View.VISIBLE
        binding.recyclerView.layoutManager=androidx.recyclerview.widget.LinearLayoutManager(a)
        render("download-browser",binding.root,876,529)
        assertEquals(View.GONE,binding.operateMainLayout.visibility);assertTrue(binding.filterToggle.performClick());assertEquals(View.VISIBLE,binding.operateMainLayout.visibility)
        val item=com.movtery.zalithlauncher.feature.download.item.InfoItem(com.movtery.zalithlauncher.feature.download.enums.Classify.MODPACK,com.movtery.zalithlauncher.feature.download.enums.Platform.MODRINTH,"fixture","fixture",arrayOf("Test"),"Test pack","Test description",12,java.util.Date(0),null,emptyList())
        var opened=false;preview.show(item){opened=true}
        val child=preview.getChildAt(preview.childCount-1);assertTrue(child.performClick());assertTrue(opened)
    }
    @Test fun instancePages(){
        val a=setup(940,750)
        val folder=File(a.cacheDir,"Test").apply{mkdirs()}
        val cfg=VersionConfig(folder).apply{setIsolationType(VersionConfig.IsolationType.ENABLE)}
        val v=Version(folder.parent!!,folder.path,cfg,true)
        val listField=VersionsManager::class.java.getDeclaredField("versions").apply{isAccessible=true}
        @Suppress("UNCHECKED_CAST") val list=listField.get(VersionsManager) as java.util.concurrent.CopyOnWriteArrayList<Version>
        list.clear();list.add(v)
        VersionsManager::class.java.getDeclaredField("currentGameInfo").apply{isAccessible=true}.set(VersionsManager,CurrentGameInfo("Test"))
        val f=VersionManagerFragment();val view=attach(a,f)
        render("instance-version",view,940,750)
        listOf("Minecraft Log" to "minecraftlog","Mods" to "mods","Resource packs" to "resourcepacks","Shader packs" to "shaderpacks","Worlds" to "worlds","Screenshots" to "screenshots","Notes" to "notes","Servers" to "servers","Other logs" to "logs").forEach{(label,id)->assertTrue(find(view,label)!!.performClick());render("instance-$id",view,940,750)}
        // Instance settings uses the real renderer and runtime managers; exercise it separately.
        assertTrue(find(view,"Settings")!!.performClick());render("instance-settings",view,940,750)
    }
}
