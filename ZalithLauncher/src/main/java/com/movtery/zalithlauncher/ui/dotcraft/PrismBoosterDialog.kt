package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Activity
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import com.movtery.zalithlauncher.feature.monitor.BenchmarkRecordStore
import com.movtery.zalithlauncher.feature.monitor.FrameTelemetry
import com.movtery.zalithlauncher.feature.performance.GameBoosterProfile
import com.movtery.zalithlauncher.feature.performance.GameBoosterStore
import com.movtery.zalithlauncher.feature.performance.PerformancePreset
import com.movtery.zalithlauncher.feature.performance.SmartPerformanceAdvisor
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionsManager
import com.movtery.zalithlauncher.feature.world.WorldArchives
import com.movtery.zalithlauncher.setting.AllSettings
import net.kdt.pojavlaunch.GameResolution
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** Guided, explicitly controlled before/after experiment using actual 60-second FPS measurements. */
object PrismBoosterDialog {
    @JvmStatic fun show(activity:Activity,version:Version?,onChanged:()->Unit={}):AlertDialog =
        showInternal(activity,version,false,onChanged,{ !ProgressKeeper.hasOngoingTasks() && runCatching{WorldArchives.requireGameStopped(activity)}.isSuccess })

    /** Available after a completed benchmark in-game. Only pins measurements; profile changes require exit. */
    @JvmStatic fun showForGame(activity:Activity,version:Version):AlertDialog =
        showInternal(activity,version,true,{}, { false })

