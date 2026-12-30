package com.movtery.zalithlauncher.feature.mod

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.moandjiezana.toml.Toml
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.util.Locale
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

/** Read-only metadata inspection. Not a replacement for the loader's constraint solver. */
object PrismModAudit {
    private const val META_LIMIT=1024*1024
    private const val NESTED_LIMIT=12*1024*1024
    private const val NESTED_BUDGET=64*1024*1024
    private const val MAX_FILES=1000
    private val idPattern=Regex("[a-z][a-z0-9_-]{0,127}")
    private val builtins=setOf("minecraft","java","fabricloader","quilt_loader","forge","neoforge","fml","mcp","liteloader")
    private val descriptors=listOf("fabric.mod.json","quilt.mod.json","META-INF/neoforge.mods.toml","META-INF/mods.toml","mcmod.info")
    private const val jarJar="META-INF/jarjar/metadata.json"
    data class Mod(val id:String,val version:String,val provides:Set<String> = emptySet(),val requires:Set<String> = emptySet(),val breaks:Set<String> = emptySet())
    data class Jar(val file:File,val enabled:Boolean,val mods:List<Mod>,val embeddedIds:Set<String> = emptySet(),val incomplete:Boolean=false)
    enum class Problem { DUPLICATE, MISSING, DISABLED, INCOMPATIBLE }
    data class Issue(val problem:Problem,val id:String,val files:List<String>,val dependency:String?=null)
    data class Report(val jars:List<Jar>,val issues:List<Issue>,val truncated:Boolean=false)
    private data class Metadata(val mods:List<Mod>,val nested:List<String> = emptyList(),val incomplete:Boolean=false)
    private class Budget(var bytes:Int=NESTED_BUDGET,var count:Int=128) {
        fun charge(n:Int){bytes-=n;if(bytes<0)throw IOException("Nested archive budget exceeded")}
    }

    fun isModFile(file:File)=file.isFile && !Files.isSymbolicLink(file.toPath()) &&
        (file.name.endsWith(".jar",true)||file.name.endsWith(".jar.disabled",true))
    fun isEnabled(file:File)=file.name.endsWith(".jar",true)
    fun list(directory:File):List<File> = directory.listFiles()?.filter(::isModFile)?.sortedBy { it.name.lowercase(Locale.ROOT) }.orEmpty()
    /** No replacement of an existing enabled/disabled file. */
    fun setEnabled(directory:File,file:File,value:Boolean):File {
        require(isModFile(file)&&file.parentFile?.canonicalFile==directory.canonicalFile){"Invalid mod file"}
        if(isEnabled(file)==value)return file
        val target=File(directory,if(value)file.name.dropLast(".disabled".length) else file.name+".disabled")
        Files.move(file.toPath(),target.toPath())
        return target
    }

    fun scan(directory:File,loader:String?):Report {
        val files=list(directory)
        val jars=files.take(MAX_FILES).map {
            if(Thread.currentThread().isInterrupted)throw InterruptedException()
            inspect(it,loader)
        }
        val issues=mutableListOf<Issue>()
        val enabled=jars.filter{it.enabled}
        val groups=enabled.flatMap{j->j.mods.map{m->m.id to (j.file.name+" ("+m.version+")")}}
            .groupBy({it.first},{it.second})
        for((id,filesForId) in groups) if(filesForId.distinct().size>1)
            issues.add(Issue(Problem.DUPLICATE,id,filesForId.distinct()))
        val activeIds=enabled.flatMap{j->j.mods.flatMap{listOf(it.id)+it.provides}+j.embeddedIds}.toSet()+builtins
        val disabledIds=jars.filterNot{it.enabled}.flatMap{j->j.mods.flatMap{listOf(it.id)+it.provides}+j.embeddedIds}.toSet()
        enabled.forEach{j->j.mods.forEach{m->
            m.requires.sorted().filterNot(activeIds::contains).forEach {
                issues.add(Issue(if(it in disabledIds)Problem.DISABLED else Problem.MISSING,m.id,listOf(j.file.name),it))
            }
            m.breaks.sorted().filter{it in activeIds && it !in builtins}.forEach{
                issues.add(Issue(Problem.INCOMPATIBLE,m.id,listOf(j.file.name),it))
            }
        }}
        return Report(jars,issues.distinct(),files.size>MAX_FILES)
    }

