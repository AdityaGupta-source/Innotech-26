package com.scamurai.app.core.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.scamurai.app.R

/** Small builder for the native-View screens so they share the same look as Offline Shield. */
class Ui(val context: Context) {
    private val density = context.resources.displayMetrics.density

    fun dp(value: Int): Int = (value * density).toInt()
    fun color(res: Int): Int = ContextCompat.getColor(context, res)

    fun card(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = ContextCompat.getDrawable(context, R.drawable.bg_checker_card)?.mutate()
        setPadding(dp(18), dp(18), dp(18), dp(18))
        layoutParams = params(top = 14)
    }

    fun banner(text: String, colorRes: Int): TextView = text(text, 12.5f, colorRes, Typeface.BOLD).apply {
        background = GradientDrawable().apply {
            setColor(Color.argb(28, Color.red(color(colorRes)), Color.green(color(colorRes)), Color.blue(color(colorRes))))
            setStroke(dp(1), color(colorRes))
            cornerRadius = dp(12).toFloat()
        }
        setPadding(dp(12), dp(10), dp(12), dp(10))
        setLineSpacing(dp(2).toFloat(), 1f)
        layoutParams = params(top = 12)
    }

    fun title(text: String): TextView = text(text, 18f, R.color.text_white, Typeface.BOLD)

    fun body(text: String, colorRes: Int = R.color.muted_gray, top: Int = 7): TextView =
        text(text, 13f, colorRes).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = params(top = top)
        }

    fun label(text: String, top: Int = 14): TextView =
        text(text.uppercase(), 11f, R.color.electric_green, Typeface.BOLD).apply {
            letterSpacing = 0.08f
            layoutParams = params(top = top)
        }

    fun text(value: String, size: Float, colorRes: Int, style: Int = Typeface.NORMAL): TextView =
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color(colorRes))
            typeface = Typeface.create(Typeface.DEFAULT, style)
            includeFontPadding = false
        }

    fun input(hint: String, multiLine: Boolean = false, number: Boolean = false): EditText = EditText(context).apply {
        this.hint = hint
        setHintTextColor(color(R.color.muted_gray))
        setTextColor(color(R.color.text_white))
        textSize = 14f
        background = ContextCompat.getDrawable(context, R.drawable.bg_input)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        inputType = when {
            number -> InputType.TYPE_CLASS_NUMBER
            multiLine -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        if (multiLine) {
            minLines = 3
            gravity = Gravity.TOP or Gravity.START
        }
        layoutParams = params(top = 8)
    }

    fun button(label: String, primary: Boolean = false, danger: Boolean = false): Button = Button(context).apply {
        text = label
        isAllCaps = false
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        stateListAnimator = null
        elevation = 0f
        minHeight = dp(48)
        setPadding(dp(14), 0, dp(14), 0)
        when {
            danger -> {
                background = GradientDrawable().apply {
                    setColor(color(R.color.danger_coral))
                    cornerRadius = dp(14).toFloat()
                }
                setTextColor(color(R.color.dark_icon))
            }
            primary -> {
                background = ContextCompat.getDrawable(context, R.drawable.bg_primary_action)?.mutate()
                setTextColor(color(R.color.dark_icon))
            }
            else -> {
                background = ContextCompat.getDrawable(context, R.drawable.bg_secondary_action)?.mutate()
                setTextColor(color(R.color.text_white))
            }
        }
        layoutParams = params(top = 12)
    }

    /** A toggleable pill. [onToggle] receives the new selected state. */
    fun chip(text: String, selected: Boolean, onToggle: (TextView, Boolean) -> Unit): TextView =
        TextView(context).apply {
            this.text = text
            textSize = 12.5f
            setPadding(dp(12), dp(7), dp(12), dp(7))
            isClickable = true
            isFocusable = true
            styleChip(this, selected)
            tag = selected
            setOnClickListener {
                val next = !(tag as Boolean)
                onToggle(this, next)
            }
        }

    fun styleChip(chip: TextView, selected: Boolean) {
        chip.tag = selected
        chip.setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
        chip.setTextColor(if (selected) color(R.color.dark_icon) else color(R.color.text_white))
        chip.background = GradientDrawable().apply {
            setColor(if (selected) color(R.color.electric_green) else Color.parseColor("#1E293B"))
            cornerRadius = dp(16).toFloat()
            if (!selected) setStroke(dp(1), Color.parseColor("#334155"))
        }
    }

    /** Wrapping row of chips (simple flow layout using nested horizontal rows). */
    fun chipGroup(
        options: List<String>,
        selected: MutableSet<String>,
        single: Boolean = false,
    ): LinearLayout {
        val group = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = params(top = 8)
        }
        val chips = mutableListOf<TextView>()
        val perRow = 3
        var row: LinearLayout? = null
        options.forEachIndexed { index, option ->
            if (index % perRow == 0) {
                row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = params(top = if (index == 0) 0 else 6)
                }
                group.addView(row)
            }
            val chip = chip(option, option in selected) { view, now ->
                if (single) {
                    selected.clear()
                    chips.forEach { styleChip(it, false) }
                }
                if (now) selected += option else selected -= option
                styleChip(view, now)
            }
            chip.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) }
            chips += chip
            row?.addView(chip)
        }
        return group
    }

    fun divider(): View = View(context).apply {
        setBackgroundColor(color(R.color.border_gray))
        layoutParams = params(height = dp(1), top = 12)
    }

    fun row(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = params(top = 10)
    }

    fun params(
        width: Int = ViewGroup.LayoutParams.MATCH_PARENT,
        height: Int = ViewGroup.LayoutParams.WRAP_CONTENT,
        top: Int = 0,
        bottom: Int = 0,
    ): LinearLayout.LayoutParams = LinearLayout.LayoutParams(width, height).apply {
        topMargin = dp(top)
        bottomMargin = dp(bottom)
    }

    fun weighted(weight: Float = 1f, start: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight).apply {
            marginStart = dp(start)
        }
}
