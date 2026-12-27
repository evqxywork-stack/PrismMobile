package com.movtery.zalithlauncher.ui.dotcraft

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.movtery.zalithlauncher.feature.monitor.BenchmarkRecordStore
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Read-only dashboard for the launcher, deliberately separate from in-game telemetry.
 * The only FPS shown is a completed, user-confirmed benchmark of the selected instance.
 */
class PrismNextMonitor(context:Context):LinearLayout(context) {
    private val ui=DesktopUi(context)
    private val locale=context.resources.configuration.locales[0]
    private val ru=locale.language=="ru"
    private val unknown=tr("Unknown","Нет данных")
    private val ram=metric(tr("Available RAM","Доступная ОЗУ"))
    private val temperature=metric(tr("Battery temperature","Температура батареи"))
    private val thermal=metric(tr("System thermal state","Состояние нагрева"))
    private val gpu=metric(tr("GPU APIs (advertised)","API GPU (заявлены)"))
    private val lastFps=metric(tr("Last FPS test (60 s)","Последний замер FPS (60 с)"))
    private val renderer=metric(tr("Renderer at test","Рендерер при замере"))
    private val ramGauge=ProgressBar(context,null,android.R.attr.progressBarStyleHorizontal).apply {
        max=100
        progressTintList=ColorStateList.valueOf(DesktopUi.BLUE)
        progressBackgroundTintList=ColorStateList.valueOf(DesktopUi.EDGE)
        importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO // the exact figure is in the label above
    }
    private var ready=false
    private var polling=false
    private var benchmarkDirectory:File?=null
    private var benchmarkGeneration=0L
    private var record:BenchmarkRecordStore.Record?=null
    private var loadingBenchmark=false
    private var gpuInfo:ApiCapabilities?=null

    private val tick=object:Runnable {
        override fun run(){
            if(!visibleNow()){polling=false;return}
            updateDevice()
            postDelayed(this,POLL_MS)
        }
    }

    private fun tr(en:String,ru:String)=if(this.ru)ru else en

    init {
        orientation=VERTICAL
        setPadding(ui.dp(9),ui.dp(7),ui.dp(9),ui.dp(7))
        background=ui.modernBox(DesktopUi.MODERN_SURFACE,3,DesktopUi.EDGE)
        addView(ui.text(tr("Device monitor","Мониторинг устройства"),13,DesktopUi.TEXT,true))
        ui.rule(this)
        addView(ram,LayoutParams(-1,-2))
        addView(ramGauge,LayoutParams(-1,ui.dp(6)).apply { topMargin=ui.dp(2);bottomMargin=ui.dp(5) })
        listOf(temperature,thermal,gpu,lastFps,renderer).forEach {
            addView(it,LayoutParams(-1,-2).apply{topMargin=ui.dp(3)})
        }
        ramGauge.visibility=GONE
        showBenchmark()
        ready=true
    }

    private fun metric(label:String)=ui.text("$label: $unknown",12,DesktopUi.MUTED).apply {
        setPadding(0,ui.dp(1),0,ui.dp(1))
        // Values are kept readable under font scaling and on narrow dashboard panels.
        breakStrategy=android.text.Layout.BREAK_STRATEGY_SIMPLE
    }

    fun setAccentColor(color:Int){
        ramGauge.progressTintList=ColorStateList.valueOf(color)
    }

    /** Supply the exact selected instance metadata directory, never a global latest result. */
    fun setBenchmarkDirectory(directory:File?){
        val changed=benchmarkDirectory!=directory
        benchmarkDirectory=directory
        if(changed){
            benchmarkGeneration++
            record=null
            loadingBenchmark=false
            showBenchmark()
        }
        if(visibleNow())readBenchmark()
    }

