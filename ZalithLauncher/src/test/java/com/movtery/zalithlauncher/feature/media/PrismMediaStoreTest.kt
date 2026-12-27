package com.movtery.zalithlauncher.feature.media

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.VideoView
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.appcompat.app.AlertDialog
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.ui.dotcraft.PrismMediaManager
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class)
class PrismMediaStoreTest{
    private fun register(app:Application,authority:String,provider:ContentProvider){
        // A registered shadow alone supports query(), but framework openFile validates the
        // provider's actual authorities. Attach a real ProviderInfo before registering.
        provider.attachInfo(app,ProviderInfo().apply{
            this.authority=authority;packageName=app.packageName;name=provider.javaClass.name
            exported=true;grantUriPermissions=true
        })
        ShadowContentResolver.registerProviderInternal(authority,provider)
    }
    @Test fun ownPublishedRecordingsOnlyAndExportUsesChosenContentUri(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val video=File(app.cacheDir,"test-video").apply{writeText("actual video bytes")}
        val exported=File(app.cacheDir,"exported-video")
        val media=Fixture(app.packageName,video)
        register(app,"media",media)
        register(app,"test-export",object:ContentProvider(){
            override fun onCreate()=true
            override fun query(uri:Uri,p:Array<out String>?,s:String?,a:Array<out String>?,sort:String?):Cursor?=null
            override fun getType(uri:Uri)="video/mp4"
            override fun insert(uri:Uri,v:ContentValues?):Uri?=null
            override fun update(uri:Uri,v:ContentValues?,s:String?,a:Array<out String>?)=0
            override fun delete(uri:Uri,s:String?,a:Array<out String>?)=0
            override fun openFile(uri:Uri,mode:String):ParcelFileDescriptor=ParcelFileDescriptor.open(exported,ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE or ParcelFileDescriptor.MODE_WRITE_ONLY)
        })
        val entries=PrismMediaLibrary.recordings(app).entries
        assertEquals(1,entries.size)
        val selected=entries.single()
        assertEquals("DotCraft_valid.mp4",selected.name)
        assertTrue(media.lastSelection.orEmpty().contains("owner_package_name"))
        assertTrue(media.lastSelection.orEmpty().contains("is_pending"))
        assertEquals("content://media/external/video/media/1",PrismMediaLibrary.shareUri(app,selected).toString())
        PrismMediaLibrary.export(app,selected,Uri.parse("content://test-export/file"))
        assertEquals(video.readText(),exported.readText())
        PrismMediaLibrary.delete(app,selected)
        assertEquals("content://media/external/video/media/1",media.deleted.toString())
    }
    @Test fun recordingManagerOpensInternalPlayerWithPublishedContentUri(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        val video=File(app.cacheDir,"test-video-preview").apply{writeText("fixture; decoder not under test")}
        register(app,"media",Fixture(app.packageName,video))
        val ctl=Robolectric.buildActivity(FragmentActivity::class.java)
        val activity=ctl.get();activity.setTheme(R.style.AppTheme);ctl.create().start().resume().visible()
        try{
            val owner=Fragment();activity.supportFragmentManager.beginTransaction().add(owner,"media-owner").commitNow()
            PrismMediaManager.show(owner,null)
            activity.supportFragmentManager.executePendingTransactions()
            val manager=activity.supportFragmentManager.findFragmentByTag(PrismMediaManager.TAG) as PrismMediaManager
            val window=manager.requireDialog().window!!.decorView
            fun find(root:View,predicate:(View)->Boolean):View?{
                if(predicate(root))return root
                if(root is ViewGroup)for(i in 0 until root.childCount)find(root.getChildAt(i),predicate)?.let{return it}
                return null
            }
            fun label(text:String)=find(window){it is TextView&&it.text.toString()==text}
            repeat(150){
                window.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY))
                window.layout(0,0,720,360);shadowOf(Looper.getMainLooper()).idle()
                if(label("DotCraft_valid.mp4")==null)Thread.sleep(10)
            }
            val row=label("DotCraft_valid.mp4")!!
            generateSequence(row){it.parent as? View}.first{it.isClickable}.performClick()
            label("Preview")!!.performClick()
            repeat(150){shadowOf(Looper.getMainLooper()).idle();if(ShadowDialog.getLatestDialog() !is AlertDialog)Thread.sleep(10)}
            val playerDialog=ShadowDialog.getLatestDialog() as AlertDialog
            val player=find(playerDialog.window!!.decorView){it is VideoView} as VideoView
            assertEquals(Uri.parse("content://media/external/video/media/1"),player.tag)
            assertEquals("DotCraft_valid.mp4",player.contentDescription)
            playerDialog.dismiss();shadowOf(Looper.getMainLooper()).idle()
            val active=PrismMediaManager::class.java.getDeclaredField("activeVideo").apply{isAccessible=true}
            assertNull(active.get(manager))
        }finally{ctl.pause().stop().destroy()}
    }
    private class Fixture(private val owner:String,private val source:File):ContentProvider(){
        var deleted:Uri?=null
        var lastSelection:String?=null
        override fun onCreate()=true
        override fun query(uri:Uri,p:Array<out String>?,s:String?,a:Array<out String>?,sort:String?):Cursor{
            lastSelection=s
            return MatrixCursor(p?:emptyArray()).apply{
                addRow(arrayOf(1,"DotCraft_valid.mp4",source.length(),1700000000L,"Movies/DotCraft/",owner,0))
                addRow(arrayOf(2,"DotCraft_other.mp4",source.length(),1700000000L,"Movies/DotCraft/","other.app",0))
                addRow(arrayOf(3,"DotCraft_pending.mp4",source.length(),1700000000L,"Movies/DotCraft/",owner,1))
                addRow(arrayOf(4,"DotCraft_private.mp4",source.length(),1700000000L,"Movies/Other/",owner,0))
                addRow(arrayOf(5,"Other_file.mp4",source.length(),1700000000L,"Movies/DotCraft/",owner,0))
            }
        }
        override fun getType(uri:Uri)="video/mp4"
        override fun insert(uri:Uri,v:ContentValues?):Uri?=null
        override fun update(uri:Uri,v:ContentValues?,s:String?,a:Array<out String>?)=0
        override fun delete(uri:Uri,s:String?,a:Array<out String>?):Int{deleted=uri;return 1}
        override fun openFile(uri:Uri,mode:String):ParcelFileDescriptor=ParcelFileDescriptor.open(source,ParcelFileDescriptor.MODE_READ_ONLY)
    }
}
