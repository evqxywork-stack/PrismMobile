package com.movtery.zalithlauncher.feature.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.google.gson.JsonParser
import java.io.File
import java.io.InputStream
import java.io.IOException
import java.net.URI
import java.net.HttpURLConnection
import java.security.MessageDigest
import java.util.UUID

/** Private release channels can distribute this manifest as a file, or host it at an explicit HTTPS URL.
 * Every APK is verified independently against the running app's signing certificates. */
data class PrismRelease(
    val packageName: String, val code: Long, val version: String, val bytes: Long,
    val sha256: String, val download: String?, val page: String?, val changes: String
) {
    companion object {
        const val MAX_MANIFEST = 64 * 1024
        const val MAX_APK = 512L * 1024 * 1024
        fun https(value: String): String {
            val url = URI(value.trim())
            require(url.scheme == "https" && !url.host.isNullOrBlank() && url.userInfo == null &&
                url.fragment == null && (url.port == -1 || url.port == 443) && value.length <= 2048) { "Invalid HTTPS URL" }
            return url.toASCIIString()
        }
        fun parse(source: InputStream, expectedPackage: String): PrismRelease {
            val data = source.readNBytesCompat(MAX_MANIFEST)
            val root = JsonParser.parseString(data.toString(Charsets.UTF_8)).asJsonObject
            fun text(key:String) = root.get(key)?.takeUnless{it.isJsonNull}?.asString
            require(text("schema") == "1")
            val pkg = text("package") ?: ""
            require(pkg == expectedPackage)
            val code = text("versionCode")?.toLongOrNull() ?: error("Version code")
            val version = text("versionName") ?: ""
            val size = text("size")?.toLongOrNull() ?: 0L
            val hash = text("sha256")?.lowercase() ?: ""
            require(code in 1..Long.MAX_VALUE && version.matches(Regex("[0-9A-Za-z._+-]{1,60}")) &&
                size in 1..MAX_APK && hash.matches(Regex("[a-f0-9]{64}")))
            val download = text("downloadUrl")?.let(::https)
            val page = text("releasePage")?.let(::https)
            require(download != null || page != null)
            return PrismRelease(pkg,code,version,size,hash,download,page,text("changes").orEmpty().take(8000))
        }
        private fun InputStream.readNBytesCompat(limit:Int):ByteArray {
            val out=java.io.ByteArrayOutputStream()
            val buffer=ByteArray(8192)
            while(true){ val n=read(buffer); if(n<0)break; if(n==0)continue
                require(out.size()+n<=limit){"Manifest too large"};out.write(buffer,0,n) }
            return out.toByteArray()
        }
        /** Explicit HTTPS only, bounded redirects/timeouts, no cookies or tokens. */
        fun <T> open(url:String, block:(InputStream)->T):T {
            var next=https(url)
            repeat(6) {
                val c=URI(next).toURL().openConnection() as HttpURLConnection
                try {
                    c.instanceFollowRedirects=false
                    c.connectTimeout=15000;c.readTimeout=20000
                    c.setRequestProperty("Accept-Encoding","identity")
                    val code=c.responseCode
                    if(code in listOf(301,302,303,307,308)){
                        next=https(URI(next).resolve(c.getHeaderField("Location") ?: error("No redirect")).toString())
                    } else {
                        require(code==200){"HTTP $code"}
                        return c.inputStream.use(block)
                    }
                } finally { c.disconnect() }
            }
            throw IOException("Too many redirects")
        }
        fun installedCode(context:Context):Long=versionCode(context.packageManager.getPackageInfo(context.packageName,0))
        private fun versionCode(info:PackageInfo):Long=if(Build.VERSION.SDK_INT>=28)info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
        private fun certificates(info:PackageInfo):Set<String>{
            @Suppress("DEPRECATION") val signatures=if(Build.VERSION.SDK_INT>=28)info.signingInfo?.apkContentsSigners else info.signatures
            return signatures?.map{sha(it.toByteArray())}?.toSet().orEmpty()
        }
        private fun sha(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).hex()
        private fun ByteArray.hex()=joinToString(""){"%02x".format(it.toInt() and 255)}
        internal fun copyVerified(input:InputStream,file:File,manifest:PrismRelease?):String{
            var total=0L
            val digest=MessageDigest.getInstance("SHA-256")
            try{
                file.outputStream().use{out->
                    val buffer=ByteArray(128*1024)
                    while(true){
                        val n=input.read(buffer);if(n<0)break;if(n==0)continue
                        total+=n;require(total<=(manifest?.bytes ?: MAX_APK)){"APK too large"}
                        digest.update(buffer,0,n);out.write(buffer,0,n)
                    }
                    out.flush()
                }
                val hash=digest.digest().hex()
                require(total>0 && (manifest==null || (total==manifest.bytes && hash==manifest.sha256))){"APK integrity check failed"}
                return hash
            }catch(t:Throwable){file.delete();throw t}
        }
        fun stage(context:Context,input:InputStream,manifest:PrismRelease?):File {
            // Unique private cache path; never replace installed app or user files.
            val file=File(context.cacheDir,"prism-update-${UUID.randomUUID()}.apk")
            try{
                copyVerified(input,file,manifest)
                @Suppress("DEPRECATION") val flags=if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
                val pm=context.packageManager
                val self=pm.getPackageInfo(context.packageName,flags)
                val archive=pm.getPackageArchiveInfo(file.absolutePath,flags)?:error("Invalid APK")
                val signers=certificates(self)
                require(archive.packageName==context.packageName && signers.isNotEmpty() &&
                    certificates(archive)==signers && versionCode(archive)>versionCode(self)){"Wrong package, version or signer"}
                require(manifest==null || (archive.packageName==manifest.packageName &&
                    versionCode(archive)==manifest.code && archive.versionName==manifest.version)){"Release identity mismatch"}
                return file
            }catch(t:Throwable){file.delete();throw t}
        }
    }
}
