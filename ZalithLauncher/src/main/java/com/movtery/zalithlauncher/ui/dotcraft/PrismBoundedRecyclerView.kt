package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.recyclerview.widget.RecyclerView

/** A short picker stays short; a long picker scrolls within the phone's available height. */
class PrismBoundedRecyclerView @JvmOverloads constructor(
    context:Context,attrs:AttributeSet?=null,defStyleAttr:Int=0
):RecyclerView(context,attrs,defStyleAttr){
    override fun onMeasure(widthSpec:Int,heightSpec:Int){
        val metrics=resources.displayMetrics
        val cap=minOf((320*metrics.density).toInt(),(metrics.heightPixels-130*metrics.density).toInt().coerceAtLeast(1))
        val limit=if(View.MeasureSpec.getMode(heightSpec)==View.MeasureSpec.UNSPECIFIED)cap else
            minOf(View.MeasureSpec.getSize(heightSpec),cap)
        super.onMeasure(widthSpec,View.MeasureSpec.makeMeasureSpec(limit,View.MeasureSpec.AT_MOST))
    }
}
