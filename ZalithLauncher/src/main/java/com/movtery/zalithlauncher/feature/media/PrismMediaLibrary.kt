package com.movtery.zalithlauncher.feature.media

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.Locale
import java.util.UUID

/** Read only the chosen instance's screenshot folder and this launcher's recording output. */
object PrismMediaLibrary {
    enum class Kind { SCREENSHOT, RECORDING }
    data class Entry(
        val name:String,val kind:Kind,val mime:String,val size:Long,val modified:Long,
        val root:File?=null,val file:File?=null,val mediaUri:Uri?=null
    )
    data class Listing(val entries:List<Entry>,val unavailable:Boolean=false)
    private fun imageMime(name:String)=when(name.substringAfterLast('.', "").lowercase(Locale.ROOT)){
        "png"->"image/png";"jpg","jpeg"->"image/jpeg";"webp"->"image/webp";else->null
    }
    private fun isRecording(name:String)=name.startsWith("DotCraft_") && name.endsWith(".mp4",true)
    fun screenshotFolder(gameDir:File?):File? {
        val game=gameDir?.canonicalFile?:return null
        return File(game,"screenshots").takeUnless{Files.isSymbolicLink(it.toPath())}
    }
    /** A local item must remain a direct regular non-link child of its original root. */
    fun listLocal(folder:File?,kind:Kind):Listing {
        if(folder==null)return Listing(emptyList())
        if(Files.isSymbolicLink(folder.toPath())) return Listing(emptyList(),true)
        if(!folder.exists())return Listing(emptyList())
        return runCatching {
            val root=folder.canonicalFile
            val files=root.listFiles()?:throw IOException("Folder unreadable")
            Listing(files.mapNotNull{f->
                if(!Files.isRegularFile(f.toPath(),LinkOption.NOFOLLOW_LINKS))return@mapNotNull null
                val mime=if(kind==Kind.SCREENSHOT)imageMime(f.name) else if(isRecording(f.name))"video/mp4" else null
                mime?.let{Entry(f.name,kind,it,f.length(),f.lastModified(),root,f)}
            }.sortedWith(compareByDescending<Entry>{it.modified}.thenBy{it.name}))
        }.getOrElse{Listing(emptyList(),true)}
    }
    /** Decode a small real local screenshot thumbnail. Caller runs on a worker; no full-size bitmap retained. */
    fun thumbnail(context:Context,entry:Entry,maxEdge:Int=128):android.graphics.Bitmap? {
        if(entry.kind!=Kind.SCREENSHOT)return null
        return runCatching {
            val edge=maxEdge.coerceIn(48,256)
            val bounds=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
            open(context,entry).use{android.graphics.BitmapFactory.decodeStream(it,null,bounds)}
            if(bounds.outWidth !in 1..32768 || bounds.outHeight !in 1..32768)return@runCatching null
            var sample=1
            while(bounds.outWidth/sample>edge||bounds.outHeight/sample>edge)sample*=2
            open(context,entry).use{android.graphics.BitmapFactory.decodeStream(it,null,android.graphics.BitmapFactory.Options().apply{inSampleSize=sample})}
        }.getOrNull()
    }
    fun screenshots(gameDir:File?)=listLocal(screenshotFolder(gameDir),Kind.SCREENSHOT)
    fun recordings(context:Context):Listing {
        if(Build.VERSION.SDK_INT<29)
            return listLocal(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)?.let{File(it,"DotCraft")},Kind.RECORDING)
        return runCatching{Listing(readStore(context,null))}.getOrElse{Listing(emptyList(),true)}
    }
    private fun readStore(context:Context,only:Uri?):List<Entry>{
        if(Build.VERSION.SDK_INT<29)return emptyList()
        val media=MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val projection=arrayOf(MediaStore.Video.Media._ID,MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.SIZE,MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.RELATIVE_PATH,MediaStore.Video.Media.OWNER_PACKAGE_NAME,
            MediaStore.Video.Media.IS_PENDING)
        val path=Environment.DIRECTORY_MOVIES+"/DotCraft"
        val where="(${MediaStore.Video.Media.RELATIVE_PATH}=? OR ${MediaStore.Video.Media.RELATIVE_PATH}=?) AND ${MediaStore.Video.Media.OWNER_PACKAGE_NAME}=? AND ${MediaStore.Video.Media.IS_PENDING}=0"
        val args=arrayOf(path,path+"/",context.packageName)
        val entries=mutableListOf<Entry>()
        context.contentResolver.query(only?:media,projection,where,args,"${MediaStore.Video.Media.DATE_MODIFIED} DESC")?.use{c->
            while(c.moveToNext()){
                val name=c.getString(1)?:continue
                if(!isRecording(name)||c.getString(5)!=context.packageName||c.getInt(6)!=0)continue
                if(c.getString(4)?.trimEnd('/')!=path)continue
                val uri=ContentUris.withAppendedId(media,c.getLong(0))
                entries.add(Entry(name,Kind.RECORDING,"video/mp4",c.getLong(2),c.getLong(3)*1000L,mediaUri=uri))
            }
        }?:throw IOException("Recording store unavailable")
        return entries
    }
    @Throws(IOException::class)
    fun checkedFile(entry:Entry):File{
        val root=entry.root?:throw IOException("Missing media root")
        val file=entry.file?:throw IOException("Missing media file")
        if(Files.isSymbolicLink(root.toPath()) || root.canonicalFile!=root || file.parentFile!=root ||
            !Files.isRegularFile(file.toPath(),LinkOption.NOFOLLOW_LINKS) ||
            file.canonicalFile.parentFile!=root.canonicalFile || file.name!=entry.name)
            throw IOException("Media changed or outside its folder")
        val allowed=if(entry.kind==Kind.SCREENSHOT)imageMime(file.name)!=null else isRecording(file.name)
        if(!allowed||file.length()!=entry.size||file.lastModified()!=entry.modified)
            throw IOException("Media changed; refresh the list")
        return file
    }
    private fun checkedUri(context:Context,entry:Entry):Uri{
        val uri=entry.mediaUri?:throw IOException("Missing recording URI")
        val fresh=readStore(context,uri).singleOrNull()?:throw IOException("Recording unavailable")
        if(fresh.name!=entry.name||fresh.mediaUri!=uri||fresh.size!=entry.size||fresh.modified!=entry.modified)
            throw IOException("Recording changed; refresh the list")
        return uri
    }
    fun open(context:Context,entry:Entry):InputStream = if(entry.mediaUri!=null)
        context.contentResolver.openInputStream(checkedUri(context,entry))?:throw IOException("Recording unavailable")
    else Files.newInputStream(checkedFile(entry).toPath(),LinkOption.NOFOLLOW_LINKS)

    /** Use the installed narrow FileProvider or a single staged cache copy for custom game paths. */
    fun shareUri(context:Context,entry:Entry):Uri {
        entry.mediaUri?.let{return checkedUri(context,entry)}
        val file=checkedFile(entry)
        val authority=context.packageName+".provider"
        runCatching{FileProvider.getUriForFile(context,authority,file)}.getOrNull()?.let{return it}
        val dir=File(context.cacheDir,"prism-media-share/${UUID.randomUUID()}").apply{if(!mkdirs())throw IOException("Could not stage media")}
        val copy=File(dir,entry.name)
        try{
            open(context,entry).use{input->copy.outputStream().use{output->input.copyTo(output)}}
            return FileProvider.getUriForFile(context,authority,copy)
        }catch(e:Exception){copy.delete();dir.delete();throw e}
    }
    /** Must be called only after an affirmative confirmation in the media manager. */
    fun delete(context:Context,entry:Entry){
        if(entry.mediaUri!=null){
            if(context.contentResolver.delete(checkedUri(context,entry),null,null)!=1)throw IOException("Recording was not deleted")
        }else Files.delete(checkedFile(entry).toPath())
    }
    fun export(context:Context,entry:Entry,destination:Uri){
        require(destination.scheme=="content"){"A document destination is required"}
        open(context,entry).use{input->
            val output=context.contentResolver.openOutputStream(destination,"w")?:throw IOException("Cannot open selected document")
            output.use{input.copyTo(it)}
        }
    }
}
