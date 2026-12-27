package com.movtery.zalithlauncher.feature.performance

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties

object PerformanceOptions {
    private val keys=setOf("renderDistance","simulationDistance","maxFps","enableVsync","fancyGraphics","graphicsMode","ao","clouds","renderClouds","particles","entityShadows","entityDistanceScaling","biomeBlendRadius","graphicsPreset","improvedTransparency","improvedFog","cutoutLeaves")
    private data class Entry(val original:String,val forced:Set<String>)
    private data class Journal(val profile:String?,val entries:Map<String,Entry>)
    private fun token(s:String)=s.trim().removeSurrounding("\"")
    private fun same(a:String,b:String)=token(a)==token(b) || (token(a).toDoubleOrNull()?.let{it==token(b).toDoubleOrNull()} == true)
    private fun style(old:String,value:String)=if(old.trim().startsWith("\"")&&old.trim().endsWith("\"")) "\"$value\"" else value
    private fun readJournal(file:File):Journal? {
        if(!file.isFile) return null
        val p=Properties().apply{file.inputStream().use{load(it)}}
        val entries=keys.mapNotNull{k->val orig=p.getProperty("$k.original")?:return@mapNotNull null
            val values=p.getProperty("$k.forced")?.split('\n')?.toSet()?.takeIf{it.isNotEmpty()}?:return@mapNotNull null
            k to Entry(orig,values)}.toMap()
        return Journal(p.getProperty("profile"),entries)
    }
    private fun atomicWrite(file:File,write:(FileOutputStream)->Unit) {
        val temp=Files.createTempFile(file.parentFile!!.toPath(),".dotcraft-fps-", ".tmp")
        try {
            FileOutputStream(temp.toFile()).use{write(it);it.fd.sync()}
            try{Files.move(temp,file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)}
            catch(_:AtomicMoveNotSupportedException){Files.move(temp,file.toPath(),StandardCopyOption.REPLACE_EXISTING)}
        }finally{Files.deleteIfExists(temp)}
    }
    private fun writeJournal(file:File,profile:String?,entries:Map<String,Entry>) {
        if(profile==null&&entries.isEmpty()){Files.deleteIfExists(file.toPath());return}
        val p=Properties()
        profile?.let{p.setProperty("profile",it)}
        entries.forEach{(k,v)->p.setProperty("$k.original",v.original);p.setProperty("$k.forced",v.forced.joinToString("\n"))}
        atomicWrite(file){p.store(it,"Prism Mobile reversible performance profile")}
    }
    private fun overrides(base:Map<String,String>,mode:PerformancePreset.Mode,plan:SmartPerformanceAdvisor.Plan?):Map<String,String> {
        if(mode==PerformancePreset.Mode.OFF || mode==PerformancePreset.Mode.QUALITY&&plan==null) return emptyMap()
        val max=mode==PerformancePreset.Mode.MAXIMUM
        val quality=mode==PerformancePreset.Mode.QUALITY
        val out=mutableMapOf<String,String>()
        fun change(k:String,v:String,accepted:(String)->Boolean) {base[k]?.let{if(accepted(token(it)))out[k]=style(it,v)}}
        fun cap(k:String,limit:Int){base[k]?.let{v->token(v).toIntOrNull()?.let{if(it>limit)out[k]=style(v,limit.toString())}}}
        fun bool(k:String,v:Boolean)=change(k,v.toString()){it in listOf("true","false")}
        // On recent clients graphics presets can otherwise override per-option
        // changes. The verified 26.4.1 codec accepts the four named presets;
        // switch only recognized values to custom and journal the original.
        if(plan!=null){
            change("graphicsPreset","custom"){it in listOf("fast","fancy","fabulous","custom")}
            if(!quality){
                bool("improvedTransparency",false)
                if(max)bool("improvedFog",false)
                bool("cutoutLeaves",false)
            }else{
                bool("improvedFog",true);bool("cutoutLeaves",true)
                // Never opt into fabulous/translucency workloads automatically.
                bool("improvedTransparency",false)
            }
        }
        val render=plan?.renderChunks?:if(max)4 else 8
        val simulation=plan?.simulationChunks?:if(max)5 else 6
        if(quality){
            // Quality is an explicit opt-in target. Retain the original values in
            // the journal, and never write settings the installed version lacks.
            change("renderDistance",render.toString()){it.toIntOrNull()!=null}
            change("simulationDistance",simulation.toString()){it.toIntOrNull()!=null}
            bool("fancyGraphics",true);bool("entityShadows",true)
            base["graphicsMode"]?.let{v->if(token(v) in listOf("0","1","2"))out["graphicsMode"]=style(v,"1") else if(token(v) in listOf("fast","fancy","fabulous"))out["graphicsMode"]=style(v,"fancy")}
            change("particles","0"){it in listOf("0","1","2")}
            bool("clouds",true);change("renderClouds","true"){it in listOf("true","false","fast","fancy")}
        }else{
            cap("renderDistance",render);cap("simulationDistance",simulation)
            bool("fancyGraphics",false)
            base["graphicsMode"]?.let{v->if(token(v) in listOf("0","1","2"))out["graphicsMode"]=style(v,"0") else if(token(v) in listOf("fast","fancy","fabulous"))out["graphicsMode"]=style(v,"fast")}
            bool("clouds",false);change("renderClouds","false"){it in listOf("true","false","fast","fancy")};bool("entityShadows",false)
            base["particles"]?.let{v->token(v).toIntOrNull()?.let{if(it<(if(max)2 else 1))out["particles"]=style(v,(if(max)2 else 1).toString())}}
            base["entityDistanceScaling"]?.let{v->token(v).toDoubleOrNull()?.let{val cap=if(max)0.5 else 0.75;if(it>cap)out["entityDistanceScaling"]=style(v,cap.toString())}}
            if(max){cap("biomeBlendRadius",0);base["ao"]?.let{v->when{token(v).toIntOrNull()!=null->out["ao"]=style(v,"0");token(v) in listOf("true","false")->out["ao"]=style(v,"false")}}}
        }
        // Balanced/quality smart profiles cap frame production instead of always
        // asking for unlimited FPS; maximum retains the explicit unlimited mode.
        if(plan==null||max)change("maxFps","260"){it.toIntOrNull()!=null}
        else cap("maxFps",plan.fpsLimit)
        if(max||plan==null&&!quality)bool("enableVsync",false)
        return out.filter{(k,v)->base[k]?.let{!same(it,v)}==true}
    }
    /**
     * Apply each expressly chosen profile revision once per instance, before
     * Minecraft starts. A subsequent launch with the same revision leaves all
     * options alone, including settings the player changed while it was active.
     * OFF restores only values which still match what we originally wrote.
     */
    fun apply(file:File,mode:PerformancePreset.Mode,smartPlan:SmartPerformanceAdvisor.Plan?=null) {
        val journal=File(file.parentFile,".dotcraft-fps-options.properties")
        if(!file.isFile || (mode==PerformancePreset.Mode.OFF&&!journal.isFile)) return
        val plan=smartPlan?.takeIf{it.mode==mode}
        val profile=if(mode==PerformancePreset.Mode.OFF)null else plan?.let{"smart:${mode.id}:${it.revision}"}?:"legacy:${mode.id}"
        val previous=readJournal(journal)
        if(profile!=null&&previous?.profile==profile)return
        // Migration of earlier profile journals: no new opt-in was made, so
        // register the existing state without re-overwriting manual edits.
        if(profile!=null&&plan==null&&previous!=null&&previous.profile==null){
            writeJournal(journal,profile,previous.entries);return
        }
        val content=file.readText();val lines=content.lineSequence().toList()
        val actual=linkedMapOf<String,String>();lines.forEach{line->val i=line.indexOf(':');if(i>0)actual[line.substring(0,i)]=line.substring(i+1)}
        val base=actual.toMutableMap();val recoverable=mutableMapOf<String,Entry>()
        previous?.entries.orEmpty().forEach{(k,e)->actual[k]?.let{v->if(e.forced.any{same(v,it)}){base[k]=e.original;recoverable[k]=e}}}
        val changes=overrides(base,mode,plan)
        val next=changes.mapValues{(k,v)->Entry(base.getValue(k),setOf(v))}
        // Two-phase journal retains the old and new forced values if interrupted mid-application.
        if(profile!=null){
            val pending=recoverable.toMutableMap()
            next.forEach{(k,e)->val prior=pending[k];pending[k]=if(prior!=null&&same(prior.original,e.original))e.copy(forced=prior.forced+e.forced) else e}
            writeJournal(journal,"pending:$profile",pending)
        }
        val target=base+changes
        val changedKeys=keys.filter{k->actual[k]!=target[k]&&target.containsKey(k)}.toSet()
        if(changedKeys.isNotEmpty()){
            val updated=lines.joinToString("\n"){line->val i=line.indexOf(':');val k=if(i>0)line.substring(0,i) else "";if(k in changedKeys)"$k:${target.getValue(k)}" else line}
            atomicWrite(file){it.write(updated.toByteArray(Charsets.UTF_8))}
        }
        writeJournal(journal,profile,next)
    }
}
