package com.movtery.zalithlauncher.feature.monitor

import org.junit.Assert.*
import org.junit.Test

class FrameTelemetryTest {
    @Test fun fpsIsCounterDeltaOverObservedTimeNotScreenRefreshRate(){
        val meter=FrameTelemetry.Meter()
        val a=FrameTelemetry.Sample(FrameTelemetry.Source.SWAP,100,longArrayOf(990_000_000L,1_000_000_000L),1_000_000_000L)
        assertNull(meter.measure(a).fps)
        val b=FrameTelemetry.Sample(FrameTelemetry.Source.SWAP,160,longArrayOf(1_470_000_000L,1_480_000_000L,1_500_000_000L),1_500_000_000L)
        val measured=meter.measure(b)
        assertEquals(120.0,measured.fps!!,.0001)
        assertEquals(listOf(10.0,20.0),measured.intervals)
        assertEquals(20.0,measured.latestMs!!,.0001)
        val stalled=meter.measure(b.copy(sampledAt=4_000_000_000L))
        assertEquals(0.0,stalled.fps!!,.0001)
        assertNull(stalled.latestMs)
    }

    @Test fun ringPreservesRealTotalEvenWhenMoreFramesThanHistory(){
        val ring=FrameTelemetry.Ring()
        for(i in 1..1200)ring.push(i*1_000_000L)
        ring.push(1_200_000_000L) // repeat ignored
        val s=ring.sample(FrameTelemetry.Source.TEXTURE,1_200_000_000L)
        assertEquals(1200L,s.count)
        assertEquals(FrameTelemetry.CAPACITY,s.nanos.size)
        assertEquals(945_000_000L,s.nanos.first())
        assertEquals(1_200_000_000L,s.nanos.last())
        ring.clear()
        assertEquals(0L,ring.sample(FrameTelemetry.Source.TEXTURE,2_000_000_000L).count)
    }

    @Test fun unsupportedAndSwitchingSourcesDoNotInventNumbers(){
        val meter=FrameTelemetry.Meter()
        assertNull(meter.measure(FrameTelemetry.Sample(FrameTelemetry.Source.UNAVAILABLE,0,LongArray(0),100L)).fps)
        assertNull(meter.measure(FrameTelemetry.Sample(FrameTelemetry.Source.TEXTURE,30,longArrayOf(100L),200L)).fps)
        assertNull(meter.measure(FrameTelemetry.Sample(FrameTelemetry.Source.SWAP,200,longArrayOf(300L),300L)).fps)
        assertNull(meter.measure(FrameTelemetry.Sample(FrameTelemetry.Source.SWAP,1,longArrayOf(400L),400L)).fps)
    }

    @Test fun batteryTemperatureUsesTenthsAndUnsupportedIsNull(){
        assertEquals(37.4,GameMonitorStats.batteryTemperature(374)!!,.001)
        assertEquals(-2.5,GameMonitorStats.batteryTemperature(-25)!!,.001)
        assertNull(GameMonitorStats.batteryTemperature(null))
        assertNull(GameMonitorStats.batteryTemperature(Int.MIN_VALUE))
        assertNull(GameMonitorStats.batteryTemperature(99999))
    }
}
