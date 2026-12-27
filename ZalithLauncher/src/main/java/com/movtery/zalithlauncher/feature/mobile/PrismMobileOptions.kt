package com.movtery.zalithlauncher.feature.mobile

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.os.Process
import android.os.PowerManager
import android.os.Build
import android.view.Display
import android.view.Window
import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.setting.unit.IntSettingUnit
import com.movtery.zalithlauncher.feature.performance.PerformancePreset
import com.movtery.zalithlauncher.feature.performance.SmartPerformanceAdvisor
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

/** Device-scoped preferences and safe pre-launch choices, independent of instance graphics. */
object PrismMobileOptions {
    val displayHz = IntSettingUnit("prism_display_hz",0) // 0: system/profile choice
    val pointerX = IntSettingUnit("prism_pointer_axis_x",100)
    val pointerY = IntSettingUnit("prism_pointer_axis_y",100)
    val gyroX = IntSettingUnit("prism_gyro_axis_x",100)
    val gyroY = IntSettingUnit("prism_gyro_axis_y",100)
    val gyroDeadzone = IntSettingUnit("prism_gyro_deadzone",100)

    data class Mode(val id:Int,val width:Int,val height:Int,val hz:Float)
    private fun Display.Mode.asOption()=Mode(modeId,physicalWidth,physicalHeight,refreshRate)

    private fun compatible(current:Mode, modes:List<Mode>) = modes.filter {
        it.id>0 && it.width==current.width && it.height==current.height &&
            it.hz.isFinite() && it.hz in 24f..360f
    }
    fun availableRates(current:Mode,modes:List<Mode>):List<Int> =
        compatible(current,modes).map{it.hz.roundToInt()}.distinct().sorted()
    fun selectMode(current:Mode,modes:List<Mode>,target:Int):Mode? =
        if(target !in 24..360) null else compatible(current,modes).filter{abs(it.hz-target)<0.51f}
            .minByOrNull{abs(it.hz-target)}

    data class DisplayInfo(val current:Mode,val modes:List<Mode>){
        val rates:List<Int> get()=availableRates(current,modes)
    }
    @Suppress("DEPRECATION")
    fun displayInfo(activity:Activity):DisplayInfo?=runCatching {
        val display=activity.windowManager.defaultDisplay
        DisplayInfo(display.mode.asOption(),display.supportedModes.map{it.asOption()})
    }.getOrNull()

    private data class Applied(val previous:Int,val set:Int)
    private val applied=WeakHashMap<Window,Applied>()

    /**
     * Window-scoped request, not a forced display change. Modes that would alter physical
     * dimensions are never chosen. Automatic or unavailable restores only our own prior
     * request; an existing performance-profile request is not silently discarded.
     */
    @JvmStatic fun applyDisplayMode(activity:Activity):Boolean {
        return runCatching {
            val window=activity.window
            val info=displayInfo(activity)
            val chosen=info?.let{selectMode(it.current,it.modes,displayHz.getValue())}
            val old=applied[window]
            val attrs=window.attributes
            if(chosen==null) {
                if(old!=null && attrs.preferredDisplayModeId==old.set) {
                    attrs.preferredDisplayModeId=old.previous
                    window.attributes=attrs
                }
                applied.remove(window)
                return@runCatching false
            }
            val previous=if(old!=null&&attrs.preferredDisplayModeId==old.set) old.previous else attrs.preferredDisplayModeId
            attrs.preferredDisplayModeId=chosen.id
            window.attributes=attrs
            applied[window]=Applied(previous,chosen.id)
            true
        }.getOrDefault(false)
    }

    /** Existing settings file is shared by launcher and game process; bounds are enforced at use. */
    fun axisScale(percent:Int):Float=percent.coerceIn(25,200)/100f
    @JvmStatic fun pointerScaleX():Float=axisScale(pointerX.getValue())
    @JvmStatic fun pointerScaleY():Float=axisScale(pointerY.getValue())
    @JvmStatic fun gyroScaleX():Float=axisScale(gyroX.getValue())
    @JvmStatic fun gyroScaleY():Float=axisScale(gyroY.getValue())
    @JvmStatic fun gyroThreshold():Float=gyroDeadzone.getValue().coerceIn(25,300)/100f
    fun resetAxes(){
        Settings.Manager.put(pointerX.key,100).put(pointerY,100).put(gyroX,100).put(gyroY,100).put(gyroDeadzone,100).save()
    }

