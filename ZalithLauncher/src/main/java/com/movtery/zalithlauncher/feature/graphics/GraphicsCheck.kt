package com.movtery.zalithlauncher.feature.graphics

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.opengl.EGL14
import android.opengl.EGLContext
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.Build
import com.movtery.zalithlauncher.feature.diagnostics.DiagnosticReport
import com.movtery.zalithlauncher.feature.unpack.OptionalRuntimeInstaller
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionsManager
import com.movtery.zalithlauncher.feature.monitor.BenchmarkRecordStore
import com.movtery.zalithlauncher.launch.GameRuntimeResolver
import com.movtery.zalithlauncher.launch.RuntimeCompatibility
import com.movtery.zalithlauncher.plugins.driver.DriverPluginManager
import com.movtery.zalithlauncher.plugins.renderer.RendererPluginManager
import com.movtery.zalithlauncher.renderer.Renderers
import com.movtery.zalithlauncher.renderer.renderers.NativeVulkanRenderer
import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.multirt.MultiRTUtils
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.security.MessageDigest

/** Read-only compatibility checks. Device advertises a capability != Minecraft renders correctly. */
object GraphicsCheck {
    private const val HEAD_BYTES=96*1024
    private const val TAIL_BYTES=384*1024
    private const val VULKAN12=(1 shl 22) or (2 shl 12)
    private const val PREFS="prism_graphics_check"
    private val versionPattern=Regex("^[A-Za-z0-9._+-]{1,80}$")
    private val publicValue=Regex("^[A-Za-z0-9 ._()+/-]{1,100}$")
    private val publicGpu=Regex("^[A-Za-z0-9 ._()+/-]{1,100}$")

    data class Device(
        val model:String, val androidApi:Int, val abi:String,
        val vulkanVersion:Int?, val vulkanHardware:Boolean, val advertisedGles:String?,
        val glesProbe:String?, val renderers:List<String>, val drivers:List<String>, val nativeAvailable:Boolean
    ) {
        fun vulkan12()=vulkanHardware && (vulkanVersion ?: 0)>=VULKAN12
        fun canCreateTest()=vulkan12() && nativeAvailable && abi.contains("arm64-v8a") && "System Vulkan" in drivers
    }
    data class Profile(
        val minecraft: String?, val isolated: Boolean, val legacyOrModern: String?,
        val bridgeAvailable: Boolean?, val bridgeInstalled: Boolean?,
        val javaRequired:Int?, val runtimeAvailable:Boolean?, val runtimeInstallable:Boolean?,
        val renderer: String?, val driver: String?, val rendererAvailable:Boolean,
        val optionsBackend: String?, val shaderPacksPresent: Boolean?, val plan:ModernGraphicsPolicy.Plan?
    )
    enum class Verdict { UNKNOWN, VISIBLE, ARTIFACTS, CRASH_OR_NO_WORLD }
    data class Run(
        val modified:Long, val key:String, val planBackend:String?, val renderer:String?,
        val planDriver:String?, val explicitApiArgument:String?, val javaRuntime:String?,
        val worldLoadingSeen:Boolean, val graphicsMarkers:List<String>, val javaExit:Int?
    )
    data class Check(val device:Device,val profile:Profile?,val run:Run?,val verdict:Verdict,
        val benchmark:BenchmarkRecordStore.Record?=null)

    internal fun versionLabel(version:Int): String =
        "${version ushr 22 and 0x7f}.${version ushr 12 and 0x3ff}.${version and 0xfff}"

    fun inspect(context:Context, version:Version?):Check {
        val device=inspectDevice(context)
        val profile=version?.let{ inspectProfile(context,it,device) }
        val run=version?.let {
            readLastRun(File(PathManager.DIR_GAME_HOME,"latestlog.txt"),it.getVersionName(),it.getGameDir())
        }
        val benchmark=version?.let{v->runCatching {
            val directory=VersionsManager.getZalithVersionPath(v)
            val file=File(directory,"PrismBenchmark.json")
            if(!directory.isDirectory || Files.isSymbolicLink(directory.toPath()) ||
                Files.isSymbolicLink(file.toPath()) || Files.isSymbolicLink(File(directory,"PrismBenchmark.json.bak").toPath()))null
            else BenchmarkRecordStore(directory).read()
        }.getOrNull()}
        return Check(device,profile,run,run?.let{verdict(context,it)}?:Verdict.UNKNOWN,benchmark)
    }

