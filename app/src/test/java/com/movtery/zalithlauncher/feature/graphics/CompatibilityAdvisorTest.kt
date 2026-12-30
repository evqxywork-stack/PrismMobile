package com.movtery.zalithlauncher.feature.graphics

import android.app.Application
import com.google.gson.JsonParser
import com.movtery.zalithlauncher.feature.graphics.CompatibilityAdvisor.Inputs
import com.movtery.zalithlauncher.feature.graphics.CompatibilityAdvisor.Overrides
import com.movtery.zalithlauncher.feature.graphics.CompatibilityAdvisor.JavaStatus
import com.movtery.zalithlauncher.feature.graphics.CompatibilityAdvisor.GraphicsStatus
import com.movtery.zalithlauncher.launch.RuntimeCompatibility
import com.movtery.zalithlauncher.renderer.renderers.NativeVulkanRenderer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class)
class CompatibilityAdvisorTest {
    companion object {
        fun fixture():Inputs{
            val d=GraphicsCheck.Device("Fixture",34,"arm64-v8a",(1 shl 22) or (2 shl 12),true,"3.2","Adreno 829",
                listOf("Native Vulkan","Vulkan Zink"),listOf("Turnip","System Vulkan"),true)
            val p=GraphicsCheck.Profile("26.3",true,"LWJGL 3.4.3 / SDL3",true,false,25,false,true,"GL4ES","Turnip",true,
                "default",false,null)
            return Inputs(GraphicsCheck.Check(d,p,null,GraphicsCheck.Verdict.UNKNOWN),ModernLwjgl.Selection("3.4.3",true,true),true,
                Overrides("Internal-21","GL4ES-id","Turnip"),"GL4ES-id","Turnip",
                mapOf(NativeVulkanRenderer.IDENTIFIER to "Native Vulkan",CompatibilityAdvisor.ZINK to "Vulkan Zink","GL4ES-id" to "GL4ES"),
                listOf(RuntimeCompatibility.Candidate("Internal-25",25)),null,setOf(17,25))
        }
    }
    @Test fun recentAdrenoModernMetadataChoosesSystemNativeAndAutomaticJava(){
        val a=CompatibilityAdvisor.recommend(fixture())
        assertEquals(JavaStatus.SWITCH_AUTO,a.javaStatus)
        assertEquals(GraphicsStatus.NATIVE_VULKAN,a.graphicsStatus)
        assertEquals(Overrides("",NativeVulkanRenderer.IDENTIFIER,"System Vulkan"),a.proposed)
        assertTrue(a.canApply())
        assertEquals(GraphicsCheck.Verdict.UNKNOWN,a.input.check.verdict)
    }
    @Test fun explicitOpenGLPreferenceRemainsOpenGLAndUnknownVulkanIsNotForced(){
        val f=fixture()
        val p=f.check.profile!!
        val gl=CompatibilityAdvisor.recommend(f.copy(check=f.check.copy(profile=p.copy(optionsBackend="opengl"))))
        assertEquals(CompatibilityAdvisor.ZINK,gl.rendererTarget)
        assertEquals(GraphicsStatus.ZINK_OPENGL,gl.graphicsStatus)
        val unsupported=CompatibilityAdvisor.recommend(f.copy(check=f.check.copy(
            device=f.check.device.copy(vulkanHardware=false,vulkanVersion=null),profile=p.copy(optionsBackend="vulkan"))))
        assertEquals(GraphicsStatus.VULKAN_UNAVAILABLE,unsupported.graphicsStatus)
        assertNull(unsupported.rendererTarget)
        assertFalse(unsupported.canApply())
    }
    @Test fun bridgeMissingAndUnknownMetadataNeverApplyEvenWithJava(){
        val f=fixture()
        val missing=CompatibilityAdvisor.recommend(f.copy(check=f.check.copy(profile=f.check.profile!!.copy(bridgeAvailable=false))))
        assertTrue(missing.blocked);assertEquals(GraphicsStatus.BRIDGE_MISSING,missing.graphicsStatus)
        val unknown=CompatibilityAdvisor.recommend(f.copy(metadataKnown=false))
        assertTrue(unknown.blocked);assertEquals(f.stored,unknown.proposed)
    }
    @Test fun incompleteRuntimesAndJava16FallbackFollowLaunchResolver(){
        val f=fixture()
        val missing=CompatibilityAdvisor.recommend(f.copy(candidates=emptyList()))
        assertEquals(25,missing.downloadMajor)
        assertEquals(JavaStatus.DOWNLOAD,missing.javaStatus)
        val noDownload=CompatibilityAdvisor.recommend(f.copy(candidates=emptyList(),installable=emptySet()))
        assertEquals(JavaStatus.MISSING,noDownload.javaStatus)
        assertFalse(noDownload.canApply())
        val old=f.copy(modern=null,check=f.check.copy(profile=f.check.profile!!.copy(minecraft="1.17.1",legacyOrModern="Legacy LWJGL 3.3.6 / GLFW",javaRequired=16)),
            candidates=listOf(RuntimeCompatibility.Candidate("Internal-17",17),RuntimeCompatibility.Candidate("Internal-8",8)))
        val advised=CompatibilityAdvisor.recommend(old)
        assertEquals(17,advised.javaTarget!!.major)
        assertEquals(GraphicsStatus.KEEP_LEGACY,advised.graphicsStatus)
        assertEquals(old.stored.renderer,advised.proposed.renderer)
    }
    @Test fun legacyAliasOnlyMigratesToKnownRegisteredIdentifier(){
        val f=fixture()
        val old=f.copy(modern=null,check=f.check.copy(profile=f.check.profile!!.copy(minecraft="1.16.5",legacyOrModern="Legacy LWJGL 3.3.6 / GLFW",javaRequired=8,rendererAvailable=false)),
            stored=f.stored.copy(renderer="opengles2",java=""),effectiveRenderer="opengles2",
            candidates=listOf(RuntimeCompatibility.Candidate("Internal-8",8)),rendererAliases=mapOf("opengles2" to "GL4ES-id"))
        val a=CompatibilityAdvisor.recommend(old)
        assertEquals(GraphicsStatus.LEGACY_ALIAS,a.graphicsStatus)
        assertEquals("GL4ES-id",a.proposed.renderer)
        assertTrue(a.canApply())
        val unknown=CompatibilityAdvisor.recommend(old.copy(rendererAliases=emptyMap()))
        assertEquals(GraphicsStatus.LEGACY_UNAVAILABLE,unknown.graphicsStatus)
        assertFalse(unknown.canApply())
    }
    @Test fun explicitHigherJavaIsWarningNotForcedDowngrade(){
        val f=fixture()
        val a=CompatibilityAdvisor.recommend(f.copy(stored=f.stored.copy(java="Custom-26"),
            candidates=listOf(RuntimeCompatibility.Candidate("Custom-26",26),RuntimeCompatibility.Candidate("Internal-25",25))))
        assertEquals(JavaStatus.EXPLICIT_NEWER,a.javaStatus)
        assertEquals("Custom-26",a.proposed.java)
    }
    @Test fun profilePatchPreservesAllOtherJsonAndRejectsStaleFields(){
        val original=JsonParser.parseString("""{"javaDir":"old","renderer":"r","driver":"d","graphicsProfile":"quality","futureThing":{"value":true},"customPath":"world"}""").asJsonObject
        val before=Overrides("old","r","d")
        val after=Overrides("","native","system")
        val edited=CompatibilityOverrides.patch(original,before,after)!!
        assertEquals(before,CompatibilityOverrides.read(original))
        assertEquals(after,CompatibilityOverrides.read(edited))
        assertEquals(original.get("futureThing"),edited.get("futureThing"))
        assertEquals("world",edited.get("customPath").asString)
        assertNull(CompatibilityOverrides.patch(original,before.copy(driver="stale"),after))
    }
}
