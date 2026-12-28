package com.movtery.zalithlauncher.ui.fragment

import android.net.Uri
import android.os.Bundle
import android.view.*
import android.widget.*
import com.movtery.anim.AnimPlayer
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.plugins.driver.DriverPluginManager
import com.movtery.zalithlauncher.renderer.Renderers
import com.movtery.zalithlauncher.setting.AllSettings as S
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.ui.dotcraft.PrismWindow
import com.movtery.zalithlauncher.ui.dotcraft.NovaWorkspaceNav
import com.movtery.zalithlauncher.ui.dotcraft.NovaColumns
import com.movtery.zalithlauncher.ui.dotcraft.PrismUiScale
import com.movtery.zalithlauncher.ui.dotcraft.PrismScaleControl
import com.movtery.zalithlauncher.ui.dotcraft.GameResolutionControl
import com.movtery.zalithlauncher.ui.dotcraft.GameOverlayControl
import com.movtery.zalithlauncher.ui.dotcraft.PrismSettingsSearch
import com.movtery.zalithlauncher.ui.dotcraft.PrismJavaStatus
import com.movtery.zalithlauncher.launch.GameRuntimeResolver
import com.movtery.zalithlauncher.feature.monitor.GameMonitorSettings
import com.movtery.zalithlauncher.feature.unpack.OptionalRuntimeInstaller
import com.movtery.zalithlauncher.task.Task
import com.movtery.zalithlauncher.task.TaskExecutors
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.Companion.BG
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.Companion.PANEL
import com.movtery.zalithlauncher.utils.ZHTools
import net.kdt.pojavlaunch.Architecture
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.contracts.OpenDocumentWithExtension
import net.kdt.pojavlaunch.multirt.MultiRTUtils
import net.kdt.pojavlaunch.multirt.MultiRTConfigDialog
import kotlin.math.min

