package com.movtery.zalithlauncher.feature.graphics

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.io.File

class GpuEnginePolicyTest {
    @Test fun familiesUseActualRenderer() {
        assertEquals(GpuEnginePolicy.Family.ADRENO_8XX,GpuEnginePolicy.family("Adreno (TM) 829"))
        assertEquals(GpuEnginePolicy.Family.ADRENO,GpuEnginePolicy.family("Adreno 740"))
        assertEquals(GpuEnginePolicy.Family.MALI,GpuEnginePolicy.family("Immortalis-G720"))
        assertEquals(GpuEnginePolicy.Family.XCLIPSE,GpuEnginePolicy.family("Samsung Xclipse 940"))
        assertEquals(GpuEnginePolicy.Family.POWERVR,GpuEnginePolicy.family("PowerVR Rogue"))
        assertEquals(GpuEnginePolicy.Family.OTHER,GpuEnginePolicy.family(null))
    }
    @Test fun routeRespectsCapabilitiesAndExplicitOpenGl() {
        val h=GpuEnginePolicy.Hardware(GpuEnginePolicy.Family.ADRENO_8XX,true,true,true)
        fun select(hw:GpuEnginePolicy.Hardware=h,modern:Boolean=true,gl:Boolean=false,native:Boolean=true,zink:Boolean=true)=
            GpuEnginePolicy.choose(hw,modern,modern,true,gl,native,zink)
        assertEquals(GpuEnginePolicy.Route.NATIVE,select().route)
        assertTrue(select().systemDriver)
        assertEquals(GpuEnginePolicy.Route.ZINK,select(gl=true).route)
        assertEquals(GpuEnginePolicy.Route.ZINK,select(native=false).route)
        assertEquals(GpuEnginePolicy.Route.ZINK,select(hw=h.copy(vulkan12=false)).route)
        assertEquals(GpuEnginePolicy.Route.GL4ES,select(hw=h.copy(vulkan=false)).route)
        assertEquals(GpuEnginePolicy.Route.GL4ES,select(hw=h.copy(arm64=false)).route)
        assertEquals(GpuEnginePolicy.Route.GL4ES,select(gl=true,zink=false).route)
        assertEquals(GpuEnginePolicy.Route.ZINK,select(modern=false).route)
        assertEquals(GpuEnginePolicy.Route.GL4ES,select(hw=h.copy(family=GpuEnginePolicy.Family.OTHER),modern=false).route)
        assertFalse(GpuEnginePolicy.desktopGl("1.16.5"))
        assertTrue(GpuEnginePolicy.desktopGl("1.21.11"))
        assertFalse(GpuEnginePolicy.desktopGl("Not a Minecraft version"))
    }
    @Test fun shaderCacheReusesAndIsolatesDriverBuildsAndRespectsOverride() {
        val root=Files.createTempDirectory("prism-cache-test").toFile()
        try {
            val lib=File(root,"libmesa.so").apply{writeText("test")}
            fun configure(driver:String,fingerprint:String="os")=mutableMapOf<String,String>().apply{
                EngineShaderCache.configure(this,root,"vulkan_zink",driver,fingerprint,lib)
            }
            val first=configure("system")
            assertEquals(first,configure("system"))
            assertTrue(File(first.getValue("MESA_SHADER_CACHE_DIR")).isDirectory)
            assertEquals("128M",first["MESA_SHADER_CACHE_MAX_SIZE"])
            assertNotEquals(first["MESA_SHADER_CACHE_DIR"],configure("turnip")["MESA_SHADER_CACHE_DIR"])
            assertNotEquals(first["MESA_SHADER_CACHE_DIR"],configure("system","new os")["MESA_SHADER_CACHE_DIR"])
            val custom=mutableMapOf("MESA_SHADER_CACHE_DIR" to "/custom")
            EngineShaderCache.configure(custom,root,"vulkan_zink","system","os",lib)
            assertEquals(mapOf("MESA_SHADER_CACHE_DIR" to "/custom"),custom)
        }finally{root.deleteRecursively()}
    }
}
