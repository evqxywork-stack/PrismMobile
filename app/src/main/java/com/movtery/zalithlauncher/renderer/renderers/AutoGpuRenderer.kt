package com.movtery.zalithlauncher.renderer.renderers

import com.movtery.zalithlauncher.renderer.RendererInterface

/** Virtual renderer resolved once in the game process, before any native GL library is loaded. */
class AutoGpuRenderer : RendererInterface by GL4ESRenderer() {
    override fun getRendererId() = "prism_auto_gpu"
    override fun getUniqueIdentifier() = IDENTIFIER
    override fun getRendererName() = "Prism Engine (Auto GPU)"
    companion object { const val IDENTIFIER = "prism-auto-gpu" }
}
