package com.movtery.zalithlauncher.feature.skins

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.AtomicFile
import java.io.*
import java.nio.file.Files

object SkinPng {
    private const val MAX=1_048_576
    private val magic=byteArrayOf(-119,80,78,71,13,10,26,10)
    /** Reject oversized/corrupt/non-PNG inputs before decoding any pixels. */
    fun decode(input:InputStream):Pair<IntArray,Boolean>{
        val bytes=input.use{
            val out=ByteArrayOutputStream();val temp=ByteArray(8192)
            while(true){val count=it.read(temp);if(count<0)break;require(count>0){"Empty stream read"};require(out.size()+count<=MAX){"PNG too large"};out.write(temp,0,count)}
            out.toByteArray()
        }
        require(bytes.size>=33 && magic.indices.all{bytes[it]==magic[it]} && String(bytes,12,4,Charsets.US_ASCII)=="IHDR"){"PNG required"}
        val header=DataInputStream(ByteArrayInputStream(bytes,8,25))
        require(header.readInt()==13){"Invalid IHDR"};require(header.readInt()==0x49484452){"PNG required"}
        val width=header.readInt();val height=header.readInt()
        require(width==64&&(height==32||height==64)){"Expected 64×64 or 64×32 PNG"}
        val options=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,options)
        require(options.outWidth==64&&(options.outHeight==32||options.outHeight==64)){"Expected 64×64 or 64×32 PNG"}
        val bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{
            inPreferredConfig=Bitmap.Config.ARGB_8888;inScaled=false;inPremultiplied=false
        })?:throw IOException("Invalid PNG")
        try{
            require(bitmap.width==64&&(bitmap.height==32||bitmap.height==64))
            val raw=IntArray(bitmap.width*bitmap.height)
            bitmap.getPixels(raw,0,64,0,0,64,bitmap.height)
            val legacy=bitmap.height==32
            return (if(legacy)SkinLayout.convertLegacy(raw) else raw) to legacy
        }finally{bitmap.recycle()}
    }
    fun encode(pixels:IntArray,out:OutputStream){
        require(pixels.size==4096)
        val bitmap=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888)
        bitmap.setPremultiplied(false);bitmap.setPixels(pixels,0,64,0,0,64,64)
        try{check(bitmap.compress(Bitmap.CompressFormat.PNG,100,out)){"Failed to encode PNG"}}finally{bitmap.recycle()}
    }
}
data class SkinDraft(val pixels:IntArray,val model:SkinModel)
data class SavedSkin(val name:String,val file:File,val model:SkinModel)

/** Separate from account avatar caches; never replaces a downloaded account skin. */
class SkinLibrary(private val directory:File){
    private val saved=File(directory,"saved")
    private val draft=AtomicFile(File(directory,"draft.v1"))
    private fun ensure(){
        require(!Files.isSymbolicLink(directory.toPath())&&!Files.isSymbolicLink(saved.toPath())){"Unexpected link"}
        if(!directory.isDirectory)check(directory.mkdirs())
        if(!saved.isDirectory)check(saved.mkdirs())
    }
    fun loadDraft():SkinDraft?=runCatching{
        if(Files.isSymbolicLink(directory.toPath())||Files.isSymbolicLink(File(directory,"draft.v1").toPath()))return@runCatching null
        DataInputStream(BufferedInputStream(draft.openRead())).use{
            require(it.readInt()==0x534B494E)
            val model=SkinModel.entries.getOrNull(it.readUnsignedByte())?:error("Invalid model")
            val pixels=IntArray(4096){_->it.readInt()};require(it.read()==-1);SkinDraft(pixels,model)
        }
    }.getOrNull()
    fun saveDraft(pixels:IntArray,model:SkinModel){
        require(pixels.size==4096);ensure()
        val stream=draft.startWrite()
        try{
            val out=DataOutputStream(BufferedOutputStream(stream))
            out.writeInt(0x534B494E);out.writeByte(model.ordinal);pixels.forEach{out.writeInt(it)};out.flush()
            draft.finishWrite(stream)
        }catch(e:Exception){draft.failWrite(stream);throw e}
    }
    fun list():List<SavedSkin>{
        if(!saved.isDirectory||Files.isSymbolicLink(saved.toPath())||Files.isSymbolicLink(directory.toPath()))return emptyList()
        return saved.listFiles()?.asSequence()?.filter{it.isFile&&!Files.isSymbolicLink(it.toPath())&&it.name.endsWith(".png",true)}
            ?.sortedByDescending{it.lastModified()}?.take(250)?.map{
                val modelFile=File(saved,it.nameWithoutExtension+".model")
                val model=runCatching{if(Files.isSymbolicLink(modelFile.toPath())||modelFile.length()>20)SkinModel.CLASSIC else SkinModel.valueOf(modelFile.readText())}.getOrDefault(SkinModel.CLASSIC)
                SavedSkin(it.nameWithoutExtension,it,model)
            }?.toList().orEmpty()
    }
    fun open(skin:SavedSkin):SkinDraft{
        require(skin.file.canonicalFile.parentFile==saved.canonicalFile&&!Files.isSymbolicLink(skin.file.toPath())&&!Files.isSymbolicLink(saved.toPath())&&!Files.isSymbolicLink(directory.toPath()))
        val (pixels,legacy)=skin.file.inputStream().let(SkinPng::decode)
        return SkinDraft(pixels,if(legacy)SkinModel.CLASSIC else skin.model)
    }
    fun save(name:String,pixels:IntArray,model:SkinModel):SavedSkin{
        ensure()
        val clean=name.trim().removeSuffix(".png").trim()
        require(clean.length in 1..48 && clean.matches(Regex("[\\p{L}\\p{N} _.-]+")) && clean!="."&&clean!=".." && !clean.startsWith(".")){"Invalid name"}
        var n=clean;var index=2
        while(File(saved,"$n.png").exists()||File(saved,"$n.model").exists()){
            require(index<=1000){"Too many copies"};n="$clean ($index)";index++
        }
        val temp=File.createTempFile("skin-", ".tmp",saved)
        val file=File(saved,"$n.png")
        try{
            temp.outputStream().use{SkinPng.encode(pixels,it)}
            // No REPLACE_EXISTING: a new library copy never overwrites an existing skin.
            Files.move(temp.toPath(),file.toPath())
            try{File(saved,"$n.model").writeText(model.name)}catch(e:IOException){file.delete();throw e}
            return SavedSkin(n,file,model)
        }finally{temp.delete()}
    }
}
