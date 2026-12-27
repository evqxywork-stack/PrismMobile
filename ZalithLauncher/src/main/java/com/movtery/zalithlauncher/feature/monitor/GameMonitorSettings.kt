package com.movtery.zalithlauncher.feature.monitor

import android.content.res.ColorStateList
import android.widget.CheckBox
import android.widget.SeekBar
import android.widget.Toast
import android.widget.LinearLayout
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.setting.unit.BooleanSettingUnit
import com.movtery.zalithlauncher.setting.unit.IntSettingUnit
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog

object GameMonitorSettings {
    val enabled=BooleanSettingUnit("prism_monitor_enabled",false)
    val graph=BooleanSettingUnit("prism_monitor_graph",true)
    val memory=BooleanSettingUnit("prism_monitor_memory",true)
    val temperature=BooleanSettingUnit("prism_monitor_temperature",true)
    val interval=IntSettingUnit("prism_monitor_interval_ms",500)
    val compact=BooleanSettingUnit("prism_monitor_compact",false)
    val reviewTools=BooleanSettingUnit("prism_monitor_review_tools",false)
    val accent=IntSettingUnit("prism_monitor_accent",0)
    val opacity=IntSettingUnit("prism_monitor_opacity",100)
    val positionX=IntSettingUnit("prism_monitor_position_x",1000)
    val positionY=IntSettingUnit("prism_monitor_position_y",0)
    val scale=IntSettingUnit("prism_monitor_scale_percent",100)
    const val MIN_SCALE=50
    const val MAX_SCALE=150
    const val SCALE_STEP=10
    fun normalizedScale(value:Int)=((value.coerceIn(MIN_SCALE,MAX_SCALE)+SCALE_STEP/2)/SCALE_STEP)*SCALE_STEP
    val validIntervals=listOf(500,1000,2000)

    data class Options(val enabled:Boolean,val graph:Boolean,val memory:Boolean,val temperature:Boolean,
                       val intervalMs:Int,val scalePercent:Int=100,val compact:Boolean=false,
                       val opacityPercent:Int=100,val x:Int=1000,val y:Int=0,
                       val reviewTools:Boolean=false,val accent:Int=0)
    fun options():Options{
        val small=compact.getValue()
        return Options(enabled.getValue(),graph.getValue()&&!small,memory.getValue()&&!small,temperature.getValue()&&!small,
            interval.getValue().takeIf{it in validIntervals}?:500,normalizedScale(scale.getValue()),small,
            opacity.getValue().coerceIn(20,100),positionX.getValue().coerceIn(0,1000),positionY.getValue().coerceIn(0,1000),
            reviewTools.getValue()&&!small,accent.getValue().coerceIn(0,3))
    }

