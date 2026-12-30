package com.movtery.zalithlauncher.feature.unpack

import android.os.Looper
import com.kdt.mcgui.ProgressLayout
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.Architecture
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.multirt.MultiRTUtils
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.security.MessageDigest

/** Java 17/25 are installed on demand on ARM64. The exact upstream assets are pinned and
 * authenticated by SHA-256 before any extraction, never trusting a mutable "latest" link. */
object OptionalRuntimeInstaller {
    private const val COMMIT = "ed8a5c873b25f19d08aef5bdfc1084fd9aff836c"
    private const val BASE = "https://raw.githubusercontent.com/ZalithLauncher/ZalithLauncher/$COMMIT/ZalithLauncher/src/main/assets/components"
    internal data class Artifact(val name: String, val bytes: Long, val sha256: String)
    internal data class Pack(val java: Int, val version: String, val universal: Artifact, val binary: Artifact) {
        val runtimeName get() = "Internal-$java"
        val bytes get() = universal.bytes + binary.bytes
    }
    private val packs = mapOf(
        17 to Pack(17, "11",
            Artifact("universal.tar.xz", 17070632, "d14ffda3b15b93a7000de26be864dd81b15f7eae8dbebe5ee71074973492a73b"),
            Artifact("bin-arm64.tar.xz", 4640448, "67f4510b0fa9c64ed851f4af924a5a8898538ada453f66d64542b72a0f04f92d")),
        25 to Pack(25, "7ee336e7a645dafdafaacfb5aa1152d5a6bb3078\n",
            Artifact("universal.tar.xz", 32837316, "6eadfff7ac7da1677ed1c5f7f6e92b08d0ae7e7ef97c190fd6593d97dddd8058"),
            Artifact("bin-arm64.tar.xz", 5400880, "ba5628b01434d97c48279ee8738150d87ab9ed9198b8c75a6946fadd7d68fafd"))
    )

    @JvmStatic fun downloadableMajor(required: Int): Int = when(required) { 16, 17 -> 17; 25 -> 25; else -> 0 }

    @JvmStatic fun canInstall(major: Int): Boolean =
        Tools.DEVICE_ARCHITECTURE == Architecture.ARCH_ARM64 && downloadableMajor(major) in packs

    @JvmStatic fun downloadSize(major: Int): Long = packs[downloadableMajor(major)]?.bytes ?: 0L

    private fun isComplete(pack: Pack): Boolean {
        val runtime = MultiRTUtils.forceReread(pack.runtimeName)
        if (runtime.javaVersion != pack.java || runtime.arch == null ||
            Architecture.archAsInt(runtime.arch) != Architecture.ARCH_ARM64) return false
        val root = File(PathManager.DIR_MULTIRT_HOME, pack.runtimeName)
        return File(root, "lib/server/libjvm.so").let { it.isFile && it.length() > 0L } ||
            File(root, "lib/aarch64/server/libjvm.so").let { it.isFile && it.length() > 0L }
    }

    /** Must be called on a background worker; this lock prevents overlapping installs. */
    @JvmStatic @Synchronized @Throws(IOException::class)
    fun install(major: Int): String {
        check(Looper.myLooper() != Looper.getMainLooper()) { "Runtime installation must be performed on a worker." }
        if (!canInstall(major)) throw IOException("No bundled Android ARM64 download for Java $major")
        val pack = packs.getValue(downloadableMajor(major))
        if (isComplete(pack)) return pack.runtimeName
        val temp = Files.createTempDirectory(PathManager.DIR_CACHE.toPath(), "dotcraft-java-${pack.java}-").toFile()
        var installed = false
        var extractionStarted = false
        try {
            val universal = File(temp, pack.universal.name)
            val binary = File(temp, pack.binary.name)
            fetch(pack, pack.universal, universal, 0)
            fetch(pack, pack.binary, binary, pack.universal.bytes)
            // Both complete archives have matched hashes. The original, built-in runtime
            // may now be repaired, while unrelated imported runtimes are untouched.
            ProgressLayout.setProgress(ProgressLayout.UNPACK_RUNTIME, 100, R.string.dotcraft_runtime_installing, pack.java)
            extractionStarted = true
            universal.inputStream().use { u ->
                binary.inputStream().use { b ->
                    MultiRTUtils.installRuntimeNamedBinpack(u, b, pack.runtimeName, pack.version)
                }
            }
            MultiRTUtils.postPrepare(pack.runtimeName)
            if (!isComplete(pack)) throw IOException("Installed Java ${pack.java} is incomplete")
            installed = true
            return pack.runtimeName
        } finally {
            // If extraction failed, ensure a partial runtime cannot later look installed.
            if (extractionStarted && !installed && File(PathManager.DIR_MULTIRT_HOME, pack.runtimeName).exists()) {
                runCatching { MultiRTUtils.removeRuntimeNamed(pack.runtimeName) }
            }
            temp.deleteRecursively()
            ProgressLayout.clearProgress(ProgressLayout.UNPACK_RUNTIME)
        }
    }

    internal fun verify(file: File, artifact: Artifact): Boolean {
        if (!file.isFile || file.length() != artifact.bytes) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(128 * 1024).use { input ->
            val buf = ByteArray(128 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return actual == artifact.sha256
    }

    @Throws(IOException::class)
    private fun fetch(pack: Pack, artifact: Artifact, file: File, baseBytes: Long) {
        val suffix = "jre-${pack.java}/${artifact.name}"
        val urls = listOf("$BASE/$suffix",
            "https://github.com/ZalithLauncher/ZalithLauncher/raw/$COMMIT/ZalithLauncher/src/main/assets/components/$suffix")
        var lastFailure: IOException? = null
        for (address in urls) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(address).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    setRequestProperty("Accept-Encoding", "identity")
                    setRequestProperty("User-Agent", "DotCraft/0.8")
                }
                if (connection.responseCode != 200) throw IOException("Runtime download HTTP ${connection.responseCode}")
                if (connection.url.protocol != "https") throw IOException("Runtime redirect was not HTTPS")
                var count = 0L
                var lastProgress = -1
                connection.inputStream.buffered(128 * 1024).use { input ->
                    file.outputStream().buffered(128 * 1024).use { output ->
                        val buffer = ByteArray(128 * 1024)
                        while (true) {
                            if (Thread.currentThread().isInterrupted) throw IOException("Runtime download cancelled")
                            val n = input.read(buffer)
                            if (n < 0) break
                            count += n
                            if (count > artifact.bytes) throw IOException("Runtime archive larger than expected")
                            output.write(buffer, 0, n)
                            val percentage = ((baseBytes + count) * 100 / pack.bytes).toInt()
                            if (percentage != lastProgress) {
                                ProgressLayout.setProgress(ProgressLayout.UNPACK_RUNTIME, percentage, R.string.dotcraft_runtime_downloading, pack.java)
                                lastProgress = percentage
                            }
                        }
                    }
                }
                if (!verify(file, artifact)) throw IOException("Runtime archive checksum did not match")
                return
            } catch (e: IOException) {
                lastFailure = e
                file.delete()
            } finally { connection?.disconnect() }
        }
        throw IOException("Could not download verified Java ${pack.java}", lastFailure)
    }
}
