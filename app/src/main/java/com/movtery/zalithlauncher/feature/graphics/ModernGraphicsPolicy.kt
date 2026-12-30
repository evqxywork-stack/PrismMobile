package com.movtery.zalithlauncher.feature.graphics

import android.content.Context
import android.content.pm.PackageManager
import com.movtery.zalithlauncher.plugins.driver.DriverPluginManager
import com.movtery.zalithlauncher.plugins.renderer.RendererPluginManager
import com.movtery.zalithlauncher.renderer.Renderers
import com.movtery.zalithlauncher.renderer.renderers.NativeVulkanRenderer
import com.movtery.zalithlauncher.renderer.renderers.VulkanZinkRenderer
import net.kdt.pojavlaunch.JMinecraftVersionList
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.Logger
import java.io.File

/**
 * Session-only renderer/backend choice. Never modify a profile, global renderer
 * setting, or Minecraft's options.txt to choose a compatibility route.
 */
object ModernGraphicsPolicy {
    data class Plan(
        val backend: String?,
        val fallbackToZink: Boolean,
        val preferSystemDriver: Boolean,
        val reason: String?
    )

    @Volatile private var active = Plan(null, false, false, null)
    @JvmStatic fun getActivePlan() = active

    internal fun plan(
        modern: Boolean, supportsBackendArgument: Boolean, sdl: Boolean,
        rendererNative: Boolean, rendererGl4es: Boolean, rendererMobileGlues: Boolean,
        optionsBackend: String?, hasVulkan: Boolean, hasVulkan12: Boolean,
        driverName: String
    ): Plan {
        if (!modern) {
            // The new menu option is deliberately harmless for older instances.
            return Plan(null, rendererNative && hasVulkan, driverName == "System Vulkan", null)
        }
        val configured = optionsBackend?.trim()?.trim('"')?.lowercase()
        val explicitVulkan = configured == "vulkan"
        val explicitOpenGL = configured == "opengl"
        val fallback = hasVulkan && (rendererNative || rendererGl4es ||
                rendererMobileGlues || explicitVulkan)
        // Keep explicit in-game backend preferences. The new "Native Vulkan"
        // renderer picks Vulkan when the instance is using Default.
        val backend = when {
            !supportsBackendArgument -> null
            explicitVulkan -> "VULKAN"
            explicitOpenGL -> "OPENGL"
            rendererNative && (hasVulkan12 || driverName != "Turnip") -> "VULKAN"
            rendererNative -> "OPENGL"
            // Only default GL4ES (not an explicit Zink/plugin choice) may use
            // Minecraft's own automatic backend on a Vulkan 1.2 SDL device.
            rendererGl4es && sdl && hasVulkan12 -> null
            else -> "OPENGL"
        }
        // The bundled Turnip version predates some newer Adreno GPUs.
        // Prefer Android's system loader on modern games; a named/custom
        // driver selection (or explicit bundled Turnip alias) remains respected.
        val system = driverName == "System Vulkan" ||
                (driverName == "Turnip" && hasVulkan)
        val reason = when {
            fallback && rendererMobileGlues -> "MobileGlues is bypassed for modern Minecraft (terrain shader compatibility)."
            rendererMobileGlues -> "MobileGlues terrain shaders may fail; no Vulkan device was advertised for Zink fallback."
            rendererNative && !supportsBackendArgument -> "Native Vulkan game backend is not available in this version; using Zink."
            rendererNative && backend == "OPENGL" -> "Using OpenGL/Zink (instance preference or no advertised Vulkan 1.2)."
            fallback && rendererGl4es -> "GL4ES is bypassed for modern Minecraft."
            else -> null
        }
        return Plan(backend, fallback, system, reason)
    }

    private fun readBackend(gameDir: File): String? = runCatching {
        File(gameDir, "options.txt").takeIf { it.isFile }?.useLines { lines ->
            lines.firstOrNull { it.startsWith("preferredGraphicsBackend:") }
                ?.substringAfter(':')
        }
    }.getOrNull()

    fun prepare(context: Context, metadata: JMinecraftVersionList.Version, gameDir: File): Plan {
        val modern = ModernLwjgl.select(metadata)
        val current = Renderers.getCurrentRenderer()
        val plugin = RendererPluginManager.selectedRendererPlugin
        val hasVulkan = Tools.checkVulkanSupport(context.packageManager)
        val hasVulkan12 = context.packageManager.hasSystemFeature(
            PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, (1 shl 22) or (2 shl 12))
        val selection = plan(
            modern != null, modern?.needsOpenGLArgument == true, modern?.sdl == true,
            current.getUniqueIdentifier() == NativeVulkanRenderer.IDENTIFIER,
            plugin == null && current.getRendererId().startsWith("opengles"),
            plugin != null && (plugin.glName.contains("mobileglues", true) ||
                    current.getRendererName().contains("mobileglues", true)),
            readBackend(gameDir), hasVulkan, hasVulkan12, DriverPluginManager.getDriver().driver)
        if (selection.fallbackToZink) {
            Renderers.setCurrentRenderer(context, VulkanZinkRenderer().getUniqueIdentifier(), false)
            check(Renderers.isCurrentRendererValid()) { "Vulkan advertised but the Zink renderer is unavailable" }
        }
        active = selection
        selection.reason?.let { Logger.appendToLog("Modern graphics: $it") }
        if (modern != null) {
            Logger.appendToLog("Modern graphics: backend=${selection.backend ?: "Minecraft default"}, " +
                    "renderer=${Renderers.getCurrentRenderer().getRendererName()}, " +
                    "Vulkan driver=${if (selection.preferSystemDriver) "Android system" else DriverPluginManager.getDriver().driver}")
        }
        return selection
    }
}
