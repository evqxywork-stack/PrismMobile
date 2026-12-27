package com.movtery.zalithlauncher.ui.dialog

import android.content.Context
import android.os.Bundle
import android.view.View
import android.view.Window
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.databinding.DialogProgressBinding
import kotlin.math.roundToInt
import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.ui.dialog.DraggableDialog.DialogInitializationListener
import com.movtery.zalithlauncher.utils.file.FileTools.Companion.formatFileSize

class ProgressDialog(
    context: Context,
    private val listener: OnCancelListener
) : FullScreenDialog(context), DialogInitializationListener {
    private val binding = DialogProgressBinding.inflate(layoutInflater)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        compactModal(380)

        setContentView(binding.root)
        setCancelable(false)

        binding.progressBar.setMax(1000)
        binding.cancelButton.setOnClickListener {
            if (!listener.onClick()) return@setOnClickListener
            dismiss()
        }

        DraggableDialog.initDialog(this)
    }

    fun updateText(text: String?) {
        binding.textView.text = text?.takeIf{it.isNotBlank()} ?: context.getString(R.string.prism_work_waiting)
    }

    fun updateRate(processingRate: Long) {
        binding.uploadRate.visibility = if(processingRate>0) View.VISIBLE else View.GONE
        if(processingRate>0) binding.uploadRate.text = "${formatFileSize(processingRate)}/s"
    }

    fun updateProgress(progress: Double, total: Double) {
        val known=progress.isFinite()&&total.isFinite()&&progress>=0.0&&total>0.0
        val ratio=if(known)(progress/total).coerceIn(0.0,1.0)else 0.0
        binding.progressBar.apply {
            visibility=View.VISIBLE
            isIndeterminate=!known
            if(known)setProgress((ratio*1000).roundToInt(),AllSettings.animation.getValue())
        }
        binding.progressView.visibility=if(known)View.GONE else View.VISIBLE
        binding.progressPercent.text=if(known)context.getString(R.string.prism_work_percent,(ratio*100).toInt())
            else context.getString(R.string.prism_work_waiting)
    }

    override fun onInit(): Window? = window

    fun interface OnCancelListener {
        fun onClick(): Boolean
    }
}