/** New Prism-like settings surface bound directly to Zalith's persistent settings units. */
class SettingsFragment:FragmentWithAnim() {
    companion object { const val TAG="SettingsFragment" }
    private lateinit var ui:DesktopUi
    private var body:LinearLayout?=null
    private var nav:LinearLayout?=null
    private var active=0
    private var subtab=0
    private var window:PrismWindow?=null
    private var runtimeDownloading=false
    private val vmImport=registerForActivityResult(OpenDocumentWithExtension("xz")){uris:List<Uri>?->uris?.firstOrNull()?.let{uri->context?.let{Tools.installRuntimeFromUri(it,uri)}}}
    private fun tr(a:String,b:String)=ui.tr(a,b)
    override fun onCreateView(inflater:LayoutInflater,container:ViewGroup?,state:Bundle?):View {
        ui=DesktopUi(requireContext());Settings.refreshSettings()
        active=(state?.getInt("dotcraft_settings_page") ?: arguments?.getInt("dotcraft_settings_page",0) ?: 0).coerceIn(0,if(ui.nova)9 else 7)
        subtab=(state?.getInt("dotcraft_settings_subtab") ?: arguments?.getInt("dotcraft_settings_subtab",0) ?: 0).coerceIn(0,2)
        val root=PrismWindow(requireContext(),tr("Settings — Prism Mobile","Настройки — Prism Mobile"),true,false){forceBack()};window=root;nav=root.navigation;body=root.content;root.settingsBody();if(ui.nova){root.workspace("settings"){NovaWorkspaceNav.navigate(this,it)};root.settingsNavigation();root.headingAction(tr("Search","Поиск")){openSearch()};root.hideFooter()}else root.bottom({help()},listOf(tr("Close","Закрыть") to {forceBack()},tr("Search","Поиск") to {openSearch()}));render();return root
    }
    private fun openSearch(){
        PrismSettingsSearch.show(ui){entry->
            if(entry.page==6){ZHTools.swapFragmentWithAnim(this,AccountFragment::class.java,AccountFragment.TAG,null)}
            else{val target=PrismSettingsSearch.destination(entry,ui.nova);active=target.first;subtab=target.second;render();body?.let{PrismSettingsSearch.reveal(it,ui,entry)}}
        }
    }
    private fun requestRuntime(major:Int){
        if(runtimeDownloading||isTaskRunning()||net.kdt.pojavlaunch.services.GameService.isActive()||!OptionalRuntimeInstaller.canInstall(major)){
            Toast.makeText(requireContext(),tr("Wait until the current task finishes","Дождитесь окончания операции"),Toast.LENGTH_SHORT).show();return
        }
        com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(requireContext())
            .setTitle(tr("Download Java ","Скачать Java ")+major)
            .setMessage(tr("Download and verify the compatible Android runtime now? The current Java selection will not change.",
                "Скачать и проверить совместимую среду Android? Текущий выбор Java не изменится."))
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(tr("Download","Скачать")){_,_->
                if(runtimeDownloading||isTaskRunning()||net.kdt.pojavlaunch.services.GameService.isActive())return@setPositiveButton
                runtimeDownloading=true
                Task.runTask{OptionalRuntimeInstaller.install(major)}
                    .onThrowable(TaskExecutors.getAndroidUI()){error->if(isAdded)Tools.showError(requireContext(),error)}
                    .finallyTask(TaskExecutors.getAndroidUI()){runtimeDownloading=false;if(isAdded&&view!=null)render()}
                    .execute()
            }.show()
    }
    private fun help(){com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(requireContext()).setTitle(tr("Settings help","Справка")).setMessage(tr("Settings are saved immediately. Mobile-only graphics, controls and Java runtime options use the Zalith engine.","Настройки сохраняются сразу. Мобильные параметры графики, управления и Java используют движок Zalith.")).setPositiveButton(android.R.string.ok,null).show()}
    private fun render(){val n=nav?:return;val base=body?:return;val root=window?:return;n.removeAllViews();base.removeAllViews()
        val labels=listOf(tr("Launcher","Лаунчер"),"Minecraft", "Java",tr("Language","Язык"),tr("Video","Графика"),tr("Controls","Управление"),tr("Accounts","Аккаунты"),tr("Experimental","Экспериментальные"),tr("Downloads & storage","Загрузки и файлы"),tr("HUD & overlay","Оверлей"))
        val icons=listOf(R.drawable.prism_mobile_mark,R.drawable.dc_prism_minecraft,R.drawable.dc_prism_java,R.drawable.dc_prism_language,R.drawable.dc_prism_settings,R.drawable.dc_prism_instance_settings,R.drawable.dc_prism_accounts,R.drawable.dc_prism_about,R.drawable.nova_folder,R.drawable.nova_meter)
        val order=if(ui.nova)listOf(0,1,4,2,5,9,8,7)+(if(active==3||active==6)listOf(active)else emptyList())else (0..7).toList()
        for(i in order){
            root.nav(labels[i],icons[i],active==i){
                if(i==6)ZHTools.swapFragmentWithAnim(this,AccountFragment::class.java,AccountFragment.TAG,null)
                else{active=i;subtab=0;render()}
            }
        }
        root.settingsBody()
        root.heading(if(ui.nova)tr("Settings","Настройки")else labels[active],if(ui.nova)0 else icons[active])
        if(ui.nova)root.categoryMenu(labels[active],order.map{i->com.movtery.zalithlauncher.ui.dotcraft.PrismMenu.Item(labels[i],icons[i],selected=active==i){if(i==6)ZHTools.swapFragmentWithAnim(this,AccountFragment::class.java,AccountFragment.TAG,null)else{active=i;subtab=0;render()}}})
        val tabs=when(active){0->if(ui.nova)emptyList()else listOf(tr("Features","Функции"),tr("User Interface","Интерфейс"),tr("Console","Консоль"));1->if(ui.nova)emptyList()else listOf(tr("General","Общие"),tr("Tweaks","Дополнительно"));2->listOf(tr("General","Общие"),tr("Management","Управление"));8->listOf(tr("Downloads","Загрузки"),tr("Folders","Папки"));else->emptyList()}
        if(tabs.isNotEmpty()){val tabRow=ui.row().apply{setPadding(0,0,0,0)};tabs.forEachIndexed{i,t->val field=ui.tab(t,i==subtab){subtab=i;render()};tabRow.addView(field,LinearLayout.LayoutParams(-2,ui.dp(36)).apply{marginEnd=ui.dp(2)})};root.installHeader(tabRow)}else root.installHeader(null)
        val b=ui.col();base.addView(b,LinearLayout.LayoutParams(-1,-2));(base.parent as? ScrollView)?.scrollTo(0,0)
        val subtitle=when(active){
            0->tr("Launcher preferences · Changes are saved immediately","Настройки лаунчера · Сохраняются автоматически")
            1->tr("Game window, overlays and performance","Окно игры, оверлеи и производительность")
            2->tr("Runtime and memory allocation","Среда Java и выделение памяти")
            3->tr("Language used in Minecraft","Язык интерфейса Minecraft")
            4->tr("Graphics renderer and display","Графический движок и экран")
            5->tr("Touchscreen, mouse, gyroscope and controller","Сенсорный экран, мышь, гироскоп и геймпад")
            7->tr("Advanced options may affect stability","Расширенные параметры могут влиять на стабильность")
            else->""
        }
        if(!ui.nova&&subtitle.isNotBlank())ui.line(b,subtitle)
        when(active){
            0->renderLauncher(b)
            1->renderMinecraft(b,labels)
            2->renderJava(b)
            3->renderLanguage(b)
            4->renderVideo(b)
            5->renderControls(b)
            6->renderAccounts(b)
            7->renderExperimental(b)
            8->renderStorage(b)
            9->renderOverlay(b)
        }
    }

