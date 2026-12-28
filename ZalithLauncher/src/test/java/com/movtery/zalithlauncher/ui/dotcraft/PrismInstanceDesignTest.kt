package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.feature.version.*
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.ui.fragment.VersionManagerFragment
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
import java.io.*
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="ru-w960dp-h435dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismInstanceDesignTest {
    private fun init():Application{
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app)
        File(PathManager.DIR_ACCOUNT_NEW).mkdirs();File(PathManager.DIR_MULTIRT_HOME).mkdirs()
        Settings.refreshSettings();return app
    }
    private fun find(view:View,predicate:(View)->Boolean):View?{
        if(predicate(view))return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),predicate)?.let{return it}
        return null
    }
    private fun text(view:View,wanted:String)=find(view){it is TextView&&it.text.toString().contains(wanted)}
    private fun click(view:View,label:String){
        val target=find(view){it.contentDescription==label && it.isClickable}?:find(view){it is Button&&it.text.toString()==label}
        assertNotNull("Missing action: $label",target)
        assertTrue(target!!.performClick());shadowOf(Looper.getMainLooper()).idle()
    }
    private fun waitFor(view:View,wanted:String){
        repeat(150){
            shadowOf(Looper.getMainLooper()).idle()
            if(text(view,wanted)!=null)return
            Thread.sleep(10)
        }
        fail("Missing loaded text: $wanted")
    }
    private fun render(name:String,view:View,width:Int=960,height:Int=435){
        view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY))
        view.layout(0,0,width,height)
        shadowOf(Looper.getMainLooper()).idle()
        // The shared window may reflow its action strip during the first measure.
        view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY))
        view.layout(0,0,width,height)
        val out=System.getProperty("dotcraft.visual.dir")?:return
        val b=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b));File(out,name).outputStream().use{b.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    private fun DataOutputStream.tag(type:Int,key:String){writeByte(type);writeUTF(key)}
    private fun DataOutputStream.string(key:String,value:String){tag(8,key);writeUTF(value)}
    private fun source(app:Application):Version{
        val root=File(app.cacheDir,"instance-design").apply{deleteRecursively();mkdirs()}
        val dir=File(root,"Sample").apply{mkdirs()}
        File(dir,"Sample.json").writeText("""{"id":"26.3","libraries":[{"name":"org.lwjgl:lwjgl:3.4.3"},{"name":"org.lwjgl:lwjgl-sdl:3.4.3"}],"javaVersion":{"majorVersion":25,"component":"java-runtime-delta"}}""")
        File(dir,"Sample.jar").writeText("fixture")
        File(dir,"mods").mkdirs();File(dir,"mods/example.jar").writeText("mod")
        File(dir,"options.txt").writeText("renderDistance:8")
        File(dir,"dotcraft-notes.txt").writeText("Initial notes")
        val world=File(dir,"saves/folder01").apply{mkdirs()}
        DataOutputStream(GZIPOutputStream(File(world,"level.dat").outputStream())).use{out->with(out){
            tag(10,"");tag(10,"Data");string("LevelName","Лесной мир");tag(3,"GameType");writeInt(1)
            tag(10,"Version");string("Name","26.3");writeByte(0);writeByte(0);writeByte(0)
        }}
        DataOutputStream(File(dir,"servers.dat").outputStream()).use{out->with(out){
            tag(10,"");tag(9,"servers");writeByte(10);writeInt(1);string("name","Тестовый сервер");string("ip","example.invalid");writeByte(0);writeByte(0)
        }}
        File(dir,"logs").mkdirs();File(dir,"logs/latest.log").writeText("old log\n"+"line\n".repeat(50000)+"latest marker\n")
        val cfg=VersionConfig(dir).apply{setIsolationType(VersionConfig.IsolationType.ENABLE);setGraphicsProfile("off");saveWithThrowable()}
        VersionInfo("26.3",arrayOf()).save(dir)
        return Version(root.path,dir.path,cfg,true)
    }
    @Test fun realInstanceWorldServerLogAndNotesPages()=instancePages(false)
    @Test fun modernRealInstancePagesAndComponentTouches()=instancePages(true)
    @Test fun modernActualPortraitInstanceComponentTouches()=instancePages(true,true)
    private fun instancePages(modern:Boolean,portrait:Boolean=false){
        // Use the real Activity qualifiers for portrait, not a manually remeasured portrait
        // child inside a still-landscape host. The latter can recreate rows when the looper runs.
        org.robolectric.RuntimeEnvironment.setQualifiers(if(portrait)"ru-w360dp-h720dp-port-mdpi" else "ru-w960dp-h435dp-land-mdpi")
        val app=init();val v=source(app)
        val oldAppearance=PrismAppearance.get(app)
        assertTrue(PrismAppearance.previewForTest(app,if(modern)PrismAppearance.Mode.NOVA else PrismAppearance.Mode.CLASSIC))
        val prefix=if(modern)"prism-modern-" else "prism-"
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java)
        val host=ctl.get();host.setTheme(R.style.AppTheme);ctl.create().start().resume().visible()
        ContextExecutor.setActivity(host);Tools.currentDisplayMetrics=host.resources.displayMetrics
        val field=VersionsManager::class.java.getDeclaredField("versions").apply{isAccessible=true}
        @Suppress("UNCHECKED_CAST") val registry=field.get(VersionsManager) as CopyOnWriteArrayList<Version>
        val old=registry.toList()
        val gameField=VersionsManager::class.java.getDeclaredField("currentGameInfo").apply{isAccessible=true}
        val oldGame=gameField.get(VersionsManager)
        registry.clear();registry.add(v);gameField.set(VersionsManager,CurrentGameInfo(v.getVersionName()))
        try{
            val frame=FrameLayout(host).apply{id=1234};host.setContentView(frame)
            val fragment=VersionManagerFragment()
            host.supportFragmentManager.beginTransaction().add(frame.id,fragment).commitNow()
            val root=fragment.requireView()
            assertNotNull(text(root,"25"))
            assertNotNull(text(root,"3.4.3"))
            assertNotNull(text(root,"SDL3"))
            val screenWidth=if(portrait)360 else 960
            val screenHeight=if(portrait)720 else 435
            val componentCapture=prefix+"instance-components-"+(if(portrait)"portrait-ru.png" else "ru.png")
            render(componentCapture,root,screenWidth,screenHeight)
            if(modern){
                fun tapComponent(description:String,value:String){
                    val first=find(root){it.contentDescription==description&&it.isClickable}!!
                    first.requestRectangleOnScreen(android.graphics.Rect(0,0,first.width,first.height),true)
                    shadowOf(Looper.getMainLooper()).idle()
                    // Re-resolve the row after the scroll/layout so test events cannot target a stale view.
                    val row=find(root){it.contentDescription==description&&it.isClickable}!!
                    val target=find(row){it is TextView&&it.text.toString()==value}!!
                    assertTrue(target.width>0&&target.height>0)
                    val at=IntArray(2);val origin=IntArray(2);target.getLocationOnScreen(at);root.getLocationOnScreen(origin)
                    val x=(at[0]-origin[0]+target.width/2).toFloat();val y=(at[1]-origin[1]+target.height/2).toFloat()
                    assertTrue(x>=0&&x<root.width&&y>=0&&y<root.height)
                    val now=android.os.SystemClock.uptimeMillis()
                    listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP).forEach{a->
                        val event=android.view.MotionEvent.obtain(now,now,a,x,y,0)
                        try{assertTrue("Touch ${a} at (${x},${y}) in ${root.width}×${root.height}",root.dispatchTouchEvent(event))}finally{event.recycle()}
                    }
                    shadowOf(Looper.getMainLooper()).idle();assertTrue(row.isSelected)
                }
                tapComponent("Java 25 Требуется","25")
                assertNotNull(text(root,"Выбрано: Java"))
                if(portrait){
                    tapComponent("Minecraft 26.3 Игра","26.3")
                    assertNotNull(text(root,"Выбрано: Minecraft"))
                    render(componentCapture,root,screenWidth,screenHeight)
                    return
                }
                render(componentCapture,root,screenWidth,screenHeight)
            }
            click(root,"Миры");waitFor(root,"Лесной мир");render(prefix+"instance-worlds-ru.png",root)
            click(root,"Серверы");waitFor(root,"example.invalid");render(prefix+"instance-servers-ru.png",root)
            click(root,"Журнал Minecraft")
            assertNotNull(text(root,"latest marker"));assertNull(text(root,"old log"))
            render(prefix+"instance-log-ru.png",root)
            click(root,"Заметки")
            val edit=find(root){it is EditText&&it.contentDescription=="Заметки сборки"} as EditText
            edit.setText("New draft")
            click(root,"Версия");click(root,"Заметки")
            assertNotNull(text(root,"New draft"))
            click(root,"Сохранить заметки")
            assertEquals("New draft",File(v.getVersionPath(),"dotcraft-notes.txt").readText())
        }finally{
            registry.clear();registry.addAll(old);gameField.set(VersionsManager,oldGame)
            ctl.pause().stop().destroy()
            File(v.getVersionsFolder()).deleteRecursively()
            PrismAppearance.previewForTest(app,oldAppearance)
        }
    }
    @Test fun realSelectiveCloneNeverOverwritesAndTemplateSkipsWorlds(){
        val app=init();val v=source(app);val root=File(v.getVersionsFolder())
        try{
            val copy=PrismInstanceClone.copy(v,"Template",PrismInstanceClone.Options(setOf(PrismInstanceClone.Part.MODS,PrismInstanceClone.Part.SETTINGS)))
            assertTrue(File(copy,"Template.json").isFile)
            assertTrue(File(copy,"Template.jar").isFile)
            assertTrue(File(copy,"mods/example.jar").isFile)
            assertTrue(File(copy,"options.txt").isFile)
            assertFalse(File(copy,"saves").exists())
            assertFalse(File(copy,"servers.dat").exists())
            assertEquals("off",VersionConfig.parseConfig(copy).getGraphicsProfile())
            assertTrue(VersionConfig.parseConfig(copy).isIsolation())
            assertEquals("mod",File(v.getVersionPath(),"mods/example.jar").readText())
            assertThrows(java.nio.file.FileAlreadyExistsException::class.java){
                PrismInstanceClone.copy(v,"Template",PrismInstanceClone.Options(emptySet()))
            }
            assertThrows(IllegalArgumentException::class.java){
                PrismInstanceClone.copy(v,"../unsafe",PrismInstanceClone.Options(emptySet()))
            }
            assertTrue(File(copy,"mods/example.jar").isFile)
            assertTrue(root.listFiles()!!.none{it.name.startsWith(".prism-clone-")})
        }finally{root.deleteRecursively()}
    }
    @Test fun actualTemplateDialogCollectsOptions(){
        val app=init(); val v=source(app)
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java)
        val host=ctl.get();host.setTheme(R.style.AppTheme);ctl.create().start().resume().visible()
        try{
            var plan:Pair<String,PrismInstanceClone.Options>?=null
            val dialog=PrismInstanceCloneDialog.show(host,v){name,options->plan=name to options}
            val root=dialog.window!!.decorView
            render("prism-instance-copy-ru.png",root)
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).performClick()
            assertTrue(plan!!.first.startsWith("Sample"))
            assertTrue(PrismInstanceClone.Part.MODS in plan!!.second.parts)
            assertFalse(PrismInstanceClone.Part.WORLDS in plan!!.second.parts)
        }finally{ctl.pause().stop().destroy();File(v.getVersionsFolder()).deleteRecursively()}
    }
}
