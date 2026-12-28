package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.kdt.mcgui.ProgressLayout
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.diagnostics.PrismRecovery
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionConfig
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="ru-w720dp-h360dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismModernAuxToolsTest {
    private fun all(v:View):List<View> = listOf(v)+if(v is ViewGroup)(0 until v.childCount).flatMap{all(v.getChildAt(it))}else emptyList()
    private fun settle(root:View){
        root.measure(View.MeasureSpec.makeMeasureSpec(540,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(345,View.MeasureSpec.EXACTLY))
        root.layout(0,0,540,345)
        shadowOf(Looper.getMainLooper()).idle()
    }
    private fun touch(root:ViewGroup,target:View){
        val rect=Rect(0,0,target.width,target.height)
        assertTrue("Target has been laid out",rect.width()>0&&rect.height()>0)
        root.offsetDescendantRectToMyCoords(target,rect)
        assertTrue("Target inside root: $rect",rect.centerX() in 0 until root.width&&rect.centerY() in 0 until root.height)
        val time=SystemClock.uptimeMillis()
        for(action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)){
            val event=MotionEvent.obtain(time,time,action,rect.centerX().toFloat(),rect.centerY().toFloat(),0)
            try{assertTrue("Touch action $action handled",root.dispatchTouchEvent(event))}finally{event.recycle()}
        }
        shadowOf(Looper.getMainLooper()).idle()
    }
    @Test fun realRecoveryTabsReceiveTapsAndKeepActionsSeparate(){
        val ctl=Robolectric.buildActivity(Activity::class.java)
        val host=ctl.get();host.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        val previous=PrismAppearance.get(host)
        assertTrue(PrismAppearance.previewForTest(host,PrismAppearance.Mode.NOVA))
        val rootDir=Files.createTempDirectory(host.cacheDir.toPath(),"modern-recovery").toRealPath()
        val selected=rootDir.resolve("versions/Review");Files.createDirectories(selected)
        val version=Version(selected.parent.toString(),selected.toString(),VersionConfig.createIsolation(selected.toFile()),true)
        val payload="good".toByteArray();val sha=PrismRecovery.hash(payload)
        val metadata="""{"id":"26.3","type":"release","mainClass":"net.minecraft.client.main.Main","downloads":{"client":{"sha1":"$sha","size":${payload.size},"url":"https://piston-data.mojang.com/client.jar"}}}""".toByteArray()
        val official=PrismRecovery.verifyOfficial("26.3",PrismRecovery.hash(metadata),metadata)
        val ref=requireNotNull(PrismRecovery.reference("libraries/test/group/file.jar","https://libraries.minecraft.net/file.jar",sha,payload.size.toLong(),PrismRecovery.Kind.LIBRARY))
        val report=PrismRecovery.Report(rootDir,official,listOf(PrismRecovery.Finding(ref,PrismRecovery.Status.MISSING)),0,false,"Review")
        var scans=0;var repairs=0;var clean=0
        val opened=PrismRecoveryDialog.show(host,version,{it.run()},{_,_->scans++;report},
            {_,_->repairs++;PrismRecovery.RepairResult(0,0,1,null)},{clean++;"unused"},{})
        try{
            shadowOf(Looper.getMainLooper()).idle()
            val root=opened.window!!.decorView as ViewGroup
            settle(root)
            fun tab(label:String)=all(root).filterIsInstance<TextView>().first{it.contentDescription==label}
            fun action(label:String)=all(root).filterIsInstance<Button>().first{it.text.toString()==label}
            val files=tab("Файлы")
            val safe=tab("Чистый запуск")
            val logs=tab("Логи")
            assertTrue(files.isSelected)
            // Navigation is physically sized for touch even in compact landscape.
            for(item in listOf(files,safe,logs))assertTrue("Tab height ${item.height}",item.height>=48)
            assertFalse(action("Создать чистую сборку").isShown)
            touch(root,safe)
            settle(root)
            assertTrue(safe.isSelected)
            assertFalse(files.isSelected)
            assertTrue(action("Создать чистую сборку").isShown)
            assertFalse(action("Проверить официальные файлы").isShown)
            System.getProperty("dotcraft.visual.dir")?.let{dir->
                val bitmap=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
                root.draw(Canvas(bitmap))
                File(dir,"prism-modern-recovery-ru.png").outputStream().use{assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))}
                bitmap.recycle()
            }
            touch(root,logs)
            settle(root)
            assertTrue(logs.isSelected)
            assertTrue(action("Анализ локальных логов").isShown)
            touch(root,files)
            settle(root)
            assertTrue(files.isSelected)
            assertTrue(action("Проверить официальные файлы").isShown)
            assertEquals(0,scans);assertEquals(0,repairs);assertEquals(0,clean)
            // The navigation is presentation only; the same real scan callback remains.
            assertTrue(action("Проверить официальные файлы").performClick())
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(1,scans)
            assertTrue(action("Восстановить подтверждённые файлы (1)").isShown)
            assertTrue(action("Восстановить подтверждённые файлы (1)").performClick())
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(0,repairs)
            (ShadowDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(0,repairs)
            assertFalse(Files.exists(rootDir.resolve(ref.relative)))
        }finally{
            if(ProgressKeeper.containsProgress("prism-recovery"))ProgressLayout.clearProgress("prism-recovery")
            opened.dismiss()
            PrismAppearance.previewForTest(host,previous)
            ctl.pause().stop().destroy()
            rootDir.toFile().deleteRecursively()
        }
    }
    @Test fun realReviewHubShowsDisabledUnavailableToolsAndModernHierarchy(){
        val ctl=Robolectric.buildActivity(androidx.fragment.app.FragmentActivity::class.java)
        val host=ctl.get();host.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        val previous=PrismAppearance.get(host)
        assertTrue(PrismAppearance.previewForTest(host,PrismAppearance.Mode.NOVA))
        var dialog:AlertDialog?=null
        try{
            val owner=androidx.fragment.app.Fragment()
            host.supportFragmentManager.beginTransaction().add(owner,"modern-tools-owner").commitNow()
            PrismReviewTools.show(owner,null)
            shadowOf(Looper.getMainLooper()).idle()
            dialog=ShadowDialog.getLatestDialog() as AlertDialog
            val root=dialog.window!!.decorView
            settle(root)
            fun row(label:String)=all(root).first{it.contentDescription==label}
            assertFalse(row("Game Booster").isEnabled)
            assertFalse(row("Мастер совместимости").isEnabled)
            assertFalse(row("Центр восстановления").isEnabled)
            assertTrue(row("Оптимизированные сборки").isEnabled)
            assertTrue(row("Мобильные настройки").isEnabled)
            val labels=all(root).filterIsInstance<TextView>().joinToString("\n"){it.text.toString()}
            assertTrue(labels.contains("ИНСТРУМЕНТЫ СБОРКИ"))
            assertTrue(labels.contains("ИНСТРУМЕНТЫ ЛАУНЧЕРА"))
            assertTrue(row("Game Booster").minimumHeight>=60)
            System.getProperty("dotcraft.visual.dir")?.let{dir->
                val bitmap=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
                root.draw(Canvas(bitmap))
                File(dir,"prism-modern-game-tools-ru.png").outputStream().use{assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))}
                bitmap.recycle()
            }
        }finally{
            dialog?.dismiss();PrismAppearance.previewForTest(host,previous);ctl.pause().stop().destroy()
        }
    }

}
