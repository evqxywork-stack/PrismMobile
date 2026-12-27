package com.movtery.zalithlauncher.feature.performance

import android.app.ActivityManager
import android.content.Context
import android.os.Process
import android.view.WindowManager
import kotlin.math.sqrt
import java.util.UUID

/** Device-budget-based advice, not a benchmark or a prediction of game FPS. */
object SmartPerformanceAdvisor {
    data class Device(val ramMiB:Int,val pixels:Long,val lowRam:Boolean,val is32Bit:Boolean)

    data class Plan(
        val mode:PerformancePreset.Mode,val revision:String,
        val heapMiB:Int,val renderChunks:Int,val simulationChunks:Int,
        val resolutionCap:Int,val fpsLimit:Int,val manualHeapAtApply:Int
    ) {
        fun encode()=listOf(mode.id,revision,heapMiB,renderChunks,simulationChunks,
            resolutionCap,fpsLimit,manualHeapAtApply).joinToString("|")
        companion object {
            fun decode(text:String):Plan?=runCatching {
                val p=text.split('|')
                require(p.size==8)
                val mode=PerformancePreset.Mode.fromId(p[0]);require(mode!=PerformancePreset.Mode.OFF)
                require(p[1].length in 1..80)
                Plan(mode,p[1],p[2].toInt(),p[3].toInt(),p[4].toInt(),p[5].toInt(),p[6].toInt(),p[7].toInt()).also{
                    require(it.heapMiB in 256..4096 && it.renderChunks in 2..16 && it.simulationChunks in 5..10 &&
                        it.resolutionCap in 25..100 && it.fpsLimit in 30..260 && it.manualHeapAtApply in 1..65536)
                }
            }.getOrNull()
        }
    }

    @Suppress("DEPRECATION")
    fun detect(context:Context):Device {
        val am=context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val info=ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(info) }
        val ram=(info.totalMem/1048576).toInt().takeIf{it>0}?:3072
        val mode=runCatching{(context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.mode}.getOrNull()
        val metrics=context.resources.displayMetrics
        val pixels=(mode?.let{it.physicalWidth.toLong()*it.physicalHeight.toLong()}
            ?:metrics.widthPixels.toLong()*metrics.heightPixels).coerceAtLeast(1)
        return Device(ram,pixels,am?.isLowRamDevice==true,!Process.is64Bit())
    }

    fun suggest(device:Device,mode:PerformancePreset.Mode,manualHeap:Int,revision:String=UUID.randomUUID().toString()):Plan {
        require(mode!=PerformancePreset.Mode.OFF)
        val ram=device.ramMiB.coerceAtLeast(512)
        val tier=when{
            device.is32Bit||device.lowRam||ram<3500->0
            ram<6500->1
            else->2
        }
        // Keep at least ~48% of total RAM available to Android, the renderer and native libraries.
        // 32-bit Java and low-RAM phones need additional headroom.
        var budget=minOf((ram*.52).toInt(),(ram-768).coerceAtLeast(256),4096)
        if(device.is32Bit)budget=minOf(budget,1024)
        if(device.lowRam)budget=minOf(budget,1280)
        val fraction=when(mode){
            PerformancePreset.Mode.MAXIMUM->.38
            PerformancePreset.Mode.BALANCED->.44
            PerformancePreset.Mode.QUALITY->.48
            else->.38
        }
        val heap=(minOf((ram*fraction).toInt(),budget)/128*128).coerceAtLeast(256)
        val render=when(mode){
            PerformancePreset.Mode.MAXIMUM->listOf(4,5,6)[tier]
            PerformancePreset.Mode.BALANCED->listOf(6,8,10)[tier]
            else->listOf(8,12,16)[tier]
        }
        val simulation=when(mode){
            PerformancePreset.Mode.MAXIMUM->5
            PerformancePreset.Mode.BALANCED->listOf(5,6,6)[tier]
            else->listOf(5,6,8)[tier]
        }
        // Workload budget is based on output pixels, not guessed GPU speed.
        val targetPixels=when(mode){
            PerformancePreset.Mode.MAXIMUM->listOf(518400,691200,921600)[tier]
            PerformancePreset.Mode.BALANCED->listOf(921600,1440000,2073600)[tier]
            else->listOf(1440000,2073600,3686400)[tier]
        }
        val scale=(sqrt(targetPixels.toDouble()/device.pixels)*100).toInt().coerceIn(25,100)/5*5
        val fps=if(mode==PerformancePreset.Mode.MAXIMUM)260 else 60
        return Plan(mode,revision,heap,render,simulation,scale,fps,manualHeap.coerceAtLeast(1))
    }

    fun effectiveHeap(plan:Plan?,requested:Int):Int =
        if(plan!=null&&requested==plan.manualHeapAtApply)plan.heapMiB else requested
}
