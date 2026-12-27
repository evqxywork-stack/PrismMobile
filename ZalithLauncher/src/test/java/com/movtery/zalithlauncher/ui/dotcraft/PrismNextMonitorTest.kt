package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.os.PowerManager
import com.movtery.zalithlauncher.feature.monitor.BenchmarkRecordStore
import com.movtery.zalithlauncher.feature.monitor.BenchmarkRun
import com.movtery.zalithlauncher.feature.monitor.FrameTelemetry
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class)
class PrismNextMonitorTest {
    @Test fun memoryShowsAvailableNotUsedAndRejectsImpossibleCounters() {
        val memory=PrismNextMonitor.normalizeMemory(2147483648L,8589934592L)!!
        assertEquals(25,memory.availablePercent)
        assertEquals("2.0 / 8.0 GiB",PrismNextMonitor.formatMemory(memory,Locale.US))
        assertEquals("2,0 / 8,0 GiB",PrismNextMonitor.formatMemory(memory,Locale.forLanguageTag("ru")))
        assertNull(PrismNextMonitor.normalizeMemory(-1,100))
        assertNull(PrismNextMonitor.normalizeMemory(101,100))
        assertNull(PrismNextMonitor.normalizeMemory(0,0))
    }
    @Test fun temperatureRequiresPresentBatteryAndValidTenths() {
        assertEquals(34.1f,PrismNextMonitor.normalizeBattery(341,true)!!,0.01f)
        assertNull(PrismNextMonitor.normalizeBattery(Int.MIN_VALUE,true))
        assertNull(PrismNextMonitor.normalizeBattery(320,false))
        assertNull(PrismNextMonitor.normalizeBattery(1001,true))
        assertEquals("Unknown",PrismNextMonitor.thermalLabel(null,false))
        assertEquals("Нет данных",PrismNextMonitor.thermalLabel(99,true))
        assertEquals("Severe",PrismNextMonitor.thermalLabel(PowerManager.THERMAL_STATUS_SEVERE,false))
    }
    @Test fun reportedGpuCapabilitiesAreDecodedWithoutGuessingModel() {
        val value=PrismNextMonitor.ApiCapabilities((3 shl 16) or 2,(1 shl 22) or (3 shl 12) or 4)
        assertEquals("OpenGL ES 3.2 · Vulkan 1.3.4",PrismNextMonitor.capabilityLabel(value,false))
        assertEquals("Нет данных",PrismNextMonitor.capabilityLabel(PrismNextMonitor.ApiCapabilities(null,null),true))
    }
    @Test fun noBenchmarkDoesNotShowZeroOrFakeFps() {
        assertEquals("No saved measurement",PrismNextMonitor.fpsLabel(null,Locale.US,false))
        assertEquals("Нет замера",PrismNextMonitor.fpsLabel(null,Locale.forLanguageTag("ru"),true))
        val data=BenchmarkRun.Result(FrameTelemetry.Source.SWAP,3600,3599,60.0,16.0,18.0,
            BenchmarkRun.Context("Zink","System Vulkan","OpenGL",1920,1080,"balanced"))
        val record=BenchmarkRecordStore.Record(1735000000000L,data)
        assertTrue(PrismNextMonitor.fpsLabel(record,Locale.US,false).startsWith("60.0 FPS · "))
        assertTrue(PrismNextMonitor.fpsLabel(record,Locale.forLanguageTag("ru"),true).startsWith("60,0 FPS · "))
        assertEquals("No saved measurement",PrismNextMonitor.fpsLabel(record.copy(result=data.copy(observedFps=Double.NaN)),Locale.US,false))
    }
}
