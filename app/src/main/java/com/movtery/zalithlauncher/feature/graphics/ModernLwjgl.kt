package com.movtery.zalithlauncher.feature.graphics

import android.content.Context
import android.os.Looper
import com.google.gson.Gson
import com.kdt.mcgui.ProgressLayout
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.log.Logging
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.Architecture
import net.kdt.pojavlaunch.JMinecraftVersionList
import net.kdt.pojavlaunch.Tools
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Separately versioned Android LWJGL bundles. The APK contains a pinned SHA-256 manifest, never
 * downloads desktop natives from Mojang, and never overwrites the original legacy GLFW bridge.
 * Selecting by declared library coordinates also works for renamed/modded instances.
 */
object ModernLwjgl {
    data class Selection(val version: String, val sdl: Boolean, val needsOpenGLArgument: Boolean)
    internal data class Artifact(val path: String?, val url: String?, val size: Long, val sha256: String?, val entry: String?)
    internal data class Archive(val url: String?, val size: Long, val sha256: String?, val files: List<Artifact>?)
    internal data class Manifest(val version: String?, val files: List<Artifact>?, val archives: List<Archive>?)
    private const val ASSETS = "components/lwjgl-modern"
    private const val MARKER = ".manifest.sha256"
    private const val NATIVE_SUBDIR = "natives/arm64-v8a"
    private const val MAX_FILE_SIZE = 512L * 1024 * 1024
    private val knownVersions = setOf("3.4.1", "3.4.3")
    private val allowedHosts = setOf("raw.githubusercontent.com", "github.com", "objects.githubusercontent.com",
        "release-assets.githubusercontent.com", "libraries.minecraft.net", "repo.maven.apache.org", "repo1.maven.org")

    @JvmStatic
    fun select(metadata: JMinecraftVersionList.Version?): Selection? =
        selectLibraries(metadata?.libraries.orEmpty().mapNotNull { it?.name })

    @JvmStatic
    fun selectLibraries(libraries: List<String>): Selection? {
        val sdl = libraries.any { it.startsWith("org.lwjgl:lwjgl-sdl:") }
        val shader = libraries.any { it.startsWith("org.lwjgl:lwjgl-spvc:") }
        val core = libraries.asSequence()
            .filter { it.startsWith("org.lwjgl:lwjgl:") && !it.substringAfterLast(':').startsWith("natives-") }
            .mapNotNull { Regex("^3\\.([0-9]+)\\.([0-9]+)").find(it.substringAfter("org.lwjgl:lwjgl:")) }
            .map { it.groupValues[1].toInt() to it.groupValues[2].toInt() }
            .maxWithOrNull(compareBy<Pair<Int, Int>> { it.first }.thenBy { it.second })
        val selected = when {
            core != null && core.first >= 4 -> {
                // Older 3.4.0 snapshots can use the coherent 3.4.1 Android bridge; never mix native
                // patch versions. Unknown future versions are diagnosed rather than sent to GLFW3.3.
                if (core.first == 4 && core.second == 0) "3.4.1" else "3.${core.first}.${core.second}"
            }
            sdl -> "3.4.3"
            shader -> "3.4.1"
            else -> return null
        }
        return Selection(selected, sdl, shader || sdl)
    }

    private fun root(selection: Selection) = File(PathManager.DIR_DATA, "$ASSETS/${selection.version}")
    @JvmStatic fun nativeDirectory(selection: Selection): File = File(root(selection), NATIVE_SUBDIR)

    /** Fast preflight (signed manifest only, no networking); caller can run on UI thread. */
    @JvmStatic
    fun available(context: Context, selection: Selection): Boolean {
        if (Tools.DEVICE_ARCHITECTURE != Architecture.ARCH_ARM64 || selection.version !in knownVersions) return false
        if (selection.sdl && !File(PathManager.DIR_NATIVE_LIB, "libSDL3.so").isFile) return false
        return runCatching { loadManifest(context, selection) }.isSuccess
    }

    @JvmStatic
    fun classPath(selection: Selection): String {
        val jars = root(selection).listFiles { f -> f.isFile && f.extension == "jar" &&
                f.name != "lwjgl-lwjglx.jar" }?.toList().orEmpty()
        if (jars.isEmpty()) throw IOException("LWJGL ${selection.version} was not installed")
        return jars.sortedWith(compareBy<File> {
            when {
                it.name == "lwjgl.jar" || it.name.startsWith("lwjgl-${selection.version}") && !it.name.contains("merged") -> 0
                it.name.contains("merged-modules") -> 1
                else -> 2
            }
        }.thenBy { it.name }).joinToString(File.pathSeparator) { it.absolutePath }
    }

    /** Verify signed-APK manifest and installed marker. The installation process verified every hash. */
    @JvmStatic
    fun installed(context: Context, selection: Selection): Boolean {
        return runCatching {
            val (manifest, fingerprint) = loadManifest(context, selection)
            complete(root(selection), manifest, fingerprint)
        }.getOrDefault(false)
    }

