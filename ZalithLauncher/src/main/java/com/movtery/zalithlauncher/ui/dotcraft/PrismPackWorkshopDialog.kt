package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Dialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import com.movtery.zalithlauncher.feature.mod.PrismModAudit
import com.movtery.zalithlauncher.feature.mod.PrismPackWorkshop as Pack
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionsManager
import com.movtery.zalithlauncher.feature.world.WorldArchives
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import java.io.File
import java.io.IOException
import java.util.Locale

/** Instance-specific mod recipe editor; no automatic downloads or publication. */
class PrismPackWorkshopDialog : DialogFragment() {
    companion object {
        const val TAG="PrismPackWorkshop"
        fun show(owner:Fragment,version:Version){
            val fm=owner.parentFragmentManager
            if(fm.findFragmentByTag(TAG)!=null)return
            val info=version.getVersionInfo()
            val components=info?.loaderInfo.orEmpty()
            val loader=components.singleOrNull()?.takeIf{it.name.lowercase(Locale.ROOT) in setOf("fabric","quilt","forge","neoforge")}
            PrismPackWorkshopDialog().apply{
                arguments=Bundle().apply{
                    putString("directory",File(version.getGameDir(),"mods").absolutePath)
                    putString("pinFile",File(VersionsManager.getZalithVersionPath(version),"PrismModPins.json").absolutePath)
                    putString("name",version.getVersionName());putString("game",info?.minecraftVersion)
                    putString("loader",loader?.name);putString("loaderVersion",loader?.version)
                    putBoolean("unsupported",components.size!=1||loader==null)
                    putBoolean("shared",!version.isIsolation())
                }
            }.show(fm,TAG)
        }
    }
    private lateinit var ui:DesktopUi
    private lateinit var tabs:LinearLayout
    private lateinit var body:LinearLayout
    private lateinit var directory:File
    private lateinit var pinFile:File
    private lateinit var profile:Pack.Profile
    private var report:Pack.Snapshot?=null
    private var recipe:Pack.Recipe?=null
    private var selected:String?=null
    private var tab=0
    private var packName=""
    private var packVersion="1.0.0"
    private var nameField:EditText?=null
    private var versionField:EditText?=null
    private var busy=false
    private var worker:Thread?=null
    private var generation=0
    private var status:String?=null
    private var error=false
    private val handler=Handler(Looper.getMainLooper())
    private fun tr(en:String,ru:String)=ui.tr(en,ru)
    private fun retainLabels(){nameField?.let{packName=it.text.toString()};versionField?.let{packVersion=it.text.toString()}}
    private val savePack=registerForActivityResult(ActivityResultContracts.CreateDocument("application/x-modrinth-modpack+zip")){uri->
        if(uri!=null){
            val prepared=recipe
            if(prepared==null){status=tr("Prepare the recipe again before saving.","Повторно подготовьте рецепт перед сохранением.");error=true;render()}
            else{
                val app=requireContext().applicationContext
                runTask(tr("Saving recipe…","Сохранение рецепта…"),{
                    (app.contentResolver.openOutputStream(uri,"wt")?:throw IOException("Cannot open destination")).use{it.write(prepared.bytes)}
                    prepared.count
                }){count->
                    status=tr("Saved client mod recipe: $count file references.","Рецепт клиентской сборки сохранён: ссылок на файлы — $count.")
                    recipe=null
                }
            }
        }
    }

    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        val a=requireArguments()
        directory=File(a.getString("directory")!!);pinFile=File(a.getString("pinFile")!!)
        profile=Pack.Profile(a.getString("game"),a.getString("loader"),a.getString("loaderVersion"),a.getBoolean("unsupported"))
        tab=savedInstanceState?.getInt("tab")?:0
        packName=savedInstanceState?.getString("packName")?:a.getString("name").orEmpty().take(128)
        packVersion=savedInstanceState?.getString("packVersion")?:"1.0.0"
        selected=savedInstanceState?.getString("selected")
    }
    override fun onSaveInstanceState(outState:Bundle){
        retainLabels();outState.putInt("tab",tab);outState.putString("packName",packName);outState.putString("packVersion",packVersion);outState.putString("selected",selected)
        super.onSaveInstanceState(outState)
    }
    override fun onCreateDialog(savedInstanceState:Bundle?):Dialog{
        ui=DesktopUi(requireContext())
        val host=ui.col().apply{setPadding(ui.dp(10),ui.dp(4),ui.dp(10),ui.dp(4))}
        tabs=ui.row();host.addView(tabs,LinearLayout.LayoutParams(-1,ui.dp(36)))
        body=ui.col().apply{setPadding(ui.dp(6),ui.dp(5),ui.dp(6),ui.dp(8))}
        val scroll=ui.scrolling(body).apply{background=ui.box(DesktopUi.TABLE,DesktopUi.EDGE);isFillViewport=true}
        val height=(resources.displayMetrics.heightPixels-ui.dp(160)).coerceIn(ui.dp(125),ui.dp(490))
        host.addView(scroll,LinearLayout.LayoutParams(-1,height))
        render()
        return PrismAlertDialog.Builder(requireContext()).setTitle(tr("Modpack workshop","Мастерская модпаков"))
            .setView(host).setNegativeButton(tr("Close","Закрыть"),null).create().also {dlg->
                dlg.setOnShowListener{PrismAlertDialog.apply(dlg);if(report==null&&!busy)scan()}
            }
    }
    private fun render(){
        if(!::body.isInitialized)return
        nameField=null;versionField=null
        tabs.removeAllViews()
        listOf(tr("Mods and dependencies","Моды и зависимости"),tr("Export .mrpack","Экспорт .mrpack")).forEachIndexed{i,title->
            tabs.addView(ui.tab(title,tab==i){retainLabels();tab=i;status=null;render()}.apply{isEnabled=!busy},
                LinearLayout.LayoutParams(0,-1,1f).apply{marginEnd=ui.dp(3)})
        }
        body.removeAllViews()
        ui.line(body,"Minecraft "+(profile.game?:"?")+"  ·  "+(profile.loader?:"?")+" "+profile.loaderVersion.orEmpty())
        if(requireArguments().getBoolean("shared"))ui.line(body,tr("Shared game folder: mods are also used by other instances. Pins belong only to this instance.","Общая игровая папка: моды используются и другими сборками. Закрепления относятся только к этой сборке."))
        status?.let{body.addView(ui.text(it,13,if(error)0xffef7978.toInt() else DesktopUi.GREEN,true).apply{setTextIsSelectable(true);setPadding(0,ui.dp(5),0,ui.dp(5))})}
        if(busy){
            body.addView(ProgressBar(requireContext()).apply{isIndeterminate=true},LinearLayout.LayoutParams(ui.dp(30),ui.dp(30)).apply{gravity=Gravity.CENTER;topMargin=ui.dp(10)})
            return
        }
        if(tab==0)drawInventory()else drawExport()
    }
    private fun scan(){
        recipe=null
        runTask(tr("Scanning exact files and dependencies…","Проверка точных файлов и зависимостей…"),{Pack.scan(directory,profile.loader,pinFile)}){result->
            report=result
            if(result.entries.none{it.jar.file.name==selected})selected=result.entries.firstOrNull()?.jar?.file?.name
            status=null
        }
    }
    private fun drawInventory(){
        ui.addButton(body,tr("Refresh inventory","Обновить список"),true){scan()}
        val r=report?:return
        ui.line(body,tr("Enabled: ${r.enabled.size} · Disabled: ${r.entries.size-r.enabled.size} · Pins: ${r.pins.size} · Findings: ${r.issues.size}",
            "Включено: ${r.enabled.size} · Отключено: ${r.entries.size-r.enabled.size} · Закреплено: ${r.pins.size} · Проблемы: ${r.issues.size}"))
        if(r.incomplete)ui.line(body,tr("Some files could not be enumerated; export will be blocked.","Не все файлы удалось перечислить; экспорт будет недоступен."))
        if(r.missingPins.isNotEmpty()){
            val g=ui.group(body,tr("Missing pinned files","Отсутствующие закреплённые файлы"))
            ui.line(g,r.missingPins.take(20).joinToString("\n"))
            ui.addButton(g,tr("Remove stale pin…","Удалить устаревшее закрепление…")){
                PrismAlertDialog.Builder(requireContext()).setTitle(tr("Select stale pin","Выберите устаревшее закрепление"))
                    .setItems(r.missingPins.toTypedArray()){_,i->confirmPin(r.missingPins[i],null)}
                    .setNegativeButton(android.R.string.cancel,null).show()
            }
        }
        if(r.entries.isEmpty()){body.addView(ui.emptyState(tr("No mod files found.","Моды не найдены.")));return}
        ui.addButton(body,tr("Select mod…","Выбрать мод…")){
            val choices=r.entries.map{e->e.jar.file.name+(if(e.pin!=Pack.PinState.NONE)"  •  "+pinLabel(e.pin) else "")}
            PrismAlertDialog.Builder(requireContext()).setTitle(tr("Select mod","Выберите мод")).setItems(choices.toTypedArray()){_,i->
                selected=r.entries[i].jar.file.name;render()
            }.setNegativeButton(android.R.string.cancel,null).show()
        }
        val e=r.entries.firstOrNull{it.jar.file.name==selected}?:r.entries.first()
        val g=ui.group(body,e.jar.file.name)
        ui.line(g,if(e.jar.enabled)tr("Enabled","Включён")else tr("Disabled","Отключён"))
        if(e.jar.mods.isNotEmpty())ui.line(g,e.jar.mods.joinToString("\n"){it.id+" · "+it.version})
        ui.line(g,pinLabel(e.pin))
        e.fingerprint?.let{h->
            ui.line(g,"SHA-512: "+h.sha512.take(16)+"…")
            if(e.pin!=Pack.PinState.PINNED)ui.addButton(g,if(e.pin==Pack.PinState.NONE)tr("Pin exact version","Закрепить точную версию") else tr("Accept changed file as new pin","Принять изменённый файл как новую версию")){
                confirmPin(Pack.baseName(e.jar.file.name),h.sha512)
            }
        }
        if(e.pin!=Pack.PinState.NONE)ui.addButton(g,tr("Remove pin","Снять закрепление")){confirmPin(Pack.baseName(e.jar.file.name),null)}
        if(!requireArguments().getBoolean("shared"))ui.addButton(g,if(e.jar.enabled)tr("Disable mod","Отключить мод")else tr("Enable mod","Включить мод")){
            val app=requireContext().applicationContext
            runTask(tr("Changing mod state…","Изменение состояния мода…"),{
                if(ProgressKeeper.hasOngoingTasks())throw IOException("Busy")
                WorldArchives.requireGameStopped(app)
                PrismModAudit.setEnabled(directory,e.jar.file,!e.jar.enabled).name
            }){file->selected=file;scan()}
        }
        val dep=ui.group(body,tr("Required dependency map","Карта обязательных зависимостей"))
        if(e.dependencies.isEmpty())ui.line(dep,tr("No simple required relationships found in metadata.","В метаданных нет простых обязательных связей."))
        e.dependencies.take(150).forEach{d->
            val state=when(d.state){
                Pack.DependencyState.PROVIDED->tr("Game / loader (assumed)","Игра / загрузчик (предположительно)")
                Pack.DependencyState.ENABLED->tr("Enabled provider","Включённый поставщик")
                Pack.DependencyState.DISABLED->tr("Provider disabled","Поставщик отключён")
                Pack.DependencyState.MISSING->tr("Missing ID","Отсутствует ID")
            }
            ui.line(dep,"${d.owner} → ${d.id}  ·  $state"+d.providers.takeIf{it.isNotEmpty()}?.joinToString("\n","\n").orEmpty())
        }
        if(e.jar.incomplete)ui.line(dep,tr("Metadata incomplete. Some dependencies may be hidden.","Метаданные неполные. Некоторые зависимости могут быть скрыты."))
        ui.line(body,tr("Pins freeze the exact content hash for this instance's update suggestions and export. They do not prevent manual file edits. Static metadata is not the loader's solver.","Закрепление фиксирует хеш содержимого для проверки обновлений и экспорта этой сборки. Ручное изменение файла не запрещается. Статический анализ не заменяет проверку загрузчика."))
    }
    private fun pinLabel(state:Pack.PinState)=when(state){
        Pack.PinState.NONE->tr("Not pinned","Не закреплено")
        Pack.PinState.PINNED->tr("Pinned","Закреплено")
        Pack.PinState.CHANGED->tr("Pinned file changed","Закреплённый файл изменён")
        Pack.PinState.UNREADABLE->tr("Pinned file unreadable","Закреплённый файл недоступен")
    }
    private fun confirmPin(name:String,hash:String?){
        PrismAlertDialog.Builder(requireContext()).setTitle(if(hash==null)tr("Remove pin?","Снять закрепление?")else tr("Pin exact content?","Закрепить точное содержимое?"))
            .setMessage(name+"\n"+if(hash==null)tr("Updates will be considered again.","Обновления снова будут учитываться.")else tr("Existing file will not be modified. The pin is local to this instance.","Файл не изменится. Закрепление действует только для этой сборки."))
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok){_,_->
                runTask(tr("Saving pin…","Сохранение закрепления…"),{Pack.setPin(pinFile,name,hash);Unit}){scan()}
            }.show()
    }
    private fun drawExport(){
        ui.line(body,tr("Build a client-only .mrpack recipe from all enabled Modrinth mods and the exact installed Minecraft/loader versions. Files, worlds, accounts, configs, shaders and resource packs are NOT bundled. Unknown or incompatible files block export; disabled mods are excluded.",
            "Создаёт клиентский рецепт .mrpack из всех включённых модов Modrinth и точных версий Minecraft/загрузчика. Файлы модов, миры, аккаунты, конфиги, шейдеры и ресурспаки НЕ упаковываются. Неопознанные или несовместимые файлы блокируют экспорт; отключённые моды исключаются."))
        val group=ui.group(body,tr("Pack information","Информация о модпаке"))
        nameField=ui.edit(tr("Name","Название"),packName).also{ui.settingRow(group,tr("Name","Название"),it)}
        versionField=ui.edit(tr("Version ID","Номер версии"),packVersion).also{ui.settingRow(group,tr("Version ID","Номер версии"),it)}
        ui.addButton(group,tr("Verify and prepare recipe","Проверить и подготовить рецепт"),true){
            retainLabels()
            PrismAlertDialog.Builder(requireContext()).setTitle(tr("Resolve Modrinth metadata?","Проверить данные Modrinth?"))
                .setMessage(tr("Only SHA-512 hashes are sent to Modrinth. No mod files or launcher data are uploaded. An archive is saved only after you choose a destination.",
                    "На Modrinth отправляются только хеши SHA-512. Файлы модов и данные лаунчера не отправляются. Архив сохраняется только после выбора места."))
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok){_,_->
                    val n=packName;val v=packVersion;recipe=null
                    runTask(tr("Resolving verified file links…","Проверка ссылок на файлы…"),{Pack.prepare(directory,profile,pinFile,n,v)}){r->
                        recipe=r
                        status=tr("Verified ${r.count} file references. Excluded disabled: ${r.excludedDisabled}. This is a fixed snapshot.",
                            "Подтверждено ссылок: ${r.count}. Исключено отключённых: ${r.excludedDisabled}. Это фиксированный снимок.")
                    }
                }.show()
        }.isEnabled=!profile.unsupportedComponents
        if(profile.unsupportedComponents)ui.line(group,tr("A known single Fabric, Quilt, Forge or NeoForge loader is required.","Нужен один определённый загрузчик Fabric, Quilt, Forge или NeoForge."))
        recipe?.let{ui.addButton(group,tr("Save verified .mrpack","Сохранить проверенный .mrpack"),true){
            val safe=packName.replace(Regex("[^A-Za-z0-9._-]"),"_").take(80).trim('.').ifBlank{"modpack"}
            savePack.launch("$safe.mrpack")
        }}
        ui.line(body,tr("For complete private backups including configurations or files from other providers, use the separate device transfer tool. This recipe is not a full backup.","Полную приватную копию с конфигами и файлами других каталогов можно сделать через перенос между устройствами. Этот рецепт не является полной резервной копией."))
    }
    private fun explain(t:Throwable):String{
        val b=t as? Pack.Blocked?:return tr("Operation failed. Check storage and retry.","Операция не выполнена. Проверьте хранилище и повторите.")
        val msg=when(b.reason){
            Pack.Reason.PROFILE->tr("Unknown or unsupported Minecraft / loader components.","Неизвестные или неподдерживаемые компоненты Minecraft/загрузчика.")
            Pack.Reason.EMPTY->tr("No enabled mods to export.","Нет включённых модов для экспорта.")
            Pack.Reason.INCOMPLETE->tr("Incomplete scan or unsafe filenames.","Неполная проверка или небезопасные имена файлов.")
            Pack.Reason.DEPENDENCIES->tr("Resolve static dependency findings first.","Сначала устраните найденные проблемы зависимостей.")
            Pack.Reason.LOCK_CHANGED->tr("A pinned file is missing or changed; review its pin.","Закреплённый файл отсутствует или изменён; проверьте закрепление.")
            Pack.Reason.UNRECOGNIZED->tr("Some exact files lack verified compatible Modrinth links. Nothing saved.","Для точных файлов нет проверенных совместимых ссылок Modrinth. Ничего не сохранено.")
            Pack.Reason.NETWORK->tr("Modrinth request failed; nothing saved.","Запрос Modrinth не выполнен; ничего не сохранено.")
            Pack.Reason.MOD_CHANGED->tr("Files or pins changed during verification; try again.","Файлы или закрепления изменились во время проверки; повторите.")
            Pack.Reason.INVALID_LABELS->tr("Enter a name and a valid version ID (letters, digits, dot, + or -).","Укажите название и допустимый номер версии (латиница, цифры, точка, + или -).")
        }
        return msg+b.files.takeIf{it.isNotEmpty()}?.take(100)?.joinToString("\n","\n").orEmpty()
    }
    private fun <T> runTask(label:String,task:()->T,done:(T)->Unit){
        if(busy)return
        retainLabels();busy=true;status=label;error=false
        val token=++generation;render()
        worker=Thread({
            val result=runCatching(task)
            handler.post{
                if(token!=generation||!isAdded||dialog?.isShowing!=true)return@post
                busy=false
                result.onSuccess{done(it)}.onFailure{status=explain(it);error=true}
                if(!busy)render()
            }
        },"PrismPackWorkshop").apply{isDaemon=true;start()}
    }
    override fun onDestroyView(){generation++;worker?.interrupt();worker=null;busy=false;handler.removeCallbacksAndMessages(null);super.onDestroyView()}
}
