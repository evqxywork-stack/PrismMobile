package com.movtery.zalithlauncher.feature.graphics

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.feature.version.VersionConfig
import com.movtery.zalithlauncher.utils.path.PathManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class)
class GraphicsCheckTest {
    private val head="""Modern graphics: backend=VULKAN, renderer=Vulkan Zink, Vulkan driver=Android system
--------- Start launching the game
Info: Launcher version: test
Info: Selected Minecraft version: My private test
Info: Game Path: /private/test (Isolation: true)
Info: Renderer: Vulkan Zink
Info: Java Runtime: Internal-25
Info: Account: do-not-export
---------
JVMArg: --graphicsBackend
JVMArg: VULKAN
JVMArg: --accessToken
JVMArg: do-not-export-token
"""
    private val tail="""Starting integrated minecraft server
Failed to compile shader
VK_ERROR_DEVICE_LOST
Java Exit code: 1
chat user@private.example
"""
    private fun run()=GraphicsCheck.parseRun(head,tail,"My private test","/private/test",1234567L,2000L)!!
    @Test fun matchingRunParsesLauncherRouteWithoutTreatingLoadingAsSuccess(){
        val r=run()
        assertEquals("VULKAN",r.planBackend)
        assertEquals("VULKAN",r.explicitApiArgument)
        assertEquals("Android system",r.planDriver)
        assertEquals("Vulkan Zink",r.renderer)
        val legacyHead=head.substringAfter("\n")
        assertEquals("Vulkan Zink",GraphicsCheck.parseRun(legacyHead,tail,"My private test","/private/test",1234567L,2000L)?.renderer)
        assertEquals("Internal-25",r.javaRuntime)
        assertTrue(r.worldLoadingSeen)
        assertTrue(r.graphicsMarkers.contains("VK_ERROR_DEVICE_LOST"))
        assertEquals(1,r.javaExit)
        assertNull(GraphicsCheck.parseRun(head,tail,"Another","/private/test",1L,2L))
        assertNull(GraphicsCheck.parseRun(head,tail,"My private test","/other/path",1L,2L))
        assertNull(GraphicsCheck.parseRun(head+head,tail,"My private test","/private/test",1L,2L))
    }
    @Test fun verdictIsTiedToFingerprintAndReportDoesNotExportPrivateFields(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val r=run()
        val device=GraphicsCheck.Device("Private model",34,"arm64-v8a",(1 shl 22) or (2 shl 12),true,"3.2",
            "Adreno (TM) 829",listOf("Native Vulkan"),listOf("System Vulkan"),true)
        val profile=GraphicsCheck.Profile("26.3",true,"LWJGL 3.4.3 / SDL3",true,true,25,true,false,
            "Vulkan Zink","System Vulkan",true,"default",false,null)
        val check=GraphicsCheck.Check(device,profile,r,GraphicsCheck.Verdict.UNKNOWN)
        val report=GraphicsCheck.report(check,GraphicsCheck.Verdict.VISIBLE)
        assertTrue(report.contains("VULKAN"))
        assertTrue(report.contains("VISIBLE"))
        assertFalse(report.contains("/private/test"))
        assertFalse(report.contains("My private test"))
        assertFalse(report.contains("do-not-export"))
        assertFalse(report.contains("Private model"))
        assertFalse(report.contains("private.example"))
        GraphicsCheck.setVerdict(app,r,GraphicsCheck.Verdict.VISIBLE)
        assertEquals(GraphicsCheck.Verdict.VISIBLE,GraphicsCheck.verdict(app,r))
        val next=GraphicsCheck.parseRun(head,tail,"My private test","/private/test",1234568L,2000L)!!
        assertNotEquals(r.key,next.key)
        assertEquals(GraphicsCheck.Verdict.UNKNOWN,GraphicsCheck.verdict(app,next))
        GraphicsCheck.setVerdict(app,r,GraphicsCheck.Verdict.UNKNOWN)
    }
    @Test fun testCapabilityRequiresAllAdvertisedPrerequisites(){
        val d=GraphicsCheck.Device("Device",34,"arm64-v8a",(1 shl 22) or (2 shl 12),true,"3.2",null,listOf("Native Vulkan"),listOf("System Vulkan"),true)
        assertEquals("1.2.0",GraphicsCheck.versionLabel(d.vulkanVersion!!))
        assertTrue(d.canCreateTest())
        assertFalse(d.copy(vulkanVersion=(1 shl 22) or (1 shl 12)).canCreateTest())
        assertFalse(d.copy(abi="x86_64").canCreateTest())
        assertFalse(d.copy(drivers=emptyList()).canCreateTest())
        assertFalse(d.copy(nativeAvailable=false).canCreateTest())
    }
    private fun sha(bytes:ByteArray)=MessageDigest.getInstance("SHA-1").digest(bytes).joinToString(""){"%02x".format(it)}
    private val manifest="""{"id":"26.3","type":"release","mainClass":"net.minecraft.client.main.Main","libraries":[{"name":"org.lwjgl:lwjgl:3.4.3"},{"name":"org.lwjgl:lwjgl-sdl:3.4.3"}],"downloads":{"client":{"sha1":"1234567890123456789012345678901234567890","url":"https://piston-data.mojang.com/v1/objects/abc/client.jar"}}}""".toByteArray()
    @Test fun officialVanillaManifestRequiresMatchingHashIdAndNoInheritance(){
        assertEquals("26.3",GraphicsTestInstaller.verifyMetadata(manifest,sha(manifest),"26.3").id)
        assertThrows(IllegalArgumentException::class.java){GraphicsTestInstaller.verifyMetadata(manifest,"0".repeat(40),"26.3")}
        assertThrows(IllegalArgumentException::class.java){GraphicsTestInstaller.verifyMetadata(manifest,sha(manifest),"26.4.1")}
        val inherited=manifest.toString(Charsets.UTF_8).replace("\"type\":\"release\"","\"type\":\"release\",\"inheritsFrom\":\"other\"").toByteArray()
        assertThrows(IllegalArgumentException::class.java){GraphicsTestInstaller.verifyMetadata(inherited,sha(inherited),"26.3")}
        assertThrows(IllegalArgumentException::class.java){GraphicsTestInstaller.requireMetadataUrl("https://piston-meta.mojang.com.evil.example/version.json")}
        assertThrows(IllegalArgumentException::class.java){GraphicsTestInstaller.requireMetadataUrl("https://piston-meta.mojang.com@evil.example/version.json")}
    }
    @Test fun testProfileIsolatedAndExistingWorldOrNameUntouched(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app)
        val root=File(app.cacheDir,"graphics-check-test-"+System.nanoTime()).apply{mkdirs()}
        try{
            val original=File(root,"26.3").apply{mkdirs()}
            File(original,"saves").mkdirs()
            val world=File(original,"saves/do-not-touch").apply{writeText("original world data")}
            val originalMetadata=File(original,"26.3.json").apply{writeText("original metadata")}
            val name=GraphicsTestInstaller.createProfile(root,"26.3",manifest){"test1234"}
            val folder=File(root,name)
            val config=VersionConfig.parseConfig(folder)
            assertTrue(config.isIsolation())
            assertEquals("dotcraft-native-vulkan",config.getRenderer())
            assertEquals("System Vulkan",config.getDriver())
            assertEquals("off",config.getGraphicsProfile())
            assertArrayEquals(manifest,File(folder,"$name.json").readBytes())
            assertFalse(File(folder,"saves").exists())
            assertEquals("original world data",world.readText())
            assertEquals("original metadata",originalMetadata.readText())
            assertThrows(java.nio.file.FileAlreadyExistsException::class.java){
                GraphicsTestInstaller.createProfile(root,"26.3",manifest){"test1234"}
            }
            assertArrayEquals(manifest,File(folder,"$name.json").readBytes())
        }finally{root.deleteRecursively()}
    }
}