    /** Launcher process worker only. Holds OS file lock across instances; game never downloads. */
    @JvmStatic @Synchronized @Throws(IOException::class)
    fun ensure(context: Context, selection: Selection) {
        check(Looper.myLooper() != Looper.getMainLooper()) { "LWJGL installation must run off the UI thread" }
        if (!available(context, selection)) throw IOException(
            context.getString(R.string.dotcraft_lwjgl_bundle_missing, selection.version))
        val (manifest, fingerprint) = loadManifest(context, selection)
        val destination = root(selection)
        val parent = destination.parentFile ?: throw IOException("No component directory")
        if (!parent.mkdirs() && !parent.isDirectory) throw IOException("Cannot create LWJGL directory")
        java.io.RandomAccessFile(File(parent, ".${selection.version}.lock"), "rw").use { lockFile ->
            lockFile.channel.use { channel ->
                channel.lock().use {
                    if (complete(destination, manifest, fingerprint)) return
                    val stage = Files.createTempDirectory(parent.toPath(), ".install-${selection.version}-").toFile()
                    val backup = File(parent, ".previous-${selection.version}")
                    var progress = 0L
                    val total = manifest.files.orEmpty().sumOf { f -> f.size } + manifest.archives.orEmpty().sumOf { a -> a.size }
                    var installed = false
                    try {
                        fun report(delta: Long) {
                            progress += delta
                            ProgressLayout.setProgress(ProgressLayout.INSTALL_RESOURCE,
                                (progress * 100L / total.coerceAtLeast(1L)).toInt().coerceIn(0,100),
                                R.string.dotcraft_lwjgl_downloading, selection.version)
                        }
                        report(0)
                        for (spec in manifest.files.orEmpty()) {
                            val out = output(stage, spec.path!!)
                            val url = spec.url
                            if (url.isNullOrBlank()) {
                                context.assets.open("$ASSETS/${selection.version}/${spec.path}").use { input ->
                                    copyVerified(input, out, spec.size, spec.sha256!!, ::report)
                                }
                            } else download(url, out, spec.size, spec.sha256!!, ::report)
                        }
                        for ((index, archive) in manifest.archives.orEmpty().withIndex()) {
                            val zip = File(stage, ".payload-$index.zip")
                            try {
                                download(archive.url!!, zip, archive.size, archive.sha256!!, ::report)
                                ZipFile(zip).use { entries ->
                                    for (spec in archive.files.orEmpty()) {
                                        val entry = entries.getEntry(spec.entry!!) ?: throw IOException("Missing archive entry: ${spec.entry}")
                                        require(!entry.isDirectory && entry.size == spec.size) { "Invalid archive entry: ${spec.entry}" }
                                        entries.getInputStream(entry).use { input ->
                                            copyVerified(input, output(stage,spec.path!!), spec.size, spec.sha256!!) { }
                                        }
                                    }
                                }
                            } finally { zip.delete() }
                        }
                        File(stage, MARKER).writeText(fingerprint)
                        if (!complete(stage, manifest, fingerprint)) throw IOException("Incomplete LWJGL bundle")
                        // Never mutate an installed engine in place: the game process may have mapped its libraries.
                        if (backup.exists()) backup.deleteRecursively()
                        if (destination.exists() && !destination.renameTo(backup)) throw IOException("Cannot replace old LWJGL bundle")
                        if (!stage.renameTo(destination)) {
                            if (backup.exists()) backup.renameTo(destination)
                            throw IOException("Cannot activate verified LWJGL bundle")
                        }
                        installed = true
                        backup.deleteRecursively()
                        Logging.i("LWJGL", "Installed Android LWJGL ${selection.version} (${if(selection.sdl) "SDL3" else "GLFW"})")
                    } finally {
                        if (!installed) stage.deleteRecursively()
                        ProgressLayout.clearProgress(ProgressLayout.INSTALL_RESOURCE)
                    }
                }
            }
        }
    }

    internal fun parseManifest(json: String, requiredVersion: String): Manifest {
        val manifest = Gson().fromJson(json, Manifest::class.java) ?: throw IOException("Empty LWJGL manifest")
        require(manifest.version == requiredVersion && requiredVersion in knownVersions) { "Invalid LWJGL version manifest" }
        val direct = manifest.files.orEmpty()
        val archives = manifest.archives.orEmpty()
        val files = direct + archives.flatMap { it.files.orEmpty() }
        require(files.isNotEmpty() && files.size <= 128) { "Invalid LWJGL file list" }
        require(files.map { it.path }.toSet().size == files.size) { "Duplicate LWJGL bundle destination" }
        for (f in files) {
            require(isTargetPath(f.path) && validDigest(f.sha256) && f.size in 1..MAX_FILE_SIZE)
        }
        for (f in direct) if (!f.url.isNullOrBlank()) require(validUrl(f.url))
        for (a in archives) {
            require(validUrl(a.url) && validDigest(a.sha256) && a.size in 1..MAX_FILE_SIZE && !a.files.isNullOrEmpty())
            for (f in a.files.orEmpty()) {
                require(f.entry != null && f.entry.isNotBlank() && f.entry.split('/').none { it == ".." || it == "." } &&
                        !f.entry.startsWith("/") && !f.entry.contains('\\'))
            }
        }
        val paths = files.mapNotNull { it.path }
        require(paths.any { it.endsWith(".jar") }) { "Missing LWJGL Java libraries" }
        val moduleNames = listOf("liblwjgl.so", "liblwjgl_opengl.so", "liblwjgl_stb.so",
            "liblwjgl_vma.so", "libshaderc.so", "libfreetype.so")
        require(moduleNames.all { "$NATIVE_SUBDIR/$it" in paths }) { "Missing required LWJGL native libraries" }
        require(listOf("libspirv-cross.so", "libspirv-cross-c-shared.so").any { "$NATIVE_SUBDIR/$it" in paths })
        // Signed 3.4.3 package must not reintroduce incompatible legacy GLFW fat jars.
        if (requiredVersion == "3.4.3") {
            require(paths.none { it.endsWith(".jar") && (it.contains("glfw", true) || it.contains("merged", true) ||
                    it.contains("lwjglx", true) || it.contains("3.3.")) })
            require(paths.any { it.endsWith(".jar") && it.contains("sdl", true) })
        }
        return manifest
    }

