package com.scamurai.app.core.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.scamurai.app.R

/**
 * Scamurai's view kit ("field guide" style): warm paper canvas, white cards with hairline
 * borders, serif display headings, sans body, one teal brand colour. Every screen built in code
 * goes through here so spacing, type and colour stay consistent.
 *
 * Type scale (sp): display 30 serif · headline 22 serif · title 17 sans-medium ·
 * body 14.5 · small 12.5 · overline 11 (tracked, uppercase).
 * Spacing: 4-pt grid; screen gutter 20, card padding 20, gaps 8 / 12 / 16 / 24.
 */
class Ui(val context: Context) {
    private val density = context.resources.displayMetrics.density

    fun dp(value: Int): Int = (value * density).toInt()
    fun dpf(value: Float): Float = value * density
    fun color(res: Int): Int = ContextCompat.getColor(context, res)

    // ── Typography ──────────────────────────────────────────────────────────────

    val serif: Typeface = Typeface.create("serif", Typeface.BOLD)
    val sansMedium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val sans: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)

    /** Large serif headline used once at the top of a screen. */
    fun display(text: String, top: Int = 6): TextView = text(text, 30f, R.color.ink).apply {
        typeface = serif
        setLineSpacing(0f, 1.08f)
        letterSpacing = -0.01f
        layoutParams = params(top = top)
    }

    /** Serif section / card heading. */
    fun headline(text: String, top: Int = 0): TextView = text(text, 21f, R.color.ink).apply {
        typeface = serif
        setLineSpacing(0f, 1.1f)
        layoutParams = params(top = top)
    }

    /** Card title (sans, medium weight). */
    fun title(text: String): TextView = text(text, 17f, R.color.ink).apply { typeface = sansMedium }

    fun body(text: String, colorRes: Int = R.color.ink_muted, top: Int = 6): TextView =
        text(text, 14.5f, colorRes).apply {
            setLineSpacing(0f, 1.3f)
            layoutParams = params(top = top)
        }

    /** Small tracked uppercase label above a group of content. */
    fun label(text: String, top: Int = 18): TextView =
        text(text.uppercase(), 11f, R.color.ink_muted).apply {
            typeface = sansMedium
            letterSpacing = 0.12f
            layoutParams = params(top = top)
        }

    fun text(value: String, size: Float, colorRes: Int, style: Int = Typeface.NORMAL): TextView =
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color(colorRes))
            typeface = when (style) {
                Typeface.BOLD -> sansMedium
                else -> sans
            }
            includeFontPadding = false
            // Wrap by default so a centred parent really centres the text; callers that need
            // full width (paragraphs, banners) set their own layout params.
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

    // ── Surfaces ────────────────────────────────────────────────────────────────

    fun card(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = ContextCompat.getDrawable(context, R.drawable.bg_checker_card)?.mutate()
        setPadding(dp(20), dp(20), dp(20), dp(20))
        layoutParams = params(top = 12)
    }

    /** Filled teal card for the one most important thing on a screen. */
    fun heroCard(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(R.color.brand_deep, 22)
        setPadding(dp(22), dp(22), dp(22), dp(22))
        layoutParams = params(top = 16)
    }

    fun rounded(colorRes: Int, radius: Int, strokeRes: Int? = null): GradientDrawable = GradientDrawable().apply {
        setColor(color(colorRes))
        cornerRadius = dpf(radius.toFloat())
        if (strokeRes != null) setStroke(dp(1), color(strokeRes))
    }

    /** Quiet notice: tinted background, coloured left rule, ink text. */
    fun banner(text: String, colorRes: Int): View = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = params(top = 12)
        val tone = color(colorRes)
        background = GradientDrawable().apply {
            setColor(Color.argb(22, Color.red(tone), Color.green(tone), Color.blue(tone)))
            cornerRadius = dpf(12f)
        }
        addView(View(context).apply {
            background = GradientDrawable().apply { setColor(tone); cornerRadius = dpf(2f) }
            layoutParams = LinearLayout.LayoutParams(dp(3), ViewGroup.LayoutParams.MATCH_PARENT).apply {
                topMargin = dp(10); bottomMargin = dp(10); marginStart = dp(10)
            }
        })
        addView(text(text, 13.5f, R.color.ink).apply {
            setLineSpacing(0f, 1.3f)
            setPadding(dp(10), dp(11), dp(14), dp(11))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
    }

    /** Small rounded status tag, e.g. "Estimate" or "Demo". */
    fun tag(text: String, colorRes: Int): TextView = text(text, 11.5f, colorRes, Typeface.BOLD).apply {
        val tone = color(colorRes)
        background = GradientDrawable().apply {
            setColor(Color.argb(26, Color.red(tone), Color.green(tone), Color.blue(tone)))
            cornerRadius = dpf(8f)
        }
        setPadding(dp(8), dp(4), dp(8), dp(4))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8)
        }
    }

    /** Icon in a soft rounded tile. */
    fun iconTile(iconRes: Int, tintRes: Int, size: Int = 44, tileRes: Int = R.color.surface_sunken): ImageView =
        ImageView(context).apply {
            setImageResource(iconRes)
            imageTintList = ColorStateList.valueOf(color(tintRes))
            val pad = size / 4
            setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
            background = rounded(tileRes, 14)
            layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
        }

    /** Adds a subtle ink ripple on press, clipped to the given corner radius. */
    fun pressable(view: View, radius: Int) {
        val mask = GradientDrawable().apply { setColor(Color.BLACK); cornerRadius = dpf(radius.toFloat()) }
        view.foreground = android.graphics.drawable.RippleDrawable(
            ColorStateList.valueOf(Color.argb(28, 27, 26, 23)), null, mask,
        )
        view.isClickable = true
        view.isFocusable = true
    }

    // ── Controls ────────────────────────────────────────────────────────────────

    fun input(hint: String, multiLine: Boolean = false, number: Boolean = false): EditText = EditText(context).apply {
        this.hint = hint
        setHintTextColor(color(R.color.ink_faint))
        setTextColor(color(R.color.ink))
        textSize = 15f
        background = ContextCompat.getDrawable(context, R.drawable.bg_input)
        setPadding(dp(14), dp(13), dp(14), dp(13))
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
        textSize = 15f
        typeface = sansMedium
        letterSpacing = 0f
        stateListAnimator = null
        elevation = 0f
        minHeight = dp(50)
        minimumHeight = dp(50)
        setPadding(dp(18), 0, dp(18), 0)
        when {
            danger -> {
                background = rounded(R.color.danger, 14)
                setTextColor(color(R.color.on_brand))
            }
            primary -> {
                background = ContextCompat.getDrawable(context, R.drawable.bg_primary_action)?.mutate()
                setTextColor(color(R.color.on_brand))
            }
            else -> {
                background = ContextCompat.getDrawable(context, R.drawable.bg_secondary_action)?.mutate()
                setTextColor(color(R.color.ink))
            }
        }
        layoutParams = params(top = 12)
    }

    /** Text-only action, e.g. "Remove" or "Back". */
    fun textButton(label: String, colorRes: Int = R.color.brand): TextView = text(label, 14f, colorRes, Typeface.BOLD).apply {
        setPadding(dp(4), dp(10), dp(4), dp(10))
        isClickable = true
        isFocusable = true
    }

    /** A toggleable pill. [onToggle] receives the new selected state. */
    fun chip(text: String, selected: Boolean, onToggle: (TextView, Boolean) -> Unit): TextView =
        TextView(context).apply {
            this.text = text
            textSize = 13.5f
            includeFontPadding = false
            setPadding(dp(14), dp(9), dp(14), dp(9))
            isClickable = true
            isFocusable = true
            styleChip(this, selected)
            setOnClickListener { onToggle(this, !(tag as Boolean)) }
        }

    fun styleChip(chip: TextView, selected: Boolean) {
        chip.tag = selected
        chip.typeface = if (selected) sansMedium else sans
        chip.setTextColor(color(if (selected) R.color.on_brand else R.color.ink))
        chip.background = if (selected) rounded(R.color.ink, 20) else rounded(R.color.surface, 20, R.color.hairline)
    }

    /** Wrapping rows of chips. */
    fun chipGroup(
        options: List<String>,
        selected: MutableSet<String>,
        single: Boolean = false,
    ): LinearLayout {
        val group = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = params(top = 10)
        }
        val chips = mutableListOf<TextView>()
        val perRow = 3
        var row: LinearLayout? = null
        options.forEachIndexed { index, option ->
            if (index % perRow == 0) {
                row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = params(top = if (index == 0) 0 else 8)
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
            ).apply { marginEnd = dp(8) }
            chips += chip
            row?.addView(chip)
        }
        return group
    }

    // ── v2: pictures and focused controls ───────────────────────────────────────

    /** Clips a view (and its children) to rounded corners. */
    fun clip(view: View, radius: Int, topOnly: Boolean = false) {
        val r = dpf(radius.toFloat())
        view.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(v: View, outline: android.graphics.Outline) {
                if (topOnly) outline.setRoundRect(0, 0, v.width, v.height + r.toInt(), r)
                else outline.setRoundRect(0, 0, v.width, v.height, r)
            }
        }
        view.clipToOutline = true
    }

    /** Illustration that fills its box (centre-crop), with rounded corners. */
    fun scene(drawable: Int, heightDp: Int, radius: Int = 0): ImageView = ImageView(context).apply {
        setImageResource(drawable)
        scaleType = ImageView.ScaleType.CENTER_CROP
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp))
        if (radius > 0) clip(this, radius)
    }

    fun icon(iconRes: Int, tintRes: Int, sizeDp: Int = 20): ImageView = ImageView(context).apply {
        setImageResource(iconRes)
        imageTintList = ColorStateList.valueOf(color(tintRes))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    /** White round button used over pictures (back, share). */
    fun circleButton(iconRes: Int, description: String, onClick: () -> Unit): ImageView = ImageView(context).apply {
        setImageResource(iconRes)
        imageTintList = ColorStateList.valueOf(color(R.color.ink))
        setPadding(dp(12), dp(12), dp(12), dp(12))
        background = GradientDrawable().apply { setColor(Color.argb(240, 255, 255, 255)); cornerRadius = dpf(22f) }
        contentDescription = description
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
    }

    /** Large tile with an icon above a label (Home quick actions). */
    fun quickAction(iconRes: Int, tintRes: Int, tileRes: Int, label: String, onClick: () -> Unit): LinearLayout =
        column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            contentDescription = label
            addView(iconTile(iconRes, tintRes, size = 58, tileRes = tileRes).apply {
                background = rounded(tileRes, 20)
                setPadding(dp(17), dp(17), dp(17), dp(17))
            })
            addView(text(label, 12.5f, R.color.ink, Typeface.BOLD).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }
            })
            pressable(this, 20)
            setOnClickListener { onClick() }
        }

    /** Segmented tabs; returns the container. [onSelect] gets the chosen index. */
    fun segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rounded(R.color.surface_sunken, 14)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            layoutParams = params(top = 16)
            options.forEachIndexed { index, option ->
                val on = index == selected
                addView(text(option, 13.5f, if (on) R.color.ink else R.color.ink_muted, if (on) Typeface.BOLD else Typeface.NORMAL).apply {
                    gravity = Gravity.CENTER
                    background = if (on) rounded(R.color.surface, 10) else null
                    layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { if (index > 0) marginStart = dp(4) }
                    isClickable = true
                    isFocusable = true
                    contentDescription = option + if (on) ", selected" else ""
                    setOnClickListener { onSelect(index) }
                })
            }
        }

    /** "Step n of total" bar used in the trip flow. */
    fun stepProgress(step: Int, total: Int): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        contentDescription = "Step $step of $total"
        for (i in 1..total) {
            addView(View(context).apply {
                background = rounded(if (i <= step) R.color.brand else R.color.hairline, 3)
                layoutParams = LinearLayout.LayoutParams(0, dp(5), 1f).apply { if (i > 1) marginStart = dp(6) }
            })
        }
    }

    /** Content sheet that overlaps the picture above it, with rounded top corners. */
    fun sheet(overlapDp: Int = 26): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(color(R.color.canvas))
            cornerRadii = floatArrayOf(dpf(26f), dpf(26f), dpf(26f), dpf(26f), 0f, 0f, 0f, 0f)
        }
        setPadding(dp(20), dp(22), dp(20), dp(28))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = -dp(overlapDp)
        }
    }

    /** Coloured status pill: green = good, amber = estimate / unverified, red = danger. */
    fun pill(text: String, colorRes: Int, withCheck: Boolean = false): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val tone = color(colorRes)
        background = GradientDrawable().apply {
            setColor(Color.argb(26, Color.red(tone), Color.green(tone), Color.blue(tone)))
            cornerRadius = dpf(9f)
        }
        setPadding(dp(9), dp(5), dp(9), dp(5))
        if (withCheck) addView(icon(R.drawable.ic2_check, colorRes, 13).apply {
            layoutParams = LinearLayout.LayoutParams(dp(13), dp(13)).apply { marginEnd = dp(5) }
        })
        addView(text(text, 12f, colorRes, Typeface.BOLD))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    /** Sticky footer area that holds a screen's primary action. */
    fun footer(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(color(R.color.nav_bar))
        setPadding(dp(20), dp(12), dp(20), dp(16))
    }

    fun primaryWide(label: String, iconRes: Int? = null, onClick: () -> Unit): Button = button(label, primary = true).apply {
        minHeight = dp(54)
        minimumHeight = dp(54)
        textSize = 15.5f
        background = rounded(R.color.brand, 16)
        if (iconRes != null) text = withIcon(label, iconRes, R.color.on_brand, atEnd = iconRes == R.drawable.ic2_arrow_right)
        setOnClickListener { onClick() }
    }

    /** Label with an inline icon so the pair stays centred together inside a button. */
    fun withIcon(label: String, iconRes: Int, tintRes: Int, atEnd: Boolean = false): CharSequence {
        val size = dp(20)
        val d = ContextCompat.getDrawable(context, iconRes)?.mutate()?.apply {
            setTint(color(tintRes))
            setBounds(0, 0, size, size)
        } ?: return label
        val align = if (android.os.Build.VERSION.SDK_INT >= 29) android.text.style.DynamicDrawableSpan.ALIGN_CENTER
            else android.text.style.DynamicDrawableSpan.ALIGN_BASELINE
        val sb = android.text.SpannableStringBuilder()
        if (!atEnd) { sb.append(" "); sb.setSpan(android.text.style.ImageSpan(d, align), 0, 1, 0); sb.append("   ") }
        sb.append(label)
        if (atEnd) { sb.append("   "); val at = sb.length; sb.append(" "); sb.setSpan(android.text.style.ImageSpan(d, align), at, at + 1, 0) }
        return sb
    }

    /** Tile that shows an icon, a title and a small status line (Offline readiness, SOS actions). */
    fun infoTile(iconRes: Int, tintRes: Int, tileRes: Int, title: String, subtitle: String, subtitleColor: Int = R.color.ink_muted): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(R.color.surface, 16, R.color.hairline)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            addView(iconTile(iconRes, tintRes, size = 36, tileRes = tileRes).apply { background = rounded(tileRes, 12); setPadding(dp(9), dp(9), dp(9), dp(9)) })
            addView(column().apply {
                setPadding(dp(10), 0, 0, 0)
                addView(text(title, 13.5f, R.color.ink, Typeface.BOLD))
                addView(text(subtitle, 12f, subtitleColor).apply { setPadding(0, dp(3), 0, 0) })
            })
        }

    /** Two equal columns, used for tile grids. */
    fun grid(columns: Int, views: List<View>, gapDp: Int = 12, topDp: Int = 12): LinearLayout = column().apply {
        layoutParams = params(top = topDp)
        views.chunked(columns).forEachIndexed { rowIndex, rowViews ->
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                isBaselineAligned = false
                layoutParams = params(top = if (rowIndex == 0) 0 else gapDp)
                rowViews.forEachIndexed { i, v ->
                    addView(v, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { if (i > 0) marginStart = dp(gapDp) })
                }
                repeat(columns - rowViews.size) {
                    addView(View(context), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = dp(gapDp) })
                }
            })
        }
    }

    // ── Layout ──────────────────────────────────────────────────────────────────

    fun divider(): View = View(context).apply {
        setBackgroundColor(color(R.color.hairline))
        layoutParams = params(height = dp(1), top = 16)
    }

    fun row(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = params(top = 12)
    }

    fun column(): LinearLayout = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    /** Standard scrolling screen content with the screen gutter. */
    fun screenColumn(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(24), dp(20), dp(40))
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
