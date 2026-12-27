package com.movtery.zalithlauncher.feature.mod

import android.content.Context
import android.widget.Toast
import com.movtery.zalithlauncher.task.TaskExecutors
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.task.Task
import com.movtery.zalithlauncher.utils.file.FileHandler
import com.movtery.zalithlauncher.utils.file.FileSearchProgress
import org.apache.commons.io.FileUtils
import java.io.File
import java.util.concurrent.atomic.AtomicLong

class ModToggleHandler(
    mContext: Context,
    private val mSelectedFiles: List<File>,
    private val onEndTask: Task<*>
) : FileHandler(mContext), FileSearchProgress {
    private val foundFiles = mutableListOf<File>()
    private val totalFileSize = AtomicLong(0)
    private val fileSize = AtomicLong(0)
    private val fileCount = AtomicLong(0)
    private val failures = AtomicLong(0)

    fun start() {
        super.start(this)
    }

    private fun addFile(file: File) {
        foundFiles.add(file)
        fileCount.addAndGet(1)
        fileSize.addAndGet(FileUtils.sizeOf(file))
    }

    override fun searchFilesToProcess() {
        mSelectedFiles.forEach {
            currentTask?.let { task -> if (task.isCancelled) return@forEach }
            if (it.isFile) addFile(it)
        }
        currentTask?.let { task -> if (task.isCancelled) return }
        totalFileSize.set(fileSize.get())
    }

    override fun processFile() {
        (foundFiles).forEach {
            currentTask?.let { task -> if (task.isCancelled) return@forEach }

            fileSize.addAndGet(-FileUtils.sizeOf(it))
            fileCount.getAndDecrement()

            val fileName = it.name
            if (fileName.endsWith(ModUtils.JAR_FILE_SUFFIX)) {
                if(!ModUtils.disableMod(it))failures.incrementAndGet()
            } else if (fileName.endsWith(ModUtils.DISABLE_JAR_FILE_SUFFIX)) {
                if(!ModUtils.enableMod(it))failures.incrementAndGet()
            }
        }
    }

    override fun getCurrentFileCount() = fileCount.get()

    override fun getTotalSize() = totalFileSize.get()

    override fun getPendingSize() = fileSize.get()

    override fun onEnd() {
        onEndTask.execute()
        val count=failures.getAndSet(0)
        if(count>0)TaskExecutors.runInUIThread{
            Toast.makeText(context,DesktopUi(context).tr("Could not change $count mod file(s) without replacement","Не удалось безопасно изменить файлов модов: $count"),Toast.LENGTH_LONG).show()
        }
    }
}