package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.AtomicFile
import android.util.LruCache
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.security.MessageDigest
import java.util.Locale
import java.util.PriorityQueue

/**
 * Private, bounded image copies for Prism Next. No game files or SAF documents
 * are modified. Cover imports and screenshot decoding should run on an IO
 * worker. Once decoded, a small LRU reuses the normalized images on redraw.
 *
 * Instance labels never become filesystem paths: their UTF-8 SHA-256 selects
 * a filename in an app-private directory. The background has its own namespace.
 */
object PrismNextCovers {
    internal const val MAX_INPUT_BYTES = 24L * 1024 * 1024
    private const val MAX_PIXELS = 64L * 1024 * 1024
    private const val MAX_DIMENSION = 16_384
    private const val MAX_NORMALIZED_BYTES = 5L * 1024 * 1024
    private const val MAX_SCREENSHOT_ENTRIES = 4096
    private const val SCREENSHOT_CANDIDATES = 8
    private const val SCREENSHOT_CACHE_MILLIS = 2_000L
    private val lock = Any()
    private data class Limit(val width:Int, val height:Int)
    private val coverLimit = Limit(640, 360)
    private val backdropLimit = Limit(1280, 720)
    private val allowedMime = setOf("image/png", "image/jpeg", "image/webp")
    private val screenshotExtensions = setOf("png", "jpg", "jpeg", "webp")

    private data class Stamp(val bytes:Long, val mtime:Long)
    private data class Cached(val stamp:Stamp, val bitmap:Bitmap?)
    private val images = object : LruCache<String,Cached>(16*1024*1024) {
        override fun sizeOf(key:String, value:Cached) =
            value.bitmap?.allocationByteCount?.coerceAtLeast(1) ?: 128
    }
    private data class ScreenshotHint(val modified:Long, val checked:Long, val files:List<File>)
    private val screenshotHints = LruCache<String,ScreenshotHint>(48)

    /** Simulate a fresh launcher process in a native graphics test. */
    internal fun clearMemoryCacheForTest() {
        synchronized(lock){images.evictAll();screenshotHints.evictAll()}
    }

