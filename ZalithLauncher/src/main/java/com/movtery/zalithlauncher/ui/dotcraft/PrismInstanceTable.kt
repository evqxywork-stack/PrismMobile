package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.movtery.zalithlauncher.R

/** Instance-page model table: count, empty explanation and selection remain visible across widths. */
class PrismInstanceTable(
    context:Context,
    columns:List<String>,
    weights:List<Float>,
    private val emptyText:String,
    private val icon:Int,
    private val selectedChanged:(Int)->Unit
):LinearLayout(context){
    private val ui=DesktopUi(context)
    private val table=PrismTable(context,columns,weights){ index ->
        selected=index
        redrawStatus()
        selectedChanged(index)
    }.apply{rowHeight=if(ui.modern)44 else 36;if(ui.modern){emptyMessage=emptyText;emptyIcon=icon}}
    private val header=ui.text("",12,DesktopUi.MUTED).apply {
        setPadding(ui.dp(7),ui.dp(4),ui.dp(7),ui.dp(4))
        if(ui.modern)background=ui.modernBox(DesktopUi.MODERN_SURFACE,8)
        maxLines=2
    }
    private val empty=ui.col().apply {
        gravity=Gravity.CENTER
        setPadding(ui.dp(20),ui.dp(12),ui.dp(20),ui.dp(12))
        addView(ImageView(context).apply {
            setImageResource(icon);scaleType=ImageView.ScaleType.FIT_CENTER;alpha=.75f
        },LayoutParams(ui.dp(37),ui.dp(37)))
        addView(ui.emptyState(emptyText),LayoutParams(-1,-2))
    }
    private var rows:List<PrismTable.Row> = emptyList()
    private var detailText=""
    private var selected=-1
    init {
        orientation=VERTICAL
        addView(header,LayoutParams(-1,-2).apply{if(ui.modern)bottomMargin=ui.dp(5)})
        val layer=FrameLayout(context)
        layer.addView(table,FrameLayout.LayoutParams(-1,-1))
        if(!ui.modern)layer.addView(empty,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER))
        addView(layer,LayoutParams(-1,0,1f))
    }
    fun setRows(value:List<PrismTable.Row>,selection:Int=selected,detail:String=detailText) {
        rows=value;detailText=detail
        selected=selection.coerceIn(-1,value.lastIndex)
        table.setRows(value,selected)
        empty.visibility=if(!ui.modern&&value.isEmpty())VISIBLE else GONE
        redrawStatus()
    }
    fun info(value:String) {detailText=value;redrawStatus()}
    private fun redrawStatus() {
        val count=ui.tr("${rows.size} entries","${rows.size} элем.")
        val label=rows.getOrNull(selected)?.cells?.firstOrNull()
        header.text=listOfNotNull(count,detailText.takeIf{it.isNotBlank()},label?.let{ui.tr("Selected: ","Выбрано: ")+it}).joinToString(" · ")
    }
}