    internal fun isTargetPath(path: String?): Boolean {
        if (path == null) return false
        // Every target is either a top-level jar or a version-local ARM64 native. No traversal.
        return Regex("[A-Za-z0-9._+-]+\\.jar").matches(path) ||
                Regex("natives/arm64-v8a/lib[A-Za-z0-9._+-]+\\.so").matches(path)
    }

    private fun validDigest(value: String?) = value != null && Regex("[0-9a-fA-F]{64}").matches(value)
    private fun validUrl(value: String?): Boolean = runCatching {
        val uri = URI(value)
        uri.scheme == "https" && uri.host in allowedHosts && uri.userInfo == null
    }.getOrDefault(false)

    private fun loadManifest(context: Context, selection: Selection): Pair<Manifest,String> {
        val json = context.assets.open("$ASSETS/${selection.version}/manifest.json")
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parseManifest(json,selection.version) to hex(MessageDigest.getInstance("SHA-256").digest(json.toByteArray(Charsets.UTF_8)))
    }

    private fun allFiles(manifest: Manifest) = manifest.files.orEmpty() +
        manifest.archives.orEmpty().flatMap { it.files.orEmpty() }

    private fun complete(root: File, manifest: Manifest, fingerprint: String): Boolean {
        if (runCatching { File(root,MARKER).readText() }.getOrNull() != fingerprint) return false
        return allFiles(manifest).all {
            val f = File(root,it.path!!)
            f.isFile && f.length() == it.size && f.canonicalPath.startsWith(root.canonicalPath + File.separator)
        }
    }

    private fun output(root: File, path: String): File {
        require(isTargetPath(path))
        val result = File(root,path)
        require(result.canonicalPath.startsWith(root.canonicalPath+File.separator))
        result.parentFile?.let { if (!it.mkdirs() && !it.isDirectory) throw IOException("Cannot create native directory") }
        return result
    }

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }

    /** Validate bytes during copy; never publish partial, oversized, or tampered executable input. */
    internal fun copyVerified(input: InputStream, output: File, size: Long, expected: String, progress: (Long)->Unit = {}) {
        val digest = MessageDigest.getInstance("SHA-256")
        var count = 0L
        try {
            FileOutputStream(output).use { sink ->
                val buffer = ByteArray(128*1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    count += n
                    if (count > size) throw IOException("Oversized LWJGL artifact: ${output.name}")
                    sink.write(buffer,0,n)
                    digest.update(buffer,0,n)
                    progress(n.toLong())
                }
                sink.fd.sync()
            }
            if (count != size || !hex(digest.digest()).equals(expected, true))
                throw IOException("LWJGL integrity verification failed: ${output.name}")
            if (output.name.endsWith(".so")) output.setExecutable(true,true)
            if (output.name.endsWith(".so") || output.name.endsWith(".jar")) output.setReadOnly()
        } catch (e: Exception) {
            output.delete()
            throw e
        }
    }

    private fun download(url: String, output: File, size: Long, sha256: String, progress: (Long)->Unit) {
        require(validUrl(url))
        var current = URI(url)
        // Explicit redirect handling disallows insecure protocols and arbitrary domains.
        repeat(5) {
            val connection = current.toURL().openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 20_000
                connection.readTimeout = 60_000
                connection.setRequestProperty("User-Agent","DotCraft-LWJGL")
                val code = connection.responseCode
                if (code in 300..399) {
                    val target = connection.getHeaderField("Location") ?: throw IOException("Missing download redirect")
                    current = current.resolve(target)
                    if (!validUrl(current.toString())) throw IOException("Untrusted LWJGL redirect")
                } else {
                    if (code != HttpURLConnection.HTTP_OK) throw IOException("LWJGL download HTTP $code")
                    connection.inputStream.use { input -> copyVerified(input,output,size,sha256,progress) }
                    return
                }
            } finally { connection.disconnect() }
        }
        throw IOException("Too many LWJGL redirects")
    }
}
