package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import java.io.File
import java.nio.file.Files

/** Small display preferences, separate from the Minecraft runtime. */
object HomePresentation {
    enum class Mode { GRID, LIST }
    enum class Sort { ORIGINAL, NAME, RECENT, PLAYTIME }
    data class Options(val mode:Mode=Mode.GRID,val sort:Sort=Sort.ORIGINAL,val favoritesOnly:Boolean=false,val menuBar:Boolean=true,val sidebarWidthDp:Int=0)
    private fun prefs(c:Context)=c.getSharedPreferences(when(PrismAppearance.get(c)){PrismAppearance.Mode.NEXT->"prism_home_presentation_next";PrismAppearance.Mode.NOVA->"prism_home_presentation_modern";else->"prism_home_presentation"},Context.MODE_PRIVATE)
    fun read(c:Context):Options{
        val p=prefs(c)
        val defaultMode=if(PrismAppearance.get(c)==PrismAppearance.Mode.NOVA)Mode.LIST else Mode.GRID
        return Options(runCatching{Mode.valueOf(p.getString("mode",defaultMode.name)!!)}.getOrDefault(defaultMode),
            runCatching{Sort.valueOf(p.getString("sort",if(PrismAppearance.isNova(c))"RECENT" else "ORIGINAL")!!)}.getOrDefault(Sort.ORIGINAL),p.getBoolean("favorites_only",false),p.getBoolean("menu_bar",true),p.getInt("sidebar_width",0).coerceIn(0,320))
    }
    fun save(c:Context,o:Options){prefs(c).edit().putString("mode",o.mode.name).putString("sort",o.sort.name).putBoolean("favorites_only",o.favoritesOnly).putBoolean("menu_bar",o.menuBar).putInt("sidebar_width",o.sidebarWidthDp.coerceIn(0,320)).apply()}
    private fun marker(dir:File):File?{
        val folder=File(dir,"DotCraft")
        val file=File(folder,"home-favorite-v1")
        return file.takeUnless{Files.isSymbolicLink(dir.toPath())||Files.isSymbolicLink(folder.toPath())||Files.isSymbolicLink(file.toPath())}
    }
    fun favorite(dir:File)=marker(dir)?.isFile==true
    fun setFavorite(dir:File,value:Boolean):Boolean=runCatching{
        val file=marker(dir)?:return false
        if(!dir.isDirectory)return false
        if(value){file.parentFile?.mkdirs();if(!file.exists())file.createNewFile()}
        else if(file.exists()&&!file.delete())return false
        favorite(dir)==value
    }.getOrDefault(false)
    fun filtered(items:List<PrismHomeView.Instance>,options:Options,query:String):List<PrismHomeView.Instance>{
        val q=query.trim()
        val accepted=items.filter{(!options.favoritesOnly||it.favorite)&&
            listOf(it.title,it.status,it.group).any{part->part.contains(q,true)}}
        return when(options.sort){
            Sort.ORIGINAL->accepted
            Sort.NAME->accepted.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER){it.title})
            Sort.RECENT->accepted.sortedWith(compareByDescending<PrismHomeView.Instance>{it.lastPlayed}.thenBy{it.title.lowercase(java.util.Locale.ROOT)})
            Sort.PLAYTIME->accepted.sortedWith(compareByDescending<PrismHomeView.Instance>{it.seconds}.thenBy{it.title.lowercase(java.util.Locale.ROOT)})
        }
    }
}
