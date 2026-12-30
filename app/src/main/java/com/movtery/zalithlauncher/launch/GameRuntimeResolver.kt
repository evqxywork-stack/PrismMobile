package com.movtery.zalithlauncher.launch

import android.content.Context
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.log.Logging
import com.movtery.zalithlauncher.feature.graphics.ModernLwjgl
import com.movtery.zalithlauncher.feature.unpack.OptionalRuntimeInstaller
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.Architecture
import net.kdt.pojavlaunch.JMinecraftVersionList
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.multirt.MultiRTUtils
import net.kdt.pojavlaunch.multirt.Runtime
import java.io.File
import java.io.IOException

/** Resolve and optionally install the correct runtime before starting the game process. */
object GameRuntimeResolver {
    @JvmStatic
    fun prepare(context: Context, version: Version): String {
        val metadata = Tools.getVersionInfo(version)
        return resolve(context, version, metadata, true)
    }

    @JvmStatic
    fun validateNativeBackend(context: Context, version: Version, metadata: JMinecraftVersionList.Version) {
        val baseVersion = version.getVersionInfo()?.minecraftVersion ?: metadata.inheritsFrom ?: metadata.id
        val selection = ModernLwjgl.select(metadata) ?: return
        if (!ModernLwjgl.available(context, selection)) {
            throw IOException(context.getString(R.string.dotcraft_lwjgl_bundle_missing, selection.version))
        }
        Logging.i("LWJGL compatibility", "Version $baseVersion uses Android LWJGL ${selection.version}, SDL3=${selection.sdl}")

    }

    @JvmStatic
    fun resolve(
        context: Context, version: Version, metadata: JMinecraftVersionList.Version, allowInstall: Boolean
    ): String {
        val baseVersion = version.getVersionInfo()?.minecraftVersion ?: metadata.inheritsFrom ?: metadata.id
        val declared = metadata.javaVersion?.let { it.majorVersion.takeIf { major -> major > 0 } ?: it.version }
        val required = RuntimeCompatibility.requiredMajor(declared, baseVersion)
        validateNativeBackend(context, version, metadata)
        val modern = ModernLwjgl.select(metadata)
        if (modern != null) {
            if (allowInstall) ModernLwjgl.ensure(context, modern)
            else if (!ModernLwjgl.installed(context, modern)) throw IOException(
                context.getString(R.string.dotcraft_lwjgl_install_required, modern.version))
        }
        if (required == 0) throw IOException(context.getString(R.string.dotcraft_unknown_java))

        // Raw runtime names are used by DotCraft's instance editor; old profiles may use pojav://.
        val explicit = version.getVersionConfig().getJavaDir()
            .removePrefix(Tools.LAUNCHERPROFILES_RTPREFIX).takeIf { it.isNotBlank() }
        val defaultName = AllSettings.defaultRuntime.getValue().removePrefix(Tools.LAUNCHERPROFILES_RTPREFIX)
        fun installed(): List<RuntimeCompatibility.Candidate> = MultiRTUtils.getRuntimes()
            .map { MultiRTUtils.forceReread(it.name) }
            .filter { isUsable(it) }
            .map { RuntimeCompatibility.Candidate(it.name, it.javaVersion) }

        if (explicit != null) {
            val runtime = installed().firstOrNull { it.name == explicit }
            if (runtime != null && RuntimeCompatibility.acceptsExplicit(required, runtime.major)) {
                if (runtime.major != required) Logging.w("Java runtime", "Explicit Java ${runtime.major} for game requesting Java $required")
                return runtime.name
            }
            // An explicitly selected missing, standard Internal-N runtime may still be installable.
            val major = explicit.removePrefix("Internal-").toIntOrNull()
            if (runtime == null && explicit.startsWith("Internal-") && major != null &&
                RuntimeCompatibility.acceptsExplicit(required, major) && allowInstall &&
                OptionalRuntimeInstaller.canInstall(major)) {
                OptionalRuntimeInstaller.install(major)
                installed().firstOrNull { it.name == explicit && RuntimeCompatibility.acceptsExplicit(required, it.major) }
                    ?.let { return it.name }
            }
            throw IOException(context.getString(R.string.dotcraft_invalid_selected_java, explicit, required))
        }

        RuntimeCompatibility.chooseAutomatic(required, installed(), defaultName)?.let { return it.name }

        val installMajor = RuntimeCompatibility.installationMajor(required)
        if (allowInstall && OptionalRuntimeInstaller.canInstall(installMajor)) {
            OptionalRuntimeInstaller.install(installMajor)
            RuntimeCompatibility.chooseAutomatic(required, installed(), defaultName)?.let { return it.name }
        }
        throw IOException(context.getString(R.string.dotcraft_required_java, installMajor))
    }

