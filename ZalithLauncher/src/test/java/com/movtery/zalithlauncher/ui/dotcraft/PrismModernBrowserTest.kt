package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.databinding.FragmentDownloadResourceBinding
import com.movtery.zalithlauncher.feature.download.InfoAdapter
import com.movtery.zalithlauncher.feature.download.enums.*
import com.movtery.zalithlauncher.feature.download.item.InfoItem
import com.movtery.zalithlauncher.feature.download.item.ModInfoItem
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.Tools
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="ru-w960dp-h520dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismModernBrowserTest {
    private fun label(root:View,text:String):View?{
        if(root.visibility!=View.VISIBLE)return null
        if(root is TextView&&root.text.toString()==text)return root
        if(root is ViewGroup)for(i in 0 until root.childCount)label(root.getChildAt(i),text)?.let{return it}
        return null
    }
    private fun layout(root:View,w:Int,h:Int){
        fun exact(){root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));root.layout(0,0,w,h)}
        repeat(3){exact();shadowOf(Looper.getMainLooper()).idle()};exact()
    }
    private fun tap(root:View,target:View){
        val a=IntArray(2);val b=IntArray(2);root.getLocationOnScreen(a);target.getLocationOnScreen(b)
        val x=(b[0]-a[0]+target.width/2).toFloat();val y=(b[1]-a[1]+target.height/2).toFloat()
        assertTrue("Actual target is onscreen",x in 0f..root.width.toFloat()&&y in 0f..root.height.toFloat())
        val now=android.os.SystemClock.uptimeMillis()
        for(action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)){
            val event=MotionEvent.obtain(now,now,action,x,y,0)
            try{assertTrue(root.dispatchTouchEvent(event))}finally{event.recycle()}
        }
        shadowOf(Looper.getMainLooper()).idle()
    }
    private fun uiDp(a:FragmentActivity,n:Int)=DesktopUi(a).dp(n)
    private fun capture(root:View,name:String){
        val folder=System.getProperty("dotcraft.visual.dir")?:return
        val b=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
        root.draw(Canvas(b));File(folder,name).outputStream().use{assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it))}
    }
    @Test fun populatedRussianBrowserSelectsAdjacentRowsAndOpensActualPreviewActions(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app);app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app);Settings.refreshSettings()
        PrismAppearance.previewForTest(app,PrismAppearance.Mode.NOVA)
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java)
        val a=ctl.get();a.setTheme(R.style.AppTheme);ctl.create().start().resume().visible()
        ContextExecutor.setActivity(a);Tools.currentDisplayMetrics=a.resources.displayMetrics
        try{
            val f=Fragment()
            a.supportFragmentManager.beginTransaction().add(f,"browser-test").commitNow()
            val b=FragmentDownloadResourceBinding.inflate(a.layoutInflater)
            val preview=PrismResourcePreview.install(b)
            b.recyclerView.layoutManager=LinearLayoutManager(a)
            b.recyclerView.itemAnimator=null
            val adapter=InfoAdapter(f,object:InfoAdapter.CallSearchListener{
                override fun isLastPage()=true
                override fun loadMoreResult()=Unit
            })
            var selected:String?=null
            var opened:String?=null
            adapter.onPreview={item,_->
                selected=item.projectId
                b.operateMainLayout.visibility=View.GONE
                preview.visibility=View.VISIBLE
                preview.show(item){opened=item.projectId}
            }
            b.recyclerView.adapter=adapter
            fun item(id:String,title:String,description:String,count:Long,kind:Classify)=
                InfoItem(kind,Platform.MODRINTH,id,id,arrayOf("Fixture"),title,description,count,Date(1701000000000),null,emptyList())
            adapter.setItems(listOf(
                item("test1","Быстрая сборка","Оптимизированная сборка Minecraft для тестового списка.",12500,Classify.MODPACK),
                item("test2","Пакет текстур","Улучшенные текстуры и интерфейс.",3400,Classify.RESOURCE_PACK),
                item("test3","Пример шейдеров","Вариант графики для совместимых устройств.",1800,Classify.SHADER_PACK)
            ))
            val window=PrismWindow(a,"Загрузка контента — Prism Mobile",true,false){}
            window.navRatio=.15f
            listOf("Моды" to R.drawable.dc_prism_loadermods,"Модпаки" to R.drawable.dc_prism_centralmods,
                "Ресурспаки" to R.drawable.dc_prism_resourcepacks,"Шейдеры" to R.drawable.dc_prism_shaderpacks)
                .forEachIndexed{i,p->window.nav(p.first,p.second,i==1){}}
            window.heading("Модпаки",R.drawable.dc_prism_centralmods)
            window.useView(b.root);a.setContentView(window)
            layout(window,960,520)
            assertTrue(b.sortLayout.bottom<=b.downloadLayout.top)
            assertEquals(View.GONE,b.operateLayout.visibility)
            assertTrue(b.downloadLayout.width>=b.root.width-8)
            assertNotNull(b.sortLayout.findViewById<View>(R.id.nova_quick_import))
            val first=label(b.recyclerView,"Быстрая сборка")!!
            val second=label(b.recyclerView,"Пакет текстур")!!
            val row1=generateSequence(first){it.parent as? View}.first{it is PrismResourceRow}
            val row2=generateSequence(second){it.parent as? View}.first{it is PrismResourceRow}
            assertTrue(row1.height>=48&&row2.height>=48)
            tap(window,first);assertEquals("test1",selected);assertTrue(row1.isSelected)
            layout(window,960,520);assertEquals(View.VISIBLE,b.operateLayout.visibility)
            assertTrue(b.operateLayout.left>=b.downloadLayout.right)
            val secondAfterLayout=label(b.recyclerView,"Пакет текстур")!!
            tap(window,secondAfterLayout);assertEquals("test2",selected)
            assertFalse(generateSequence(label(b.recyclerView,"Быстрая сборка")!!){it.parent as? View}.first{it is PrismResourceRow}.isSelected)
            assertTrue(generateSequence(secondAfterLayout){it.parent as? View}.first{it is PrismResourceRow}.isSelected)
            layout(window,960,520);capture(window,"modern-download-browser-populated-ru.png")
            tap(window,label(preview,"Выбрать версию")!!)
            assertEquals("test2",opened)
            tap(window,b.filterToggle);assertEquals(View.VISIBLE,b.operateMainLayout.visibility)
            layout(window,960,520);capture(window,"modern-download-browser-filters-ru.png")
            tap(window,b.filterToggle);assertEquals(View.VISIBLE,preview.visibility)
            layout(window,360,720)
            assertTrue("Narrow details stack below list",b.operateLayout.top>=b.downloadLayout.bottom)
            assertTrue(b.sortLayout.bottom<=b.downloadLayout.top)
            capture(window,"modern-download-browser-portrait-ru.png")
            preview.showEmpty();layout(window,360,720)
            assertEquals(View.GONE,b.operateLayout.visibility)
            assertTrue(b.downloadLayout.height>uiDp(a, 300))
        }finally{ctl.pause().stop().destroy();PrismAppearance.previewForTest(app,PrismAppearance.Mode.CLASSIC)}
    }
}
