package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Dialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.Formatter
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.resource.PrismPackManager as Pack
import com.movtery.zalithlauncher.feature.version.Version
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import net.kdt.pojavlaunch.services.GameService
import java.io.File

/** Dedicated per-instance pack manager with verified Modrinth ZIP download/update and local metadata. */
class PrismPackManagerDialog:DialogFragment(){
    companion object {
        const val TAG="PrismPackManager"
        const val RESULT="PrismPackManagerChanged"
        fun show(owner:Fragment,version:Version,shader:Boolean){
            val fm=owner.parentFragmentManager
            if(fm.findFragmentByTag(TAG)!=null)return
            val info=version.getVersionInfo()
            PrismPackManagerDialog().apply { arguments=Bundle().apply{
                putString("root",version.getGameDir().absolutePath);putString("game",info?.minecraftVersion)
                putString("name",version.getVersionName());putBoolean("shader",shader);putBoolean("shared",!version.isIsolation())
                putStringArrayList("components",ArrayList(info?.loaderInfo.orEmpty().map{it.name}))
            }}.show(fm,TAG)
        }
    }
    private lateinit var root:File
    private lateinit var profile:Pack.Profile
    private lateinit var ui:DesktopUi
    private lateinit var tabs:LinearLayout
    private lateinit var body:LinearLayout
    private var tab=0
    private var query=""
    private var queryView:EditText?=null
    private var inventory=emptyList<Pack.Local>()
    private var updates=emptyMap<String,Pack.Update>()
    private var selected:String?=null
    private var projects:List<Pack.Project>?=null
    private var project:Pack.Project?=null
    private var releases:List<Pack.Release>?=null
    private var busy=false
    private var initialized=false
    private var status:String?=null
    private var error=false
    private var worker:Thread?=null
    private var generation=0
    private val handler=Handler(Looper.getMainLooper())
    private fun tr(en:String,ru:String)=ui.tr(en,ru)
    private fun idle()=!GameService.isActive()&&!ProgressKeeper.hasOngoingTasks()
    private fun retainQuery(){query=queryView?.text?.toString()?.take(100)?:query;queryView=null}
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        val args=requireArguments()
        root=File(args.getString("root")!!)
        profile=Pack.Profile(args.getString("game"),if(args.getBoolean("shader"))Pack.Kind.SHADER else Pack.Kind.RESOURCE)
        query=savedInstanceState?.getString("query").orEmpty();tab=savedInstanceState?.getInt("tab")?:0
        selected=savedInstanceState?.getString("selected")
    }
    override fun onSaveInstanceState(outState:Bundle){retainQuery();outState.putString("query",query);outState.putInt("tab",tab);outState.putString("selected",selected);super.onSaveInstanceState(outState)}
    override fun onCreateDialog(savedInstanceState:Bundle?):Dialog{
        ui=DesktopUi(requireContext())
        val host=ui.col().apply{setPadding(ui.dp(10),ui.dp(4),ui.dp(10),ui.dp(4))}
        tabs=ui.row();host.addView(tabs,LinearLayout.LayoutParams(-1,ui.dp(36)))
        body=ui.col().apply{setPadding(ui.dp(6),ui.dp(5),ui.dp(6),ui.dp(8))}
        val scroll=ui.scrolling(body).apply{background=ui.box(DesktopUi.TABLE,DesktopUi.EDGE);isFillViewport=true}
        val height=(resources.displayMetrics.heightPixels-ui.dp(155)).coerceIn(ui.dp(125),ui.dp(520))
        host.addView(scroll,LinearLayout.LayoutParams(-1,height));render()
        return PrismAlertDialog.Builder(requireContext())
            .setTitle(if(profile.kind==Pack.Kind.SHADER)tr("Shader pack manager","Менеджер шейдеров")else tr("Resource pack manager","Менеджер ресурспаков"))
            .setView(host).setNegativeButton(tr("Close","Закрыть"),null).create().also {dlg->
                dlg.setOnShowListener{PrismAlertDialog.apply(dlg);dlg.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener{if(!busy)dismiss()};refresh()}
            }
    }
    private fun render(){
        if(!::body.isInitialized)return
        retainQuery()
        tabs.removeAllViews()
        listOf(tr("Installed","Установленные"),tr("Modrinth catalog","Каталог Modrinth")).forEachIndexed{i,title->
            tabs.addView(ui.tab(title,tab==i){tab=i;status=null;render()}.apply{isEnabled=!busy},LinearLayout.LayoutParams(0,-1,1f).apply{marginEnd=ui.dp(3)})
        }
        body.removeAllViews()
        ui.line(body,requireArguments().getString("name").orEmpty()+" · Minecraft "+(profile.game?:tr("unknown","неизвестно")))
        if(requireArguments().getBoolean("shared"))ui.line(body,tr("Shared game folder: changes also affect other non-isolated instances.","Общая игровая папка: изменения действуют и на другие неизолированные сборки."))
        if(profile.kind==Pack.Kind.SHADER){
            ui.line(body,tr("Detected shader engines: ","Обнаруженные движки шейдеров: ")+(profile.engines.sorted().joinToString().ifBlank{tr("not detected","не обнаружены")}))
            ui.line(body,tr("Compatibility is declared by the publisher; actual GPU/renderer and shader compilation must be tested in game.","Совместимость по данным автора; реальный GPU, рендерер и компиляцию шейдеров нужно проверять в игре."))
        }
        status?.let{body.addView(ui.text(it,13,if(error)0xffef7978.toInt()else DesktopUi.MUTED,true).apply{setTextIsSelectable(true);setPadding(0,ui.dp(5),0,ui.dp(5))})}
        if(busy){body.addView(ProgressBar(requireContext()).apply{isIndeterminate=true},LinearLayout.LayoutParams(ui.dp(28),ui.dp(28)).apply{gravity=Gravity.CENTER;topMargin=ui.dp(8)});return}
        if(tab==0)drawInstalled()else drawCatalog()
    }
    private fun refresh(){
        updates=emptyMap()
        val p=profile;val components=requireArguments().getStringArrayList("components").orEmpty()
        task(tr("Reading local packs…","Чтение локальных пакетов…"),{
            val updated=p.copy(engines=if(p.kind==Pack.Kind.SHADER)Pack.engines(root,components)else emptySet())
            updated to Pack.list(root,p.kind)
        }){(p,list)->profile=p;inventory=list;initialized=true;if(inventory.none{it.name==selected})selected=inventory.firstOrNull()?.name;status=null}
    }
    private fun compatible(c:Pack.Compatibility)=when(c){
        Pack.Compatibility.DECLARED->tr("Declared compatible","Совместимость заявлена")
        Pack.Compatibility.INCOMPATIBLE->tr("Does not match declared versions / engines","Не соответствует заявленным версиям / движкам")
        Pack.Compatibility.UNKNOWN->tr("Compatibility unknown","Совместимость неизвестна")
    }
    private fun label(s:Pack.State)=when(s){
        Pack.State.UPDATE->tr("Update available","Есть обновление")
        Pack.State.CURRENT->tr("Current compatible release","Актуальный совместимый релиз")
        Pack.State.NO_NEWER->tr("No newer release found","Более новый релиз не найден")
        Pack.State.INCOMPATIBLE->tr("No compatible release found","Совместимый релиз не найден")
        Pack.State.UNKNOWN->tr("Unknown / skipped","Неизвестно / пропущено")
        Pack.State.NOT_FOUND->tr("Exact file not recognized by Modrinth","Точный файл не найден на Modrinth")
        Pack.State.ERROR->tr("Service/network error","Ошибка сети или сервиса")
    }
    private fun drawInstalled(){
        ui.addButton(body,tr("Refresh inventory","Обновить список")){refresh()}
        ui.addButton(body,tr("Check compatibility and updates","Проверить совместимость и обновления"),true){
            PrismAlertDialog.Builder(requireContext()).setTitle(tr("Check on Modrinth?","Проверить на Modrinth?"))
                .setMessage(tr("Sends only SHA-1 fingerprints and the selected Minecraft/engine metadata, not files. Unrecognized or unpacked packs remain unknown.","Отправляются только SHA-1 хеши и выбранные данные Minecraft/движка, не файлы. Неопознанные и распакованные пакеты остаются неизвестными."))
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok){_,_->
                    val p=profile;task(tr("Checking exact file versions…","Проверка точных версий файлов…"),{Pack.check(Pack.api(),root,p)}){r->updates=r.associateBy{it.name};status=tr("Checked ${r.size} packs · ${r.count{it.state==Pack.State.UPDATE}} updates","Проверено пакетов: ${r.size} · обновлений: ${r.count{it.state==Pack.State.UPDATE}}")}
                }.show()
        }.isEnabled=initialized&&inventory.isNotEmpty()
        if(inventory.isEmpty()){body.addView(ui.emptyState(tr("No packs found. Open the catalog to find one.","Пакеты не найдены. Найдите пакет в каталоге.")));return}
        ui.line(body,tr("Select a pack to view metadata and verified updates. Inventory is limited to 200 entries.","Выберите пакет для просмотра метаданных и проверенных обновлений. В списке до 200 записей."))
        inventory.forEach{item->
            val checked=updates[item.name]
            val row=ui.row().apply{
                gravity=Gravity.CENTER_VERTICAL
                background=if(ui.modern)ui.clickBox(if(item.name==selected)DesktopUi.MODERN_SELECTED else DesktopUi.MODERN_SURFACE)
                    else ui.clickBox(if(item.name==selected)DesktopUi.BLUE else DesktopUi.PANEL)
                setPadding(ui.dp(7),ui.dp(5),ui.dp(7),ui.dp(5));isClickable=true;isFocusable=true
                if(ui.modern){minimumHeight=ui.dp(48);isSelected=item.name==selected}
            }
            row.addView(ImageView(requireContext()).apply{setImageResource(if(profile.kind==Pack.Kind.SHADER)R.drawable.dc_prism_shaderpacks else R.drawable.dc_prism_resourcepacks)},LinearLayout.LayoutParams(ui.dp(22),ui.dp(22)))
            val details=ui.col();details.addView(ui.text(item.name,13,DesktopUi.TEXT,true));details.addView(ui.text(checked?.let{label(it.state)}?:if(item.valid)tr("Archive structure recognized","Структура пакета распознана")else tr("Structure not verified","Структура не подтверждена"),12,DesktopUi.TEXT))
            row.addView(details,LinearLayout.LayoutParams(0,-2,1f).apply{marginStart=ui.dp(8)});row.setOnClickListener{selected=item.name;render()}
            body.addView(row,LinearLayout.LayoutParams(-1,-2).apply{topMargin=ui.dp(2)})
        }
        val selectedEntry=inventory.firstOrNull{it.name==selected}?:return
        val g=ui.group(body,selectedEntry.name)
        val size=selectedEntry.size?.let{Formatter.formatShortFileSize(requireContext(),it)}?:tr("Folder","Папка")
        ui.line(g,size+" · "+if(selectedEntry.valid)tr("Pack markers found","Признаки пакета найдены")else tr("Pack markers not verified","Признаки пакета не подтверждены"))
        selectedEntry.metadata?.let{ui.line(g,if(profile.kind==Pack.Kind.RESOURCE)"pack.mcmeta: $it" else it)}
        val result=updates[selectedEntry.name]
        ui.line(g,compatible(result?.compatibility?:Pack.Compatibility.UNKNOWN))
        result?.installed?.let{ui.line(g,tr("Installed release: ","Установленный релиз: ")+it)}
        result?.next?.let{r->
            ui.line(g,tr("New release: ","Новый релиз: ")+r.title)
            ui.addButton(g,tr("Choose update file…","Выбрать файл обновления…"),true){chooseDownload(r,result)}
        }
        ui.line(g,tr("Updating preserves the original filename and keeps the previous file in .prism-pack-backups. No pack is activated or removed automatically.","При обновлении сохраняется исходное имя, а предыдущий файл переносится в .prism-pack-backups. Автоматического удаления и активации пакетов нет."))
    }
    private fun drawCatalog(){
        if(project!=null){
            ui.addButton(body,tr("Back to search results","Назад к результатам поиска")){project=null;releases=null;render()}
            ui.title(body,project!!.title);ui.line(body,project!!.description)
            val list=releases
            if(list.isNullOrEmpty()){body.addView(ui.emptyState(tr("No usable ZIP releases for this Minecraft version.","Нет подходящих ZIP-релизов для этой версии Minecraft.")));return}
            list.forEach{r->
                val c=Pack.compatibility(profile,r)
                val g=ui.group(body,r.title+" · "+r.type.orEmpty())
                ui.line(g,r.loaders.joinToString().ifBlank{tr("Engine not declared","Движок не указан")}+" · "+compatible(c))
                if(r.dependencies>0)ui.line(g,tr("Required external dependencies: ${r.dependencies}. They are not installed automatically.","Обязательных внешних зависимостей: ${r.dependencies}. Они не устанавливаются автоматически."))
                ui.addButton(g,tr("Choose archive…","Выбрать архив…"),c==Pack.Compatibility.DECLARED){chooseDownload(r,null)}.isEnabled=c!=Pack.Compatibility.INCOMPATIBLE
            }
            return
        }
        ui.line(body,tr("Search projects that declare this Minecraft version; exact release metadata is checked before download. CurseForge remains available in the separate download browser.","Поиск проектов, заявляющих эту версию Minecraft; перед скачиванием проверяются данные конкретного релиза. CurseForge доступен в отдельном каталоге загрузок."))
        queryView=ui.edit(tr("Pack name (empty = popular)","Название пакета (пусто — популярные)"),query).apply{filters=arrayOf(android.text.InputFilter.LengthFilter(100))}
        fun search(){
            retainQuery();val q=query;val p=profile;projects=null
            task(tr("Searching catalog…","Поиск в каталоге…"),{Pack.search(Pack.api(),p,q)}){list->projects=list;status=null}
        }
        if(ui.modern){
            val bar=ui.row().apply{gravity=Gravity.CENTER_VERTICAL}
            bar.addView(queryView,LinearLayout.LayoutParams(0,ui.dp(44),1f).apply{marginEnd=ui.dp(6)})
            bar.addView(ui.button(tr("Search","Поиск"),true){search()}.apply{
                isEnabled=profile.game!=null;minHeight=ui.dp(44);contentDescription=tr("Search Modrinth","Поиск Modrinth")
            },LinearLayout.LayoutParams(-2,ui.dp(44)))
            body.addView(bar)
        }else{
            body.addView(queryView,LinearLayout.LayoutParams(-1,ui.dp(38)))
            ui.addButton(body,tr("Search Modrinth","Поиск Modrinth"),true){search()}.isEnabled=profile.game!=null
        }
        if(profile.game==null)ui.line(body,tr("Minecraft version metadata is unavailable.","Не определена версия Minecraft."))
        projects?.let{items->
            if(items.isEmpty())body.addView(ui.emptyState(tr("No matching projects.","Подходящие проекты не найдены.")))
            items.forEachIndexed{index,entry->
                fun select(){
                    val p=profile;task(tr("Loading release information…","Получение информации о релизах…"),{Pack.versions(Pack.api(),p,entry)}){result->project=entry;releases=result;status=null}
                }
                if(ui.modern){
                    val row=PrismDownloadRow(requireContext())
                    row.bind(entry.title,entry.description,tr("View matching releases","Подходящие релизы"),
                        if(profile.kind==Pack.Kind.SHADER)R.drawable.dc_prism_shaderpacks else R.drawable.dc_prism_resourcepacks,
                        false,index){select()}
                    body.addView(row,LinearLayout.LayoutParams(-1,-2).apply{topMargin=ui.dp(5)})
                }else{
                    val g=ui.group(body,entry.title);ui.line(g,entry.description)
                    ui.addButton(g,tr("View matching releases","Подходящие релизы")){select()}
                }
            }
        }
    }
    private fun chooseDownload(r:Pack.Release,old:Pack.Update?){
        if(!idle()){status=tr("Close the game and wait for tasks to finish.","Закройте игру и дождитесь завершения задач.");error=true;render();return}
        val downloads=r.downloads
        if(downloads.isEmpty())return
        val labels=downloads.map{it.name+" · "+Formatter.formatShortFileSize(requireContext(),it.size)}.toTypedArray()
        PrismAlertDialog.Builder(requireContext()).setTitle(tr("Select a ZIP archive","Выберите ZIP-архив")).setItems(labels){_,i->
            val file=downloads[i]
            val c=Pack.compatibility(profile,r)
            val message=labels[i]+"\n"+compatible(c)+"\n"+(if(old!=null)tr("The old file will be backed up; its original filename is kept.","Старый файл будет сохранён в резервной копии; исходное имя не меняется.")else tr("Existing files are never overwritten.","Существующие файлы не перезаписываются."))+
                (if(r.dependencies>0)"\n"+tr("Required dependencies must be installed separately.","Обязательные зависимости нужно установить отдельно.")else "")+
                (if(c==Pack.Compatibility.UNKNOWN)"\n"+tr("This may not work on your engine/device.","Пакет может не работать на вашем движке или устройстве.")else "")
            PrismAlertDialog.Builder(requireContext()).setTitle(if(old==null)tr("Install verified archive?","Установить проверяемый архив?")else tr("Update selected pack?","Обновить выбранный пакет?"))
                .setMessage(message).setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok){_,_->install(r,file,old)}.show()
        }.setNegativeButton(android.R.string.cancel,null).show()
    }
    private fun install(release:Pack.Release,file:Pack.Download,old:Pack.Update?){
        val key="PrismPackManager:${System.nanoTime()}";val p=profile
        if(!idle()){status=tr("A game or task is active.","Игра или другая задача выполняется.");error=true;render();return}
        task(tr("Downloading and verifying SHA-512/SHA-1…","Загрузка и проверка SHA-512/SHA-1…"),{
            ProgressKeeper.submitProgress(key,0,R.string.generic_waiting)
            try{
                val result=Pack.install(root,p,release,file,old,{!GameService.isActive()&&ProgressKeeper.snapshot().none{it.key!=key}})
                result to Pack.list(root,p.kind)
            }finally{ProgressKeeper.submitProgress(key,-1,-1)}
        }){(result,list)->
            initialized=true;inventory=list;updates=emptyMap();selected=result.file.name;tab=0
            status=tr("Installed: ","Установлено: ")+result.file.name+(result.backup?.let{"\n"+tr("Old archive saved: ","Старый архив сохранён: ")+it.relativeTo(root).path}.orEmpty())
            parentFragmentManager.setFragmentResult(RESULT,Bundle())
        }
    }
    private fun <T> task(label:String,work:()->T,done:(T)->Unit){
        if(busy)return
        retainQuery();busy=true;isCancelable=false;status=label;error=false
        val token=++generation;render()
        worker=Thread({
            val result=runCatching(work)
            handler.post{
                if(token!=generation||!isAdded||dialog?.isShowing!=true)return@post
                busy=false;isCancelable=true
                result.onSuccess{done(it)}.onFailure{error=true;status=tr("Operation failed. Check connection, storage, and file conflict.","Операция не выполнена. Проверьте соединение, место и конфликт имён файлов.")}
                render()
            }
        },"PrismPackManager").apply{isDaemon=true;start()}
    }
    override fun onDestroyView(){generation++;worker?.interrupt();worker=null;busy=false;handler.removeCallbacksAndMessages(null);super.onDestroyView()}
}
