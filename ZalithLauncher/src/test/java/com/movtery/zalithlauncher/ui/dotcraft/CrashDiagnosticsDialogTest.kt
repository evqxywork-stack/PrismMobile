package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.utils.path.PathManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w960dp-h435dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CrashDiagnosticsDialogTest {
    private fun texts(view:View): List<String> = (if(view is TextView) listOf(view.text.toString()) else emptyList()) +
        (if(view is ViewGroup) (0 until view.childCount).flatMap { texts(view.getChildAt(it)) } else emptyList())
    private fun await(dialog:AlertDialog,value:String) {
        repeat(300) {
            shadowOf(Looper.getMainLooper()).idle()
            if(texts(dialog.window!!.decorView).any { value in it })return
            Thread.sleep(10)
        }
        error("Missing text: $value")
    }

    @Test fun realDialogReadsSelectedLogAndUpdatesOnRefreshWithoutChangingOriginal() {
        val app=ApplicationProvider.getApplicationContext<Application>()
        val root=File(app.cacheDir,"crash-diag-test").apply{mkdirs()}
        val game=File(root,"selected").apply{mkdirs()}
        val logs=File(game,"logs").apply{mkdirs()}
        val launcherFolder=File(root,"launcher").apply{mkdirs()}
        val runtimeRoot=File(root,"gameHome").apply{mkdirs()}
        val original="ERROR: java.lang.OutOfMemoryError: Java heap space\nERROR: accessToken=private-marker"
        val gameLog=File(logs,"latest.log").apply{writeText(original)}
        // A non-log file must not affect the diagnostic analysis.
        File(launcherFolder,"accounts.json").writeText("ERROR: SIGSEGV")
        val oldGame=PathManager.DIR_GAME_HOME
        val oldLauncher=runCatching{PathManager.DIR_LAUNCHER_LOG}.getOrNull()
        val oldData=runCatching{PathManager.DIR_DATA}.getOrNull()
        PathManager.DIR_GAME_HOME=runtimeRoot.absolutePath
        PathManager.DIR_LAUNCHER_LOG=launcherFolder.absolutePath
        PathManager.DIR_DATA=root.absolutePath
        val ctl=Robolectric.buildActivity(Activity::class.java)
        val activity=ctl.get();activity.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        var dialog:AlertDialog?=null
        try {
            val opened=CrashDiagnosticsDialog.show(activity,game);dialog=opened
            await(opened,"Не хватает памяти Java")
            val visible=texts(opened.window!!.decorView).joinToString("\n")
            assertTrue(visible.contains("Выбранная сборка"))
            assertTrue(visible.contains("Прямой признак"))
            assertTrue(visible.contains("Java heap space"))
            assertFalse(visible.contains("private-marker"))
            assertFalse(visible.contains("SIGSEGV"))
            assertEquals(original,gameLog.readText())
            val view=opened.window!!.decorView
            val width=540; val height=380
            view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));view.layout(0,0,width,height)
            System.getProperty("dotcraft.visual.dir")?.let { output ->
                val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                File(output,"prism-crash-diagnostics-ru.png").outputStream().use{assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))}
            }
            gameLog.writeText("ERROR: unknown error without specific signature")
            opened.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            await(opened,"Причина не определена")
            assertFalse(texts(view).any { "Не хватает памяти Java" in it })
            assertEquals("ERROR: unknown error without specific signature",gameLog.readText())
            assertNull(shadowOf(activity).nextStartedActivity)
        }finally{
            dialog?.dismiss();ctl.pause().stop().destroy()
            PathManager.DIR_GAME_HOME=oldGame
            if(oldLauncher!=null)PathManager.DIR_LAUNCHER_LOG=oldLauncher
            if(oldData!=null)PathManager.DIR_DATA=oldData
            root.deleteRecursively()
        }
    }
}