    private fun renderLauncher(b:LinearLayout){
        if(ui.nova){
            val columns=NovaColumns(requireContext());b.addView(columns,LinearLayout.LayoutParams(-1,-2))
            renderAppearance(columns.left)
            val general=ui.group(columns.right,tr("Launch and console","Запуск и журнал"))
            ui.toggle(general,tr("Close launcher after startup","Закрывать лаунчер после запуска"),S.quitLauncher)
            ui.toggle(general,tr("Enable launch log","Логирование"),S.enableLogOutput)
            val updates=ui.group(columns.right,tr("Updates","Обновления"))
            val update=ui.button(tr("Check updates","Проверить обновления")){com.movtery.zalithlauncher.ui.dotcraft.PrismUpdateDialog.show(this)}.apply{
                ui.buttonIcon(this,R.drawable.nova_refresh);minimumHeight=ui.dp(44);contentDescription=tr("Prism Mobile update center","Центр обновлений Prism Mobile")
            }
            ui.settingRow(updates,com.movtery.zalithlauncher.BuildConfig.VERSION_NAME,update,210)
            val tools=ui.group(columns.right,tr("Game tools","Игровые инструменты"))
            ui.settingAction(tools,tr("Performance, compatibility and recovery","Производительность, совместимость и восстановление")){com.movtery.zalithlauncher.ui.dotcraft.PrismReviewTools.show(this,runCatching{com.movtery.zalithlauncher.feature.version.VersionsManager.getCurrentVersion()}.getOrNull()){if(isAdded)render()}}
            return
        }
when(subtab){
                0->{
                    if(ui.nova){
                        val session=ui.group(b,tr("After launch","После запуска"))
                        ui.toggle(session,tr("Close launcher after startup","Закрывать лаунчер после запуска"),S.quitLauncher)
                    }
                    val tools=ui.group(b,tr("Game tools","Игровые инструменты"))
                    ui.settingAction(tools,tr("Performance, compatibility and recovery","Производительность, совместимость и восстановление")){com.movtery.zalithlauncher.ui.dotcraft.PrismReviewTools.show(this,runCatching{com.movtery.zalithlauncher.feature.version.VersionsManager.getCurrentVersion()}.getOrNull()){if(isAdded)render()}}
                    if(!ui.nova)ui.settingAction(tools,tr("Mobile options","Мобильные настройки")){com.movtery.zalithlauncher.ui.dotcraft.PrismMobileOptionsDialog.show(requireActivity())}
                    val updates=ui.group(b,tr("Updates","Обновления"))
                    ui.settingAction(updates,tr("Prism Mobile update center","Центр обновлений Prism Mobile")){com.movtery.zalithlauncher.ui.dotcraft.PrismUpdateDialog.show(this)}
                    if(!ui.nova){renderFolders(b);renderDownloads(b)}
                }
                1->{renderAppearance(b)}
                else->{val g=ui.group(b,tr("Console Settings","Консоль"));ui.toggle(g,tr("Enable launch log","Логирование"),S.enableLogOutput);if(!ui.nova)ui.toggle(g,tr("Close launcher after startup","Закрывать лаунчер после запуска"),S.quitLauncher)}
            }
    }

