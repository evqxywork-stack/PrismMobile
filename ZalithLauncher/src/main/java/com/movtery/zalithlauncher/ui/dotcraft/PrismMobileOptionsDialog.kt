package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Activity
import android.app.Dialog
import android.os.Bundle
import android.os.PowerManager
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentActivity
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.mobile.PrismMobileOptions as Mobile
import com.movtery.zalithlauncher.feature.performance.PerformancePreset
import com.movtery.zalithlauncher.feature.performance.SmartPerformanceAdvisor
import com.movtery.zalithlauncher.feature.world.WorldArchives
import com.movtery.zalithlauncher.setting.AllSettings as S
import com.movtery.zalithlauncher.setting.Settings
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import kotlin.math.roundToInt

/** Practical Android controls for a Prism-style launcher; all choices correspond to actual settings. */
class PrismMobileOptionsDialog:DialogFragment(){
    companion object{
        const val TAG="PrismMobileOptions"
        @JvmStatic @JvmOverloads fun show(activity:Activity,initialPage:Int=0){
            val fm=(activity as? FragmentActivity)?.supportFragmentManager?:return
            if(!fm.isStateSaved && fm.findFragmentByTag(TAG)==null) PrismMobileOptionsDialog().apply{arguments=Bundle().apply{putInt("initial_page",initialPage)}}.show(fm,TAG)
        }
    }
    private lateinit var ui:DesktopUi
    private lateinit var body:LinearLayout
    private lateinit var scroll:ScrollView
    private lateinit var pages:PrismAuxPages
    private var status=""
    private fun tr(en:String,ru:String)=ui.tr(en,ru)
    private fun idle():Boolean = !ProgressKeeper.hasOngoingTasks() &&
        runCatching{WorldArchives.requireGameStopped(requireContext())}.isSuccess
    private fun guard():Boolean{
        if(idle())return true
        status=tr("Stop the game and active tasks before changing these settings.",
            "Закройте игру и дождитесь завершения задач перед изменением настроек.")
        if(::body.isInitialized) render()
        return false
    }
    private fun command(parent:LinearLayout,label:String,primary:Boolean=false,enabled:Boolean=true,action:()->Unit){
        ui.addButton(parent,label,primary,action).apply{
            minimumHeight=ui.dp(48);minHeight=ui.dp(48);isEnabled=enabled;contentDescription=label
        }
    }
    private fun choice(parent:LinearLayout,label:String,details:String,selected:Boolean,enabled:Boolean,action:()->Unit){
        ui.choiceRow(parent,label,details,selected,enabled,action)
        parent.getChildAt(parent.childCount-1).minimumHeight=ui.dp(48)
    }
    override fun onCreateDialog(savedInstanceState:Bundle?):Dialog{
        ui=DesktopUi(requireContext())
        body=ui.col().apply{setPadding(ui.dp(9),0,ui.dp(9),ui.dp(8))}
        scroll=ScrollView(requireContext()).apply{
            isFillViewport=false
            addView(body,FrameLayout.LayoutParams(-1,-2))
        }
        val available=requireContext().resources.displayMetrics.heightPixels-ui.dp(110)
        val holder=ui.col()
        holder.addView(scroll,LinearLayout.LayoutParams(-1,available.coerceIn(ui.dp(120),ui.dp(520))))
        pages=PrismAuxPages(ui,body,scroll,holder,listOf(tr("Display","Экран"),tr("Memory","ОЗУ"),
            tr("Power","Питание"),tr("Input","Управление"),tr("Profiles","Профили")))
        render()
        pages.select((savedInstanceState?.getInt("initial_page")?:arguments?.getInt("initial_page")?:0).coerceIn(0,4))
        return PrismAlertDialog.Builder(requireContext())
            .setTitle(tr("Mobile and power settings","Мобильные настройки и питание"))
            .setView(holder)
            .setPositiveButton(tr("Close","Закрыть"),null)
            .create()
    }

