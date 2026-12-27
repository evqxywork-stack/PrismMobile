package com.movtery.zalithlauncher.feature.download.platform.modrinth

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest

/** Only official Mojang manifests, bounded and checked before a vanilla-only pack becomes visible. */
internal object OfficialPackMinecraft {
    const val manifest="https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
    private val hosts=setOf("piston-meta.mojang.com","launchermeta.mojang.com")
    fun list():JsonObject=JsonParser.parseString(read(manifest,4*1024*1024).toString(Charsets.UTF_8)).asJsonObject
    fun metadata(version:String):ByteArray {
        val entry=list().getAsJsonArray("versions").map{it.asJsonObject}.singleOrNull{it.get("id").asString==version}
            ?:throw IOException("Minecraft version is not in the official manifest")
        val bytes=read(entry.get("url").asString,2*1024*1024)
        verify(bytes,version,entry.get("sha1").asString)
        return bytes
    }
    fun verify(bytes:ByteArray,version:String,sha1:String){
        val hash=MessageDigest.getInstance("SHA-1").digest(bytes).joinToString(""){"%02x".format(it)}
        require(hash.equals(sha1,true)){"Minecraft metadata SHA-1 mismatch"}
        val json=JsonParser.parseString(bytes.toString(Charsets.UTF_8)).asJsonObject
        require(json.get("id").asString==version&&json.get("inheritsFrom")==null&&
            json.get("mainClass")?.asString?.isNotBlank()==true&&json.getAsJsonObject("downloads")?.getAsJsonObject("client")!=null){"Invalid vanilla metadata"}
    }
    private fun read(url:String,maximum:Int):ByteArray {
        val uri=URI(url)
        require(uri.scheme=="https"&&uri.host in hosts&&uri.userInfo==null&&uri.port==-1&&uri.fragment==null&&uri.path.endsWith(".json"))
        val connection=uri.toURL().openConnection() as HttpURLConnection
        connection.instanceFollowRedirects=false
        connection.connectTimeout=15000;connection.readTimeout=20000
        try{
            if(connection.responseCode!=200||connection.contentLengthLong>maximum)throw IOException("Official Minecraft metadata unavailable")
            return connection.inputStream.use{input->
                val out=ByteArrayOutputStream();val buffer=ByteArray(8192)
                while(true){val n=input.read(buffer);if(n<0)break
                    if(out.size()+n>maximum)throw IOException("Minecraft metadata too large")
                    out.write(buffer,0,n)}
                out.toByteArray()
            }
        }finally{connection.disconnect()}
    }
}