    private fun renderAppearance(b:LinearLayout){
        val g=ui.group(b,tr("User Interface","Интерфейс"))
        com.movtery.zalithlauncher.ui.dotcraft.PrismAppearance.add(ui,g,{isTaskRunning()||net.kdt.pojavlaunch.services.GameService.isActive()}){requireActivity().recreate()}
        fun applyScale(percent:Int){
            if(isTaskRunning())Toast.makeText(requireContext(),tr("Wait for the current task before changing scale.","Дождитесь окончания операции перед изменением масштаба."),Toast.LENGTH_SHORT).show()
            else if(PrismUiScale.save(requireContext(),percent))requireActivity().recreate()
            else Toast.makeText(requireContext(),tr("Could not save interface scale.","Не удалось сохранить масштаб."),Toast.LENGTH_SHORT).show()
        }
        if(ui.nova){
            val percent=PrismUiScale.get(requireContext())
            val scale=ui.button("$percent% ▾"){}.apply{contentDescription=tr("Launcher interface scale","Масштаб интерфейса лаунчера");minimumHeight=ui.dp(44)}
            scale.setOnClickListener{
                var dialog:androidx.appcompat.app.AlertDialog?=null
                val control=PrismScaleControl(requireContext(),percent){chosen->dialog?.dismiss();applyScale(chosen)}
                dialog=com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(requireContext())
                    .setTitle(tr("Interface scale","Масштаб интерфейса")).setView(control).setNegativeButton(android.R.string.cancel,null).show()
            }
            ui.settingRow(g,tr("Interface scale","Масштаб интерфейса"),scale,230)
        }else g.addView(PrismScaleControl(requireContext(),PrismUiScale.get(requireContext()),::applyScale),LinearLayout.LayoutParams(-1,-2))
        com.movtery.zalithlauncher.ui.dotcraft.PrismLayoutDensity.addControl(ui,g,{isTaskRunning()}){requireActivity().recreate()}
        if(ui.nova){
            val mode=com.movtery.zalithlauncher.feature.appearance.LauncherIconManager.current(requireContext())
            val summary=when(mode){
                com.movtery.zalithlauncher.feature.appearance.LauncherIconManager.Mode.CLASSIC->"Prism"
                com.movtery.zalithlauncher.feature.appearance.LauncherIconManager.Mode.GRASS->tr("Grass","Трава")
                com.movtery.zalithlauncher.feature.appearance.LauncherIconManager.Mode.MINIMAL->tr("Cube","Куб")
                else->"Split"
            }
            val icon=ui.button("$summary ▾"){com.movtery.zalithlauncher.ui.dotcraft.LauncherIconControl.show(ui){if(isAdded)render()}}.apply{minimumHeight=ui.dp(44)}
            ui.buttonIcon(icon,R.drawable.prism_mobile_mark)
            ui.settingRow(g,tr("App icon","Иконка приложения"),icon,230)
        }else{
            val appIcon=ui.group(b,tr("App icon","Иконка приложения"))
            com.movtery.zalithlauncher.ui.dotcraft.LauncherIconControl.add(ui,appIcon){if(isAdded)render()}
        }
        ui.toggle(g,tr("Show detailed resource names","Полные имена ресурсов"),S.addFullResourceName)
        if(!ui.nova)renderDownloadChecks(b)
        ui.toggle(g,tr("Animations","Анимации"),S.animation)
        ui.toggle(g,tr("Ignore display cutout","Игнорировать вырез"),S.ignoreNotchLauncher)
    }

