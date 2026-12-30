package com.movtery.zalithlauncher.feature.update

import org.junit.Test
import org.junit.Assert.*
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest

class PrismReleaseTest {
    private val payload="fake-apk-fixture".toByteArray()
    private val sha=MessageDigest.getInstance("SHA-256").digest(payload).joinToString(""){"%02x".format(it.toInt() and 255)}
    private val pkg="org.test.prism"
    private fun manifest(url:String="https://example.com/app.apk",hash:String=sha,size:Long=payload.size.toLong()) =
        """{"schema":1,"package":"$pkg","versionCode":23,"versionName":"0.10.11-beta","size":$size,"sha256":"$hash","downloadUrl":"$url","changes":"Test"}"""
    private fun parse(s:String=manifest())=PrismRelease.parse(s.byteInputStream(),pkg)
    @Test fun validatesManifestAndHash(){
        val m=parse();assertEquals(23L,m.code);assertEquals(sha,m.sha256)
        val file=File.createTempFile("prism-test",".apk")
        try{assertEquals(sha,PrismRelease.copyVerified(ByteArrayInputStream(payload),file,m));assertArrayEquals(payload,file.readBytes())}finally{file.delete()}
    }
    @Test fun rejectsHttpCredentialsWrongPackageAndOversize(){
        listOf(manifest("http://example.com/app.apk"),
            manifest("https://a:b@example.com/app.apk"),
            manifest().replace(pkg,"other.pkg"),
            manifest(hash="bad"),
            manifest(size=PrismRelease.MAX_APK+1),
            manifest()+" ".repeat(PrismRelease.MAX_MANIFEST)).forEach{
            assertTrue(runCatching{parse(it)}.isFailure)
        }
    }
    @Test fun removesIncompleteOrTamperedApk(){
        val m=parse()
        listOf("short".toByteArray(),ByteArray(payload.size){1},ByteArray(payload.size+1){1}).forEach{bytes->
            val file=File.createTempFile("prism-test",".apk")
            try{
                assertTrue(runCatching{PrismRelease.copyVerified(bytes.inputStream(),file,m)}.isFailure)
                assertFalse(file.exists())
            }finally{file.delete()}
        }
    }
    @Test fun supportsPrivateReleasePageWithoutDirectDownload(){
        val m=parse(manifest().replace("\"downloadUrl\"","\"releasePage\""))
        assertNull(m.download);assertNotNull(m.page)
    }
}
