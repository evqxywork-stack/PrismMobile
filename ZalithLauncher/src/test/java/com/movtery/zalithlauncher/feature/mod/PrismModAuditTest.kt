package com.movtery.zalithlauncher.feature.mod

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PrismModAuditTest {
    @get:Rule val temp=TemporaryFolder()
    private fun zipBytes(entries:Map<String,ByteArray>):ByteArray{
        val out=ByteArrayOutputStream()
        ZipOutputStream(out).use{zip->entries.forEach{(key,value)->zip.putNextEntry(ZipEntry(key));zip.write(value);zip.closeEntry()}}
        return out.toByteArray()
    }
    private fun mod(dir:File,name:String,descriptor:String,path:String="fabric.mod.json",nested:Map<String,ByteArray> = emptyMap()):File =
        File(dir,name).apply{writeBytes(zipBytes(mapOf(path to descriptor.toByteArray())+nested))}
    @Test fun fabricCheckFlagsDuplicateMissingDisabledAndIgnoresOptionalAndBundled(){
        val d=temp.newFolder()
        mod(d,"a.jar","""{"id":"alpha","version":"1","depends":{"beta":"*","gamma":"*","inside":"*","java":"*","alias":"*"},"recommends":{"optional":"*"},"breaks":{"other":"*"},"jars":[{"file":"libs/inside.jar"}]}""",nested=mapOf("libs/inside.jar" to zipBytes(mapOf("fabric.mod.json" to """{"id":"inside","version":"1","provides":["alias"]}""".toByteArray()))))
        mod(d,"a2.jar","""{"id":"alpha","version":"2"}""")
        mod(d,"beta.jar.disabled","""{"id":"beta","version":"1"}""")
        mod(d,"other.jar","""{"id":"other","version":"1"}""")
        val report=PrismModAudit.scan(d,"fabric")
        assertEquals(4,report.jars.size)
        assertFalse(report.jars.first{it.file.name=="a.jar"}.incomplete)
        assertEquals(setOf(PrismModAudit.Problem.DUPLICATE,PrismModAudit.Problem.DISABLED,PrismModAudit.Problem.MISSING,PrismModAudit.Problem.INCOMPATIBLE),report.issues.map{it.problem}.toSet())
        assertEquals(setOf("beta","gamma","other"),report.issues.mapNotNull{it.dependency}.toSet())
        assertEquals(2,report.issues.single{it.problem==PrismModAudit.Problem.DUPLICATE}.files.size)
    }
    @Test fun forgeAndNeoForgeUseMandatoryClientOrBothDependencies(){
        val d=temp.newFolder()
        val f="""
            modLoader="javafml"
            loaderVersion="[1,)"
            license="test"
            [[mods]]
            modId="first"
            version="1"
            [[mods]]
            modId="second"
            version="2"
            [[dependencies.first]]
            modId="missing"
            mandatory=true
            versionRange="[1,)"
            side="BOTH"
            [[dependencies.first]]
            modId="optional"
            mandatory=false
            versionRange="[1,)"
            side="BOTH"
            [[dependencies.second]]
            modId="serverside"
            mandatory=true
            versionRange="[1,)"
            side="SERVER"
        """.trimIndent()
        mod(d,"forge.jar",f,"META-INF/mods.toml")
        val report=PrismModAudit.scan(d,"forge")
        assertEquals(listOf("first","second"),report.jars.single().mods.map{it.id})
        assertEquals("missing",report.issues.single().dependency)
        val neo=temp.newFolder()
        mod(neo,"neo.jar",f.replace("mandatory=true","type=\"required\"").replace("mandatory=false","type=\"optional\""),"META-INF/neoforge.mods.toml")
        assertEquals("missing",PrismModAudit.scan(neo,"neoforge").issues.single().dependency)
    }
    @Test fun quiltDoesNotMistakeComplexOptionalRulesForMandatoryIds(){
        val d=temp.newFolder()
        mod(d,"quilt.jar","""{"quilt_loader":{"id":"a","version":"1","depends":["missing",{"id":"optional","optional":true},[{"id":"one"},{"id":"two"}],{"id":"condition","unless":{"id":"another"}}]}}""","quilt.mod.json")
        val report=PrismModAudit.scan(d,"quilt")
        assertEquals("missing",report.issues.single().dependency)
        assertTrue(report.jars.single().incomplete)
    }
    @Test fun enableDisablePreservesBytesAndNeverReplacesAnotherFile(){
        val d=temp.newFolder()
        val f=mod(d,"a.jar","""{"id":"a","version":"1"}""")
        val contents=f.readBytes()
        val disabled=PrismModAudit.setEnabled(d,f,false)
        assertFalse(f.exists());assertArrayEquals(contents,disabled.readBytes())
        File(d,"a.jar").writeText("existing")
        assertTrue(runCatching{PrismModAudit.setEnabled(d,disabled,true)}.isFailure)
        assertEquals("existing",File(d,"a.jar").readText());assertArrayEquals(contents,disabled.readBytes())
        File(d,"a.jar").delete()
        assertArrayEquals(contents,PrismModAudit.setEnabled(d,disabled,true).readBytes())
    }
    private fun hash(f:File)=MessageDigest.getInstance("SHA-1").digest(f.readBytes()).joinToString(""){"%02x".format(it.toInt()and 255)}
    private fun version(id:String,published:String,number:String,hash:String):JsonObject=JsonParser.parseString("""{"id":"$id","project_id":"Project123","version_number":"$number","date_published":"$published","game_versions":["1.21.1"],"loaders":["fabric"],"version_type":"release","files":[{"hashes":{"sha1":"$hash"}}]}""").asJsonObject
    @Test fun updateCheckUsesExactHashCompatibilityAndNeverOffersDowngrade(){
        val dir=temp.newFolder();val a=File(dir,"a.jar").apply{writeText("one")}
        val b=File(dir,"b.jar.disabled").apply{writeText("two")}
        val c=File(dir,"unknown.jar").apply{writeText("unknown")}
        val aa=hash(a);val bb=hash(b);val cc=hash(c)
        val requests=mutableListOf<String>()
        val r=PrismModUpdates.check(dir,"1.21.1","Fabric"){endpoint,body->
            requests.add(endpoint)
            assertEquals("sha1",body.get("algorithm").asString)
            when(endpoint){
                "version_files"->{
                    assertEquals(setOf(aa,bb,cc),body.getAsJsonArray("hashes").map{it.asString}.toSet())
                    JsonObject().apply{add(aa,version("One","2025-01-01T00:00:00Z","1",aa));add(bb,version("Two","2025-01-03T00:00:00Z","2",bb))}
                }
                "version_files/update"->{
                    assertEquals(setOf(aa,bb),body.getAsJsonArray("hashes").map{it.asString}.toSet())
                    assertEquals("fabric",body.getAsJsonArray("loaders")[0].asString)
                    assertEquals("1.21.1",body.getAsJsonArray("game_versions")[0].asString)
                    assertEquals("release",body.getAsJsonArray("version_types")[0].asString)
                    JsonObject().apply{
                        add(aa,version("NewOne","2025-01-02T00:00:00Z","2","different"))
                        add(bb,version("OldTwo","2025-01-01T00:00:00Z","1","other"))
                    }
                }
                else->error("unexpected endpoint")
            }
        }
        assertEquals(listOf("version_files","version_files/update"),requests)
        assertEquals(PrismModUpdates.State.UPDATE,r.first{it.file==a.name}.state)
        assertEquals(PrismModUpdates.State.NO_NEWER_RELEASE,r.first{it.file==b.name}.state)
        assertEquals(PrismModUpdates.State.NOT_FOUND,r.first{it.file==c.name}.state)
        assertTrue(a.exists()&&b.exists()&&c.exists())
        assertTrue(PrismModUpdates.check(dir,"1.21.1","Fabric"){_,_->null}.all{it.state==PrismModUpdates.State.NETWORK_ERROR})
    }
}
