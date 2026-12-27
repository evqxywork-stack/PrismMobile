package com.movtery.zalithlauncher.feature.graphics

import android.content.Context
import com.google.gson.JsonParser
import com.movtery.zalithlauncher.feature.customprofilepath.ProfilePathHome
import com.movtery.zalithlauncher.feature.version.VersionConfig
import com.movtery.zalithlauncher.feature.world.WorldArchives
import com.movtery.zalithlauncher.renderer.renderers.NativeVulkanRenderer
import net.kdt.pojavlaunch.JMinecraftVersionList
import net.kdt.pojavlaunch.Tools
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.UUID

/** Prepare a new isolated vanilla profile, never a copy of the user's active instance.
 * The normal launch route downloads libraries/client and selects the Java runtime. */
object GraphicsTestInstaller {
    val versions=listOf("26.3","26.4.1")
    private const val VERSION_MANIFEST="https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
    private const val MAX_LIST=4*1024*1024
    private const val MAX_METADATA=2*1024*1024

    fun create(context:Context, version:String):String {
        require(version in versions)
        WorldArchives.requireGameStopped(context)
        val root=File(ProfilePathHome.getVersionsHome()).canonicalFile
        val list=readHttps(VERSION_MANIFEST,MAX_LIST)
        val entries=JsonParser.parseString(list.toString(Charsets.UTF_8)).asJsonObject.getAsJsonArray("versions")
        val item=entries.map{it.asJsonObject}.singleOrNull{
            it.get("id")?.asString==version && it.get("type")?.asString=="release"
        }?:throw IOException("Official test version unavailable")
        val sha1=item.get("sha1")?.asString?:throw IOException("Missing official metadata hash")
        val url=item.get("url")?.asString?:throw IOException("Missing official metadata URL")
        requireMetadataUrl(url)
        val payload=readHttps(url,MAX_METADATA)
        val metadata=verifyMetadata(payload,sha1,version)
        val selected=ModernLwjgl.select(metadata)?:throw IOException("No modern Android LWJGL route for this client")
        require(selected.sdl && selected.needsOpenGLArgument && ModernLwjgl.available(context,selected)){
            "Modern graphics bridge is unavailable on this device"
        }
        check(Tools.checkVulkanSupport(context.packageManager) && context.packageManager.hasSystemFeature(
            android.content.pm.PackageManager.FEATURE_VULKAN_HARDWARE_VERSION,(1 shl 22) or (2 shl 12))){"Vulkan 1.2 not advertised"}
        WorldArchives.requireGameStopped(context)
        require(root==File(ProfilePathHome.getVersionsHome()).canonicalFile){"Profile root changed during preparation"}
        return createProfile(root,version,payload)
    }

    /** Metadata is trusted only via the official manifest's SHA-1 and exact vanilla ID. */
    internal fun verifyMetadata(payload:ByteArray, sha1:String, version:String):JMinecraftVersionList.Version {
        require(version in versions && payload.size in 1..MAX_METADATA && Regex("^[a-fA-F0-9]{40}$").matches(sha1))
        val digest=MessageDigest.getInstance("SHA-1").digest(payload).joinToString(""){"%02x".format(it)}
        require(digest.equals(sha1,true)){"Official metadata integrity check failed"}
        val result=Tools.GLOBAL_GSON.fromJson(payload.toString(Charsets.UTF_8),JMinecraftVersionList.Version::class.java)
            ?:throw IOException("Missing vanilla manifest")
        require(result.id==version && result.type=="release" && result.inheritsFrom.isNullOrBlank()){
            "Expected an exact official vanilla release"
        }
        require(!result.mainClass.isNullOrBlank() && !result.libraries.isNullOrEmpty()){
            "Incomplete official release metadata"
        }
        val client=result.downloads?.get("client")?:throw IOException("Missing client download")
        require(Regex("^[a-fA-F0-9]{40}$").matches(client.sha1.orEmpty()) && !client.url.isNullOrBlank()){
            "Incomplete official client metadata"
        }
        val location=URI(client.url)
        require(location.scheme=="https" && location.host in setOf("piston-data.mojang.com","launcher.mojang.com") &&
            location.userInfo==null && location.port==-1 && location.fragment==null){"Untrusted client host"}
        return result
    }

    internal fun requireMetadataUrl(value:String) {
        val uri=URI(value)
        require(uri.scheme=="https" && uri.host in setOf("piston-meta.mojang.com","launchermeta.mojang.com") &&
            uri.userInfo==null && uri.fragment==null && uri.port==-1 && uri.path.endsWith(".json")){
            "Untrusted metadata URL"
        }
    }

    private fun readHttps(url:String,maximum:Int):ByteArray {
        requireMetadataUrl(url)
        val connection=URI(url).toURL().openConnection() as HttpURLConnection
        connection.instanceFollowRedirects=false
        connection.connectTimeout=15000
        connection.readTimeout=20000
        try{
            if(connection.responseCode!=200)throw IOException("Official manifest HTTP ${connection.responseCode}")
            if(connection.contentLengthLong>maximum)throw IOException("Official manifest too large")
            connection.inputStream.use{input->
                val out=ByteArrayOutputStream()
                val buffer=ByteArray(8192)
                var total=0
                while(true){
                    val amount=input.read(buffer)
                    if(amount<0)break
                    total+=amount
                    if(total>maximum)throw IOException("Official manifest too large")
                    out.write(buffer,0,amount)
                }
                return out.toByteArray()
            }
        }finally{connection.disconnect()}
    }

    internal fun createProfile(root:File, version:String, metadata:ByteArray, suffix:()->String={UUID.randomUUID().toString().take(8)}):String{
        require(version in versions)
        require(!Files.isSymbolicLink(root.toPath()))
        if(!root.isDirectory && !root.mkdirs())throw IOException("Cannot create instances folder")
        val folder=File(root,"Prism Graphics ${version} ${suffix().also{require(Regex("^[A-Za-z0-9]{4,16}$").matches(it))}}")
        // Atomic directory creation refuses all pre-existing paths, including incomplete instances.
        Files.createDirectory(folder.toPath())
        try{
            val config=VersionConfig.createIsolation(folder).apply{
                setRenderer(NativeVulkanRenderer.IDENTIFIER)
                setDriver("System Vulkan")
                setGraphicsProfile("off")
            }
            config.saveWithThrowable()
            // Config is written first, then the version becomes visible. No existing game folder is changed.
            Files.write(File(folder,"${folder.name}.json").toPath(),metadata,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)
            return folder.name
        }catch(e:Throwable){
            // Do not recursively erase the reserved path; an incomplete new folder is safer than touching unknown files.
            throw IOException("Could not finish the new isolated test instance",e)
        }
    }
}
