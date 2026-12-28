package net.kdt.pojavlaunch.fragments

import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Bundle
import android.view.*
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.event.single.AccountUpdateEvent
import com.movtery.zalithlauncher.event.single.LaunchGameEvent
import com.movtery.zalithlauncher.event.single.RefreshVersionsEvent
import com.movtery.zalithlauncher.feature.accounts.AccountsManager
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionsManager
import com.movtery.zalithlauncher.feature.version.favorites.FavoritesVersionUtils
import com.movtery.zalithlauncher.task.Task
import com.movtery.zalithlauncher.task.TaskExecutors
import com.movtery.zalithlauncher.ui.activity.SplashActivity
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.ui.dotcraft.DesktopInput
import com.movtery.zalithlauncher.ui.dotcraft.DotCraftPlaytime
import com.movtery.zalithlauncher.ui.dotcraft.HomePresentation
import com.movtery.zalithlauncher.ui.dotcraft.InstanceIconCache
import com.movtery.zalithlauncher.ui.dotcraft.PrismHomeView
import com.movtery.zalithlauncher.ui.dotcraft.PrismMenu
import com.movtery.zalithlauncher.ui.dotcraft.PrismAppearance
import com.movtery.zalithlauncher.ui.dotcraft.PrismNextCovers
import com.movtery.zalithlauncher.ui.fragment.*
import com.movtery.zalithlauncher.utils.ZHTools
import com.movtery.zalithlauncher.utils.file.FileDeletionHandler
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.Tools
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MainMenuFragment:BaseFragment(),PrismHomeView.Listener {
    companion object { const val TAG="MainMenuFragment";const val SHORTCUT_INSTANCE="dotcraft_shortcut_instance" }
    private lateinit var ui:DesktopUi
    private var home:PrismHomeView?=null
    private val iconCache=InstanceIconCache()
    private var activeMenu:PrismMenu?=null
    private var chosen:Version?=null
    private var exportSource:File?=null
    private var systemBars=false
    private fun tr(en:String,ru:String)=ui.tr(en,ru)
    private val exportLauncher=registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")){uri:Uri?->
        val src=exportSource;exportSource=null
        if(uri!=null&&src!=null&&src.isDirectory) {
            val ctx=requireContext().applicationContext;val dialog=ZHTools.createTaskRunningDialog(requireContext());dialog.show()
            Task.runTask {
                val base=src.canonicalFile
                ctx.contentResolver.openOutputStream(uri)?.use { out -> ZipOutputStream(out).use { zip ->
                    src.walkTopDown().onEnter{!Files.isSymbolicLink(it.toPath())}.filter{it.isFile&&!Files.isSymbolicLink(it.toPath())}.forEach { f ->
                        val canonical=f.canonicalFile
                        if(canonical.toPath().startsWith(base.toPath())) {
                            val name=base.name+"/"+base.toPath().relativize(canonical.toPath()).toString().replace(File.separatorChar,'/')
                            zip.putNextEntry(ZipEntry(name));f.inputStream().use{it.copyTo(zip)};zip.closeEntry()
                        }
                    }
                }}?:throw java.io.IOException("Could not open export destination")
            }.ended(TaskExecutors.getAndroidUI()){if(isAdded)Toast.makeText(requireContext(),tr("Instance exported","Сборка экспортирована"),Toast.LENGTH_SHORT).show()}.onThrowable{e->Tools.showErrorRemote(e)}.finallyTask(TaskExecutors.getAndroidUI()){dialog.dismiss()}.execute()
        }
    }
    private var coverTarget:String?=null
    private val coverPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri:Uri?->
        val id=coverTarget;coverTarget=null
        if(uri!=null&&id!=null&&isAdded&&VersionsManager.getVersions().any{it.getVersionName()==id&&it.isValid()})
            importNextImage(uri,id)
    }
    private val backdropPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri:Uri?->
        if(uri!=null&&isAdded)importNextImage(uri,null)
    }
    override fun onSaveInstanceState(outState:Bundle){
        super.onSaveInstanceState(outState);outState.putString("nextCoverTarget",coverTarget)
    }
    private fun importNextImage(uri:Uri,id:String?){
        val app=requireContext().applicationContext
        val dialog=ZHTools.createTaskRunningDialog(requireContext());dialog.show()
        var success=false
        Task.runTask{
            success=runCatching{app.contentResolver.openInputStream(uri)?.use{
                if(id==null)PrismNextCovers.importBackdrop(app,it)else PrismNextCovers.importCover(app,id,it)
            }==true}.getOrDefault(false)
        }.ended(TaskExecutors.getAndroidUI()){
            if(isAdded){
                toast(if(success)tr("Image saved","Изображение сохранено")else tr("Invalid or unsupported image","Неверное или неподдерживаемое изображение"))
                if(success)home?.refreshNextImages()
            }
        }.finallyTask(TaskExecutors.getAndroidUI()){dialog.dismiss()}.execute()
    }
    private fun nextCoverMenu(){
        val v=chosen?:return
        menu(v.getVersionName(),tr("Instance cover","Обложка сборки"),listOf(
            item(tr("Choose local image","Выбрать изображение"),R.drawable.dc_prism_screenshots){
                if(!isTaskRunning()){coverTarget=v.getVersionName();coverPicker.launch(arrayOf("image/png","image/jpeg","image/webp"))}
            },
            item(tr("Use last game screenshot","Использовать последний скриншот"),R.drawable.dc_prism_refresh){
                if(PrismNextCovers.remove(requireContext(),v.getVersionName()))home?.refreshNextImages()
                else toast(tr("Could not remove custom cover","Не удалось удалить обложку"))
            }
        ))
    }
    private fun nextBackdropMenu(){
        menu("view",tr("Workspace background","Фон рабочего экрана"),listOf(
            item(tr("Choose image","Выбрать изображение"),R.drawable.dc_prism_screenshots){
                if(!isTaskRunning())backdropPicker.launch(arrayOf("image/png","image/jpeg","image/webp"))
            },
            item(tr("Use theme background","Фон темы"),R.drawable.dc_prism_refresh){
                if(PrismNextCovers.removeBackdrop(requireContext()))home?.refreshNextImages()
                else toast(tr("Could not remove background","Не удалось удалить фон"))
            },
            item(tr("Next appearance settings","Настройки Prism Next"),R.drawable.dc_prism_settings){
                open(SettingsFragment::class.java,SettingsFragment.TAG,Bundle().apply{putInt("dotcraft_settings_page",0);putInt("dotcraft_settings_subtab",1)})
            }
        ))
    }
    override fun onCreateView(inflater:LayoutInflater,container:ViewGroup?,state:Bundle?):View { ui=DesktopUi(requireContext());if(coverTarget==null)coverTarget=state?.getString("nextCoverTarget");return PrismHomeView(requireContext(),this).also{home=it} }
    override fun onStart(){super.onStart();EventBus.getDefault().register(this)}
    override fun onStop(){EventBus.getDefault().unregister(this);super.onStop()}
    override fun onResume(){super.onResume();refresh()}
    override fun onUpdateTaskCount(taskCount:Int){super.onUpdateTaskCount(taskCount);home?.let{h->h.post{if(home===h)h.setBusy(isTaskRunning())}}}
    override fun onDestroyView(){activeMenu?.dismiss();activeMenu=null;home=null;iconCache.clear();super.onDestroyView()}
    @Subscribe(threadMode=ThreadMode.MAIN) fun versionsChanged(e:RefreshVersionsEvent){if(e.mode==RefreshVersionsEvent.MODE.END)refresh()}
    @Subscribe(threadMode=ThreadMode.MAIN) fun accountChanged(e:AccountUpdateEvent){refresh()}
    private fun refresh(){val h=home?:return;val versions=VersionsManager.getVersions().filter{it.isValid()};val requested=requireActivity().intent.getStringExtra(SHORTCUT_INSTANCE)
        if(requested!=null)versions.firstOrNull{it.getVersionName()==requested}?.let{VersionsManager.saveCurrentVersion(requested);requireActivity().intent.removeExtra(SHORTCUT_INSTANCE);chosen=it;h.post{if(isAdded)EventBus.getDefault().post(LaunchGameEvent())}}
        chosen=VersionsManager.getCurrentVersion();val groups=runCatching{FavoritesVersionUtils.getFavoritesStructure()}.getOrDefault(emptyMap())
        h.setBusy(isTaskRunning())
        h.setPresentation(HomePresentation.read(requireContext()))
        h.update(versions.map{v->val info=v.getVersionInfo();val custom=VersionsManager.getVersionIconFile(v);val customDrawable=loadCustom(custom);val loader=info?.loaderInfo?.firstOrNull()?.name.orEmpty().lowercase();val res=if(PrismAppearance.isNova(requireContext()))when{
            loader.contains("fabric")->R.drawable.nova_instance_fabric
            loader.contains("neoforge")->R.drawable.nova_instance_neoforge
            loader.contains("forge")->R.drawable.nova_instance_forge
            loader.contains("quilt")->R.drawable.nova_instance_quilt
            v.getVersionName().contains("snapshot",true)||Regex("\\d+w\\d+[a-z]").containsMatchIn(v.getVersionName())->R.drawable.nova_instance_snapshot
            else->R.drawable.nova_instance_vanilla
        }else when{loader.contains("fabric")->R.drawable.dc_instance_diamond;loader.contains("neoforge")->R.drawable.dc_instance_iron;loader.contains("forge")->R.drawable.dc_instance_tnt;loader.contains("quilt")->R.drawable.dc_instance_gold;v.getVersionName().contains("snapshot",true)||Regex("\\d+w\\d+[a-z]").containsMatchIn(v.getVersionName())->R.drawable.dc_instance_dirt;else->R.drawable.dc_instance_stone};val stats=DotCraftPlaytime.instanceStats(v.getVersionPath());PrismHomeView.Instance(v.getVersionName(),v.getVersionName(),groups.entries.firstOrNull{v.getVersionName() in it.value}?.key.orEmpty(),customDrawable?:requireContext().getDrawable(res),customDrawable!=null,info?.getInfoString()?.let{"Minecraft $it"}?:"Minecraft ${v.getVersionName()}",HomePresentation.favorite(v.getVersionPath()),stats.seconds,stats.lastPlayed,if(PrismAppearance.supportsCovers(requireContext()))v.getGameDir()else null)},chosen?.getVersionName(),AccountsManager.currentAccount?.username.orEmpty(),DotCraftPlaytime.totalSeconds(requireContext()))
        h.setNextBenchmarkDirectory(chosen?.let{VersionsManager.getZalithVersionPath(it)})
    }
    private fun loadCustom(file:File):android.graphics.drawable.Drawable?=iconCache.get(file)?.let{BitmapDrawable(resources,it)}

    override fun select(id:String){if(isTaskRunning()){toast(tr("Wait for the current task","Дождитесь окончания операции"));return};VersionsManager.getVersions().firstOrNull{it.getVersionName()==id&&it.isValid()}?.let{VersionsManager.saveCurrentVersion(id);chosen=it;refresh()}}
    override fun instanceAction(instance:String,command:String){
        if(!isAdded||isTaskRunning()||command !in setOf("launch","edit"))return
        // Explicit row identity is verified before dispatch; never start the old selection.
        if(VersionsManager.getVersions().none{it.getVersionName()==instance&&it.isValid()})return
        select(instance)
        if(chosen?.getVersionName()==instance&&!isTaskRunning())action(command)
    }
    private fun menu(anchor:String,title:String,options:List<PrismMenu.Item>){
        val view=home?:return
        activeMenu?.dismiss()
        activeMenu=PrismMenu.show(view.menuAnchor(anchor),title,options)
    }
    private fun item(label:String,icon:Int,description:String="",enabled:Boolean=true,separator:Boolean=false,selected:Boolean=false,action:()->Unit)
        =PrismMenu.Item(label,icon,description,enabled,selected,separator,action=action)
    override fun contextEdit(id:String){
        if(isTaskRunning()){toast(tr("Wait for the current task","Дождитесь окончания операции"));return}
        select(id)
        if(chosen?.getVersionName()!=id)return
        home?.post{
            if(!isAdded||chosen?.getVersionName()!=id)return@post
            menu(id,id,listOf(
                item(tr("Launch","Играть"),R.drawable.dc_prism_launch,tr("Start this instance","Запустить сборку")){action("launch")},
                item(tr("Edit","Редактировать"),R.drawable.dc_prism_instance_settings,tr("Versions, mods and settings","Версии, моды и настройки")){action("edit")},
                item(if(HomePresentation.favorite(chosen!!.getVersionPath()))tr("Remove from favorites","Убрать из избранного")else tr("Add to favorites","В избранное"),R.drawable.dc_prism_status_good){action("favorite")},
                item(tr("Rename","Переименовать"),R.drawable.dc_prism_rename){action("rename")},
                item(tr("Change group","Сменить группу"),R.drawable.dc_prism_tag){action("group")},
                item(tr("Folder","Папка"),R.drawable.dc_prism_viewfolder){action("folder")},
                item(tr("Logs","Логи"),R.drawable.dc_prism_log){action("logs")},
                item(tr("Launch options","Варианты запуска"),R.drawable.dc_prism_launch){action("launch_options")},
                item(tr("Export","Экспорт"),R.drawable.dc_prism_export){action("export_options")},
                item(tr("Create shortcut","Создать ярлык"),R.drawable.dc_prism_shortcut){action("shortcut")},
                item(tr("Copy","Копировать"),R.drawable.dc_prism_copy){action("copy")},
                item(tr("Delete","Удалить"),R.drawable.dc_prism_delete,tr("Requires confirmation","Требуется подтверждение"),separator=true){action("delete")}
            )+if(PrismAppearance.supportsCovers(requireContext()))listOf(item(tr("Change cover","Изменить обложку"),R.drawable.dc_prism_screenshots,separator=true){nextCoverMenu()})else emptyList())
        }
    }
    override fun action(id:String){if(!isAdded)return;val v=chosen;when(id){
        "add"->if(!isTaskRunning())open(VersionSelectorFragment::class.java,VersionSelectorFragment.TAG)
        "menu_file","menu_instance","menu_tools"->desktopMenu(id)
        "menu_help"->helpMenu("menu_help")
        "menu_view"->viewOptions("menu_view")
        "find"->home?.showSearch()
        "refresh"->if(!isTaskRunning()&&VersionsManager.canRefresh())VersionsManager.refresh("ClassicDesktop")
        "rename"->if(v!=null&&!isTaskRunning())VersionsManager.openRenameDialog(requireActivity(),v)
        "open_files"->openFolder(File(PathManager.DIR_GAME_HOME))

        "folders"->folders()
        "view"->viewOptions()
        "clear_filters"->{updatePresentation(HomePresentation.read(requireContext()).copy(favoritesOnly=false))}
        "settings"->open(SettingsFragment::class.java,SettingsFragment.TAG)
        "accounts"->accountsMenu()
        "manage_accounts"->if(!isTaskRunning())open(AccountFragment::class.java,AccountFragment.TAG)
        "help"->helpMenu()
        "catalog"->open(DownloadFragment::class.java,DownloadFragment.TAG)
        "resourcepacks"->open(DownloadFragment::class.java,DownloadFragment.TAG,Bundle().apply{putInt("dotcraft_download_page",2)})
        "shaders"->open(DownloadFragment::class.java,DownloadFragment.TAG,Bundle().apply{putInt("dotcraft_download_page",4)})
        "diagnostics"->if(!isTaskRunning())com.movtery.zalithlauncher.ui.dotcraft.PrismReviewTools.show(this,chosen){refresh()}
        "media"->com.movtery.zalithlauncher.ui.dotcraft.PrismMediaManager.show(this,v?.getGameDir())
        "logs"->if(v!=null)openFolder(File(v.getGameDir(),"logs"))else openFolder(File(PathManager.DIR_LAUNCHER_LOG))
        "source"->runCatching{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/evqxywork-stack/PrismMobile")))}.onFailure{toast(tr("No browser available","Нет доступного браузера"))}
        "window_options"->menu("window_options",tr("Window actions","Действия окна"),listOf(
            item(tr("Minimize","Свернуть"),R.drawable.dc_prism_status_bad){action("minimize")},
            item(tr("Fullscreen / system bars","Полноэкранный режим / системные панели"),R.drawable.dc_prism_instance_settings){action("maximize")},
            item(tr("Quit","Закрыть"),R.drawable.dc_prism_status_bad){action("close")}))
        "more_tools"->menu("more_tools",tr("Tools","Инструменты"),listOf(
            item(tr("Settings","Настройки"),R.drawable.dc_prism_settings){action("settings")},
            item(tr("Diagnostics","Диагностика"),R.drawable.dc_prism_log){action("diagnostics")},
            item(tr("Recordings","Записи"),R.drawable.dc_prism_screenshots){action("media")},
            item(tr("Files","Файлы"),R.drawable.dc_prism_viewfolder){action("folders")},
            item(tr("Help & tools","Справка"),R.drawable.dc_prism_help){action("help")},
            item(tr("Source code","Исходный код"),R.drawable.dc_prism_about){action("source")}))

        "next_skin"->if(!isTaskRunning())open(SkinStudioFragment::class.java,SkinStudioFragment.TAG)
        "next_cover"->if(PrismAppearance.supportsCovers(requireContext())&&!isTaskRunning())nextCoverMenu()
        "minimize"->requireActivity().moveTaskToBack(true)
        "maximize"->{systemBars=!systemBars;val a=requireActivity();if(systemBars){a.window.decorView.setOnSystemUiVisibilityChangeListener(null);a.window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);a.window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_VISIBLE}else{Tools.setFullscreen(a)}}
        "close"->com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(requireContext()).setTitle(tr("Quit Prism Mobile?","Закрыть Prism Mobile?" )).setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok){_,_->requireActivity().finish()}.show()
        "launch"->if(v!=null&&!isTaskRunning())EventBus.getDefault().post(LaunchGameEvent())
        "instance_more"->if(v!=null&&!isTaskRunning())menu("instance_more",v.getVersionName(),listOf(
            item(tr("Change group","Сменить группу"),R.drawable.dc_prism_tag){action("group")},
            item(tr("Folder","Папка"),R.drawable.dc_prism_viewfolder){action("folder")},
            item(tr("Logs","Логи"),R.drawable.dc_prism_log){action("logs")},
            item(tr("Change cover","Изменить обложку"),R.drawable.dc_prism_screenshots){action("next_cover")},
            item(tr("Export","Экспорт"),R.drawable.dc_prism_export,separator=true){action("export")},
            item(tr("Whole folder ZIP","ZIP всей папки"),R.drawable.dc_prism_export){action("export_raw")},
            item(tr("Copy","Копировать"),R.drawable.dc_prism_copy){action("copy")},
            item(tr("Create shortcut","Создать ярлык"),R.drawable.dc_prism_shortcut){action("shortcut")},
            item(tr("Delete","Удалить"),R.drawable.dc_prism_delete,separator=true){action("delete")}))
        "launch_options"->if(v!=null)launchOptions(v)
        "favorite"->if(v!=null&&!isTaskRunning()){
            val target=!HomePresentation.favorite(v.getVersionPath())
            if(HomePresentation.setFavorite(v.getVersionPath(),target))refresh()
            else toast(tr("Could not save favorite","Не удалось сохранить избранное"))
        }
        "edit"->if(v!=null&&!isTaskRunning())open(VersionManagerFragment::class.java,VersionManagerFragment.TAG)
        "group"->if(v!=null&&!isTaskRunning())changeGroup(v)
        "folder"->if(v!=null)openFolder(v.getGameDir())
        "export"->if(v!=null&&!isTaskRunning())com.movtery.zalithlauncher.ui.dotcraft.PortableTransferDialog.show(this,v)
        "export_options"->if(v!=null&&!isTaskRunning())exportOptions(v)
        "export_raw"->if(v!=null&&!isTaskRunning()){
            com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(requireContext())
                .setTitle(tr("Export whole instance folder?","Экспортировать всю папку сборки?"))
                .setMessage(tr("This is an unfiltered local archive. Worlds, third-party mod configurations and private data inside the folder may be included. Use portable export for device transfer.","Это архив папки без фильтрации. В него могут попасть миры, настройки сторонних модов и личные данные из папки. Для переноса используйте переносимый архив."))
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton(tr("Choose file","Выбрать файл")){_,_->
                    exportSource=v.getVersionPath();exportLauncher.launch(v.getVersionName()+".zip")
                }.show()
        }
        "copy"->if(v!=null&&!isTaskRunning())VersionsManager.openCopyDialog(requireActivity(),v)
        "delete"->if(v!=null&&!isTaskRunning())com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(requireContext()).setTitle(tr("Delete instance?","Удалить сборку?" )).setMessage(v.getVersionName()+"\n"+tr("This removes its files, including its isolated worlds.","Будут удалены файлы сборки, включая изолированные миры.")).setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok){_,_->FileDeletionHandler(requireActivity(),listOf(v.getVersionPath()),Task.runTask{VersionsManager.refresh("DotCraftDelete")}.ended(TaskExecutors.getAndroidUI()){if(isAdded)refresh()}).start()}.show()
        "shortcut"->if(v!=null)createShortcut(v)
    }}
    override fun sidebarWidthChanged(widthDp:Int){
        if(isAdded)HomePresentation.save(requireContext(),HomePresentation.read(requireContext()).copy(sidebarWidthDp=widthDp))
    }
    private fun updatePresentation(options:HomePresentation.Options){
        HomePresentation.save(requireContext(),options)
        home?.setPresentation(options)
    }
    private fun desktopMenu(id:String){
        val hasInstance=chosen!=null&&!isTaskRunning()
        val ready=!isTaskRunning()
        fun command(en:String,ru:String,res:Int,actionId:String,enabled:Boolean=true,separator:Boolean=false)=
            PrismMenu.Item(tr(en,ru),res,enabled=enabled,separator=separator,shortcut=DesktopInput.hint(actionId)){action(actionId)}
        val (title,options)=when(id){
            "menu_file"->tr("File","Файл") to listOf(
                command("Add instance","Добавить сборку",R.drawable.dc_prism_new,"add",ready),
                command("Launcher folder","Папка лаунчера",R.drawable.dc_prism_viewfolder,"open_files"),
                command("Refresh instances","Обновить список сборок",R.drawable.dc_prism_refresh,"refresh",ready),
                command("Settings","Настройки",R.drawable.dc_prism_settings,"settings",ready,true),
                command("Quit","Выход",R.drawable.dc_prism_status_bad,"close",ready,true))
            "menu_instance"->tr("Instance","Сборка") to listOf(
                command("Launch","Играть",R.drawable.dc_prism_launch,"launch",hasInstance),
                command("Edit","Редактировать",R.drawable.dc_prism_instance_settings,"edit",hasInstance),
                command("Rename","Переименовать",R.drawable.dc_prism_rename,"rename",hasInstance),
                command("Copy","Копировать",R.drawable.dc_prism_copy,"copy",hasInstance),
                command("Change group","Сменить группу",R.drawable.dc_prism_tag,"group",hasInstance),
                command("Folder","Папка",R.drawable.dc_prism_viewfolder,"folder",hasInstance,true),
                command("Logs","Логи",R.drawable.dc_prism_log,"logs",hasInstance),
                command("Export","Экспорт",R.drawable.dc_prism_export,"export_options",hasInstance),
                command("Create shortcut","Создать ярлык",R.drawable.dc_prism_shortcut,"shortcut",hasInstance),
                command("Delete","Удалить",R.drawable.dc_prism_delete,"delete",hasInstance,true))
            else->tr("Tools","Инструменты") to listOf(
                command("Mods and modpacks","Моды и модпаки",R.drawable.dc_prism_centralmods,"catalog",ready),
                command("Resource packs","Ресурспаки",R.drawable.dc_prism_resourcepacks,"resourcepacks",ready),
                command("Shaders","Шейдеры",R.drawable.dc_prism_shaderpacks,"shaders",ready),
                command("Skin Studio","Студия скинов",R.drawable.dc_prism_accounts,"next_skin",ready,true),
                command("Diagnostics and performance","Диагностика и производительность",R.drawable.dc_prism_log,"diagnostics",ready),
                command("Recordings and screenshots","Записи и скриншоты",R.drawable.dc_prism_screenshots,"media",ready),
                command("Manage accounts","Аккаунты",R.drawable.dc_prism_accounts,"manage_accounts",ready,true))
        }
        menu(id,title,options)
    }
    private fun viewOptions(anchor:String="view"){
        val o=HomePresentation.read(requireContext())
        menu(anchor,tr("View and sort","Отображение и сортировка"),listOf(
            item(tr("Grid","Сетка"),R.drawable.dc_prism_minecraft,selected=o.mode==HomePresentation.Mode.GRID){updatePresentation(o.copy(mode=HomePresentation.Mode.GRID))},
            item(tr("List","Список"),R.drawable.dc_prism_notes,selected=o.mode==HomePresentation.Mode.LIST){updatePresentation(o.copy(mode=HomePresentation.Mode.LIST))},
            item(tr("Original order","Исходный порядок"),R.drawable.dc_prism_tag,separator=true,selected=o.sort==HomePresentation.Sort.ORIGINAL){updatePresentation(o.copy(sort=HomePresentation.Sort.ORIGINAL))},
            item(tr("Name","По названию"),R.drawable.dc_prism_rename,selected=o.sort==HomePresentation.Sort.NAME){updatePresentation(o.copy(sort=HomePresentation.Sort.NAME))},
            item(tr("Recently played","Недавно запущенные"),R.drawable.dc_prism_launch,tr("Within each group","Внутри каждой группы"),selected=o.sort==HomePresentation.Sort.RECENT){updatePresentation(o.copy(sort=HomePresentation.Sort.RECENT))},
            item(tr("Playtime","По времени игры"),R.drawable.dc_prism_log,tr("Within each group","Внутри каждой группы"),selected=o.sort==HomePresentation.Sort.PLAYTIME){updatePresentation(o.copy(sort=HomePresentation.Sort.PLAYTIME))},
            item(tr("Favorites only","Только избранные"),R.drawable.dc_prism_status_good,separator=true,selected=o.favoritesOnly){updatePresentation(o.copy(favoritesOnly=!o.favoritesOnly))},
            item(tr("Find instances","Поиск сборок"),R.drawable.dc_prism_minecraft){home?.showSearch()},
            item(tr("Expand groups","Развернуть группы"),R.drawable.dc_prism_viewfolder){home?.setGroupsExpanded(true)},
            item(tr("Collapse groups","Свернуть группы"),R.drawable.dc_prism_viewfolder){home?.setGroupsExpanded(false)},
            item(tr("Menu bar (wide windows)","Строка меню (широкие окна)"),R.drawable.dc_prism_settings,separator=true,selected=o.menuBar){updatePresentation(o.copy(menuBar=!o.menuBar))},
            item(tr("Reset action pane width","Сбросить ширину панели сборки"),R.drawable.dc_prism_refresh,enabled=o.sidebarWidthDp>0){updatePresentation(o.copy(sidebarWidthDp=0))}
        )+if(PrismAppearance.supportsCovers(requireContext()))listOf(
            item(tr("Workspace background","Фон рабочего экрана"),R.drawable.dc_prism_screenshots,separator=true){nextBackdropMenu()},
            item(tr("Change instance cover","Изменить обложку сборки"),R.drawable.dc_prism_screenshots,enabled=chosen!=null&&!isTaskRunning()){nextCoverMenu()}
        )else emptyList())
    }
    private fun launchOptions(v:Version){
        val current=AccountsManager.currentAccount
        val actions=mutableListOf(item(tr("Launch normally","Обычный запуск"),R.drawable.dc_prism_launch,v.getVersionName(),enabled=!isTaskRunning()){action("launch")})
        AccountsManager.allAccounts.filter{it.uniqueUUID!=current?.uniqueUUID}.forEach{account->
            actions+=item(tr("Switch and launch as ${account.username}","Сменить аккаунт и играть: ${account.username}"),R.drawable.dc_prism_accounts,
                tr("Changes the selected launcher account","Изменяет активный аккаунт лаунчера"),enabled=!isTaskRunning()){
                if(!isTaskRunning()){AccountsManager.currentAccount=account;action("launch")}
            }
        }
        actions+=item(tr("Edit instance","Настроить сборку"),R.drawable.dc_prism_instance_settings,separator=true){action("edit")}
        menu("launch_options",tr("Launch options","Варианты запуска"),actions)
    }
    private fun exportOptions(v:Version){
        menu("export_options",tr("Export instance","Экспорт сборки"),listOf(
            item(tr("Portable transfer","Переносимый архив"),R.drawable.dc_prism_export,tr("Selected files, safe preferences and optional worlds","Выбранные файлы, безопасные настройки и миры по желанию")){com.movtery.zalithlauncher.ui.dotcraft.PortableTransferDialog.show(this,v)},
            item(tr("Whole folder ZIP","ZIP всей папки"),R.drawable.dc_prism_viewfolder,tr("Unfiltered; confirm before exporting","Без фильтрации; требует подтверждения")){action("export_raw")}
        ))
    }
    private fun createShortcut(v:Version){val ctx=requireContext();val manager=ctx.getSystemService(ShortcutManager::class.java);if(manager==null||!manager.isRequestPinShortcutSupported){toast(tr("This device does not support pinned shortcuts","Устройство не поддерживает ярлыки"));return};val intent=Intent(ctx,SplashActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra(SHORTCUT_INSTANCE,v.getVersionName());val id="dotcraft-"+java.util.UUID.nameUUIDFromBytes(v.getVersionName().toByteArray());val info=ShortcutInfo.Builder(ctx,id).setShortLabel(v.getVersionName().take(32)).setLongLabel(v.getVersionName()).setIcon(Icon.createWithResource(ctx,R.mipmap.ic_launcher)).setIntent(intent).build();if(manager.requestPinShortcut(info,null))toast(tr("Confirm the shortcut in Android","Подтвердите ярлык в Android"))}
    private fun changeGroup(v:Version){val input=ui.edit(tr("Group name","Название группы"));val groups=runCatching{FavoritesVersionUtils.getFavoritesStructure()}.getOrDefault(emptyMap());input.setText(groups.entries.firstOrNull{v.getVersionName() in it.value}?.key.orEmpty());com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(requireContext()).setTitle(tr("Change Group","Сменить группу")).setView(input).setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok){_,_->val g=input.text.toString().trim();FavoritesVersionUtils.updateVersionFolders(v.getVersionName(),if(g.isEmpty())emptySet() else setOf(g));refresh()}.show()}
    private fun openFolder(file:File){if(!file.exists())file.mkdirs();open(FilesFragment::class.java,FilesFragment.TAG,Bundle().apply{putString(FilesFragment.BUNDLE_LIST_PATH,file.absolutePath)})}
    private fun folders(){
        val v=chosen
        val pick=tr("Select an instance first","Сначала выберите сборку")
        menu("folders",tr("Folders","Папки"),listOf(
            item(tr("Launcher root","Корень лаунчера"),R.drawable.dc_prism_viewfolder,tr("Instances, caches and launcher data","Сборки, кэш и данные лаунчера")){openFolder(File(PathManager.DIR_GAME_HOME))},
            item(tr("Instance folder","Папка сборки"),R.drawable.dc_prism_minecraft,v?.getVersionName()?:pick,v!=null){v?.let{openFolder(it.getVersionPath())}},
            item(tr("Minecraft folder","Папка Minecraft"),R.drawable.dc_prism_viewfolder,if(v!=null)tr("Mods, worlds and game files","Моды, миры и файлы игры")else pick,v!=null){v?.let{openFolder(it.getGameDir())}}
        ))
    }
    private fun accountsMenu(){
        val current=AccountsManager.currentAccount
        val list=AccountsManager.allAccounts.map{account->
            item(account.username,R.drawable.dc_prism_accounts,
                if(account.uniqueUUID==current?.uniqueUUID)tr("Active account","Активный аккаунт")else tr("Select this account","Выбрать аккаунт"),
                enabled=!isTaskRunning(),selected=account.uniqueUUID==current?.uniqueUUID){
                if(!isTaskRunning())AccountsManager.currentAccount=account
            }
        }.toMutableList()
        list+=item(tr("Manage accounts","Управление аккаунтами"),R.drawable.dc_prism_accounts,tr("Add, refresh or remove an account","Добавить, обновить или удалить аккаунт"),separator=list.isNotEmpty()){open(AccountFragment::class.java,AccountFragment.TAG)}
        menu("accounts",tr("Accounts","Аккаунты"),list)
    }
    private fun helpMenu(anchor:String="help"){
        menu(anchor,tr("Help and tools","Справка и инструменты"),listOf(
            item(tr("Find instances","Поиск сборок"),R.drawable.dc_prism_minecraft,tr("Filter the instance list","Фильтр списка сборок")){home?.showSearch()},
            item(tr("Game tools","Игровые инструменты"),R.drawable.dc_prism_instance_settings,tr("Performance, compatibility, modpacks and recovery","Производительность, совместимость, модпаки и восстановление"),enabled=!isTaskRunning()){if(!isTaskRunning())com.movtery.zalithlauncher.ui.dotcraft.PrismReviewTools.show(this,chosen){refresh()}},
            item(tr("Downloads and modpacks","Загрузки и модпаки"),R.drawable.dc_prism_centralmods,tr("Modrinth, CurseForge and resources","Modrinth, CurseForge и ресурсы")){open(DownloadFragment::class.java,DownloadFragment.TAG)},
            item(tr("Skin Studio","Студия скинов"),R.drawable.dc_prism_accounts,tr("3D preview, pixel editor and PNG skins","3D-просмотр, рисование и PNG-скины")){open(com.movtery.zalithlauncher.ui.fragment.SkinStudioFragment::class.java,com.movtery.zalithlauncher.ui.fragment.SkinStudioFragment.TAG)},
            item(tr("Touch controls","Управление"),R.drawable.dc_prism_instance_settings,tr("Manage touch control layouts","Редактор раскладок управления")){open(ControlButtonFragment::class.java,ControlButtonFragment.TAG)},
            item(tr("Media gallery","Скриншоты и записи"),R.drawable.dc_prism_screenshots,tr("View, export and manage game media","Просмотр, экспорт и управление игровыми медиа"),separator=true){com.movtery.zalithlauncher.ui.dotcraft.PrismMediaManager.show(this,chosen?.getGameDir())},
            item(tr("Analyze game errors","Анализ ошибок игры"),R.drawable.dc_prism_log,tr("Local crash analysis and fixes","Локальный анализ вылетов и советы по исправлению")){com.movtery.zalithlauncher.ui.dotcraft.CrashDiagnosticsDialog.show(requireActivity(),chosen?.getGameDir())},
            item(tr("Transfer between devices","Перенос между устройствами"),R.drawable.dc_prism_export,tr("Export or import instances and preferences via Drive or a file","Экспорт и импорт сборок и настроек через облако или файл"),enabled=!isTaskRunning()){if(!isTaskRunning())com.movtery.zalithlauncher.ui.dotcraft.PortableTransferDialog.show(this,chosen)},
            item(tr("GPU driver manager","Менеджер драйверов GPU"),R.drawable.dc_prism_instance_settings,tr("Installed drivers, system Vulkan and rollback","Установленные драйверы, системный Vulkan и откат"),enabled=!isTaskRunning()){if(!isTaskRunning())com.movtery.zalithlauncher.ui.dotcraft.PrismDriverDialog.show(requireActivity(),chosen)},
            item(tr("Launcher updates","Обновления лаунчера"),R.drawable.dc_prism_centralmods,tr("Check releases and verify APK","Проверка релизов и подписи APK"),enabled=!isTaskRunning()){if(!isTaskRunning())com.movtery.zalithlauncher.ui.dotcraft.PrismUpdateDialog.show(this)},
            item(tr("Instance snapshots","Снимки сборок"),R.drawable.dc_prism_export,tr("Snapshot mods and settings; restore as a separate copy","Снимки модов и настроек; восстановление отдельной копией"),enabled=!isTaskRunning()){if(!isTaskRunning())com.movtery.zalithlauncher.ui.dotcraft.PrismInstanceSnapshotsDialog.show(this,chosen)},
            item(tr("Graphics check","Проверка графики"),R.drawable.dc_prism_instance_settings,tr("Renderer, driver and terrain checks","Рендерер, драйвер и проверка отображения мира")){com.movtery.zalithlauncher.ui.dotcraft.GraphicsCheckDialog.show(requireActivity(),chosen)},
            item(tr("Storage health","Состояние хранилища"),R.drawable.dc_prism_viewfolder,tr("Measure and safely clear regenerable cache data","Измерение и безопасная очистка восстанавливаемого кэша")){if(!isTaskRunning())com.movtery.zalithlauncher.ui.dotcraft.PrismStorageHealthDialog.show(this)},
            item(tr("Quick tools and diagnostics","Быстрые инструменты и диагностика"),R.drawable.dc_prism_externaltools,tr("Folders, device info and logs","Папки, сведения об устройстве и логи")){quickTools()},
            item(tr("Interface scale","Масштаб интерфейса"),R.drawable.dc_prism_settings,tr("Adjust size for your screen","Настроить размер под экран")){open(SettingsFragment::class.java,SettingsFragment.TAG,Bundle().apply{putInt("dotcraft_settings_page",0);putInt("dotcraft_settings_subtab",1)})},
            item(tr("About Prism Mobile","О Prism Mobile"),R.drawable.dc_prism_about,tr("Version and project information","Версия и сведения о проекте")){about()}
        ))
    }

    private fun quickTools(){
        val actions=mutableListOf<Pair<String,()->Unit>>()
        actions+=tr("Copy device information","Копировать сведения об устройстве") to {
            val ctx=requireContext()
            val clip=ctx.getSystemService(android.content.ClipboardManager::class.java)
            clip?.setPrimaryClip(android.content.ClipData.newPlainText("Prism Mobile",com.movtery.zalithlauncher.feature.diagnostics.DiagnosticReport.deviceSummary(ctx)))
            if(clip!=null)toast(tr("Device information copied","Сведения скопированы"))
        }
        actions+=tr("Share technical report (filtered logs)","Поделиться техническим отчётом (очищенный лог)") to {
            ZHTools.shareLogs(requireActivity())
        }
        actions+=tr("Open original log files","Открыть папку исходных логов") to {openFolder(File(PathManager.DIR_LAUNCHER_LOG))}
        chosen?.let { version ->
            val game=version.getGameDir()
            actions+=tr("Open mods folder","Открыть папку модов") to {openFolder(File(game,"mods"))}
            actions+=tr("Open worlds folder","Открыть папку миров") to {openFolder(File(game,"saves"))}
            actions+=tr("Open screenshots folder","Открыть папку скриншотов") to {openFolder(File(game,"screenshots"))}
            actions+=tr("Open resource packs folder","Открыть папку ресурспаков") to {openFolder(File(game,"resourcepacks"))}
            actions+=tr("Open shader packs folder","Открыть папку шейдеров") to {openFolder(File(game,"shaderpacks"))}
            actions+=tr("Copy game folder path","Копировать путь к папке игры") to {
                val clip=requireContext().getSystemService(android.content.ClipboardManager::class.java)
                clip?.setPrimaryClip(android.content.ClipData.newPlainText("Game folder",game.absolutePath))
                if(clip!=null)toast(tr("Path copied","Путь скопирован"))
            }
        }
        val icons=listOf(R.drawable.dc_prism_about,R.drawable.dc_prism_log,R.drawable.dc_prism_log,
            R.drawable.dc_prism_loadermods,R.drawable.dc_prism_worlds,R.drawable.dc_prism_screenshots,
            R.drawable.dc_prism_resourcepacks,R.drawable.dc_prism_shaderpacks,R.drawable.dc_prism_copy)
        menu("help",tr("Quick tools","Быстрые инструменты"),actions.mapIndexed{i,(label,action)->
            item(label,icons.getOrElse(i){R.drawable.dc_prism_viewfolder},separator=i==3,action=action)
        })
    }
    private fun about(){com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(requireContext()).setTitle("Prism Mobile 0.10.25 Beta").setIcon(R.drawable.prism_mobile_mark).setMessage(tr("Classic Prism-inspired interface. Game tools and Android settings remain available. This is an independent, unofficial GPLv3 project based on Zalith Launcher 1. Modern game backend support is experimental. Colored icons: pexner and Prism 9.4 resources.","Классический интерфейс в стиле Prism. Игровые инструменты и настройки Android сохранены. Независимый неофициальный проект GPLv3 на базе Zalith Launcher 1. Поддержка нового игрового бэкенда экспериментальная. Цветные иконки: pexner и ресурсы Prism 9.4.")).setPositiveButton(android.R.string.ok,null).show()}
    private fun toast(msg:String)=Toast.makeText(requireContext(),msg,Toast.LENGTH_SHORT).show()
    private fun open(cls:Class<out androidx.fragment.app.Fragment>,tag:String,b:Bundle?=null){ZHTools.swapFragmentWithAnim(this,cls,tag,b)}
}