    private fun inspect(file:File,loader:String?):Jar {
        val enabled=isEnabled(file)
        return runCatching {
            val ids=mutableSetOf<String>()
            var incomplete=false
            ZipFile(file).use{zip->
                fun read(path:String,limit:Int):ByteArray?=zip.getEntry(path)?.let{entry->
                    if(entry.size>limit)throw IOException("Archive entry too large")
                    zip.getInputStream(entry).use{readBounded(it,limit)}
                }
                val meta=parse({p->read(p,META_LIMIT)?.toString(Charsets.UTF_8)},loader)
                incomplete=meta.incomplete
                val budget=Budget()
                meta.nested.distinct().forEach{path->
                    try{
                        val nested=read(path,NESTED_LIMIT)?:throw IOException("Nested file missing")
                        scanNested(nested,loader,1,budget,ids)
                    }catch(_:Exception){incomplete=true}
                }
                Jar(file,enabled,meta.mods,ids,incomplete||meta.mods.isEmpty())
            }
        }.getOrElse{Jar(file,enabled,emptyList(),incomplete=true)}
    }

    private fun scanNested(bytes:ByteArray,loader:String?,depth:Int,budget:Budget,ids:MutableSet<String>){
        if(depth>3 || --budget.count<0)throw IOException("Nested archive limit")
        val data=mutableMapOf<String,ByteArray>()
        var count=0
        ZipInputStream(ByteArrayInputStream(bytes)).use{zip->
            while(true){
                if(Thread.currentThread().isInterrupted)throw InterruptedException()
                val entry=zip.nextEntry?:break
                if(++count>4096)throw IOException("Nested archive entries limit")
                if(entry.isDirectory)continue
                val limit=when {
                    entry.name in descriptors || entry.name==jarJar->META_LIMIT
                    entry.name.endsWith(".jar",true)->NESTED_LIMIT
                    else->0
                }
                val output=if(limit>0)ByteArrayOutputStream()else null
                val buf=ByteArray(8192)
                while(true){
                    val n=zip.read(buf)
                    if(n<0)break
                    budget.charge(n)
                    if(output!=null){if(output.size()+n>limit)throw IOException("Nested entry too large");output.write(buf,0,n)}
                }
                if(output!=null)data[entry.name]=output.toByteArray()
            }
        }
        val meta=parse({p->data[p]?.toString(Charsets.UTF_8)},loader)
        ids.addAll(meta.mods.flatMap{listOf(it.id)+it.provides})
        if(meta.incomplete)throw IOException("Nested metadata incomplete")
        meta.nested.distinct().forEach{path->scanNested(data[path]?:throw IOException("Nested file missing"),loader,depth+1,budget,ids)}
    }
    private fun readBounded(input:InputStream,limit:Int):ByteArray {
        val out=ByteArrayOutputStream()
        val buf=ByteArray(8192)
        while(true){
            val n=input.read(buf);if(n<0)break
            if(out.size()+n>limit)throw IOException("Archive entry too large")
            out.write(buf,0,n)
        }
        return out.toByteArray()
    }
    private fun parse(read:(String)->String?,loader:String?):Metadata {
        val order=when(loader?.lowercase(Locale.ROOT)){
            "fabric"->listOf("fabric.mod.json")
            "quilt"->listOf("quilt.mod.json","fabric.mod.json")
            "forge"->listOf("META-INF/mods.toml","mcmod.info")
            "neoforge"->listOf("META-INF/neoforge.mods.toml","META-INF/mods.toml")
            else->descriptors
        }
        for(path in order) {
            val content=read(path)?:continue
            val meta=when(path){
                "fabric.mod.json"->fabric(JsonParser.parseString(content).asJsonObject)
                "quilt.mod.json"->quilt(JsonParser.parseString(content).asJsonObject.getAsJsonObject("quilt_loader"))
                "mcmod.info"->legacy(JsonParser.parseString(content))
                else->forge(Toml().read(content),loader=="neoforge"||path.contains("neoforge"))
            }
            val jarJarPaths=read(jarJar)?.let{str->JsonParser.parseString(str).asJsonObject.arr("jars")
                .mapNotNull{it.obj()?.str("path")}}.orEmpty()
            return meta.copy(nested=meta.nested+jarJarPaths)
        }
        return Metadata(emptyList(),incomplete=true)
    }
    private fun fabric(o:JsonObject):Metadata {
        val id=o.str("id")?.takeIf(::validId)?:return Metadata(emptyList(),incomplete=true)
        val requires=o.getAsJsonObjectOrNull("depends")?.keySet()?.filter(::validId)?.toSet().orEmpty()
        val breaks=o.getAsJsonObjectOrNull("breaks")?.entrySet()?.filter{
            validId(it.key)&&unconditional(it.value)
        }?.map{it.key}?.toSet().orEmpty()
        return Metadata(listOf(Mod(id,o.str("version")?:"?",o.arr("provides").mapNotNull{it.string()?.takeIf(::validId)}.toSet(),
            requires,breaks)),o.arr("jars").mapNotNull{it.obj()?.str("file")})
    }
    private fun quilt(o:JsonObject):Metadata {
        val id=o.str("id")?.takeIf(::validId)?:return Metadata(emptyList(),incomplete=true)
        // Complex any/all groups, group-qualified names, conditional and optional dependencies
        // are deliberately not interpreted as mandatory individual IDs.
        var incomplete=false
        val req=mutableSetOf<String>()
        val incompatible=mutableSetOf<String>()
        for(e in o.arr("depends")){
            val obj=e.obj()
            val name=e.string()?:obj?.str("id")
            if(obj?.get("optional")?.let{it.isJsonPrimitive&&it.asJsonPrimitive.isBoolean&&it.asBoolean}==true)continue
            if(name==null || !validId(name) || obj?.has("unless")==true){incomplete=true;continue}
            req.add(name)
        }
        for(e in o.arr("breaks")){
            val obj=e.obj()
            val name=e.string()?:obj?.str("id")
            if(name!=null&&validId(name)&&obj?.has("unless")!=true &&
                (obj==null||obj.get("versions")==null||unconditional(obj.get("versions"))))incompatible.add(name)
        }
        val aliases=o.arr("provides").mapNotNull{(it.string()?:it.obj()?.str("id"))?.takeIf(::validId)}.toSet()
        return Metadata(listOf(Mod(id,o.str("version")?:"?",aliases,req,incompatible)),
            o.arr("jars").mapNotNull{it.string()?:it.obj()?.str("file")},incomplete)
    }
    private fun forge(toml:Toml,neo:Boolean):Metadata {
        val mods=toml.getTables("mods").orEmpty().mapNotNull{row->
            val id=row.getString("modId")?.takeIf(::validId)?:return@mapNotNull null
            val req=mutableSetOf<String>();val breaks=mutableSetOf<String>()
            // toml4j reads nested array tables by dotted key.
            toml.getTables("dependencies."+id).orEmpty().forEach{d->
                val dep=d.getString("modId")?.takeIf(::validId)?:return@forEach
                if(d.getString("side")?.equals("SERVER",true)==true)return@forEach
                val type=d.getString("type")
                val mandatory=d.getBoolean("mandatory")
                if((neo && (type=="required"||(type==null&&mandatory!=false))) || (!neo&&mandatory==true))req.add(dep)
                if(neo&&type=="incompatible"&&d.getString("versionRange").orEmpty().let{it==""||it=="*"})breaks.add(dep)
            }
            Mod(id,row.getString("version")?:"?",requires=req,breaks=breaks)
        }
        return Metadata(mods)
    }
    private fun legacy(e:JsonElement):Metadata {
        val entries=if(e.isJsonArray)e.asJsonArray.toList()else e.obj()?.arr("modList").orEmpty()
        return Metadata(entries.mapNotNull{entry->val o=entry.obj()?:return@mapNotNull null
            val id=o.str("modid")?.takeIf(::validId)?:return@mapNotNull null
            Mod(id,o.str("version")?:"?")
        },incomplete=true)
    }
    private fun validId(id:String)=idPattern.matches(id)
    private fun JsonElement.string()=takeIf{isJsonPrimitive&&asJsonPrimitive.isString}?.asString
    private fun JsonElement.obj()=takeIf{isJsonObject}?.asJsonObject
    private fun JsonObject.str(name:String)=get(name)?.string()
    private fun JsonObject.getAsJsonObjectOrNull(name:String)=get(name)?.obj()
    private fun JsonObject.arr(name:String)=get(name)?.takeIf{it.isJsonArray}?.asJsonArray?.toList().orEmpty()
    private fun unconditional(e:JsonElement):Boolean=e.string()=="*"||(e.isJsonArray&&e.asJsonArray.any{it.string()=="*"})
}
