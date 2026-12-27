package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Button

/** Actual Settings control; moving the slider previews the selected number without recreation. */
class PrismScaleControl(context: Context, initial: Int, onApply: (Int) -> Unit) : LinearLayout(context) {
    private val ui = DesktopUi(context)
    private val applied = PrismUiScale.normalize(initial)
    private var selected = applied
    private val value: TextView
    private val applyButton: Button
    private val resetButton: Button
    private val slider: SeekBar

    init {
        orientation = VERTICAL
        val top = ui.row().apply { gravity = Gravity.CENTER_VERTICAL }
        val label = ui.text(ui.tr("Interface scale", "Масштаб интерфейса"), 13)
        value = ui.text("$applied%", 14, DesktopUi.TEXT, true).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            contentDescription = ui.tr("Selected scale", "Выбранный масштаб")
        }
        top.addView(label, LayoutParams(0, ui.dp(32), 1f))
        top.addView(value, LayoutParams(ui.dp(65), ui.dp(32)))
        addView(top, LayoutParams(-1, -2))

        slider = SeekBar(context).apply {
            max = (PrismUiScale.MAX - PrismUiScale.MIN) / PrismUiScale.STEP
            progress = (applied - PrismUiScale.MIN) / PrismUiScale.STEP
            contentDescription = ui.tr("Launcher interface scale", "Масштаб интерфейса лаунчера")
        }
        addView(slider, LayoutParams(-1, ui.dp(38)))
        val marks = ui.row()
        marks.addView(ui.text("${PrismUiScale.MIN}%", 12, DesktopUi.MUTED), LayoutParams(0, ui.dp(19), 1f))
        marks.addView(ui.text("${PrismUiScale.MAX}%", 12, DesktopUi.MUTED).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }, LayoutParams(0, ui.dp(19), 1f))
        addView(marks)
        ui.line(this, ui.tr(
            "Smaller values fit more controls. Applies to the launcher only, not the game or its resolution.",
            "Меньший масштаб вмещает больше кнопок. Изменяет только лаунчер, не игру и не разрешение Minecraft."
        ))
        val buttons = ui.row().apply { gravity = Gravity.END }
        resetButton = ui.button(ui.tr("Reset 100%", "Сброс 100%")) {
            if (applied != PrismUiScale.DEFAULT) onApply(PrismUiScale.DEFAULT)
            else slider.progress = (PrismUiScale.DEFAULT - PrismUiScale.MIN) / PrismUiScale.STEP
        }
        applyButton = ui.button(ui.tr("Apply", "Применить"), true) { onApply(selected) }
        applyButton.contentDescription = ui.tr("Apply interface scale", "Применить масштаб интерфейса")
        resetButton.contentDescription = ui.tr("Reset interface scale", "Сбросить масштаб интерфейса")
        buttons.addView(resetButton, LayoutParams(0, ui.dp(32), 1f).apply { marginEnd = ui.dp(6) })
        buttons.addView(applyButton, LayoutParams(0, ui.dp(32), 1f))
        addView(buttons)
        fun update() {
            value.text = "$selected%"
            applyButton.isEnabled = selected != applied
            resetButton.isEnabled = selected != PrismUiScale.DEFAULT || applied != PrismUiScale.DEFAULT
        }
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(view: SeekBar?, progress: Int, fromUser: Boolean) {
                selected = PrismUiScale.MIN + progress * PrismUiScale.STEP
                update()
            }
            override fun onStartTrackingTouch(view: SeekBar?) {}
            override fun onStopTrackingTouch(view: SeekBar?) {}
        })
        update()
    }
}
