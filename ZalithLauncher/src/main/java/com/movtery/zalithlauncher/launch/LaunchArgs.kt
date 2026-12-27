package com.movtery.zalithlauncher.launch

import androidx.collection.ArrayMap
import com.movtery.zalithlauncher.InfoDistributor
import com.movtery.zalithlauncher.feature.accounts.AccountUtils
import com.movtery.zalithlauncher.feature.graphics.ModernLwjgl
import com.movtery.zalithlauncher.feature.graphics.ModernGraphicsPolicy
import com.movtery.zalithlauncher.feature.customprofilepath.ProfilePathHome
import com.movtery.zalithlauncher.feature.customprofilepath.ProfilePathHome.Companion.getLibrariesHome
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.utils.ZHTools
import com.movtery.zalithlauncher.utils.path.LibPath
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.AWTCanvasView
import net.kdt.pojavlaunch.JMinecraftVersionList
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.multirt.Runtime
import net.kdt.pojavlaunch.utils.JSONUtils
import net.kdt.pojavlaunch.value.MinecraftAccount
import org.jackhuang.hmcl.util.versioning.VersionNumber
import java.io.File

class LaunchArgs(
    private val account: MinecraftAccount,
    private val gameDirPath: File,
    private val minecraftVersion: Version,
    private val versionInfo: JMinecraftVersionList.Version,
    private val versionFileName: String,
    private val runtime: Runtime,
    private val launchClassPath: String,
    private val serverAddress: String? = null
) {
    private val modern = ModernLwjgl.select(versionInfo)

    fun getAllArgs(): List<String> {
        val argsList: MutableList<String> = ArrayList()

        argsList.addAll(getJavaArgs())
        argsList.addAll(getMinecraftJVMArgs())
        argsList.add("-cp")
        // Modern classes are a coherent, isolated bridge. Never prepend the legacy fat jar.
        argsList.add("${modern?.let { ModernLwjgl.classPath(it) } ?: Tools.getLWJGL3ClassPath()}:$launchClassPath")

        if (runtime.javaVersion > 8) {
            argsList.add("--add-exports")
            val pkg: String = versionInfo.mainClass.substring(0, versionInfo.mainClass.lastIndexOf("."))
            argsList.add("$pkg/$pkg=ALL-UNNAMED")
        }

        argsList.add(versionInfo.mainClass)
        argsList.addAll(getMinecraftClientArgs())
        serverAddress?.let { target ->
            val base = minecraftVersion.getVersionInfo()?.minecraftVersion
                ?: versionInfo.inheritsFrom ?: versionInfo.id
            if(argsList.any { it in listOf("--server","--port","--quickPlaySingleplayer","--quickPlayMultiplayer","--quickPlayRealms") })
                throw IllegalArgumentException("Conflicting launch target")
            argsList.addAll(com.movtery.zalithlauncher.feature.server.ServerLaunchArgs.arguments(base,target))
        }
        // A session policy preserves explicit Minecraft settings and never sends
        // a modern CLI flag to legacy versions. Default may use native Vulkan.
        if (modern?.needsOpenGLArgument == true) {
            ModernGraphicsPolicy.getActivePlan().backend?.let { backend ->
                argsList.add("--graphicsBackend")
                argsList.add(backend)
            }
        }
        return argsList
    }

    private fun getJavaArgs(): List<String> {
        val argsList: MutableList<String> = ArrayList()

        if (AccountUtils.isOtherLoginAccount(account)) {
            if (account.otherBaseUrl.contains("auth.mc-user.com")) {
                argsList.add("-javaagent:${LibPath.NIDE_8_AUTH.absolutePath}=${account.otherBaseUrl.replace("https://auth.mc-user.com:233/", "")}")
                argsList.add("-Dnide8auth.client=true")
            } else {
                argsList.add("-javaagent:${LibPath.AUTHLIB_INJECTOR.absolutePath}=${account.otherBaseUrl}")
            }
        }

        argsList.addAll(getCacioJavaArgs(runtime.javaVersion == 8))

        val is7 = VersionNumber.compare(VersionNumber.asVersion(versionInfo.id ?: "0.0").canonical, "1.12") < 0
        val configFilePath = if (is7) LibPath.LOG4J_XML_1_7 else LibPath.LOG4J_XML_1_12
        argsList.add("-Dlog4j.configurationFile=${configFilePath.absolutePath}")

        val versionSpecificNativesDir = File(PathManager.DIR_CACHE, "natives/${minecraftVersion.getVersionName()}")
        if (modern != null) {
            val modernDir = ModernLwjgl.nativeDirectory(modern)
            val nativePath = listOf(modernDir.absolutePath, versionSpecificNativesDir.absolutePath,
                PathManager.DIR_NATIVE_LIB).joinToString(File.pathSeparator)
            argsList.add("-Djava.library.path=$nativePath")
            argsList.add("-Dorg.lwjgl.librarypath=${modernDir.absolutePath}")
            argsList.add("-Dorg.lwjgl.libname=${File(modernDir, "liblwjgl.so").absolutePath}")
            argsList.add("-Dorg.lwjgl.system.allocator=system")
            argsList.add("-Dorg.lwjgl.shaderc.libname=${File(modernDir,"libshaderc.so").absolutePath}")
            val spvc = listOf(File(modernDir,"libspirv-cross.so"),File(modernDir,"libspirv-cross-c-shared.so"))
                .firstOrNull { it.isFile } ?: throw IllegalStateException("Missing SPIR-V library")
            argsList.add("-Dorg.lwjgl.spvc.libname=${spvc.absolutePath}")
            argsList.add("-Dorg.lwjgl.freetype.libname=${File(modernDir,"libfreetype.so").absolutePath}")
            val openal = File(modernDir,"libopenal.so").takeIf { it.isFile } ?: File(PathManager.DIR_NATIVE_LIB,"libopenal.so")
            argsList.add("-Dorg.lwjgl.openal.libname=${openal.absolutePath}")
            if (modern.sdl) argsList.add("-Dorg.lwjgl.sdl.libname=${PathManager.DIR_NATIVE_LIB}/libSDL3.so")
            // NativeLibrariesBootstrap checks its extraction path. Use app-private writable cache
            // while actual trusted native libraries resolve via explicit absolute paths above.
            val extractDir = File(PathManager.DIR_CACHE,"lwjgl-extract/${modern.version}").apply { mkdirs() }
            argsList.add("-Dorg.lwjgl.system.SharedLibraryExtractPath=${extractDir.absolutePath}")
            if (runtime.javaVersion >= 17) {
                argsList.add("--enable-native-access=ALL-UNNAMED")
                argsList.add("--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED")
            }
            if (versionSpecificNativesDir.isDirectory) argsList.add("-Djna.boot.library.path=${versionSpecificNativesDir.absolutePath}")
        } else if (versionSpecificNativesDir.exists()) {
            val dirPath = versionSpecificNativesDir.absolutePath
            argsList.add("-Djava.library.path=$dirPath:${PathManager.DIR_NATIVE_LIB}")
            argsList.add("-Djna.boot.library.path=$dirPath")
        }

        return argsList
    }

    private fun getMinecraftJVMArgs(): Array<String> {
        val versionInfo = Tools.getVersionInfo(minecraftVersion, true)

//        // Parse Forge 1.17+ additional JVM Arguments
//        if (versionInfo.inheritsFrom == null || versionInfo.arguments == null || versionInfo.arguments.jvm == null) {
//            return emptyArray()
//        }

        val varArgMap: MutableMap<String, String?> = android.util.ArrayMap()
        varArgMap["classpath_separator"] = ":"
        varArgMap["library_directory"] = getLibrariesHome()
        varArgMap["version_name"] = versionInfo.id
        varArgMap["natives_directory"] = PathManager.DIR_NATIVE_LIB
        varArgMap["launcher_name"] = InfoDistributor.LAUNCHER_NAME
        varArgMap["launcher_version"] = ZHTools.getVersionName()
        varArgMap["classpath"] = launchClassPath

        val minecraftArgs: MutableList<String> = java.util.ArrayList()
        versionInfo.arguments?.let {
            fun String.addIgnoreListIfHas(): String {
                if (startsWith("-DignoreList=")) return "$this,$versionFileName.jar"
                return this
            }
            var skipClasspathValue = false
            it.jvm?.forEach { arg ->
                if (skipClasspathValue) {
                    skipClasspathValue = false
                } else if (arg is String) {
                    // The launcher supplies Android native paths and an actual classpath below.
                    // Desktop manifests since 26.x append /java, /jna and /lwjgl to native paths.
                    if (arg in listOf("-cp", "-classpath", "--class-path")) {
                        skipClasspathValue = true
                    } else if (arg.startsWith("-Djava.library.path=\${natives_directory}") ||
                        arg.startsWith("-Djna.tmpdir=\${natives_directory}") ||
                        arg.startsWith("-Dorg.lwjgl.system.SharedLibraryExtractPath=\${natives_directory}") ||
                        arg.startsWith("-Dio.netty.native.workdir=\${natives_directory}")) {
                        // Do not replace Android's native library directory with desktop-only paths.
                    } else {
                        minecraftArgs.add(arg.addIgnoreListIfHas())
                    }
                }
            }
        }
        return JSONUtils.insertJSONValueList(minecraftArgs.toTypedArray<String>(), varArgMap)
    }

    private fun getMinecraftClientArgs(): Array<String> {
        val verArgMap: MutableMap<String, String> = ArrayMap()
        verArgMap["auth_session"] = account.accessToken
        verArgMap["auth_access_token"] = account.accessToken
        verArgMap["auth_player_name"] = account.username
        verArgMap["auth_uuid"] = account.profileId.replace("-", "")
        verArgMap["auth_xuid"] = account.xuid ?: "0"
        verArgMap["clientid"] = account.clientToken.takeUnless { it.isNullOrBlank() } ?: "0"
        verArgMap["assets_root"] = ProfilePathHome.getAssetsHome()
        verArgMap["assets_index_name"] = versionInfo.assets
        verArgMap["game_assets"] = ProfilePathHome.getAssetsHome()
        verArgMap["game_directory"] = gameDirPath.absolutePath
        verArgMap["user_properties"] = "{}"
        verArgMap["user_type"] = "msa"
        verArgMap["version_name"] = versionInfo.inheritsFrom ?: versionInfo.id

        setLauncherInfo(verArgMap)

        val minecraftArgs: MutableList<String> = ArrayList()
        versionInfo.arguments?.apply {
            // Support Minecraft 1.13+
            game.forEach { if (it is String) minecraftArgs.add(it) }
        }

        return JSONUtils.insertJSONValueList(
            splitAndFilterEmpty(
                versionInfo.minecraftArguments ?: ""
            ).takeIf { versionInfo.minecraftArguments != null } ?: minecraftArgs.toTypedArray(), verArgMap
        )
    }

    private fun setLauncherInfo(verArgMap: MutableMap<String, String>) {
        verArgMap["launcher_name"] = InfoDistributor.LAUNCHER_NAME
        verArgMap["launcher_version"] = ZHTools.getVersionName()
        verArgMap["version_type"] = minecraftVersion.getCustomInfo()
            .takeIf { it.isNotEmpty() && it.isNotBlank() }
            ?: versionInfo.type
    }

    private fun splitAndFilterEmpty(arg: String): Array<String> {
        val list: MutableList<String> = ArrayList()
        arg.split(" ").forEach {
            if (it.isNotEmpty()) list.add(it)
        }
        return list.toTypedArray()
    }

    companion object {
        @JvmStatic
        fun getCacioJavaArgs(isJava8: Boolean): List<String> {
            val argsList: MutableList<String> = ArrayList()

            // Caciocavallo config AWT-enabled version
            argsList.add("-Djava.awt.headless=false")
            argsList.add("-Dcacio.managed.screensize=" + AWTCanvasView.AWT_CANVAS_WIDTH + "x" + AWTCanvasView.AWT_CANVAS_HEIGHT)
            argsList.add("-Dcacio.font.fontmanager=sun.awt.X11FontManager")
            argsList.add("-Dcacio.font.fontscaler=sun.font.FreetypeFontScaler")
            argsList.add("-Dswing.defaultlaf=javax.swing.plaf.nimbus.NimbusLookAndFeel")
            if (isJava8) {
                argsList.add("-Dawt.toolkit=net.java.openjdk.cacio.ctc.CTCToolkit")
                argsList.add("-Djava.awt.graphicsenv=net.java.openjdk.cacio.ctc.CTCGraphicsEnvironment")
            } else {
                argsList.add("-Dawt.toolkit=com.github.caciocavallosilano.cacio.ctc.CTCToolkit")
                argsList.add("-Djava.awt.graphicsenv=com.github.caciocavallosilano.cacio.ctc.CTCGraphicsEnvironment")
                argsList.add("-javaagent:" + LibPath.CACIO_17_AGENT.getAbsolutePath())
                argsList.add("--add-exports=java.desktop/java.awt=ALL-UNNAMED")
                argsList.add("--add-exports=java.desktop/java.awt.peer=ALL-UNNAMED")
                argsList.add("--add-exports=java.desktop/sun.awt.image=ALL-UNNAMED")
                argsList.add("--add-exports=java.desktop/sun.java2d=ALL-UNNAMED")
                argsList.add("--add-exports=java.desktop/java.awt.dnd.peer=ALL-UNNAMED")
                argsList.add("--add-exports=java.desktop/sun.awt=ALL-UNNAMED")
                argsList.add("--add-exports=java.desktop/sun.awt.event=ALL-UNNAMED")
                argsList.add("--add-exports=java.desktop/sun.awt.datatransfer=ALL-UNNAMED")
                argsList.add("--add-exports=java.desktop/sun.font=ALL-UNNAMED")
                argsList.add("--add-exports=java.base/sun.security.action=ALL-UNNAMED")
                argsList.add("--add-opens=java.base/java.util=ALL-UNNAMED")
                argsList.add("--add-opens=java.desktop/java.awt=ALL-UNNAMED")
                argsList.add("--add-opens=java.desktop/sun.font=ALL-UNNAMED")
                argsList.add("--add-opens=java.desktop/sun.java2d=ALL-UNNAMED")
                argsList.add("--add-opens=java.base/java.lang.reflect=ALL-UNNAMED")

                // Opens the java.net package to Arc DNS injector on Java 9+
                argsList.add("--add-opens=java.base/java.net=ALL-UNNAMED")
            }

            val cacioClassPath = StringBuilder()
            cacioClassPath.append("-Xbootclasspath/").append(if (isJava8) "p" else "a")
            val cacioFiles = if (isJava8) LibPath.CACIO_8 else LibPath.CACIO_17
            cacioFiles.listFiles()?.onEach {
                if (it.name.endsWith(".jar")) cacioClassPath.append(":").append(it.absolutePath)
            }

            argsList.add(cacioClassPath.toString())

            return argsList
        }
    }
}
