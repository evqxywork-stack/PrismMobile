package com.movtery.zalithlauncher.feature.monitor

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager

/** Android public APIs only. No protected files, guessed temperatures or AR/VR runtime metrics. */
object GameMonitorStats {
    data class Values(val pssMiB:Long?=null,val freeMiB:Long?=null,val totalMiB:Long?=null,
                      val batteryC:Double?=null,val thermalStatus:Int?=null)
    fun batteryTemperature(raw:Int?):Double?=raw?.takeIf{it in -500..1000}?.div(10.0)
    fun read(context:Context, memory:Boolean, temperature:Boolean):Values{
        var pss:Long?=null;var available:Long?=null;var total:Long?=null
        if(memory){
            pss=runCatching{Debug.MemoryInfo().apply{Debug.getMemoryInfo(this)}.totalPss
                .takeIf{it>0}?.toLong()?.div(1024)}.getOrNull()
            runCatching{
                val am=context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val m=ActivityManager.MemoryInfo();am.getMemoryInfo(m)
                if(m.totalMem>0&&m.availMem in 0..m.totalMem){available=m.availMem/1048576;total=m.totalMem/1048576}
            }
        }
        val battery=if(temperature)runCatching{
            val sticky=context.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            batteryTemperature(sticky?.takeIf{it.hasExtra(BatteryManager.EXTRA_TEMPERATURE)}?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,Int.MIN_VALUE))
        }.getOrNull() else null
        val thermal=if(temperature&&Build.VERSION.SDK_INT>=29)runCatching{
            (context.getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus.takeIf{it in 0..6}
        }.getOrNull() else null
        return Values(pss,available,total,battery,thermal)
    }
}
