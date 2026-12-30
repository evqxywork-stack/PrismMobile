package com.movtery.zalithlauncher.feature.performance

import com.movtery.zalithlauncher.feature.performance.PerformancePreset.Mode
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PerformanceOptionsTest {
    @get:Rule val folder=TemporaryFolder()
    private fun fixture(text:String)=folder.newFile("options.txt").apply{writeText(text.trimIndent())}
    private fun options(f:File)=f.readLines().filter{it.indexOf(':')>0}.associate{it.substringBefore(':') to it.substringAfter(':')}
    private fun journal(f:File)=File(f.parentFile,".dotcraft-fps-options.properties")

    @Test fun maximumModeOnlyChangesSupportedOptionsAndRespectsLowerExistingDistances(){
        val f=fixture("""
            renderDistance:2
            simulationDistance:12
            maxFps:60
            enableVsync:true
            fancyGraphics:true
            graphicsMode:2
            clouds:true
            renderClouds:"fast"
            particles:0
            entityShadows:true
            entityDistanceScaling:1.0
            biomeBlendRadius:2
            ao:2
            fov:0.75
            resourcePacks:["vanilla"]
            modCustomSetting:Ultra
        """)
        PerformanceOptions.apply(f,Mode.MAXIMUM)
        val actual=options(f)
        assertEquals("2",actual["renderDistance"])
        assertEquals("5",actual["simulationDistance"])
        assertEquals("260",actual["maxFps"])
        assertEquals("false",actual["enableVsync"])
        assertEquals("0",actual["graphicsMode"])
        assertEquals("\"false\"",actual["renderClouds"])
        assertEquals("2",actual["particles"])
        assertEquals("0.5",actual["entityDistanceScaling"])
        assertEquals("0",actual["biomeBlendRadius"])
        assertEquals("0.75",actual["fov"])
        assertEquals("[\"vanilla\"]",actual["resourcePacks"])
        assertEquals("Ultra",actual["modCustomSetting"])
        assertTrue(journal(f).isFile)
    }

    @Test fun switchingPresetAndOffRestoresOriginalOnlyWithoutLosingUnrelatedData(){
        val f=fixture("""
            renderDistance:12
            simulationDistance:12
            maxFps:60
            enableVsync:true
            ao:true
            renderClouds:"true"
            particles:0
            fov:0.5
        """)
        val original=options(f)
        PerformanceOptions.apply(f,Mode.MAXIMUM)
        assertEquals("4",options(f)["renderDistance"])
        PerformanceOptions.apply(f,Mode.BALANCED)
        assertEquals("8",options(f)["renderDistance"])
        assertEquals("6",options(f)["simulationDistance"])
        assertEquals("true",options(f)["ao"]) // max-only override already restored
        f.writeText(f.readText().replace("fov:0.5","fov:0.7"))
        PerformanceOptions.apply(f,Mode.OFF)
        val restored=options(f)
        assertEquals(original+("fov" to "0.7"),restored)
        assertFalse(journal(f).exists())
        val content=f.readText()
        PerformanceOptions.apply(f,Mode.OFF)
        assertEquals(content,f.readText())
    }

    @Test fun manualEditsSurviveDisablingPreset(){
        val f=fixture("""
            renderDistance:12
            maxFps:60
            enableVsync:true
            graphicsMode:"custom_mod_mode"
        """)
        PerformanceOptions.apply(f,Mode.MAXIMUM)
        assertEquals("\"custom_mod_mode\"",options(f)["graphicsMode"])
        f.writeText(f.readText().replace("renderDistance:4","renderDistance:6"))
        PerformanceOptions.apply(f,Mode.OFF)
        assertEquals("6",options(f)["renderDistance"])
        assertEquals("60",options(f)["maxFps"])
        assertEquals("true",options(f)["enableVsync"])
        assertFalse(journal(f).exists())
    }

    @Test fun smartPlanAppliesOnlyOnceAndManualEditsSurviveSameProfileLaunch(){
        val f=fixture("""
            renderDistance:14
            simulationDistance:10
            maxFps:120
            enableVsync:true
            graphicsMode:2
            resourcePacks:["vanilla"]
        """)
        val plan=SmartPerformanceAdvisor.suggest(SmartPerformanceAdvisor.Device(4096,2400L*1080,false,false),
            Mode.MAXIMUM,2048,"explicit-first")
        PerformanceOptions.apply(f,Mode.MAXIMUM,plan)
        assertEquals(plan.renderChunks.toString(),options(f)["renderDistance"])
        assertEquals(plan.simulationChunks.toString(),options(f)["simulationDistance"])
        f.writeText(f.readText().replace("renderDistance:${plan.renderChunks}","renderDistance:7"))
        val manuallyEdited=f.readText()
        PerformanceOptions.apply(f,Mode.MAXIMUM,plan)
        assertEquals(manuallyEdited,f.readText())
        val quality=SmartPerformanceAdvisor.suggest(SmartPerformanceAdvisor.Device(4096,2400L*1080,false,false),
            Mode.QUALITY,2048,"explicit-quality")
        PerformanceOptions.apply(f,Mode.QUALITY,quality)
        assertEquals(quality.renderChunks.toString(),options(f)["renderDistance"])
        assertEquals("1",options(f)["graphicsMode"])
        PerformanceOptions.apply(f,Mode.OFF)
        assertEquals("7",options(f)["renderDistance"])
        assertEquals("2",options(f)["graphicsMode"])
        assertEquals("[\"vanilla\"]",options(f)["resourcePacks"])
        assertFalse(journal(f).exists())
    }

    @Test fun verifiedModernGraphicsKeysAreReversibleAndBackendIsUntouched(){
        val f=fixture("""
            graphicsPreset:"fancy"
            improvedTransparency:true
            improvedFog:true
            cutoutLeaves:true
            renderClouds:"true"
            particles:0
            preferredGraphicsBackend:"vulkan"
        """)
        val original=options(f)
        val plan=SmartPerformanceAdvisor.suggest(SmartPerformanceAdvisor.Device(4096,2400L*1080,false,false),
            Mode.MAXIMUM,2048,"modern-26")
        PerformanceOptions.apply(f,Mode.MAXIMUM,plan)
        assertEquals("\"custom\"",options(f)["graphicsPreset"])
        assertEquals("false",options(f)["improvedTransparency"])
        assertEquals("false",options(f)["improvedFog"])
        assertEquals("false",options(f)["cutoutLeaves"])
        assertEquals("\"false\"",options(f)["renderClouds"])
        assertEquals("\"vulkan\"",options(f)["preferredGraphicsBackend"])
        PerformanceOptions.apply(f,Mode.OFF)
        assertEquals(original,options(f))
    }

    @Test fun resolutionCapsDoNotIncreaseManualLowerScale(){
        assertEquals(100,PerformancePreset.effectiveRatio(Mode.OFF,100))
        assertEquals(75,PerformancePreset.effectiveRatio(Mode.BALANCED,100))
        assertEquals(50,PerformancePreset.effectiveRatio(Mode.MAXIMUM,100))
        assertEquals(25,PerformancePreset.effectiveRatio(Mode.MAXIMUM,25))
    }
}
