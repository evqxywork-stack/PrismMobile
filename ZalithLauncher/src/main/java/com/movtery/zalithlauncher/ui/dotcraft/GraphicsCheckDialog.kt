package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.kdt.mcgui.ProgressLayout
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.graphics.GraphicsCheck
import com.movtery.zalithlauncher.feature.graphics.GraphicsTestInstaller
import com.movtery.zalithlauncher.feature.monitor.FrameTelemetry
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionsManager
import com.movtery.zalithlauncher.task.TaskExecutors
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import java.text.DateFormat
import java.util.Date

/** Compatibility center: explicit checks, never chooses a live profile's renderer for the user. */
object GraphicsCheckDialog {
    @JvmStatic
    fun show(activity:Activity,version:Version?):AlertDialog =
        show(activity,version,{GraphicsCheck.inspect(activity.applicationContext,version)},{work->TaskExecutors.getDefault().submit(work)})

    internal fun show(activity:Activity,version:Version?,inspect:()->GraphicsCheck.Check,execute:(Runnable)->Unit):AlertDialog {
        val ui=DesktopUi(activity)
        fun tr(en:String,ru:String)=ui.tr(en,ru)
        val root=ui.col().apply{setPadding(ui.dp(7),ui.dp(4),ui.dp(7),ui.dp(5))}
        val tabs=ui.row()
        root.addView(tabs,LinearLayout.LayoutParams(-1,ui.dp(42)))
        val content=ui.col()
        val scroll=ui.scrolling(content)
        val height=(activity.resources.displayMetrics.heightPixels-ui.dp(188)).coerceIn(ui.dp(130),ui.dp(560))
        root.addView(scroll,LinearLayout.LayoutParams(-1,height))
        var tab=0
        var check:GraphicsCheck.Check?=null
        var verdict=GraphicsCheck.Verdict.UNKNOWN
        var failed=false
        var busy=false
        var generation=0
        var status:String?=null
        var action:(String)->Unit={}
        val dialog=PrismAlertDialog.Builder(activity)
            .setTitle(tr("Graphics check","Проверка графики"))
            .setView(root)
            .setNegativeButton(tr("Refresh","Проверить заново"),null)
            .setPositiveButton(tr("Close","Закрыть"),null)
            .create()
        fun render(){
            tabs.removeAllViews()
            listOf(tr("Compatibility","Совместимость"),tr("Last run","Последний запуск"),tr("Test instance","Тестовая сборка"))
                .forEachIndexed{i,label->tabs.addView(ui.tab(label,i==tab){tab=i;render();scroll.scrollTo(0,0)}.apply{
                    setPadding(ui.dp(4),0,ui.dp(4),0);textSize=12f
                },LinearLayout.LayoutParams(0,-1,1f).apply{marginEnd=ui.dp(3)})}
            content.removeAllViews()
            val found=check
            if(found==null){
                if(failed)ui.line(content,tr("Could not read compatibility data. Try again.","Не удалось прочитать данные совместимости. Повторите проверку."))
                else{
                    content.addView(ProgressBar(activity),LinearLayout.LayoutParams(ui.dp(32),ui.dp(32)).apply{gravity=Gravity.CENTER;topMargin=ui.dp(20)})
                    content.addView(ui.emptyState(tr("Checking local device and profile…","Проверка устройства и сборки…")))
                }
                return
            }
            when(tab){
                0->renderCompatibility(ui,content,found,version?.getVersionName())
                1->renderLastRun(ui,content,found,verdict,version?.getVersionName()){updated->
                    found.run?.let{GraphicsCheck.setVerdict(activity,it,updated)}
                    verdict=updated;render()
                }
                else->renderTest(ui,content,found,busy,status,action)
            }
        }
        fun refresh(){
            if(busy)return
            val request=++generation
            check=null;failed=false;verdict=GraphicsCheck.Verdict.UNKNOWN
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled=false
            render()
            execute(Runnable{
                val result=runCatching{inspect()}
                TaskExecutors.runInUIThread{
                    if(generation==request && dialog.isShowing && !activity.isDestroyed){
                        check=result.getOrNull();failed=result.isFailure
                        verdict=check?.verdict?:GraphicsCheck.Verdict.UNKNOWN
                        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled=true;render();scroll.scrollTo(0,0)
                    }
                }
            })
        }
        action={base->
            if(!busy && check?.device?.canCreateTest()==true){
                val confirm=PrismAlertDialog.Builder(activity)
                    .setTitle(tr("Create clean test instance?","Создать чистую тестовую сборку?"))
                    .setMessage(tr("Minecraft $base • Native Vulkan / System Vulkan. A new named, isolated vanilla profile is created. First launch downloads game files and Java if necessary. Your existing instance, worlds and profiles are not changed.",
                        "Minecraft $base • Native Vulkan / System Vulkan. Будет создана новая изолированная vanilla-сборка. Первый запуск скачает игру и при необходимости Java. Существующая сборка, её миры и настройки не изменяются."))
                    .setNegativeButton(android.R.string.cancel,null)
                    .setPositiveButton(tr("Create","Создать")){_,_->
                        synchronized(ProgressKeeper::class.java){
                            if(busy || ProgressKeeper.hasOngoingTasks()){
                                Toast.makeText(activity,tr("Wait for the current operation","Дождитесь окончания операции"),Toast.LENGTH_LONG).show()
                                return@setPositiveButton
                            }
                            busy=true
                            ProgressKeeper.submitProgress(ProgressLayout.INSTALL_RESOURCE,0,R.string.prism_graphics_test_preparing)
                        }
                        status=tr("Checking the official manifest…","Проверка официального манифеста…")
                        dialog.setCancelable(false);dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled=false
                        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled=false
                        render()
                        val application=activity.applicationContext
                        execute(Runnable{
                            val result=runCatching{GraphicsTestInstaller.create(application,base)}
                            try {
                                if(result.isSuccess)VersionsManager.refresh("GraphicsTestInstance")
                            } finally {
                                ProgressLayout.clearProgress(ProgressLayout.INSTALL_RESOURCE)
                            }
                            TaskExecutors.runInUIThread{
                                busy=false
                                if(dialog.isShowing && !activity.isDestroyed){
                                    dialog.setCancelable(true)
                                    dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled=true
                                    dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled=true
                                    status=result.fold(onSuccess={name->
                                        tr("Created: $name. Close this window and select it in the main list.","Создана: $name. Закройте окно и выберите её в списке сборок.")
                                    },onFailure={
                                        tr("Not created. Check connection, free storage and close Minecraft, then retry. Existing instances were not overwritten.",
                                            "Не удалось создать сборку. Проверьте интернет, свободное место, закройте Minecraft и повторите. Существующие сборки не перезаписывались.")
                                    })
                                    render()
                                }
                            }
                        })
                    }
                    .create()
                confirm.show()
            }
        }
        dialog.setOnDismissListener{generation++}
        dialog.setOnShowListener{
            PrismAlertDialog.apply(dialog)
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setOnClickListener{refresh()}
            refresh()
        }
        dialog.show()
        return dialog
    }