    @JvmStatic
    fun isUsable(runtime: Runtime): Boolean {
        if (runtime.javaVersion < 8 || runtime.arch.isNullOrBlank() ||
            Architecture.archAsInt(runtime.arch) != Tools.DEVICE_ARCHITECTURE ||
            runtime.name.isBlank() || runtime.name.contains('/') || runtime.name.contains('\\')) return false
        val lib = File(File(PathManager.DIR_MULTIRT_HOME, runtime.name), "lib")
        val aliases = when (Architecture.archAsInt(runtime.arch)) {
            Architecture.ARCH_ARM64 -> listOf("arm64", "aarch64")
            Architecture.ARCH_ARM -> listOf("arm", "aarch32")
            Architecture.ARCH_X86_64 -> listOf("x86_64", "amd64")
            Architecture.ARCH_X86 -> listOf("x86", "i386", "i686")
            else -> emptyList()
        }
        val bases = listOf(lib) + (aliases + runtime.arch).distinct().map { File(lib, it) }
        return bases.any { base ->
            listOf(File(base, "server/libjvm.so"), File(base, "client/libjvm.so")).any { it.isFile && it.length() > 0 }
        }
    }

    /** Only the launcher's own NeoForge CLI path uses this; desktop GUI stays Cacio 8/17. */
    @JvmStatic
    fun selectHeadlessInstallerRuntime(context: Context, minimum: Int): Runtime {
        val required = RuntimeCompatibility.installationMajor(minimum)
        fun find(): Runtime? {
            val installed = MultiRTUtils.getRuntimes().map { MultiRTUtils.forceReread(it.name) }
                .filter { isUsable(it) && it.javaVersion >= required }
            return installed.firstOrNull { it.javaVersion == required && it.name == "Internal-$required" }
                ?: installed.firstOrNull { it.javaVersion == required }
        }
        find()?.let { return it }
        if (OptionalRuntimeInstaller.canInstall(required)) {
            OptionalRuntimeInstaller.install(required)
            find()?.let { return it }
        }
        throw IOException(context.getString(R.string.dotcraft_required_java, required))
    }

    /** .jar/AWT installers: keep the Zalith Cacio 8/17 constraint and never use a lower JVM. */
    @JvmStatic
    fun selectInstallerRuntime(context: Context, minimum: Int): Runtime {
        if (minimum > 17) throw IOException(context.getString(R.string.execute_jar_incompatible_runtime, minimum))
        val required = if (minimum <= 8) 8 else 17
        fun find(): Runtime? {
            val installed = MultiRTUtils.getRuntimes().map { MultiRTUtils.forceReread(it.name) }
                .filter { isUsable(it) && it.javaVersion in required..17 }
            val exact = installed.filter { it.javaVersion == required }
            return exact.firstOrNull { it.name == "Internal-$required" }
                ?: exact.firstOrNull() ?: installed.minByOrNull { it.javaVersion }
        }
        find()?.let { return it }
        if (OptionalRuntimeInstaller.canInstall(required)) {
            OptionalRuntimeInstaller.install(required)
            find()?.let { return it }
        }
        throw IOException(context.getString(R.string.dotcraft_required_java, required))
    }
}