    private fun renderFolders(b:LinearLayout){
                    val folders=ui.group(b,tr("Folders","Папки"))
                    listOf(
                        tr("Instances","Сборки") to com.movtery.zalithlauncher.feature.customprofilepath.ProfilePathHome.getVersionsHome(),
                        tr("Mods","Моды") to (com.movtery.zalithlauncher.feature.customprofilepath.ProfilePathHome.getGameHome()+"/mods"),
                        "Java" to com.movtery.zalithlauncher.utils.path.PathManager.DIR_MULTIRT_HOME,
                        tr("Skins","Скины") to com.movtery.zalithlauncher.utils.path.PathManager.DIR_USER_SKIN.absolutePath,
                        tr("Download cache","Кэш загрузок") to com.movtery.zalithlauncher.utils.path.PathManager.DIR_CACHE.absolutePath
                    ).forEach{(label,path)->
                        val open=ui.button(java.io.File(path).name+"  ›"){
                            java.io.File(path).mkdirs()
                            ZHTools.swapFragmentWithAnim(this,FilesFragment::class.java,FilesFragment.TAG,Bundle().apply{putString(FilesFragment.BUNDLE_LIST_PATH,path)})
                        }.apply{minimumHeight=ui.dp(38);contentDescription=path;tooltipText=path}
                        ui.settingRow(folders,label,open,230)
                    }
    }
    private fun renderDownloadChecks(b:LinearLayout){
        val downloads=ui.group(b,tr("Android download options","Загрузки Android"));ui.toggle(downloads,tr("Cache resource images","Кэш изображений"),S.resourceImageCache);ui.toggle(downloads,tr("Verify libraries","Проверка библиотек"),S.checkLibraries);ui.toggle(downloads,tr("Verify version manifest","Проверка манифеста"),S.verifyManifest);
    }
    private fun renderDownloads(b:LinearLayout){
                    val cf=ui.group(b,"CurseForge");ui.line(cf,getString(if(com.movtery.zalithlauncher.feature.download.platform.curseforge.CurseForgeCredentials.isConfigured())R.string.cf_configured else R.string.cf_not_configured));ui.addButton(cf,getString(R.string.cf_settings)){com.movtery.zalithlauncher.feature.download.platform.curseforge.CurseForgeUi.configure(requireContext()){if(isAdded)render()}};ui.addButton(cf,getString(R.string.cf_open_website)){com.movtery.zalithlauncher.feature.download.platform.curseforge.CurseForgeUi.openWebsite(requireContext())};ui.addButton(cf,getString(R.string.cf_clear)){com.movtery.zalithlauncher.feature.download.platform.curseforge.CurseForgeUi.clear(requireContext()){if(isAdded)render()}}
                    val misc=ui.group(b,if(ui.nova)tr("Download settings","Параметры загрузки")else tr("Miscellaneous","Прочее"));ui.slider(misc,tr("Number of concurrent tasks","Одновременные загрузки"),S.maxDownloadThreads,4,64,4,wide=true);ui.choose(misc,tr("Download source","Источник загрузок"),S.downloadSource,resources.getStringArray(R.array.download_source_values).toList(),resources.getStringArray(R.array.download_source_names).toList())
    }
    private fun renderStorage(b:LinearLayout){
        if(subtab==1){
            renderFolders(b)
            ui.settingAction(b,tr("Storage health","Состояние хранилища")){com.movtery.zalithlauncher.ui.dotcraft.PrismStorageHealthDialog.show(this)}
            ui.settingAction(b,tr("Settings backup","Резервная копия настроек")){mobileSettings(4)}
        }else{renderDownloads(b);renderDownloadChecks(b)}
    }
    private fun renderOverlay(b:LinearLayout){
        val monitor=ui.group(b,tr("Performance monitor","Мониторинг производительности"))
        ui.toggle(monitor,tr("Show performance monitor","Показывать мониторинг"),GameMonitorSettings.enabled)
        ui.toggle(monitor,tr("FPS only (compact)","Только FPS (компактный)"),GameMonitorSettings.compact)
        ui.slider(monitor,tr("Monitor size","Размер монитора"),GameMonitorSettings.scale,50,150,10,"%")
        ui.slider(monitor,tr("Monitor opacity","Непрозрачность монитора"),GameMonitorSettings.opacity,20,100,5,"%")
        ui.toggle(monitor,tr("Frame interval graph","График времени кадров"),GameMonitorSettings.graph)
        ui.toggle(monitor,tr("Game process and free RAM","ОЗУ процесса и свободная"),GameMonitorSettings.memory)
        ui.toggle(monitor,tr("Battery temperature / thermal state","Температура батареи / нагрев"),GameMonitorSettings.temperature)
        ui.line(monitor,tr("Drag the monitor in the game overlay settings; the monitor is not part of game recordings.","Перемещение доступно в настройках оверлея игры; мониторинг не попадает в запись игры."))
        val time=ui.group(b,tr("Compact counters","Простые счётчики"))
        ui.toggle(time,tr("Show FPS overlay","Показывать FPS"),S.gameMenuShowFPS)
        ui.toggle(time,tr("Show memory overlay","Показывать память"),S.gameMenuShowMemory)
        ui.slider(time,tr("Overlay refresh rate","Частота обновления"),S.gameMenuInfoRefreshRate,250,3000,250," ms")
        GameOverlayControl.add(ui,ui.group(b,tr("Floating settings button","Плавающая кнопка настроек"))){ }
    }
    private fun mobileSettings(page:Int){com.movtery.zalithlauncher.ui.dotcraft.PrismMobileOptionsDialog.show(requireActivity(),page)}
    private fun renderMinecraft(b:LinearLayout, labels:List<String>){
        if(ui.nova){
            val game=ui.group(b,tr("Instances","Сборки"))
            ui.toggle(game,tr("Separate game folders (instance isolation)","Изоляция игровых папок"),S.versionIsolation)
            val smart=ui.group(b,tr("Smart optimization","Умная оптимизация"))
            com.movtery.zalithlauncher.ui.dotcraft.PerformancePresetControl.add(ui,smart){render()}
            ui.settingAction(smart,tr("Power and thermal settings","Питание и нагрев")){mobileSettings(2)}
            renderLanguage(b)
            return
        }
if(subtab==0){val smart=ui.group(b,tr("Smart optimization","Умная оптимизация"));com.movtery.zalithlauncher.ui.dotcraft.PerformancePresetControl.add(ui,smart){render()};val g=ui.group(b,tr("Game window","Окно игры"));if(!net.kdt.pojavlaunch.GameResolution.isCustom())ui.slider(g,tr("Render resolution","Разрешение рендера"),S.resolutionRatio,25,100,5,"%");GameResolutionControl.add(ui,g){render()};ui.toggle(g,tr("Separate game folders (instance isolation)","Изоляция игровых папок"),S.versionIsolation);val time=ui.group(b,tr("Game time and overlays","Игровое время и оверлеи"));ui.toggle(time,tr("Show FPS overlay","Показывать FPS"),S.gameMenuShowFPS);ui.toggle(time,tr("Show memory overlay","Показывать память"),S.gameMenuShowMemory);com.movtery.zalithlauncher.ui.dotcraft.GameOverlayControl.add(ui,time){ };ui.slider(time,tr("Overlay refresh rate","Частота обновления"),S.gameMenuInfoRefreshRate,250,3000,250," ms");val monitor=ui.group(b,tr("Performance monitor","Мониторинг производительности"));ui.toggle(monitor,tr("Show performance monitor","Показывать мониторинг"),GameMonitorSettings.enabled);ui.toggle(monitor,tr("FPS only (compact)","Только FPS (компактный)"),GameMonitorSettings.compact);ui.slider(monitor,tr("Monitor size","Размер монитора"),GameMonitorSettings.scale,50,150,10,"%");ui.slider(monitor,tr("Monitor opacity","Непрозрачность монитора"),GameMonitorSettings.opacity,20,100,5,"%");ui.toggle(monitor,tr("Frame interval graph","График времени кадров"),GameMonitorSettings.graph);ui.toggle(monitor,tr("Game process and free RAM","ОЗУ процесса и свободная"),GameMonitorSettings.memory);ui.toggle(monitor,tr("Battery temperature / thermal state","Температура батареи / нагрев"),GameMonitorSettings.temperature);ui.line(monitor,tr("Drag the monitor in the game overlay settings; the monitor is not part of game recordings.","Перемещение доступно в настройках оверлея игры; мониторинг не попадает в запись игры."));val misc=ui.group(b,tr("Miscellaneous","Прочее"));ui.toggle(misc,tr("Close launcher after startup","Закрывать лаунчер после запуска"),S.quitLauncher)}else{val g=ui.group(b,tr("Tweaks","Дополнительно"));ui.toggle(g,tr("Sustained performance","Устойчивая производительность"),S.sustainedPerformance);ui.toggle(g,tr("VSync","VSync"),S.forceVsync);ui.toggle(g,tr("Alternative rendering surface","Альтернативная поверхность"),S.alternateSurface);com.movtery.zalithlauncher.ui.dotcraft.PerformancePresetControl.add(ui,g){render()};val android=ui.group(b,tr("Android settings","Настройки Android"));listOf(4,5,7).forEach{i->ui.addButton(android,labels[i]){active=i;subtab=0;render()}}}
    }

