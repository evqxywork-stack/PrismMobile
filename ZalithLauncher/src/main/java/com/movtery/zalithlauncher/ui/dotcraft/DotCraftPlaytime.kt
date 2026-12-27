package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.os.SystemClock
import android.util.AtomicFile
import java.io.File
import java.nio.file.Files

/** Foreground game-activity time only. Local, never uploaded. */
object DotCraftPlaytime {
    data class InstanceStats(val seconds:Long=0,val lastPlayed:Long=0)
    private data class Session(val start:Long,val wall:Long,val directory:File?)
    private var session:Session?=null
    private fun file(c:Context)=AtomicFile(File(c.filesDir,"dotcraft-playtime-ms"))
    private fun read(c:Context)=runCatching{file(c).readFully().decodeToString().toLong().coerceAtLeast(0)}.getOrDefault(0L)
    private fun metadata(directory:File):File?{
        val path=File(directory,"DotCraft")
        if(Files.isSymbolicLink(directory.toPath())||Files.isSymbolicLink(path.toPath()))return null
        return path
    }
    private fun instanceFile(directory:File)=metadata(directory)?.let{File(it,"foreground-playtime-v1")}
        ?.takeUnless{Files.isSymbolicLink(it.toPath())||Files.isSymbolicLink(File(it.path+".bak").toPath())}
    private fun readInstance(directory:File):Pair<Long,Long>{
        val raw=instanceFile(directory)?:return 0L to 0L
        if(raw.length()>256)return 0L to 0L
        return runCatching{
            val values=AtomicFile(raw).readFully().decodeToString().split(',')
            (values[0].toLong().coerceAtLeast(0L)) to (values[1].toLong().coerceAtLeast(0L))
        }.getOrDefault(0L to 0L)
    }
    private fun write(file:AtomicFile,value:String){
        runCatching{val out=file.startWrite();try{out.write(value.toByteArray());file.finishWrite(out)}catch(t:Throwable){file.failWrite(out);throw t}}
    }
    private fun record(directory:File,elapsed:Long,wall:Long){
        val target=instanceFile(directory)?:return
        if(!directory.isDirectory)return
        val old=readInstance(directory)
        val total=old.first+(elapsed.coerceAtLeast(0).coerceAtMost(Long.MAX_VALUE-old.first))
        target.parentFile?.mkdirs()
        write(AtomicFile(target),"${total},${maxOf(old.second,wall)}")
    }
    @JvmStatic fun totalSeconds(c:Context)=read(c)/1000L
    fun instanceStats(directory:File):InstanceStats=readInstance(directory).let{InstanceStats(it.first/1000L,it.second)}
    @JvmStatic @Synchronized fun resume(context:Context,directory:File?){
        if(session!=null)return
        val now=SystemClock.elapsedRealtime();val wall=System.currentTimeMillis()
        session=Session(now,wall,directory)
        directory?.let{record(it,0,wall)}
    }
    @JvmStatic @Synchronized fun pause(c:Context){
        val old=session?:return
        session=null
        val elapsed=(SystemClock.elapsedRealtime()-old.start).coerceAtLeast(0)
        val previous=read(c)
        write(file(c),(previous+elapsed.coerceAtMost(Long.MAX_VALUE-previous)).toString())
        old.directory?.let{record(it,elapsed,old.wall)}
    }
}