    private fun render(){
        val pos=scroll.scrollY
        pages.remember()
        body.removeAllViews()
        if(status.isNotBlank())ui.line(body,status)
        val ready=idle()
        if(!ready)ui.line(body,tr("Game or active task detected. Close it before editing.",
            "Игра или активная задача запущена. Изменения доступны после завершения."))
        pages.reset()
        val screen=ui.group(pages.page(0),tr("Display refresh rate","Частота обновления экрана"))
        val info=Mobile.displayInfo(requireActivity())
        val hz=Mobile.displayHz.getValue()
        val rates=info?.rates.orEmpty()
        ui.line(screen,tr("Reported mode: ","Текущий режим по данным Android: ")+
            (info?.current?.let{"${it.width} × ${it.height}, ${it.hz.roundToInt()} Hz"}?:tr("unknown","неизвестен")))
        val preference=if(hz==0)tr("Automatic","Автоматически")else "$hz Hz"
        ui.valueRow(screen,tr("Saved request","Сохранённый запрос"),preference)
        if(hz!=0&&hz !in rates)ui.line(screen,tr("The saved rate is not available at this resolution. System/profile selection is used.",
            "Сохранённая частота недоступна при этом разрешении. Используется выбор системы/профиля."))
        fun chooseRate(rate:Int){
            if(!guard())return
            Mobile.displayHz.put(rate).save()
            val supported=Mobile.applyDisplayMode(requireActivity())
            status=when{
                Mobile.displayHz.getValue()!=rate -> tr("Could not save setting.","Не удалось сохранить настройку.")
                rate==0 -> tr("Automatic display selection restored.","Восстановлен автоматический выбор экрана.")
                supported -> tr("Requested $rate Hz. Android decides the actual rate.","Запрошено $rate Гц. Фактическую частоту определяет Android.")
                else -> tr("Rate unavailable. Windows use system/profile selection.","Частота недоступна, действует выбор системы/профиля.")
            }
            render()
        }
        choice(screen,tr("Automatic (system / profile)","Автоматически (система / профиль)"),
            tr("No extra display-mode request","Без дополнительного запроса режима"),hz==0,ready){chooseRate(0)}
        rates.forEach{rate->
            choice(screen,"$rate "+tr("Hz","Гц"),"",hz==rate,ready){chooseRate(rate)}
        }
        ui.line(screen,tr("Only rates supported at the current physical resolution are offered. This is a window request, not an FPS guarantee.",
            "Доступны только поддерживаемые частоты при текущем физическом разрешении. Это запрос режима окна, а не гарантия FPS."))
        command(screen,tr("Refresh readings","Обновить показания")){render()}

        val memory=ui.group(pages.page(1),tr("Safe memory allocation","Безопасный подбор ОЗУ"))
        val data=Mobile.memory(requireContext())
        val recommended=data?.let(Mobile::safeHeap)
        ui.valueRow(memory,tr("Total / available now","Всего / доступно сейчас"),
            data?.let{"${it.totalMiB} / ${it.availableMiB} MiB"}?:tr("Unavailable","Недоступно"))
        val manual=S.ramAllocation.value.getValue()
        ui.valueRow(memory,tr("Saved maximum heap","Текущий лимит Java"),"$manual MiB")
        ui.valueRow(memory,tr("Conservative suggestion","Безопасный ориентир"),
            recommended?.let{"$it MiB"}?:tr("Not enough free RAM / unknown","Мало свободной ОЗУ / неизвестно"))
        val plan=PerformancePreset.selectedPlan()
        if(plan!=null)ui.line(memory,tr("A smart graphics profile is active. It can select a different heap while the original manual value is unchanged. Instance overrides may take precedence.",
            "Активен умный профиль графики: он может выбрать другой лимит, пока исходное ручное значение не менялось. Настройки сборки могут иметь приоритет."))
        ui.line(memory,tr("Based on available RAM right now, with headroom for Android and native graphics. This does not predict modpack memory demand.",
            "Расчёт по свободной ОЗУ сейчас, с запасом для Android и нативной графики. Не прогнозирует потребность модпака в памяти."))
        command(memory,tr("Apply suggested Java heap","Применить предложенный лимит Java"),true,ready&&recommended!=null){
            if(!guard())return@command
            val proposal=recommended?:return@command
            PrismAlertDialog.Builder(requireContext())
                .setTitle(tr("Set maximum Java heap to $proposal MiB?","Установить лимит Java $proposal MiB?"))
                .setMessage(tr("This changes the global maximum heap for the next launch. Per-instance settings may take priority. Actual RAM safety cannot be guaranteed once the game starts.",
                    "Изменится общий максимальный лимит для следующего запуска. Настройки сборки могут иметь приоритет. Гарантировать наличие достаточной ОЗУ после запуска невозможно."))
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(tr("Apply","Применить")){_,_->
                    if(guard()){
                        val fresh=Mobile.memory(requireContext())?.let(Mobile::safeHeap)
                        if(fresh==null||fresh<proposal)status=tr("Available memory decreased. Refresh and choose again.","Свободная память уменьшилась. Обновите показания и повторите выбор.")
                        else {
                            S.ramAllocation.value.put(proposal).save()
                            status=if(S.ramAllocation.value.getValue()==proposal) tr("Global heap saved for the next launch.","Общий лимит сохранён для следующего запуска.")
                            else tr("Could not save setting.","Не удалось сохранить настройку.")
                        }
                        render()
                    }
                }.show()
        }

        val power=ui.group(pages.page(2),tr("Battery and thermal control","Питание и нагрев"))
        ui.valueRow(power,tr("Android thermal status","Термостатус Android"),thermalLabel(Mobile.thermalStatus(requireContext())))
        ui.valueRow(power,tr("Sustained performance API","Устойчивый режим Android"),
            if(Mobile.sustainedAvailable(requireContext()))tr("Supported","Поддерживается")else tr("Unavailable","Недоступен"))
        if(plan!=null){
            val name=when(plan.mode){
                PerformancePreset.Mode.BALANCED->tr("Balanced","Баланс")
                PerformancePreset.Mode.MAXIMUM->tr("Maximum FPS","Максимальный FPS")
                PerformancePreset.Mode.QUALITY->tr("Quality","Качество")
                PerformancePreset.Mode.OFF->tr("Manual","Ручной")
            }
            ui.line(power,tr("Current global profile: ","Текущий общий профиль: ")+name+" · "+
                (if(plan.fpsLimit==260)tr("uncapped","без лимита")else "${plan.fpsLimit} FPS"))
        }
        val device=SmartPerformanceAdvisor.detect(requireContext())
        Mobile.Energy.entries.forEach{mode->
            val result=Mobile.energyChoice(device,mode,rates,manual)
            val cap=result.plan.fpsLimit
            val title=when(mode){
                Mobile.Energy.BATTERY->tr("Battery saver (up to 30 FPS)","Экономия батареи (до 30 FPS)")
                Mobile.Energy.STABLE->tr("Stable (up to 60 FPS)","Устойчивый режим (до 60 FPS)")
                Mobile.Energy.SPEED->tr("Maximum FPS","Максимальный FPS")
            }
            command(power,title,enabled=ready&&recommended!=null){
                if(!guard())return@command
                val safe=Mobile.memory(requireContext())?.let(Mobile::safeHeap)
                if(safe==null){
                    status=tr("Insufficient available memory for a preset.","Недостаточно свободной памяти для профиля.");render();return@command
                }
                val choice=result.copy(plan=result.plan.copy(heapMiB=minOf(result.plan.heapMiB,safe)))
                val message=tr("Profile for the next launch: ","Профиль для следующего запуска: ")+
                    (if(cap==260)tr("Minecraft FPS cap disabled","Ограничение FPS Minecraft снято")else tr("FPS ceiling $cap","Лимит FPS до $cap"))+"\n"+
                    tr("Requested display: ","Запрос экрана: ")+(if(choice.refresh==0)tr("automatic","автоматически")else "${choice.refresh} Hz")+"\n"+
                    tr("Suggested heap: ","Предложенный лимит Java: ")+"${choice.plan.heapMiB} MiB\n"+
                    tr("Render distance: up to ","Дальность прорисовки до ")+"${choice.plan.renderChunks}\n"+
                    tr("Render scale cap: ","Ограничение масштаба: ")+"${choice.plan.resolutionCap}%\n\n"+
                    tr("The global performance profile adjusts known game options once per instance at launch. Custom resolution and manual heap are preserved; individual instance profiles may take priority. Android may ignore sustained or display requests. No FPS or battery-life guarantee.",
                       "Общий профиль меняет известные настройки игры однократно при запуске сборки. Точное разрешение и ручной лимит Java сохраняются; индивидуальные профили сборок могут иметь приоритет. Android может не выполнить запрос частоты или устойчивого режима. Гарантий FPS или автономности нет.")
                PrismAlertDialog.Builder(requireContext()).setTitle(title).setMessage(message)
                    .setNegativeButton(android.R.string.cancel,null).setPositiveButton(tr("Apply","Применить")){_,_->
                        if(guard()){
                            val now=Mobile.memory(requireContext())?.let(Mobile::safeHeap)
                            if(now==null||now<choice.plan.heapMiB)status=tr("Available memory decreased. Try again.","Свободная память уменьшилась. Повторите выбор.")
                            else if(Mobile.applyEnergy(choice)){
                                Mobile.applyDisplayMode(requireActivity())
                                status=tr("Global power profile saved for the next launch.","Общий профиль питания сохранён для следующего запуска.")
                            }else status=tr("Could not save setting.","Не удалось сохранить настройку.")
                            render()
                        }
                    }.show()
            }
        }
        command(power,tr("Return to manual profile / system display","Вернуть ручной профиль / системный экран"),enabled=ready){
            if(!guard())return@command
            PrismAlertDialog.Builder(requireContext()).setTitle(tr("Restore manual profile?","Вернуть ручной профиль?"))
                .setMessage(tr("Disable the global smart profile and explicit display and sustained-performance requests. Existing reversible game-option changes are restored on next launch if unchanged by you. Instance overrides are not edited.",
                    "Отключить общий умный профиль, запрос частоты и устойчивого режима. Не изменённые вами параметры игры будут восстановлены при следующем запуске. Индивидуальные настройки сборок не меняются."))
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton(tr("Restore","Восстановить")){_,_->
                    if(guard()){
                        Settings.Manager.put(S.performancePreset.key,"off")
                            .put(S.performanceSmartPlan,"").put(S.sustainedPerformance,false).put(Mobile.displayHz,0).save()
                        Mobile.applyDisplayMode(requireActivity())
                        status=if(S.performancePreset.getValue()=="off"&&Mobile.displayHz.getValue()==0)tr("Manual profile restored.","Ручной профиль восстановлен.")
                        else tr("Could not save setting.","Не удалось сохранить настройку.")
                        render()
                    }
                }.show()
        }
        val adaptive=Mobile.adaptivePrefs(requireContext())
        power.addView(CheckBox(requireContext()).apply{
            text=tr("Adaptive resolution on warm devices (experimental OpenGL)",
                "Снижать разрешение при нагреве (OpenGL, экспериментально)")
            setTextColor(DesktopUi.TEXT);textSize=13f;minimumHeight=ui.dp(48);minHeight=ui.dp(48)
            buttonDrawable=requireContext().getDrawable(R.drawable.dc_qt_check);buttonTintList=null
            isEnabled=ready;isChecked=adaptive.getBoolean("enabled",false)
            setOnCheckedChangeListener{_,checked->
                if(guard()){
                    status=if(adaptive.edit().putBoolean("enabled",checked).commit())tr("Adaptive preference saved for the next game.","Настройка адаптации сохранена для следующей игры.")
                    else tr("Could not save setting.","Не удалось сохранить настройку.")
                    render()
                }
            }
        },LinearLayout.LayoutParams(-1,-2))
        ui.line(power,tr("Uses the existing OpenGL adaptive FPS controller with Android thermal signals and measured swaps. It reduces render workload, not system CPU clocks. Native Vulkan and recording are excluded.",
            "Использует существующий умный FPS-контроллер OpenGL, термостатус Android и измеренные кадры. Снижает нагрузку рендера, а не частоты процессора. Нативный Vulkan и запись исключены."))

        val input=ui.group(pages.page(3),tr("Advanced sensitivity","Расширенная чувствительность"))
        ui.line(input,tr("Axis multipliers affect touch-camera, captured relative mouse and virtual pointer motion. Physical absolute pointer input is unchanged.",
            "Множители осей действуют на сенсорную камеру, захваченную мышь и виртуальный указатель. Абсолютное позиционирование не меняется."))
        if(ready){
            ui.slider(input,tr("Pointer / camera X","Указатель / камера X"),Mobile.pointerX,25,200,5,"%")
            ui.slider(input,tr("Pointer / camera Y","Указатель / камера Y"),Mobile.pointerY,25,200,5,"%")
            ui.slider(input,tr("Gyro X","Гироскоп X"),Mobile.gyroX,25,200,5,"%")
            ui.slider(input,tr("Gyro Y","Гироскоп Y"),Mobile.gyroY,25,200,5,"%")
            ui.slider(input,tr("Gyro jitter threshold","Порог мелких движений гироскопа"),Mobile.gyroDeadzone,25,300,5,"%")
            ui.slider(input,tr("Gyro sensor sample interval","Интервал опроса гироскопа"),S.gyroSampleRate,5,50,1," ms")
            ui.slider(input,tr("Gamepad dead-zone scale","Масштаб мёртвой зоны геймпада"),S.deadZoneScale,25,200,5,"%")
            command(input,tr("Reset axis tuning","Сбросить настройку осей")){if(guard()){Mobile.resetAxes();render()}}
        }
        ui.line(input,tr("Axis defaults are 100%. Larger gyro threshold filters small motion more aggressively; this is not sensor calibration.",
            "Исходное значение осей — 100%. Больший порог сильнее отсекает мелкие движения; это не калибровка датчика."))

        val transfer=ui.group(pages.page(4),tr("Portable preferences","Переносимые настройки"))
        ui.line(transfer,tr("Export or import only approved control, interface and monitor preferences as JSON using the existing file picker. Accounts, worlds, API keys, Java heap, refresh rate and renderer are not included.",
            "Экспортируйте или импортируйте только разрешённые настройки управления, интерфейса и монитора в JSON через системный выбор файлов. Аккаунты, миры, API-ключи, лимит Java, частота экрана и рендерер исключены."))
        command(transfer,tr("Import / export settings profile","Импорт / экспорт профиля настроек"),enabled=ready){if(guard())PortableTransferDialog.show(this,null)}
        if(!ui.modern)scroll.post{scroll.scrollTo(0,pos)}
    }

    private fun thermalLabel(code:Int?)=when(code){
        PowerManager.THERMAL_STATUS_NONE->tr("Normal","Норма")
        PowerManager.THERMAL_STATUS_LIGHT->tr("Light","Лёгкий нагрев")
        PowerManager.THERMAL_STATUS_MODERATE->tr("Moderate","Средний нагрев")
        PowerManager.THERMAL_STATUS_SEVERE->tr("Severe","Сильный нагрев")
        PowerManager.THERMAL_STATUS_CRITICAL,PowerManager.THERMAL_STATUS_EMERGENCY,PowerManager.THERMAL_STATUS_SHUTDOWN->tr("Critical or higher","Критический или выше")
        else->tr("Unknown / unavailable","Неизвестен / недоступен")
    }
}