    private fun renderJava(b:LinearLayout){
val total=Tools.getTotalDeviceMemory(requireContext());val max=(if(Architecture.is32BitsDevice()||total<2048) min(total,1024) else total-(if(total<3064)800 else 1024)).coerceAtLeast(256);val inventory=runCatching{MultiRTUtils.getRuntimes().map{MultiRTUtils.forceReread(it.name)}}.getOrDefault(emptyList());val runtimes=inventory.filter{GameRuntimeResolver.isUsable(it)};if(subtab==0){val mem=ui.group(b,tr("Memory","Память"));ui.valueRow(mem,tr("Minimum memory allocation","Минимальная память"),tr("Automatic","Автоматически"));ui.slider(mem,tr("Maximum memory allocation","Максимальная память"),S.ramAllocation.value,256,max,64," MiB");ui.valueRow(mem,tr("Device RAM","ОЗУ телефона"),"$total MiB");com.movtery.zalithlauncher.feature.performance.PerformancePreset.selectedPlan()?.let{plan->ui.line(mem,tr("Smart profile next launch: ","Умный профиль при следующем запуске: ")+com.movtery.zalithlauncher.feature.performance.SmartPerformanceAdvisor.effectiveHeap(plan,S.ramAllocation.value.getValue())+" MiB. "+tr("Changing the manual allocation takes priority.","Ручное изменение ОЗУ имеет приоритет."))};if(ui.nova)ui.settingAction(mem,tr("Memory recommendation","Подбор ОЗУ")){mobileSettings(1)};val java=ui.group(b,tr("Java Runtime","Среда Java"))
                val runtimeLabel=if(ui.nova&&S.selectRuntimeMode.getValue()=="ask_me")tr("Ask at launch","Спрашивать при запуске")else if(ui.nova&&S.selectRuntimeMode.getValue()=="auto")tr("Auto","Авто")else S.defaultRuntime.getValue().ifBlank{tr("Auto","Авто")};val runtimeBtn=ui.button(runtimeLabel+" ▾"){}.apply{minimumHeight=ui.dp(38);contentDescription=tr("Select Java runtime","Выбрать среду Java")}
                runtimeBtn.setOnClickListener{
                    val ids=listOf("")+(if(ui.nova)listOf("@ask")else emptyList())+runtimes.map{it.name}
                    val names=listOf(tr("Select automatically","Автоматический выбор"))+(if(ui.nova)listOf(tr("Ask at launch","Спрашивать при запуске"))else emptyList())+runtimes.map{it.name}
                    com.movtery.zalithlauncher.ui.dotcraft.PrismMenu.show(runtimeBtn,"Java",names.mapIndexed{i,name->
                        com.movtery.zalithlauncher.ui.dotcraft.PrismMenu.Item(name,R.drawable.dc_prism_java,selected=if(ui.nova)when(S.selectRuntimeMode.getValue()){ "auto"->i==0;"ask_me"->i==1;else->i>=2&&ids[i]==S.defaultRuntime.getValue()}else ids[i]==S.defaultRuntime.getValue()){
                            if(ui.nova&&i==1){S.selectRuntimeMode.put("ask_me").save()}else{S.defaultRuntime.put(ids[i]).save();S.selectRuntimeMode.put(if(ids[i].isBlank())"auto" else "default").save()};render()
                        }
                    })
                }
                ui.settingRow(java,tr("Java runtime","Среда Java"),runtimeBtn,230)
                val autodetect=ui.button(tr("Auto-detect","Автопоиск")){
                    S.selectRuntimeMode.put("auto").save();S.defaultRuntime.put("").save();render()
                }.apply{minimumHeight=ui.dp(38);contentDescription=tr("Detect Java automatically","Автоматически подобрать Java")}
                if(!ui.nova)ui.settingRow(java,tr("Automatic runtime selection","Автоматический подбор"),autodetect,172)
                val manage=ui.button(tr("Manage Java","Управление Java")){subtab=1;render()}.apply{minimumHeight=ui.dp(38)}
                ui.settingRow(java,tr("Installed runtimes","Установленные среды"),manage,230)
                ui.toggle(java,tr("Java sandbox","Песочница Java"),S.javaSandbox)
                if(!ui.nova)java.addView(CheckBox(requireContext()).apply{text=tr("Autodetect Java version","Автоопределять Java");isChecked=S.selectRuntimeMode.getValue()=="auto";setTextColor(DesktopUi.TEXT);textSize=13f;setOnCheckedChangeListener{_,checked->if(checked){S.selectRuntimeMode.put("auto").save()}else{val ids=resources.getStringArray(R.array.select_java_runtime_values);ids.firstOrNull{it!="auto"}?.let{S.selectRuntimeMode.put(it).save()}}}},LinearLayout.LayoutParams(-1,ui.dp(30)))
                ui.line(java,tr("JVM arguments:","Аргументы JVM:"));val args=ui.edit("",S.javaArgs.getValue()).apply{setSingleLine(false);minLines=4;gravity=Gravity.TOP or Gravity.START};java.addView(args,LinearLayout.LayoutParams(-1,ui.dp(100)));val apply=ui.row().apply{gravity=Gravity.END};apply.addView(ui.button(tr("Apply","Применить")){S.javaArgs.put(args.text.toString()).save()},LinearLayout.LayoutParams(ui.dp(78),ui.dp(38)));java.addView(apply)
                }else{PrismJavaStatus.add(ui,b,inventory){major->requestRuntime(major)};val g=ui.group(b,tr("Installed Java versions","Установленные Java"));if(inventory.isEmpty())ui.line(g,tr("No runtime records found","Нет установленных сред"));inventory.forEach{rt->val details="${rt.versionString ?: tr("Unknown version","Неизвестная версия")} · ${rt.arch ?: "—"}";ui.line(g,"${rt.name} — $details · "+if(GameRuntimeResolver.isUsable(rt))tr("Ready","Готова")else tr("Needs repair","Нужна проверка"))};ui.addButton(g,tr("Refresh runtime list","Обновить список Java")){render()};ui.addButton(g,tr("Import Java runtime (.tar.xz)","Импорт Java (.tar.xz)")){vmImport.launch("xz")};ui.addButton(g,tr("Manage installed Java runtimes","Управление Java")){MultiRTConfigDialog().apply{prepare(requireContext(),vmImport)}.show()}}
    }