    override fun onAttachedToWindow(){
        super.onAttachedToWindow()
        if(ready)updatePolling()
    }
    override fun onDetachedFromWindow(){
        stopPolling()
        benchmarkGeneration++
        loadingBenchmark=false
        super.onDetachedFromWindow()
    }
    override fun onVisibilityAggregated(isVisible:Boolean){
        super.onVisibilityAggregated(isVisible)
        if(ready){
            if(isVisible)updatePolling() else stopPolling()
        }
    }
    override fun onWindowVisibilityChanged(visibility:Int){
        super.onWindowVisibilityChanged(visibility)
        if(ready){
            if(visibility==VISIBLE)updatePolling() else stopPolling()
        }
    }
    private fun visibleNow()=ready&&isAttachedToWindow&&isShown&&windowVisibility==VISIBLE
    private fun updatePolling(){
        if(!visibleNow()){stopPolling();return}
        if(polling)return
        polling=true
        readBenchmark() // refresh when returning from gameplay or another launcher screen
        tick.run()
    }
    private fun stopPolling(){
        removeCallbacks(tick)
        polling=false
        if(loadingBenchmark){
            benchmarkGeneration++
            loadingBenchmark=false
        }
    }
    private fun updateDevice(){
        val live=readLive(context)
        ram.text=tr("Available RAM","Доступная ОЗУ")+": "+(live.memory?.let {
            formatMemory(it,locale)
        }?:unknown)
        ramGauge.visibility=if(live.memory!=null)VISIBLE else GONE
        ramGauge.progress=live.memory?.availablePercent?:0
        temperature.text=tr("Battery temperature","Температура батареи")+": "+
            (live.batteryCelsius?.let{String.format(locale,"%.1f °C",it)}?:unknown)
        thermal.text=tr("System thermal state","Состояние нагрева")+": "+thermalLabel(live.thermalStatus,ru)
        // PackageManager/ActivityManager advertised APIs, never a guessed GPU model or GL context.
        val capabilities=gpuInfo?:readCapabilities(context).also{gpuInfo=it}
        gpu.text=tr("GPU APIs (advertised)","API GPU (заявлены)")+": "+capabilityLabel(capabilities,ru)
    }

    private fun readBenchmark(){
        if(!visibleNow())return
        val directory=benchmarkDirectory
        if(directory==null){record=null;loadingBenchmark=false;showBenchmark();return}
        val token=++benchmarkGeneration
        loadingBenchmark=true
        showBenchmark()
        benchmarkWorker.execute {
            // Fixed, validated directory and bounded metadata readers. All storage I/O stays off UI.
            val result=readSavedBenchmark(directory)
            post {
                if(token==benchmarkGeneration && visibleNow()){
                    record=result
                    loadingBenchmark=false
                    showBenchmark()
                }
            }
        }
    }
    private fun showBenchmark(){
        lastFps.text=tr("Last FPS test (60 s)","Последний замер FPS (60 с)")+": "+
            if(loadingBenchmark && record==null)tr("Reading…","Чтение…") else fpsLabel(record,locale,ru)
        val testedRenderer=record?.result?.context?.renderer?.takeIf{it.isNotBlank()}
        renderer.visibility=if(testedRenderer==null)GONE else VISIBLE
        renderer.text=tr("Renderer at test","Рендерер при замере")+": "+(testedRenderer?:unknown)
    }

    internal data class Memory(val available:Long,val total:Long){
        val availablePercent:Int get()=(available.toDouble()/total.toDouble()*100).roundToInt().coerceIn(0,100)
    }
    internal data class Live(val memory:Memory?,val batteryCelsius:Float?,val thermalStatus:Int?)
    internal data class ApiCapabilities(val gles:Int?,val vulkan:Int?)

