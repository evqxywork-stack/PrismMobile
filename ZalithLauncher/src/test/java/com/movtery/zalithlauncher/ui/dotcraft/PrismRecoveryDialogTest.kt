package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.movtery.zalithlauncher.R
import com.kdt.mcgui.ProgressLayout
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import com.movtery.zalithlauncher.feature.diagnostics.PrismRecovery
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionConfig
import com.movtery.zalithlauncher.feature.version.VersionsManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w960dp-h435dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismRecoveryDialogTest {
    private fun views(v:View):List<View> = listOf(v)+if(v is ViewGroup)(0 until v.childCount).flatMap{views(v.getChildAt(it))}else emptyList()
    @Test fun scanAndExplicitRepairAndCleanCreationThroughRealDialog(){
        val ctl=Robolectric.buildActivity(Activity::class.java)
        val activity=ctl.get();activity.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        val tmp=Files.createTempDirectory(activity.cacheDir.toPath(),"recovery-ui").toRealPath()
        val source=tmp.resolve("versions/existing");Files.createDirectories(source)
        val oldWorld=source.resolve("saves/world/level.dat");Files.createDirectories(oldWorld.parent);Files.write(oldWorld,byteArrayOf(1))
        val version=Version(source.parent.toString(),source.toString(),VersionConfig.createIsolation(source.toFile()),true)
        val payload="expected".toByteArray();val sha=PrismRecovery.hash(payload)
        val metadata="""{"id":"26.3","type":"release","mainClass":"net.minecraft.client.main.Main","downloads":{"client":{"sha1":"$sha","size":${payload.size},"url":"https://piston-data.mojang.com/client.jar"}}}""".toByteArray()
        val official=PrismRecovery.verifyOfficial("26.3",PrismRecovery.hash(metadata),metadata)
        val ref=requireNotNull(PrismRecovery.reference("libraries/test/group/file.jar","https://libraries.minecraft.net/file.jar",sha,payload.size.toLong(),PrismRecovery.Kind.LIBRARY))
        val finding=PrismRecovery.Finding(ref,PrismRecovery.Status.MISSING)
        val report=PrismRecovery.Report(tmp,official,listOf(finding),0,false,"existing")
        var repairCount=0;var created=0;var refreshes=0
        val opened=PrismRecoveryDialog.show(activity,version,{it.run()},{_,_->report},{_,_->
            repairCount++;val restored=PrismRecovery.restore(tmp,ref){_,consume->consume(payload.inputStream())}
            PrismRecovery.RepairResult(if(restored)1 else 0,0,0,null)
        },{created++;PrismRecovery.createCleanAt(source.parent,official,"testbatch")},{refreshes++})
        try{
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue("Unexpected pre-existing tasks: "+ProgressKeeper.snapshot().map{it.key},!ProgressKeeper.hasOngoingTasks())
            val root=opened.window!!.decorView
            fun click(label:String){
                val button=views(root).filterIsInstance<Button>().first{it.text.toString()==label}
                assertTrue("Disabled action $label",button.isEnabled)
                assertTrue(button.performClick())
                shadowOf(Looper.getMainLooper()).idle()
            }
            click("Проверить официальные файлы")
            assertEquals(0,repairCount)
            val text=views(root).filterIsInstance<TextView>().joinToString("\n"){it.text.toString()}
            assertTrue("Recovery result not visible: $text",text.contains("Не проверялись"))
            assertFalse(ProgressKeeper.containsProgress("prism-recovery"))
            assertTrue(text.contains(ref.relative))
            val width=540;val height=375
            root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));root.layout(0,0,width,height)
            System.getProperty("dotcraft.visual.dir")?.let{dir->
                val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);root.draw(Canvas(bitmap))
                File(dir,"prism-recovery-center-ru.png").outputStream().use{assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))}
            }
            click("Восстановить подтверждённые файлы (1)")
            assertEquals(0,repairCount)
            (ShadowDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(Files.exists(tmp.resolve(ref.relative)))
            click("Восстановить подтверждённые файлы (1)")
            (ShadowDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(1,repairCount)
            assertArrayEquals(payload,Files.readAllBytes(tmp.resolve(ref.relative)))
            click("Создать чистую сборку")
            assertEquals(0,created)
            (ShadowDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(1,created);assertEquals(1,refreshes)
            val recovered=source.parent.resolve("Prism Recovery 26.3 testbatch")
            assertArrayEquals(metadata,Files.readAllBytes(recovered.resolve("${recovered.fileName}.json")))
            assertFalse(Files.exists(recovered.resolve("saves")))
            assertFalse(Files.exists(recovered.resolve("mods")))
            assertArrayEquals(byteArrayOf(1),Files.readAllBytes(oldWorld))
            val config=File(VersionsManager.getZalithVersionPath(recovered.toFile()),"VersionConfig.json").readText()
            assertTrue(config.contains("ENABLE"))
            assertTrue(runCatching{PrismRecovery.createCleanAt(source.parent,official,"testbatch")}.isFailure)
            assertNull(shadowOf(activity).nextStartedActivity)
        }finally{
            if(ProgressKeeper.containsProgress("prism-recovery"))ProgressLayout.clearProgress("prism-recovery")
            opened.dismiss();ctl.pause().stop().destroy()
            tmp.toFile().deleteRecursively()
        }
    }
}
