package com.movtery.zalithlauncher.ui.dialog

import android.app.Dialog
import android.content.Context
import android.graphics.Point
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import com.movtery.zalithlauncher.R

abstract class FullScreenDialog(context: Context) : Dialog(context, R.style.CustomDialogStyle) {
    private var compactWidthDp:Int?=null
    private var compactHeightDp:Int?=null
    /** Opt in per modal; the game keyboard and deliberately large panels keep their own sizing. */
    protected fun compactModal(widthDp:Int=420,heightDp:Int?=null){compactWidthDp=widthDp;compactHeightDp=heightDp}

    override fun onCreate(savedInstanceState: Bundle?) {
        setupFullScreenDialog()
    }

    override fun onStart(){
        super.onStart()
        window?.decorView?.let{root->
            com.movtery.zalithlauncher.ui.dotcraft.PrismSkin.apply(root)
            compactWidthDp?.let{widthDp->
                val ui=com.movtery.zalithlauncher.ui.dotcraft.DesktopUi(context)
                if(ui.modern) {
                    window?.setBackgroundDrawable(ui.modernBox(com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.MODERN_SURFACE,14,
                        com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.MODERN_ELEVATED))
                    val content=root.findViewById<android.view.ViewGroup>(android.R.id.content)
                    val panel=content?.getChildAt(0)
                    // Only opt-in compact dialog root, never the game or control surface.
                    panel?.background=ui.modernBox(com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.MODERN_SURFACE,14)
                }
                val metrics=context.resources.displayMetrics
                val margin=(20*metrics.density).toInt()
                val width=minOf((widthDp*metrics.density).toInt(),(metrics.widthPixels-margin).coerceAtLeast(1))
                val requested=compactHeightDp?.let{(it*metrics.density).toInt()}
                val maxHeight=(metrics.heightPixels-margin).coerceAtLeast(1)
                val initialHeight=requested?.coerceAtMost(maxHeight)?:WindowManager.LayoutParams.WRAP_CONTENT
                window?.setLayout(width,initialHeight)
                root.post{
                    if(isShowing){
                        val height=if(requested!=null)requested.coerceAtMost(maxHeight)
                            else window?.attributes?.height?.takeIf{it>0}?.coerceAtMost(maxHeight)
                                ?:WindowManager.LayoutParams.WRAP_CONTENT
                        window?.setLayout(width,height)
                    }
                }
            }
        }
    }

    private fun setupFullScreenDialog() {
        window?.apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            setFlags(
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            )
            setFlags(
                WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN
            )

            setSystemUiVisibility(decorView)
        }
    }

    private fun setSystemUiVisibility(decorView: View) {
        val flags = (View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)

        decorView.systemUiVisibility = flags
    }

    /**
     * 修改自FCL [FCLAlertDialog.java](https://github.com/FCL-Team/FoldCraftLauncher/blob/e7d82af/FCLLibrary/src/main/java/com/tungsten/fcllibrary/component/dialog/FCLAlertDialog.java#L62-L77)
     */
    protected fun checkHeight(root: View, content: View, scrollView: View, dpValue: Int = 50) {
        root.post {
            val wm = requireNotNull(window?.windowManager) { "WindowManager is null" }
            val point = Point()
            wm.defaultDisplay.getSize(point)
            val maxHeight = (point.y - dpValue * context.resources.displayMetrics.density + 0.5f).toInt()

            val isRootHeightLessThanMax = root.measuredHeight < maxHeight
            val layoutParams = scrollView.layoutParams

            if (isRootHeightLessThanMax) {
                layoutParams.height = content.measuredHeight
                scrollView.layoutParams = layoutParams
                window?.setLayout(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT
                )
            } else {
                window?.setLayout(WindowManager.LayoutParams.WRAP_CONTENT, maxHeight)
            }
        }
    }
}