    companion object {
        internal const val POLL_MS=3000L
        private val benchmarkWorker by lazy {
            ThreadPoolExecutor(0,1,10,TimeUnit.SECONDS,LinkedBlockingQueue<Runnable>(),ThreadFactory{r->
                Thread(r,"PrismNextBenchmark").apply{isDaemon=true}
            })
        }

        internal fun normalizeMemory(available:Long,total:Long):Memory? =
            if(total>0&&available in 0..total)Memory(available,total)else null
        // Android BatteryManager.EXTRA_TEMPERATURE is tenths of a degree Celsius.
        internal fun normalizeBattery(raw:Int,present:Boolean):Float?=
            if(present&&raw in -400..1000) raw/10f else null

        private fun readSavedBenchmark(directory:File):BenchmarkRecordStore.Record?=runCatching {
            val name="PrismBenchmark.json"
            if(!directory.isDirectory||!BenchmarkRecordStore.safeFile(directory,name))return@runCatching null
            val base=File(directory,name).toPath()
            val backup=File(directory,"$name.bak").toPath()
            // Never open a device, pipe, directory, or symlink as benchmark metadata.
            if(listOf(base,backup).any{Files.exists(it,LinkOption.NOFOLLOW_LINKS)&&
                    !Files.isRegularFile(it,LinkOption.NOFOLLOW_LINKS)})return@runCatching null
            if(!Files.isRegularFile(base,LinkOption.NOFOLLOW_LINKS)&&
                !Files.isRegularFile(backup,LinkOption.NOFOLLOW_LINKS))return@runCatching null
            BenchmarkRecordStore(directory).read()
        }.getOrNull()

        private fun readLive(context:Context):Live{
            val memory=runCatching {
                val manager=context.getSystemService(ActivityManager::class.java)?:return@runCatching null
                val info=ActivityManager.MemoryInfo()
                manager.getMemoryInfo(info)
                normalizeMemory(info.availMem,info.totalMem)
            }.getOrNull()
            val battery=runCatching {
                val intent=context.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    ?:return@runCatching null
                // Sticky protected system broadcast, no persistent receiver.
                normalizeBattery(intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,Int.MIN_VALUE),
                    intent.getBooleanExtra(BatteryManager.EXTRA_PRESENT,true))
            }.getOrNull()
            val status=if(Build.VERSION.SDK_INT>=29)runCatching {
                context.getSystemService(PowerManager::class.java)?.currentThermalStatus
            }.getOrNull() else null
            return Live(memory,battery,status)
        }
        private fun readCapabilities(context:Context):ApiCapabilities{
            val gles=runCatching {
                context.getSystemService(ActivityManager::class.java)?.deviceConfigurationInfo?.reqGlEsVersion?.takeIf{it>0}
            }.getOrNull()
            val vulkan=runCatching {
                context.packageManager.systemAvailableFeatures?.filter { it.name==PackageManager.FEATURE_VULKAN_HARDWARE_VERSION }
                    ?.maxOfOrNull{it.version}?.takeIf{it>0}
            }.getOrNull()
            return ApiCapabilities(gles,vulkan)
        }
        internal fun formatMemory(memory:Memory,locale:Locale):String =
            String.format(locale,"%.1f / %.1f GiB",memory.available/1073741824.0,memory.total/1073741824.0)
        internal fun thermalLabel(value:Int?,ru:Boolean):String=when(value){
            PowerManager.THERMAL_STATUS_NONE->if(ru)"Норма" else "Normal"
            PowerManager.THERMAL_STATUS_LIGHT->if(ru)"Лёгкий" else "Light"
            PowerManager.THERMAL_STATUS_MODERATE->if(ru)"Умеренный" else "Moderate"
            PowerManager.THERMAL_STATUS_SEVERE->if(ru)"Сильный" else "Severe"
            PowerManager.THERMAL_STATUS_CRITICAL->if(ru)"Критический" else "Critical"
            PowerManager.THERMAL_STATUS_EMERGENCY->if(ru)"Аварийный" else "Emergency"
            PowerManager.THERMAL_STATUS_SHUTDOWN->if(ru)"Отключение" else "Shutdown"
            else->if(ru)"Нет данных" else "Unknown"
        }
        internal fun capabilityLabel(value:ApiCapabilities,ru:Boolean):String {
            val names=mutableListOf<String>()
            value.gles?.takeIf{it>0}?.let{names.add("OpenGL ES ${it ushr 16}.${it and 0xffff}")}
            value.vulkan?.takeIf{it>0}?.let{names.add("Vulkan ${it ushr 22 and 0x7f}.${it ushr 12 and 0x3ff}.${it and 0xfff}")}
            return names.joinToString(" · ").ifBlank{if(ru)"Нет данных" else "Unknown"}
        }
        internal fun fpsLabel(record:BenchmarkRecordStore.Record?,locale:Locale,ru:Boolean):String {
            if(record==null||!record.result.observedFps.isFinite()||record.result.observedFps<=0)
                return if(ru)"Нет замера" else "No saved measurement"
            val fps=String.format(locale,"%.1f FPS",record.result.observedFps)
            // Timestamp keeps old benchmarks distinguishable from any current game session.
            val date=record.savedAt.takeIf{it>0}?.let {
                DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT,locale).format(Date(it))
            }
            return listOfNotNull(fps,date).joinToString(" · ")
        }
    }
}
