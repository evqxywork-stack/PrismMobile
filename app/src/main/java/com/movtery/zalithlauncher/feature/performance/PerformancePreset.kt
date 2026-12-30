package com.movtery.zalithlauncher.feature.performance

import android.content.Context
import com.movtery.zalithlauncher.feature.version.VersionConfig
import android.view.Display
import android.view.Window
import com.movtery.zalithlauncher.setting.AllSettings

object PerformancePreset {
    enum class Mode(val id:String, val autoResolutionCap:Int) {
        OFF("off",100), BALANCED("balanced",75), MAXIMUM("maximum",50), QUALITY("quality",100);
        companion object { fun fromId(id:String)=entries.firstOrNull{it.id==id}?:OFF }
    }
    @Volatile private var gameMode: Mode? = null
    @Volatile private var gamePlan: SmartPerformanceAdvisor.Plan? = null
    @JvmStatic fun selected() = Mode.fromId(AllSettings.performancePreset.getValue())
    fun selectedPlan()=SmartPerformanceAdvisor.Plan.decode(AllSettings.performanceSmartPlan.getValue())?.takeIf{it.mode==selected()}
    fun select(plan:SmartPerformanceAdvisor.Plan?){
        AllSettings.performancePreset.put(plan?.mode?.id?:Mode.OFF.id)
            .put(AllSettings.performanceSmartPlan,plan?.encode().orEmpty()).save()
    }
    fun sessionPlan()=gamePlan?.takeIf{it.mode==sessionMode()}
    /** Freeze instance settings when the separate game process starts, not on Activity recreation. */
    @JvmStatic @JvmOverloads fun beginGameSession(alreadyRunning:Boolean,config:VersionConfig?=null,context:Context?=null) {
        if (alreadyRunning && gameMode != null) return
        val override=config?.getGraphicsProfile().orEmpty()
        if(override.isEmpty()){
            gameMode=selected();gamePlan=selectedPlan()
        }else{
            val mode=Mode.fromId(override)
            gameMode=mode
            gamePlan=if(mode==Mode.OFF)null else
                SmartPerformanceAdvisor.Plan.decode(config?.getGraphicsPlan().orEmpty())?.takeIf{it.mode==mode}
                    ?: context?.let {
                        // Portable profile without a device plan: choose a local workload,
                        // preserve manual heap, and retain a stable one-time options revision.
                        SmartPerformanceAdvisor.suggest(SmartPerformanceAdvisor.detect(it),mode,
                            AllSettings.ramAllocation.value.getValue(),"instance-local-v1-${mode.id}")
                            .copy(manualHeapAtApply=0)
                    }
        }
    }
    @JvmStatic fun sessionMode() = gameMode ?: Mode.OFF
    @JvmStatic fun isActive() = sessionMode() != Mode.OFF
    @JvmStatic fun effectiveRatio(mode:Mode, requested:Int):Int = if(mode==Mode.OFF) requested else requested.coerceIn(1,mode.autoResolutionCap)
    @JvmStatic fun effectiveRatio(requested:Int):Int = sessionPlan()?.let{requested.coerceIn(1,it.resolutionCap)} ?: effectiveRatio(sessionMode(), requested)
    @JvmStatic fun effectiveRam(requested:Int):Int = SmartPerformanceAdvisor.effectiveHeap(sessionPlan(),requested)
    @JvmStatic fun initialRam(requested:Int):Int {
        val plan=sessionPlan()
        val max=effectiveRam(requested)
        return if(plan!=null&&requested==plan.manualHeapAtApply)minOf(max,512) else max
    }
    @JvmStatic fun effectiveVsync(requested:Boolean):Boolean = requested && (sessionMode()==Mode.OFF||sessionMode()==Mode.QUALITY||sessionMode()==Mode.BALANCED&&sessionPlan()!=null)
    @JvmStatic fun sustainedPerformance(requested:Boolean):Boolean = requested || sessionMode()==Mode.BALANCED
    @JvmStatic fun applyHighestRefresh(window:Window, display:Display) {
        if(sessionMode()!=Mode.MAXIMUM) return
        // Window-scoped request only; never switch the physical display resolution or force OS policy.
        val current=display.mode
        val best=display.supportedModes.filter{it.physicalWidth==current.physicalWidth && it.physicalHeight==current.physicalHeight}
            .maxByOrNull{it.refreshRate} ?: return
        if(best.refreshRate > current.refreshRate + 0.1f) {
            window.attributes = window.attributes.apply{ preferredDisplayModeId=best.modeId }
        }
    }
}
