package com.movtery.zalithlauncher.feature.recording

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption

/** Android 8/9 recordings are invisible to the gallery until muxer finalization. */
object LegacyRecordingOutput {
    fun partial(folder:File,name:String):File {
        require(name.startsWith("DotCraft_")&&name.endsWith(".mp4")&&File(name).name==name)
        val file=File(folder,".$name.part")
        Files.createFile(file.toPath())
        return file
    }
    fun publish(partial:File,name:String):File {
        require(name.startsWith("DotCraft_")&&name.endsWith(".mp4")&&File(name).name==name)
        if(partial.name!=".$name.part"||!Files.isRegularFile(partial.toPath(),LinkOption.NOFOLLOW_LINKS))
            throw IOException("Incomplete recording unavailable")
        val completed=File(partial.parentFile,name)
        Files.move(partial.toPath(),completed.toPath())
        return completed
    }
}
