package com.movtery.zalithlauncher.feature.graphics

import java.io.File
import java.security.MessageDigest

/** Mesa's own shader cache; no shaders are rewritten or graphics settings changed.
 * The stable key separates vendor/driver/library updates and the renderer route. */
object EngineShaderCache {
    @JvmStatic fun key(renderer:String,driver:String,build:String,libraryStamp:String):String =
        MessageDigest.getInstance("SHA-256")
            .digest(listOf(renderer,driver,build,libraryStamp).joinToString("\u0000").toByteArray(Charsets.UTF_8))
            .take(12).joinToString("") { "%02x".format(it.toInt() and 255) }

    @JvmStatic fun configure(env: MutableMap<String,String>,directory:File,renderer:String,driver:String,
                            fingerprint:String,library:File) {
        if(env.containsKey("MESA_SHADER_CACHE_DIR") || env.containsKey("MESA_GLSL_CACHE_DIR") ||
            env["MESA_SHADER_CACHE_DISABLE"]=="true" || env["MESA_SHADER_CACHE_DISABLE"]=="1")return
        // Android private cache can be reclaimed by the OS, while normal game launches reuse it.
        val root=File(directory,"prism-engine-shaders")
        val tag=key(renderer,driver,fingerprint,"${library.name}:${library.length()}:${library.lastModified()}")
        val target=File(root,tag)
        if(!target.mkdirs()&&!target.isDirectory)return
        // Supported names for recent and older bundled Mesa versions.
        env["MESA_SHADER_CACHE_DIR"]=target.absolutePath
        env["MESA_GLSL_CACHE_DIR"]=target.absolutePath
        env.putIfAbsent("MESA_SHADER_CACHE_MAX_SIZE","128M")
        // No "unsafe fast math", no error suppressions, no forced offloading.
    }
}
