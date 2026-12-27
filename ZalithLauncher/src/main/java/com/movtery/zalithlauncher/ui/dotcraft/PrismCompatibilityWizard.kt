package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Activity
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.appcompat.app.AlertDialog
import com.kdt.mcgui.ProgressLayout
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.graphics.CompatibilityAdvisor
import com.movtery.zalithlauncher.feature.graphics.CompatibilityAdvisor.GraphicsStatus
import com.movtery.zalithlauncher.feature.graphics.CompatibilityAdvisor.JavaStatus
import com.movtery.zalithlauncher.feature.graphics.CompatibilityOverrides
import com.movtery.zalithlauncher.feature.graphics.GraphicsCheck
import com.movtery.zalithlauncher.feature.unpack.OptionalRuntimeInstaller
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionsManager
import com.movtery.zalithlauncher.task.TaskExecutors
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import net.kdt.pojavlaunch.services.GameService

/** Native, local compatibility assistant. Always show evidence and request confirmation before saving. */
object PrismCompatibilityWizard {
    @JvmStatic fun show(activity:Activity,version:Version?):AlertDialog =
        show(activity,version,{CompatibilityAdvisor.inspect(activity.applicationContext,it)},{TaskExecutors.getDefault().submit(it)})

    internal fun show(activity:Activity,initial:Version?,inspect:(Version)->CompatibilityAdvisor.Advice,execute:(Runnable)->Unit):AlertDialog {
        val ui=DesktopUi(activity)
        fun tr(en:String,ru:String)=ui.tr(en,ru)
        val root=ui.col().apply{setPadding(ui.dp(7),ui.dp(5),ui.dp(7),ui.dp(5))}
        val body=ui.col()
        val scroll=ui.scrolling(body)
        root.addView(scroll,LinearLayout.LayoutParams(-1,(activity.resources.displayMetrics.heightPixels-ui.dp(160)).coerceIn(ui.dp(150),ui.dp(580))))
        val dialog=PrismAlertDialog.Builder(activity).setTitle(tr("Compatibility wizard","Мастер совместимости"))
            .setView(root).setNegativeButton(tr("Refresh","Проверить"),null).setPositiveButton(tr("Close","Закрыть"),null).create()
        var version=initial
        var advice:CompatibilityAdvisor.Advice?=null
        var generation=0
        var checking=false
        var downloading=false
        var failure=false
        var status:String?=null
        fun idle()=!GameService.isActive()&&!ProgressKeeper.hasOngoingTasks()&&!downloading
        fun rendererName(a:CompatibilityAdvisor.Advice,value:String)=a.input.compatibleRenderers[value]?:value.ifBlank{tr("Global","Общий")}
        fun javaName(value:String)=value.removePrefix(net.kdt.pojavlaunch.Tools.LAUNCHERPROFILES_RTPREFIX).ifBlank{tr("Automatic","Автовыбор")}
        fun labelOverride(a:CompatibilityAdvisor.Advice,x:CompatibilityAdvisor.Overrides):String =
            tr("Java: ","Java: ")+javaName(x.java)+"\n"+tr("Renderer: ","Рендерер: ")+rendererName(a,x.renderer)+"\n"+tr("Driver: ","Драйвер: ")+x.driver.ifBlank{tr("Global","Общий")}
        lateinit var refresh:()->Unit
        lateinit var render:()->Unit
        fun selectInstance() {
            if(downloading)return
            val instances=VersionsManager.getVersions().filter{it.isValid()}
            if(instances.isEmpty()){
                status=tr("Create a Minecraft instance first.","Сначала создайте сборку Minecraft.")
                render();return
            }
            PrismAlertDialog.Builder(activity).setTitle(tr("Choose instance","Выберите сборку"))
                .setItems(instances.map{it.getVersionName()}.toTypedArray()){_,idx->
                    version=instances[idx];status=null;refresh()
                }.setNegativeButton(android.R.string.cancel,null).show()
        }
        fun download(major:Int) {
            if(!OptionalRuntimeInstaller.canInstall(major)||!idle())return
            val size=(OptionalRuntimeInstaller.downloadSize(major)+1048575)/1048576
            PrismAlertDialog.Builder(activity).setTitle(tr("Download Java $major?","Скачать Java $major?"))
                .setMessage(tr("Download and verify the pinned Android runtime (~$size MiB). This does not change the Java selection.",
                    "Скачать и проверить закреплённую среду Android (~$size МиБ)? Выбор Java не изменится."))
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(tr("Download","Скачать")){_,_->
                    synchronized(ProgressKeeper::class.java){
                        if(!idle()||!OptionalRuntimeInstaller.canInstall(major))return@setPositiveButton
                        downloading=true
                        ProgressKeeper.submitProgress(ProgressLayout.UNPACK_RUNTIME,0,R.string.dotcraft_runtime_installing,major)
                    }
                    dialog.setCancelable(false);status=tr("Downloading and verifying…","Загрузка и проверка…");render()
                    execute(Runnable{
                        val result=try{runCatching{OptionalRuntimeInstaller.install(major)}}finally{
                            ProgressLayout.clearProgress(ProgressLayout.UNPACK_RUNTIME)
                        }
                        TaskExecutors.runInUIThread {
                            downloading=false
                            if(dialog.isShowing&&!activity.isDestroyed){
                                dialog.setCancelable(true)
                                status=if(result.isSuccess)tr("Runtime verified and installed.","Среда проверена и установлена.")
                                    else tr("Runtime not installed. Check connection and storage.","Среда не установлена. Проверьте сеть и место.")
                                refresh()
                            }
                        }
                    })
                }.show()
        }
        fun confirmApply(selected:Version,a:CompatibilityAdvisor.Advice) {
            PrismAlertDialog.Builder(activity).setTitle(tr("Apply to this instance?","Применить к этой сборке?"))
                .setMessage(selected.getVersionName()+"\n\n"+labelOverride(a,a.input.stored)+"\n\n→\n"+labelOverride(a,a.proposed)+
                    "\n\n"+tr("Only these launcher profile choices change. Game files and worlds are untouched. This is a recommended route, not a successful game test.",
                    "Изменятся только эти параметры сборки. Файлы игры и миры не затрагиваются. Это рекомендованный маршрут, а не подтверждённый тест игры."))
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(tr("Apply","Применить")){_,_->
                    if(version!==selected||!idle())return@setPositiveButton
                    status=if(CompatibilityOverrides.apply(activity,selected,a))tr("Saved. Previous selection can be restored.","Сохранено. Можно вернуть предыдущий выбор.")
                        else tr("Not applied. Check that the profile did not change and all tasks finished.","Не применено. Проверьте, что сборка не изменена и задачи завершены.")
                    refresh()
                }.show()
        }
        fun confirmRollback(selected:Version,a:CompatibilityAdvisor.Advice,history:CompatibilityOverrides.History) {
            PrismAlertDialog.Builder(activity).setTitle(tr("Restore previous choices?","Вернуть предыдущие параметры?"))
                .setMessage(labelOverride(a,history.before)).setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(tr("Restore","Вернуть")){_,_->
                    if(!idle()||version!==selected)return@setPositiveButton
                    status=if(CompatibilityOverrides.rollback(activity,selected))tr("Previous choices restored.","Предыдущие параметры восстановлены.")
                        else tr("Not restored: profile changed or is busy.","Не восстановлено: сборка изменена или занята.")
                    refresh()
                }.show()
        }
        fun button(parent:LinearLayout,label:String,primary:Boolean=false,enabled:Boolean=true,action:()->Unit){
            ui.addButton(parent,label,primary,action).apply{isEnabled=enabled;minimumHeight=ui.dp(44)}
        }
        render={
            body.removeAllViews()
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled=!checking&&!downloading
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled=!downloading
            val selected=version
            val selection=ui.group(body,tr("Instance","Сборка"))
            ui.line(selection,selected?.getVersionName()?:tr("No instance selected","Сборка не выбрана"))
            button(selection,tr("Choose instance","Выбрать сборку"),enabled=!downloading){selectInstance()}
            status?.let{ui.line(body,it)}
            val a=advice
            if(selected==null)ui.line(body,tr("Choose an installed instance to read its Minecraft metadata and runtime requirements.","Выберите установленную сборку для проверки метаданных Minecraft и требований Java."))
            else if(checking) {
                body.addView(ProgressBar(activity),LinearLayout.LayoutParams(ui.dp(30),ui.dp(30)).apply{gravity=Gravity.CENTER;topMargin=ui.dp(8)})
                ui.line(body,tr("Checking local Minecraft metadata, Java inventory and device flags…","Проверка локальных метаданных Minecraft, Java и возможностей устройства…"))
            } else if(failure||a==null)ui.line(body,tr("Could not inspect this instance. Refresh after closing Minecraft.","Не удалось проверить сборку. Закройте Minecraft и повторите."))
            else {
                val p=a.input.check.profile
                val d=a.input.check.device
                val unknown=tr("Unknown","Неизвестно")
                val device=ui.group(body,tr("Device and Minecraft","Устройство и Minecraft"))
                ui.valueRow(device,tr("Device","Устройство"),d.model,fieldWidth=210)
                ui.valueRow(device,"GPU",d.glesProbe?:unknown,fieldWidth=210)
                ui.valueRow(device,"Minecraft",p?.minecraft?:unknown)
                ui.valueRow(device,tr("Vulkan (Android)","Vulkan (Android)"),d.vulkanVersion?.let(GraphicsCheck::versionLabel)?:unknown)
                ui.valueRow(device,tr("Android bridge","Android-мост"),p?.legacyOrModern?:unknown,fieldWidth=210)
                if(p?.bridgeAvailable!=null)ui.line(device,if(p.bridgeAvailable)tr("Bridge available; first launch may download components.","Мост доступен; первый запуск может загрузить компоненты.")else tr("This APK does not have a supported bridge for the declared libraries.","В этом APK нет поддерживаемого моста для заявленных библиотек."))
                val java=ui.group(body,tr("1. Java recommendation","1. Подбор Java"))
                ui.valueRow(java,tr("Declared requirement","Требуется по метаданным"),p?.javaRequired?.let{"Java $it"}?:unknown)
                ui.valueRow(java,tr("Current selection","Текущий выбор"),javaName(a.input.stored.java),fieldWidth=210)
                a.javaTarget?.let{ui.valueRow(java,tr("Installed target","Подходящая среда"),"${it.name} · Java ${it.major}",fieldWidth=210)}
                ui.line(java,when(a.javaStatus){
                    JavaStatus.UNKNOWN->tr("Requirement or inventory could not be determined.","Не удалось определить требования или список сред.")
                    JavaStatus.AUTO_READY->tr("Automatic selection is ready.","Автоматический подбор готов.")
                    JavaStatus.EXPLICIT_READY->tr("Explicit runtime meets the declared requirement.","Выбранная среда соответствует требованию.")
                    JavaStatus.EXPLICIT_NEWER->tr("Explicit runtime is newer than required. Mods may expect the exact Java version.","Выбранная Java новее требуемой. Моды могут ожидать точную версию.")
                    JavaStatus.SWITCH_AUTO->tr("Selected runtime is not usable. Restore automatic selection.","Выбранная среда непригодна. Рекомендуется автоматический подбор.")
                    JavaStatus.DOWNLOAD->tr("Required Java is missing; a pinned download is available.","Требуемая Java отсутствует; доступна проверяемая загрузка.")
                    JavaStatus.MISSING->tr("No matching usable runtime or supported download. Install the required Java in settings.","Нет подходящей среды или доступной загрузки. Установите нужную Java в настройках.")
                })
                a.downloadMajor?.let{major->button(java,tr("Download Java $major","Скачать Java $major"),enabled=idle()&&OptionalRuntimeInstaller.canInstall(major)){download(major)}}
                val graphics=ui.group(body,tr("2. Graphics recommendation","2. Подбор графики"))
                ui.valueRow(graphics,tr("Current renderer","Текущий рендерер"),rendererName(a,a.input.effectiveRenderer),fieldWidth=210)
                ui.valueRow(graphics,tr("Current driver","Текущий драйвер"),a.input.effectiveDriver,fieldWidth=210)
                a.rendererTarget?.let{ui.valueRow(graphics,tr("Suggested renderer","Рекомендуемый рендерер"),rendererName(a,it),fieldWidth=210)}
                a.driverTarget?.let{ui.valueRow(graphics,tr("Suggested driver","Рекомендуемый драйвер"),it,fieldWidth=210)}
                ui.line(graphics,when(a.graphicsStatus){
                    GraphicsStatus.UNKNOWN->tr("Graphics metadata is unavailable.","Нет метаданных графики.")
                    GraphicsStatus.KEEP_LEGACY->tr("Keep the current available renderer for legacy Minecraft. Compatibility depends on mods and device.","Сохраните доступный рендерер старой версии. Совместимость зависит от модов и устройства.")
                    GraphicsStatus.LEGACY_ALIAS->tr("The saved renderer uses an old backend identifier. Use the same registered renderer by its current identifier.","Сохранён старый идентификатор рендерера. Выберите тот же зарегистрированный рендерер с актуальным идентификатором.")
                    GraphicsStatus.LEGACY_UNAVAILABLE->tr("Current renderer is not available. Select a compatible one manually in graphics settings.","Текущий рендерер недоступен. Выберите подходящий вручную в настройках графики.")
                    GraphicsStatus.BRIDGE_MISSING->tr("Java alone will not solve the missing modern Android graphics bridge.","Одной Java недостаточно: отсутствует современный графический Android-мост.")
                    GraphicsStatus.NATIVE_VULKAN->tr("The metadata supports a backend argument; Vulkan 1.2+ is advertised. System Vulkan avoids forcing the older bundled Turnip driver.","Метаданные поддерживают аргумент API; заявлен Vulkan 1.2+. Системный Vulkan не принуждает к устаревшему встроенному Turnip.")
                    GraphicsStatus.ZINK_OPENGL->tr("Use Vulkan Zink for OpenGL. Existing Minecraft backend preferences are not changed.","Vulkan Zink для OpenGL. Параметр API в самой игре не изменяется.")
                    GraphicsStatus.VULKAN_UNAVAILABLE->tr("Required Vulkan capability is not advertised for this route. No automatic graphics change.","Для этого маршрута не заявлена нужная поддержка Vulkan. Графика автоматически не изменяется.")
                    GraphicsStatus.NO_COMPATIBLE_ROUTE->tr("No supported renderer and system driver pair found. Inspect manually.","Не найдена подходящая пара рендерера и системного драйвера. Проверьте вручную.")
                })
                if(d.glesProbe?.let{Regex("(?i)Adreno\\D*829\\b").containsMatchIn(it)}==true)ui.line(graphics,tr("Adreno 829: prefer Android system Vulkan; bundled Mesa may not support this GPU reliably.","Adreno 829: предпочтителен системный Vulkan Android; встроенная Mesa может работать нестабильно."))
                if(p?.optionsBackend!=null)ui.valueRow(graphics,tr("Minecraft backend preference","Предпочитаемый API игры"),p.optionsBackend)
                if(p?.shaderPacksPresent==true)ui.line(graphics,tr("Shaderpacks are present; test without them in a separate clean instance.","Обнаружены шейдерпаки; сначала проверьте отдельную чистую сборку."))
                ui.line(graphics,tr("Device flags and the GLES probe do not confirm terrain rendering. Modern Vulkan/SDL routes remain experimental.","Флаги устройства и проба GLES не подтверждают отрисовку мира. Новые Vulkan/SDL-маршруты экспериментальны."))
                val apply=ui.group(body,tr("3. Confirm changes","3. Подтверждение"))
                if(a.hasChanges())ui.line(apply,labelOverride(a,a.input.stored)+"\n→\n"+labelOverride(a,a.proposed))
                else ui.line(apply,tr("No automatic changes proposed.","Нет предлагаемых изменений."))
                if(a.blocked)ui.line(apply,tr("Resolve the reported prerequisite first. Existing choices are preserved.","Сначала устраните указанную проблему. Текущие параметры сохранены."))
                button(apply,tr("Apply recommendation","Применить рекомендацию"),primary=true,enabled=a.canApply()&&idle()&&CompatibilityOverrides.canMutate(selected)){confirmApply(selected,a)}
                CompatibilityOverrides.history(activity,selected)?.let{h->
                    val restore=CompatibilityAdvisor.Overrides.from(selected)==h.after
                    if(!restore)ui.line(apply,tr("Previous recommendation was edited later; rollback will not overwrite newer changes.","После рекомендации параметры изменились. Откат не перезапишет новые изменения."))
                    button(apply,tr("Restore previous selection","Вернуть предыдущие параметры"),enabled=restore&&idle()&&CompatibilityOverrides.canMutate(selected)){confirmRollback(selected,a,h)}
                }
                button(apply,tr("Open graphics check / clean test instance","Проверка графики / чистая тестовая сборка"),enabled=idle()){
                    dialog.dismiss();GraphicsCheckDialog.show(activity,selected)
                }
                ui.line(apply,tr("Launch a new visible world before assessing compatibility or FPS. No game files are modified here.","Для оценки совместимости и FPS запустите новый видимый мир. Здесь файлы игры не изменяются."))
            }
        }
        refresh={
            if(!downloading){
                val selected=version
                val token=++generation
                checking=selected!=null;advice=null;failure=false;render()
                if(selected!=null)execute(Runnable{
                    val result=runCatching{inspect(selected)}
                    TaskExecutors.runInUIThread {
                        if(token==generation&&dialog.isShowing&&!activity.isDestroyed){
                            advice=result.getOrNull();failure=result.isFailure;checking=false;render()
                        }
                    }
                })
            }
        }
        dialog.setOnDismissListener{generation++}
        dialog.setOnShowListener{
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setOnClickListener{refresh()}
            refresh()
        }
        dialog.show()
        return dialog
    }
}