    @JvmStatic fun add(ui:DesktopUi,parent:LinearLayout,changed:Runnable,move:Runnable=Runnable{}){
        val g=ui.group(parent,ui.tr("Performance monitor","Мониторинг производительности"))
        fun check(label:String,unit:BooleanSettingUnit,description:String){
            val box=CheckBox(ui.context).apply{
                text=label;contentDescription=description;textSize=13f;setTextColor(DesktopUi.TEXT)
                buttonDrawable=ui.context.getDrawable(R.drawable.dc_qt_check);buttonTintList=null
                minimumHeight=ui.dp(38);isChecked=unit.getValue()
                setOnCheckedChangeListener{_,checked->unit.put(checked).save();changed.run()}
            }
            g.addView(box,LinearLayout.LayoutParams(-1,-2))
        }
        check(ui.tr("Show performance monitor","Показывать мониторинг"),enabled,"Performance monitor enabled")
        val scaleLabel=ui.text("",13,DesktopUi.TEXT)
        fun updateScaleLabel(percent:Int){
            scaleLabel.text=ui.tr("Monitor size","Размер монитора")+": $percent%"
        }
        updateScaleLabel(options().scalePercent)
        g.addView(scaleLabel,LinearLayout.LayoutParams(-1,-2))
        val slider=SeekBar(ui.context).apply{
            max=(MAX_SCALE-MIN_SCALE)/SCALE_STEP
            progress=(options().scalePercent-MIN_SCALE)/SCALE_STEP
            contentDescription=ui.tr("Monitor size","Размер монитора")
            thumbTintList=ColorStateList.valueOf(DesktopUi.BLUE)
            progressTintList=ColorStateList.valueOf(DesktopUi.BLUE)
            progressBackgroundTintList=ColorStateList.valueOf(DesktopUi.EDGE)
        }
        g.addView(slider,LinearLayout.LayoutParams(-1,ui.dp(38)))
        slider.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
            override fun onStartTrackingTouch(bar:SeekBar){}
            override fun onStopTrackingTouch(bar:SeekBar){}
            override fun onProgressChanged(bar:SeekBar,progress:Int,fromUser:Boolean){
                val percent=MIN_SCALE+progress*SCALE_STEP
                updateScaleLabel(percent)
                if(percent!=options().scalePercent){
                    scale.put(percent).save()
                    changed.run()
                }
            }
        })
        g.addView(ui.button(ui.tr("Reset size (100%)","Сбросить размер (100%)")){
            slider.progress=(100-MIN_SCALE)/SCALE_STEP
        },LinearLayout.LayoutParams(-1,ui.dp(34)))
        check(ui.tr("FPS only (compact)","Только FPS (компактный)"),compact,"Compact FPS monitor")
        check(ui.tr("Recording and replay buttons","Кнопки записи и повтора"),reviewTools,"Review overlay media controls")
        ui.line(g,ui.tr("Opt-in touch controls below the monitor; hidden in FPS-only mode. Recording uses the Video settings.",
            "Кнопки под мониторингом по выбору. В режиме «Только FPS» скрыты. Запись использует настройки видео."))
        val colors=listOf(ui.tr("Default","Стандарт"),ui.tr("Blue","Синий"),ui.tr("Amber","Янтарный"),ui.tr("White","Белый"))
        val colorTitle=ui.tr("Monitor highlight","Цвет монитора")
        lateinit var colorButton:android.widget.Button
        colorButton=ui.addButton(g,colorTitle+": "+colors[options().accent]+" ▾"){
            PrismAlertDialog.Builder(ui.context).setTitle(colorTitle)
                .setSingleChoiceItems(colors.toTypedArray(),options().accent){dlg,i->
                    accent.put(i).save()
                    colorButton.text=colorTitle+": "+colors[i]+" ▾";dlg.dismiss();changed.run()
                }.setNegativeButton(android.R.string.cancel,null).show()
        }.apply{contentDescription=colorTitle}
        val opacityLabel=ui.text("",13,DesktopUi.TEXT)
        fun opacityText(value:Int){opacityLabel.text=ui.tr("Opacity","Непрозрачность")+": $value%"}
        opacityText(options().opacityPercent)
        g.addView(opacityLabel,LinearLayout.LayoutParams(-1,-2))
        val opacitySlider=SeekBar(ui.context).apply{
            max=16;progress=(options().opacityPercent-20)/5
            contentDescription=ui.tr("Monitor opacity","Непрозрачность монитора")
            thumbTintList=ColorStateList.valueOf(DesktopUi.BLUE)
            progressTintList=ColorStateList.valueOf(DesktopUi.BLUE)
            progressBackgroundTintList=ColorStateList.valueOf(DesktopUi.EDGE)
        }
        g.addView(opacitySlider,LinearLayout.LayoutParams(-1,ui.dp(38)))
        opacitySlider.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
            override fun onStartTrackingTouch(bar:SeekBar){}
            override fun onStopTrackingTouch(bar:SeekBar){}
            override fun onProgressChanged(bar:SeekBar,progress:Int,fromUser:Boolean){
                val value=20+progress*5
                opacityText(value)
                if(value!=options().opacityPercent){opacity.put(value).save();changed.run()}
            }
        })
        ui.addButton(g,ui.tr("Move monitor","Переместить монитор")){
            if(enabled.getValue())move.run()
            else Toast.makeText(ui.context,ui.tr("Enable the monitor first","Сначала включите мониторинг"),Toast.LENGTH_SHORT).show()
        }
        ui.addButton(g,ui.tr("Reset position","Сбросить положение")){
            com.movtery.zalithlauncher.setting.Settings.Manager.put(positionX.key,1000).put(positionY,0).save()
            changed.run()
        }
        ui.line(g,ui.tr("Move mode ends after one drag. TV indicates TextureView frame updates.","Режим перемещения выключится после одного перетаскивания. TV — кадры TextureView."))
        check(ui.tr("Frame interval graph","График времени кадров"),graph,"Frame interval graph")
        check(ui.tr("Game process and free RAM","ОЗУ процесса и свободная"),memory,"Process and available RAM")
        check(ui.tr("Battery temperature / thermal state","Температура батареи / нагрев"),temperature,"Battery temperature and thermal state")
        val refresh=ui.button(ui.tr("Refresh","Обновление")+": ${options().intervalMs} ms ▾"){}.apply{contentDescription="Monitor refresh interval"}
        refresh.setOnClickListener{
            PrismAlertDialog.Builder(ui.context).setTitle(ui.tr("Refresh interval","Частота обновления"))
                .setSingleChoiceItems(validIntervals.map{"$it ms"}.toTypedArray(),validIntervals.indexOf(options().intervalMs)){dlg,i->
                    interval.put(validIntervals[i]).save()
                    refresh.text=ui.tr("Refresh","Обновление")+": ${validIntervals[i]} ms ▾"
                    dlg.dismiss();changed.run()
                }.setNegativeButton(android.R.string.cancel,null).show()
        }
        g.addView(refresh,LinearLayout.LayoutParams(-1,ui.dp(38)))
        ui.line(g,ui.tr("Real completed game swaps; on native Vulkan, TextureView updates if available. Battery temperature is not CPU/GPU temperature.",
            "Реальные завершённые обмены буферов; в нативном Vulkan — обновления TextureView, если доступны. Температура батареи — не температура CPU/GPU."))
    }
}
