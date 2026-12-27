package com.movtery.zalithlauncher.launch

/** Pure policy: Mojang's declared Java requirement is authoritative. */
object RuntimeCompatibility {
    @JvmStatic
    fun requiredMajor(declared: Int?, baseVersion: String?): Int {
        if (declared != null && declared > 0) return declared
        val id = baseVersion.orEmpty()
        // Verified cut-overs from Mojang manifests: 21w19a Java 16, 1.18-pre2 Java 17,
        // 24w14a Java 21, 26.1-snapshot-1 Java 25. Explicit metadata always wins.
        val weekly = Regex("^(\\d{2})w(\\d{2})[a-z]$").matchEntire(id)
        if (weekly != null) {
            val year = weekly.groupValues[1].toInt()
            val week = weekly.groupValues[2].toInt()
            return when {
                year < 21 || year == 21 && week < 19 -> 8
                year == 21 -> 16
                year in 22..23 || year == 24 && week < 14 -> 17
                year in 24..25 -> 21
                else -> 0
            }
        }
        if (id == "1.18-pre1") return 16
        val year = Regex("^(\\d{2})\\.\\d+(?:\\.\\d+)?(?:[-+].*)?$").matchEntire(id)
            ?.groupValues?.get(1)?.toIntOrNull()
        if (year != null && year >= 26) return 25
        val release = Regex("^1\\.(\\d+)(?:\\.(\\d+))?(?:[-+].*)?$").matchEntire(id)
        if (release != null) {
            val minor = release.groupValues[1].toInt()
            val patch = release.groupValues[2].toIntOrNull() ?: 0
            return when {
                minor >= 21 || minor == 20 && patch >= 5 -> 21
                minor >= 18 -> 17
                minor == 17 -> 16
                else -> 8
            }
        }
        // Old imported alpha/beta, Classic, Indev and Infdev metadata can lack javaVersion.
        if (id.startsWith("rd-") || id.startsWith("inf-") || id.startsWith("in-") ||
            Regex("^[abc]\\d.*$").matches(id)) return 8
        // Unknown/experimental imported IDs must not silently launch with Java 8.
        return 0
    }

    /** 1.17 is Java 16; Java 17 is the supported LTS substitute when Java 16 is absent. */
    @JvmStatic
    fun installationMajor(required: Int): Int = when {
        required <= 8 -> 8
        required == 16 -> 17
        else -> required
    }

    data class Candidate(val name: String, val major: Int)

    /** Never silently pick Java 21/25 for old Minecraft or a lower JVM for a new client. */
    @JvmStatic
    fun chooseAutomatic(required: Int, candidates: List<Candidate>, defaultName: String?): Candidate? {
        val accepted = when {
            required <= 8 -> listOf(8)
            required == 16 -> listOf(16, 17)
            else -> listOf(required)
        }
        for (major in accepted) {
            val matches = candidates.filter { it.major == major }
            if (matches.isNotEmpty()) {
                return matches.firstOrNull { it.name == defaultName }
                    ?: matches.firstOrNull { it.name == "Internal-$major" }
                    ?: matches.sortedBy { it.name }.first()
            }
        }
        return null
    }

    /** Explicit per-instance choices may be newer for modpacks designed for them, never older. */
    @JvmStatic
    fun acceptsExplicit(required: Int, actual: Int) = actual >= maxOf(8, required)

    enum class NativeBackend {
        LEGACY_GLFW,
        MODERN_LWJGL,
        SDL3
    }

    @JvmStatic
    fun nativeBackend(libraries: List<String>): NativeBackend {
        if (libraries.any { it.startsWith("org.lwjgl:lwjgl-sdl:") }) return NativeBackend.SDL3
        if (libraries.any { it.startsWith("org.lwjgl:lwjgl-spvc:") }) return NativeBackend.MODERN_LWJGL
        return NativeBackend.LEGACY_GLFW
    }
}
