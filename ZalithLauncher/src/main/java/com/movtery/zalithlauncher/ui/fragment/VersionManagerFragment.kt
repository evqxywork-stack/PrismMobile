package com.movtery.zalithlauncher.ui.fragment

import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.appcompat.app.AlertDialog
import com.movtery.anim.AnimPlayer
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionConfig
import com.movtery.zalithlauncher.feature.version.VersionsManager
import com.movtery.zalithlauncher.feature.version.utils.VersionIconUtils
import com.movtery.zalithlauncher.plugins.driver.DriverPluginManager
import com.movtery.zalithlauncher.renderer.Renderers
import com.movtery.zalithlauncher.task.Task
import com.movtery.zalithlauncher.task.TaskExecutors
import com.movtery.zalithlauncher.ui.dotcraft.PrismWindow
import com.movtery.zalithlauncher.ui.dotcraft.InstanceUtilitiesDialog
import com.movtery.zalithlauncher.feature.world.WorldArchives
import com.movtery.zalithlauncher.ui.dotcraft.PrismTable
import com.movtery.zalithlauncher.ui.dotcraft.PrismInstanceTable
import com.movtery.zalithlauncher.ui.dotcraft.PrismInstanceLogView
import com.movtery.zalithlauncher.feature.version.PrismInstanceInspection
import com.movtery.zalithlauncher.feature.graphics.ModernLwjgl
import com.movtery.zalithlauncher.launch.RuntimeCompatibility
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.Companion.BG
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.Companion.PANEL
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.Companion.TEXT
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.Companion.MUTED
import com.movtery.zalithlauncher.utils.ZHTools
import com.movtery.zalithlauncher.utils.file.FileDeletionHandler
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.customcontrols.gamepad.InstanceGamepadProfile
import net.kdt.pojavlaunch.fragments.GamepadMapperFragment
import net.kdt.pojavlaunch.multirt.MultiRTUtils
import java.io.File

/** Desktop-style instance inspector; tabs and information are DotCraft views. */
class VersionManagerFragment:FragmentWithAnim(){
 companion object{const val TAG="VersionManagerFragment"}
 private lateinit var ui:DesktopUi;private var window:PrismWindow?=null;private var page="version";private var ver:Version?=null;private var chosen=0
 @Volatile private var renderGeneration=0
 private var noteDraft:String?=null
 private var noteBaseline:String?=null
 private var settingsDraft:VersionConfig?=null
 private var settingsTab=0
 private var pendingControl:com.movtery.zalithlauncher.ui.dotcraft.PrismControlLayouts.Preset?=null
 private var initialized=false
 private fun tr(a:String,b:String)=ui.tr(a,b)
 private fun dirty()=noteDraft!=noteBaseline || pendingControl!=null ||
    (settingsDraft?.let{draft->ver?.getVersionConfig()?.let{draft.checkDifferent(it)}}==true)
 private fun requestClose(){
  if(!dirty()){forceBack();return}
  com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(requireContext())
    .setTitle(tr("Unsaved changes","Несохранённые изменения"))
    .setMessage(tr("Close without saving the changed notes or instance settings?","Закрыть без сохранения заметок или настроек сборки?"))
    .setNegativeButton(android.R.string.cancel,null)
    .setPositiveButton(tr("Discard and close","Не сохранять и закрыть")){_,_->forceBack()}.show()
 }
 override fun onBackPressed():Boolean{if(!dirty())return true;requestClose();return false}

