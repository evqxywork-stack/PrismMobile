package com.movtery.zalithlauncher.renderer.renderers

import com.movtery.zalithlauncher.renderer.RendererInterface

/**
 * Selects Minecraft's own Vulkan backend on modern versions. The actual GL
 * fallback remains the packaged Zink renderer, never an EGL/GLES translator.
 */
class NativeVulkanRenderer : RendererInterface by VulkanZinkRenderer() {
    override fun getUniqueIdentifier() = IDENTIFIER
    override fun getRendererName() = "Native Vulkan (26.2+) / Zink fallback"

    companion object {
        const val IDENTIFIER = "dotcraft-native-vulkan"
    }
}
