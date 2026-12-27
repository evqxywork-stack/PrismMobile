package com.movtery.zalithlauncher.feature.recording

import android.content.Context
import android.media.MediaFormat
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog

/** Persist requested recording ceilings, not claims about the hardware encoder.
 * A session snapshots these values; game rendering size/scale never changes here. */
internal data class RecordingQuality(val resolution:Int=1080, val bitrate:Int=0,
                                     val codec:String="auto", val audioPercent:Int=100) {
    val pixelLimit:Long get()=when(resolution){360->640L*360;540->960L*540;720->1280L*720;else->1920L*1080}
    val requestedBits:Int? get()=bitrate.takeIf{it>0}?.times(1_000_000)
    fun codecPriority(mime:String):Int = when(codec){
        "hevc" -> if(mime==MediaFormat.MIMETYPE_VIDEO_HEVC)0 else 1
        "avc" -> if(mime==MediaFormat.MIMETYPE_VIDEO_AVC)0 else 1
        else -> 0
    }

    /** Replay is always constrained by the existing ring's bitrate and 720p budget. */
    fun bitRate(pixels:Long,fps:Int,replayBudget:Int,lower:Int,upper:Int):Int{
        val auto=(pixels*fps/8).coerceIn(250_000L,40_000_000L).toInt()
        return minOf(requestedBits?:auto,replayBudget).coerceIn(lower,upper)
    }

    companion object {
        internal val resolutions=listOf(360,540,720,1080)
        internal val bitrates=listOf(0,2,4,8,12,20,30,40)
        internal val codecs=listOf("auto","avc","hevc")
        internal val gains=listOf(0,25,50,75,100)
        fun from(context:Context):RecordingQuality {
            val p=context.getSharedPreferences("prism_recording",Context.MODE_PRIVATE)
            fun int(key:String,valid:List<Int>,fallback:Int)=runCatching{p.getInt(key,fallback)}.getOrDefault(fallback).takeIf{it in valid}?:fallback
            return RecordingQuality(int("quality_resolution",resolutions,1080),int("quality_bitrate",bitrates,0),
                runCatching{p.getString("quality_codec","auto")}.getOrNull()?.takeIf{it in codecs}?:"auto",
                int("quality_audio_percent",gains,100))
        }
    }
}

class RecordingQualityControl private constructor(context:Context, anchor:TextView){
    private val controls=mutableListOf<Button>()
    init {
        val ui=DesktopUi(context)
        val prefs=context.getSharedPreferences("prism_recording",Context.MODE_PRIVATE)
        val parent=anchor.parent as LinearLayout
        val group=LinearLayout(context).apply {
            orientation=LinearLayout.VERTICAL
            addView(ui.text(ui.tr("Video quality","Качество видеозаписи"),13,DesktopUi.TEXT,true))
        }
        parent.addView(group,parent.indexOfChild(anchor)+1,LinearLayout.LayoutParams(-1,-2).apply{topMargin=ui.dp(6);bottomMargin=ui.dp(6)})
        fun <T> choose(title:String, values:List<T>, labels:List<String>, current:()->T, save:(T)->Unit){
            fun label()=title+": "+labels[values.indexOf(current()).coerceAtLeast(0)]+" ▾"
            lateinit var button:Button
            button=ui.addButton(group,label()){
                if(!button.isEnabled)return@addButton
                PrismAlertDialog.Builder(context).setTitle(title)
                    .setSingleChoiceItems(labels.toTypedArray(),values.indexOf(current())){dialog,index->
                        if(button.isEnabled){save(values[index]);button.text=label()}
                        dialog.dismiss()
                    }.setNegativeButton(android.R.string.cancel,null).show()
            }.apply{contentDescription=title}
            controls.add(button)
        }
        val auto=ui.tr("Automatic","Автоматически")
        choose(ui.tr("Recording resolution ceiling","Разрешение записи (предел)"),
            RecordingQuality.resolutions,RecordingQuality.resolutions.map{"${it}p"},
            {RecordingQuality.from(context).resolution},{prefs.edit().putInt("quality_resolution",it).apply()})
        choose(ui.tr("Video bitrate","Битрейт видео"),RecordingQuality.bitrates,
            RecordingQuality.bitrates.map{if(it==0)auto else "$it "+ui.tr("Mb/s","Мбит/с")},
            {RecordingQuality.from(context).bitrate},{prefs.edit().putInt("quality_bitrate",it).apply()})
        choose(ui.tr("Preferred encoder","Предпочитаемый кодек"),RecordingQuality.codecs,
            listOf(auto,"H.264 / AVC","H.265 / HEVC"),{RecordingQuality.from(context).codec},
            {prefs.edit().putString("quality_codec",it).apply()})
        choose(ui.tr("Recorded game audio volume","Громкость звука в записи"),RecordingQuality.gains,
            RecordingQuality.gains.map{"$it%"},{RecordingQuality.from(context).audioPercent},
            {prefs.edit().putInt("quality_audio_percent",it).apply()})
        ui.line(group,ui.tr("Changes apply to the next capture. Device/codec limits may adjust FPS, dimensions, bitrate or codec. Replay is still limited to 720p/30 FPS. Volume changes the captured track only (0% mutes it).",
            "Для следующей записи. Возможности устройства могут изменить FPS, размер, битрейт или кодек. Повтор ограничен 720p/30 FPS. Громкость меняет только записываемую дорожку (0% — беззвучная)."))
    }
    fun setEnabled(enabled:Boolean){controls.forEach{it.isEnabled=enabled}}
    companion object {
        @JvmStatic fun attach(context:Context, anchor:TextView)=RecordingQualityControl(context,anchor)
    }
}