    private fun renderLanguage(b:LinearLayout){
val g=ui.group(b,tr("Minecraft language","Язык Minecraft"));ui.toggle(g,tr("Automatic Minecraft language","Автоязык Minecraft"),S.autoSetGameLanguage);ui.choose(g,tr("Game language","Язык игры"),S.setGameLanguage,resources.getStringArray(R.array.all_game_language_value).toList(),resources.getStringArray(R.array.all_game_language).toList())
    }

    private fun renderVideo(b:LinearLayout){
val graphics=ui.group(b,tr("Renderer","Рендерер"));Renderers.init();val compatible=Renderers.getCompatibleRenderers(requireContext())
                val rs=compatible.first
                val stored=S.renderer.getValue()
                val uuidIndex=rs.rendererIdentifier.indexOf(stored)
                // Older installs store a renderer backend ID (opengles2, vulkan_zink).
                // Resolve it for display only. A deliberate selection persists the registered UUID.
                val rendererIndex=if(uuidIndex>=0)uuidIndex else compatible.second.indexOfFirst{it.getRendererId()==stored}
                val unavailable=tr("Unavailable — choose renderer","Недоступен · выберите рендерер")
                ui.choose(graphics,tr("Renderer","Рендерер"),S.renderer,rs.rendererIdentifier,rs.rendererNames,rendererIndex,unavailable);ui.choose(graphics,tr("Graphics driver","Графический драйвер"),S.driver,DriverPluginManager.getDriverNameList());ui.settingAction(graphics,tr("GPU driver manager","Менеджер драйверов GPU")){com.movtery.zalithlauncher.ui.dotcraft.PrismDriverDialog.show(requireActivity(),null)};val display=ui.group(b,tr("Display and performance","Экран и производительность"));if(!net.kdt.pojavlaunch.GameResolution.isCustom())ui.slider(display,tr("Render resolution","Разрешение рендера"),S.resolutionRatio,25,100,5,"%");GameResolutionControl.add(ui,display){render()};ui.toggle(display,"VSync",S.forceVsync);ui.toggle(display,tr("VSync in Zink","VSync в Zink"),S.vsyncInZink);ui.toggle(display,tr("Sustained performance","Устойчивая производительность"),S.sustainedPerformance);ui.toggle(display,tr("Alternative rendering surface","Альтернативная поверхность"),S.alternateSurface);ui.toggle(display,tr("Prefer system Vulkan driver","Системный Vulkan-драйвер"),S.zinkPreferSystemDriver);ui.toggle(display,tr("Ignore display cutout","Игнорировать вырез"),S.ignoreNotch);if(ui.nova)ui.settingAction(display,tr("Display refresh rate","Частота экрана")){mobileSettings(0)}
    }

