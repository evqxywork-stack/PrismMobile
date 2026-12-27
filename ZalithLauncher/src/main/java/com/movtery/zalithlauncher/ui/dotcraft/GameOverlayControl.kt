package com.movtery.zalithlauncher.ui.dotcraft

import android.content.res.ColorStateList
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.setting.AllSettings as S
import com.movtery.zalithlauncher.setting.Settings
import java.util.function.Consumer

/** One persistent appearance model for the real draggable game overlay and both settings previews. */
object GameOverlayControl {
    const val MIN_SIZE = 24
    const val MAX_SIZE = 72
    const val MIN_ALPHA = 15
    data class Appearance(val icon: String, val sizeDp: Int, val opacity: Int)

    @JvmStatic fun normalize(icon: String, size: Int, opacity: Int) =
        Appearance(if (icon == "prism") "prism" else "gear", size.coerceIn(MIN_SIZE, MAX_SIZE), opacity.coerceIn(MIN_ALPHA, 100))

    @JvmStatic fun current() = normalize(S.gameMenuIcon.getValue(), S.gameMenuIconSize.getValue(), S.gameMenuAlpha.getValue())

    @JvmStatic fun save(appearance: Appearance) {
        val safe = normalize(appearance.icon, appearance.sizeDp, appearance.opacity)
        Settings.Manager.put(S.gameMenuIcon.key, safe.icon)
            .put(S.gameMenuIconSize, safe.sizeDp).put(S.gameMenuAlpha, safe.opacity).save()
    }

    /** Do not recreate/move the FloatingX window or change its event listener. */
    @JvmStatic fun applyAppearance(root: View, appearance: Appearance) {
        val a = normalize(appearance.icon, appearance.sizeDp, appearance.opacity)
        val ui = DesktopUi(root.context)
        val icon = root.findViewById<ImageView>(R.id.settings_button) ?: return
        val size = ui.dp(a.sizeDp)
        val isPrism = a.icon == "prism"
        // Gear means only the glyph: no colored rectangle, border, ripple,
        // foreground or image background. The invisible root stays draggable.
        root.backgroundTintList = null
        root.background = if (isPrism) root.context.getDrawable(R.drawable.background_game_menu_floating) else null
        root.foreground = null
        // Changing a drawable can change View padding; keep the exact touch geometry
        // for both modes, even when switching back and forth during the game.
        val inset = ui.dp(8)
        root.setPadding(inset, inset, inset, inset)
        icon.background = null
        icon.foreground = null
        icon.setImageResource(if (isPrism) R.drawable.prism_mobile_mark else R.drawable.ic_menu_settings)
        icon.imageTintList = null
        icon.setPadding(0, 0, 0, 0)
        icon.layoutParams = icon.layoutParams.apply { width = size; height = size }
        root.minimumWidth = ui.dp(48)
        root.minimumHeight = ui.dp(48)
        // The entire clickable overlay is never fully invisible; its touch size
        // does not shrink with a small visual icon.
        root.alpha = a.opacity / 100f
        root.requestLayout()
    }