    private fun inspectDevice(context:Context):Device {
        val pm=context.packageManager
        val version=runCatching { pm.systemAvailableFeatures?.filter { it.name==PackageManager.FEATURE_VULKAN_HARDWARE_VERSION }
            ?.maxOfOrNull { it.version } }.getOrNull()
        val hardware=runCatching { Tools.checkVulkanSupport(pm) }.getOrDefault(false)
        val gles=runCatching {
            val value=context.getSystemService(ActivityManager::class.java)?.deviceConfigurationInfo?.reqGlEsVersion?:0
            value.takeIf{it>0}?.let{"${it ushr 16}.${it and 0xffff}"}
        }.getOrNull()
        val compatible=runCatching { Renderers.getCompatibleRenderers(context).second }.getOrDefault(emptyList())
        val drivers=runCatching { DriverPluginManager.getDriverNameList().distinct() }.getOrDefault(emptyList())
        // An ES2 pbuffer is a separate tiny launcher probe, not a Minecraft render or a Vulkan test.
        val gpu=runCatching { probeGles() }.getOrNull()
        return Device(
            "${Build.MANUFACTURER} ${Build.MODEL}".take(100),Build.VERSION.SDK_INT,Build.SUPPORTED_ABIS.joinToString(", "),
            version,hardware,gles,gpu,compatible.map{it.getRendererName()},drivers,
            compatible.any{it.getUniqueIdentifier()==NativeVulkanRenderer.IDENTIFIER}
        )
    }