    private fun renderCompatibility(ui:DesktopUi,parent:LinearLayout,check:GraphicsCheck.Check,name:String?){
        fun tr(en:String,ru:String)=ui.tr(en,ru)
        val unknown=tr("Unknown / unavailable","Неизвестно / недоступно")
        val d=check.device
        val body=ui.group(parent,tr("Device capability","Возможности устройства"))
        ui.valueRow(body,tr("Device","Устройство"),d.model,fieldWidth=210)
        ui.valueRow(body,"Android","API ${d.androidApi}")
        ui.valueRow(body,"ABI",d.abi)
        ui.valueRow(body,tr("Vulkan (Android feature)","Vulkan (данные Android)"),d.vulkanVersion?.let(GraphicsCheck::versionLabel)?:unknown)
        ui.valueRow(body,tr("Hardware Vulkan 1.2+","Аппаратный Vulkan 1.2+"),if(d.vulkan12())tr("Advertised","Заявлен")else tr("Not advertised","Не заявлен"))
        ui.valueRow(body,tr("OpenGL ES (Android feature)","OpenGL ES (данные Android)"),d.advertisedGles?:unknown)
        ui.valueRow(body,tr("GLES probe","Проба GLES"),d.glesProbe?:unknown,fieldWidth=210)
        ui.line(body,tr("The small launcher GLES probe is not a Vulkan test. Hardware version flags cannot guarantee Minecraft compatibility.",
            "Небольшая проба GLES в лаунчере — не тест Vulkan. Заявленная версия API не гарантирует работающую графику Minecraft."))
        val p=check.profile
        val card=ui.group(parent,tr("Selected instance","Выбранная сборка"))
        if(p==null)ui.line(card,tr("Select an instance in the main window for its details.","Выберите сборку в главном окне, чтобы проверить её параметры."))
        else{
            val yes=tr("Yes","Да");val no=tr("No","Нет")
            fun yn(value:Boolean?)=value?.let{if(it)yes else no}?:unknown
            ui.valueRow(card,tr("Instance","Сборка"),name.orEmpty(),fieldWidth=210)
            ui.valueRow(card,"Minecraft",p.minecraft?:unknown)
            ui.valueRow(card,tr("Isolation","Изоляция"),yn(p.isolated))
            ui.valueRow(card,tr("Android bridge","Android-мост"),p.legacyOrModern?:unknown,fieldWidth=210)
            if(p.bridgeAvailable!=null){
                ui.valueRow(card,tr("Bridge packaged/supported","Мост доступен для устройства"),yn(p.bridgeAvailable))
                ui.valueRow(card,tr("Bridge installed","Мост установлен"),yn(p.bridgeInstalled))
            }
            ui.valueRow(card,tr("Java required","Требуется Java"),p.javaRequired?.toString()?:unknown)
            ui.valueRow(card,tr("Compatible Java installed","Подходящая Java установлена"),yn(p.runtimeAvailable))
            if(p.runtimeAvailable==false)ui.valueRow(card,tr("Java can be downloaded","Java можно скачать"),yn(p.runtimeInstallable))
            ui.valueRow(card,tr("Requested renderer","Выбранный рендерер"),p.renderer?:tr("Unavailable","Недоступен"),fieldWidth=210)
            ui.valueRow(card,tr("Requested driver","Выбранный драйвер"),p.driver?:unknown,fieldWidth=210)
            ui.valueRow(card,"preferredGraphicsBackend",p.optionsBackend?:tr("Not read / default","Не найден / по умолчанию"))
            ui.valueRow(card,tr("Shaderpacks present","Файлы шейдерпаков есть"),yn(p.shaderPacksPresent))
            p.plan?.let{plan->
                ui.valueRow(card,tr("Predicted API argument","Ожидаемый аргумент API"),plan.backend?:tr("Minecraft default","По умолчанию Minecraft"),fieldWidth=210)
                if(plan.fallbackToZink)ui.line(card,tr("Launcher uses Zink as the GL fallback.","Лаунчер использует Zink как запасной GL-рендерер."))
                if(plan.preferSystemDriver)ui.line(card,tr("Android system Vulkan loader is preferred by the launch policy.","Политика запуска предпочитает системный загрузчик Vulkan Android."))
            }
            ui.line(card,tr("This is a read-only prediction from saved settings. The actual run may differ; no setting is changed.",
                "Это прогноз по сохранённым параметрам. Реальный запуск может отличаться; настройки не меняются."))
        }
        val available=ui.group(parent,tr("Renderer options","Рендереры и драйверы"))
        d.renderers.ifEmpty{listOf(unknown)}.forEach{ui.line(available,it)}
        ui.rule(available)
        d.drivers.ifEmpty{listOf(unknown)}.forEach{ui.line(available,it)}
    }

