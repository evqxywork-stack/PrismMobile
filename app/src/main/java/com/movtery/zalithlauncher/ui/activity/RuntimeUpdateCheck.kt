package com.movtery.zalithlauncher.ui.activity

import com.movtery.zalithlauncher.feature.unpack.Jre
import java.io.File

/** Only the update-only package lacks both of the usual built-in runtimes. */
internal object RuntimeUpdateCheck {
    fun missingRuntimes(embedded: (Jre) -> Boolean, runtimeRoot: File): List<Int> {
        val required = listOf(Jre.JRE_8 to 8, Jre.JRE_21 to 21)
        if (required.any { embedded(it.first) }) return emptyList()
        return required.mapNotNull { (jre, major) ->
            val home = File(runtimeRoot, jre.jreName)
            val hasRelease = File(home, "release").let { it.isFile && it.length() > 0 }
            val hasInstallMarker = File(home, "pojav_version").let { it.isFile && it.length() > 0 }
            // Java 8 uses an architecture subfolder; Java 9+ uses lib/server.
            val lib = File(home, "lib")
            val candidates = listOf(File(lib, "server/libjvm.so"), File(lib, "client/libjvm.so")) +
                lib.listFiles().orEmpty().filter { it.isDirectory }.flatMap { arch ->
                    listOf(File(arch, "server/libjvm.so"), File(arch, "client/libjvm.so"))
                }
            val hasJvm = candidates.any { it.isFile && it.length() > 0 }
            if (hasRelease && hasInstallMarker && hasJvm) null else major
        }
    }
}
