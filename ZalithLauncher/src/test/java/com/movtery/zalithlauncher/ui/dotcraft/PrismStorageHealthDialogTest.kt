package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import com.movtery.zalithlauncher.R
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w960dp-h435dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismStorageHealthDialogTest {
    private fun find(view:View,predicate:(View)->Boolean):View? {
        if(view.visibility!=View.VISIBLE) return null
        if(predicate(view)) return view
        if(view is ViewGroup) for(i in 0 until view.childCount) find(view.getChildAt(i),predicate)?.let{return it}
        return null
    }
    private fun label(view: View, prefix: String) = find(view){ it is TextView && it.text.toString().startsWith(prefix) }
    private fun layout(v: View, w: Int, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0,0,w,h)
    }
    private fun waitFor(v:View, text:String):View {
        repeat(200) {
            shadowOf(Looper.getMainLooper()).idle()
            label(v,text)?.let { return it }
            Thread.sleep(10)
        }
        throw AssertionError("Missing: "+text)
    }
    private fun capture(v:View,w:Int,h:Int,name:String) {
        val out=System.getProperty("dotcraft.visual.dir")?:return
        layout(v,w,h)
        val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File(out,name).outputStream().use{assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it))}
    }

    @Test fun selectedCacheRequiresConfirmationAndActiveTasksPreventDeletion() {
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java)
        val activity=ctl.get();activity.setTheme(R.style.AppTheme)
        ctl.create().start().resume().visible()
        val data=File(activity.cacheDir,"string_cache/storage-health-test.json").apply {
            parentFile!!.mkdirs();writeText("fixture")
        }
        val untouchable=File(activity.cacheDir,"save-fixture.dat").apply { writeText("world") }
        val owner=Fragment()
        activity.supportFragmentManager.beginTransaction().add(owner,"owner").commitNow()
        try {
            PrismStorageHealthDialog.show(owner)
            activity.supportFragmentManager.executePendingTransactions()
            val dialog=activity.supportFragmentManager.findFragmentByTag(PrismStorageHealthDialog.TAG) as PrismStorageHealthDialog
            val v=dialog.requireDialog().window!!.decorView
            val checkbox=waitFor(v,"Метаданные загрузчиков") as CheckBox
            assertFalse(checkbox.isChecked)
            assertFalse(label(v,"Очистить выбранное")!!.isEnabled)
            checkbox.performClick()
            assertTrue(label(v,"Очистить выбранное")!!.isEnabled)
            capture(v,940,415,"prism-storage-health-landscape-ru.png")
            capture(v,360,660,"prism-storage-health-narrow-ru.png")
            label(v,"Очистить выбранное")!!.performClick()
            val confirmation=ShadowDialog.getLatestDialog() as AlertDialog
            assertNotNull(label(confirmation.window!!.decorView,"Очистить эти файлы кэша?"))
            confirmation.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(data.isFile)
            ProgressKeeper.submitProgress("storage-test-active",0,R.string.prism_storage_cleaning)
            label(v,"Очистить выбранное")!!.performClick()
            (ShadowDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            assertNotNull(waitFor(v,"Дождитесь завершения активных задач"))
            assertTrue(data.isFile)
            assertTrue(untouchable.isFile)
        } finally {
            ProgressKeeper.submitProgress("storage-test-active",-1,-1)
            data.delete()
            untouchable.delete()
            ctl.pause().stop().destroy()
        }
    }
}
