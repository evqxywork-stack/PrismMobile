package com.movtery.zalithlauncher.feature.diagnostics

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.utils.path.PathManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class)
class DiagnosticReportEntryTest {
    @Test fun createsFilteredFileAndSharesWithReadOnlyGrant() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val temp = File(app.cacheDir,"diag-fixture").apply { mkdirs() }
        val game = File(temp,"game").apply { mkdirs() }
        val logs = File(temp,"logs").apply { mkdirs() }
        val oldGame = PathManager.DIR_GAME_HOME
        val oldLogs = runCatching { PathManager.DIR_LAUNCHER_LOG }.getOrNull()
        try {
            PathManager.DIR_GAME_HOME=game.absolutePath
            PathManager.DIR_LAUNCHER_LOG=logs.absolutePath
            File(game,"latestlog.txt").writeText("Info: Renderer: GL4ES\nJVMArg: --accessToken\nJVMArg: do-not-share-my-token\nERROR: shader compilation failed")
            File(logs,"latestcrash.txt").writeText("Exception in game renderer\n")
            File(logs,"accounts.json").writeText("ERROR: unauthorized-private-account")
            val report = DiagnosticReport.create(app)
            val text=report.readText()
            assertTrue(report.canonicalPath.startsWith(app.cacheDir.canonicalPath+File.separator))
            assertTrue(text.contains("shader compilation failed"))
            assertTrue(text.contains("Exception in game renderer"))
            assertFalse(text.contains("do-not-share-my-token"))
            assertFalse(text.contains("unauthorized-private-account"))
            DiagnosticReport.share(app,report)
            val chooser=shadowOf(app).nextStartedActivity
            assertEquals(Intent.ACTION_CHOOSER,chooser.action)
            @Suppress("DEPRECATION")
            val send=chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
            assertEquals(Intent.ACTION_SEND,send.action)
            assertEquals("text/plain",send.type)
            assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            assertEquals(0,send.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        } finally {
            PathManager.DIR_GAME_HOME=oldGame
            if(oldLogs!=null)PathManager.DIR_LAUNCHER_LOG=oldLogs
            temp.deleteRecursively()
        }
    }
}
