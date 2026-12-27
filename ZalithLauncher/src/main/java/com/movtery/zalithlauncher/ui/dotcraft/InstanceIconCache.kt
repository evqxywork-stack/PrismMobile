package com.movtery.zalithlauncher.ui.dotcraft

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.File

/**
 * Real bounded in-memory cache for instance icons. Repeated home selection does
 * not decode the same custom icon again. Changing a file's size/mtime or
 * removing it naturally changes the lookup, including previously failed decodes.
 */
class InstanceIconCache(
    maxBytes:Int=4*1024*1024,
    private val decode:(File)->Bitmap? = ::decodeBounded
){
    private data class Key(val path:String,val size:Long,val modified:Long)
    private data class Entry(val image:Bitmap?)
    private val cache=object:LruCache<Key,Entry>(maxBytes.coerceAtLeast(1024)){
        override fun sizeOf(key:Key,value:Entry)=value.image?.allocationByteCount?.coerceAtLeast(1)?:1024
    }
    fun get(file:File):Bitmap?{
        if(!file.isFile)return null
        val size=file.length()
        if(size<=0||size>MAX_FILE_BYTES)return null
        val key=Key(file.absolutePath,size,file.lastModified())
        cache.get(key)?.let{return it.image}
        val result=runCatching{decode(file)}.getOrNull()
        // Do not publish a stale decode if the user replaced an icon while loading it.
        if(!file.isFile||file.length()!=size||file.lastModified()!=key.modified)return null
        cache.put(key,Entry(result))
        return result
    }
    fun clear(){cache.evictAll()}
    internal fun bytesForTest()=cache.size()
    companion object{
        const val MAX_FILE_BYTES=32L*1024*1024
        private fun decodeBounded(file:File):Bitmap?{
            val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            BitmapFactory.decodeFile(file.path,bounds)
            if(bounds.outWidth<=0||bounds.outHeight<=0)return null
            var sample=1
            while(maxOf(bounds.outWidth,bounds.outHeight)/sample>256)sample*=2
            val bitmap=BitmapFactory.decodeFile(file.path,BitmapFactory.Options().apply{inSampleSize=sample})?:return null
            val largest=maxOf(bitmap.width,bitmap.height)
            if(largest<=256)return bitmap
            val ratio=256f/largest
            return Bitmap.createScaledBitmap(bitmap,(bitmap.width*ratio).toInt().coerceAtLeast(1),(bitmap.height*ratio).toInt().coerceAtLeast(1),true)
        }
    }
}
