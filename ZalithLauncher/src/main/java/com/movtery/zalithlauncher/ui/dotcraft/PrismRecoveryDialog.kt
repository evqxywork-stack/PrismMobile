package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Activity
import android.text.format.Formatter
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.kdt.mcgui.ProgressLayout
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.diagnostics.PrismRecovery
import com.movtery.zalithlauncher.feature.diagnostics.PrismRecovery.Status
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionsManager
import com.movtery.zalithlauncher.task.TaskExecutors
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper

/** Diagnostics, verified file repair and an isolated no-mod/no-world test. */
object PrismRecoveryDialog {
    private const val KEY="prism-recovery"
    @JvmStatic fun show(activity:Activity,version:Version?):AlertDialog =
        show(activity,version?:VersionsManager.getCurrentVersion(),
            { task->TaskExecutors.getDefault().submit(task) },
            {v,progress->PrismRecovery.scan(activity.applicationContext,v,progress)},
            {r,progress->PrismRecovery.repair(activity.applicationContext,r,progress)},
            {v->PrismRecovery.createClean(activity.applicationContext,v)},
            {VersionsManager.refresh("PrismRecovery")})

    internal fun show(activity:Activity,version:Version?,execute:(Runnable)->Unit,
                      scan:(Version,(Int,Int)->Unit)->PrismRecovery.Report,
                      repair:(PrismRecovery.Report,(Int,Int)->Unit)->PrismRecovery.RepairResult,
                      clean:(Version)->String,refresh:()->Unit):AlertDialog {
        val ui=DesktopUi(activity);val tr=ui::tr
        val body=ui.col().apply{setPadding(ui.dp(10),ui.dp(4),ui.dp(10),ui.dp(8))}
        val scroll=ui.scrolling(body)
        val height=(activity.resources.displayMetrics.heightPixels-ui.dp(135)).coerceIn(ui.dp(130),ui.dp(530))
        val host=ui.col().apply{addView(scroll,LinearLayout.LayoutParams(-1,height))}
        val pages=PrismAuxPages(ui,body,scroll,host,listOf(tr("Files","Файлы"),tr("Clean launch","Чистый запуск"),tr("Logs","Логи")))
        val dialog=PrismAlertDialog.Builder(activity).setTitle(tr("Recovery center","Центр восстановления"))
            .setView(host).setPositiveButton(tr("Close","Закрыть"),null).create()
        var report:PrismRecovery.Report?=null
        var busy=false
        var status:String?=null
        var progressLabel:android.widget.TextView?=null
        var bar:ProgressBar?=null
        var generation=0
        fun updateProgress(done:Int,total:Int) {
            val request=generation
            TaskExecutors.runInUIThread{
                if(dialog.isShowing&&busy&&generation==request){
                    progressLabel?.text=tr("Files: $done / $total","Файлы: $done / $total")
                    bar?.isIndeterminate=total<=0
                    if(total>0){bar?.max=total;bar?.progress=done.coerceIn(0,total)}
                }
            }
        }
        lateinit var render:()->Unit
        fun <T> work(description:String, action:()->T, completed:(T)->Unit) {
            synchronized(ProgressKeeper::class.java){
                if(busy||ProgressKeeper.hasOngoingTasks()){
                    Toast.makeText(activity,tr("Wait for the current operation","Дождитесь окончания операции"),Toast.LENGTH_LONG).show()
                    return
                }
                busy=true
                ProgressKeeper.submitProgress(KEY,0,R.string.newdl_starting)
            }
            generation++;val request=generation;status=description
            dialog.setCancelable(false);dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled=false
            try{
                render()
                execute(Runnable{
                    val result=try{runCatching(action)}finally{ProgressLayout.clearProgress(KEY)}
                    TaskExecutors.runInUIThread{
                        // Successful clean-profile work refreshes the instance list from its worker,
                        // even when the dialog was rotated or dismissed before completion.
                        if(!dialog.isShowing||activity.isDestroyed||generation!=request)return@runInUIThread
                        busy=false;dialog.setCancelable(true);dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled=true
                        result.onSuccess(completed).onFailure{
                            status=tr("Operation failed: ","Не удалось выполнить операцию: ")+it.message.orEmpty().take(350)
                        }
                        render()
                    }
                })
            }catch(e:Exception){
                // If scheduling failed, the dialog must not leave the launcher permanently busy.
                ProgressLayout.clearProgress(KEY)
                busy=false;dialog.setCancelable(true);dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled=true
                status=tr("Operation failed: ","Не удалось выполнить операцию: ")+e.message.orEmpty().take(350)
                render()
            }
        }
        fun confirm(title:String,message:String,positive:String,action:()->Unit){
            PrismAlertDialog.Builder(activity).setTitle(title).setMessage(message)
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(positive){_,_->action()}.show()
        }
        render={
            pages.remember()
            body.removeAllViews()
            if(ui.modern){
                ui.line(body,tr("Selected instance: ","Выбранная сборка: ")+(version?.getVersionName()?:tr("None","Нет")))
                ui.line(body,tr("Close Minecraft before checking or restoring.","Закройте Minecraft перед проверкой и восстановлением."))
                status?.let{ui.line(body,it)}
            }
            pages.reset()
            pages.setNavigationEnabled(!busy)
            val info=ui.group(pages.page(2),tr("Selected instance","Выбранная сборка"))
            ui.line(info,version?.getVersionName()?:tr("No instance selected","Сборка не выбрана"))
            ui.addButton(info,tr("Analyze local crash logs","Анализ локальных логов")){CrashDiagnosticsDialog.show(activity,version?.getGameDir())}.isEnabled=!busy
            ui.line(info,tr("Close Minecraft before checking or restoring. Analysis is local; official download requests contain no logs or worlds.",
                "Закройте Minecraft перед проверкой и восстановлением. Анализ локальный; в запросах загрузки нет логов или миров."))
            val repairBox=ui.group(pages.page(0),tr("File integrity","Целостность файлов"))
            ui.line(repairBox,tr("Compares files to official Mojang metadata and SHA-1. Downloads the trusted version manifest and asset index, not the entire game.",
                "Сравнение файлов с официальными метаданными Mojang и SHA-1. Загружаются манифест версии и индекс ресурсов, а не вся игра."))
            val scanAction=ui.addButton(repairBox,tr("Verify official files","Проверить официальные файлы"),true){
                report=null
                work(tr("Reading official manifest…","Чтение официального манифеста…"),{scan(requireNotNull(version),::updateProgress)}){ result->
                    report=result;status=tr("Verification complete","Проверка завершена")
                }
            }.apply{isEnabled=!busy&&version!=null}
            if(ui.modern){val lp=scanAction.layoutParams;repairBox.removeView(scanAction);repairBox.addView(scanAction,0,lp)}
            report?.let{result->
                ui.valueRow(repairBox,"Minecraft",result.official.id)
                ui.valueRow(repairBox,tr("Verified","Проверено исправных"),result.findings.count{it.status==Status.OK}.toString())
                ui.valueRow(repairBox,tr("Missing","Отсутствуют"),result.findings.count{it.status==Status.MISSING}.toString())
                ui.valueRow(repairBox,tr("Damaged","Повреждены"),result.findings.count{it.status==Status.DAMAGED}.toString())
                ui.valueRow(repairBox,tr("Skipped / unsupported","Не проверялись"),result.skipped.toString())
                val unread=result.findings.count{it.status==Status.UNSAFE||it.status==Status.UNREADABLE}
                ui.valueRow(repairBox,tr("Unsafe or unreadable","Недоступны / небезопасны"),unread.toString())
                if(!result.vanillaClientIncluded)ui.line(repairBox,tr("Custom or modded client JAR/JSON excluded; only official shared file references checked.",
                    "Клиентский JAR/JSON модифицированной сборки не проверялся; проверены только официальные общие файлы."))
                val problems=result.findings.filter{it.status!=Status.OK}
                problems.take(8).forEach{f->
                    val label=when(f.status){
                        Status.MISSING->tr("Missing","Отсутствует")
                        Status.DAMAGED->tr("Damaged","Повреждён")
                        Status.UNSAFE->tr("Unsafe path","Небезопасный путь")
                        Status.UNREADABLE->tr("Unreadable","Не читается")
                        Status.OK->tr("OK","Исправен")
                    }
                    ui.line(repairBox,"$label · ${f.reference.relative}")
                }
                if(problems.size>8)ui.line(repairBox,tr("… and ${problems.size-8} more","… и ещё ${problems.size-8}"))
                ui.line(repairBox,tr("This is not a full mod or launcher health check. Unknown files, patched Android libraries, mods, worlds and configurations are not touched.",
                    "Это не полная проверка модов и лаунчера. Неизвестные файлы, адаптированные библиотеки Android, моды, миры и настройки не изменяются."))
                if(result.repairable.isNotEmpty()){
                    val count=result.repairable.size;val size=Formatter.formatFileSize(activity,result.repairBytes)
                    ui.addButton(repairBox,tr("Restore $count confirmed files","Восстановить подтверждённые файлы ($count)"),true){
                        confirm(tr("Restore verified file references?","Восстановить проверенные файлы?"),
                            tr("Download $count missing or damaged files ($size). Existing files are replaced only by content with the official expected hash and size. Shared libraries and assets can belong to other instances. Worlds, mods and settings remain unchanged.",
                               "Скачать $count отсутствующих или повреждённых файлов ($size). Замена только после проверки официального хеша и размера. Общие библиотеки и ресурсы могут использоваться другими сборками. Миры, моды и настройки не изменятся."),
                            tr("Download and restore","Скачать и восстановить")){
                            work(tr("Restoring verified files…","Восстановление проверенных файлов…"),{repair(result,::updateProgress)}){out->
                                // Always invalidate the report after a write; a new scan is needed to verify current state.
                                status=tr("Restored: ${out.restored}; already good: ${out.alreadyGood}; failed: ${out.failures}. Recheck to confirm.",
                                    "Восстановлено: ${out.restored}; уже исправны: ${out.alreadyGood}; ошибки: ${out.failures}. Перепроверьте файлы.") +
                                    (out.firstFailure?.let{"\n"+it}?: "")
                                report=null
                            }
                        }
                    }.isEnabled=!busy
                }else ui.line(repairBox,tr("No confirmed repairable files in this scan. This does not prove that the game is healthy.",
                    "Нет подтверждённых файлов для восстановления. Это не доказывает исправность игры."))
            }
            val safe=ui.group(pages.page(1),tr("Safe launch test","Безопасный тест запуска"))
            ui.line(safe,tr("Create a new isolated vanilla instance of the same official Minecraft version. No mods, shaders, game options or worlds are copied. Global launcher defaults still apply. Launch it yourself and use a disposable new world to compare the result.",
                "Создайте отдельную изолированную vanilla-сборку той же официальной версии Minecraft. Моды, шейдеры, игровые настройки и миры не копируются. Действуют общие настройки лаунчера. Запустите её сами и создайте новый тестовый мир для сравнения."))
            val cleanAction=ui.addButton(safe,tr("Create clean recovery instance","Создать чистую сборку"),true){
                confirm(tr("Create isolated recovery instance?","Создать отдельную чистую сборку?"),
                    tr("The existing instance is unchanged. The new instance uses official verified version metadata, no copied user files and the normal download / launch route.",
                       "Исходная сборка не изменится. Новая сборка использует официальные проверенные метаданные, без копирования пользовательских файлов, и обычный запуск с загрузкой."),
                    tr("Create","Создать")){
                    work(tr("Preparing clean instance…","Подготовка чистой сборки…"),{
                        val name=clean(requireNotNull(version));refresh();name
                    }){name->status=tr("Created: $name. Select it in the main window and start Minecraft. Recovery is not a guarantee of fixing the crash.",
                        "Создана: $name. Выберите её в главном окне и запустите Minecraft. Это не гарантирует исправление вылета.")}
                }
            }.apply{isEnabled=!busy&&version!=null}
            if(ui.modern){val lp=cleanAction.layoutParams;safe.removeView(cleanAction);safe.addView(cleanAction,0,lp)}
            if(!ui.modern)status?.let{ui.line(body,it)}
            if(busy){
                progressLabel=ui.text("",13,DesktopUi.MUTED).apply{gravity=Gravity.CENTER}
                if(ui.modern)body.addView(progressLabel,0,LinearLayout.LayoutParams(-1,-2))
                else body.addView(progressLabel,LinearLayout.LayoutParams(-1,-2))
                bar=ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal).apply{isIndeterminate=true}
                if(ui.modern)body.addView(bar,1,LinearLayout.LayoutParams(-1,ui.dp(12)))
                else body.addView(bar,LinearLayout.LayoutParams(-1,ui.dp(12)))
            }else{progressLabel=null;bar=null}
        }
        dialog.setOnShowListener{PrismAlertDialog.apply(dialog);render()}
        dialog.setOnDismissListener{generation++}
        dialog.show()
        return dialog
    }
}
