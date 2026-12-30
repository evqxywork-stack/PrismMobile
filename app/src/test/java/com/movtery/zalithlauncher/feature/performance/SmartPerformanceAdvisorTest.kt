package com.movtery.zalithlauncher.feature.performance

import com.movtery.zalithlauncher.feature.performance.PerformancePreset.Mode
import org.junit.Assert.*
import org.junit.Test

class SmartPerformanceAdvisorTest {
    @Test fun deviceBudgetAdaptsToMemoryAndPixelWorkload(){
        val low=SmartPerformanceAdvisor.Device(3072,2400L*1080,true,true)
        val high=SmartPerformanceAdvisor.Device(8192,2400L*1080,false,false)
        val maxLow=SmartPerformanceAdvisor.suggest(low,Mode.MAXIMUM,2048,"a")
        val maxHigh=SmartPerformanceAdvisor.suggest(high,Mode.MAXIMUM,2048,"b")
        assertTrue(maxLow.heapMiB<=1024)
        assertTrue(maxHigh.heapMiB>maxLow.heapMiB)
        assertTrue(maxHigh.heapMiB<=4096)
        assertTrue(maxHigh.renderChunks>=maxLow.renderChunks)
        assertTrue(maxHigh.resolutionCap>=maxLow.resolutionCap)
        val smaller=SmartPerformanceAdvisor.suggest(high.copy(pixels=1280L*720),Mode.BALANCED,2048,"c")
        val larger=SmartPerformanceAdvisor.suggest(high.copy(pixels=3200L*1440),Mode.BALANCED,2048,"d")
        assertTrue(smaller.resolutionCap>larger.resolutionCap)
        assertEquals(60,larger.fpsLimit)
        val quality=SmartPerformanceAdvisor.suggest(high,Mode.QUALITY,2048,"e")
        assertTrue(quality.renderChunks>maxHigh.renderChunks)
        assertTrue(quality.simulationChunks>=maxHigh.simulationChunks)
        assertTrue(quality.resolutionCap>=maxHigh.resolutionCap)
    }

    @Test fun planRoundTripsAndManualMemoryChangeTakesPriority(){
        val plan=SmartPerformanceAdvisor.suggest(SmartPerformanceAdvisor.Device(6144,2400L*1080,false,false),
            Mode.BALANCED,2048,"revision")
        assertEquals(plan,SmartPerformanceAdvisor.Plan.decode(plan.encode()))
        assertNull(SmartPerformanceAdvisor.Plan.decode("broken"))
        assertNull(SmartPerformanceAdvisor.Plan.decode(plan.copy(heapMiB=999999).encode()))
        assertEquals(plan.heapMiB,SmartPerformanceAdvisor.effectiveHeap(plan,2048))
        assertEquals(1536,SmartPerformanceAdvisor.effectiveHeap(plan,1536))
        assertEquals(2048,SmartPerformanceAdvisor.effectiveHeap(null,2048))
    }
}
