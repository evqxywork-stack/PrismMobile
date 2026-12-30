package com.movtery.zalithlauncher.feature.performance

import org.junit.Assert.*
import org.junit.Test

class AdaptiveFpsPolicyTest {
    private val cool=AdaptiveFpsPolicy.Thermal.COOL
    private val hot=AdaptiveFpsPolicy.Thermal.SEVERE
    private fun observe(policy:AdaptiveFpsPolicy,time:Int,fps:Double?,thermal:AdaptiveFpsPolicy.Thermal=cool,floor:Int=50) =
        policy.observe(time*1_000_000_000L,fps,60,thermal,floor)

    @Test fun sustainedLowFpsChangesRealScaleWithHysteresisAndCooldown(){
        val p=AdaptiveFpsPolicy()
        assertNull(observe(p,2,42.0));assertNull(observe(p,4,42.0))
        assertEquals(AdaptiveFpsPolicy.Adjustment(90,AdaptiveFpsPolicy.Reason.FPS_LOW),observe(p,6,42.0))
        for(t in listOf(8,10,12,14,16))assertNull(observe(p,t,42.0))
        assertEquals(80,observe(p,18,42.0)?.percent)
        assertEquals(80,p.percent)
        for(t in 20..50 step 2)assertNull(observe(p,t,42.0,floor=80))
        assertEquals(80,p.percent)
    }

    @Test fun severeHeatLowersDespiteTargetFpsAndBlocksRecoveryUntilCool(){
        val p=AdaptiveFpsPolicy()
        assertNull(observe(p,2,60.0,hot))
        assertEquals(AdaptiveFpsPolicy.Adjustment(90,AdaptiveFpsPolicy.Reason.HEAT),observe(p,4,60.0,hot))
        for(t in 6..36 step 2)assertNull(observe(p,t,60.0,AdaptiveFpsPolicy.Thermal.MODERATE))
        for(t in 38..50 step 2)assertNull(observe(p,t,60.0,cool))
        assertEquals(AdaptiveFpsPolicy.Adjustment(95,AdaptiveFpsPolicy.Reason.STABLE),observe(p,52,60.0,cool))
    }

    @Test fun missingOrPausedMeasurementsNeverActLikeSlowFrames(){
        val p=AdaptiveFpsPolicy()
        observe(p,2,10.0);observe(p,4,10.0);assertNull(observe(p,6,null))
        observe(p,8,10.0);observe(p,10,10.0);p.suspendMeasurements()
        assertNull(observe(p,12,10.0));assertNull(observe(p,14,0.0));assertNull(observe(p,16,Double.NaN))
        assertEquals(100,p.percent)
    }

    @Test fun fpsTargetRespectsGameCapAndVsyncAndSafeGuiFloor(){
        assertEquals(60,AdaptiveFpsPolicy.effectiveTarget(120,60,null))
        assertEquals(59,AdaptiveFpsPolicy.effectiveTarget(90,260,59.94f))
        assertEquals(90,AdaptiveFpsPolicy.effectiveTarget(90,0,null))
        assertEquals(50,AdaptiveFpsPolicy.minimumScale(1920,1080,50))
        assertEquals(80,AdaptiveFpsPolicy.minimumScale(600,300,50))
        assertEquals(100,AdaptiveFpsPolicy.minimumScale(480,240,50))
        assertEquals(90,AdaptiveFpsPolicy.minimumScale(1920,1080,90))
    }
}
