package com.movtery.zalithlauncher.feature.monitor

import android.content.Context
import android.widget.Button
import com.movtery.zalithlauncher.feature.recording.GameVideoRecorder
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.widget.LinearLayout
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Lightweight Prism overlay. No click listeners: game touches pass through it. */
class GameMonitorView(context:Context):LinearLayout(context){
    private val ui=DesktopUi(context)
    private val title=ui.text(ui.tr("Performance","Производительность"),12,DesktopUi.TEXT,true)
    private val fps=ui.text("",13,DesktopUi.GREEN,true)
    private val frame=ui.text("",11,DesktopUi.MUTED)
    private val graph=FrameGraph(context)
    private val ram=ui.text("",11,DesktopUi.TEXT)
    private val temp=ui.text("",11,DesktopUi.TEXT)
    private var compact=false
    private var reviewRequested=false
    private var mediaAvailable=false
    private var moveInProgress=false
    private val media=ui.col()
    private val mediaStatus=ui.text("",10,DesktopUi.MUTED)
    private var recordAction:Runnable?=null
    private var replayAction:Runnable?=null
    private var saveAction:Runnable?=null
    private var mediaState=GameVideoRecorder.State.IDLE
    private var mediaReplay=0
    private var mediaBusy=false
    private var mediaSaving=false
    private val recordButton=ui.button(ui.tr("Record","Запись")){if(recordButtonReady())recordAction?.run()}
    private val replayButton=ui.button(ui.tr("Replay","Повтор")){if(replayButtonReady())replayAction?.run()}
    private val saveButton=ui.button(ui.tr("Save replay","Сохранить повтор")){if(saveButtonReady())saveAction?.run()}
    private fun allowedMedia()=reviewRequested&&mediaAvailable&&!moveInProgress&&recordAction!=null
    private fun recordButtonReady()=allowedMedia()&&!mediaBusy&&mediaReplay==0&&mediaState in listOf(GameVideoRecorder.State.IDLE,GameVideoRecorder.State.RECORDING)
    private fun replayButtonReady()=allowedMedia()&&!mediaBusy&&(mediaState==GameVideoRecorder.State.IDLE || mediaReplay>0&&mediaState==GameVideoRecorder.State.RECORDING)
    private fun saveButtonReady()=allowedMedia()&&!mediaBusy&&!mediaSaving&&mediaReplay>0&&mediaState==GameVideoRecorder.State.RECORDING

    fun bindMediaActions(record:Runnable,replay:Runnable,save:Runnable){
        recordAction=record;replayAction=replay;saveAction=save
        refreshMedia()
    }
    fun setMediaAvailable(allowed:Boolean){
        if(mediaAvailable!=allowed){mediaAvailable=allowed;refreshMedia()}
    }
    fun setMoveInProgress(moving:Boolean){moveInProgress=moving;refreshMedia()}
    fun mediaState(state:GameVideoRecorder.State,replay:Int,busy:Boolean,saving:Boolean,status:String){
        mediaState=state;mediaReplay=replay;mediaBusy=busy;mediaSaving=saving
        mediaStatus.text=status;mediaStatus.visibility=if(status.isBlank())View.GONE else View.VISIBLE
        refreshMedia()
    }
    private fun refreshMedia(){
        val visible=reviewRequested && mediaAvailable && recordAction!=null
        media.visibility=if(visible)View.VISIBLE else View.GONE
        recordButton.isEnabled=recordButtonReady();recordButton.isClickable=recordButtonReady()
        replayButton.isEnabled=replayButtonReady();replayButton.isClickable=replayButtonReady()
        saveButton.isEnabled=saveButtonReady();saveButton.isClickable=saveButtonReady()
        recordButton.text=if(mediaState==GameVideoRecorder.State.RECORDING&&mediaReplay==0)ui.tr("Stop","Стоп")else ui.tr("Record","Запись")
        replayButton.text=if(mediaReplay>0)ui.tr("Stop replay","Стоп повтора")else ui.tr("Replay","Повтор")
        saveButton.visibility=if(mediaReplay>0)View.VISIBLE else View.GONE
        saveButton.text=if(mediaSaving)ui.tr("Saving…","Сохранение…")else ui.tr("Save replay","Сохранить повтор")
    }
    private var requestedPercent=100
    private var appliedScale=1f
    init{
        orientation=VERTICAL
        background=ui.box(0xDB181B1D.toInt(),DesktopUi.EDGE,2)
        setPadding(ui.dp(7),ui.dp(5),ui.dp(7),ui.dp(5))
        isClickable=false;isFocusable=false
        addView(title);addView(fps);addView(frame)
        addView(graph,LayoutParams(-1,ui.dp(43)).apply{topMargin=ui.dp(4);bottomMargin=ui.dp(3)})
        addView(ram);addView(temp)
        // Only these opt-in command buttons consume touches; graph/text pass through.
        val commandRow=ui.row()
        listOf(recordButton,replayButton).forEachIndexed{i,button->
            button.minimumHeight=ui.dp(48);button.minWidth=ui.dp(48);button.setPadding(ui.dp(3),ui.dp(3),ui.dp(3),ui.dp(3))
            commandRow.addView(button,LayoutParams(0,-2,1f).apply{if(i==0)marginEnd=ui.dp(3)})
        }
        saveButton.minimumHeight=ui.dp(48);saveButton.setPadding(ui.dp(3),ui.dp(3),ui.dp(3),ui.dp(3))
        media.addView(mediaStatus,LayoutParams(-1,-2))
        media.addView(commandRow,LayoutParams(-1,-2))
        media.addView(saveButton,LayoutParams(-1,-2).apply{topMargin=ui.dp(3)})
        addView(media,LayoutParams(-1,-2).apply{topMargin=ui.dp(4)})
        media.visibility=View.GONE
        update(FrameTelemetry.Metrics(FrameTelemetry.Source.UNAVAILABLE,null,null,emptyList()),GameMonitorStats.Values(),
            GameMonitorSettings.Options(true,true,true,true,500))
    }

