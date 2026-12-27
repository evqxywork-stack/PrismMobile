package com.movtery.zalithlauncher.feature.download.platform.curseforge

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.task.TaskExecutors
import com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog

object CurseForgeUi {
    fun openWebsite(context: Context, url: String = CurseForgeApi.WEBSITE) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(context, R.string.cf_open_failed, Toast.LENGTH_SHORT).show() }
    }

    /** Test the key against the official Minecraft game endpoint before saving locally. */
    fun configure(context: Context, changed: () -> Unit = {}) {
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val dp = (16 * resources.displayMetrics.density).toInt()
            setPadding(dp, dp / 2, dp, dp / 2)
        }
        val text = TextView(context).apply { setText(R.string.cf_key_help) }
        val input = EditText(context).apply {
            hint = context.getString(R.string.cf_key_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            isSingleLine = true
            isSaveEnabled = false
            if (android.os.Build.VERSION.SDK_INT >= 26) importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
        }
        val status = TextView(context).apply {
            setText(if (CurseForgeCredentials.isConfigured()) R.string.cf_configured else R.string.cf_not_configured)
        }
        content.addView(text); content.addView(input); content.addView(status)
        val dialog = PrismAlertDialog.Builder(context)
            .setTitle(R.string.cf_settings)
            .setView(content)
            .setPositiveButton(R.string.cf_test_save, null)
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(R.string.cf_console, null)
            .create()
        dialog.setOnShowListener {
            dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                openWebsite(context, CurseForgeApi.CONSOLE)
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val candidate = input.text.toString().trim()
                if (!CurseForgeCredentials.validFormat(candidate)) {
                    status.setText(R.string.cf_invalid_format)
                    return@setOnClickListener
                }
                val save = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                save.isEnabled = false
                dialog.setCancelable(false)
                dialog.setCanceledOnTouchOutside(false)
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = false
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).isEnabled = false
                status.setText(R.string.cf_testing)
                TaskExecutors.getDefault().submit {
                    val result = runCatching {
                        CurseForgeApi.validateKey(candidate)
                        CurseForgeCredentials.save(context, candidate)
                    }
                    TaskExecutors.runInUIThread {
                        if (dialog.isShowing) {
                            save.isEnabled = true
                            dialog.setCancelable(true)
                            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = true
                            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).isEnabled = true
                            if (result.isSuccess) {
                                input.text?.clear()
                                dialog.dismiss()
                                Toast.makeText(context, R.string.cf_configured, Toast.LENGTH_SHORT).show()
                                changed()
                            } else {
                                val failure = result.exceptionOrNull() as? CurseForgeApi.ApiException
                                status.setText(errorText(failure?.failure))
                            }
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    fun clear(context: Context, changed: () -> Unit = {}) {
        PrismAlertDialog.Builder(context).setMessage(R.string.cf_clear_confirm)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                runCatching { CurseForgeCredentials.clear(context) }
                    .onSuccess { changed() }
                    .onFailure { Toast.makeText(context,R.string.cf_storage_failed,Toast.LENGTH_SHORT).show() }
            }.setNegativeButton(android.R.string.cancel,null).show()
    }

    fun chooseWithoutKey(context: Context, configured: () -> Unit) {
        PrismAlertDialog.Builder(context).setTitle(R.string.cf_settings)
            .setMessage(R.string.cf_no_key_help)
            .setPositiveButton(R.string.cf_settings) { _, _ -> configure(context, configured) }
            .setNeutralButton(R.string.cf_open_website) { _, _ -> openWebsite(context) }
            .setNegativeButton(android.R.string.cancel,null).show()
    }

    fun errorText(failure: CurseForgeApi.Failure?): Int = when (failure) {
        CurseForgeApi.Failure.MISSING -> R.string.cf_not_configured
        CurseForgeApi.Failure.AUTH -> R.string.cf_auth_failed
        CurseForgeApi.Failure.RATE_LIMIT -> R.string.cf_rate_limit
        CurseForgeApi.Failure.NOT_FOUND -> R.string.cf_unavailable
        CurseForgeApi.Failure.NETWORK -> R.string.cf_network_failed
        CurseForgeApi.Failure.INVALID_RESPONSE -> R.string.cf_network_failed
        null -> R.string.cf_storage_failed
    }
}
