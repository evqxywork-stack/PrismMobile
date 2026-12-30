package com.movtery.zalithlauncher.feature.mobile

import com.movtery.zalithlauncher.feature.performance.PerformanceOptions
import com.movtery.zalithlauncher.feature.performance.SmartPerformanceAdvisor
import com.movtery.zalithlauncher.feature.transfer.PortableSettings
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PrismMobileOptionsTest {
    @get:Rule val temp=TemporaryFolder()

    @Test fun onlySamePhysicalResolutionModesOfferedAndRequested(){
        val current=PrismMobileOptions.Mode(1,2400,1080,59.94f)
        val modes=listOf(current,PrismMobileOptions.Mode(2,2400,1080,90f),
            PrismMobileOptions.Mode(3,2400,1080,120f),PrismMobileOptions.Mode(4,1920,1080,144f),
            PrismMobileOptions.Mode(5,2400,1080,Float.NaN))
        assertEquals(listOf(60,90,120),PrismMobileOptions.availableRates(current,modes))
        assertEquals(1,PrismMobileOptions.selectMode(current,modes,60)?.id)
        assertEquals(2,PrismMobileOptions.selectMode(current,modes,90)?.id)
        assertEquals(3,PrismMobileOptions.selectMode(current,modes,120)?.id)
        assertNull(PrismMobileOptions.selectMode(current,modes,144))
        assertNull(PrismMobileOptions.selectMode(current,modes,0))
    }

    @Test fun heapSuggestionUsesMeasuredFreeRamAndRejectsPressure(){
        val data=PrismMobileOptions.Memory(8192,4096,256,false,false,false)
        assertEquals(3328,PrismMobileOptions.safeHeap(data))
        assertEquals(1024,PrismMobileOptions.safeHeap(data.copy(is32Bit=true)))
        assertEquals(1280,PrismMobileOptions.safeHeap(data.copy(lowRamDevice=true)))
        assertEquals(1024,PrismMobileOptions.safeHeap(data.copy(availableMiB=1800)))
        assertNull(PrismMobileOptions.safeHeap(data.copy(availableMiB=1000)))
        assertNull(PrismMobileOptions.safeHeap(data.copy(low=true)))
        assertNull(PrismMobileOptions.safeHeap(data.copy(totalMiB=0)))
    }

    @Test fun batteryPresetUsesActualReversibleGameOptions(){
        val device=SmartPerformanceAdvisor.Device(6144,2400L*1080,false,false)
        val battery=PrismMobileOptions.energyChoice(device,PrismMobileOptions.Energy.BATTERY,listOf(60,90,120),2048)
        val stable=PrismMobileOptions.energyChoice(device,PrismMobileOptions.Energy.STABLE,listOf(90,120),2048)
        val speed=PrismMobileOptions.energyChoice(device,PrismMobileOptions.Energy.SPEED,listOf(60,90,120),2048)
        assertEquals(30,battery.plan.fpsLimit)
        assertEquals(60,battery.refresh)
        assertTrue(battery.sustained)
        assertEquals(60,stable.plan.fpsLimit)
        assertEquals(0,stable.refresh)
        assertEquals(120,speed.refresh)
        assertFalse(speed.sustained)
        val file=File(temp.newFolder(),"options.txt").apply{writeText("maxFps:120\nrenderDistance:16\nsimulationDistance:12\n")}
        PerformanceOptions.apply(file,battery.plan.mode,battery.plan)
        assertTrue(file.readText().contains("maxFps:30"))
        PerformanceOptions.apply(file,com.movtery.zalithlauncher.feature.performance.PerformancePreset.Mode.OFF)
        assertTrue(file.readText().contains("maxFps:120"))
    }

    @Test fun axisPreferencesExportButPrivateOrDeviceDependentValuesDoNot(){
        assertEquals(.25f,PrismMobileOptions.axisScale(-500),.001f)
        assertEquals(1.0f,PrismMobileOptions.axisScale(100),.001f)
        assertEquals(2.0f,PrismMobileOptions.axisScale(500),.001f)
        val data=mapOf("prism_pointer_axis_x" to "70","prism_pointer_axis_y" to "145","prism_gyro_deadzone" to "125")
        val out=ByteArrayOutputStream().also{PortableSettings.write(it,data)}
        assertEquals(data,PortableSettings.read(ByteArrayInputStream(out.toByteArray())))
        assertTrue(runCatching{PortableSettings.write(ByteArrayOutputStream(),mapOf("prism_display_hz" to "120"))}.isFailure)
        assertTrue(runCatching{PortableSettings.write(ByteArrayOutputStream(),mapOf("prism_pointer_axis_x" to "2000"))}.isFailure)
    }
}
