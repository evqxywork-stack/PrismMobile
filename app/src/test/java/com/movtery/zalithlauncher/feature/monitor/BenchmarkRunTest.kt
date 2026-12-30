package com.movtery.zalithlauncher.feature.monitor

import org.junit.Assert.*
import org.junit.Test

class BenchmarkRunTest {
    private val context=BenchmarkRun.Context("Zink","Android system","OPENGL",1920,1080,"balanced")
    private val start=1_000_000_000L
    private val step=100_000_000L
    private fun fill(ring:FrameTelemetry.Ring,base:Long,n:Int=5) {
        for(i in 1..n)ring.push(base+step*i/n)
    }

    @Test fun exactSixtySecondsAndNoDuplicateRingFrames(){
        val ring=FrameTelemetry.Ring()
        val run=BenchmarkRun(context,start)
        var state:BenchmarkRun.State=BenchmarkRun.State.Warmup(5)
        for(i in 1..650){
            val base=start+(i-1)*step
            fill(ring,base)
            state=run.update(ring.sample(FrameTelemetry.Source.SWAP,base+step),context)
            if(i==50)assertEquals(BenchmarkRun.State.Running(60),state)
        }
        val result=(state as BenchmarkRun.State.Completed).result
        assertEquals(3000,result.frames)
        assertEquals(2999,result.intervals)
        assertEquals(50.0,result.observedFps,0.0001)
        assertEquals(20.0,result.medianMs,0.0001)
        assertEquals(20.0,result.p95Ms,0.0001)
        assertEquals(50.0,result.lowOnePercentFps!!,0.0001)
        assertEquals(FrameTelemetry.Source.SWAP,result.source)
    }

    @Test fun failsIfSourceChangesOrHistoryIsOverwritten(){
        val ring=FrameTelemetry.Ring()
        val run=BenchmarkRun(context,start)
        fill(ring,start)
        assertTrue(run.update(ring.sample(FrameTelemetry.Source.SWAP,start+step),context) is BenchmarkRun.State.Warmup)
        assertEquals(BenchmarkRun.State.Failed(BenchmarkRun.Reason.SOURCE_CHANGED),
            run.update(ring.sample(FrameTelemetry.Source.TEXTURE,start+step*2),context))

        val ring2=FrameTelemetry.Ring()
        val run2=BenchmarkRun(context,start)
        for(i in 1..50){
            fill(ring2,start+(i-1)*step)
            run2.update(ring2.sample(FrameTelemetry.Source.TEXTURE,start+i*step),context)
        }
        fill(ring2,start+50*step,300)
        assertEquals(BenchmarkRun.State.Failed(BenchmarkRun.Reason.INCOMPLETE),
            run2.update(ring2.sample(FrameTelemetry.Source.TEXTURE,start+51*step),context))
    }

    @Test fun unavailableAndChangedResolutionNeverProduceResult(){
        val run=BenchmarkRun(context,start)
        assertEquals(BenchmarkRun.State.Failed(BenchmarkRun.Reason.UNAVAILABLE),run.update(
            FrameTelemetry.Sample(FrameTelemetry.Source.UNAVAILABLE,0,LongArray(0),start+BenchmarkRun.WARMUP_NS),context))
        val ring=FrameTelemetry.Ring()
        fill(ring,start)
        assertEquals(BenchmarkRun.State.Failed(BenchmarkRun.Reason.CONDITIONS_CHANGED),
            BenchmarkRun(context,start).update(ring.sample(FrameTelemetry.Source.SWAP,start+step),context.copy(renderWidth=1280)))
    }

    @Test fun stalledTextureSourceDoesNotReturnScore(){
        val run=BenchmarkRun(context,start)
        val ring=FrameTelemetry.Ring()
        for(i in 1..50){
            fill(ring,start+(i-1)*step)
            run.update(ring.sample(FrameTelemetry.Source.TEXTURE,start+i*step),context)
        }
        assertEquals(BenchmarkRun.State.Failed(BenchmarkRun.Reason.INSUFFICIENT),
            run.update(ring.sample(FrameTelemetry.Source.TEXTURE,start+81*step),context))
    }
}