    @JvmStatic fun add(ui: DesktopUi, parent: LinearLayout, changed: Consumer<Appearance>) {
        var a = current()
        val preview = LayoutInflater.from(ui.context).inflate(R.layout.view_game_menu_window, parent, false)
        val previewBox = ui.row().apply {
            gravity = Gravity.CENTER
            background = ui.box(DesktopUi.TABLE, DesktopUi.EDGE, 2)
            minimumHeight = ui.dp(92)
            addView(preview, LinearLayout.LayoutParams(-2,-2))
        }
        // Preview stays beside both live sliders on landscape displays.
        val controls=ui.col()
        val arrangement=object:LinearLayout(ui.context) {
            private var lastWide:Boolean?=null
            init { gravity=Gravity.CENTER_VERTICAL;addView(previewBox);addView(controls) }
            override fun onMeasure(wSpec:Int,hSpec:Int){
                val wide=MeasureSpec.getSize(wSpec)>=ui.dp(275)
                if(lastWide!=wide){
                    lastWide=wide
                    orientation=if(wide)HORIZONTAL else VERTICAL
                    previewBox.layoutParams=if(wide)LayoutParams(ui.dp(96),ui.dp(96)).apply{marginEnd=ui.dp(6)}
                        else LayoutParams(-1,ui.dp(96)).apply{bottomMargin=ui.dp(6)}
                    controls.layoutParams=if(wide)LayoutParams(0,-2,1f)else LayoutParams(-1,-2)
                }
                super.onMeasure(wSpec,hSpec)
            }
        }
        parent.addView(arrangement,LinearLayout.LayoutParams(-1,-2))
        val iconRow = ui.row().apply { gravity = Gravity.CENTER_VERTICAL }
        val gear = ui.button(ui.tr("Gear", "Шестерня")) {}
        val prism = ui.button("Prism") {}
        // setCompoundDrawablesRelative uses the explicitly scaled bound instead of the vector's 48dp intrinsic.
        gear.setCompoundDrawablesRelative(ui.context.getDrawable(R.drawable.ic_menu_settings)?.apply { setBounds(0,0,ui.dp(18),ui.dp(18)) },null,null,null)
        prism.setCompoundDrawablesRelative(ui.context.getDrawable(R.drawable.prism_mobile_mark)?.apply { setBounds(0,0,ui.dp(22),ui.dp(22)) },null,null,null)
        gear.compoundDrawablePadding=ui.dp(4);prism.compoundDrawablePadding=ui.dp(4)
        iconRow.addView(gear,LinearLayout.LayoutParams(0,ui.dp(38),1f).apply{marginEnd=ui.dp(3)})
        iconRow.addView(prism,LinearLayout.LayoutParams(0,ui.dp(38),1f))
        // The icon names need the full drawer width, even when the preview
        // is beside the two sliders on a short landscape window.
        parent.addView(iconRow,parent.indexOfChild(arrangement),LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=ui.dp(5)})
        fun update() {
            applyAppearance(preview,a)
            gear.background=ui.clickBox(if(a.icon=="gear")DesktopUi.SELECT else DesktopUi.HEADER,if(a.icon=="gear")DesktopUi.BLUE else DesktopUi.EDGE)
            prism.background=ui.clickBox(if(a.icon=="prism")DesktopUi.SELECT else DesktopUi.HEADER,if(a.icon=="prism")DesktopUi.BLUE else DesktopUi.EDGE)
            gear.isSelected=a.icon=="gear";prism.isSelected=a.icon=="prism"
            changed.accept(a)
        }
        fun pick(icon: String) { a = a.copy(icon=icon);save(a);update() }
        gear.setOnClickListener{pick("gear")};prism.setOnClickListener{pick("prism")}
        fun slider(label:String, min:Int,max:Int,value:Int,suffix:String, set:(Int)->Unit) {
            val row=ui.row().apply{gravity=Gravity.CENTER_VERTICAL}
            val title=ui.text(label,13);val number=ui.text("$value$suffix",13,DesktopUi.TEXT,true).apply{gravity=Gravity.END}
            row.addView(title,LinearLayout.LayoutParams(0,-2,1f));row.addView(number,LinearLayout.LayoutParams(-2,-2))
            controls.addView(row,LinearLayout.LayoutParams(-1,-2).apply{topMargin=ui.dp(4)})
            val bar=SeekBar(ui.context).apply{
                this.max=max-min;progress=value-min;minimumHeight=ui.dp(38)
                progressTintList=ColorStateList.valueOf(DesktopUi.BLUE);thumbTintList=ColorStateList.valueOf(DesktopUi.BLUE)
                progressBackgroundTintList=ColorStateList.valueOf(DesktopUi.EDGE);contentDescription=label
            }
            var tracking=false
            bar.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                override fun onStartTrackingTouch(seekBar:SeekBar){tracking=true}
                override fun onProgressChanged(seekBar:SeekBar,progress:Int,fromUser:Boolean){
                    val v=progress+min;number.text="$v$suffix";set(v);update()
                    if(fromUser&&!tracking)save(a)
                }
                override fun onStopTrackingTouch(seekBar:SeekBar){tracking=false;save(a)}
            })
            controls.addView(bar,LinearLayout.LayoutParams(-1,ui.dp(35)))
        }
        slider(ui.tr("Icon size", "Размер значка"),MIN_SIZE,MAX_SIZE,a.sizeDp," dp"){a=a.copy(sizeDp=it)}
        slider(ui.tr("Opacity", "Непрозрачность"),MIN_ALPHA,100,a.opacity,"%"){a=a.copy(opacity=it)}
        ui.line(parent,ui.tr("Drag the real button as before. Its touch area remains at least 48 dp.","Перетаскивайте кнопку как раньше. Область нажатия не меньше 48 dp."))
        update()
    }
}
