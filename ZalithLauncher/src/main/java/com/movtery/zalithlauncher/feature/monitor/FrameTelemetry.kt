package com.movtery.zalithlauncher.feature.monitor

import android.graphics.SurfaceTexture
import org.lwjgl.glfw.CallbackBridge

/** Real observations: swap completions or distinct Android TextureView buffer updates. */
object FrameTelemetry {
    enum class Source { SWAP, TEXTURE, UNAVAILABLE }
    data class Sample(val source:Source,val count:Long,val nanos:LongArray,val sampledAt:Long)
    data class Metrics(val source:Source,val fps:Double?,val latestMs:Double?,val intervals:List<Double>)
    const val CAPACITY=256

    /** Exact cumulative count with bounded chronological history, independent of sample frequency. */
    class Ring {
        private val data=LongArray(CAPACITY)
        private var head=0
        private var size=0
        private var total=0L
        @Synchronized fun clear(){head=0;size=0;total=0}
        @Synchronized fun push(nanos:Long) {
            if(nanos<=0)return
            if(size>0&&nanos<=data[(head+CAPACITY-1)%CAPACITY])return
            data[head]=nanos
            head=(head+1)%CAPACITY
            size=(size+1).coerceAtMost(CAPACITY);total++
        }
        @Synchronized fun sample(source:Source,now:Long)=Sample(source,total,
            LongArray(size){data[(head+CAPACITY-size+it)%CAPACITY]},now)
    }

    /** Measured FPS from counter delta divided by elapsed sample time. Graph shows actual intervals. */
    class Meter {
        private var previous:Sample?=null
        fun reset(){previous=null}
        fun measure(current:Sample):Metrics{
            val p=previous;previous=current
            if(current.source==Source.UNAVAILABLE)return Metrics(current.source,null,null,emptyList())
            val fps=if(p!=null&&p.source==current.source&&current.sampledAt>p.sampledAt&&current.count>=p.count)
                (current.count-p.count)*1e9/(current.sampledAt-p.sampledAt) else null
            val intervals=current.nanos.asList().zipWithNext{a,b->(b-a)/1e6}
                .filter{it>0&&it.isFinite()}.takeLast(96)
            // Do not display a stale frame duration during a stall.
            val latest=intervals.lastOrNull()?.takeIf{current.nanos.isNotEmpty()&&current.sampledAt>=current.nanos.last()&&current.sampledAt-current.nanos.last()<=2_000_000_000L}
            return Metrics(current.source,fps,latest,intervals)
        }
    }

    @Volatile private var enabled=false
    private var monitorRequested=false
    private var benchmarkRequested=false
    private var adaptiveRequested=false
    private val textureFrames=Ring()
    private var lastTexture:SurfaceTexture?=null
    private var lastBufferStamp=Long.MIN_VALUE
    private var nativeAvailable=false

    @JvmStatic @Synchronized fun setEnabled(value:Boolean){
        monitorRequested=value
        updateEnabled()
    }
    @Synchronized fun setBenchmarkEnabled(value:Boolean){
        benchmarkRequested=value
        updateEnabled()
    }
    @Synchronized fun setAdaptiveEnabled(value:Boolean){
        adaptiveRequested=value
        updateEnabled()
    }
    private fun updateEnabled(){
        val value=monitorRequested||benchmarkRequested||adaptiveRequested
        if(enabled==value)return
        enabled=value
        textureFrames.clear();lastTexture=null;lastBufferStamp=Long.MIN_VALUE
        nativeAvailable=runCatching{CallbackBridge.setFrameMonitorEnabled(value);true}.getOrDefault(false)
    }

    @JvmStatic fun noteTextureUpdate(surface:SurfaceTexture){
        if(!enabled)return
        val stamp=runCatching{surface.timestamp}.getOrDefault(0L)
        if(stamp<=0)return
        if(lastTexture!==surface){lastTexture=surface;lastBufferStamp=Long.MIN_VALUE}
        if(stamp==lastBufferStamp)return
        lastBufferStamp=stamp
        textureFrames.push(System.nanoTime())
    }

    /** Prefer the real native swap source. Vulkan may only expose actual TextureView frames. */
    fun snapshot(now:Long=System.nanoTime()):Sample{
        if(!enabled)return Sample(Source.UNAVAILABLE,0,LongArray(0),now)
        val raw=if(nativeAvailable)runCatching{CallbackBridge.getFrameMonitorSnapshot()}.getOrNull() else null
        if(raw!=null&&raw.size>1&&raw[0]>0)return Sample(Source.SWAP,raw[0],raw.copyOfRange(1,raw.size),now)
        val texture=textureFrames.sample(Source.TEXTURE,now)
        return if(texture.count>0)texture else Sample(Source.UNAVAILABLE,0,LongArray(0),now)
    }
}