    data class Memory(val totalMiB:Int,val availableMiB:Int,val lowThresholdMiB:Int,
                      val low:Boolean,val lowRamDevice:Boolean,val is32Bit:Boolean)
    fun memory(context:Context):Memory?=runCatching{
        val manager=context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info=ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        val total=(info.totalMem/1048576L).coerceIn(0,Int.MAX_VALUE.toLong()).toInt()
        val free=(info.availMem/1048576L).coerceIn(0,total.toLong()).toInt()
        val threshold=(info.threshold/1048576L).coerceIn(0,total.toLong()).toInt()
        if(total<=0||free<=0) null
        else Memory(total,free,threshold,info.lowMemory,manager.isLowRamDevice,!Process.is64Bit())
    }.getOrNull()

    /**
     * Current available memory (not only the total nominal RAM) constrains the hint.
     * Reserve headroom for Android, native Java/graphics and other allocations. A null
     * result means don't recommend a launch now, not a promise that 256 MiB is safe.
     */
    fun safeHeap(memory:Memory):Int? {
        if(memory.low||memory.totalMiB<=0||memory.availableMiB<=0)return null
        val total=memory.totalMiB
        val free=memory.availableMiB.coerceAtMost(total)
        var budget=minOf((total*0.50).toInt(),total-768,4096)
        if(memory.lowRamDevice)budget=minOf(budget,1280)
        if(memory.is32Bit)budget=minOf(budget,1024)
        val reserve=maxOf(768,memory.lowThresholdMiB.coerceAtLeast(0)+512)
        val usable=minOf(budget,free-reserve)
        return (usable/128*128).takeIf{it>=512}
    }

    enum class Energy { BATTERY, STABLE, SPEED }
    data class EnergyChoice(val plan:SmartPerformanceAdvisor.Plan,val refresh:Int,val sustained:Boolean)
    fun energyChoice(device:SmartPerformanceAdvisor.Device,mode:Energy,rates:List<Int>,manualHeap:Int):EnergyChoice {
        val valid=rates.filter{it in 24..360}
        val preset=if(mode==Energy.SPEED) PerformancePreset.Mode.MAXIMUM else PerformancePreset.Mode.BALANCED
        val base=SmartPerformanceAdvisor.suggest(device,preset,manualHeap)
        val plan=if(mode==Energy.BATTERY) base.copy(fpsLimit=30) else base
        val refresh=when(mode){
            Energy.BATTERY->valid.minOrNull()?:0
            Energy.STABLE->valid.filter{it<=60}.maxOrNull()?:0
            Energy.SPEED->valid.maxOrNull()?:0
        }
        return EnergyChoice(plan,refresh,mode!=Energy.SPEED)
    }

    /** Apply a single explicit global preset. It doesn't rewrite manual RAM or per-instance overrides. */
    fun applyEnergy(choice:EnergyChoice):Boolean {
        Settings.Manager.put(AllSettings.performancePreset.key,choice.plan.mode.id)
            .put(AllSettings.performanceSmartPlan,choice.plan.encode())
            .put(AllSettings.sustainedPerformance,choice.sustained)
            .put(displayHz,choice.refresh).save()
        return AllSettings.performanceSmartPlan.getValue()==choice.plan.encode() &&
            AllSettings.performancePreset.getValue()==choice.plan.mode.id &&
            displayHz.getValue()==choice.refresh && AllSettings.sustainedPerformance.getValue()==choice.sustained
    }

    fun sustainedAvailable(context:Context)=runCatching{
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isSustainedPerformanceModeSupported
    }.getOrDefault(false)
    fun thermalStatus(context:Context):Int?=if(Build.VERSION.SDK_INT<29)null else runCatching{
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus
    }.getOrNull()
    fun adaptivePrefs(context:Context)=context.getSharedPreferences("prism_adaptive_resolution",Context.MODE_PRIVATE)
}