    internal fun showInternal(activity:Activity,version:Version?,inGame:Boolean,onChanged:()->Unit,
                              idle:()->Boolean,now:()->Long={System.currentTimeMillis()}):AlertDialog {
        val ui=DesktopUi(activity);fun tr(en:String,ru:String)=ui.tr(en,ru)
        if(version==null||!version.isValid())return PrismAlertDialog.Builder(activity)
            .setTitle("Game Booster")
            .setMessage(tr("Select a valid Minecraft instance first. The comparison and chosen profile are stored separately for each instance.",
                "Сначала выберите установленную сборку Minecraft. Сравнение и выбранный профиль хранятся отдельно для каждой сборки."))
            .setPositiveButton(android.R.string.ok,null).show()
        val directory=VersionsManager.getZalithVersionPath(version)
        val history=GameBoosterStore(directory)
        val benchmarks=BenchmarkRecordStore(directory)
        val body=ui.col().apply{setPadding(ui.dp(7),ui.dp(5),ui.dp(7),ui.dp(5))}
        val root=ui.col()
        root.addView(ui.scrolling(body),LinearLayout.LayoutParams(-1,(activity.resources.displayMetrics.heightPixels-ui.dp(160)).coerceIn(ui.dp(150),ui.dp(560))))
        val dialog=PrismAlertDialog.Builder(activity).setTitle("Game Booster — ${version.getVersionName()}")
            .setView(root).setPositiveButton(tr("Close","Закрыть"),null).create()
        var status=""
        fun modeName(mode:String)=when(mode){
            ""->tr("Inherit global","Общие настройки")
            "off"->tr("Off / manual","Вручную")
            "maximum"->tr("Maximum FPS","Максимальный FPS")
            "balanced"->tr("Balanced","Баланс")
            "quality"->tr("Quality","Качество")
            else->mode
        }
        fun sourceName(source:FrameTelemetry.Source)=when(source){
            FrameTelemetry.Source.SWAP->tr("Completed GL swaps","Завершённые GL-обмены")
            FrameTelemetry.Source.TEXTURE->tr("Distinct TextureView updates (estimate)","Уникальные обновления TextureView (оценка)")
            FrameTelemetry.Source.UNAVAILABLE->tr("Unavailable","Недоступно")
        }
        fun fmt(value:Double)=String.format(Locale.US,"%.1f",value)
        fun signed(value:Double)=String.format(Locale.US,"%+.1f",value)
        fun date(value:Long)=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(value))
        fun canWrite()=!inGame&&version.isValid()&&version.isIsolation()&&idle()
        fun canCapture()=version.isValid()&&version.isIsolation()&&(inGame||idle())
        fun add(parent:LinearLayout,label:String,enabled:Boolean=true,primary:Boolean=false,action:()->Unit){
            ui.addButton(parent,label,primary,action).apply{isEnabled=enabled;minimumHeight=ui.dp(48);minHeight=ui.dp(48)}
        }
        fun manualHint(parent:LinearLayout){
            ui.line(parent,tr("In the same world, wait for chunks to finish loading. Keep the same scene, camera, mods and power conditions. Turn off recording and smart dynamic FPS. Open Game settings → General → FPS benchmark (5 s warmup, 60 s measured). Exit the game before changing profiles.",
                "В том же мире дождитесь загрузки чанков. Сохраните сцену, камеру, моды и условия питания. Отключите запись и динамический FPS. Откройте настройки игры → Общие → Тест производительности FPS (5 с прогрев, 60 с замер). Для смены профиля выйдите из игры."))
        }
        fun record(parent:LinearLayout,r:BenchmarkRecordStore.Record){
            val b=r.result
            ui.valueRow(parent,tr("Measured FPS","Наблюдаемые FPS"),fmt(b.observedFps)+" FPS")
            ui.valueRow(parent,tr("Frame interval p95","Интервал p95"),fmt(b.p95Ms)+" ms")
            ui.valueRow(parent,tr("Render resolution","Разрешение рендера"),"${b.context.renderWidth} × ${b.context.renderHeight}")
            ui.valueRow(parent,tr("Profile","Профиль"),modeName(b.context.profile))
            ui.line(parent,sourceName(b.source)+" · "+date(r.savedAt)+"\n${b.context.renderer} / ${b.context.driver} / ${b.context.backendPlan}")
        }
        fun planSummary(p:SmartPerformanceAdvisor.Plan):String{
            val resolution=if(GameResolution.isCustom())tr("Exact custom resolution is preserved.","Точное кастомное разрешение сохраняется.") else tr("Render scale up to ${p.resolutionCap}%.","Масштаб рендера до ${p.resolutionCap}%.")
            return modeName(p.mode.id)+"\n"+
                tr("Java heap: ${p.heapMiB} MiB (manual changes take priority). Render: ${p.renderChunks} chunks; simulation: ${p.simulationChunks}.\n",
                    "Java: ${p.heapMiB} МиБ (ручное изменение имеет приоритет). Отрисовка: ${p.renderChunks} чанков; симуляция: ${p.simulationChunks}.\n")+
                resolution + " " + if(p.fpsLimit==260)tr("No requested FPS cap.","Без заданного лимита FPS.") else tr("Up to ${p.fpsLimit} FPS.","До ${p.fpsLimit} FPS.")
        }
        fun rejection(reason:GameBoosterStore.Reject?)=when(reason){
            null->""
            GameBoosterStore.Reject.NO_PROFILE->tr("Apply a recommended profile first.","Сначала примените профиль.")
            GameBoosterStore.Reject.NO_FRESH_RUN->tr("A new completed benchmark after applying the profile is needed.","Нужен новый завершённый тест после применения профиля.")
            GameBoosterStore.Reject.WRONG_PROFILE->tr("The latest benchmark used a different profile or an older revision. Restart the game.","Последний тест выполнен с другим профилем или старой ревизией. Перезапустите игру.")
            GameBoosterStore.Reject.TIMING_SOURCE_CHANGED->tr("Timing source changed; the runs cannot be compared.","Источник измерений изменился; результаты нельзя сравнить.")
            GameBoosterStore.Reject.GRAPHICS_PATH_CHANGED->tr("Renderer, driver or graphics backend changed or could not be identified. No delta is calculated.","Рендерер, драйвер или графический API изменился либо не определён. Разница не рассчитывается.")
            GameBoosterStore.Reject.NO_USABLE_DATA->tr("Usable frame observations unavailable.","Достоверные наблюдения кадров недоступны.")
        }
        lateinit var render:()->Unit
        fun changed(){runCatching{onChanged()};render()}
        fun confirm(title:String,message:String,action:()->Unit){
            PrismAlertDialog.Builder(activity).setTitle(title).setMessage(message)
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton(tr("Confirm","Подтвердить")){_,_->action()}.show()
        }
        render={
            body.removeAllViews()
            val session=history.read();val latest=benchmarks.read();val applied=session?.applied
            val active=applied!=null&&GameBoosterProfile.current(version)==applied.target
            ui.line(body,tr("A local experiment, not a predicted FPS gain. Use two completed measurements and confirm the same scene; no benchmark or world movement is automated.",
                "Локальный эксперимент, а не прогноз прироста FPS. Нужны два завершённых замера одной сцены; тест и движение в мире не автоматизируются."))
            if(!version.isIsolation())ui.line(body,tr("Game Booster requires an isolated game folder so shared Minecraft settings are not affected.","Game Booster работает только в изолированной сборке, чтобы не менять общие настройки Minecraft."))
            if(inGame)ui.line(body,tr("Profile changes are available only in the launcher with Minecraft closed.","Сменить профиль можно только в лаунчере после выхода из Minecraft."))
            val baseline=ui.group(body,tr("1. Baseline","1. До оптимизации"))
            if(session!=null)record(baseline,session.baseline) else {
                ui.line(baseline,tr("No pinned baseline. Run the existing FPS benchmark first, then pin its result.","Исходный замер не закреплён. Сначала выполните тест FPS, затем закрепите его результат."))
                manualHint(baseline)
            }
            if(latest!=null&&!active){
                ui.line(baseline,tr("Latest successful test: ${fmt(latest.result.observedFps)} FPS, ${date(latest.savedAt)}.","Последний успешный тест: ${fmt(latest.result.observedFps)} FPS, ${date(latest.savedAt)}."))
                add(baseline,tr("Pin latest as baseline","Закрепить последний замер"),canCapture(),session==null){
                    confirm(tr("Start a new comparison?","Начать новое сравнение?"),tr("Use this completed test as the baseline? It replaces any previous comparison, not game data. ${date(latest.savedAt)}.","Использовать завершённый тест как исходный? Прежнее сравнение будет заменено; игровые данные не меняются. ${date(latest.savedAt)}.")){
                        status=if(canCapture()&&benchmarks.read()==latest&&history.read()==session&&history.save(GameBoosterStore.Session(latest)))
                            tr("Baseline pinned.","Исходный замер закреплён.") else tr("The state changed or could not be saved.","Состояние изменилось или не удалось сохранить.")
                        render()
                    }
                }
            }
            val planGroup=ui.group(body,tr("2. Device optimization","2. Оптимизация под устройство"))
            val device=SmartPerformanceAdvisor.detect(activity)
            ui.valueRow(planGroup,tr("Device RAM","ОЗУ устройства"),"${device.ramMiB} MiB")
            ui.valueRow(planGroup,tr("Selected profile","Выбранный профиль"),modeName(GameBoosterProfile.current(version).mode))
            if(applied!=null){
                applied.target.decode()?.let{ui.line(planGroup,planSummary(it))}
                if(!active)ui.line(planGroup,tr("This experiment's profile is no longer selected. No automatic rollback or further capture is performed; pin a new baseline to start over.","Профиль эксперимента больше не выбран. Автоматического отката и следующего замера не будет; для нового сравнения закрепите исходный замер."))
            }
            if(session!=null&&!active&&applied==null){
                ui.line(planGroup,tr("Calculated from RAM and display workload. Apply only after reviewing the changes; actual FPS is measured afterward.","Подбор по ОЗУ и нагрузке экрана. Проверьте изменения перед применением; реальный FPS измеряется после запуска."))
                listOf(PerformancePreset.Mode.MAXIMUM,PerformancePreset.Mode.BALANCED,PerformancePreset.Mode.QUALITY).forEach{mode->
                    add(planGroup,modeName(mode.id),canWrite(),mode==PerformancePreset.Mode.MAXIMUM){
                        val suggested=SmartPerformanceAdvisor.suggest(SmartPerformanceAdvisor.detect(activity),mode,AllSettings.ramAllocation.value.getValue())
                        val target=GameBoosterStore.Profile(suggested.mode.id,suggested.encode())
                        val previous=GameBoosterProfile.current(version)
                        confirm(tr("Apply only to this instance?","Применить только к этой сборке?"),planSummary(suggested)+"\n\n"+
                            tr("Changes take effect on the next launch using the reversible optimization mechanism. Your worlds, mods and global launcher settings are untouched.","Изменения вступят в силу при следующем запуске через обратимый профиль оптимизации. Миры, моды и общие настройки лаунчера не меняются.")){
                            val timestamp=now()
                            val updated=session.copy(applied=GameBoosterStore.Applied(previous,target,timestamp),after=null)
                            status=if(canWrite()&&history.read()==session&&GameBoosterProfile.current(version)==previous&&history.save(updated)){
                                if(GameBoosterProfile.replace(version,previous,target))tr("Profile saved. Launch and repeat the same test.","Профиль сохранён. Запустите игру и повторите тест.")
                                else {history.save(session);tr("Profile could not be saved. No comparison was armed.","Не удалось сохранить профиль. Сравнение не запущено.")}
                            }else tr("Close Minecraft or refresh the comparison. Nothing was changed.","Закройте Minecraft или обновите сравнение. Ничего не изменено.")
                            changed()
                        }
                    }
                }
            }
            if(active&&applied!=null){
                add(planGroup,tr("Restore previous profile","Вернуть прежний профиль"),canWrite()){
                    confirm(tr("Restore profile?","Вернуть профиль?"),tr("Choose the previous profile (${modeName(applied.previous.mode)}) for next launch. Only launcher-managed graphics changes that have not been edited are restored by the existing mechanism.","Вернуть прежний профиль (${modeName(applied.previous.mode)}) при следующем запуске. Обратимый механизм восстановит только неизменённые параметры графики, записанные лаунчером.")){
                        status=if(canWrite()&&history.read()==session&&GameBoosterProfile.replace(version,applied.target,applied.previous))
                            tr("Previous profile restored. Saved comparison remains available.","Прежний профиль восстановлен. Сравнение сохранено.") else tr("Profile changed or could not be restored.","Профиль изменён или не удалось восстановить.")
                        changed()
                    }
                }
            }
            val afterGroup=ui.group(body,tr("3. Repeat and compare","3. Повторный замер и сравнение"))
            val after=session?.after
            if(session!=null&&after!=null){
                record(afterGroup,after)
                GameBoosterStore.delta(session)?.let{d->
                    ui.title(afterGroup,"${signed(d.fpsPercent)}% FPS  (${signed(d.fpsChange)} FPS)")
                    ui.valueRow(afterGroup,tr("p95 interval change","Изменение p95"),signed(d.p95Change)+" ms")
                    if(d.resolutionChanged)ui.line(afterGroup,tr("Render resolution changed by the profile; this is a workload/quality trade-off, not an equal-resolution speedup.","Разрешение рендера изменилось: это компромисс нагрузки и качества, а не ускорение при одинаковом разрешении."))
                    ui.line(afterGroup,tr("Same scene and power conditions confirmed by user. Observations are not a physical display refresh measurement. Different runs may vary.","Одна сцена и условия питания подтверждены пользователем. Это не физическая частота обновления экрана; отдельные замеры могут различаться."))
                }
            }else if(active)manualHint(afterGroup)
            if(session!=null&&active){
                val reason=GameBoosterStore.rejection(session,latest)
                if(reason!=null)ui.line(afterGroup,rejection(reason))
                add(afterGroup,tr("Compare latest completed test","Сравнить последний завершённый тест"),reason==null&&canCapture(),true){
                    if(latest==null)return@add
                    confirm(tr("Same test scene?","Та же тестовая сцена?"),tr("Confirm that both tests used the same phone, Minecraft version, world, scene, camera, mods, no recording, no dynamic FPS, and comparable power/thermal conditions. Only the chosen optimizer and its related resolution may differ.","Подтвердите один телефон, версию Minecraft, мир, сцену, камеру, моды, отсутствие записи и динамического FPS, сопоставимые питание и нагрев. Отличаться могут выбранный профиль оптимизации и связанное разрешение.")){
                        status=if(canCapture()&&history.read()==session&&benchmarks.read()==latest&&GameBoosterStore.rejection(session,latest)==null&&history.save(session.copy(after=latest)))
                            tr("Comparison saved locally.","Сравнение сохранено локально.") else tr("The latest test changed or could not be compared.","Замер изменился или сравнение недоступно.")
                        render()
                    }
                }
            }else if(after==null)ui.line(afterGroup,tr("Pin a baseline and apply a profile to begin.","Закрепите исходный тест и примените профиль."))
            if(status.isNotBlank())ui.line(body,status)
            add(body,tr("Refresh results","Обновить результаты")){render()}
        }
        render();dialog.show();return dialog
    }
}