    private fun isLink(file:File) = Files.isSymbolicLink(file.toPath())
    private fun regular(file:File) = Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)
    private fun stamp(file:File, maxBytes:Long):Stamp? {
        if (!regular(file)) return null
        val size=file.length()
        if(size<=0 || size>maxBytes) return null
        return Stamp(size,file.lastModified())
    }

    private fun directory(context:Context, create:Boolean):File? {
        val root = File(context.filesDir, "prism-next-assets-v1")
        if(isLink(root)) return null
        if(!root.isDirectory && (!create || (!root.mkdirs() && !root.isDirectory))) return null
        return root.takeIf{!isLink(it)}
    }

    private fun instanceFilename(instanceId:String):String? {
        // IDs match version directory names. Never interpret separators,
        // control characters, empty paths or extraordinarily long input.
        if(instanceId.length !in 1..256 || instanceId.isBlank() ||
            instanceId == "." || instanceId == ".." ||
            instanceId.any{it=='/' || it=='\\' || it.isISOControl()}) return null
        val digest=MessageDigest.getInstance("SHA-256").digest(instanceId.toByteArray(Charsets.UTF_8))
        return "instance-" + digest.joinToString(""){ "%02x".format(Locale.ROOT,it.toInt() and 255) } + ".png"
    }

    private fun target(context:Context, name:String, create:Boolean):File? {
        val root=directory(context,create) ?: return null
        val file=File(root,name)
        // Android AtomicFile may also work with its .new and .bak files.
        for(candidate in listOf(file,File(root,name+".new"),File(root,name+".bak"))) {
            if(isLink(candidate) || (candidate.exists() && !regular(candidate))) return null
        }
        return file
    }
    private fun privateKey(file:File) = "private:" + file.absolutePath
    private fun photoKey(file:File) = "screenshot:" + file.absolutePath

    private fun decode(file:File, limit:Limit, maxBytes:Long):Bitmap? {
        if(stamp(file,maxBytes)==null) return null
        val bounds=BitmapFactory.Options().apply {inJustDecodeBounds=true;inScaled=false}
        BitmapFactory.decodeFile(file.path,bounds)
        val w=bounds.outWidth;val h=bounds.outHeight
        if(bounds.outMimeType !in allowedMime || w !in 1..MAX_DIMENSION || h !in 1..MAX_DIMENSION ||
            w.toLong()*h>MAX_PIXELS) return null
        // At decode time the bitmap will be at most about 2x the target
        // size in each dimension, even for an enormous source photograph.
        var sample=1
        while(w.toLong()>2L*limit.width*sample || h.toLong()>2L*limit.height*sample) sample*=2
        val raw=BitmapFactory.decodeFile(file.path,BitmapFactory.Options().apply{
            inSampleSize=sample;inScaled=false;inPreferredConfig=Bitmap.Config.ARGB_8888
        }) ?: return null
        if(raw.width.toLong()>3L*limit.width || raw.height.toLong()>3L*limit.height) {
            raw.recycle();return null
        }
        if(raw.width<=limit.width && raw.height<=limit.height) return raw
        val ratio=minOf(limit.width.toDouble()/raw.width,limit.height.toDouble()/raw.height)
        try {
            return Bitmap.createScaledBitmap(raw,(raw.width*ratio).toInt().coerceAtLeast(1),
                (raw.height*ratio).toInt().coerceAtLeast(1),true)
        } finally { raw.recycle() }
    }

    private fun cached(file:File,key:String,limit:Limit,maxBytes:Long):Bitmap? {
        val before=stamp(file,maxBytes) ?: return null
        images.get(key)?.let{if(it.stamp==before && it.bitmap?.isRecycled!=true) return it.bitmap}
        val bitmap=runCatching{decode(file,limit,maxBytes)}.getOrNull()
        if(stamp(file,maxBytes)!=before){bitmap?.recycle();return null}
        images.put(key,Cached(before,bitmap))
        return bitmap
    }

    private fun read(context:Context,name:String,limit:Limit):Bitmap? = runCatching {
        synchronized(lock) {
            val file=target(context,name,false) ?: return@synchronized null
            // Recover an interrupted AtomicFile write before checking its stamp.
            if(!file.exists() && !File(file.path+".bak").exists()) return@synchronized null
            AtomicFile(file).openRead().use{}
            cached(file,privateKey(file),limit,MAX_NORMALIZED_BYTES)
        }
    }.getOrNull()

    fun load(context:Context, instanceId:String):Bitmap? =
        instanceFilename(instanceId)?.let{read(context,it,coverLimit)}

    fun loadBackdrop(context:Context):Bitmap? = read(context,"backdrop.png",backdropLimit)

    private fun copyInput(input:InputStream,file:File):Boolean {
        var total=0L
        file.outputStream().buffered().use { out ->
            val buffer=ByteArray(8192)
            while(true) {
                val n=input.read(buffer)
                if(n<0)break
                if(n==0)return false
                total+=n
                if(total>MAX_INPUT_BYTES)return false
                out.write(buffer,0,n)
            }
        }
        return total>0
    }

    /**
     * Consume and close the caller's SAF input. Copy to a temporary file first
     * so invalid content and failed imports cannot overwrite an existing cover.
     * Always re-encode bounded pixels, not original bytes/metadata.
     */
    private fun write(context:Context,name:String?,input:InputStream,limit:Limit):Boolean {
        var source:File?=null
        var normalized:File?=null
        var image:Bitmap?=null
        return runCatching {
            input.use { stream ->
                if(name==null)return@use false
                val root=synchronized(lock){directory(context,true)} ?: return@use false
                val original=File.createTempFile("next-src-", ".tmp",root).also{source=it}
                if(!copyInput(stream,original)) return@use false
                val bitmap=decode(original,limit,MAX_INPUT_BYTES) ?: return@use false
                image=bitmap
                val encoded=File.createTempFile("next-img-", ".tmp",root).also{normalized=it}
                if(!encoded.outputStream().buffered().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)} ||
                    stamp(encoded,MAX_NORMALIZED_BYTES)==null) return@use false
                synchronized(lock){
                    val file=target(context,name,true) ?: return@synchronized false
                    val atomic=AtomicFile(file)
                    val output=atomic.startWrite()
                    try {
                        encoded.inputStream().buffered().use{it.copyTo(output)}
                        atomic.finishWrite(output)
                    } catch(t:Throwable) {
                        atomic.failWrite(output)
                        throw t
                    }
                    val current=stamp(file,MAX_NORMALIZED_BYTES)
                    val success=current!=null && current.bytes==encoded.length() && !File(file.path+".new").exists()
                    images.remove(privateKey(file))
                    if(success){
                        images.put(privateKey(file),Cached(current!!,bitmap))
                        image=null // published bitmap may still be displayed by an ImageView
                    }
                    success
                }
            }
        }.getOrDefault(false).also {
            image?.recycle()
            source?.delete()
            normalized?.delete()
        }
    }

    fun importCover(context:Context,instanceId:String,input:InputStream):Boolean =
        write(context,instanceFilename(instanceId),input,coverLimit)

    fun importBackdrop(context:Context,input:InputStream):Boolean =
        write(context,"backdrop.png",input,backdropLimit)

    private fun delete(context:Context,name:String):Boolean = runCatching {
        synchronized(lock){
            val file=target(context,name,false) ?: return@synchronized false
            AtomicFile(file).delete()
            images.remove(privateKey(file))
            !file.exists() && !File(file.path+".new").exists() && !File(file.path+".bak").exists()
        }
    }.getOrDefault(false)

    fun remove(context:Context,instanceId:String):Boolean =
        instanceFilename(instanceId)?.let{delete(context,it)} ?: false

    fun removeBackdrop(context:Context):Boolean = delete(context,"backdrop.png")

    /**
     * Read-only cover fallback from the caller's Minecraft screenshots folder.
     * No recursion or symbolic links. Limit directory scanning and remember
     * recent candidates for repeated draws. Decode only a few recent photos.
     */
    fun recentScreenshot(folder:File):Bitmap? = runCatching {
        if(isLink(folder) || !Files.isDirectory(folder.toPath(),LinkOption.NOFOLLOW_LINKS)) return@runCatching null
        val key=folder.absolutePath
        val now=SystemClock.elapsedRealtime()
        val modified=folder.lastModified()
        val hint=screenshotHints.get(key)
        val candidates=if(hint!=null && hint.modified==modified && now-hint.checked in 0..SCREENSHOT_CACHE_MILLIS){
            hint.files
        }else{
            // Keep the most recent handful of paths, not a huge list of files.
            data class Candidate(val file:File,val stamp:Long)
            val order=compareBy<Candidate>{it.stamp}.thenBy{it.file.name}
            val queue=PriorityQueue<Candidate>(SCREENSHOT_CANDIDATES,order)
            Files.newDirectoryStream(folder.toPath()).use{stream->
                var seen=0
                for(path in stream){
                    if(seen++>=MAX_SCREENSHOT_ENTRIES)break
                    val file=path.toFile()
                    if(file.extension.lowercase(Locale.ROOT) !in screenshotExtensions || stamp(file,MAX_INPUT_BYTES)==null)continue
                    val candidate=Candidate(file,file.lastModified())
                    if(queue.size<SCREENSHOT_CANDIDATES)queue.add(candidate)
                    else if(order.compare(candidate,queue.peek())>0){queue.poll();queue.add(candidate)}
                }
            }
            queue.toList().sortedWith(order.reversed()).map{it.file}.also {
                screenshotHints.put(key,ScreenshotHint(modified,now,it))
            }
        }
        val parent=folder.canonicalFile
        for(candidate in candidates){
            if(isLink(candidate) || candidate.canonicalFile.parentFile!=parent)continue
            val bitmap=cached(candidate,photoKey(candidate),coverLimit,MAX_INPUT_BYTES)
            if(bitmap!=null)return@runCatching bitmap
        }
        null
    }.getOrNull()
}
