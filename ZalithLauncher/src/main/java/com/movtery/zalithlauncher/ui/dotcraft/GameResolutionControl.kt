package com.movtery.zalithlauncher.ui.dotcraft

import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.widget.CheckBox
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.setting.AllSettings as S
import com.movtery.zalithlauncher.setting.Settings
import net.kdt.pojavlaunch.GameViewport

/** Dialog keeps exact pixel dimensions separate from the launcher UI scaling and the old ratio. */
object GameResolutionControl {
    fun add(ui: DesktopUi, parent: LinearLayout, onChanged: () -> Unit) {
        val custom = S.customResolutionEnabled.getValue() &&
            GameViewport.validResolution(S.customResolutionWidth.getValue(), S.customResolutionHeight.getValue())
        val summary = if (custom) {
            val mode = if (S.stretchGameResolution.getValue()) ui.tr("Stretch", "Растянуть")
                else ui.tr("Keep aspect ratio", "Сохранять пропорции")
            "${S.customResolutionWidth.getValue()} × ${S.customResolutionHeight.getValue()} · $mode"
        } else ui.tr("Off", "Выключено")
        ui.addButton(parent, ui.tr("Custom resolution…", "Кастомное разрешение…") + "  ·  " + summary) {
            show(ui, onChanged)
        }.contentDescription = "Custom game resolution"
    }

    fun show(ui: DesktopUi, onChanged: () -> Unit) {
        val context = ui.context
        val form = ui.col().apply {
            setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8))
            setBackgroundColor(DesktopUi.WINDOW)
        }
        fun check(label: String, checked: Boolean, desc: String) = CheckBox(context).apply {
            text = label; isChecked = checked; contentDescription = desc
            setTextColor(DesktopUi.TEXT); textSize = 14f
            buttonDrawable = context.getDrawable(R.drawable.dc_qt_check)
        }
        val enable = check(ui.tr("Use custom render resolution", "Использовать точное разрешение"),
            S.customResolutionEnabled.getValue(), "Enable custom resolution")
        form.addView(enable)
        val fields = ui.row().apply { gravity = Gravity.CENTER_VERTICAL }
        val width = ui.edit(ui.tr("Width", "Ширина"), S.customResolutionWidth.getValue().toString()).apply {
            inputType = InputType.TYPE_CLASS_NUMBER; contentDescription = "Render width"
        }
        val height = ui.edit(ui.tr("Height", "Высота"), S.customResolutionHeight.getValue().toString()).apply {
            inputType = InputType.TYPE_CLASS_NUMBER; contentDescription = "Render height"
        }
        fields.addView(width, LinearLayout.LayoutParams(0, ui.dp(40), 1f))
        fields.addView(ui.text(" × ", 16))
        fields.addView(height, LinearLayout.LayoutParams(0, ui.dp(40), 1f))
        form.addView(fields)
        ui.line(form, ui.tr("Width × height, in pixels (240–4096 per side, up to 4096×2160 pixels total). Higher resolutions may reduce FPS.",
            "Ширина × высота в пикселях (240–4096 на сторону, не более 4096×2160 пикселей всего). Высокое разрешение может снизить FPS."))
        val stretch = check(ui.tr("Stretch to fill the screen", "Растянуть на весь экран"),
            S.stretchGameResolution.getValue(), "Stretch game")
        form.addView(stretch)
        ui.line(form, ui.tr("Off: keep proportions and add black borders. On: fill the screen, possibly distorting the image. Applies on game start.",
            "Выкл.: сохранить пропорции и добавить чёрные рамки. Вкл.: заполнить экран, возможно с искажением картинки. Применяется при запуске игры."))
        val error = ui.text("", 13, Color.rgb(255,135,135))
        form.addView(error)
        fun update() {
            width.isEnabled = enable.isChecked
            height.isEnabled = enable.isChecked
            stretch.isEnabled = enable.isChecked
            error.text = ""
        }
        enable.setOnCheckedChangeListener { _, _ -> update() }
        update()
        val dialog = com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(context)
            .setTitle(ui.tr("Custom game resolution", "Кастомное разрешение игры"))
            .setView(ui.scrolling(form))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(ui.tr("Apply", "Применить"), null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val w = width.text.toString().toIntOrNull()
                val h = height.text.toString().toIntOrNull()
                if (enable.isChecked && (w == null || h == null || !GameViewport.validResolution(w, h))) {
                    error.text = ui.tr("Enter a supported width and height.", "Введите допустимую ширину и высоту.")
                    return@setOnClickListener
                }
                val update = Settings.Manager.put(S.customResolutionEnabled.key, enable.isChecked)
                    .put(S.stretchGameResolution, stretch.isChecked)
                if (w != null && h != null && GameViewport.validResolution(w,h)) {
                    update.put(S.customResolutionWidth, w).put(S.customResolutionHeight, h)
                }
                update.save()
                dialog.dismiss()
                onChanged()
            }
        }
        dialog.show()
    }
}