    /** Scale layout, text and chart together, without transforming touch coordinates. */
    fun setMonitorScale(percent:Int){
        val next=GameMonitorSettings.normalizedScale(percent)
        if(requestedPercent==next)return
        requestedPercent=next
        requestLayout()
    }

    private fun applyScale(scale:Float){
        if(appliedScale==scale)return
        appliedScale=scale
        fun d(value:Int)=(ui.dp(value)*scale).roundToInt().coerceAtLeast(1)
        title.textSize=12f*scale
        fps.textSize=13f*scale
        frame.textSize=11f*scale
        ram.textSize=11f*scale
        temp.textSize=11f*scale
        setPadding(d(7),d(5),d(7),d(5))
        graph.layoutParams=(graph.layoutParams as LayoutParams).apply{
            height=d(43);topMargin=d(4);bottomMargin=d(3)
        }
        graph.scale=scale
        graph.invalidate()
    }

    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int){
        val base=ui.dp(if(compact)106 else 222).coerceAtLeast(1)
        val mode=MeasureSpec.getMode(widthMeasureSpec)
        val limit=MeasureSpec.getSize(widthMeasureSpec)
        val preferred=requestedPercent/100f
        var scale=if(mode==MeasureSpec.UNSPECIFIED)preferred else min(preferred,limit.toFloat()/base)
        scale=scale.coerceAtLeast(0.01f)
        fun measureAt(value:Float){
            applyScale(value)
            val preferredWidth=(base*value).roundToInt().coerceAtLeast(1)
            // Do not shrink the real touch targets along with the decorative text.
            val mediaMin=if(media.visibility==View.VISIBLE)ui.dp(160) else 0
            val wanted=max(preferredWidth,mediaMin)
            val width=if(mode==MeasureSpec.EXACTLY)limit else if(mode==MeasureSpec.AT_MOST)min(wanted,limit) else wanted
            super.onMeasure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED))
        }
        measureAt(scale)
        val heightLimit=MeasureSpec.getSize(heightMeasureSpec)
        if(MeasureSpec.getMode(heightMeasureSpec)!=MeasureSpec.UNSPECIFIED && measuredHeight>heightLimit && heightLimit>0){
            scale=(scale*heightLimit/measuredHeight).coerceAtLeast(0.01f)
            measureAt(scale)
        }
        // Parent constraints still win when a tiny/multi-window viewport cannot fit all content.
        setMeasuredDimension(measuredWidth,resolveSize(measuredHeight,heightMeasureSpec))
    }

    fun update(m:FrameTelemetry.Metrics,s:GameMonitorStats.Values,o:GameMonitorSettings.Options){
        setMonitorScale(o.scalePercent)
        if(compact!=o.compact){compact=o.compact;requestLayout()}
        val wantedReview=o.reviewTools&&!compact
        if(reviewRequested!=wantedReview){reviewRequested=wantedReview;refreshMedia()}
        val color=when(o.accent){1->DesktopUi.BLUE;2->0xFFF2C665.toInt();3->DesktopUi.TEXT;else->DesktopUi.GREEN}
        fps.setTextColor(color);graph.highlight=if(o.accent==0)DesktopUi.BLUE else color
        title.visibility=if(compact)View.GONE else View.VISIBLE
        frame.visibility=if(compact)View.GONE else View.VISIBLE
        val source=when(m.source){
            FrameTelemetry.Source.SWAP->ui.tr("swaps","обмены")
            FrameTelemetry.Source.TEXTURE->ui.tr("TextureView updates","кадры TextureView")
            FrameTelemetry.Source.UNAVAILABLE->ui.tr("unavailable / waiting","нет данных / ожидание")
        }
        val n=m.fps?.let{String.format(Locale.US,"%.0f",it)}?:"—"
        fps.text=if(compact) "$n FPS"+if(m.source==FrameTelemetry.Source.TEXTURE)" · TV" else "" else "$n FPS · $source"
        frame.text=ui.tr("Frame interval","Интервал кадров")+": "+(m.latestMs?.let{String.format(Locale.US,"%.1f ms",it)}?:"—")
        graph.visibility=if(o.graph)View.VISIBLE else View.GONE
        if(o.graph)graph.values(m.intervals)
        fun fmt(value:Long?)=value?.toString()?:"—"
        ram.visibility=if(o.memory)View.VISIBLE else View.GONE
        ram.text=ui.tr("Game process PSS","ОЗУ процесса PSS")+": ${fmt(s.pssMiB)} MiB\n"+
                ui.tr("Device available / total","Свободно / всего")+": ${fmt(s.freeMiB)} / ${fmt(s.totalMiB)} MiB"
        temp.visibility=if(o.temperature)View.VISIBLE else View.GONE
        val battery=s.batteryC?.let{String.format(Locale.US,"%.1f °C",it)}?:ui.tr("unavailable","нет данных")
        val thermal=when(s.thermalStatus){
            0->ui.tr("none reported","не сообщается")
            1->ui.tr("light","лёгкий")
            2->ui.tr("moderate","умеренный")
            3->ui.tr("severe","сильный")
            4->ui.tr("critical","критический")
            5->ui.tr("emergency","аварийный")
            6->ui.tr("shutdown","выключение")
            else->ui.tr("unavailable","нет данных")
        }
        temp.text=ui.tr("Battery","Батарея")+": $battery\n"+ui.tr("Thermal status","Термостатус")+": $thermal"
        contentDescription=listOf("$n FPS · $source",if(!compact)frame.text else "",if(o.memory)ram.text else "",if(o.temperature)temp.text else "").joinToString("\n")
    }

    private class FrameGraph(context:Context):View(context){
        private val ui=DesktopUi(context)
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        private val path=Path()
        var scale=1f
        var highlight=DesktopUi.BLUE
        private var samples=emptyList<Double>()
        fun values(data:List<Double>){samples=data.takeLast(96);invalidate()}
        override fun onDraw(canvas:Canvas){
            super.onDraw(canvas)
            val w=width.toFloat();val h=height.toFloat()
            if(w<=0||h<=0)return
            canvas.drawColor(0x99101315.toInt())
            val maxValue=samples.maxOrNull()?:0.0
            val top=max(33.3,min(250.0,maxValue))
            fun y(v:Double)=(h-2)-(v.coerceIn(0.0,top)/top*(h-4)).toFloat()
            paint.color=DesktopUi.EDGE;paint.strokeWidth=1f;paint.style=Paint.Style.STROKE
            canvas.drawLine(1f,y(16.7),w-1,y(16.7),paint)
            canvas.drawLine(1f,y(33.3),w-1,y(33.3),paint)
            if(samples.size>=2){
                paint.color=highlight;paint.strokeWidth=(ui.dp(1)*scale).coerceAtLeast(1f);path.reset()
                for((i,ms) in samples.withIndex()){
                    val x=1+(w-2)*i/(samples.size-1)
                    if(i==0)path.moveTo(x,y(ms))else path.lineTo(x,y(ms))
                }
                canvas.drawPath(path,paint)
            }
            paint.style=Paint.Style.FILL;paint.color=DesktopUi.MUTED
            paint.textSize=ui.dp(10)*scale
            val label=if(samples.isEmpty())"—" else "${top.toInt()}${if(maxValue>top)"+" else ""} ms"
            canvas.drawText(label,ui.dp(3)*scale,ui.dp(11)*scale,paint)
        }
    }
}