 override fun onCreateView(inflater:LayoutInflater,container:ViewGroup?,state:Bundle?):View{
  ui=DesktopUi(requireContext())
  if(!initialized){page=arguments?.getString("dotcraft_page")?:"version";initialized=true}
  val next=VersionsManager.getCurrentVersion()
  if(ver?.getVersionPath()!=next?.getVersionPath()){noteDraft=null;noteBaseline=null;settingsDraft=null;pendingControl=null;settingsTab=0}
  ver=next
  parentFragmentManager.setFragmentResultListener(InstanceUtilitiesDialog.RESULT,this){_,result->
   val game=ver?.getGameDir()?:return@setFragmentResultListener
   val key=result.getString("folder")
   if(key!=null){
    when{
     key=="game"->folder(game,game)
     key=="backups"->{val dir=WorldArchives.backupDirectory(requireContext(),game);folder(dir,dir)}
     key in WorldArchives.storageFolders->folder(game,File(game,key))
    }
   }else if(result.getBoolean("refresh"))render()
  }
  parentFragmentManager.setFragmentResultListener(com.movtery.zalithlauncher.ui.dotcraft.PrismPackManagerDialog.RESULT,this){_,_->render()}
  val root=PrismWindow(requireContext(),tr("Edit instance","Редактор сборки")+": ${ver?.getVersionName().orEmpty()} — Prism Mobile",true,true){requestClose()};window=root;root.navRatio=if(ui.modern).18f else .147f
  root.bottom({com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(requireContext()).setMessage(tr("Manage this Minecraft instance and its files.","Управление сборкой Minecraft и её файлами.")).setPositiveButton(android.R.string.ok,null).show()},listOf(tr("Launch","Играть") to {org.greenrobot.eventbus.EventBus.getDefault().post(com.movtery.zalithlauncher.event.single.LaunchGameEvent())},tr("Kill","Остановить") to {},tr("Close","Закрыть") to {requestClose()}));root.footer.getChildAt(root.footer.childCount-2).isEnabled=false;render();return root
 }
 private fun render(){val root=window?:return;val b=root.content;val v=ver?:return;renderGeneration++;root.navigation.removeAllViews();root.actions.removeAllViews();b.removeAllViews();root.scrollBody()
  val labels=mapOf("minecraftlog" to tr("Minecraft Log","Журнал Minecraft"),"version" to tr("Version","Версия"),"mods" to tr("Mods","Моды"),"resourcepacks" to tr("Resource packs","Ресурспаки"),"shaderpacks" to tr("Shader packs","Шейдеры"),"notes" to tr("Notes","Заметки"),"saves" to tr("Worlds","Миры"),"servers" to tr("Servers","Серверы"),"screenshots" to tr("Screenshots","Скриншоты"),"settings" to tr("Settings","Настройки"),"logs" to tr("Other logs","Другие логи"))
  PrismWindow.INSTANCE_TABS.forEach{(key,icon)->root.nav(labels.getValue(key),icon,page==key){page=key;chosen=0;render()}}
  root.installHeader(null);root.heading(labels[page]?:page,PrismWindow.INSTANCE_TABS.find{it.first==page}?.second?:0);root.actionVisibility(page!="settings"&&page!="notes"&&page!="minecraftlog")
  when(page){
    "version"->{
      val info=v.getVersionInfo()
      val metadata=runCatching{Tools.getVersionInfo(v)}.getOrNull()
      val base=info?.minecraftVersion?:metadata?.inheritsFrom?:metadata?.id?:v.getVersionName()
      val modern=metadata?.let(ModernLwjgl::select)
      val declaredJava=metadata?.javaVersion?.let{if(it.majorVersion>0)it.majorVersion else it.version}
      val java=RuntimeCompatibility.requiredMajor(declaredJava,base)
      val unknown=tr("Unknown","Неизвестно")
      val rows=mutableListOf(
        PrismTable.Row(listOf("Minecraft",base,tr("Game","Игра")),icon=R.drawable.dc_prism_minecraft),
        PrismTable.Row(listOf("LWJGL",if(metadata!=null)modern?.version?:"3.3.6" else unknown,
          if(metadata==null)tr("Metadata unavailable","Нет метаданных") else if(modern?.sdl==true)"SDL3" else "GLFW"),icon=R.drawable.dc_prism_settings),
        PrismTable.Row(listOf("Java",if(java>0)java.toString()else unknown,tr("Required","Требуется")),icon=R.drawable.dc_prism_java)
      )
      info?.loaderInfo?.forEach{rows.add(PrismTable.Row(listOf(it.name,it.version,tr("Mod loader","Загрузчик")),icon=R.drawable.dc_prism_loadermods))}
      val table=PrismInstanceTable(requireContext(),listOf(tr("Component","Компонент"),tr("Version","Версия"),tr("Role / bridge","Назначение / мост")),listOf(1.7f,1f,1.5f),
        tr("No version metadata","Нет метаданных версии"),R.drawable.dc_prism_minecraft){chosen=it}
      table.setRows(rows,0,if(v.isIsolation())tr("Isolated game directory","Изолированная сборка")else tr("Shared game directory","Общая папка игры"))
      root.useView(table)
      root.action(tr("Rename","Переименовать")){if(!isTaskRunning())VersionsManager.openRenameDialog(requireActivity(),v){Tools.backToMainMenu(requireActivity())}}
      root.action(tr("Copy instance","Копировать сборку")){if(!isTaskRunning())VersionsManager.openCopyDialog(requireActivity(),v)}
      root.action(tr("Remove","Удалить")){if(!isTaskRunning())com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(requireContext()).setTitle(tr("Delete instance?","Удалить сборку?")).setMessage(v.getVersionName()+"\n"+tr("This removes its files, including isolated worlds.","Будут удалены файлы сборки, включая изолированные миры.")).setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok){_,_->FileDeletionHandler(requireActivity(),listOf(v.getVersionPath()),Task.runTask{VersionsManager.refresh("DotCraftDelete")}.ended(TaskExecutors.getAndroidUI()){Tools.backToMainMenu(requireActivity())}).start()}.show()}
      ui.rule(root.actions);root.action(tr("Install another version","Установить другую версию")){ZHTools.swapFragmentWithAnim(this,VersionSelectorFragment::class.java,VersionSelectorFragment.TAG,null)}
      root.action(tr("Install mods","Установить моды")){download(0)}
      ui.rule(root.actions);root.action(tr("World backups","Копии миров")){if(!isTaskRunning())InstanceUtilitiesDialog.show(this,v.getGameDir())};root.action(tr("Storage overview","Хранилище")){if(!isTaskRunning())InstanceUtilitiesDialog.show(this,v.getGameDir(),storage=true)}
      ui.rule(root.actions);root.action(tr("Open .minecraft","Открыть .minecraft")){folder(v.getGameDir(),v.getGameDir())};root.action(tr("Instance folder","Папка сборки")){folder(v.getVersionPath(),v.getVersionPath())};root.action(tr("Reload","Обновить")){render()}
    }
    "settings"->{root.settingsBody();editSettings(b,v)}
    "minecraftlog"->root.useView(PrismInstanceLogView(requireContext(),File(v.getGameDir(),"logs/latest.log"),true){ZHTools.shareLogs(requireActivity())})
    "notes"->editNotes(root,v)
    "saves"->worldsPage(root,v)
    "servers"->serversPage(root,v)
    "logs"->logsPage(root,v)
    "screenshots"->{
      val media=com.movtery.zalithlauncher.feature.media.PrismMediaLibrary.screenshots(v.getGameDir())
      val date=java.text.SimpleDateFormat("dd.MM.yyyy HH:mm",java.util.Locale.getDefault())
      val rows=media.entries.take(500).map{entry->PrismTable.Row(listOf(entry.name,android.text.format.Formatter.formatShortFileSize(requireContext(),entry.size),date.format(java.util.Date(entry.modified))),icon=R.drawable.dc_prism_screenshots)}
      val table=PrismInstanceTable(requireContext(),listOf(tr("Name","Название"),tr("Size","Размер"),tr("Date","Дата")),listOf(3f,1.3f,1.6f),
        tr("No screenshots for this instance","В этой сборке пока нет скриншотов"),R.drawable.dc_prism_screenshots){chosen=it}
      table.setRows(rows,if(rows.isEmpty())-1 else chosen.coerceIn(0,rows.lastIndex))
      root.useView(table)
      root.action(tr("Preview selected","Просмотр выбранного"),rows.isNotEmpty()){
        media.entries.take(500).getOrNull(chosen)?.let{com.movtery.zalithlauncher.ui.dotcraft.PrismMediaManager.showSelected(this,v.getGameDir(),it)}
      }
      root.action(tr("Media manager","Медиафайлы")){com.movtery.zalithlauncher.ui.dotcraft.PrismMediaManager.show(this,v.getGameDir())}
      root.action(tr("Game recordings","Записи игры")){com.movtery.zalithlauncher.ui.dotcraft.PrismMediaManager.show(this,v.getGameDir(),true)}
      root.action(tr("View folder","Открыть папку")){folder(v.getGameDir(),File(v.getGameDir(),"screenshots"))}
      root.action(tr("Refresh","Обновить")){render()}
    }
    else->{val dir=File(v.getGameDir(),if(page=="servers")"" else page);val files=if(page=="servers")listOf(File(dir,"servers.dat")).filter{it.exists()}else if(page=="mods")com.movtery.zalithlauncher.feature.mod.PrismModAudit.list(dir) else dir.listFiles()?.sortedBy{it.name.lowercase()}.orEmpty();val date=java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",java.util.Locale.getDefault())
      val mods=page=="mods";val fileIcon=when(page){"resourcepacks"->R.drawable.dc_prism_resourcepacks;"shaderpacks"->R.drawable.dc_prism_shaderpacks;else->0}
      val rows=files.take(500).map{f->PrismTable.Row(listOf(if(mods)f.name.removeSuffix(".disabled")else f.name,if(f.isDirectory)tr("Folder","Папка") else android.text.format.Formatter.formatShortFileSize(requireContext(),f.length()),date.format(java.util.Date(f.lastModified()))),if(mods)com.movtery.zalithlauncher.feature.mod.PrismModAudit.isEnabled(f) else null,if(mods)0 else fileIcon)}
      val columns=listOf(tr("Name","Название"),tr("Size","Размер"),tr("Last changed","Изменён"))
      if(mods){
        val table=PrismTable(requireContext(),columns,listOf(3f,1.3f,1.5f)){chosen=it};table.setRows(rows,chosen.coerceAtMost(rows.lastIndex));root.useView(table)
      }else{
        val table=PrismInstanceTable(requireContext(),columns,listOf(3f,1.3f,1.5f),
          if(page=="resourcepacks")tr("No resource packs. Download one or add a file.","Нет ресурспаков. Скачайте пак или добавьте файл.")
          else tr("No shader packs. Download one or add a file.","Нет шейдерпаков. Скачайте пак или добавьте файл."),
          fileIcon){chosen=it}
        table.setRows(rows,if(rows.isEmpty())-1 else chosen.coerceIn(0,rows.lastIndex));root.useView(table)
      }
      val downloadPage=when(page){"mods"->0;"resourcepacks"->2;"saves"->3;"shaderpacks"->4;else->-1}
      if(downloadPage>=0)root.action(tr("Download ${labels[page]?.lowercase()}","Скачать ${labels[page]?.lowercase()}")){download(downloadPage)}
      if(page=="resourcepacks"||page=="shaderpacks")root.action(tr("Pack manager","Менеджер пакетов")){if(!isTaskRunning())com.movtery.zalithlauncher.ui.dotcraft.PrismPackManagerDialog.show(this,v,page=="shaderpacks")}
      root.action(tr("Add file","Добавить файл")){if(mods){dir.mkdirs();ZHTools.swapFragmentWithAnim(this,ModsFragment::class.java,ModsFragment.TAG,Bundle().apply{putString(ModsFragment.BUNDLE_ROOT_PATH,dir.absolutePath)})}else folder(v.getGameDir(),dir)}
      if(mods){
        fun toggle(enable:Boolean){
          if(!isTaskRunning())files.getOrNull(chosen)?.let{f->
            runCatching{com.movtery.zalithlauncher.feature.mod.PrismModAudit.setEnabled(dir,f,enable)}
              .onSuccess{render()}.onFailure{com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(requireContext()).setTitle(tr("Mod could not be changed","Не удалось изменить состояние мода")).setMessage(tr("The file cannot be renamed safely. Check for an existing file with the same name.","Невозможно безопасно переименовать файл. Проверьте, нет ли файла с таким же именем.")).setPositiveButton(android.R.string.ok,null).show()}
          }
        }
        root.action(tr("Enable","Включить"),files.isNotEmpty()){toggle(true)};root.action(tr("Disable","Выключить"),files.isNotEmpty()){toggle(false)}
        ui.rule(root.actions)
        root.action(tr("Check conflicts","Проверить конфликты")){com.movtery.zalithlauncher.ui.dotcraft.PrismModDialog.show(this,v)}
        root.action(tr("Mod updates","Обновления модов")){com.movtery.zalithlauncher.ui.dotcraft.PrismModDialog.show(this,v,true)}
        root.action(tr("Modpack workshop","Мастерская модпаков")){com.movtery.zalithlauncher.ui.dotcraft.PrismPackWorkshopDialog.show(this,v)}
      }
      ui.rule(root.actions);root.action(tr("View Folder","Открыть папку")){folder(v.getGameDir(),dir)};root.action(tr("Refresh","Обновить")){render()}
    }
  }
 }
 private fun worldsPage(root:PrismWindow,v:Version){
  val game=v.getGameDir()
  val folders=WorldArchives.listWorlds(game).take(500)
  val table=PrismInstanceTable(requireContext(),listOf(tr("World","Мир"),tr("Version","Версия"),tr("Last played","Последняя игра")),listOf(2.4f,1.1f,1.5f),
     tr("No worlds found. Create one in game, download a world or restore a backup.","Миры не найдены. Создайте мир в игре, скачайте или восстановите из копии."),
     R.drawable.dc_prism_worlds){chosen=it}
  val date=java.text.SimpleDateFormat("dd.MM.yyyy HH:mm",java.util.Locale.getDefault())
  val initial=folders.map{f->PrismTable.Row(listOf(f.name,"—",date.format(java.util.Date(f.lastModified()))),icon=R.drawable.dc_prism_worlds)}
  table.setRows(initial,if(initial.isEmpty())-1 else chosen.coerceIn(0,initial.lastIndex),if(folders.isEmpty())"" else tr("Reading world metadata…","Чтение метаданных миров…"))
  root.useView(table)
  root.action(tr("Download worlds","Скачать миры")){download(3)}
  root.action(tr("World backups","Копии миров")){if(!isTaskRunning())InstanceUtilitiesDialog.show(this,game,folders.getOrNull(chosen)?.name)}
  root.action(tr("Open selected world","Папка выбранного мира"),folders.isNotEmpty()){folders.getOrNull(chosen)?.let{folder(game,it)}}
  ui.rule(root.actions)
  root.action(tr("Storage overview","Хранилище")){if(!isTaskRunning())InstanceUtilitiesDialog.show(this,game,storage=true)}
  root.action(tr("View folder","Открыть папку")){folder(game,File(game,"saves"))}
  root.action(tr("Refresh","Обновить")){render()}
  if(folders.isNotEmpty()){
    val token=renderGeneration
    Thread{
      val data=folders.map{f->if(token!=renderGeneration)return@Thread;PrismInstanceInspection.readWorld(f)}
      android.os.Handler(android.os.Looper.getMainLooper()).post{
        if(window!==root || renderGeneration!=token)return@post
        val rows=data.map{world->
          val mode=when(world.gameType){0->tr("Survival","Выживание");1->tr("Creative","Творческий");2->tr("Adventure","Приключение");3->tr("Spectator","Наблюдатель");else->""}
          val label=world.name+if(mode.isNotBlank())" · $mode"else ""
          PrismTable.Row(listOf(label,world.minecraftVersion?:if(world.readable)"—"else tr("Unreadable","Не прочитан"),date.format(java.util.Date(world.lastPlayed))),icon=R.drawable.dc_prism_worlds)
        }
        table.setRows(rows,chosen.coerceIn(0,rows.lastIndex),tr("Local saves","Локальные сохранения"))
      }
    }.apply{name="Prism world metadata"}.start()
  }
 }
 private fun serversPage(root:PrismWindow,v:Version){
  val token=renderGeneration
  com.movtery.zalithlauncher.ui.dotcraft.PrismServerCenter.attach(this,root,v,{isTaskRunning()},{window===root&&renderGeneration==token&&page=="servers"})
 }
 private fun logsPage(root:PrismWindow,v:Version){
  val game=v.getGameDir()
  val entries=listOf("logs","crash-reports").flatMap{kind->
    File(game,kind).listFiles()?.filter{it.isFile&&!java.nio.file.Files.isSymbolicLink(it.toPath())}.orEmpty().map{kind to it}
  }.sortedByDescending{it.second.lastModified()}.take(500)
  val date=java.text.SimpleDateFormat("dd.MM.yyyy HH:mm",java.util.Locale.getDefault())
  val table=PrismInstanceTable(requireContext(),listOf(tr("Name","Название"),tr("Size","Размер"),tr("Date","Дата")),listOf(3f,1.1f,1.7f),
    tr("No additional log or crash report files","Дополнительные логи и отчёты о сбоях пока отсутствуют"),R.drawable.dc_prism_log){chosen=it}
  table.setRows(entries.map{(kind,file)->PrismTable.Row(listOf(if(kind=="crash-reports")tr("Crash: ","Сбой: ")+file.name else file.name,
    android.text.format.Formatter.formatShortFileSize(requireContext(),file.length()),date.format(java.util.Date(file.lastModified()))),
    icon=if(kind=="crash-reports")R.drawable.dc_prism_status_bad else R.drawable.dc_prism_log)},
    if(entries.isEmpty())-1 else chosen.coerceIn(0,entries.lastIndex))
  root.useView(table)
  root.action(tr("View selected log","Просмотр журнала"),entries.isNotEmpty()){
    entries.getOrNull(chosen)?.second?.let{file->
      val view=PrismInstanceLogView(requireContext(),file,false)
      val dialog=com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(requireContext()).setTitle(file.name)
        .setView(view).setPositiveButton(tr("Close","Закрыть"),null).create()
      dialog.show()
      view.minimumHeight=ui.dp(180)
      dialog.window?.setLayout(minOf(resources.displayMetrics.widthPixels-ui.dp(20),ui.dp(720)),(resources.displayMetrics.heightPixels-ui.dp(22)).coerceAtLeast(ui.dp(180)))
    }
  }
  root.action(tr("Logs folder","Папка журналов")){folder(game,File(game,"logs"))}
  root.action(tr("Crash reports","Отчёты о сбоях")){folder(game,File(game,"crash-reports"))}
  root.action(tr("Refresh","Обновить")){render()}
 }
 private fun readNote(file:File):String {
  if(java.nio.file.Files.isSymbolicLink(file.toPath()))throw java.io.IOException("Linked notes are not supported")
  if(file.length()>1024L*1024L)throw java.io.IOException("Note exceeds 1 MiB")
  return if(file.isFile)file.readText()else ""
 }
 private fun editNotes(root:PrismWindow,v:Version){
  val note=File(v.getVersionPath(),"dotcraft-notes.txt")
  val box=ui.col().apply{setPadding(ui.dp(5),ui.dp(5),ui.dp(5),ui.dp(5))}
  if(noteBaseline==null){
    runCatching{readNote(note)}.onSuccess{noteBaseline=it;noteDraft=it}.onFailure{
      box.addView(ui.emptyState(tr("Notes file could not be opened safely.","Не удалось безопасно открыть файл заметок.")))
      root.useView(box);return
    }
  }
  val status=ui.text("",12,MUTED).apply{setPadding(ui.dp(3),ui.dp(3),ui.dp(3),ui.dp(5))}
  val editor=ui.edit(tr("Instance notes…","Заметки сборки…"),noteDraft.orEmpty()).apply{
    setSingleLine(false);gravity=Gravity.TOP or Gravity.START
    contentDescription=tr("Instance notes","Заметки сборки")
    inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    setHorizontallyScrolling(false)
  }
  fun update(){status.text=tr("${noteDraft.orEmpty().length} chars","${noteDraft.orEmpty().length} симв.")+" · "+if(noteDraft==noteBaseline)tr("Saved","Сохранено")else tr("Unsaved","Не сохранено")}
  box.addView(status,LinearLayout.LayoutParams(-1,-2))
  box.addView(editor,LinearLayout.LayoutParams(-1,0,1f))
  editor.addTextChangedListener(object:android.text.TextWatcher{
    override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
    override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){noteDraft=s.toString();update()}
    override fun afterTextChanged(s:android.text.Editable?){}
  })
  ui.addButton(box,tr("Save notes","Сохранить заметки"),true){
    runCatching{
      val text=noteDraft.orEmpty()
      if(text.toByteArray(Charsets.UTF_8).size>1024*1024)throw java.io.IOException(tr("Note exceeds 1 MiB","Заметка больше 1 МиБ"))
      if(readNote(note)!=noteBaseline)throw java.io.IOException(tr("File changed elsewhere. Your draft is retained.","Файл изменён извне. Черновик сохранён в редакторе."))
      val stage=java.nio.file.Files.createTempFile(v.getVersionPath().toPath(),".prism-note-",".tmp")
      try{java.nio.file.Files.write(stage,text.toByteArray(Charsets.UTF_8));java.nio.file.Files.move(stage,note.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING)}
      finally{java.nio.file.Files.deleteIfExists(stage)}
    }.onSuccess{noteBaseline=noteDraft;update();Toast.makeText(requireContext(),tr("Saved","Сохранено"),Toast.LENGTH_SHORT).show()}
      .onFailure{Tools.showError(requireActivity(),it)}
  }
  update();root.useView(box)
 }
 private fun download(page:Int){ZHTools.swapFragmentWithAnim(this,DownloadFragment::class.java,DownloadFragment.TAG,Bundle().apply{putInt("dotcraft_download_page",page)})}
 private fun folder(lock:File,target:File){if(!lock.exists())lock.mkdirs();if(!target.exists())target.mkdirs();ZHTools.swapFragmentWithAnim(this,FilesFragment::class.java,FilesFragment.TAG,Bundle().apply{putString(FilesFragment.BUNDLE_LOCK_PATH,lock.absolutePath);putString(FilesFragment.BUNDLE_LIST_PATH,target.absolutePath);putBoolean(FilesFragment.BUNDLE_QUICK_ACCESS_PATHS,false)})}
 private fun editSettings(b:LinearLayout,v:Version){
  val c=settingsDraft?:v.getVersionConfig().copy().also{settingsDraft=it};val rs=Renderers.getCompatibleRenderers(requireContext()).first;val runtimes=runCatching{MultiRTUtils.getRuntimes().filter{it.versionString!=null}}.getOrDefault(emptyList());val inherit=tr("Global default","Общие настройки")
  window?.settingsBody(DesktopUi.SETTINGS_TAB);ui.groupFill=if(ui.modern)DesktopUi.MODERN_SURFACE else DesktopUi.SETTINGS_TAB
  val settingHeader=ui.col()
  val top=ui.row().apply{gravity=Gravity.CENTER_VERTICAL}
  val global=ui.button(tr("Global Settings","Общие настройки")){ZHTools.swapFragmentWithAnim(this@VersionManagerFragment,SettingsFragment::class.java,SettingsFragment.TAG,null)}
  top.addView(global,LinearLayout.LayoutParams(0,ui.dp(if(ui.modern)44 else 38),1f))
  val saveButton=ui.button(tr("Save","Сохранить"),true){}
  top.addView(saveButton,LinearLayout.LayoutParams(ui.dp(104),ui.dp(if(ui.modern)44 else 38)).apply{marginStart=ui.dp(6)})
  settingHeader.addView(top)
  settingHeader.addView(ui.text(tr("Per-instance overrides · Save to apply","Параметры сборки · Сохраните изменения"),12,MUTED).apply{setPadding(0,ui.dp(5),0,ui.dp(5))})
  val tabs=ui.row()
  settingHeader.addView(HorizontalScrollView(requireContext()).apply{isHorizontalScrollBarEnabled=false;addView(tabs,FrameLayout.LayoutParams(-2,-2))})
  window?.installHeader(settingHeader)
  val content=ui.col().apply{setPadding(0,ui.dp(4),0,0)};b.addView(content,LinearLayout.LayoutParams(-1,-2));
  val controlDir=File(com.movtery.zalithlauncher.utils.path.PathManager.DIR_CTRLMAP_PATH)
  val layouts=com.movtery.zalithlauncher.ui.dotcraft.PrismControlLayouts
  val advisor=com.movtery.zalithlauncher.feature.performance.SmartPerformanceAdvisor
  fun modeName(mode:com.movtery.zalithlauncher.feature.performance.PerformancePreset.Mode)=when(mode){
   com.movtery.zalithlauncher.feature.performance.PerformancePreset.Mode.OFF->tr("Off / manual","Выкл. / вручную")
   com.movtery.zalithlauncher.feature.performance.PerformancePreset.Mode.BALANCED->tr("Balanced","Баланс")
   com.movtery.zalithlauncher.feature.performance.PerformancePreset.Mode.MAXIMUM->tr("Maximum FPS","Максимальный FPS")
   com.movtery.zalithlauncher.feature.performance.PerformancePreset.Mode.QUALITY->tr("Quality","Качество")
  }
  fun select(parent:LinearLayout,label:String,names:List<String>,ids:List<String>,current:String,apply:(String)->Unit){
    var selectedValue=current
    val btn=ui.button("${names.getOrNull(ids.indexOf(current))?:current} ▾"){}.apply{minimumHeight=ui.dp(38);contentDescription=label}
    ui.settingRow(parent,label,btn,230)
    btn.setOnClickListener{com.movtery.zalithlauncher.ui.dotcraft.PrismMenu.show(btn,label,names.mapIndexed{i,name->com.movtery.zalithlauncher.ui.dotcraft.PrismMenu.Item(name,selected=ids[i]==selectedValue){apply(ids[i]);selectedValue=ids[i];btn.text="${names[i]} ▾"}},300)}
  }
  fun save(){
    var created:File?=null
    val previousControl=c.getControl()
    runCatching{
      pendingControl?.let{preset->
        created=layouts.createPreset(requireContext(),controlDir,preset)
        c.setControl(created!!.name)
      }
      c.saveWithThrowable()
    }.onSuccess{
      pendingControl=null
      // The launch button can be pressed before the asynchronous registry refresh.
      // Keep the already-selected version in sync with what was saved to disk.
      v.getVersionConfig().apply{
        setIsolationType(c.getIsolationType());setJavaDir(c.getJavaDir());setJavaArgs(c.getJavaArgs())
        setRenderer(c.getRenderer());setDriver(c.getDriver());setControl(c.getControl())
        setCustomPath(c.getCustomPath());setCustomInfo(c.getCustomInfo())
        setGraphicsProfile(c.getGraphicsProfile(),c.getGraphicsPlan())
      }
      VersionsManager.refresh("DotCraftInstanceSettings")
      Toast.makeText(requireContext(),tr("Saved","Сохранено"),Toast.LENGTH_SHORT).show()
    }.onFailure{
      created?.delete();c.setControl(previousControl);Tools.showError(requireActivity(),it)
    }
  }
  saveButton.setOnClickListener{save()}
  fun draw(){tabs.removeAllViews();content.removeAllViews()
    listOf("Java",tr("Game window","Окно игры"),tr("Graphics","Графика"),tr("Game folder","Папка игры"),tr("Controls","Управление")).forEachIndexed{i,name->
        tabs.addView(ui.tab(name,i==settingsTab){settingsTab=i;draw()},LinearLayout.LayoutParams(-2,ui.dp(if(ui.modern)44 else 36)).apply{marginEnd=ui.dp(3)})
    }
   when(settingsTab){
    0->{val runtime=ui.group(content,tr("Java installation","Установка Java"))
      val pathButton=ui.button(c.getJavaDir().ifBlank{inherit}){}.apply{minimumHeight=ui.dp(38)}
      val chooseRuntime={val ids=listOf("")+runtimes.map{it.name};val names=listOf(inherit)+runtimes.map{it.name};com.movtery.zalithlauncher.ui.dotcraft.PrismMenu.show(pathButton,"Java",names.mapIndexed{i,name->com.movtery.zalithlauncher.ui.dotcraft.PrismMenu.Item(name,R.drawable.dc_prism_java,selected=ids[i]==c.getJavaDir()){c.setJavaDir(ids[i]);pathButton.text=names[i]}});Unit}
      pathButton.setOnClickListener{chooseRuntime()}
      ui.settingRow(runtime,tr("Runtime","Среда Java"),pathButton,230)
      ui.addButton(runtime,tr("Manage Java","Управление Java")){ZHTools.swapFragmentWithAnim(this,SettingsFragment::class.java,SettingsFragment.TAG,Bundle().apply{putInt("dotcraft_settings_page",2);putInt("dotcraft_settings_subtab",1)})}
      val mem=ui.group(content,tr("Memory","Память"))
      ui.valueRow(mem,tr("Global maximum allocation","Общий лимит памяти"),"${com.movtery.zalithlauncher.setting.AllSettings.ramAllocation.value.getValue()} MiB")
      ui.line(mem,tr("Inherited from the launcher’s Java settings.","Используется значение из общих настроек Java."))
      val edit=ui.edit("",c.getJavaArgs());val args=ui.group(content,tr("Java arguments","Аргументы Java"),c.getJavaArgs().isNotBlank(),true){checked->edit.isEnabled=checked;if(!checked){edit.setText("");c.setJavaArgs("")}};edit.apply{setSingleLine(false);gravity=Gravity.TOP or Gravity.START;isEnabled=c.getJavaArgs().isNotBlank()};args.setPadding(ui.dp(11),ui.dp(10),ui.dp(11),ui.dp(7));args.addView(edit,LinearLayout.LayoutParams(-1,ui.dp(100)));edit.addTextChangedListener(object:android.text.TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){c.setJavaArgs(s.toString().replace('\n',' ').trim())};override fun afterTextChanged(s:android.text.Editable?){}})}
    1->{val g=ui.group(content,tr("Instance isolation","Изоляция сборки"));select(g,tr("Isolation","Изоляция"),listOf(inherit,tr("Enabled","Включена"),tr("Disabled","Выключена")),VersionConfig.IsolationType.entries.map{it.name},c.getIsolationType().name){c.setIsolationType(VersionConfig.IsolationType.valueOf(it))}}
    2->{val g=ui.group(content,tr("Renderer","Рендерер"));select(g,tr("Renderer","Рендерер"),listOf(inherit)+rs.rendererNames,listOf("")+rs.rendererIdentifier,c.getRenderer()){c.setRenderer(it)};val drivers=DriverPluginManager.getDriverNameList();select(g,tr("Driver","Драйвер"),listOf(inherit)+drivers,listOf("")+drivers,c.getDriver()){c.setDriver(it)}
      val profile=ui.group(content,tr("Graphics profile","Профиль графики"))
      val modes=com.movtery.zalithlauncher.feature.performance.PerformancePreset.Mode.entries
      val info=ui.text("",12,MUTED)
      fun updateInfo(){
        val plan=com.movtery.zalithlauncher.feature.performance.SmartPerformanceAdvisor.Plan.decode(c.getGraphicsPlan())
        info.text=when{
          c.getGraphicsProfile().isBlank()->tr("Uses the current global optimization profile at launch.","При запуске используется текущий общий профиль оптимизации.")
          c.getGraphicsProfile()=="off"->tr("No automatic graphics changes for this instance. Restores unchanged optimized values.","Нет автоматических изменений графики этой сборки. Неизменённые значения оптимизации восстановятся.")
          plan!=null->"${plan.heapMiB} MiB RAM · ${tr("render","отрисовка")} ${plan.renderChunks} · ${tr("simulation","симуляция")} ${plan.simulationChunks} · ${tr("scale up to","масштаб до")} ${plan.resolutionCap}%"
          else->tr("A local device profile will be calculated at launch.","При запуске будет рассчитан профиль для этого устройства.")
        }
      }
      select(profile,tr("Optimization","Оптимизация"),listOf(inherit)+modes.map(::modeName),listOf("")+modes.map{it.id},c.getGraphicsProfile()){id->
        val mode=modes.firstOrNull{it.id==id}
        val plan=mode?.takeUnless{it==com.movtery.zalithlauncher.feature.performance.PerformancePreset.Mode.OFF}?.let{
          advisor.suggest(advisor.detect(requireContext()),it,com.movtery.zalithlauncher.setting.AllSettings.ramAllocation.value.getValue())
        }
        c.setGraphicsProfile(id,plan?.encode().orEmpty());updateInfo()
      }
      updateInfo();profile.addView(info,LinearLayout.LayoutParams(-1,-2))
      ui.line(profile,tr("Save to apply at the next launch. Manually entered exact resolution stays unchanged. Isolated game folders keep graphics options and manual edits separate; a shared game folder shares options.txt.",
        "Сохраните, чтобы применить при следующем запуске. Заданное вручную точное разрешение сохраняется. Изолированные папки хранят графику и ручные изменения отдельно; в общей папке используется один options.txt."))
    }
    3->{val g=ui.group(content,tr("Game folder","Папка игры"));val path=ui.edit("",c.getCustomPath());g.addView(path,LinearLayout.LayoutParams(-1,ui.dp(30)));path.addTextChangedListener(object:android.text.TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){c.setCustomPath(s.toString().trim())};override fun afterTextChanged(s:android.text.Editable?){}})}
    4->{
      val controls=ui.group(content,tr("Touch control profile","Профиль управления"))
      val existing=controlDir.listFiles()?.filter{it.isFile&&it.name.endsWith(".json",true)&&
        !java.nio.file.Files.isSymbolicLink(it.toPath())}?.sortedBy{it.name.lowercase()}.orEmpty()
      val presets=com.movtery.zalithlauncher.ui.dotcraft.PrismControlLayouts.Preset.entries
      val stored=c.getControl().removePrefix("./")
      val ids=listOf("")+existing.map{it.name}+presets.map{"preset:${it.id}"}
      val names=listOf(inherit)+existing.map{it.nameWithoutExtension}+presets.map{tr("New","Новая")+": "+layouts.name(requireContext(),it)}
      val requested=pendingControl?.let{"preset:${it.id}"}?:stored
      select(controls,tr("Layout","Раскладка"),names,ids,requested){id->
        pendingControl=presets.firstOrNull{"preset:${it.id}"==id}
        if(pendingControl==null)c.setControl(id)
      }
      ui.line(controls,tr("Choose any saved layout, or create a new editable copy of a preset. Save to use it only in this instance. The global default is not changed.",
        "Выберите сохранённую раскладку или создайте редактируемую копию шаблона. После сохранения она будет использоваться только в этой сборке. Общая раскладка не изменится."))
      val physical=ui.group(content,tr("Physical controller","Физический геймпад"))
      ui.line(physical,when(InstanceGamepadProfile.status(v.getVersionPath())){
        InstanceGamepadProfile.Status.CUSTOM -> tr("Custom instance mappings","Индивидуальные назначения")
        InstanceGamepadProfile.Status.INHERITED -> tr("Inherits global mappings","Используются общие назначения")
        else -> tr("Unreadable profile · global mappings used","Профиль повреждён · используются общие назначения")
      })
      ui.addButton(physical,tr("Edit gamepad profile","Настроить профиль геймпада")){
        ZHTools.swapFragmentWithAnim(this,GamepadMapperFragment::class.java,GamepadMapperFragment.TAG,GamepadMapperFragment.instanceArguments(v))
      }
      ui.line(physical,tr("Menu and gameplay bindings are separate. Save directly in the profile editor; this applies at the next launch without changing global controls.",
        "Назначения для меню и игры независимы. Сохраните профиль в редакторе; он будет применён при следующем запуске, не изменяя общие настройки."))
    }
   }
  };draw()
 }
 override fun onDestroyView(){renderGeneration++;window=null;super.onDestroyView()};override fun slideIn(animPlayer:AnimPlayer){};override fun slideOut(animPlayer:AnimPlayer){}
}
