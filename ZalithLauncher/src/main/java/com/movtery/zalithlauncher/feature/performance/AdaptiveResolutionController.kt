package com.movtery.zalithlauncher.feature.performance

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.SurfaceView
import android.view.TextureView
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.databinding.ViewGameMenuBinding
import com.movtery.zalithlauncher.feature.MCOptions
import com.movtery.zalithlauncher.feature.graphics.ModernGraphicsPolicy
import com.movtery.zalithlauncher.feature.log.Logging
import com.movtery.zalithlauncher.feature.monitor.FrameTelemetry
import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.setting.AllStaticSettings
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog
import net.kdt.pojavlaunch.GameResolution
import net.kdt.pojavlaunch.MinecraftGLSurface
import net.kdt.pojavlaunch.Tools
import org.lwjgl.glfw.CallbackBridge
import java.util.Locale
import java.util.function.BooleanSupplier

/** Opt-in live GL resolution adjustment through the same actual resize bridge as the
 * ordinary slider. Native Vulkan is deliberately excluded. No options.txt mutation. */
class AdaptiveResolutionController(
    private val activity: Activity,
    private val binding: ViewGameMenuBinding,
    private val resizePort: ResizePort,
    private val canResize: BooleanSupplier,
    private val inWorld: BooleanSupplier
) {
    interface ResizePort { fun ready():Boolean; fun refresh() }
    constructor(activity:Activity,binding:ViewGameMenuBinding,renderView:MinecraftGLSurface,
                canResize:BooleanSupplier,inWorld:BooleanSupplier):this(activity,binding,object:ResizePort{
        override fun ready()=when(val view=renderView.recordingSource){
            is SurfaceView -> view.holder.surface?.isValid==true
            is TextureView -> view.isAvailable
            else -> false
        }
        override fun refresh(){renderView.refreshSize()}
    },canResize,inWorld)
    private val ui = DesktopUi(activity)
    private val prefs = activity.getSharedPreferences("prism_adaptive_resolution", Context.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private val meter = FrameTelemetry.Meter()
    private var policy = AdaptiveFpsPolicy(GameResolution.getAdaptivePercent())
    private var resumed = false
    private var requested = prefs.getBoolean("enabled", false)
    private var target = prefs.getInt("target_fps",60).takeIf { it in TARGETS } ?: 60
    private var floor = prefs.getInt("min_scale",50).takeIf { it in FLOORS } ?: 50
    private var observing = false
    private var failed = false
    private var lastSource: FrameTelemetry.Source? = null
    private var lastReason: AdaptiveFpsPolicy.Reason? = null
    private var status: TextView? = null
    private var enabledBox: CheckBox? = null
    private fun tr(en: String,ru: String) = ui.tr(en,ru)

    /** Called after the real Prism game menu has installed its Video panel. */
    fun installMenu() {
        val parent = binding.resolutionScalerLayout.parent as? LinearLayout ?: return
        val g = ui.group(parent,tr("Adaptive FPS","Умный FPS-режим"))
        val wrapper = g.parent as LinearLayout
        val insertion = parent.indexOfChild(binding.resolutionScalerLayout) + 1
        val lp = wrapper.layoutParams
        parent.removeView(wrapper)
        parent.addView(wrapper,insertion,lp)
        enabledBox = CheckBox(activity).apply {
            text = tr("Adaptive render resolution (experimental)","Динамическое разрешение (экспериментально)")
            textSize = 13f; setTextColor(DesktopUi.TEXT)
            buttonDrawable = activity.getDrawable(R.drawable.dc_qt_check); buttonTintList = null
            minimumHeight = ui.dp(38); isChecked = requested
            setOnCheckedChangeListener { _, checked ->
                requested=checked; failed=false
                prefs.edit().putBoolean("enabled",checked).apply()
                resetMeasurements(); schedule()
                if (!checked) restoreIfSafe()
                updateManualControls()
                updateStatus(if (checked) tr("Waiting for gameplay","Ожидание игры") else offText())
            }
        }
        g.addView(enabledBox,LinearLayout.LayoutParams(-1,-2))
        fun chooser(label:String,values:List<Int>,initial:Int,suffix:String,select:(Int)->Unit) {
            var value=initial
            val button=ui.button("$value$suffix ▾") {}
            button.setOnClickListener {
                PrismAlertDialog.Builder(activity).setTitle(label)
                    .setSingleChoiceItems(values.map{"$it$suffix"}.toTypedArray(), values.indexOf(value)) { dialog,index ->
                        value=values[index]; button.text="$value$suffix ▾"; select(value); resetMeasurements(); dialog.dismiss()
                    }.setNegativeButton(android.R.string.cancel,null).show()
            }
            ui.settingRow(g,label,button,120)
        }
        chooser(tr("Target FPS","Целевой FPS"),TARGETS,target," FPS") { target=it;prefs.edit().putInt("target_fps",it).apply() }
        chooser(tr("Minimum relative scale","Минимальный масштаб"),FLOORS,floor,"%") { floor=it;prefs.edit().putInt("min_scale",it).apply() }
        status=ui.text(if(requested)tr("Waiting for gameplay","Ожидание игры")else offText(),12,DesktopUi.BLUE,true)
        g.addView(status,LinearLayout.LayoutParams(-1,-2).apply{topMargin=ui.dp(4)})
        ui.line(g,tr("Uses completed OpenGL swaps and Android thermal status (Android 10+). Scale is relative to the original resolution; original size and Stretch are preserved. Pauses during menus, recording, and benchmarking. Native Vulkan and missing swap data are unsupported. FPS is not guaranteed.",
            "Использует завершённые обмены OpenGL и тепловой статус Android (Android 10+). Масштаб относительно исходного разрешения; размер и растяжение сохраняются. Приостанавливается в меню, при записи и тесте FPS. Нативный Vulkan и отсутствие измерений не поддерживаются. FPS не гарантируется."))
        updateManualControls()
        schedule()
    }

    fun resume(){
        resumed=true
        resetMeasurements()
        // A disabled mode can retain a pending restore during a recording/pause.
        // Apply it as soon as the resumed surface is ready, not after a timer tick.
        if(!requested){ restoreIfSafe();updateManualControls();updateStatus(offText()) }
        schedule()
    }
    fun pause(){ resumed=false;handler.removeCallbacks(tick);stopObserving();resetMeasurements() }
    fun destroy(){pause();GameResolution.setAdaptivePercent(100);status=null;enabledBox=null}
    /** Prevent manual slider updates from changing the baseline while adaptive sizing owns it. */
    fun locksManualResolution() = GameResolution.getAdaptivePercent()!=100 || requested && !failed && !nativeVulkan()

    private fun nativeVulkan() = ModernGraphicsPolicy.getActivePlan().backend.equals("VULKAN",ignoreCase=true)
    private fun safe() = resumed && !activity.isDestroyed && !activity.isFinishing && !nativeVulkan() &&
        runCatching { canResize.asBoolean && resizePort.ready() }.getOrDefault(false)
    private fun play() = safe() && runCatching { inWorld.asBoolean }.getOrDefault(false)
    private fun schedule(){
        handler.removeCallbacks(tick)
        if (resumed && (requested || GameResolution.getAdaptivePercent()!=100)) handler.post(tick)
        else stopObserving()
    }
    private fun resetMeasurements(){ meter.reset();policy.suspendMeasurements();lastSource=null }
    private fun stopObserving(){
        if (observing) { FrameTelemetry.setAdaptiveEnabled(false);observing=false }
    }
    private fun restoreIfSafe(){ if (GameResolution.getAdaptivePercent()!=100 && safe()) applyScale(100) }
    private fun offText() = if (GameResolution.getAdaptivePercent()==100) tr("Off · original resolution","Выкл. · исходное разрешение")
        else tr("Restoring original size when the game is idle","Исходный размер восстановится после записи или теста")

    private val tick=object:Runnable {
        override fun run(){
            if(!resumed || activity.isDestroyed || activity.isFinishing) return
            if(!requested || failed || nativeVulkan()){
                stopObserving(); resetMeasurements(); restoreIfSafe(); updateManualControls()
                updateStatus(when {
                    failed -> tr("Resize failed; mode disabled for this session","Не удалось изменить размер; режим отключён до нового запуска")
                    requested && nativeVulkan() -> tr("Unavailable on native Vulkan","Недоступно в нативном Vulkan")
                    else -> offText()
                })
            } else if(!play()) {
                stopObserving(); resetMeasurements(); updateStatus(tr("Paused · menu / recording / benchmark","Пауза · меню / запись / тест FPS"))
            } else {
                if(!observing) { FrameTelemetry.setAdaptiveEnabled(true);observing=true;resetMeasurements() }
                val sample=FrameTelemetry.snapshot().copy(sampledAt=System.nanoTime())
                if(lastSource!=sample.source) { resetMeasurements(); lastSource=sample.source }
                val metrics=meter.measure(sample)
                // TextureView's updates estimate presentation rate, not game swaps, so do not
                // use those for resizing (and never assume that a missing source implies low FPS).
                if(sample.source!=FrameTelemetry.Source.SWAP) {
                    policy.suspendMeasurements()
                    updateStatus(tr("Waiting for completed OpenGL swaps · no resize","Ожидание обменов OpenGL · размер не меняется"))
                } else {
                    val measured=metrics.fps?.takeIf{metrics.latestMs!=null && it > 0.0}
                    val thermal=thermal()
                    val effective=effectiveTarget()
                    val (w,h)=baseSize()
                    val minScale=AdaptiveFpsPolicy.minimumScale(w,h,floor)
                    policy.observe(sample.sampledAt,measured,effective,thermal,minScale)?.let {
                        if(applyScale(it.percent)) lastReason=it.reason
                        else policy=AdaptiveFpsPolicy(GameResolution.getAdaptivePercent())
                    }
                    if(!failed) updateStatus(buildString {
                        append("${GameResolution.getAdaptivePercent()}% · ")
                        append(tr("Requested","Запрошено")+" ${CallbackBridge.windowWidth} × ${CallbackBridge.windowHeight}")
                        append("\n"+tr("GL swaps","Обмены GL")+": "+(measured?.let{String.format(Locale.US,"%.1f FPS",it)}?:"—"))
                        append(" / $effective FPS · "+when(thermal){
                            AdaptiveFpsPolicy.Thermal.UNKNOWN ->tr("thermal unavailable","нагрев неизвестен")
                            AdaptiveFpsPolicy.Thermal.COOL ->tr("thermal normal/light","нагрев норм./лёгкий")
                            AdaptiveFpsPolicy.Thermal.MODERATE ->tr("thermal moderate","нагрев средний")
                            AdaptiveFpsPolicy.Thermal.SEVERE ->tr("thermal severe+","нагрев сильный+")
                        })
                        lastReason?.let{append("\n"+when(it){
                            AdaptiveFpsPolicy.Reason.HEAT ->tr("Reduced for thermal throttling","Снижение из-за нагрева")
                            AdaptiveFpsPolicy.Reason.FPS_LOW ->tr("Reduced for low FPS","Снижение из-за низкого FPS")
                            AdaptiveFpsPolicy.Reason.STABLE ->tr("Quality recovering","Восстановление качества")
                        })}
                    })
                }
                updateManualControls()
            }
            if(!failed && (requested || GameResolution.getAdaptivePercent()!=100)) handler.postDelayed(this,2000)
        }
    }

    private fun effectiveTarget():Int {
        val cap=runCatching { MCOptions.get("maxFps")?.toIntOrNull() }.getOrNull()
        val sync=runCatching{MCOptions.get("enableVsync")=="true"}.getOrDefault(false)
        val refresh=if(sync) runCatching{activity.windowManager.defaultDisplay.refreshRate}.getOrNull()else null
        return AdaptiveFpsPolicy.effectiveTarget(target,cap,refresh)
    }
    private fun baseSize():Pair<Int,Int> = if(GameResolution.isCustom())
        AllSettings.customResolutionWidth.getValue() to AllSettings.customResolutionHeight.getValue()
    else Tools.getDisplayFriendlyRes(Tools.currentDisplayMetrics.widthPixels,AllStaticSettings.scaleFactor) to
        Tools.getDisplayFriendlyRes(Tools.currentDisplayMetrics.heightPixels,AllStaticSettings.scaleFactor)

    private fun thermal():AdaptiveFpsPolicy.Thermal {
        if(Build.VERSION.SDK_INT<29) return AdaptiveFpsPolicy.Thermal.UNKNOWN
        val code=runCatching{activity.getSystemService(PowerManager::class.java)?.currentThermalStatus}.getOrNull()
            ?:return AdaptiveFpsPolicy.Thermal.UNKNOWN
        return when {
            code>=PowerManager.THERMAL_STATUS_SEVERE -> AdaptiveFpsPolicy.Thermal.SEVERE
            code==PowerManager.THERMAL_STATUS_MODERATE -> AdaptiveFpsPolicy.Thermal.MODERATE
            code in PowerManager.THERMAL_STATUS_NONE..PowerManager.THERMAL_STATUS_LIGHT -> AdaptiveFpsPolicy.Thermal.COOL
            else -> AdaptiveFpsPolicy.Thermal.UNKNOWN
        }
    }
    private fun applyScale(percent:Int):Boolean {
        val old=GameResolution.getAdaptivePercent()
        if(old==percent) return true
        // The native framebuffer/window resize is the exact existing manual path; guard
        // lifecycle, producer availability and recording before touching it.
        if(!safe()) return false
        return runCatching {
            GameResolution.setAdaptivePercent(percent)
            resizePort.refresh()
            meter.reset()
            if(percent==100) {policy=AdaptiveFpsPolicy();lastReason=null}
            // Diagnostics must not turn a successful resize into a second resize.
            runCatching { Logging.i("AdaptiveFPS","Requested ${CallbackBridge.windowWidth}x${CallbackBridge.windowHeight} ($percent% base)") }
            true
        }.getOrElse {
            // Restore the original baseline once. If the surface cannot be restored,
            // require a new launch rather than repeatedly resizing a broken producer.
            GameResolution.setAdaptivePercent(100)
            runCatching { resizePort.refresh() }
            failed=true;requested=false;prefs.edit().putBoolean("enabled",false).apply()
            stopObserving(); enabledBox?.setOnCheckedChangeListener(null);enabledBox?.isChecked=false;enabledBox?.isEnabled=false
            runCatching { Logging.w("AdaptiveFPS","Resize failed: ${it.message}") }
            updateStatus(tr("Resize failed; reload game to retry","Сбой изменения размера; перезапустите игру"))
            false
        }
    }
    private fun updateManualControls(){
        val canAdjust=!GameResolution.isCustom()&&!PerformancePreset.isActive()&&!locksManualResolution()
        binding.resolutionScaler.isEnabled=canAdjust
        binding.resolutionScalerAdd.isEnabled=canAdjust
        binding.resolutionScalerRemove.isEnabled=canAdjust
    }
    private fun updateStatus(message:String){
        if(status?.text?.toString()!=message)status?.text=message
    }
    companion object {
        val TARGETS=listOf(30,45,60,90,120)
        val FLOORS=listOf(50,60,70,80,90)
    }
}
