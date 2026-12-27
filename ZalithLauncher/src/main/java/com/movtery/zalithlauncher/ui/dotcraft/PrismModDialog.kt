package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Dialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.*
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import com.movtery.zalithlauncher.feature.mod.PrismModAudit
import com.movtery.zalithlauncher.feature.mod.PrismModUpdates
import com.movtery.zalithlauncher.feature.mod.PrismPackWorkshop
import com.movtery.zalithlauncher.feature.version.VersionsManager
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.utils.ZHTools
import java.io.File

/** Native instance mod tools. Local checks and explicit, read-only network lookups. */
class PrismModDialog:DialogFragment(){
    companion object{
        const val TAG="PrismModDialog"
        fun show(owner:Fragment,version:Version,updates:Boolean=false){
            val info=version.getVersionInfo()
            show(owner,File(version.getGameDir(),"mods"),info?.minecraftVersion,
                info?.loaderInfo?.firstOrNull{it.name.lowercase() in setOf("fabric","quilt","forge","neoforge")}?.name,updates,File(VersionsManager.getZalithVersionPath(version),"PrismModPins.json"))
        }
        fun show(owner:Fragment,dir:File,game:String?,loader:String?,updates:Boolean=false,pinFile:File?=null){
            if(owner.parentFragmentManager.findFragmentByTag(TAG)!=null)return
            PrismModDialog().apply{
                arguments=Bundle().apply{putString("dir",dir.absolutePath);putString("game",game);putString("loader",loader);putBoolean("updates",updates);putString("pins",pinFile?.absolutePath)}
            }.show(owner.parentFragmentManager,TAG)
        }
    }
    private lateinit var ui:DesktopUi
    private lateinit var body:LinearLayout
    private lateinit var tabs:LinearLayout
    private lateinit var dir:File
    private var game:String?=null
    private var loader:String?=null
    private var updates=false
    private var worker:Thread?=null
    private var busy=false
    private var audit:PrismModAudit.Report?=null
    private var updateResults:List<PrismModUpdates.Result>?=null
    private var errorText:String?=null
    private val handler=Handler(Looper.getMainLooper())
    private var generation=0
    private fun tr(en:String,ru:String)=ui.tr(en,ru)
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        dir=File(requireArguments().getString("dir")!!)
        game=requireArguments().getString("game")
        loader=requireArguments().getString("loader")
        updates=savedInstanceState?.getBoolean("updates")?:requireArguments().getBoolean("updates")
    }
    override fun onSaveInstanceState(outState:Bundle){outState.putBoolean("updates",updates);super.onSaveInstanceState(outState)}
    override fun onCreateDialog(savedInstanceState:Bundle?):Dialog{
        ui=DesktopUi(requireContext())
        val host=ui.col().apply{setPadding(ui.dp(10),ui.dp(5),ui.dp(10),ui.dp(4))}
        tabs=ui.row()
        host.addView(tabs,LinearLayout.LayoutParams(-1,ui.dp(38)))
        body=ui.col().apply{setPadding(ui.dp(5),ui.dp(5),ui.dp(5),ui.dp(5))}
        val scroll=ScrollView(requireContext()).apply{
            isFillViewport=true;background=ui.box(DesktopUi.TABLE,DesktopUi.EDGE)
            addView(body,FrameLayout.LayoutParams(-1,-2))
        }
        val visibleHeight=(resources.displayMetrics.heightPixels-ui.dp(160)).coerceIn(ui.dp(135),ui.dp(510))
        host.addView(scroll,LinearLayout.LayoutParams(-1,visibleHeight))
        render()
        return PrismAlertDialog.Builder(requireContext())
            .setTitle(tr("Mod manager","Менеджер модов"))
            .setView(host).setNegativeButton(tr("Close","Закрыть"),null).create().also { dlg->
                dlg.setOnShowListener{PrismAlertDialog.apply(dlg);if(!updates&&audit==null)scan(false)}
            }
    }
    private fun render(){
        if(!::body.isInitialized)return
        tabs.removeAllViews()
        listOf(tr("Conflicts and dependencies","Конфликты и зависимости"),tr("Modrinth updates","Обновления Modrinth")).forEachIndexed{i,title->
            tabs.addView(ui.tab(title,updates==(i==1)){
                if(!busy){updates=i==1;errorText=null;render();if(!updates&&audit==null)scan(false)}
            }.apply{isEnabled=!busy},LinearLayout.LayoutParams(0,-1,1f).apply{marginEnd=ui.dp(3)})
        }
        body.removeAllViews()
        ui.line(body,tr("Minecraft: ","Minecraft: ")+(game?:tr("unknown","не определён"))+"   ·   "+(loader?:tr("Loader unknown","Загрузчик не определён")))
        if(busy){
            body.addView(ProgressBar(requireContext()).apply{isIndeterminate=true},LinearLayout.LayoutParams(ui.dp(28),ui.dp(28)).apply{gravity=Gravity.CENTER;topMargin=ui.dp(10)})
            ui.line(body,tr("Checking, please wait…","Выполняется проверка…"))
            return
        }
        errorText?.let{body.addView(ui.text(it,13,DesktopUi.MUTED,true))}
        if(updates)drawUpdates()else drawAudit()
    }
    private fun reportText(text:String){
        body.addView(ui.text(text,13,DesktopUi.TEXT).apply{
            setTextIsSelectable(true)
            gravity=Gravity.TOP or Gravity.START
            setPadding(ui.dp(5),ui.dp(6),ui.dp(5),ui.dp(6))
        },LinearLayout.LayoutParams(-1,-2))
    }
    private fun drawAudit(){
        ui.addButton(body,tr("Scan mods","Проверить моды"),true){scan(false)}
        val report=audit?:return
        val incomplete=report.jars.count{it.incomplete}
        val enabled=report.jars.count{it.enabled}
        reportText(tr("Enabled: $enabled  ·  Disabled: ${report.jars.size-enabled}  ·  Findings: ${report.issues.size}",
            "Включено: $enabled  ·  Отключено: ${report.jars.size-enabled}  ·  Найдено: ${report.issues.size}"))
        if(report.jars.isEmpty())ui.line(body,tr("No mod JAR files in this instance.","В этой сборке нет JAR-файлов модов."))
        else if(report.issues.isEmpty())ui.line(body,tr("No issues found in inspected metadata.","В проверенных метаданных проблем не найдено."))
        report.issues.take(200).forEach{issue->
            val title=when(issue.problem){
                PrismModAudit.Problem.DUPLICATE->tr("Duplicate mod ID","Дублирующийся ID мода")
                PrismModAudit.Problem.MISSING->tr("Required ID not found","Не найдена обязательная зависимость")
                PrismModAudit.Problem.DISABLED->tr("Dependency disabled","Зависимость отключена")
                PrismModAudit.Problem.INCOMPATIBLE->tr("Declared incompatibility","Явно указанная несовместимость")
            }
            val group=ui.group(body,title)
            reportTextIn(group,issue.id+(issue.dependency?.let{" → $it"}?:"")+"\n"+issue.files.joinToString("\n"))
        }
        if(report.issues.size>200)ui.line(body,tr("Showing first 200 findings.","Показаны первые 200 найденных проблем."))
        if(incomplete>0 || report.truncated)ui.line(body,tr("Incomplete metadata or scan limit: $incomplete file(s). Hidden or unsupported dependencies may exist.",
            "Неполные метаданные или лимит проверки: файлов — $incomplete. Возможны скрытые или неподдерживаемые зависимости."))
        ui.line(body,tr("Static check only. Version ranges, custom loader overrides and complex rules require the actual loader; an absent ID is a candidate issue, not a proven launch failure.",
            "Статическая проверка. Диапазоны версий, переопределения загрузчика и сложные правила проверяет сам загрузчик. Отсутствующий ID — возможная проблема, не доказанный сбой запуска."))
    }
    private fun reportTextIn(parent:LinearLayout,text:String){parent.addView(ui.text(text,13,DesktopUi.TEXT).apply{setTextIsSelectable(true);gravity=Gravity.TOP or Gravity.START},LinearLayout.LayoutParams(-1,-2))}
    private fun drawUpdates(){
        ui.line(body,tr("Checks exact SHA-1 fingerprints on Modrinth for this Minecraft and loader. Only fingerprints are sent; files are not uploaded or changed. Unrecognized files (including CurseForge-only mods) remain unknown.",
            "Проверка точных SHA-1 хешей на Modrinth с учётом Minecraft и загрузчика. Отправляются только хеши, файлы не загружаются и не меняются. Неопознанные файлы (в том числе только с CurseForge) остаются неизвестными."))
        val canCheck=!game.isNullOrBlank()&&!loader.isNullOrBlank()
        ui.addButton(body,tr("Check Modrinth","Проверить Modrinth"),true){scan(true)}.isEnabled=canCheck
        if(!canCheck)ui.line(body,tr("A known Minecraft version and mod loader are required.","Нужны определённые версия Minecraft и загрузчик модов."))
        val results=updateResults?:return
        val available=results.filter{it.state==PrismModUpdates.State.UPDATE}
        reportText(tr("Checked: ${results.size}  ·  Updates: ${available.size}","Проверено: ${results.size}  ·  Доступно обновлений: ${available.size}"))
        if(results.isEmpty())ui.line(body,tr("No mod files to check.","Нет файлов модов для проверки."))
        if(available.isNotEmpty()){
            ui.addButton(body,tr("Open update page…","Открыть страницу обновления…")){
                PrismAlertDialog.Builder(requireContext()).setTitle(tr("Select an update","Выберите обновление"))
                    .setItems(available.map{it.file+" → "+it.available}.toTypedArray()){_,i->
                        val result=available[i]
                        ZHTools.openLink(requireContext(),"https://modrinth.com/mod/${result.projectId}/version/${result.versionId}")
                    }.setNegativeButton(android.R.string.cancel,null).show()
            }
        }
        val ordered=results.sortedBy{if(it.state==PrismModUpdates.State.UPDATE)0 else 1}
        reportText(ordered.joinToString("\n\n"){r->
            val status=when(r.state){
                PrismModUpdates.State.UPDATE->tr("Update available","Есть обновление")
                PrismModUpdates.State.CURRENT->tr("Current release","Актуальный релиз")
                PrismModUpdates.State.NO_NEWER_RELEASE->tr("No newer release found","Более новый релиз не найден")
                PrismModUpdates.State.NOT_FOUND->tr("Not recognized by Modrinth","Не найдено на Modrinth")
                PrismModUpdates.State.NOT_COMPATIBLE->tr("No compatible release found","Совместимый релиз не найден")
                PrismModUpdates.State.NETWORK_ERROR->tr("Service or network error","Ошибка сети или сервиса")
                PrismModUpdates.State.UNKNOWN->tr("Unknown / skipped","Неизвестно / пропущено")
                PrismModUpdates.State.LOCKED->tr("Pinned — update skipped","Закреплено — обновление пропущено")
                PrismModUpdates.State.LOCK_CHANGED->tr("Pin changed or unreadable","Закреплённый файл изменён или недоступен")
            }
            r.file+"\n"+status+listOfNotNull(r.installed,r.available).takeIf{it.isNotEmpty()}?.joinToString(" → "," · ").orEmpty()
        })
        ui.line(body,tr("No automatic installation. Published release dates determine whether an exact recognized mod has a newer release.","Автоустановки нет. Более новый релиз для точно опознанного мода определяется по дате публикации."))
    }
    private fun scan(checkUpdates:Boolean){
        if(busy)return
        busy=true;errorText=null
        val token=++generation
        render()
        worker=Thread({
            val result=runCatching{if(checkUpdates)PrismModUpdates.check(dir,game,loader,requireArguments().getString("pins")?.let{PrismPackWorkshop.readPins(File(it))}.orEmpty())else PrismModAudit.scan(dir,loader)}
            handler.post{
                if(token!=generation||!isAdded||dialog?.isShowing!=true)return@post
                busy=false
                result.onSuccess{value->
                    if(checkUpdates){
                        @Suppress("UNCHECKED_CAST")
                        updateResults=value as List<PrismModUpdates.Result>
                    }else audit=value as PrismModAudit.Report
                }.onFailure{errorText=tr("Check could not finish. Try again.","Проверка не завершилась. Попробуйте ещё раз.")}
                render()
            }
        },"PrismModAudit").apply{isDaemon=true;start()}
    }
    override fun onDestroyView(){generation++;worker?.interrupt();worker=null;busy=false;handler.removeCallbacksAndMessages(null);super.onDestroyView()}
}