    private fun renderLastRun(ui:DesktopUi,parent:LinearLayout,check:GraphicsCheck.Check,verdict:GraphicsCheck.Verdict,name:String?,changed:(GraphicsCheck.Verdict)->Unit){
        fun tr(en:String,ru:String)=ui.tr(en,ru)
        val r=check.run
        val unknown=tr("Unknown / unavailable","Неизвестно / недоступно")
        val card=ui.group(parent,tr("Local launch evidence","Признаки последнего запуска"))
        if(r==null){
            ui.line(card,tr("No matching last-run header for this instance. Start it, enter a clean world, exit the game and reopen this check. Another instance's log is never attributed here.",
                "Нет подходящего заголовка последнего запуска этой сборки. Запустите её, войдите в чистый мир, выйдите из игры и откройте проверку снова. Лог другой сборки здесь не используется."))
        }else{
            ui.valueRow(card,tr("Instance","Сборка"),name.orEmpty(),fieldWidth=210)
            ui.valueRow(card,tr("Log modified","Лог обновлён"),DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(r.modified)),fieldWidth=210)
            ui.valueRow(card,tr("Launcher renderer","Рендерер лаунчера"),r.renderer?:unknown,fieldWidth=210)
            ui.valueRow(card,tr("Vulkan loader selection","Выбор загрузчика Vulkan"),r.planDriver?:unknown,fieldWidth=210)
            ui.valueRow(card,tr("Backend launch argument","Аргумент графического API"),r.explicitApiArgument?:r.planBackend?:unknown,fieldWidth=210)
            ui.valueRow(card,tr("Java runtime","Среда Java"),r.javaRuntime?:unknown)
            ui.valueRow(card,tr("World loading marker","Признак загрузки мира"),if(r.worldLoadingSeen)tr("Found","Найден")else tr("Not found","Не найден"))
            ui.valueRow(card,tr("Java exit code","Код завершения Java"),r.javaExit?.toString()?:unknown)
            if(r.graphicsMarkers.isNotEmpty()){
                ui.title(card,tr("Graphics error markers","Признаки ошибок графики"))
                r.graphicsMarkers.forEach{ui.line(card,it)}
            }else ui.line(card,tr("No recognized graphics error in the bounded log; this does not prove success.","В ограниченной части лога знакомых ошибок графики нет; это не подтверждает успех."))
            ui.line(card,tr("The launcher route is not proof of the API that ultimately drew the world. Check the game F3 graphics backend if needed.",
                "Маршрут запуска не доказывает, через какой API игра действительно нарисовала мир. При необходимости проверьте бэкенд графики в F3."))
            val result=ui.group(parent,tr("Your observation in this run","Ваше наблюдение в этом запуске"))
            val choices=listOf(
                GraphicsCheck.Verdict.VISIBLE to tr("Blocks and terrain visible","Блоки и мир видны"),
                GraphicsCheck.Verdict.ARTIFACTS to tr("Black / missing terrain or artifacts","Чёрный экран / нет блоков / артефакты"),
                GraphicsCheck.Verdict.CRASH_OR_NO_WORLD to tr("Crash / could not enter a world","Вылет / в мир не вошёл"),
                GraphicsCheck.Verdict.UNKNOWN to tr("Unknown / not tested","Не проверял")
            )
            choices.forEach{(value,label)->ui.addButton(result,if(verdict==value)"✓ $label" else label,verdict==value){changed(value)}}
            ui.line(result,tr("Saved locally against this log. A different run requires a new observation. FPS comparisons are meaningful only after terrain is visible.",
                "Наблюдение сохраняется локально для этого лога. Для другого запуска нужна новая отметка. Сравнивать FPS имеет смысл только после подтверждения видимости мира."))
        }
        val benchmarkCard=ui.group(parent,tr("Last saved benchmark","Последний сохранённый замер FPS"))
        val benchmark=check.benchmark
        if(benchmark==null)ui.line(benchmarkCard,tr("No successful saved measurement for this instance. Enter a visible world and run the FPS benchmark in game settings.",
            "Для этой сборки нет сохранённого успешного замера. Войдите в видимый мир и запустите тест FPS в настройках игры."))
        else{
            val b=benchmark.result
            ui.valueRow(benchmarkCard,tr("Saved","Сохранён"),DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(benchmark.savedAt)),fieldWidth=210)
            ui.line(benchmarkCard,tr("Terrain was confirmed visible by the user during this previous measurement.","При этом предыдущем замере видимость мира подтверждена пользователем."))
            val source=when(b.source){
                FrameTelemetry.Source.SWAP->tr("Completed GL swaps","Завершённые GL-обмены")
                FrameTelemetry.Source.TEXTURE->tr("TextureView updates (estimate)","Обновления TextureView (оценка)")
                FrameTelemetry.Source.UNAVAILABLE->unknown
            }
            ui.valueRow(benchmarkCard,tr("Measurement source","Источник замера"),source,fieldWidth=210)
            fun fmt(n:Double)=String.format(java.util.Locale.US,"%.2f",n)
            ui.valueRow(benchmarkCard,tr("Observed FPS (60s)","Наблюдаемые FPS (60 с)"),fmt(b.observedFps))
            ui.valueRow(benchmarkCard,tr("Median / p95 interval","Медиана / p95 интервала"),"${fmt(b.medianMs)} / ${fmt(b.p95Ms)} ms")
            ui.valueRow(benchmarkCard,tr("Render size","Размер рендера"),"${b.context.renderWidth} × ${b.context.renderHeight}")
            ui.valueRow(benchmarkCard,tr("Renderer / driver","Рендерер / драйвер"),"${b.context.renderer} / ${b.context.driver}",fieldWidth=210)
            ui.valueRow(benchmarkCard,tr("Backend plan","План графического API"),b.context.backendPlan)
            ui.line(benchmarkCard,tr("Separate from the latest log above. Compare only equivalent scenes, settings and timing sources. Not actual GPU time or display refresh.",
                "Этот замер может не относиться к последнему логу выше. Сравнивайте только одинаковые сцены, настройки и источники кадров. Это не время GPU и не частота обновления экрана."))
        }
        val export=ui.group(parent,tr("Rendering report","Отчёт о графике"))
        ui.line(export,tr("The report contains selected structured fields, not complete logs, paths or account information. Review before sharing.",
            "Отчёт содержит только отдельные технические поля, без полных логов, путей и данных аккаунтов. Проверьте перед отправкой."))
        ui.addButton(export,tr("Review / copy / share report","Просмотреть / скопировать / отправить")){
            val text=GraphicsCheck.report(check,verdict)
            val view=ui.text(text,12).apply{setTextIsSelectable(true);setPadding(ui.dp(10),ui.dp(7),ui.dp(10),ui.dp(7))}
            val sc=android.widget.ScrollView(ui.context)
            sc.addView(view)
            PrismAlertDialog.Builder(ui.context).setTitle(tr("Graphics report","Отчёт о графике")).setView(sc)
                .setNegativeButton(tr("Copy","Копировать")){_,_->
                    ui.context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Prism Graphics",text))
                }.setNeutralButton(tr("Share","Поделиться")){_,_->
                    ui.context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply{
                        type="text/plain";putExtra(Intent.EXTRA_TEXT,text)
                    },tr("Graphics report","Отчёт о графике")))
                }.setPositiveButton(tr("Close","Закрыть"),null).show()
        }
    }

    private fun renderTest(ui:DesktopUi,parent:LinearLayout,check:GraphicsCheck.Check,busy:Boolean,status:String?,create:(String)->Unit){
        fun tr(en:String,ru:String)=ui.tr(en,ru)
        val device=check.device
        val card=ui.group(parent,tr("Clean Vulkan test","Чистый тест Vulkan"))
        ui.line(card,tr("Create a fresh isolated vanilla instance to investigate missing terrain, especially on newer Adreno GPUs. No existing game folder is copied or edited.",
            "Создайте отдельную чистую vanilla-сборку для проверки невидимых блоков, особенно на новых Adreno. Папки существующих сборок не копируются и не редактируются."))
        ui.valueRow(card,tr("Renderer","Рендерер"),"Native Vulkan (26.2+) / Zink fallback",fieldWidth=210)
        ui.valueRow(card,tr("Driver","Драйвер"),"System Vulkan",fieldWidth=210)
        ui.valueRow(card,tr("Graphics profile","Профиль графики"),tr("Off (manual)","Выкл. (вручную)"))
        if(device.canCreateTest()){
            GraphicsTestInstaller.versions.forEach{version->ui.addButton(card,tr("Create test: $version","Создать тест: $version"),true){create(version)}.isEnabled=!busy}
        }else ui.line(card,tr("Test unavailable: the launcher needs arm64, advertised Vulkan 1.2+, its installed Native Vulkan renderer option and System Vulkan choice. This does not mean other paths cannot work.",
            "Тест недоступен: необходимы arm64, заявленный Vulkan 1.2+, доступный рендерер Native Vulkan и вариант System Vulkan. Это не означает, что другие варианты не работают."))
        status?.let{ui.line(card,it)}
        val steps=ui.group(parent,tr("Test procedure","Как проверить"))
        ui.line(steps,tr(
            "1. Prepare a test instance, select it in the main window and launch online once to download components.\n2. Create a new disposable flat world, without mods or shaders. Look around and check that blocks and terrain really draw.\n3. Exit Minecraft. With that test instance selected, return here and mark the observed result under Last run.",
            "1. Создайте тестовую сборку, выберите её в главном окне и запустите с интернетом для установки компонентов.\n2. Создайте отдельный плоский мир без модов и шейдеров. Осмотритесь и убедитесь, что блоки и ландшафт действительно видны.\n3. Выйдите из Minecraft; оставьте эту сборку выбранной и вернитесь сюда, чтобы отметить результат во вкладке «Последний запуск»."))
        ui.line(steps,tr("Use separate results for 26.3 and 26.4.1. In 26.4 the debug options distinguish chunk loading from rendering status; disable debug overlays before measuring FPS. This is a manual compatibility test, not an automatic benchmark.",
            "Проверяйте 26.3 и 26.4.1 отдельно. В 26.4 отладка различает загрузку и отрисовку чанков; перед замером FPS выключите отладку. Это ручная проверка совместимости, не автоматический бенчмарк."))
    }
}
