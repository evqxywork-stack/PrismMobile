package com.movtery.zalithlauncher.ui.dotcraft

import android.widget.LinearLayout
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.performance.PerformancePreset
import com.movtery.zalithlauncher.feature.performance.SmartPerformanceAdvisor
import com.movtery.zalithlauncher.setting.AllSettings

/** Explicit smart profile chooser. Suggestions are previewed before being applied. */
object PerformancePresetControl {
    private fun name(ui:DesktopUi,mode:PerformancePreset.Mode)=when(mode){
        PerformancePreset.Mode.OFF->ui.tr("Off / manual","Выкл. / вручную")
        PerformancePreset.Mode.BALANCED->ui.tr("Balanced","Баланс")
        PerformancePreset.Mode.MAXIMUM->ui.tr("Maximum FPS","Максимальный FPS")
        PerformancePreset.Mode.QUALITY->ui.tr("Quality","Качество")
    }
    private fun summary(ui:DesktopUi,plan:SmartPerformanceAdvisor.Plan):String {
        val chunks=if(plan.mode==PerformancePreset.Mode.QUALITY)ui.tr("target","цель")else ui.tr("up to","до")
        val scale=if(net.kdt.pojavlaunch.GameResolution.isCustom()){
            "${AllSettings.customResolutionWidth.getValue()} × ${AllSettings.customResolutionHeight.getValue()} · "+ui.tr("custom preserved","своё сохраняется")
        }else "${ui.tr("scale","масштаб")} ${ui.tr("up to","до")} ${plan.resolutionCap}%"
        val fps=if(plan.fpsLimit==260)ui.tr("no FPS limit","без лимита FPS")else ui.tr("up to ${plan.fpsLimit} FPS","до ${plan.fpsLimit} FPS")
        return "${plan.heapMiB} MiB RAM · ${ui.tr("render","отрисовка")} $chunks ${plan.renderChunks} · ${ui.tr("simulation","симуляция")} $chunks ${plan.simulationChunks}\n$scale · $fps"
    }
    fun add(ui:DesktopUi,parent:LinearLayout,onChanged:()->Unit){
        val selected=PerformancePreset.selected()
        val device=SmartPerformanceAdvisor.detect(ui.context)
        val current=PerformancePreset.selectedPlan()
        val manualHeap=AllSettings.ramAllocation.value.getValue()
        val button=ui.addButton(parent,ui.tr("Smart optimization","Умная оптимизация")+"  ·  "+name(ui,selected)+" ▾"){}
        button.contentDescription="Performance preset"
        ui.line(parent,ui.tr("Device: ${device.ramMiB} MiB RAM · recommendations use memory and screen workload, not a GPU benchmark.",
            "Устройство: ${device.ramMiB} MiB ОЗУ · рекомендации учитывают память и нагрузку экрана, без теста ГП."))
        current?.let{
            val heap=SmartPerformanceAdvisor.effectiveHeap(it,manualHeap)
            ui.line(parent,ui.tr("Active profile: ","Активный профиль: ")+summary(ui,it.copy(heapMiB=heap)))
            if(heap!=it.heapMiB)ui.line(parent,ui.tr("Your manual RAM change takes priority.","Приоритет у вашего ручного изменения ОЗУ."))
        }
        button.setOnClickListener {
            val options=PerformancePreset.Mode.entries.map{mode->
                if(mode==PerformancePreset.Mode.OFF){
                    PrismMenu.Item(name(ui,mode),R.drawable.dc_prism_settings,
                        ui.tr("Restore manual values on the next launch.","Вернуть ручные значения при следующем запуске."),selected=mode==selected){
                        PrismAlertDialog.Builder(ui.context).setTitle(ui.tr("Disable optimization?","Отключить оптимизацию?"))
                            .setMessage(ui.tr("At the next launch, only values previously changed by the profile are restored if still unchanged. Your own edits stay intact.",
                                "При следующем запуске восстановятся только значения, которые профиль изменил и которые вы не меняли сами. Ваши изменения сохранятся."))
                            .setNegativeButton(android.R.string.cancel,null)
                            .setPositiveButton(ui.tr("Disable","Отключить")){_,_->PerformancePreset.select(null);onChanged()}.show()
                    }
                }else{
                    val plan=SmartPerformanceAdvisor.suggest(device,mode,manualHeap)
                    PrismMenu.Item(name(ui,mode),when(mode){
                        PerformancePreset.Mode.MAXIMUM->R.drawable.dc_prism_launch
                        PerformancePreset.Mode.BALANCED->R.drawable.dc_prism_instance_settings
                        else->R.drawable.dc_prism_minecraft
                    },summary(ui,plan),selected=mode==selected){
                        val modeHint=when(mode){
                            PerformancePreset.Mode.MAXIMUM->ui.tr("Low graphics, fewer chunks and effects, VSync off. Requests the highest supported refresh rate.","Лёгкая графика, меньше чанков и эффектов, VSync выкл. Запрос максимальной поддерживаемой частоты экрана.")
                            PerformancePreset.Mode.BALANCED->ui.tr("Lower graphics workload and a 60 FPS ceiling; sustainable mode where supported.","Меньше нагрузка графики и лимит 60 FPS; устойчивый режим при поддержке устройства.")
                            else->ui.tr("More detailed graphics and target chunk distances, capped FPS. Actual performance depends on your phone.","Более детальная графика и целевые расстояния чанков, ограничение FPS. Производительность зависит от устройства.")
                        }
                        PrismAlertDialog.Builder(ui.context)
                            .setTitle(ui.tr("Apply ","Применить: ")+name(ui,mode)+"?")
                            .setMessage(summary(ui,plan)+"\n\n"+modeHint+"\n\n"+
                                ui.tr("Applies at the next launch, once for each instance. Changes you make afterward are kept; your exact custom resolution and manual launcher RAM are not overwritten. Turn it off to restore unchanged profile values.",
                                    "Применится при следующем запуске один раз для каждой сборки. Последующие ручные изменения сохраняются; ваше кастомное разрешение и ручной лимит ОЗУ лаунчера не перезаписываются. Отключите профиль, чтобы вернуть неизменённые значения."))
                            .setNegativeButton(android.R.string.cancel,null)
                            .setPositiveButton(ui.tr("Apply","Применить")){_,_->PerformancePreset.select(plan);onChanged()}.show()
                    }
                }
            }
            PrismMenu.show(button,ui.tr("Smart optimization profiles","Профили умной оптимизации"),options,390)
        }
    }
}
