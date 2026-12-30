package com.movtery.zalithlauncher.feature.performance

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.feature.monitor.BenchmarkRecordStore
import com.movtery.zalithlauncher.feature.monitor.BenchmarkRun
import com.movtery.zalithlauncher.feature.monitor.FrameTelemetry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class)
class GameBoosterStoreTest {
    private val plan=SmartPerformanceAdvisor.suggest(SmartPerformanceAdvisor.Device(8192,2073600,false,false),
        PerformancePreset.Mode.MAXIMUM,2048,"test-revision")
    private fun record(time:Long,fps:Int,profile:String="off",revision:String="",source:FrameTelemetry.Source=FrameTelemetry.Source.SWAP,
                       width:Int=1920,driver:String="System Vulkan")=BenchmarkRecordStore.Record(time,
        BenchmarkRun.Result(source,fps*60,fps*60-1,fps.toDouble(),1000.0/fps,1200.0/fps,
            BenchmarkRun.Context("Zink",driver,"OPEN_GL",width,1080,profile,revision)))
    private val base=GameBoosterStore.Session(record(100,50),GameBoosterStore.Applied(GameBoosterStore.Profile("",""),
        GameBoosterStore.Profile(plan.mode.id,plan.encode()),200))

    @Test fun onlyFreshMatchingCompletedRunCanBeCompared(){
        val after=record(300,80,plan.mode.id,plan.revision,width=1280)
        assertNull(GameBoosterStore.rejection(base,after))
        val result=GameBoosterStore.delta(base.copy(after=after))!!
        assertEquals(30.0,result.fpsChange,0.001)
        assertEquals(60.0,result.fpsPercent,0.001)
        assertEquals(-9.0,result.p95Change,0.001)
        assertTrue(result.resolutionChanged)
        assertEquals(GameBoosterStore.Reject.NO_FRESH_RUN,GameBoosterStore.rejection(base,record(100,80,plan.mode.id,plan.revision)))
        assertEquals(GameBoosterStore.Reject.WRONG_PROFILE,GameBoosterStore.rejection(base,record(300,80,plan.mode.id,"old-revision")))
        assertEquals(GameBoosterStore.Reject.TIMING_SOURCE_CHANGED,GameBoosterStore.rejection(base,record(300,80,plan.mode.id,plan.revision,FrameTelemetry.Source.TEXTURE)))
        assertEquals(GameBoosterStore.Reject.GRAPHICS_PATH_CHANGED,GameBoosterStore.rejection(base,record(300,80,plan.mode.id,plan.revision,driver="Different")))
        assertNull(GameBoosterStore.delta(base.copy(after=record(100,80,plan.mode.id,plan.revision))))
    }
    @Test fun beforeAfterSnapshotSurvivesLatestBenchmarkReplacement(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val dir=File(app.cacheDir,"booster-store-test").apply{deleteRecursively();mkdirs()}
        try{
            val store=GameBoosterStore(dir);val latest=BenchmarkRecordStore(dir)
            val after=record(300,80,plan.mode.id,plan.revision)
            val comparison=base.copy(after=after)
            assertTrue(store.save(comparison));assertEquals(comparison,store.read())
            val unrelated=record(400,55)
            assertTrue(latest.save(unrelated.result,unrelated.savedAt))
            assertEquals(unrelated,latest.read())
            assertEquals(comparison,store.read())
            File(dir,"PrismBooster.json").writeText("{}")
            assertNull(store.read())
        }finally{dir.deleteRecursively()}
    }
}
