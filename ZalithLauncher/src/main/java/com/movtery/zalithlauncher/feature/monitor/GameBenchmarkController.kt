package com.movtery.zalithlauncher.feature.monitor

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import com.movtery.zalithlauncher.feature.graphics.ModernGraphicsPolicy
import com.movtery.zalithlauncher.feature.performance.PerformancePreset
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionsManager
import com.movtery.zalithlauncher.plugins.driver.DriverPluginManager
import com.movtery.zalithlauncher.renderer.Renderers
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog
import org.lwjgl.glfw.CallbackBridge
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.function.BooleanSupplier

/** Explicit opt-in; no automated movement, setting changes, ranking or network access. */
class GameBenchmarkController(
    private val activity: Activity, private val host: FrameLayout, private val version: Version,
    private val eligible: BooleanSupplier, private val closeMenu: Runnable
) {
    private val ui=DesktopUi(activity)
    private fun tr(en:String,ru:String)=ui.tr(en,ru)
    private val store=BenchmarkRecordStore(VersionsManager.getZalithVersionPath(version))
    private val handler=Handler(Looper.getMainLooper())
    private var resumed=false
    private var run: BenchmarkRun?=null
    private var badge:TextView?=null
    private fun valid()=resumed&&!activity.isFinishing&&!activity.isDestroyed&&runCatching{eligible.asBoolean}.getOrDefault(false)
    private fun currentContext(): BenchmarkRun.Context {
        val plan=ModernGraphicsPolicy.getActivePlan()
        fun safe(raw:String)=raw.take(100).filter{!it.isISOControl()}
        return BenchmarkRun.Context(
            safe(runCatching{Renderers.getCurrentRenderer().getRendererName()}.getOrDefault("Unknown")),
            if(plan.preferSystemDriver) "Android system (plan)" else safe(runCatching{DriverPluginManager.getDriver().driver}.getOrDefault("Unknown")),
            plan.backend?:"Minecraft default",
            CallbackBridge.windowWidth,CallbackBridge.windowHeight,PerformancePreset.sessionMode().id,
            PerformancePreset.sessionPlan()?.revision.orEmpty()
        )
    }

    private val tick=object:Runnable {
        override fun run(){
            val active=run?:return
            if(!valid()){cancel(tr("Test cancelled: game inactive or recording started.","Тест отменён: игра неактивна или началась запись."));return}
            // Read the clock after the snapshot, so a concurrent native swap cannot be newer than the sample.
            val sample=FrameTelemetry.snapshot().copy(sampledAt=System.nanoTime())
            when(val state=active.update(sample,currentContext())){
                is BenchmarkRun.State.Warmup -> badge?.text=tr("Warmup","Прогрев")+": ${state.secondsLeft} s  ×"
                is BenchmarkRun.State.Running -> badge?.text=tr("Benchmark","Тест FPS")+": ${state.secondsLeft} s  ×"
                is BenchmarkRun.State.Failed -> {cancel(reason(state.reason));return}
                is BenchmarkRun.State.Completed -> {
                    clear()
                    val saved=store.save(state.result)
                    if(resumed&&!activity.isFinishing&&!activity.isDestroyed)showResult(state.result,saved)
                    return
                }
            }
            handler.postDelayed(this,100L)
        }
    }

    fun isRunning()=run!=null
    fun resume(){resumed=true}
    fun pause(){resumed=false;clear()}
    fun destroy(){pause()}
    fun open(){
        if(run!=null){
            PrismAlertDialog.Builder(activity).setTitle(tr("Benchmark in progress","Тест выполняется"))
                .setMessage(tr("Stop this run? Incomplete results won't be saved.","Остановить тест? Незавершённый результат не сохранится."))
                .setPositiveButton(tr("Stop","Остановить")){_,_->cancel(tr("Test stopped.","Тест остановлен."))}
                .setNegativeButton(android.R.string.cancel,null).show()
            return
        }
        val prior=store.read()
        val message=tr(
            "Enter a world first. Confirm the blocks and textures are visible and not corrupted. Keep recording off, use the same scene, resolution and game settings when repeating. After 5 seconds of warmup, real frame observations are collected for 60 seconds. Nothing is changed; only the last successful result is saved locally. Different timing sources are not directly comparable.",
            "Сначала войдите в мир. Убедитесь, что блоки и текстуры видны без артефактов. Выключите запись. Для повторного замера сохраняйте одну сцену, разрешение и настройки. После 5 секунд прогрева 60 секунд собираются реальные наблюдения кадров. Настройки не изменяются; сохраняется только последний успешный результат. Разные источники измерений напрямую не сравниваются.")
        val builder=PrismAlertDialog.Builder(activity).setTitle(tr("FPS benchmark","Тест производительности FPS"))
            .setMessage(message).setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(tr("Terrain visible — start","Блоки видны — начать")){_,_->
                if(valid()){closeMenu.run();begin()}else cancel(tr("Start a running world without recording first.","Сначала войдите в игровой мир и отключите запись."))
            }
        if(prior!=null)builder.setNeutralButton(tr("Last result","Результат")){_,_->showResult(prior.result,true,prior.savedAt)}
        builder.show()
    }

    private fun begin(){
        if(run!=null||!valid())return
        val context=currentContext()
        if(context.renderWidth<=0||context.renderHeight<=0){cancel(tr("Render dimensions unavailable.","Размер игровой поверхности недоступен."));return}
        FrameTelemetry.setBenchmarkEnabled(true)
        run=BenchmarkRun(context,System.nanoTime())
        badge=ui.text("…",13,DesktopUi.TEXT,true).apply{
            setPadding(ui.dp(10),ui.dp(5),ui.dp(10),ui.dp(5))
            background=ui.box(DesktopUi.SELECT,DesktopUi.BLUE,4)
            contentDescription=tr("Cancel benchmark","Отменить тест FPS")
            elevation=ui.dp(12).toFloat()
            setOnClickListener{cancel(tr("Test stopped.","Тест остановлен."))}
            minimumHeight=ui.dp(40)
        }
        host.addView(badge,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply{topMargin=ui.dp(6)})
        handler.post(tick)
    }

    private fun clear(){
        handler.removeCallbacks(tick)
        if(run!=null)FrameTelemetry.setBenchmarkEnabled(false)
        run=null
        badge?.let{host.removeView(it)};badge=null
    }

    private fun cancel(message:String){
        clear()
        if(resumed&&!activity.isFinishing&&!activity.isDestroyed)Toast.makeText(activity,message,Toast.LENGTH_LONG).show()
    }

    private fun reason(reason: BenchmarkRun.Reason)=when(reason){
        BenchmarkRun.Reason.CONDITIONS_CHANGED -> tr("Test cancelled: launch or resolution changed.","Тест отменён: изменились параметры запуска или разрешение.")
        BenchmarkRun.Reason.SOURCE_CHANGED -> tr("Test cancelled: frame timing source changed.","Тест отменён: изменился источник измерения кадров.")
        BenchmarkRun.Reason.UNAVAILABLE -> tr("No supported frame observations available.","Наблюдения кадров недоступны на этом пути рендеринга.")
        BenchmarkRun.Reason.INCOMPLETE -> tr("Test cancelled: missing or invalid observations.","Тест отменён: часть наблюдений пропущена или недостоверна.")
        BenchmarkRun.Reason.INSUFFICIENT -> tr("Test cancelled: insufficient or stalled frames.","Тест отменён: недостаточно кадров или рендер остановился.")
    }

    private fun showResult(result:BenchmarkRun.Result,saved:Boolean,savedAt:Long?=null){
        val source=when(result.source){
            FrameTelemetry.Source.SWAP -> tr("Completed GL swaps (not actual display presentation)","Завершённые GL-обмены (не момент показа на экране)")
            FrameTelemetry.Source.TEXTURE -> tr("Distinct TextureView updates (display-side estimate)","Уникальные обновления TextureView (оценка, не точная частота показа)")
            FrameTelemetry.Source.UNAVAILABLE -> tr("Unavailable","Недоступно")
        }
        fun fmt(value:Double)=String.format(Locale.US,"%.2f",value)
        val c=result.context
        val text=buildString{
            savedAt?.let{append(DateFormat.getDateTimeInstance().format(Date(it))+"\n")}
            append(tr("Terrain visible: user-confirmed","Блоки видны: подтверждено пользователем")+"\n")
            append(tr("Observation source","Источник измерений")+": "+source+"\n\n")
            append(tr("Observed FPS","Наблюдаемая частота FPS")+": "+fmt(result.observedFps)+"\n")
            result.lowOnePercentFps?.let { append(tr("1% low (slowest frames)","1% low (медленные кадры)")+": "+fmt(it)+" FPS\n") }
            append(tr("Median interval","Медианный интервал")+": "+fmt(result.medianMs)+" ms\n")
            append(tr("95th percentile interval","95-й процентиль интервала")+": "+fmt(result.p95Ms)+" ms\n")
            append(tr("Frames / intervals","Кадры / интервалы")+": ${result.frames} / ${result.intervals} (60 s)\n\n")
            append(tr("Launcher renderer","Рендерер лаунчера")+": ${c.renderer}\n")
            append(tr("Driver selection / plan","Выбор драйвера / план")+": ${c.driver}\n")
            append(tr("Backend plan","План графического API")+": ${c.backendPlan}\n")
            append(tr("Render size","Размер рендера")+": ${c.renderWidth} × ${c.renderHeight}\n")
            append(tr("Launch profile","Профиль запуска")+": ${c.profile}\n\n")
            append(if(saved)tr("Stored locally for this instance.","Сохранён локально для этой сборки.")else tr("Could not save result locally.","Не удалось сохранить результат локально."))
            append("\n"+tr("Only compare equivalent scenes, settings and timing sources. This is not GPU duration or a guarantee of screen refresh.","Сравнивайте лишь одинаковые сцены, настройки и источники измерений. Это не время работы GPU и не гарантия частоты обновления экрана."))
        }
        val resultDialog=PrismAlertDialog.Builder(activity).setTitle(tr("Benchmark result","Результат теста FPS"))
            .setMessage(text).setPositiveButton(android.R.string.ok,null)
        if(saved)resultDialog.setNeutralButton("Game Booster"){_,_->
            com.movtery.zalithlauncher.ui.dotcraft.PrismBoosterDialog.showForGame(activity,version)
        }
        resultDialog.show()
    }
}
