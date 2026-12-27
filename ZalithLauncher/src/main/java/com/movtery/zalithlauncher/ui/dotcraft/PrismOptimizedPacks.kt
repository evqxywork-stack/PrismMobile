package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.movtery.zalithlauncher.feature.download.platform.modrinth.ModrinthHelper
import com.movtery.zalithlauncher.feature.download.platform.modrinth.OptimizedPackCatalog as Catalog
import com.movtery.zalithlauncher.feature.version.VersionsManager
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import net.kdt.pojavlaunch.services.GameService

/** Native, touch-friendly catalog: search real Modrinth projects, resolve an exact release, install new instance. */
object PrismOptimizedPacks {
    @JvmStatic fun show(activity:Activity){
        val ui=DesktopUi(activity)
        fun tr(en:String,ru:String)=ui.tr(en,ru)
        val root=ui.col().apply{setPadding(ui.dp(10),ui.dp(4),ui.dp(10),ui.dp(5))}
        val toolbar=ui.group(root,tr("Minecraft and goal","Minecraft и режим"))
        val version=ui.button(tr("Reading versions…","Чтение версий…")){}
        val preferred=runCatching{VersionsManager.getCurrentVersion()?.getVersionInfo()?.minecraftVersion}.getOrNull()
        var game:String?=null
        var games=emptyList<String>()
        var mode=Catalog.Mode.PERFORMANCE
        var busy=false
        var generation=0
        ui.settingRow(toolbar,"Minecraft",version,140)
        val modes=ui.row()
        lateinit var performance:android.widget.Button
        lateinit var quality:android.widget.Button
        fun modeLabel(){
            performance.background=ui.tabBox(mode==Catalog.Mode.PERFORMANCE)
            quality.background=ui.tabBox(mode==Catalog.Mode.QUALITY)
        }
        performance=ui.button(tr("More FPS","Больше FPS")){mode=Catalog.Mode.PERFORMANCE;modeLabel()}
        quality=ui.button(tr("Visual quality","Качество графики")){mode=Catalog.Mode.QUALITY;modeLabel()}
        modes.addView(performance,LinearLayout.LayoutParams(0,ui.dp(44),1f).apply{marginEnd=ui.dp(2)})
        modes.addView(quality,LinearLayout.LayoutParams(0,ui.dp(44),1f))
        toolbar.addView(modes)
        modeLabel()
        ui.line(toolbar,tr("Live Modrinth optimization search. Compatibility is publisher-declared; Android rendering and FPS are not guaranteed.",
            "Живой поиск оптимизированных сборок Modrinth. Совместимость заявлена авторами; FPS и работа графики на Android не гарантированы."))
        val search=ui.addButton(toolbar,tr("Find builds","Найти сборки"),true){}
        val body=ui.col().apply{setPadding(ui.dp(5),ui.dp(5),ui.dp(5),ui.dp(5))}
        val scroll=ui.scrolling(body).apply{isFillViewport=true;background=ui.box(DesktopUi.TABLE,DesktopUi.EDGE)}
        root.addView(scroll,LinearLayout.LayoutParams(-1,ui.dp(240)))
        val dialog=PrismAlertDialog.Builder(activity)
            .setTitle(tr("Ready-to-play builds · Modrinth","Готовые сборки · Modrinth"))
            .setView(ui.scrolling(root)).setNegativeButton(tr("Close","Закрыть"),null).create()
        val handler=Handler(Looper.getMainLooper())
        fun renderMessage(message:String){
            body.removeAllViews()
            body.addView(ui.emptyState(message))
        }
        fun controls(enabled:Boolean){
            version.isEnabled=enabled&&games.isNotEmpty()
            performance.isEnabled=enabled;quality.isEnabled=enabled;search.isEnabled=enabled
        }
        fun <T> task(message:String,operation:()->T,done:(T)->Unit){
            if(busy)return
            busy=true;val token=++generation
            controls(false);renderMessage(message)
            body.addView(ProgressBar(activity).apply{isIndeterminate=true},LinearLayout.LayoutParams(ui.dp(28),ui.dp(28)).apply{gravity=Gravity.CENTER})
            Thread{
                val result=runCatching(operation)
                handler.post{
                    if(token!=generation||!dialog.isShowing||activity.isFinishing||activity.isDestroyed)return@post
                    busy=false;controls(true)
                    result.onSuccess(done).onFailure{
                        renderMessage(tr("Request failed. Check your connection and try again.","Запрос не выполнен. Проверьте подключение и повторите."))
                    }
                }
            }.apply{name="Prism optimized pack catalog";start()}
        }
        fun updateVersion(){version.text=(game?:tr("Select game","Выбрать версию"))+" ▾"}
        fun projectDetails(project:Catalog.Project,selectedGame:String){
            task(tr("Checking stable releases…","Проверка стабильных релизов…"),{Catalog.releases(Catalog.api(),project,selectedGame)}){releases->
                renderMessage(tr("Choose Find builds to browse other projects.","Чтобы найти другие проекты, нажмите «Найти сборки»."))
                if(releases.isEmpty()){
                    renderMessage(tr("No verified release for $selectedGame. Choose another project or game version.",
                        "Нет подходящего проверяемого релиза для $selectedGame. Выберите другую сборку или версию игры."));return@task
                }
                val panel=ui.col().apply{setPadding(ui.dp(10),ui.dp(5),ui.dp(10),ui.dp(6))}
                ui.line(panel,project.info.title+" · "+selectedGame)
                ui.line(panel,project.info.description)
                ui.line(panel,tr("Release metadata and integrity hashes are provided by Modrinth. Test in-game; shader packs may be incompatible with your GPU.",
                    "Метаданные релиза и контрольные суммы предоставлены Modrinth. Проверьте в игре: шейдеры могут не работать на вашем GPU."))
                val choice=ui.group(panel,tr("Release","Релиз"))
                var selected=releases.first()
                fun draw(){
                    choice.removeAllViews()
                    releases.forEach{item->
                        ui.choiceRow(choice,item.title,item.loaders.sorted().joinToString(" / ")+" · "+
                            Formatter.formatShortFileSize(activity,item.bytes),selected.versionId==item.versionId){
                            selected=item;draw()
                        }
                    }
                }
                draw()
                val details=PrismAlertDialog.Builder(activity).setTitle(tr("Choose stable release","Выберите стабильный релиз"))
                    .setView(ui.scrolling(panel)).setNegativeButton(android.R.string.cancel,null)
                    .setPositiveButton(tr("Install","Установить"),null).create()
                details.setOnShowListener{
                    details.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
                        if(ProgressKeeper.hasOngoingTasks()||GameService.isActive()){
                            Toast.makeText(activity,tr("Finish active tasks and close Minecraft first.","Завершите активные задачи и закройте Minecraft."),Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }
                        details.dismiss();dialog.dismiss()
                        // Reuse the actual install dialog, progress task, loader path and world protection.
                        ModrinthHelper().install(activity,project.info,selected){ProgressKeeper.hasOngoingTasks()||GameService.isActive()}
                    }
                }
                details.show()
            }
        }
        fun find(){
            val selected=game?:return
            val chosenMode=mode
            task(tr("Searching Modrinth…","Поиск на Modrinth…"),{Catalog.search(Catalog.api(),selected,chosenMode)}){projects->
                body.removeAllViews()
                ui.line(body,tr("Minecraft $selected · ${projects.size} results","Minecraft $selected · найдено: ${projects.size}"))
                if(projects.isEmpty()){body.addView(ui.emptyState(tr("No matching projects. Try another version or mode.","Нет результатов. Выберите другую версию или режим.")));return@task}
                projects.forEach{project->
                    val info=project.info
                    if(ui.modern){
                        body.addView(PrismResourceRow(activity).apply{
                            bind(info,info.title,false){projectDetails(project,selected)}
                        },LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=ui.dp(5)})
                        return@forEach
                    }
                    val row=ui.col().apply{setPadding(ui.dp(8),ui.dp(6),ui.dp(8),ui.dp(6));minimumHeight=ui.dp(48)
                        background=ui.clickBox(DesktopUi.TABLE,DesktopUi.EDGE);isFocusable=true;isClickable=true
                        contentDescription=info.title;setOnClickListener{projectDetails(project,selected)}}
                    row.addView(ui.text(info.title,14,DesktopUi.TEXT,true))
                    val by=info.author?.firstOrNull().orEmpty()
                    row.addView(ui.text("$by · "+tr("${info.downloadCount} downloads","${info.downloadCount} загрузок"),12,DesktopUi.MUTED))
                    row.addView(ui.text(info.description,12).apply{maxLines=3;ellipsize=android.text.TextUtils.TruncateAt.END})
                    row.addView(ui.text(tr("Select release ›","Выбрать релиз ›"),12,DesktopUi.BLUE))
                    body.addView(row,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=ui.dp(2)})
                }
            }
        }
        version.setOnClickListener{
            if(games.isEmpty())return@setOnClickListener
            PrismAlertDialog.Builder(activity).setTitle(tr("Minecraft release","Версия Minecraft"))
                .setSingleChoiceItems(games.toTypedArray(),games.indexOf(game)){d,i->
                    game=games[i];updateVersion();d.dismiss();find()
                }.setNegativeButton(android.R.string.cancel,null).show()
        }
        performance.setOnClickListener{mode=Catalog.Mode.PERFORMANCE;modeLabel();find()}
        quality.setOnClickListener{mode=Catalog.Mode.QUALITY;modeLabel();find()}
        search.setOnClickListener{if(game!=null)find()else if(!busy)run{
            task(tr("Reading Minecraft versions…","Чтение списка версий Minecraft…"),{Catalog.gameVersions()}){list->
                games=list;game=preferred?.takeIf{it in games}?:("1.21.1".takeIf{it in games})?:games.firstOrNull();updateVersion();controls(true)
                if(game!=null)find()else renderMessage(tr("No release versions.","Нет релизных версий."))
            }
        }}
        dialog.setOnDismissListener{generation++}
        dialog.show()
        task(tr("Reading Minecraft versions…","Чтение списка версий Minecraft…"),{Catalog.gameVersions()}){list->
            games=list;game=preferred?.takeIf{it in games}?:("1.21.1".takeIf{it in games})?:games.firstOrNull();updateVersion();controls(true)
            if(game!=null)find()else renderMessage(tr("No release versions.","Нет релизных версий."))
        }
        // Retry is re-enabled by the worker when the request completes.
    }
}