    internal fun probeGles():String? {
        val display=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if(display==EGL14.EGL_NO_DISPLAY || !EGL14.eglInitialize(display,null,0,null,0))return null
        var context:EGLContext=EGL14.EGL_NO_CONTEXT
        var surface:EGLSurface=EGL14.EGL_NO_SURFACE
        try {
            val configs=arrayOfNulls<android.opengl.EGLConfig>(1)
            val count=IntArray(1)
            if(!EGL14.eglChooseConfig(display,intArrayOf(EGL14.EGL_SURFACE_TYPE,EGL14.EGL_PBUFFER_BIT,
                    EGL14.EGL_RENDERABLE_TYPE,EGL14.EGL_OPENGL_ES2_BIT,EGL14.EGL_NONE),0,configs,0,1,count,0) || count[0]==0)return null
            val config=configs[0]?:return null
            context=EGL14.eglCreateContext(display,config,EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE),0)
            if(context==EGL14.EGL_NO_CONTEXT)return null
            surface=EGL14.eglCreatePbufferSurface(display,config,
                intArrayOf(EGL14.EGL_WIDTH,1,EGL14.EGL_HEIGHT,1,EGL14.EGL_NONE),0)
            if(surface==EGL14.EGL_NO_SURFACE || !EGL14.eglMakeCurrent(display,surface,surface,context))return null
            return GLES20.glGetString(GLES20.GL_RENDERER)?.take(100)?.takeIf{publicGpu.matches(it)}
        }finally{
            EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT)
            if(surface!=EGL14.EGL_NO_SURFACE)EGL14.eglDestroySurface(display,surface)
            if(context!=EGL14.EGL_NO_CONTEXT)EGL14.eglDestroyContext(display,context)
            // Default display is process-wide. Other Android UI surfaces may use it;
            // don't terminate the shared EGL display while launcher windows are active.
            EGL14.eglReleaseThread()
        }
    }

    private fun inspectProfile(context:Context, version:Version, d:Device):Profile {
        val metadata=runCatching{Tools.getVersionInfo(version)}.getOrNull()
        val minecraft=runCatching{version.getVersionInfo()?.minecraftVersion}.getOrNull()
            ?:metadata?.inheritsFrom?:metadata?.id
        val modern=metadata?.let(ModernLwjgl::select)
        val required=metadata?.let {
            RuntimeCompatibility.requiredMajor(it.javaVersion?.let { j->j.majorVersion.takeIf{major->major>0}?:j.version },minecraft)
        }?.takeIf{it>0}
        val explicit=version.getVersionConfig().getJavaDir().removePrefix(Tools.LAUNCHERPROFILES_RTPREFIX).takeIf{it.isNotBlank()}
        val runtimeAvailable=required?.let{ major->
            runCatching{
                val usable=MultiRTUtils.getRuntimes().map{MultiRTUtils.forceReread(it.name)}
                    .filter(GameRuntimeResolver::isUsable)
                if(explicit!=null)usable.any{it.name==explicit && RuntimeCompatibility.acceptsExplicit(major,it.javaVersion)}
                else RuntimeCompatibility.chooseAutomatic(major,usable.map{RuntimeCompatibility.Candidate(it.name,it.javaVersion)},
                    AllSettings.defaultRuntime.getValue().removePrefix(Tools.LAUNCHERPROFILES_RTPREFIX))!=null
            }.getOrNull()
        }
        val runtimeInstallable=required?.let{ major->
            if(explicit==null) OptionalRuntimeInstaller.canInstall(RuntimeCompatibility.installationMajor(major))
            else explicit.removePrefix("Internal-").toIntOrNull()?.let { n->explicit.startsWith("Internal-") &&
                RuntimeCompatibility.acceptsExplicit(major,n) && OptionalRuntimeInstaller.canInstall(n) }?:false
        }
        val renderer=runCatching{Renderers.getCompatibleRenderers(context).second.find{it.getUniqueIdentifier()==version.getRenderer()}}.getOrNull()
        val plugin=runCatching{RendererPluginManager.getRendererList().find{it.uniqueIdentifier==version.getRenderer()}}.getOrNull()
        val driver=version.getDriver().takeIf{it in d.drivers}
        val options=readOptionsBackend(File(version.getGameDir(),"options.txt"))
        val plan=if(renderer==null||driver==null||metadata==null)null else ModernGraphicsPolicy.plan(
            modern!=null, modern?.needsOpenGLArgument==true,modern?.sdl==true,
            renderer.getUniqueIdentifier()==NativeVulkanRenderer.IDENTIFIER,
            plugin==null && renderer.getRendererId().startsWith("opengles"),
            plugin!=null && (plugin.glName.contains("mobileglues",true)||renderer.getRendererName().contains("mobileglues",true)),
            options,d.vulkanHardware,d.vulkan12(),driver)
        val shaderFolder=File(version.getGameDir(),"shaderpacks")
        val shaderPacks=runCatching { if(!shaderFolder.exists())false
            else if(shaderFolder.isDirectory && !Files.isSymbolicLink(shaderFolder.toPath()))
                Files.newDirectoryStream(shaderFolder.toPath()).use{it.iterator().hasNext()} else null }.getOrNull()
        return Profile(minecraft,version.isIsolation(),when{
            metadata==null->null
            modern!=null->"LWJGL ${modern.version} / ${if(modern.sdl)"SDL3" else "GLFW"}"
            else->"Legacy LWJGL 3.3.6 / GLFW"
        },modern?.let{ModernLwjgl.available(context,it)},modern?.let{ModernLwjgl.installed(context,it)},
            required,runtimeAvailable,runtimeInstallable,renderer?.getRendererName(),driver,renderer!=null,
            options,shaderPacks,plan)
    }

    private fun readOptionsBackend(file:File):String?=runCatching {
        if(!file.isFile || Files.isSymbolicLink(file.toPath()) || file.length()>256*1024)return@runCatching null
        file.useLines{lines->lines.firstOrNull{it.startsWith("preferredGraphicsBackend:")}?.substringAfter(':')
            ?.trim()?.trim('"')?.lowercase()?.takeIf{it in setOf("vulkan","opengl","default","auto")}}
    }.getOrNull()

    private val modernPlan=Regex("^Modern graphics: backend=(VULKAN|OPENGL|Minecraft default), renderer=(.{1,100}), Vulkan driver=(.{1,100})$")
    private val worldSignal=Regex("(?i)(Starting integrated minecraft server|Preparing spawn area|Loading [0-9]+ chunks|Preparing start region)")
    private val graphicsRules=listOf(
        Regex("(?i)VK_ERROR_[A-Z_]{1,45}"),Regex("(?i)EGL_BAD_[A-Z_]{1,45}"),
        Regex("(?i)GLFW error [0-9]+"),Regex("(?i)shader (?:compilation|linking) failed"),
        Regex("(?i)failed to compile shader"),Regex("(?i)failed to (?:create|initialize) (?:OpenGL|EGL|Vulkan|GLFW|SDL)"),
        Regex("(?i)SDL_Init failed"),Regex("(?i)\\bSIGSEGV\\b"),Regex("(?i)\\bSIGABRT\\b")
    )
    internal fun parseRun(head:String,tail:String,instance:String,gamePath:String,modified:Long,length:Long):Run? {
        // Only logs with the launcher-owned header from this exact instance and path are associated.
        // Match exactly once and only from the head, not arbitrary later chat text.
        val headerLines=head.lineSequence().take(350).map{it.trimEnd('\r')}.toList()
        if(headerLines.count{it=="--------- Start launching the game"}!=1)return null
        val header=headerLines.dropWhile{it!="--------- Start launching the game"}.takeWhile{it!="---------"}
        if(header.count{it.startsWith("Info: Selected Minecraft version: ")}!=1 ||
            header.single{it.startsWith("Info: Selected Minecraft version: ")}!="Info: Selected Minecraft version: $instance")return null
        if(header.count{it.startsWith("Info: Game Path: ")}!=1)return null
        if(header.single{it.startsWith("Info: Game Path: ")} !in listOf("Info: Game Path: $gamePath (Isolation: true)","Info: Game Path: $gamePath (Isolation: false)"))return null
        val launcherPrefix=headerLines.takeWhile{it!="--------- Start launching the game"}
        val plan=launcherPrefix.mapNotNull{modernPlan.matchEntire(it)}.lastOrNull()
        val technical=DiagnosticReport.selectTechnicalLines(head+"\n"+tail)
        val api=technical.lineSequence().filter{it.startsWith("Graphics API argument: ")}
            .lastOrNull()?.substringAfter(": ")?.takeIf{it in setOf("OPENGL","VULKAN","DEFAULT")}
        val gfx=graphicsRules.mapNotNull{it.find(technical)?.value}.distinct()
        val exit=Regex("(?m)^Java Exit code: (-?[0-9]{1,9})\\s*$").findAll(tail.ifEmpty{head}).lastOrNull()
            ?.groupValues?.getOrNull(1)?.toIntOrNull()
        val key=MessageDigest.getInstance("SHA-256").digest("$modified/$length/$head".toByteArray()).joinToString(""){"%02x".format(it)}
        return Run(modified,key,plan?.groupValues?.get(1),
            (plan?.groupValues?.get(2)?:header.firstOrNull{it.startsWith("Info: Renderer: ")}?.removePrefix("Info: Renderer: "))?.takeIf{publicValue.matches(it)},
            plan?.groupValues?.get(3)?.takeIf{publicValue.matches(it)},
            api,header.firstOrNull{it.startsWith("Info: Java Runtime: ")}?.removePrefix("Info: Java Runtime: ")?.takeIf{publicValue.matches(it) && '/' !in it},
            worldSignal.containsMatchIn(technical),gfx,exit)
    }

    private fun readLastRun(file:File,instance:String,gameDir:File):Run?=runCatching{
        if(!file.isFile||Files.isSymbolicLink(file.toPath()))return@runCatching null
        val mod=file.lastModified()
        RandomAccessFile(file,"r").use{r->
            val length=r.length()
            fun read(offset:Long,size:Int):String{
                val bytes=ByteArray(size);r.seek(offset);r.readFully(bytes);return bytes.toString(Charsets.UTF_8)
            }
            val head=read(0,minOf(length,HEAD_BYTES.toLong()).toInt())
            val offset=(length-TAIL_BYTES).coerceAtLeast(0)
            val tail=read(offset,(length-offset).toInt())
            // Don't record a verdict against a moving file, e.g. game still writing a log.
            if(r.length()!=length||file.lastModified()!=mod)return@runCatching null
            parseRun(head,tail,instance,gameDir.absolutePath,mod,length)
        }
    }.getOrNull()

    fun verdict(context:Context, run:Run):Verdict {
        val p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        val found=p.getString(run.key,null)?:return Verdict.UNKNOWN
        return runCatching{Verdict.valueOf(found)}.getOrDefault(Verdict.UNKNOWN)
    }
    fun setVerdict(context:Context, run:Run, verdict:Verdict){
        val p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        // Keep only a small bounded history; a verdict is tied to the exact log fingerprint.
        val ids=p.getString("order","").orEmpty().split(',').filter{it.length==64 && it!=run.key}.toMutableList()
        ids.add(run.key)
        val editor=p.edit()
        ids.dropLast(12).forEach(editor::remove)
        editor.putString("order",ids.takeLast(12).joinToString(","))
        if(verdict==Verdict.UNKNOWN)editor.remove(run.key) else editor.putString(run.key,verdict.name)
        editor.apply()
    }

    /** Fixed structured fields only, no instance names, paths, account info or raw log text. */
    fun report(check:Check,verdict:Verdict):String=buildString{
        val d=check.device
        val p=check.profile
        val r=check.run
        appendLine("Prism Mobile • Graphics check")
        appendLine("Android API: ${d.androidApi}")
        appendLine("Vulkan advertised: ${d.vulkanVersion?.let(::versionLabel)?:"unknown"} / hardware=${d.vulkanHardware}")
        appendLine("OpenGL ES advertised: ${d.advertisedGles?:"unknown"}")
        appendLine("Launcher GLES renderer: ${d.glesProbe?.takeIf(publicGpu::matches)?:"unknown"}")
        appendLine("Minecraft: ${p?.minecraft?.takeIf(versionPattern::matches)?:"unknown"}")
        appendLine("Bridge: ${p?.legacyOrModern?:"unknown"}")
        appendLine("Java required: ${p?.javaRequired?:"unknown"}")
        appendLine("Isolated profile: ${p?.isolated?:"unknown"}")
        if(r==null)appendLine("Selected-instance last run: unavailable")
        else{
            appendLine("Last run: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",java.util.Locale.US).format(java.util.Date(r.modified))}")
            appendLine("Launcher backend argument: ${r.explicitApiArgument?:r.planBackend?:"unknown"}")
            appendLine("Launcher renderer: ${safeRenderer(r.renderer)}")
            appendLine("Vulkan loader selection: ${safeDriver(r.planDriver)}")
            appendLine("World loading marker: ${r.worldLoadingSeen}")
            appendLine("Graphics markers: ${r.graphicsMarkers.joinToString("; ").ifBlank{"none in bounded log"}}")
            appendLine("Java exit code: ${r.javaExit?:"unknown"}")
        }
        appendLine("Terrain result (manual user observation): ${if(r==null)Verdict.UNKNOWN else verdict}")
        check.benchmark?.result?.let{b->
            appendLine("Previous benchmark (terrain visible user-confirmed; 60 seconds; source=${b.source})")
            appendLine("Observed FPS: ${b.observedFps}; median interval: ${b.medianMs} ms; p95: ${b.p95Ms} ms")
            appendLine("Render size: ${b.context.renderWidth} x ${b.context.renderHeight}")
        }
        append("A capability or a loading marker is not a GPU success result. No FPS ranking.")
    }
    private fun safeRenderer(name:String?)=name?.takeIf{it in setOf("Native Vulkan (26.2+) / Zink fallback","Vulkan Zink","GL4ES (OpenGL ES 2.0)","Freedreno (Adreno)","VirGL","Panfrost")}?: "unknown / custom"
    private fun safeDriver(name:String?)=name?.takeIf{it in setOf("Android system","System Vulkan","Turnip","Bundled Turnip (force)")}?: "unknown / custom"
}
