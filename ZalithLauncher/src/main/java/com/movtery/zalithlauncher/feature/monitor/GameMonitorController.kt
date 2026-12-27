package com.movtery.zalithlauncher.feature.monitor

import android.content.Context
import java.util.function.BooleanSupplier
import com.movtery.zalithlauncher.feature.recording.GameVideoRecorder
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.widget.Toast
import com.movtery.zalithlauncher.setting.Settings
import kotlin.math.roundToInt
import android.view.View
import android.widget.FrameLayout
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/** Activity-scoped monitoring, inactive in background or when switched off. */
class GameMonitorController(context:Context,private val host:FrameLayout){
    private val app=context.applicationContext
    private val ui=DesktopUi(context)
    private val view=GameMonitorView(context)
    private val handler=Handler(Looper.getMainLooper())
    private val meter=FrameTelemetry.Meter()
    private var resumed=false
    private var running=false
    private var executor:ScheduledExecutorService?=null
    private var generation=0
    @Volatile private var stats=GameMonitorStats.Values()
    private var options=GameMonitorSettings.options()
    private var mediaGate:BooleanSupplier?=null
    fun bindMediaActions(gate:BooleanSupplier,record:Runnable,replay:Runnable,save:Runnable){
        mediaGate=gate
        fun guarded(action:Runnable)=Runnable{
            if(running&&!moving&&options.reviewTools&&mediaGate?.asBoolean==true)action.run()
        }
        view.bindMediaActions(guarded(record),guarded(replay),guarded(save))
        view.setMediaAvailable(running&&gate.asBoolean)
    }
    fun updateMedia(state:GameVideoRecorder.State,seconds:Int,waiting:Boolean,saving:Boolean,summary:String){
        view.mediaState(state,seconds,waiting,saving,summary)
    }
    private var moving=false
    private var dragX=0f
    private var dragY=0f
    private var startX=0f
    private var startY=0f
    private val moveTimeout=Runnable{finishMove(false)}
    private val layoutListener=View.OnLayoutChangeListener{_,_,_,_,_,_,_,_,_->if(!moving)applyPosition()}
    private val edge=ui.dp(6)
    init{
        view.visibility=View.GONE
        // Outside the game Surface; screenshots/recording of the game surface remain clean.
        host.addView(view,FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.LEFT).apply{setMargins(edge,edge,edge,edge)})
        view.elevation=ui.dp(3).toFloat()
        host.addOnLayoutChangeListener(layoutListener)
        view.addOnLayoutChangeListener(layoutListener)
        view.setOnTouchListener{_,event->
            if(!moving)false
            else{
                when(event.actionMasked){
                    MotionEvent.ACTION_DOWN->{dragX=event.rawX;dragY=event.rawY;startX=view.translationX;startY=view.translationY}
                    MotionEvent.ACTION_MOVE->{
                        view.translationX=(startX+event.rawX-dragX).coerceIn(0f,maxX())
                        view.translationY=(startY+event.rawY-dragY).coerceIn(0f,maxY())
                    }
                    MotionEvent.ACTION_UP->finishMove(true)
                    MotionEvent.ACTION_CANCEL->finishMove(false)
                }
                true
            }
        }
    }
    private val tick=object:Runnable{
        override fun run(){
            if(!running)return
            view.setMediaAvailable(mediaGate?.asBoolean==true)
            view.update(meter.measure(FrameTelemetry.snapshot()),stats,options)
            handler.postDelayed(this,options.intervalMs.toLong())
        }
    }
    fun resume(){resumed=true;refresh()}
    fun pause(){resumed=false;stop()}
    fun destroy(){pause();host.removeOnLayoutChangeListener(layoutListener);view.removeOnLayoutChangeListener(layoutListener);host.removeView(view)}
    private fun maxX()=(host.width-host.paddingLeft-host.paddingRight-view.width-edge*2).coerceAtLeast(0).toFloat()
    private fun maxY()=(host.height-host.paddingTop-host.paddingBottom-view.height-edge*2).coerceAtLeast(0).toFloat()
    private fun applyPosition(){
        view.translationX=maxX()*options.x/1000f
        view.translationY=maxY()*options.y/1000f
    }
    fun beginMove(){
        if(!running)return
        moving=true;view.setMoveInProgress(true);view.isClickable=true;view.alpha=1f
        view.elevation=ui.dp(12).toFloat()
        Toast.makeText(host.context,ui.tr("Drag the monitor to its new position","Перетащите монитор в нужное место"),Toast.LENGTH_SHORT).show()
        handler.removeCallbacks(moveTimeout);handler.postDelayed(moveTimeout,15000L)
    }
    private fun finishMove(save:Boolean){
        if(!moving)return
        moving=false;view.setMoveInProgress(false);handler.removeCallbacks(moveTimeout)
        view.isClickable=false;view.elevation=ui.dp(3).toFloat()
        if(save){
            val x=if(maxX()>0)(view.translationX/maxX()*1000).roundToInt().coerceIn(0,1000)else options.x
            val y=if(maxY()>0)(view.translationY/maxY()*1000).roundToInt().coerceIn(0,1000)else options.y
            Settings.Manager.put(GameMonitorSettings.positionX.key,x).put(GameMonitorSettings.positionY,y).save()
            options=GameMonitorSettings.options()
        }
        view.alpha=options.opacityPercent/100f;applyPosition()
    }
    fun refresh(){
        val old=options;options=GameMonitorSettings.options()
        view.setMonitorScale(options.scalePercent)
        if(!moving){view.alpha=options.opacityPercent/100f;applyPosition()}
        if(!resumed||!options.enabled){stop();return}
        if(running && old.copy(scalePercent=options.scalePercent,opacityPercent=options.opacityPercent,x=options.x,y=options.y)==options)return
        if(!running){
            running=true;meter.reset();stats=GameMonitorStats.Values()
            FrameTelemetry.setEnabled(true)
            view.visibility=View.VISIBLE
            scheduleStats()
        }else if(old.memory!=options.memory||old.temperature!=options.temperature){
            stats=GameMonitorStats.Values();scheduleStats()
        }
        handler.removeCallbacks(tick);handler.post(tick)
    }
    private fun scheduleStats(){
        executor?.shutdownNow();executor=null
        val runId=++generation
        val wanted=options
        if(!wanted.memory&&!wanted.temperature)return
        executor=Executors.newSingleThreadScheduledExecutor{r->Thread(r,"Prism-monitor-stats").apply{isDaemon=true}}
        executor?.scheduleWithFixedDelay({
            val reading=GameMonitorStats.read(app,wanted.memory,wanted.temperature)
            handler.post{if(running&&generation==runId)stats=reading}
        },0L,3L,TimeUnit.SECONDS)
    }
    private fun stop(){
        finishMove(false)
        if(running)FrameTelemetry.setEnabled(false)
        running=false;generation++;handler.removeCallbacks(tick)
        executor?.shutdownNow();executor=null
        view.setMediaAvailable(false);view.visibility=View.GONE;meter.reset()
    }
}
