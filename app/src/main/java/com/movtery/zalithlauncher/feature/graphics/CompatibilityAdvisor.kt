package com.movtery.zalithlauncher.feature.graphics

import android.content.Context
import com.movtery.zalithlauncher.feature.unpack.OptionalRuntimeInstaller
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.launch.GameRuntimeResolver
import com.movtery.zalithlauncher.launch.RuntimeCompatibility
import com.movtery.zalithlauncher.renderer.Renderers
import com.movtery.zalithlauncher.renderer.renderers.NativeVulkanRenderer
import com.movtery.zalithlauncher.renderer.renderers.VulkanZinkRenderer
import com.movtery.zalithlauncher.setting.AllSettings
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.multirt.MultiRTUtils

/** Recommendations are based on local metadata and capability flags, not a game compatibility score. */
object CompatibilityAdvisor {
    internal const val SYSTEM = "System Vulkan"
    internal val ZINK = VulkanZinkRenderer().getUniqueIdentifier()
    data class Overrides(val java:String,val renderer:String,val driver:String) {
        companion object {
            fun from(version:Version)=version.getVersionConfig().let { Overrides(it.getJavaDir(),it.getRenderer(),it.getDriver()) }
        }
    }
    data class Inputs(
        val check:GraphicsCheck.Check,
        val modern:ModernLwjgl.Selection?,
        val metadataKnown:Boolean,
        val stored:Overrides,
        val effectiveRenderer:String,
        val effectiveDriver:String,
        val compatibleRenderers:Map<String,String>,
        val candidates:List<RuntimeCompatibility.Candidate>,
        val defaultRuntime:String?,
        val installable:Set<Int>,
        val javaInventoryKnown:Boolean=true,
        val rendererAliases:Map<String,String> = emptyMap()
    )
    enum class JavaStatus { UNKNOWN, AUTO_READY, EXPLICIT_READY, EXPLICIT_NEWER, SWITCH_AUTO, DOWNLOAD, MISSING }
    enum class GraphicsStatus { UNKNOWN, KEEP_LEGACY, LEGACY_ALIAS, LEGACY_UNAVAILABLE, BRIDGE_MISSING, NATIVE_VULKAN, ZINK_OPENGL, VULKAN_UNAVAILABLE, NO_COMPATIBLE_ROUTE }
    data class Advice(
        val input:Inputs,
        val proposed:Overrides,
        val javaStatus:JavaStatus,
        val javaTarget:RuntimeCompatibility.Candidate?,
        val downloadMajor:Int?,
        val graphicsStatus:GraphicsStatus,
        val rendererTarget:String?,
        val driverTarget:String?,
        val blocked:Boolean
    ) {
        fun hasChanges() = proposed != input.stored
        fun canApply() = hasChanges() && !blocked
    }

    /** All expensive probes run on a worker; no downloads, global selection changes or profile writes. */
    fun inspect(context:Context,version:Version):Advice {
        val check=GraphicsCheck.inspect(context,version)
        val metadata=runCatching { Tools.getVersionInfo(version) }.getOrNull()
        val entries=runCatching { Renderers.getCompatibleRenderers(context).second }.getOrDefault(emptyList())
        val renderers=entries.associate { it.getUniqueIdentifier() to it.getRendererName() }
        // Only migrate an old renderer backend name when it maps unambiguously to one registered UUID.
        val aliases=entries.groupBy { it.getRendererId() }.mapNotNull { (id,list)->
            // The synthetic Native Vulkan renderer delegates the Zink renderer ID. Prefer the
            // registered Zink implementation for the historical vulkan_zink string.
            val matching=list.filter { it.getUniqueIdentifier()!=NativeVulkanRenderer.IDENTIFIER }
            matching.singleOrNull()?.let { id to it.getUniqueIdentifier() }
        }.toMap()
        val inventory=runCatching {
            MultiRTUtils.getRuntimes().map { MultiRTUtils.forceReread(it.name) }
                .filter(GameRuntimeResolver::isUsable).map { RuntimeCompatibility.Candidate(it.name,it.javaVersion) }
        }
        // Only the pinned ARM64 runtime packages known to this APK are offered.
        val installable=listOf(8,16,17,21,25).filter { OptionalRuntimeInstaller.canInstall(it) }.toSet()
        return recommend(Inputs(check,metadata?.let(ModernLwjgl::select),metadata!=null,Overrides.from(version),
            version.getRenderer(),version.getDriver(),renderers,inventory.getOrDefault(emptyList()),
            AllSettings.defaultRuntime.getValue().removePrefix(Tools.LAUNCHERPROFILES_RTPREFIX),installable,inventory.isSuccess,aliases))
    }

