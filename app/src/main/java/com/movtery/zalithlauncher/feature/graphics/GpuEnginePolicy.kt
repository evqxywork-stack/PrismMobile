package com.movtery.zalithlauncher.feature.graphics

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.movtery.zalithlauncher.plugins.driver.DriverPluginManager
import com.movtery.zalithlauncher.renderer.Renderers
import com.movtery.zalithlauncher.renderer.renderers.AutoGpuRenderer
import com.movtery.zalithlauncher.renderer.renderers.GL4ESRenderer
import com.movtery.zalithlauncher.renderer.renderers.NativeVulkanRenderer
import com.movtery.zalithlauncher.renderer.renderers.VulkanZinkRenderer
import net.kdt.pojavlaunch.JMinecraftVersionList
import net.kdt.pojavlaunch.Logger
import net.kdt.pojavlaunch.Tools
import java.io.File
import java.util.Locale

/** Session-only device route. No changes to options.txt, render distance, FPS cap or viewport.
 * GPU identity comes from an EGL probe, not the phone's marketing name. Unknown GPUs never
 * cause an automatic third-party library load. A capability check is not a benchmark. */
object GpuEnginePolicy {
    enum class Family { ADRENO, ADRENO_8XX, MALI, XCLIPSE, POWERVR, OTHER }
    enum class Route { GL4ES, ZINK, NATIVE }
    data class Hardware(val family: Family, val vulkan: Boolean, val vulkan12: Boolean, val arm64: Boolean)
    data class Plan(val route:Route, val systemDriver:Boolean, val reason:String)

    fun family(renderer:String?):Family {
        val value=renderer.orEmpty().lowercase(Locale.ROOT)
        return when {
            Regex("adreno[^0-9]{0,20}8[0-9]{2}").containsMatchIn(value) -> Family.ADRENO_8XX
            "adreno" in value -> Family.ADRENO
            "mali" in value || "immortalis" in value -> Family.MALI
            "xclipse" in value -> Family.XCLIPSE
            "powervr" in value || "rogue" in value || "imagination" in value -> Family.POWERVR
            else -> Family.OTHER
        }
    }

    /** Legacy 1.16 and earlier benefit from GL4ES; no guess based on custom instance names.
     * The modern native backend is selected only when the metadata really contains it. */
    fun choose(h:Hardware, modern:Boolean, nativeBackend:Boolean, desktopGl:Boolean,
               explicitOpenGl:Boolean, nativeAvailable:Boolean, zinkAvailable:Boolean):Plan {
        val useVulkan=h.vulkan && h.arm64
        if(useVulkan && modern && nativeBackend && !explicitOpenGl && h.vulkan12 && nativeAvailable)
            return Plan(Route.NATIVE,true,"Minecraft native Vulkan")
        if(useVulkan && (modern || desktopGl && h.family!=Family.OTHER) && zinkAvailable)
            return Plan(Route.ZINK,true,"Desktop GL over system Vulkan")
        return Plan(Route.GL4ES,false,"Legacy or Vulkan unavailable; GL4ES")
    }

    internal fun desktopGl(version:String?):Boolean {
        val m=Regex("^1\\.(\\d+)(?:[.\\-]|$)").find(version.orEmpty()) ?: return false
        return m.groupValues[1].toIntOrNull()?.let { it>=17 } ?: false
    }

    fun prepare(context:Context,metadata:JMinecraftVersionList.Version,gameDir:File) {
        if(Renderers.getCurrentRenderer().getUniqueIdentifier()!=AutoGpuRenderer.IDENTIFIER)return
        val gpu=runCatching { GraphicsCheck.probeGles() }.getOrNull()
        val pm=context.packageManager
        val h=Hardware(family(gpu),Tools.checkVulkanSupport(pm),
            pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION,(1 shl 22) or (2 shl 12)),
            Build.SUPPORTED_ABIS.contains("arm64-v8a"))
        val modern=ModernLwjgl.select(metadata)
        val options=runCatching { File(gameDir,"options.txt").takeIf{it.isFile}?.useLines { lines ->
            lines.firstOrNull{it.startsWith("preferredGraphicsBackend:")}?.substringAfter(':')?.trim()?.trim('"')
        }}.getOrNull()
        val ids=Renderers.getCompatibleRenderers(context).second.map{it.getUniqueIdentifier()}.toSet()
        val zink=VulkanZinkRenderer().getUniqueIdentifier()
        val selected=choose(h,modern!=null,modern?.needsOpenGLArgument==true,
            desktopGl(metadata.inheritsFrom?:metadata.id),options.equals("opengl",true),
            NativeVulkanRenderer.IDENTIFIER in ids,zink in ids)
        val id=when(selected.route){
            Route.NATIVE->NativeVulkanRenderer.IDENTIFIER
            Route.ZINK->zink
            Route.GL4ES->GL4ESRenderer().getUniqueIdentifier()
        }
        Renderers.setCurrentRenderer(context,id,false)
        check(Renderers.isCurrentRendererValid()){"Prism Engine selected an unavailable renderer"}
        // Auto mode is explicit opt-in to a session driver choice. Never load a third-party
        // APK's native libraries implicitly, and never force the old bundled Turnip on A8xx.
        if(selected.systemDriver)DriverPluginManager.setDriverByName("System Vulkan")
        Logger.appendToLog("Prism Engine: GPU=${gpu?: "unknown"} family=${h.family}; ${selected.reason}; ${Renderers.getCurrentRenderer().getRendererName()}")
    }
}