    private fun renderControls(b:LinearLayout){
val touch=ui.group(b,tr("Touch controls","Сенсорное управление"));ui.settingAction(touch,tr("Edit touch controls","Редактор управления")){ZHTools.swapFragmentWithAnim(this,ControlButtonFragment::class.java,ControlButtonFragment.TAG,null)};ui.slider(touch,tr("Button scale","Размер кнопок"),S.buttonScale,50,250,5,"%");val mouse=ui.group(b,tr("Mouse and gestures","Мышь и жесты"));ui.slider(mouse,tr("Mouse sensitivity","Чувствительность мыши"),S.mouseSpeed,25,200,5,"%");ui.slider(mouse,tr("Pointer scale","Размер курсора"),S.mouseScale,25,200,5,"%");ui.toggle(mouse,tr("Virtual mouse at launch","Виртуальная мышь при запуске"),S.virtualMouseStart);ui.toggle(mouse,tr("Disable gestures","Отключить жесты"),S.disableGestures);ui.toggle(mouse,tr("Disable double tap","Отключить двойное касание"),S.disableDoubleTap);ui.slider(mouse,tr("Long press delay","Задержка долгого нажатия"),S.timeLongPressTrigger,100,700,25," ms");val gyro=ui.group(b,tr("Gyroscope","Гироскоп"));ui.toggle(gyro,tr("Gyroscope","Гироскоп"),S.enableGyro);ui.slider(gyro,tr("Gyro sensitivity","Чувствительность гироскопа"),S.gyroSensitivity,25,300,5,"%");ui.toggle(gyro,tr("Gyro smoothing","Сглаживание гироскопа"),S.gyroSmoothing);ui.toggle(gyro,tr("Invert gyro X","Инверсия X"),S.gyroInvertX);ui.toggle(gyro,tr("Invert gyro Y","Инверсия Y"),S.gyroInvertY);val pad=ui.group(b,tr("Gamepad","Геймпад"));ui.slider(pad,tr("Gamepad dead zone","Мёртвая зона геймпада"),S.deadZoneScale,25,200,5,"%");if(ui.nova){ui.slider(pad,tr("Touch controller vibration","Вибрация контроллера"),S.tcVibrateDuration,0,300,10," ms");ui.settingAction(b,tr("Advanced sensitivity","Расширенная чувствительность")){mobileSettings(3)}}
    }

    private fun renderAccounts(b:LinearLayout){
ui.line(b,tr("Accounts are managed by the Zalith authentication engine.","Вход выполняет система авторизации Zalith."));ui.addButton(b,tr("Manage accounts","Управление аккаунтами")){ZHTools.swapFragmentWithAnim(this,AccountFragment::class.java,AccountFragment.TAG,null)}
    }

    private fun renderExperimental(b:LinearLayout){
ui.line(b,tr("Experimental changes may reduce stability.","Экспериментальные настройки могут снизить стабильность."));ui.toggle(b,tr("Dump shaders","Дамп шейдеров"),S.dumpShaders);ui.toggle(b,tr("Big-core CPU affinity","Использовать большие ядра CPU"),S.bigCoreAffinity);if(!ui.nova)ui.slider(b,tr("Touch controller vibration","Вибрация контроллера"),S.tcVibrateDuration,0,300,10," ms")
    }
    override fun onSaveInstanceState(outState:Bundle){
        outState.putInt("dotcraft_settings_page",active)
        outState.putInt("dotcraft_settings_subtab",subtab)
        super.onSaveInstanceState(outState)
    }
    override fun onDestroyView(){nav=null;body=null;window=null;super.onDestroyView()}
    override fun slideIn(animPlayer:AnimPlayer){}
    override fun slideOut(animPlayer:AnimPlayer){}
}