    fun recommend(input:Inputs):Advice {
        val p=input.check.profile
        val d=input.check.device
        var proposed=input.stored
        val required=p?.javaRequired
        var javaTarget:RuntimeCompatibility.Candidate?=null
        var download:Int?=null
        var javaStatus=JavaStatus.UNKNOWN
        if(input.metadataKnown && input.javaInventoryKnown && required!=null && required>0) {
            val name=input.stored.java.removePrefix(Tools.LAUNCHERPROFILES_RTPREFIX)
            val explicit=input.candidates.firstOrNull { it.name==name && RuntimeCompatibility.acceptsExplicit(required,it.major) }
            val automatic=RuntimeCompatibility.chooseAutomatic(required,input.candidates,input.defaultRuntime)
            val install=RuntimeCompatibility.installationMajor(required).takeIf { it in input.installable }
            when {
                explicit!=null -> {
                    javaTarget=explicit
                    javaStatus=if(explicit.major>required && !(required==16&&explicit.major==17))JavaStatus.EXPLICIT_NEWER else JavaStatus.EXPLICIT_READY
                }
                automatic!=null -> {
                    javaTarget=automatic
                    javaStatus=if(name.isBlank())JavaStatus.AUTO_READY else JavaStatus.SWITCH_AUTO
                    if(name.isNotBlank())proposed=proposed.copy(java="")
                }
                install!=null -> {
                    download=install
                    javaStatus=JavaStatus.DOWNLOAD
                    // Preserve a matching explicit built-in choice; otherwise fall back to metadata-driven selection.
                    if(name.isNotBlank() && name!="Internal-$install")proposed=proposed.copy(java="")
                }
                else -> javaStatus=JavaStatus.MISSING
            }
        }
        var graphics=GraphicsStatus.UNKNOWN
        var renderer:String?=null
        var driver:String?=null
        if(input.metadataKnown && p!=null && p.legacyOrModern!=null) {
            val modern=input.modern
            val canNative=d.vulkan12() && d.nativeAvailable && d.abi.split(',').any { it.trim()=="arm64-v8a" } &&
                NativeVulkanRenderer.IDENTIFIER in input.compatibleRenderers
            val canZink=d.vulkanHardware && ZINK in input.compatibleRenderers
            val system=SYSTEM in d.drivers
            val options=p.optionsBackend
            graphics=when {
                modern==null -> if(p.rendererAvailable || input.effectiveRenderer in input.compatibleRenderers)GraphicsStatus.KEEP_LEGACY
                else {
                    val known=input.rendererAliases[input.effectiveRenderer]?.takeIf{it in input.compatibleRenderers}
                    if(known!=null){renderer=known;GraphicsStatus.LEGACY_ALIAS}else GraphicsStatus.LEGACY_UNAVAILABLE
                }
                p.bridgeAvailable!=true -> GraphicsStatus.BRIDGE_MISSING
                !d.vulkanHardware || (modern.needsOpenGLArgument && options=="vulkan" && !canNative) -> GraphicsStatus.VULKAN_UNAVAILABLE
                !system -> GraphicsStatus.NO_COMPATIBLE_ROUTE
                modern.needsOpenGLArgument && options!="opengl" && canNative -> {
                    renderer=NativeVulkanRenderer.IDENTIFIER;driver=SYSTEM;GraphicsStatus.NATIVE_VULKAN
                }
                canZink -> {
                    renderer=ZINK;driver=SYSTEM;GraphicsStatus.ZINK_OPENGL
                }
                else -> GraphicsStatus.NO_COMPATIBLE_ROUTE
            }
            if(renderer!=null&&renderer!=input.effectiveRenderer)proposed=proposed.copy(renderer=renderer)
            if(driver!=null&&driver!=input.effectiveDriver)proposed=proposed.copy(driver=driver)
        }
        // Even a seemingly installed runtime cannot compensate for a missing graphics bridge.
        // On unverified/unsupported graphics keep existing renderer and require inspection, never force a route.
        val blocked=javaStatus in setOf(JavaStatus.UNKNOWN,JavaStatus.MISSING) ||
            graphics !in setOf(GraphicsStatus.KEEP_LEGACY,GraphicsStatus.LEGACY_ALIAS,GraphicsStatus.NATIVE_VULKAN,GraphicsStatus.ZINK_OPENGL)
        return Advice(input,proposed,javaStatus,javaTarget,download,graphics,renderer,driver,blocked)
    }
}
